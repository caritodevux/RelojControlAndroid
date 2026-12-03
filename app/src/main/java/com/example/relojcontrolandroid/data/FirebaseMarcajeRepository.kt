package com.example.relojcontrolandroid.data

import android.app.Activity
import android.os.Handler
import android.os.Looper
import com.example.relojcontrolandroid.GoogleAuthManager
import com.example.relojcontrolandroid.totem.CodigoError
import com.example.relojcontrolandroid.totem.Marcaje as MarcajeRegistrado
import com.example.relojcontrolandroid.totem.PlanificadorAndroid
import com.example.relojcontrolandroid.totem.ProtocoloTotem
import com.example.relojcontrolandroid.totem.RepositorioMarcajes
import com.example.relojcontrolandroid.totem.ResultadoMarcaje as ResultadoDelTotem
import com.example.relojcontrolandroid.totem.ServicioMarcaje
import com.example.relojcontrolandroid.totem.TotemVirtual
import com.google.android.gms.tasks.Task
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MemoryCacheSettings
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeoutException

/**
 * Implementación real: login con Google (GoogleAuthManager) y Cloud Firestore,
 * usando el tótem virtual y las reglas de marcaje del paquete totem.
 *
 * Estructura en Firestore (las reglas están en firestore.rules, en la raíz del repo):
 *   empleados/<correo>                 -> numeroEmpleado ("EMP-1042"), nombre (opcional).
 *                                         Tabla fija: la llena a mano la jefatura en la consola.
 *   usuarios/<uid>/marcajes/<id>       -> idEmpleado, correo, tipo ("E" o "S"), instante (ms),
 *                                         fecha, hora, observaciones y registradoEn (hora del servidor)
 *
 * Orden de un marcaje (ServicioMarcaje):
 *   1. Lee el último marcaje directo del servidor. Sin internet falla aquí y se muestra
 *      "Sin conexión": no se envía nada al tótem ni se guarda nada en el teléfono.
 *   2. Envía MARCA al tótem virtual y espera su respuesta como máximo 3 s.
 *   3. Solo si el tótem responde OK, guarda en Firestore. Si el guardado falla, el tótem ya
 *      dijo OK pero el marcaje NO queda registrado y la pantalla muestra el error de guardado.
 */
class FirebaseMarcajeRepository : MarcajeRepository {

    private val handler = Handler(Looper.getMainLooper())
    private var usuario: ResultadoLogin.Exito? = null

    /** true si en la operación actual Firestore no respondió por falta de red. */
    private var fallaDeRed = false

    private val formatoFecha = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val formatoHora = SimpleDateFormat("HH:mm:ss", Locale.US)

    private val auth: FirebaseAuth
        get() = FirebaseAuth.getInstance()

