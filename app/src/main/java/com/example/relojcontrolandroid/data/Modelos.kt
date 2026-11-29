package com.example.relojcontrolandroid.data

/** Tipo de marcaje que registra el trabajador. */
enum class TipoMarcaje { ENTRADA, SALIDA }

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
    data class Exito(val marcaje: Marcaje) : ResultadoMarcaje()
    /** El tótem (simulado) respondió ERROR. */
    object RechazadoPorTotem : ResultadoMarcaje()
    /** No se pudo guardar en el almacenamiento (Firestore). */
    object ErrorAlGuardar : ResultadoMarcaje()
    object SinConexion : ResultadoMarcaje()
}

/** Resultado de leer el historial del trabajador. */
sealed class ResultadoHistorial {
    /** [marcajes] viene ordenado del más reciente al más antiguo. */
    data class Exito(val marcajes: List<Marcaje>) : ResultadoHistorial()
    object Error : ResultadoHistorial()
}
