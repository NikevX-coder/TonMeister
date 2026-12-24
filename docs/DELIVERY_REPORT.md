# Informe de entrega

**Versión 0.2.0 · 2026-12-24.** Funciona en el emulador; falta validarla en un teléfono real.

## Terminado

- Biblioteca local, carpetas elegidas, listas, favoritos, historial y duplicados.
- Reproducción en segundo plano, cola, aleatorio, repetición y recuperación.
- Audio Lab completo, con los modos NORMAL, ADVANCED y REFERENCE.
- Corrección de metadatos, letras sincronizadas y caché.
- Interfaz vertical y horizontal, con la identidad visual definitiva, botón central y transiciones.
- Biblioteca limitada a carpetas elegidas e imagen propia para cada grupo.

## Parcial

- **Servicios en línea:** implementados y probados con un servidor simulado. Ver las [pruebas reales](API_INTEGRATIONS.md#estado-de-las-pruebas-reales-2026-12-23).
- **Buscar actualizaciones:** comprobado con la versión publicada; falta el paso por el navegador en un teléfono.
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
| Debug | `app/build/outputs/apk/debug/app-debug.apk` | 79,4 MB | Clave de depuración |
| Release | `app/build/outputs/apk/release/app-release-unsigned.apk` | 5,6 MB | **Sin firmar: no se instala** |

SHA-256:

- Debug: `f02ad0a10716054b6bee160b70cf9c773dbd6c5d739a32cb47e4476b0f4b5186`
- Release: `f66e1c25c294e098c7275714e7e402adbbd8639e133cfe2e8f0f4fb912fdeba3`

## Pruebas

- **Unitarias:** 47 de 47 correctas.
- **Instrumentadas:** 53 correctas, 0 fallidas, 21 omitidas.
- **Servicios reales (2026-12-23):** 1 correcta y 1 fallida, por el filtro de la red.
- **Dispositivo verificado:** solo el emulador Android 16. Detalle en el [informe de pruebas](TEST_REPORT.md).

## Limitaciones conocidas

- Con el DSP activo puede haber una discontinuidad breve entre pistas continuas.
- El limitador mide picos de muestra, no picos reales.
- Las dependencias se fijaron en versiones compatibles con `compileSdk` 36; hay versiones más nuevas.

## Próximas tareas

1. Instalar el APK Debug en un teléfono con Android 15 o superior y escuchar.
2. Crear la clave de firma siguiendo la [guía](BUILD_GUIDE.md#firmar-la-versión-release).
3. Definir `tonmeister.contact` antes de distribuir.

El código está en un [repositorio público de GitHub](https://github.com/NikevX-coder/TonMeister). El APK Debug se descarga desde el [repositorio público de versiones](https://github.com/NikevX-coder/TonMeister-Releases/releases/tag/v0.2.0).