    private val db: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance().also { instancia ->
            try {
                // Caché solo en memoria: no quedan marcajes guardados en el teléfono para
                // subirse después. Sin internet, el marcaje se rechaza.
                instancia.firestoreSettings = FirebaseFirestoreSettings.Builder()
                    .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build())
                    .build()
            } catch (e: IllegalStateException) {
                // Firestore ya estaba en uso con su configuración: se sigue con esa.
            }
        }
    }

    private fun marcajesDe(uid: String) =
        db.collection("usuarios").document(uid).collection("marcajes")

    // Tótem virtual conectado a Firestore
    private val planificador = PlanificadorAndroid()
    private val almacen = AlmacenFirestore()
    private val totem = TotemVirtual(almacen.lectorParaTotem, planificador)
    private val servicio = ServicioMarcaje(
        canal = totem,
        repositorio = almacen,
        planificador = planificador,
        // Mismo tiempo que el protocolo con el Arduino real.
        timeoutMs = TIMEOUT_TOTEM_MS
    )

    // ------------------------------------------------------------------ Sesión

    override fun iniciarSesion(activity: Activity, callback: (ResultadoLogin) -> Unit) {
        GoogleAuthManager(activity).iniciarSesion(
            onExito = { firebaseUser ->
                leerEmpleado(firebaseUser.displayName, firebaseUser.email, callback)
            },
            onError = { mensaje ->
                callback(if (esErrorDeRed(mensaje)) ResultadoLogin.SinConexion else ResultadoLogin.Error)
            }
        )
    }

    /** Busca la cuenta en la tabla fija empleados/<correo> para obtener su número de empleado. */
    private fun leerEmpleado(
        nombreCompleto: String?,
        correo: String?,
        callback: (ResultadoLogin) -> Unit
    ) {
        val clave = correo?.trim()?.lowercase(Locale.ROOT)
        if (clave.isNullOrEmpty()) {
            auth.signOut()
            callback(ResultadoLogin.CuentaSinNumero)
            return
        }

        conTiempoLimite(
            db.collection("empleados").document(clave).get(Source.SERVER),
            alTerminar = { documento ->
                val numero = documento.getString("numeroEmpleado")?.trim().orEmpty()
                if (!documento.exists() || !ProtocoloTotem.FORMATO_ID_EMPLEADO.matches(numero)) {
                    auth.signOut()
                    callback(ResultadoLogin.CuentaSinNumero)
                } else {
                    val nombre = (documento.getString("nombre") ?: nombreCompleto ?: clave)
                        .trim().split(" ").first()
                    val exito = ResultadoLogin.Exito(nombre, numero)
                    usuario = exito
                    callback(exito)
                }
            },
            alFallar = { e ->
                auth.signOut()
                callback(if (esFallaDeRed(e)) ResultadoLogin.SinConexion else ResultadoLogin.Error)
            }
        )
    }

    override fun cerrarSesion() {
        auth.signOut()
        usuario = null
        almacen.olvidar()
    }

    /** Si la app se reinicia con la sesión de Firebase abierta, se pide iniciar sesión otra vez. */
    override fun usuarioActual(): ResultadoLogin.Exito? =
        if (auth.currentUser == null) null else usuario

    private fun esErrorDeRed(mensaje: String): Boolean =
        listOf("network", "unable to resolve", "timeout", "timed out")
            .any { mensaje.contains(it, ignoreCase = true) }

    // --------------------------------------------------------------- Historial

    override fun cargarHistorial(callback: (ResultadoHistorial) -> Unit) {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            callback(ResultadoHistorial.Error)
            return
        }

        conTiempoLimite(
            marcajesDe(uid).orderBy("instante", Query.Direction.DESCENDING).get(Source.SERVER),
            alTerminar = { resultado ->
                callback(ResultadoHistorial.Exito(resultado.documents.mapNotNull { leerMarcaje(it) }))
            },
            alFallar = { callback(ResultadoHistorial.Error) }
        )
    }

    private fun leerMarcaje(documento: DocumentSnapshot): Marcaje? {
        val tipo = documento.getString("tipo")?.let { TipoMarcaje.desdeCodigo(it) } ?: return null
        val instante = documento.getLong("instante") ?: return null
        return Marcaje(tipo, instante)
    }

    // ----------------------------------------------------------------- Marcaje

    override fun marcar(tipo: TipoMarcaje, callback: (ResultadoMarcaje) -> Unit) {
        val numero = usuario?.numeroEmpleado
        if (auth.currentUser == null || numero == null) {
            callback(ResultadoMarcaje.ErrorAlGuardar)
            return
        }

        fallaDeRed = false
        servicio.marcar(numero, tipo) { resultado ->
            callback(
                when (resultado) {
                    is ResultadoDelTotem.Exitoso -> ResultadoMarcaje.Exito(
                        Marcaje(tipo, System.currentTimeMillis()),
                        resultado.observaciones.map { it.mensaje }
                    )
                    is ResultadoDelTotem.Fallido -> when (resultado.codigo) {
                        CodigoError.GUARDADO ->
                            if (fallaDeRed) ResultadoMarcaje.SinConexion else ResultadoMarcaje.ErrorAlGuardar
                        else -> ResultadoMarcaje.RechazadoPorTotem(resultado.mensaje)
                    }
                }
            )
        }
    }

    /**
     * Ayuda para la demostración: el tótem virtual deja de contestar y el siguiente marcaje
     * termina en "Sin respuesta del tótem". Devuelve true si quedó desconectado.
     */
    fun alternarDesconexionTotem(): Boolean {
        totem.simularDesconexion = !totem.simularDesconexion
        return totem.simularDesconexion
    }

    // ------------------------------------------------------------------ Utilidades

    /**
     * Espera la tarea de Firestore como máximo [TIEMPO_ESPERA_MS]. Si vence el plazo o no hay
     * internet, marca [fallaDeRed] para que la pantalla muestre "Sin conexión".
     */
    private fun <T> conTiempoLimite(
        tarea: Task<T>,
        alTerminar: (T) -> Unit,
        alFallar: (Exception) -> Unit
    ) {
        var respondido = false
        val vencimiento = Runnable {
            if (!respondido) {
                respondido = true
                fallaDeRed = true
                alFallar(TimeoutException("Firestore no respondió"))
            }
        }
        handler.postDelayed(vencimiento, TIEMPO_ESPERA_MS)

        tarea.addOnCompleteListener { t ->
            if (respondido) return@addOnCompleteListener
            respondido = true
            handler.removeCallbacks(vencimiento)
            val resultado: T? = if (t.isSuccessful) t.result else null
            if (resultado != null) {
                alTerminar(resultado)
            } else {
                val e = t.exception ?: IllegalStateException("Error desconocido de Firestore")
                if (esFallaDeRed(e)) fallaDeRed = true
                alFallar(e)
            }
        }
    }

    private fun esFallaDeRed(e: Exception): Boolean =
        e is TimeoutException ||
            (e as? FirebaseFirestoreException)?.code == FirebaseFirestoreException.Code.UNAVAILABLE

    // ------------------------------------------------- Almacén para el servicio del tótem

    /** Implementa [RepositorioMarcajes] (interfaz del paquete totem) sobre Cloud Firestore. */
    private inner class AlmacenFirestore : RepositorioMarcajes {

        /** Último marcaje leído del servidor, para que el tótem no vuelva a consultar. */
        private var ultimoLeido: MarcajeRegistrado? = null
        private var leidoEn = 0L

        fun olvidar() {
            ultimoLeido = null
            leidoEn = 0L
        }

        override fun ultimoMarcaje(
            idEmpleado: String,
            alObtener: (MarcajeRegistrado?) -> Unit,
            alFallar: (Exception) -> Unit
        ) {
            val uid = auth.currentUser?.uid
            if (uid == null) {
                alFallar(IllegalStateException("No hay sesión iniciada"))
                return
            }

            conTiempoLimite(
                marcajesDe(uid).orderBy("instante", Query.Direction.DESCENDING).limit(1)
                    .get(Source.SERVER),
                alTerminar = { resultado ->
                    val ultimo = resultado.documents.firstOrNull()?.let { leerMarcaje(it) }
                        ?.let { MarcajeRegistrado(idEmpleado, it.tipo, it.fechaHoraMillis) }
                    ultimoLeido = ultimo
                    leidoEn = System.currentTimeMillis()
                    alObtener(ultimo)
                },
                alFallar = alFallar
            )
        }

        override fun guardar(
            marcaje: MarcajeRegistrado,
            alGuardar: () -> Unit,
            alFallar: (Exception) -> Unit
        ) {
            val firebaseUser = auth.currentUser
            if (firebaseUser == null) {
                alFallar(IllegalStateException("No hay sesión iniciada"))
                return
            }

            val momento = Date(marcaje.instante)
            val registro = hashMapOf(
                "idEmpleado" to marcaje.idEmpleado,
                "correo" to (firebaseUser.email ?: ""),
                "tipo" to marcaje.tipo.codigo,
                "instante" to marcaje.instante,
                "fecha" to formatoFecha.format(momento),
                "hora" to formatoHora.format(momento),
                "observaciones" to marcaje.observaciones.map {
                    mapOf("tipo" to it.tipo.name, "fecha" to it.fecha)
                },
                // Hora del servidor: las reglas exigen que sea request.time.
                "registradoEn" to FieldValue.serverTimestamp()
            )

            conTiempoLimite(
                marcajesDe(firebaseUser.uid).add(registro),
                alTerminar = {
                    ultimoLeido = marcaje
                    leidoEn = System.currentTimeMillis()
                    alGuardar()
                },
                alFallar = alFallar
            )
        }

        /**
         * Lo que usa el tótem virtual. Reutiliza el último marcaje que el servicio acaba de leer
         * del servidor (como un tótem que guarda en memoria el último registro), así su respuesta
         * entra en los 3 s del protocolo. Si la lectura es antigua, consulta de nuevo.
         */
        val lectorParaTotem = object : RepositorioMarcajes {
            override fun ultimoMarcaje(
                idEmpleado: String,
                alObtener: (MarcajeRegistrado?) -> Unit,
                alFallar: (Exception) -> Unit
            ) {
                val reciente = System.currentTimeMillis() - leidoEn < VIGENCIA_LECTURA_MS
                if (reciente && (ultimoLeido == null || ultimoLeido?.idEmpleado == idEmpleado)) {
                    alObtener(ultimoLeido)
                } else {
                    this@AlmacenFirestore.ultimoMarcaje(idEmpleado, alObtener, alFallar)
                }
            }

            override fun guardar(
                marcaje: MarcajeRegistrado,
                alGuardar: () -> Unit,
                alFallar: (Exception) -> Unit
            ) = this@AlmacenFirestore.guardar(marcaje, alGuardar, alFallar)
        }
    }

    private companion object {
        /** Espera máxima de una lectura o escritura en Firestore. */
        const val TIEMPO_ESPERA_MS = 8000L

        /** Espera máxima de la respuesta del tótem (protocolo App–Tótem). */
        const val TIMEOUT_TOTEM_MS = 3000L

        /** Cuánto tiempo sirve al tótem la lectura que acaba de hacer el servicio. */
        const val VIGENCIA_LECTURA_MS = 10_000L
    }
}
