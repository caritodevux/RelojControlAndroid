package com.example.relojcontrolandroid.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.relojcontrolandroid.R
import com.example.relojcontrolandroid.data.Marcaje
import com.example.relojcontrolandroid.data.MarcajeRepository
import com.example.relojcontrolandroid.data.ResultadoHistorial
import com.example.relojcontrolandroid.data.ResultadoMarcaje
import com.example.relojcontrolandroid.data.Servicios
import com.example.relojcontrolandroid.data.TipoMarcaje
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import java.util.Calendar

/** Estados visuales de la tarjeta del tótem simulado. */
enum class EstadoTotem { INACTIVO, ENVIANDO, OK, ERROR }

/** Pantalla principal: marcar entrada o salida, ver el tótem simulado y el historial (activity_marcado.xml). */
class MarcadoActivity : AppCompatActivity() {

    private val repositorio: MarcajeRepository
        get() = Servicios.repositorio

    private lateinit var raiz: View
    private lateinit var layoutSinConexion: View
    private lateinit var btnEntrada: MaterialButton
    private lateinit var btnSalida: MaterialButton
    private lateinit var cardTotem: MaterialCardView
    private lateinit var ivEstadoTotem: ImageView
    private lateinit var progressEnvio: View
    private lateinit var tvTituloTotem: TextView
    private lateinit var tvEstadoTotem: TextView
    private lateinit var chipSimulado: Chip
    private lateinit var rvHistorial: RecyclerView
    private lateinit var progressHistorial: View
    private lateinit var layoutHistorialVacio: View
    private lateinit var layoutHistorialError: View

