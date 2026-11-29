package com.example.relojcontrolandroid.data

import android.app.Activity
import android.os.Handler
import android.os.Looper
import java.util.Calendar

/** Situaciones que se pueden forzar para probar todos los estados de la interfaz. */
enum class EscenarioDemo(val descripcion: String) {
    NORMAL("todo funciona"),
    LOGIN_ERROR("error de inicio de sesión"),
    LOGIN_SIN_CONEXION("login sin conexión"),
    CUENTA_SIN_NUMERO("cuenta sin número de empleado"),
    RECHAZO_TOTEM("el tótem rechaza el marcaje"),
    ERROR_AL_GUARDAR("falla al guardar"),
    SIN_CONEXION("marcaje sin conexión"),
    HISTORIAL_ERROR("error al cargar el historial"),
    HISTORIAL_VACIO("historial vacío")
}

/**
 * Implementación de prueba: no usa Firebase ni hardware. Sirve para ver y demostrar la UI.
 * Cada escenario de falla se aplica una sola vez y luego vuelve a NORMAL,
 * así que "Reintentar" funciona en la siguiente prueba.
 *
 * Pensada para reemplazarse por la implementación real.
 */
class FakeMarcajeRepository : MarcajeRepository {

    private val handler = Handler(Looper.getMainLooper())
    private var usuario: ResultadoLogin.Exito? = null
    private val marcajes = mutableListOf<Marcaje>()
    var escenario: EscenarioDemo = EscenarioDemo.NORMAL
        private set

    init {
        // Mismos datos de ejemplo que el diseño de Figma (el último marcaje es una entrada).
        marcajes.add(Marcaje(TipoMarcaje.ENTRADA, fecha(27, 8, 0)))
        marcajes.add(Marcaje(TipoMarcaje.SALIDA, fecha(26, 18, 0)))
        marcajes.add(Marcaje(TipoMarcaje.ENTRADA, fecha(26, 7, 56)))
    }

    /** Cambia al siguiente escenario de prueba y lo devuelve (se usa con una pulsación larga del logo). */
    fun siguienteEscenario(): EscenarioDemo {
        val todos = EscenarioDemo.values()
        escenario = todos[(escenario.ordinal + 1) % todos.size]
        return escenario
    }

    override fun iniciarSesion(activity: Activity, callback: (ResultadoLogin) -> Unit) {
        handler.postDelayed({
            val resultado: ResultadoLogin = when (escenario) {
                EscenarioDemo.LOGIN_ERROR -> { escenario = EscenarioDemo.NORMAL; ResultadoLogin.Error }
                EscenarioDemo.LOGIN_SIN_CONEXION -> { escenario = EscenarioDemo.NORMAL; ResultadoLogin.SinConexion }
                EscenarioDemo.CUENTA_SIN_NUMERO -> { escenario = EscenarioDemo.NORMAL; ResultadoLogin.CuentaSinNumero }
                else -> ResultadoLogin.Exito("usuario", "EMP-1042").also { usuario = it }
            }
            callback(resultado)
        }, 900)
    }

    override fun cerrarSesion() {
        usuario = null
    }

    override fun usuarioActual(): ResultadoLogin.Exito? = usuario

    override fun cargarHistorial(callback: (ResultadoHistorial) -> Unit) {
        handler.postDelayed({
            val resultado: ResultadoHistorial = when (escenario) {
                EscenarioDemo.HISTORIAL_ERROR -> { escenario = EscenarioDemo.NORMAL; ResultadoHistorial.Error }
                EscenarioDemo.HISTORIAL_VACIO -> { escenario = EscenarioDemo.NORMAL; ResultadoHistorial.Exito(emptyList()) }
                else -> ResultadoHistorial.Exito(marcajes.toList())
            }
            callback(resultado)
        }, 700)
    }

    override fun marcar(tipo: TipoMarcaje, callback: (ResultadoMarcaje) -> Unit) {
        handler.postDelayed({
            val resultado: ResultadoMarcaje = when (escenario) {
                EscenarioDemo.RECHAZO_TOTEM -> { escenario = EscenarioDemo.NORMAL; ResultadoMarcaje.RechazadoPorTotem() }
                EscenarioDemo.ERROR_AL_GUARDAR -> { escenario = EscenarioDemo.NORMAL; ResultadoMarcaje.ErrorAlGuardar }
                EscenarioDemo.SIN_CONEXION -> { escenario = EscenarioDemo.NORMAL; ResultadoMarcaje.SinConexion }
                else -> {
                    val nuevo = Marcaje(tipo, System.currentTimeMillis())
                    marcajes.add(0, nuevo)
                    ResultadoMarcaje.Exito(nuevo)
                }
            }
            callback(resultado)
        }, 1200)
    }

    private fun fecha(dia: Int, hora: Int, minuto: Int): Long {
        val c = Calendar.getInstance()
        c.set(2026, Calendar.NOVEMBER, dia, hora, minuto, 0)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }
}
