# Reloj Control - Marcaje de asistencia con Android

App Android (Kotlin, vistas XML, Material 3) para registrar la asistencia del personal:
el trabajador inicia sesión con su cuenta Google, marca **entrada** o **salida** y revisa
su **historial**. Los datos se guardan en **Cloud Firestore**. El tótem físico
(Arduino + Bluetooth) todavía no existe: la app lo reemplaza por un **tótem virtual**
que habla el mismo protocolo que tendrá el hardware real.

Proyecto de la asignatura Aplicaciones IoT / Android (INACAP).

| Integrante | Rol |
| --- | --- |
| Carolina Rehbein | Frontend (pantallas, diseño, navegación) |
| Nicolas Ibacache | Backend (Firebase, Firestore, tótem virtual, protocolo) |

---

## Cómo funciona

1. **Inicio de sesión** (`ui/InicioActivity`): botón «Iniciar sesión con Google»
   (Credential Manager + Firebase Auth, en `GoogleAuthManager`). Con el correo de la
   cuenta se busca el documento `empleados/<correo en minúsculas>` en Firestore para
   obtener el número de empleado (por ejemplo `EMP-1042`). Si la cuenta no está
   registrada, la app muestra «Cuenta no asociada» y cierra la sesión.
2. **Marcaje** (`ui/MarcadoActivity`): botones «Marcar entrada» y «Marcar salida».
   Cada marcaje sigue este orden:
   1. Lee el último marcaje directamente del servidor. **Sin internet, el marcaje se
      rechaza** (no se guarda nada en el teléfono para subirlo después).
   2. Envía el comando `MARCA` al tótem virtual y espera su respuesta **3 segundos** como máximo.
   3. Solo si el tótem responde OK, guarda el marcaje en Firestore.
3. **Historial**: lista de marcajes del trabajador (día, hora y tipo), leída desde Firestore.
   Cada trabajador ve solo sus propios registros.

**Secuencia diaria.** Se reinicia cada día. Si falta una marcación (por ejemplo, dos
entradas seguidas), el marcaje se permite pero queda la observación y la app indica
«contáctese con jefatura».

## Estructura del código

```
app/src/main/java/com/example/relojcontrolandroid/
├── GoogleAuthManager.kt          Login con Google + Firebase Auth
├── data/
│   ├── Servicios.kt              Elige la implementación (USAR_FIREBASE = true)
│   ├── MarcajeRepository.kt      Interfaz que usan las pantallas
│   ├── FirebaseMarcajeRepository.kt  Implementación real: Google + Firestore + tótem virtual
│   └── FakeMarcajeRepository.kt  Datos de prueba sin conexión (solo si USAR_FIREBASE = false)
├── totem/
│   ├── ProtocoloTotem.kt         Comandos y respuestas App ↔ Tótem
│   ├── TotemVirtual.kt           Simula el Arduino
│   ├── ReglasMarcaje.kt          Validaciones de secuencia y duplicados
│   └── ServicioMarcaje.kt        Orquesta consulta → tótem → guardado (timeout 3 s)
└── ui/                           InicioActivity, MarcadoActivity, adaptador del historial
```

## Base de datos (Cloud Firestore)

| Ruta | Contenido | Quién escribe |
| --- | --- | --- |
| `empleados/<correo>` | `numeroEmpleado` (`EMP-1042`), `nombre` (opcional) | Jefatura, a mano en la consola |
| `usuarios/<uid>/marcajes/<id>` | `idEmpleado`, `correo`, `tipo` (`E`/`S`), `instante`, `fecha`, `hora`, `observaciones`, `registradoEn` | La app |

Las reglas de seguridad están en `firestore.rules` (cada usuario solo lee y escribe sus
marcajes, y solo puede leer su propia ficha en `empleados`, sin modificarla). Detalle completo en
[`docs/backend-firestore.md`](docs/backend-firestore.md).

## Protocolo App ↔ Tótem

Comandos de texto en español, iguales a los que usará el Arduino:

| Comando | Respuesta |
| --- | --- |
| `PING\|N` | `OK\|N\|PONG` |
| `ESTADO\|N` | `OK\|N\|LISTO\|08:01:05` (u `OCUPADO`) |
| `MARCA\|N\|EMP-1042\|E` (E = entrada, S = salida) | `OK\|N\|EMP-1042\|E\|08:01:12` o `ERR\|N\|DUPLICADO` |

`N` es un número correlativo para emparejar cada respuesta con su comando.

Hoy el canal es el tótem virtual dentro de la app. Para usar el hardware real basta con
otra implementación de `CanalTotem` sobre Bluetooth; las pantallas y la lógica de
marcaje no cambian. Notas de la conexión Bluetooth de la versión anterior en
[`docs/referencia-bluetooth.md`](docs/referencia-bluetooth.md).

## Qué es real y qué es simulado

| Componente | Estado hoy |
| --- | --- |
| Inicio de sesión con Google (Credential Manager + Firebase Auth) | **Real** |
| Número de empleado asociado (`empleados/<correo>` en Cloud Firestore) | **Real** |
| Guardado e historial de marcajes (Cloud Firestore) | **Real** |
| Reglas de seguridad (`firestore.rules`) | **Real** |
| Tótem (Arduino Uno + módulo Bluetooth HC-05) | **Simulado** dentro de la app (`TotemVirtual`). **No hay hardware conectado** |

La app lo deja claro en pantalla: la tarjeta «Tótem (simulado)» muestra el estado de la
comunicación y la etiqueta «Simulado, sin hardware».

![Flujo previsto del reloj control](docs/flujo-previsto.png)

Con hardware real solo cambia el canal: una clase `CanalBluetooth` que implemente `CanalTotem`
reemplaza al tótem simulado. La app, el protocolo y Firestore siguen igual.

## Pantallas y estados

La app tiene dos pantallas: **inicio de sesión** (`InicioActivity`) y **principal**
(`MarcadoActivity`), que reúne los botones de marcaje, el estado del tótem simulado y el
historial. Diseño de todos los estados: [enlace al archivo de Figma].

### Estado del tótem simulado (tarjeta «Tótem (simulado)»)

| Estado | Cuándo aparece |
| --- | --- |
| **Sin enviar** | Reposo, o cuando el marcaje no llegó a enviarse (sin conexión, error al guardar) |
| **Enviando...** | Se envió `MARCA` al tótem y se espera la respuesta (máximo 3 s) |
| **Marcaje aceptado** | El tótem respondió `OK` |
| **Marcaje rechazado** | El tótem respondió `ERR` |

### Mensajes de éxito y error

| Situación | Qué ve el trabajador |
| --- | --- |
| Inicio de sesión en curso | Botón con indicador de progreso |
| Falla el inicio de sesión | «No se pudo iniciar sesión» + **Reintentar** |
| Sin internet al iniciar sesión | «Sin conexión a internet» + **Reintentar** |
| Cuenta no registrada en `empleados` | Diálogo «Cuenta no asociada»: «Tu cuenta no está asociada a un número de empleado. Contacta a tu organización.» + **Entendido**. Se cierra la sesión |
| Sin marcajes todavía | «Aún no tienes marcajes» |
| Marcaje exitoso | Tótem «Marcaje aceptado», aviso «Entrada registrada 8:00 AM» (o salida) y el registro aparece primero en el historial |
| El tótem rechaza el marcaje | Tótem «Marcaje rechazado» y aviso «El tótem rechazó el marcaje (simulado)». No se guarda |
| Falla el guardado en Firestore | «No se pudo guardar el marcaje» + **Reintentar**. No aparece en el historial |
| Sin internet al marcar | Fila «Sin conexión a internet» bajo el saludo. No se envía nada al tótem ni se guarda |
| Historial cargando | Indicador de progreso |
| Falla la carga del historial | «No se pudo cargar el historial» + **Reintentar** |
| Falta una marcación | El marcaje se acepta y aparece el diálogo «Marcación faltante» («Se esperaba la marcación de salida del día 28-11-2026 y no se registró. Contáctese con jefatura para su justificación.»). Si faltan dos, el diálogo muestra los dos avisos |
| Cerrar sesión | Diálogo «¿Cerrar sesión?» con **Cancelar** y **Cerrar sesión** |

