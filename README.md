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
