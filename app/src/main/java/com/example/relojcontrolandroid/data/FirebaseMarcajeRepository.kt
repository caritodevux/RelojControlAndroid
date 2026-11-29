package com.example.relojcontrolandroid.data

import android.app.Activity
import android.os.Handler
import android.os.Looper
import com.example.relojcontrolandroid.GoogleAuthManager
import com.example.relojcontrolandroid.totem.CodigoError
import com.example.relojcontrolandroid.totem.Marcaje as MarcajeRegistrado
import com.example.relojcontrolandroid.totem.PlanificadorAndroid
import com.example.relojcontrolandroid.totem.RepositorioMarcajes
import com.example.relojcontrolandroid.totem.ResultadoMarcaje as ResultadoDelTotem
import com.example.relojcontrolandroid.totem.ServicioMarcaje
import com.example.relojcontrolandroid.totem.TotemVirtual
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeoutException

/**
 * Implementación real: login con Google (GoogleAuthManager) y Realtime Database,
 * usando el tótem virtual y las reglas de marcaje de Nicolas (paquete totem).
 *
 * Flujo de un marcaje: ServicioMarcaje consulta el último marcaje, envía MARCA al TotemVirtual,
 * espera su respuesta y, solo si es OK, guarda el registro en Firebase (con sus observaciones).
 *
 * Estructura en la base de datos:
 *   usuarios/<uid>/perfil/numeroEmpleado   -> "EMP-1042" (lo asigna la organización)
 *   usuarios/<uid>/asistencias/<id>        -> empleado, correo, estado ("Entrada" o "Salida"),
 *                                             fecha, hora, timestamp (ms) y observaciones
 *
 * Los registros antiguos sin "timestamp" se leen a partir de fecha y hora.
 * Si la cuenta no tiene "perfil/numeroEmpleado", el login termina en [ResultadoLogin.CuentaSinNumero].
 */
class FirebaseMarcajeRepository : MarcajeRepository {

    private val handler = Handler(Looper.getMainLooper())
    private var usuario: ResultadoLogin.Exito? = null

    /** true si en el marcaje actual Firebase no respondió a tiempo (falta de red). */
    private var fallaDeRed = false

    private val formatoFecha = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val formatoHora = SimpleDateFormat("HH:mm:ss", Locale.US)
    private val formatoFechaHora = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    private val auth: FirebaseAuth
        get() = FirebaseAuth.getInstance()

    private fun raizUsuario(uid: String) =
        FirebaseDatabase.getInstance().getReference("usuarios").child(uid)

    // Tótem de Nicolas conectado a Firebase
    private val planificador = PlanificadorAndroid()
    private val almacen = AlmacenFirebase()
    private val totem = TotemVirtual(almacen, planificador)
    private val servicio = ServicioMarcaje(
        canal = totem,
        repositorio = almacen,
        planificador = planificador,
        // El tótem virtual consulta Firebase antes de responder, así que se da más margen
        // que los 3 s del protocolo (que es para el Arduino real).
        timeoutMs = TIMEOUT_TOTEM_MS
    )

    // ------------------------------------------------------------------ Sesión

    override fun iniciarSesion(activity: Activity, callback: (ResultadoLogin) -> Unit) {
        GoogleAuthManager(activity).iniciarSesion(
            onExito = { firebaseUser ->
                leerPerfil(firebaseUser.uid, firebaseUser.displayName, firebaseUser.email, callback)
            },
            onError = { mensaje ->
                callback(if (esErrorDeRed(mensaje)) ResultadoLogin.SinConexion else ResultadoLogin.Error)
            }
        )
    }