## Generar e instalar el APK

1. En Android Studio: **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
   También se puede desde la terminal: `./gradlew assembleDebug`.
2. El archivo queda en `app/build/outputs/apk/debug/app-debug.apk`.
3. Instalarlo:
   - **Emulador:** arrastrar el `.apk` sobre la ventana del emulador.
   - **Celular:** conectar por USB con la depuración activada y ejecutar
     `adb install -r app-debug.apk`, o copiar el archivo al teléfono y abrirlo
     (hay que permitir la instalación desde orígenes desconocidos).
4. Requisitos para que el inicio de sesión funcione:
   - Dispositivo con **Google Play** y una cuenta de Google agregada.
   - **Internet.**
   - El correo de esa cuenta debe existir en Firestore como `empleados/<correo en minúsculas>`
     con el campo `numeroEmpleado`.
   - El **SHA-1 de la llave con la que se firmó el APK** debe estar registrado en el proyecto
     Firebase. Un APK firmado con otra llave de depuración no podrá iniciar sesión.

## Acceso a la app y cuentas de prueba

La app no tiene registro abierto: solo entra una cuenta que la organización haya habilitado.

1. **Agregar una cuenta de Google al celular o emulador** (Ajustes → Contraseñas y cuentas →
   Agregar cuenta → Google). El dispositivo necesita Google Play e internet.
2. **Habilitar esa cuenta en Firestore.** Lo hace una persona administradora del proyecto Firebase
   (Carolina o Nicolas), a mano, porque las reglas no permiten crear ni modificar `empleados`
   desde la app. En la consola de Firebase → Firestore Database → Datos:
   - Colección `empleados` → *Agregar documento*.
   - **ID del documento:** el correo de la cuenta, en minúsculas (por ejemplo `persona@gmail.com`).
   - **Campo** `numeroEmpleado` (texto): número único con formato `EMP-` seguido de mayúsculas,
     números o guiones (por ejemplo `EMP-1043`). Opcional: `nombre`.
3. **Abrir la app** y tocar «Iniciar sesión». Si la cuenta no está en `empleados`, la app muestra
   «Cuenta no asociada» y cierra la sesión. Una vez habilitada, basta con volver a intentarlo:
   no hace falta reinstalar la app.

No es necesario crear el usuario en Firebase Authentication: se crea solo la primera vez que la
cuenta inicia sesión.

### Cuentas de prueba

| Cuenta | Número de empleado |
| --- | --- |
| [correo de prueba n] | `EMP-1042` |
| [correo de prueba c] | `EMP-1043` |

Las contraseñas no se publican en el repositorio: se entregan por separado. Si el docente quiere
probar con su propia cuenta, hay que agregar su correo a `empleados` **antes** de la revisión.

## Pruebas funcionales

Dispositivo de prueba: [emulador o modelo de celular], Android [versión]. Fecha: [dd/mm/2026].
Marcar cada resultado con cumple o falla solo después de ejecutar el caso.

**Pruebas automáticas** (lógica del tótem, sin emulador): `./gradlew test` → [resultado, por
ejemplo «N pruebas, 0 fallos»].

