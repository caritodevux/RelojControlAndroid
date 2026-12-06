# RelojControlAndroid: reporte de pruebas y menú de simulación

Fecha: 05-12-2026 · Código revisado: rama `master`, commit `8e0409c`

## 1. Pruebas automatizadas (JVM)

**Resultado: 26 de 26 pruebas del tótem pasan (más la prueba de ejemplo: 27/27, 0 fallas).**

| Clase | Pruebas | Fallas |
|---|---|---|
| totem.ProtocoloTotemTest | 10 | 0 |
| totem.TotemVirtualTest | 16 | 0 |
| ExampleUnitTest | 1 | 0 |

Captura: `captura-tests-jvm.png` · Reporte HTML de Gradle: `reporte-html-tests-jvm.zip` (abrir `index.html`).

**Cómo se ejecutó.** El `./gradlew test` completo del proyecto Android no se pudo correr en la nube, porque el
servidor de Google (dl.google.com, donde está el plugin de Android) está bloqueado desde ese entorno.
Como las 26 pruebas solo usan el paquete `totem/` (Kotlin puro, sin Android), se corrieron con Gradle 8.13,
Kotlin 2.2.21 y JUnit 4.13.2 sobre los mismos archivos del repo, sin modificar nada
(se excluyó `PlanificadorAndroid.kt`, que usa `android.os.Handler` y ninguna prueba lo necesita).
No hubo que corregir nada.

**Para confirmarlo en Android Studio (opcional):** abrir la Terminal de Android Studio en la raíz del proyecto y correr
`.\gradlew test` (Windows). Si Gradle reclama por la versión de Java, usar el Java que trae Android Studio:
`$env:JAVA_HOME="C:\Program Files\Android\Android Studio\jbr"` y repetir. El reporte queda en
`app\build\reports\tests\testDebugUnitTest\index.html`.

## 2. Menú oculto de simulación

**Dónde está.** `InicioActivity.kt` (línea ~39) y `MarcadoActivity.kt` (línea ~89) tienen
`ivLogo.setOnLongClickListener { alternarEscenarioDemo() }`: una **pulsación larga sobre el logo**.
La función `alternarEscenarioDemo()` está en `ui/UiUtils.kt` y hace dos cosas distintas según el modo:

- **Modo Firebase (actual):** conecta / desconecta el tótem virtual. Desconectado, el siguiente marcaje
  termina en "Sin respuesta del tótem" (a los 3 s). No toca Firebase ni los datos.
- **Modo datos de prueba:** cada pulsación avanza al siguiente escenario y muestra un Toast
  "Escenario de prueba: ...". Cada escenario de falla se aplica **una sola vez** y luego vuelve a NORMAL
  (así "Reintentar" funciona).

**Los 9 escenarios de `FakeMarcajeRepository`** (en orden de pulsación):

| # | Escenario | Qué provoca |
|---|---|---|
| 1 | NORMAL | todo funciona (usuario EMP-1042, 3 marcajes de ejemplo) |
| 2 | LOGIN_ERROR | el login falla → aviso de error + Reintentar |
| 3 | LOGIN_SIN_CONEXION | login sin conexión |
| 4 | CUENTA_SIN_NUMERO | cuenta sin número de empleado (diálogo) |
| 5 | RECHAZO_TOTEM | el tótem rechaza el marcaje |
| 6 | ERROR_AL_GUARDAR | falla al guardar: no se muestra marcaje exitoso |
| 7 | SIN_CONEXION | marcaje sin conexión |
| 8 | HISTORIAL_ERROR | error al cargar historial + Reintentar |
| 9 | HISTORIAL_VACIO | historial vacío |

Después del 9 vuelve al 1.

**Por qué está `USAR_FIREBASE = true`.** En `data/Servicios.kt` se elige una sola implementación para toda
la app: `true` = Firebase real (login Google + Firestore), `false` = datos de prueba en memoria.
Está en `true` porque es la versión que se entrega y la que se grabó en los videos. Es una `const`, así
que cambiarla obliga a recompilar y cambia toda la app.

**Cómo habilitar las simulaciones sin afectar Firebase (recomendado, sin tocar el repo):**
1. En tu copia local, cambiar `USAR_FIREBASE = true` → `false` en `Servicios.kt`.
2. Ejecutar la app, grabar los escenarios con la pulsación larga del logo.
3. Volver a dejarlo en `true` (o `git checkout -- app/src/main/java/com/example/relojcontrolandroid/data/Servicios.kt`)
   **y no hacer commit de ese cambio.**

Firebase no se ve afectado: en modo prueba la app no se conecta a Firebase ni escribe nada.

*Alternativa con cambio de código (solo si lo aprueban):* elegir el modo con una opción de compilación
(`BuildConfig`) o un flavor "demo", para tener las dos versiones instaladas sin editar el archivo.
No se hizo.

## 3. Pruebas funcionales del punto 2: cómo reproducir cada una

| Escenario | Cómo | Modo |
|---|---|---|
| Login cancelado | Abrir el selector de Google y cerrarlo/atrás. Al cancelar, la app muestra "No se pudo iniciar sesión" + Reintentar y no entra | Firebase |
| Login fallido | Escenario 2 (LOGIN_ERROR) | Prueba |
| Marcación faltante | En un día sin entrada, marcar **Salida** → observación "No se registró la marcación de entrada... Contáctese con jefatura". Cubierto también por la prueba `salidaSinEntradaSePermiteYDejaConstancia` | Firebase |
| Dos marcaciones faltantes | Requiere entrada ayer sin salida + salida hoy sin entrada. En la app real toma dos días (o editar fechas en Firestore). Cubierto por la prueba `olvidoSalidaAyerYEntradaHoyDejaDosObservaciones` | Firebase / prueba JVM |
| Error al guardar | Escenario 6 (ERROR_AL_GUARDAR) | Prueba |
| Error al cargar historial | Escenario 8 (HISTORIAL_ERROR) + Reintentar | Prueba |
| Persistencia | Marcar, cerrar la app desde recientes, abrir de nuevo, ver historial | Firebase |
| Aislamiento de registros | Dos cuentas Google en el emulador, cada una con su `numeroEmpleado` en Firestore; comprobar que cada una ve solo lo suyo | Firebase |

Nota: el modo de prueba **no** genera observaciones de marcaciones faltantes (siempre marca OK), por eso esos
dos casos se muestran con Firebase real o con las pruebas automáticas.
Extra en modo Firebase: la pulsación larga desconecta el tótem → "Sin respuesta del tótem".
