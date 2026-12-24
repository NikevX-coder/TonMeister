# Informe de entrega

**Versión 0.1.0 · 2026-12-23.** Funciona en el emulador; falta validarla en un teléfono real.

## Terminado

- Biblioteca local, carpetas elegidas, listas, favoritos, historial y duplicados.
- Reproducción en segundo plano, cola, aleatorio, repetición y recuperación.
- Audio Lab completo, con los modos NORMAL, ADVANCED y REFERENCE.
- Corrección de metadatos, letras sincronizadas y caché.
- Interfaz vertical y horizontal.

## Parcial

- **Servicios en línea:** implementados y probados con un servidor simulado. Ver las [pruebas reales](API_INTEGRATIONS.md#estado-de-las-pruebas-reales-2026-12-23).
- **ALAC:** se reconoce, pero solo suena si el dispositivo trae decodificador.
- **REFERENCE:** no altera las muestras, pero no garantiza salida bit-perfect.

## Pendiente

- Pruebas en teléfono, Bluetooth, DAC USB y llamada real.
- Medición de batería y CPU en un teléfono.
- Firma de producción.
- Discord y Spotify: solo investigados.

## Compilaciones

| APK | Ubicación | Tamaño | Firma |
|---|---|---|---|
| Debug | `app/build/outputs/apk/debug/app-debug.apk` | 78,9 MB | Clave de depuración |
| Release | `app/build/outputs/apk/release/app-release-unsigned.apk` | 5,5 MB | **Sin firmar: no se instala** |

SHA-256:

- Debug: `69ebc43252211df649659cba65876715675627226c0427919288f61777be3b18`
- Release: `f2990c852ec1826359b8960c44b15652152d431bd65480dae72b97a2ffa65f2c`

## Pruebas

- **Unitarias:** 40 de 40 correctas.
- **Instrumentadas:** 48 correctas, 0 fallidas, 21 omitidas.
- **Servicios reales:** 1 correcta y 1 fallida, por el filtro de la red.
- **Dispositivo verificado:** solo el emulador Android 16. Detalle en el [informe de pruebas](TEST_REPORT.md).

## Limitaciones conocidas

- Con el DSP activo puede haber una discontinuidad breve entre pistas continuas.
- El limitador mide picos de muestra, no picos reales.
- Las dependencias se fijaron en versiones compatibles con `compileSdk` 36; hay versiones más nuevas.

## Próximas tareas

1. Instalar el APK Debug en un teléfono con Android 15 o superior y escuchar.
2. Crear la clave de firma siguiendo la [guía](BUILD_GUIDE.md#firmar-la-versión-release).
3. Definir `tonmeister.contact` antes de distribuir.

El código está en un repositorio privado de GitHub. El APK Debug se descarga desde [Releases](https://github.com/NikevX-coder/TonMeister/releases/tag/v0.1.0).
