package com.example.relojcontrolandroid.data

/**
 * El tipo de marcaje es el mismo que usa el tótem de Nicolas (paquete totem):
 * así no hay que convertirlo entre la interfaz y el protocolo.
 */
typealias TipoMarcaje = com.example.relojcontrolandroid.totem.TipoMarcaje

/** Un registro del historial. [fechaHoraMillis] es la hora del marcaje en milisegundos (epoch). */
data class Marcaje(
    val tipo: TipoMarcaje,
    val fechaHoraMillis: Long
)

/** Resultado de iniciar sesión con Google. */
sealed class ResultadoLogin {
    /** [nombre] se muestra en el saludo y [numeroEmpleado] en la pantalla principal. */
    data class Exito(val nombre: String, val numeroEmpleado: String) : ResultadoLogin()
    object Error : ResultadoLogin()
    object SinConexion : ResultadoLogin()
    /** La cuenta existe pero no está asociada a un número de empleado. */
    object CuentaSinNumero : ResultadoLogin()
}

/** Resultado de intentar registrar una entrada o una salida. */
sealed class ResultadoMarcaje {
    /**
     * [observaciones] son avisos de marcaciones faltantes (por ejemplo, la salida de ayer):
     * la pantalla debe mostrarlos al trabajador.
     */
    data class Exito(
        val marcaje: Marcaje,
        val observaciones: List<String> = emptyList()
    ) : ResultadoMarcaje()

    /**
     * El tótem respondió ERROR (duplicado, secuencia, ocupado, sin respuesta...).
     * [mensaje] es el texto para el trabajador; si es null se usa el mensaje genérico.
     */
    data class RechazadoPorTotem(val mensaje: String? = null) : ResultadoMarcaje()

    /** No se pudo guardar en el almacenamiento (Firebase). */
    object ErrorAlGuardar : ResultadoMarcaje()
    object SinConexion : ResultadoMarcaje()
}

/** Resultado de leer el historial del trabajador. */
sealed class ResultadoHistorial {
    /** [marcajes] viene ordenado del más reciente al más antiguo. */
    data class Exito(val marcajes: List<Marcaje>) : ResultadoHistorial()
    object Error : ResultadoHistorial()
}
