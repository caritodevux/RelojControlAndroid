# Referencia: conexión Bluetooth con el tótem (HC-05)

La primera versión de la app (`MainActivity` y `ResultadoMarcajeActivity`) se conectaba
directo a un módulo HC-05 por Bluetooth clásico. Esas pantallas se eliminaron porque ya no
están en el flujo (login → `MarcadoActivity`) y no usaban el protocolo acordado.
Quedan aquí los datos útiles para cuando se conecte el Arduino real. El código original
sigue en el historial de git (commit `0ccfc57` y siguientes).

## Cómo se conectaba

1. Permisos en `AndroidManifest.xml`:
   - Android 11 o anterior: `BLUETOOTH` y `BLUETOOTH_ADMIN` (con `android:maxSdkVersion="30"`).
   - Android 12 o superior: `BLUETOOTH_CONNECT`, que además se pide en tiempo de ejecución.
2. Si el Bluetooth está apagado, se pide encenderlo con `BluetoothAdapter.ACTION_REQUEST_ENABLE`.
3. Se busca el módulo entre los dispositivos **ya vinculados** con nombre `HC-05` o `HC-06`
   (el usuario lo vincula antes desde los ajustes del teléfono).
4. Se abre un socket RFCOMM con el UUID del perfil serie (SPP):
   `00001101-0000-1000-8000-00805F9B34FB`.
5. `socket.connect()` y la escritura se hacen en un hilo aparte (bloquean); el resultado
   vuelve a la pantalla con `runOnUiThread`.
6. Al salir se cierran el `outputStream` y el socket.

## Qué cambia con la versión actual

- La versión antigua enviaba `MARCA:<id>\n` y no esperaba respuesta: daba el marcaje por
  hecho apenas se escribía en el socket.
- El protocolo actual (`totem/ProtocoloTotem.kt`) envía `MARCA|N|EMP-1042|E\n` y espera
  `OK|N|...` o `ERR|N|CODIGO` como máximo 3 segundos.
- Para el Arduino real basta con una clase `CanalBluetooth` que implemente `CanalTotem`
  (escribir la línea en el socket y leer líneas de respuesta en un hilo) y pasarla a
  `ServicioMarcaje` con `validarEnApp = true`, porque el Arduino no tiene la base de datos.
  El resto de la app no cambia.
