package com.example.relojcontrolandroid.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.example.relojcontrolandroid.R
import com.example.relojcontrolandroid.data.ResultadoLogin
import com.example.relojcontrolandroid.data.Servicios
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.CircularProgressIndicatorSpec
import com.google.android.material.progressindicator.IndeterminateDrawable
import com.google.android.material.snackbar.Snackbar

/** Pantalla de inicio de sesión (diseño: activity_inicio.xml). */
class InicioActivity : AppCompatActivity() {

    private lateinit var raiz: View
    private lateinit var btnIniciarSesion: MaterialButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_inicio)

        raiz = findViewById(R.id.rootInicio)
        raiz.aplicarInsetsDelSistema()

        // Si ya hay una sesión activa, se pasa directo a la pantalla principal.
        if (Servicios.repositorio.usuarioActual() != null) {
            irAMarcado()
            return
        }

        btnIniciarSesion = findViewById(R.id.btnIniciarSesion)
        btnIniciarSesion.setOnClickListener { iniciarSesion() }
        findViewById<View>(R.id.ivLogo).setOnLongClickListener {
            alternarEscenarioDemo()
            true
        }
    }

    private fun iniciarSesion() {
        mostrarCargando(true)
        Servicios.repositorio.iniciarSesion(this) { resultado ->
            if (isFinishing || isDestroyed) return@iniciarSesion
            mostrarCargando(false)
            when (resultado) {
                is ResultadoLogin.Exito -> irAMarcado()
                ResultadoLogin.Error -> mostrarErrorConReintento(R.string.login_error)
                ResultadoLogin.SinConexion -> mostrarErrorConReintento(R.string.sin_conexion)
                ResultadoLogin.CuentaSinNumero -> mostrarDialogoCuentaSinNumero()
            }
        }
    }

    /** Estado "Cargando": botón desactivado con un indicador de progreso junto a la etiqueta. */
    private fun mostrarCargando(cargando: Boolean) {
        btnIniciarSesion.isEnabled = !cargando
        if (cargando) {
            val spec = CircularProgressIndicatorSpec(
                this, null, 0, R.style.Widget_RelojControl_ProgressBoton
            )
            btnIniciarSesion.icon = IndeterminateDrawable.createCircularDrawable(this, spec)
        } else {
            btnIniciarSesion.setIconResource(R.drawable.ic_cuenta)
        }
    }

    private fun mostrarErrorConReintento(mensaje: Int) {
        Snackbar.make(raiz, mensaje, Snackbar.LENGTH_LONG)
            .setAction(R.string.reintentar) { iniciarSesion() }
            .show()
    }

    private fun mostrarDialogoCuentaSinNumero() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialogo_cuenta_titulo)
            .setMessage(R.string.dialogo_cuenta_mensaje)
            .setPositiveButton(R.string.entendido, null)
            .show()
    }

    private fun irAMarcado() {
        startActivity(Intent(this, MarcadoActivity::class.java))
        finish()
    }
}
