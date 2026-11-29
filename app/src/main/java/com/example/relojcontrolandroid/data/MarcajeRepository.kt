package com.example.relojcontrolandroid.data

import android.app.Activity

/**
 * Contrato entre la interfaz y la lógica de negocio.
 *
 * La UI solo conoce esta interfaz. Hay dos implementaciones:
 * [FirebaseMarcajeRepository] (real) y [FakeMarcajeRepository] (datos de prueba).
 * Se elige en [Servicios].
 *
 * Todas las respuestas deben entregarse en el hilo principal (main thread).
 */
interface MarcajeRepository {

    /** Inicia el flujo de login con Google. Necesita la Activity para mostrar el selector de cuentas. */
    fun iniciarSesion(activity: Activity, callback: (ResultadoLogin) -> Unit)

    /** Cierra la sesión actual. */
    fun cerrarSesion()

    /** Devuelve el usuario con sesión activa, o null si no hay sesión. */
    fun usuarioActual(): ResultadoLogin.Exito?

    /** Lee el historial del trabajador con sesión activa (más reciente primero). */
    fun cargarHistorial(callback: (ResultadoHistorial) -> Unit)

    /**
     * Registra un marcaje: consulta al tótem simulado y guarda el registro.
     * Debe validar duplicados y secuencias incorrectas (por ejemplo, dos entradas seguidas).
     */
    fun marcar(tipo: TipoMarcaje, callback: (ResultadoMarcaje) -> Unit)
}
