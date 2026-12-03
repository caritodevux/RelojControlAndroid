# Backend: Firestore, reglas y manejo de errores

Responsable: Nicolas Ibacache. Código: `data/FirebaseMarcajeRepository.kt` y paquete `totem/`.

## Base de datos

Se usa **solo Cloud Firestore** (Realtime Database ya no se usa).

| Ruta | Campos | Quién escribe |
| --- | --- | --- |
| `empleados/<correo>` | `numeroEmpleado` (texto, `EMP-1042`), `nombre` (opcional) | Jefatura, a mano en la consola |
| `usuarios/<uid>/marcajes/<id>` | `idEmpleado`, `correo`, `tipo` (`E` o `S`), `instante` (ms), `fecha`, `hora`, `observaciones`, `registradoEn` (hora del servidor) | La app, al marcar |

**Asociación cuenta ↔ número de empleado.** Es una tabla fija que se controla internamente:
por cada cuenta de la demostración se crea en la consola un documento en `empleados` cuyo
id es el correo **en minúsculas** (por ejemplo `juan.perez@gmail.com`) con el campo
`numeroEmpleado` = `EMP-1042`. Si la cuenta no está en la tabla, el login termina en
«Cuenta no asociada» y se cierra la sesión.

## Reglas de seguridad

Están en `firestore.rules` (raíz del repositorio) y se pegan en
*Consola de Firebase > Firestore Database > Reglas*. Resumen:

- Cada trabajador solo puede leer **su** ficha de `empleados` (la de su correo).
- Cada trabajador solo puede leer y **crear** marcajes en `usuarios/<su uid>/marcajes`.
- El `idEmpleado` del marcaje debe ser el de su ficha: no puede marcar por otra persona.
- `tipo` solo puede ser `E` o `S`; `registradoEn` debe ser la hora del servidor.
- Ningún marcaje se puede editar ni borrar desde la app.
- `empleados` no se puede modificar desde la app.

## Orden de un marcaje

1. **Consulta** el último marcaje directo del servidor (`ServicioMarcaje` → `ultimoMarcaje`).
2. **Tótem:** envía `MARCA|N|EMP-1042|E` al tótem virtual y espera la respuesta como máximo
   **3 s** (igual que el protocolo con el Arduino real). El tótem revisa duplicados y secuencia.
3. **Guardado:** solo si el tótem responde `OK`, se guarda el marcaje en Firestore con sus
   observaciones (marcaciones faltantes).

Por este orden, si el guardado falla después de un `OK`, la tarjeta del tótem muestra que
respondió OK, pero el marcaje **no queda registrado** y la pantalla muestra el error de
guardado para que el trabajador lo intente de nuevo.

## Comportamiento ante errores

| Caso | Qué pasa | Qué ve el trabajador |
| --- | --- | --- |
| Sin internet al iniciar sesión | Falla Google o la lectura de `empleados` | «Sin conexión» |
| Cuenta no está en `empleados` | Se cierra la sesión | «Cuenta no asociada» |
| Error de Google / Firebase Auth | No se inicia sesión | Error de inicio de sesión |
| Sin internet al marcar | Falla el paso 1; no se envía nada al tótem ni se guarda nada en el teléfono | «Sin conexión» (se rechaza) |
| Firestore no responde en 8 s | Se trata como falta de red | «Sin conexión» |
| Tótem no responde en 3 s | `TIMEOUT` | «Sin respuesta del tótem» |
| Tótem rechaza (duplicado, secuencia, ocupado) | No se guarda | Mensaje del tótem |
| Reglas rechazan el guardado (permiso) | No se guarda | Error al guardar |
| Sin internet al cargar historial | — | Historial con error |

La app usa caché solo en memoria: **no** guarda marcajes en el teléfono para subirlos más
tarde. Sin internet el marcaje se rechaza.

Caso límite: si la red se corta justo durante el guardado (después de una lectura exitosa)
y Firestore no confirma en 8 s, se muestra «Sin conexión», pero Firestore puede terminar de
enviarlo si vuelve la red mientras la app sigue abierta. En ese caso aparece en el historial
y un nuevo intento del mismo tipo es rechazado como duplicado, así que no se duplican registros.
