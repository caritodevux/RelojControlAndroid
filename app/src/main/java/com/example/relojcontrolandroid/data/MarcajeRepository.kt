package com.example.relojcontrolandroid.data

/**
 * Contrato entre la interfaz y la lógica de negocio.
 *
 * La UI solo conoce esta interfaz. Nicolas puede crear una implementación real
 * (Firebase Auth + Firestore + comunicación simulada con el tótem) y asignarla en
 * [Servicios.repositorio] sin tocar ninguna pantalla.
 *
 * Todas las respuestas deben entregarse en el hilo principal (main thread).
 */
interface MarcajeRepository {

    /** Inicia el flujo de login con Google. */
    fun iniciarSesion(callback: (ResultadoLogin) -> Unit)

    /** Cierra la sesión actual. */
    fun cerrarSesion()

    /** Devuelve el usuario con sesión activa, o null si no hay sesión. */
    fun usuarioActual(): ResultadoLogin.Exito?

    /** Lee el historial del trabajador con sesión activa (más reciente primero). */
    fun cargarHistorial(callback: (ResultadoHistorial) -> Unit)

    /**
     * Registra un marcaje: envía el comando al tótem simulado y guarda el registro.
     * Debe validar duplicados y secuencias incorrectas (por ejemplo, dos entradas seguidas).
     */
    fun marcar(tipo: TipoMarcaje, callback: (ResultadoMarcaje) -> Unit)
}
