package com.example.relojcontrolandroid.data

/**
 * Punto único donde se elige la implementación de [MarcajeRepository].
 *
 * Hoy usa [FakeMarcajeRepository] (datos simulados para probar la interfaz).
 * Para conectar la lógica real: `Servicios.repositorio = MiRepositorioFirebase()`
 * (por ejemplo, en una clase Application o al inicio de InicioActivity).
 */
object Servicios {
    @Volatile
    var repositorio: MarcajeRepository = FakeMarcajeRepository()
}
