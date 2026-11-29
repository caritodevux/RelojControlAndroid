package com.example.relojcontrolandroid.ui

import android.content.Context
import android.view.View
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.relojcontrolandroid.data.FakeMarcajeRepository
import com.example.relojcontrolandroid.data.FirebaseMarcajeRepository
import com.example.relojcontrolandroid.data.Servicios
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Deja espacio para la barra de estado y de navegación (la app dibuja de borde a borde).
 */
fun View.aplicarInsetsDelSistema() {
    ViewCompat.setOnApplyWindowInsetsListener(this) { vista, insets ->
        val barras = insets.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
        )
        vista.setPadding(barras.left, barras.top, barras.right, barras.bottom)
        insets
    }
}

private val formatoHora = SimpleDateFormat("h:mm a", Locale.US)
private val formatoFecha = SimpleDateFormat("d MMM yyyy", Locale("es", "CL"))

/** Ejemplo: "8:00 AM". */
fun formatearHora(millis: Long): String = formatoHora.format(Date(millis))

/** Ejemplo: "8:00 AM - 27 nov 2026". */
fun formatearFechaHora(millis: Long): String =
    formatearHora(millis) + " - " + formatoFecha.format(Date(millis))

/**
 * Ayuda de pruebas (pulsación larga sobre el logo):
 * - Con datos de prueba: cambia el escenario simulado (error de login, tótem que rechaza, sin conexión, etc.).
 * - Con Firebase: conecta o desconecta el tótem virtual, para ver el estado "Sin respuesta del tótem".
 * Se puede eliminar al terminar las pruebas.
 */
fun Context.alternarEscenarioDemo() {
    when (val repositorio = Servicios.repositorio) {
        is FakeMarcajeRepository -> {
            val escenario = repositorio.siguienteEscenario()
            Toast.makeText(this, "Escenario de prueba: " + escenario.descripcion, Toast.LENGTH_SHORT).show()
        }
        is FirebaseMarcajeRepository -> {
            val desconectado = repositorio.alternarDesconexionTotem()
            val texto = if (desconectado) {
                "Tótem simulado desconectado: el próximo marcaje no tendrá respuesta"
            } else {
                "Tótem simulado conectado"
            }
            Toast.makeText(this, texto, Toast.LENGTH_SHORT).show()
        }
        else -> Unit
    }
}