    private fun leerPerfil(
        uid: String,
        nombreCompleto: String?,
        correo: String?,
        callback: (ResultadoLogin) -> Unit
    ) {
        var respondido = false
        handler.postDelayed({
            if (!respondido) {
                respondido = true
                callback(ResultadoLogin.SinConexion)
            }
        }, TIEMPO_ESPERA_MS)

        raizUsuario(uid).child("perfil").child("numeroEmpleado")
            .addListenerForSingleValueEvent(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    if (respondido) return
                    respondido = true
                    val numero = snapshot.getValue(String::class.java)?.trim().orEmpty()
                    if (numero.isEmpty()) {
                        auth.signOut()
                        callback(ResultadoLogin.CuentaSinNumero)
                    } else {
                        val nombre = (nombreCompleto ?: correo ?: "usuario").trim().split(" ").first()
                        val exito = ResultadoLogin.Exito(nombre, numero)
                        usuario = exito
                        // Mantiene el historial en caché local: las consultas del marcaje responden rápido.
                        raizUsuario(uid).child("asistencias").keepSynced(true)
                        callback(exito)
                    }
                }

                override fun onCancelled(error: DatabaseError) {
                    if (respondido) return
                    respondido = true
                    callback(ResultadoLogin.Error)
                }
            })
    }

    override fun cerrarSesion() {
        auth.signOut()
        usuario = null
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

        var respondido = false
        handler.postDelayed({
            if (!respondido) {
                respondido = true
                callback(ResultadoHistorial.Error)
            }
        }, TIEMPO_ESPERA_MS)

        raizUsuario(uid).child("asistencias")
            .addListenerForSingleValueEvent(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    if (respondido) return
                    respondido = true
                    val lista = snapshot.children
                        .mapNotNull { leerMarcaje(it) }
                        .sortedByDescending { it.fechaHoraMillis }
                    callback(ResultadoHistorial.Exito(lista))
                }

                override fun onCancelled(error: DatabaseError) {
                    if (respondido) return
                    respondido = true
                    callback(ResultadoHistorial.Error)
                }
            })
    }

    private fun leerMarcaje(registro: DataSnapshot): Marcaje? {
        val tipo = when (registro.child("estado").getValue(String::class.java)) {
            "Entrada" -> TipoMarcaje.ENTRADA
            "Salida" -> TipoMarcaje.SALIDA
            else -> return null
        }
        val guardado = registro.child("timestamp").getValue(Long::class.javaObjectType)
        val millis: Long = if (guardado != null) {
            guardado
        } else {
            val fecha = registro.child("fecha").getValue(String::class.java)
            val hora = registro.child("hora").getValue(String::class.java)
            if (fecha == null || hora == null) return null
            try {
                formatoFechaHora.parse("$fecha $hora")?.time ?: return null
            } catch (e: ParseException) {
                return null
            }
        }
        return Marcaje(tipo, millis)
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

    // ------------------------------------------------- Almacén para el servicio del tótem

    /** Implementa [RepositorioMarcajes] (interfaz de Nicolas) sobre Realtime Database. */
    private inner class AlmacenFirebase : RepositorioMarcajes {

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

            var respondido = false
            val vencimiento = Runnable {
                if (!respondido) {
                    respondido = true
                    fallaDeRed = true
                    alFallar(TimeoutException("Firebase no respondió"))
                }
            }
            handler.postDelayed(vencimiento, TIEMPO_ESPERA_MS)

            raizUsuario(uid).child("asistencias")
                .addListenerForSingleValueEvent(object : ValueEventListener {
                    override fun onDataChange(snapshot: DataSnapshot) {
                        if (respondido) return
                        respondido = true
                        handler.removeCallbacks(vencimiento)
                        val ultimo = snapshot.children
                            .mapNotNull { leerMarcaje(it) }
                            .maxByOrNull { it.fechaHoraMillis }
                        alObtener(
                            ultimo?.let { MarcajeRegistrado(idEmpleado, it.tipo, it.fechaHoraMillis) }
                        )
                    }

                    override fun onCancelled(error: DatabaseError) {
                        if (respondido) return
                        respondido = true
                        handler.removeCallbacks(vencimiento)
                        alFallar(error.toException())
                    }
                })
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

            val referencia = raizUsuario(firebaseUser.uid).child("asistencias").push()
            val momento = Date(marcaje.instante)
            val registro = mapOf(
                "empleado" to marcaje.idEmpleado,
                "correo" to (firebaseUser.email ?: ""),
                "estado" to (if (marcaje.tipo == TipoMarcaje.ENTRADA) "Entrada" else "Salida"),
                "fecha" to formatoFecha.format(momento),
                "hora" to formatoHora.format(momento),
                "timestamp" to marcaje.instante,
                "observaciones" to marcaje.observaciones.map {
                    mapOf("tipo" to it.tipo.name, "fecha" to it.fecha)
                }
            )

            var respondido = false
            val vencimiento = Runnable {
                if (!respondido) {
                    respondido = true
                    fallaDeRed = true
                    // Cancela el guardado pendiente para que no aparezca duplicado al volver la red.
                    referencia.removeValue()
                    alFallar(TimeoutException("Firebase no respondió"))
                }
            }
            handler.postDelayed(vencimiento, TIEMPO_ESPERA_MS)

            referencia.setValue(registro)
                .addOnSuccessListener {
                    if (!respondido) {
                        respondido = true
                        handler.removeCallbacks(vencimiento)
                        alGuardar()
                    }
                }
                .addOnFailureListener { error ->
                    if (!respondido) {
                        respondido = true
                        handler.removeCallbacks(vencimiento)
                        alFallar(error)
                    }
                }
        }
    }

    private companion object {
        const val TIEMPO_ESPERA_MS = 8000L
        const val TIMEOUT_TOTEM_MS = 6000L
    }
}
