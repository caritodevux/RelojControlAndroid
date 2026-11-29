# Contexto del proyecto: Reloj Control (Android)

> Archivo pensado para que cualquier asistente o herramienta (Claude, Antigravity, etc.) retome el trabajo sin perder contexto.
> Colócalo en `docs/CONTEXTO.md` dentro del repositorio y actualízalo cuando cambien las decisiones.
> Redactado el 28/11/2026 a partir de la ficha del docente, el código de `master` y las capturas de Figma.

## 1. Qué es

App Android (Kotlin, vistas XML) para registrar la asistencia de trabajadores: inicio de sesión con Google, marcaje de entrada y salida con fecha y hora, e historial personal. Curso de Aplicaciones IoT / Android (Inacap). No se usa hardware físico en esta etapa, pero el diseño debe permitir integrar después un Arduino Uno con módulo Bluetooth HC-05.

- Repositorio: `caritodevux/RelojControlAndroid`
- Rama de trabajo: `master`. La ficha también enlaza una rama `demo-sin-hardware`, que no se revisó para este documento.
- Paquete: `com.example.relojcontrolandroid`

## 2. Equipo y responsabilidades

| Integrante | Rol | Responsable de |
| --- | --- | --- |
| Carolina Rehbein | Frontend / UI | Pantallas XML, navegación, avisos de éxito y error, lista del historial, visualización del estado del dispositivo simulado |
| Nicolas Ibacache | Backend | Firebase (Auth + Firestore), asociación cuenta ↔ número de empleado, reglas de seguridad, guardado y lectura de marcajes, comunicación simulada con el tótem, protocolo de comandos, validaciones de duplicados y secuencias |

Regla de trabajo: quien modifique la interfaz no debe cambiar la lógica de backend (y viceversa) sin avisar. La UI debe conectarse a la lógica mediante puntos claros (funciones o interfaces), no mezclar ambas cosas.

## 3. Alcance (según la ficha)

Funciona hoy en Android, sin hardware:

1. Login con Google (Firebase Authentication).
2. Pantalla principal con identificación del trabajador y número de empleado (asociado a su cuenta; no se escribe en cada marcaje).
3. Botones «Marcar entrada» y «Marcar salida». Cada intento muestra un mensaje de éxito o de error.
4. Historial del trabajador: día, hora y tipo (entrada o salida). Persistente en Cloud Firestore; cada trabajador solo ve sus registros.
5. Respuesta simulada del tótem (OK o ERROR), indicando claramente que no hay hardware conectado.

Futuro (solo diseñado, no se implementa ahora): Arduino Uno + HC-05 por Bluetooth clásico (serial). La app enviaría número de empleado y tipo de operación; Arduino respondería aceptado o rechazado.

## 4. Ajustes obligatorios del docente (revisión del 27/11/2026)

Compromiso: **04/12/2026**. Evidencia: app en emulador o dispositivo, login, registro de entrada y salida, persistencia en Firebase, historial, y comandos con respuestas simuladas. Repositorio con aportes individuales de ambos.

1. Capa de comunicación simulada con el microcontrolador (enviar comandos y recibir éxito o error), con una representación gráfica de la idea futura (puede ser un mockup).
2. Definir explícitamente el formato de comandos y respuestas para el Bluetooth futuro.
3. Validaciones que eviten marcaciones duplicadas o secuencias incorrectas (por ejemplo, dos entradas seguidas).
4. Reglas de seguridad de Firebase para que cada trabajador acceda solo a sus registros.
5. Comportamiento definido ante errores de conexión, autenticación y almacenamiento.
6. Revisar el cronograma: secuencia coherente entre hitos y dependencias (más granularidad).

## 5. Hitos de la ficha (a revisar)

| Hito | Fecha | Observación |
| --- | --- | --- |
| H1 Diseño y pantallas | 30/11 | Está fechado **después** de H2, H3 y H4, que dependen de él. Reordenar. |
| H2 Login Google + Firestore | 27/11 | |
| H3 Entrada/salida e historial | 25/11 | |
| H4 Simulación del marcado | 25/11 | |
| H5 Prueba funcional y demostración | 27/11 | |

## 6. Estado actual del código

**Interfaz nueva (28/11/2026):** se implementó el diseño de Figma en Material 3. Archivos principales:
`ui/InicioActivity`, `ui/MarcadoActivity`, `ui/MarcajeAdapter`, layouts `activity_inicio`, `activity_marcado` e `item_historial`,
iconos `ic_*.xml` exportados de Figma, y paleta en `colors.xml` / `themes.xml`.
La UI habla con la lógica solo a través de `data/MarcajeRepository` (contrato). Hoy usa `FakeMarcajeRepository` (datos de prueba);
para conectar Firebase y el tótem simulado hay que implementar esa interfaz y asignarla en `Servicios.repositorio`.
Con una pulsación larga sobre el logo se cambia el escenario de prueba para ver cada estado (error de login, tótem que rechaza, sin conexión, etc.).
No se compiló fuera de Android Studio: verificar el build antes de entregar.