    private val adaptador = MarcajeAdapter()
    private var marcajes: List<Marcaje> = emptyList()
    private var enviando = false
    private var sinConexion = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_marcado)

        raiz = findViewById(R.id.rootMarcado)
        raiz.aplicarInsetsDelSistema()

        // Sin sesión no hay nada que mostrar: se vuelve al inicio de sesión.
        val usuario = repositorio.usuarioActual()
        if (usuario == null) {
            irAInicio()
            return
        }

        enlazarVistas()
        findViewById<TextView>(R.id.tvSaludo).text = getString(R.string.saludo_formato, usuario.nombre)
        findViewById<TextView>(R.id.tvNumeroEmpleado).text =
            getString(R.string.numero_empleado_formato, usuario.numeroEmpleado)

        rvHistorial.layoutManager = LinearLayoutManager(this)
        rvHistorial.adapter = adaptador

        btnEntrada.setOnClickListener { marcar(TipoMarcaje.ENTRADA) }
        btnSalida.setOnClickListener { marcar(TipoMarcaje.SALIDA) }
        findViewById<View>(R.id.btnCuenta).setOnClickListener { confirmarCierreDeSesion() }
        findViewById<View>(R.id.btnReintentarHistorial).setOnClickListener { cargarHistorial() }
        layoutSinConexion.setOnClickListener { reintentarConexion() }
        findViewById<View>(R.id.ivLogo).setOnLongClickListener {
            alternarEscenarioDemo()
            true
        }

        mostrarEstadoTotem(EstadoTotem.INACTIVO)
        cargarHistorial()
    }

    private fun enlazarVistas() {
        layoutSinConexion = findViewById(R.id.layoutSinConexion)
        btnEntrada = findViewById(R.id.btnEntrada)
        btnSalida = findViewById(R.id.btnSalida)
        cardTotem = findViewById(R.id.cardTotem)
        ivEstadoTotem = findViewById(R.id.ivEstadoTotem)
        progressEnvio = findViewById(R.id.progressEnvio)
        tvTituloTotem = findViewById(R.id.tvTituloTotem)
        tvEstadoTotem = findViewById(R.id.tvEstadoTotem)
        chipSimulado = findViewById(R.id.chipSimulado)
        rvHistorial = findViewById(R.id.rvHistorial)
        progressHistorial = findViewById(R.id.progressHistorial)
        layoutHistorialVacio = findViewById(R.id.layoutHistorialVacio)
        layoutHistorialError = findViewById(R.id.layoutHistorialError)
    }

    // ---------------------------------------------------------------- Marcaje

    private fun marcar(tipo: TipoMarcaje) {
        if (enviando) return
        enviando = true
        mostrarEstadoTotem(EstadoTotem.ENVIANDO)
        actualizarBotones()

        repositorio.marcar(tipo) { resultado ->
            if (isFinishing || isDestroyed) return@marcar
            enviando = false
            when (resultado) {
                is ResultadoMarcaje.Exito -> {
                    marcajes = listOf(resultado.marcaje) + marcajes
                    mostrarEstadoTotem(EstadoTotem.OK)
                    mostrarHistorial()
                    val texto = if (tipo == TipoMarcaje.ENTRADA) R.string.marcaje_entrada_ok else R.string.marcaje_salida_ok
                    mostrarMensaje(getString(texto, formatearHora(resultado.marcaje.fechaHoraMillis)), null)
                    if (resultado.observaciones.isNotEmpty()) mostrarObservaciones(resultado.observaciones)
                }
                is ResultadoMarcaje.RechazadoPorTotem -> {
                    mostrarEstadoTotem(EstadoTotem.ERROR)
                    actualizarBotones()
                    mostrarMensaje(resultado.mensaje ?: getString(R.string.marcaje_rechazado), null)
                }
                ResultadoMarcaje.ErrorAlGuardar -> {
                    mostrarEstadoTotem(EstadoTotem.INACTIVO)
                    actualizarBotones()
                    mostrarMensaje(getString(R.string.marcaje_error_guardar)) { marcar(tipo) }
                }
                ResultadoMarcaje.SinConexion -> {
                    mostrarEstadoTotem(EstadoTotem.INACTIVO)
                    sinConexion = true
                    layoutSinConexion.visibility = View.VISIBLE
                    actualizarBotones()
                }
            }
        }
    }

    /**
     * Sigue las reglas del tótem (ReglasMarcaje): la secuencia se reinicia cada día y solo se
     * bloquea repetir el mismo tipo de marcaje el mismo día. Si no hay marcajes de hoy, ambos
     * botones están disponibles (una marcación faltante queda como observación, no como bloqueo).
     * Mientras se envía o no hay conexión, ambos botones quedan desactivados.
     */
    private fun actualizarBotones() {
        val ultimo = marcajes.firstOrNull()
        val ultimoEsDeHoy = ultimo != null && esDeHoy(ultimo.fechaHoraMillis)
        val libre = !enviando && !sinConexion
        btnEntrada.isEnabled = libre && !(ultimoEsDeHoy && ultimo?.tipo == TipoMarcaje.ENTRADA)
        btnSalida.isEnabled = libre && !(ultimoEsDeHoy && ultimo?.tipo == TipoMarcaje.SALIDA)
    }

    private fun esDeHoy(millis: Long): Boolean {
        val dia = Calendar.getInstance()
        dia.timeInMillis = millis
        val hoy = Calendar.getInstance()
        return dia.get(Calendar.YEAR) == hoy.get(Calendar.YEAR) &&
            dia.get(Calendar.DAY_OF_YEAR) == hoy.get(Calendar.DAY_OF_YEAR)
    }

    /** Avisos de marcaciones faltantes (por ejemplo, la salida de ayer que no se registró). */
    private fun mostrarObservaciones(mensajes: List<String>) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.observaciones_titulo)
            .setMessage(mensajes.joinToString("\n\n"))
            .setPositiveButton(R.string.entendido, null)
            .show()
    }

    private fun reintentarConexion() {
        sinConexion = false
        layoutSinConexion.visibility = View.GONE
        actualizarBotones()
        cargarHistorial()
    }

    // --------------------------------------------------------------- Historial

    private fun cargarHistorial() {
        progressHistorial.visibility = View.VISIBLE
        rvHistorial.visibility = View.GONE
        layoutHistorialVacio.visibility = View.GONE
        layoutHistorialError.visibility = View.GONE

        repositorio.cargarHistorial { resultado ->
            if (isFinishing || isDestroyed) return@cargarHistorial
            when (resultado) {
                is ResultadoHistorial.Exito -> {
                    marcajes = resultado.marcajes
                    mostrarHistorial()
                }
                ResultadoHistorial.Error -> mostrarHistorialConError()
            }
        }
    }

    private fun mostrarHistorial() {
        progressHistorial.visibility = View.GONE
        layoutHistorialError.visibility = View.GONE
        if (marcajes.isEmpty()) {
            rvHistorial.visibility = View.GONE
            layoutHistorialVacio.visibility = View.VISIBLE
        } else {
            layoutHistorialVacio.visibility = View.GONE
            rvHistorial.visibility = View.VISIBLE
            adaptador.actualizar(marcajes)
        }
        actualizarBotones()
    }

    private fun mostrarHistorialConError() {
        progressHistorial.visibility = View.GONE
        rvHistorial.visibility = View.GONE
        layoutHistorialVacio.visibility = View.GONE
        layoutHistorialError.visibility = View.VISIBLE
        actualizarBotones()
    }

    // ------------------------------------------------------------------ Tótem

    private class AparienciaTotem(
        @ColorRes val fondo: Int,
        @ColorRes val trazo: Int,
        @ColorRes val titulo: Int,
        @ColorRes val estado: Int,
        @StringRes val textoEstado: Int,
        @DrawableRes val icono: Int?,
        @ColorRes val colorIcono: Int,
        @ColorRes val chipFondo: Int?,
        @ColorRes val chipTrazo: Int,
        @ColorRes val chipTexto: Int
    )

    private fun aparienciaDe(estado: EstadoTotem): AparienciaTotem = when (estado) {
        EstadoTotem.INACTIVO -> AparienciaTotem(
            R.color.rc_surface, R.color.rc_outline_variant,
            R.color.rc_on_surface, R.color.rc_on_surface_variant,
            R.string.totem_inactivo, R.drawable.ic_sensors, R.color.rc_on_surface_variant,
            R.color.rc_tertiary_container, R.color.rc_tertiary, R.color.rc_on_tertiary_container
        )
        EstadoTotem.ENVIANDO -> AparienciaTotem(
            R.color.rc_surface, R.color.rc_outline_variant,
            R.color.rc_on_surface, R.color.rc_on_surface_variant,
            R.string.totem_enviando, null, R.color.rc_on_surface_variant,
            R.color.rc_tertiary_container, R.color.rc_tertiary, R.color.rc_on_tertiary_container
        )
        EstadoTotem.OK -> AparienciaTotem(
            R.color.rc_exito_container, R.color.rc_exito_container,
            R.color.rc_on_exito_container, R.color.rc_on_exito_container,
            R.string.totem_ok, R.drawable.ic_check_circle, R.color.rc_on_exito_container,
            null, R.color.rc_on_exito_container, R.color.rc_on_exito_container
        )
        EstadoTotem.ERROR -> AparienciaTotem(
            R.color.rc_error_container, R.color.rc_error_container,
            R.color.rc_on_error_container, R.color.rc_on_error_container,
            R.string.totem_error, R.drawable.ic_error, R.color.rc_on_error_container,
            null, R.color.rc_on_error_container, R.color.rc_on_error_container
        )
    }

    private fun color(@ColorRes id: Int): Int = ContextCompat.getColor(this, id)

    private fun mostrarEstadoTotem(estado: EstadoTotem) {
        val a = aparienciaDe(estado)
        cardTotem.setCardBackgroundColor(color(a.fondo))
        cardTotem.setStrokeColor(color(a.trazo))
        tvTituloTotem.setTextColor(color(a.titulo))
        tvEstadoTotem.setTextColor(color(a.estado))
        tvEstadoTotem.setText(a.textoEstado)

        val icono = a.icono
        if (icono == null) {
            ivEstadoTotem.visibility = View.GONE
            progressEnvio.visibility = View.VISIBLE
        } else {
            progressEnvio.visibility = View.GONE
            ivEstadoTotem.visibility = View.VISIBLE
            ivEstadoTotem.setImageResource(icono)
            ivEstadoTotem.imageTintList = ColorStateList.valueOf(color(a.colorIcono))
        }

        val chipFondo = a.chipFondo
        chipSimulado.chipBackgroundColor =
            ColorStateList.valueOf(if (chipFondo != null) color(chipFondo) else Color.TRANSPARENT)
        chipSimulado.chipStrokeColor = ColorStateList.valueOf(color(a.chipTrazo))
        chipSimulado.setTextColor(color(a.chipTexto))
    }

    // ---------------------------------------------------------------- Mensajes

    private fun mostrarMensaje(texto: String, reintento: (() -> Unit)?) {
        val snackbar = Snackbar.make(raiz, texto, Snackbar.LENGTH_LONG)
        if (reintento != null) {
            snackbar.setAction(R.string.reintentar) { reintento() }
        }
        snackbar.show()
    }

    // ------------------------------------------------------------ Cerrar sesión

    private fun confirmarCierreDeSesion() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialogo_cerrar_titulo)
            .setNegativeButton(R.string.cancelar, null)
            .setPositiveButton(R.string.cerrar_sesion) { _, _ ->
                repositorio.cerrarSesion()
                irAInicio()
            }
            .show()
    }

    private fun irAInicio() {
        val intent = Intent(this, InicioActivity::class.java)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        startActivity(intent)
        finish()
    }
}