| N.º | Caso | Pasos | Resultado esperado | Resultado |
| --- | --- | --- | --- | --- |
| 1 | Inicio de sesión correcto | Tocar «Iniciar sesión» y elegir una cuenta registrada | Pantalla principal con nombre y número de empleado | [ ] |
| 2 | Cuenta sin número asociado | Iniciar sesión con una cuenta que no está en `empleados` | Diálogo «Cuenta no asociada» y sesión cerrada | [ ] |
| 3 | Inicio de sesión sin internet | Activar modo avión e intentar iniciar sesión | «Sin conexión a internet» + Reintentar | [ ] |
| 4 | Inicio de sesión cancelado o fallido | Cerrar el selector de cuentas sin elegir una | «No se pudo iniciar sesión» + Reintentar | [ ] |
| 5 | Marcar entrada | Tocar «Entrada» con conexión | Tótem «Enviando...» → «Marcaje aceptado»; aviso «Entrada registrada»; aparece en el historial | [ ] |
| 6 | Marcar salida | Tocar «Salida» después de una entrada | Igual que el caso 5, con tipo Salida | [ ] |
| 7 | Marcaje rechazado por el tótem | [Repetir el mismo marcaje inmediatamente — confirmar con Nicolas la regla exacta de duplicado] | Tótem «Marcaje rechazado»; aviso «El tótem rechazó el marcaje (simulado)»; no se guarda | [ ] |
| 8 | Marcación faltante (una) | [Marcar entrada habiendo dejado sin salida el día anterior] | Marcaje aceptado + diálogo «Marcación faltante» | [ ] |
| 9 | Marcación faltante (dos avisos) | [Marcar salida con una entrada del mismo día sin registrar y una salida anterior faltante] | Diálogo con los dos avisos | [ ] |
| 10 | Marcar sin internet | Modo avión y tocar «Entrada» | Fila «Sin conexión a internet»; no se guarda nada | [ ] |
| 11 | Error al guardar | [Provocar un rechazo de las reglas, por ejemplo con una cuenta sin permiso] | «No se pudo guardar el marcaje» + Reintentar; no aparece en el historial | [ ] |
| 12 | Historial vacío | Iniciar sesión con una cuenta sin marcajes | «Aún no tienes marcajes» | [ ] |
| 13 | Error al cargar el historial | [Modo avión al abrir la pantalla principal] | «No se pudo cargar el historial» + Reintentar | [ ] |
| 14 | Persistencia | Marcar, cerrar la app y volver a abrirla | El marcaje sigue en el historial y en la consola de Firestore | [ ] |
| 15 | Aislamiento de registros | Iniciar sesión con dos cuentas distintas | Cada una ve solo sus propios marcajes | [ ] |
| 16 | Cerrar sesión | Tocar el ícono de cuenta → «Cerrar sesión» | Diálogo de confirmación; al confirmar vuelve al inicio de sesión | [ ] |

Evidencia: capturas y video en [carpeta `docs/evidencias/` o enlace].
Enlace a Figma: https://www.figma.com/design/8yF3q8BoahM8vQwDeJOWb3/Reloj-control?node-id=0-1&t=QjHxCTSibs0kAhfU-1

## Aportes del equipo

| Integrante | Aporte | Cómo verificarlo |
| --- | --- | --- |
| Carolina Rehbein | Diseño en Figma, pantallas de inicio de sesión y principal, navegación, estado del tótem simulado, mensajes de éxito y error, lista del historial, creación inicial de la app en etapa de conexión a dispositivo arduino | Commits en GitHub, ramas iniciales del proyecto `ui/`, archivo de Figma |
| Nicolas Ibacache | Configuración de Firebase, login con Google, asociación cuenta ↔ número de empleado, Firestore y sus reglas, protocolo y tótem virtual, validaciones de marcaje | Commits en GitHub, `data/`, `totem/`, `firestore.rules`, `docs/backend-firestore.md` |
| Ambos | Integración de componentes, pruebas funcionales, ficha del proyecto | Pull requests [#6], [#7] y los siguientes |


## Cómo ejecutar

1. Abrir el proyecto en Android Studio (AGP 8.13.1, JDK 17, minSdk 24).
2. El SHA-1 de la máquina debe estar registrado en el proyecto Firebase y
   `app/google-services.json` debe estar actualizado.
3. En el emulador, agregar una cuenta Google (Ajustes → Cuentas).
4. Esa cuenta debe existir en Firestore como `empleados/<correo en minúsculas>` con el
   campo `numeroEmpleado`.

Tests de la lógica del tótem (JVM, sin emulador): `./gradlew test`.

## Privacidad

No se guardan datos biométricos. Solo se registra la cuenta Google, el número de
empleado y la fecha, hora y tipo de cada marcaje (Ley N° 21.719 de protección de datos
personales).