**Firebase y tótem (29/11/2026):** `GoogleAuthManager` hace el login con Google (Credential Manager + Firebase Auth) y los datos van a **Realtime Database**
(`usuarios/<uid>/asistencias/<id>`). Nicolas implementó en `totem/` el protocolo App–Tótem, `TotemVirtual`, `ReglasMarcaje` y `ServicioMarcaje`.
La UI los usa a través de `data/FirebaseMarcajeRepository` (se elige con `Servicios.USAR_FIREBASE`): `ServicioMarcaje` consulta el último marcaje, envía `MARCA` al tótem virtual
y, si responde OK, guarda en Firebase con sus observaciones. El número de empleado se lee de `usuarios/<uid>/numeroEmpleado` (formato `EMP-XXXX`); sin ese dato, el login muestra «Cuenta no asociada».
Reglas de la UI: la secuencia se reinicia cada día; solo se bloquea repetir el mismo tipo el mismo día. Las marcaciones faltantes se muestran como aviso al marcar.
Pendientes: decidir Realtime Database o Cloud Firestore (la ficha y un comentario de `RepositorioMarcajes` mencionan Firestore), revisar reglas de seguridad en la consola,
y definir si el tiempo de espera del tótem virtual con Firebase (6 s) se mantiene frente a los 3 s del protocolo.

**Código previo (`master` original):** versión con Bluetooth directo y sin Firebase. Sigue en el proyecto (`MainActivity`, `ResultadoMarcajeActivity`) pero ya no es la pantalla de entrada.

- `MainActivity.kt`: campo de ID editable (con valor por defecto), botón de conexión Bluetooth, botón de marcar con confirmación, envío de la trama `MARCA:<id>\n` por RFCOMM.
- `ResultadoMarcajeActivity.kt`: muestra siempre «solicitud enviada». No existe estado de error.
- No hay pantalla de login ni de historial, ni dependencias de Firebase.
- Layouts: `Button`, `EditText` y `TextView` planos, con colores y textos escritos a mano.
- Problema: `AndroidManifest.xml` usa `Theme.AppCompat.DayNight.DarkActionBar`, así que el tema Material 3 definido en `themes.xml` no se aplica. Debe usarse `@style/Theme.RelojControlAndroid`.
- Build: AGP 9.5.1, compileSdk/targetSdk 37, minSdk 24, Java 11. Antes de cambiar versiones, comprobar compatibilidad con el Android Studio del laboratorio.

## 7. Diseño de interfaz (Figma: "Reloj control")

Dos pantallas y 14 estados hechos con Material Design 3. Paleta (Coolors): azul noche `#2D3142`, azul pizarra `#4F5D75`, gris `#BFC0C0`, blanco y naranja `#EF8354` (acento en la etiqueta «Simulado»). Botones de acción rellenos con el azul pizarra; botones desactivados en gris claro. En Figma, los colores están en la colección de variables «Tema Reloj». El logo es un marcador de posición.

**Pantalla 1: Inicio de sesión (`activity_inicio`)**
- Logo centrado, texto «Inicia sesión con tu cuenta» y botón tonal con icono de persona y la etiqueta «Inicia sesión».

**Pantalla 2: Marcado + historial (`activity_marcado`)**
- Logo pequeño arriba; saludo «Hola, usuario» y subtítulo «Selecciona si quieres marcar entrada o salida».
- Dos botones tonales con icono: «Salida» (izquierda) y «Entrada» (derecha).
- Sección «Historial» con icono de reloj y una lista: icono, tipo (Entrada o Salida) y «hora - fecha» (ejemplo: `8:00 AM - 27 nov 2026`).

**Decisión tomada:** la ficha habla de tres pantallas y de un botón «Ver historial», pero el historial queda integrado en la pantalla principal (no hay pantalla ni botón aparte). Explicarlo al docente en la entrega.

## 8. Pendientes de UI

Hecho en el diseño de Figma y en el código de la UI:
- [x] Número de empleado de solo lectura, botón de cuenta con cierre de sesión (con confirmación).
- [x] Tarjeta del tótem simulado con los estados Inactivo, Enviando, OK y ERROR.
- [x] Mensajes de éxito y error por marcaje, estados de error de login, conexión y guardado.
- [x] Botones activados o desactivados según el último marcaje.
- [x] Historial con estado de carga, vacío y con error.
- [x] Mockup del flujo futuro (App → Bluetooth → Arduino → respuesta), en Figma.

Pendiente:
- [ ] Verificar que compila y se ve como el diseño en emulador o teléfono.
- [ ] Reemplazar el logo provisional (`ic_logo_placeholder.xml`) por el logo real.
- [x] Conectar Firebase y el tótem virtual: `FirebaseMarcajeRepository` (login con Google, historial, guardado y reglas de marcaje de `totem/`).
- [ ] Agregar a Figma el aviso de «marcación faltante» y actualizar «Sin marcajes» (ahora ambos botones quedan activos si no hay marcajes de hoy).
- [ ] Definir con Nicolas el orden tótem → guardado (afecta qué muestra la tarjeta cuando falla el guardado).
- [ ] Si se usa el botón oficial de Google, revisar los lineamientos de marca.
- [ ] Quitar la ayuda de pruebas (pulsación larga del logo) antes de la entrega final, si se prefiere.

## 9. Convenciones técnicas

- Kotlin, vistas XML con `ConstraintLayout`, componentes Material 3 (`MaterialButton` relleno, `MaterialCardView` outlined, `Chip` assist, `RecyclerView` para el historial).
- Todos los textos en `res/values/strings.xml`; colores en `colors.xml` y `themes.xml` (con variante `values-night`), sin colores escritos en los layouts.
- Accesibilidad: `contentDescription` en iconos y objetivos táctiles de al menos 48dp.
- Mensajes y textos de la interfaz en español.
- No subir `google-services.json` con claves ni credenciales al repositorio sin revisar su contenido.

## 10. Por definir

- Formato exacto de comandos y respuestas del protocolo Bluetooth (responsable: Nicolas). No inventarlo desde la UI.
- Estructura de las colecciones de Firestore y reglas de seguridad (responsable: Nicolas).
- Cronograma corregido (ambos).
