package com.example.relojcontrolandroid.data

/**
 * Punto único donde se elige la implementación de [MarcajeRepository].
 */
object Servicios {

    /**
     * true  = Firebase real (login con Google + Realtime Database).
     * false = datos de prueba sin conexión, con escenarios de error (pulsación larga del logo).
     */
    const val USAR_FIREBASE = true

    @Volatile
    var repositorio: MarcajeRepository =
        if (USAR_FIREBASE) FirebaseMarcajeRepository() else FakeMarcajeRepository()
}
