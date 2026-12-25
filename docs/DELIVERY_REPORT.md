# Informe de entrega

**Versión 0.6.0 · 2026-12-24 · código subido; el último APK publicado es el 0.5.0.** La parte local funciona en el emulador. El usuario confirmó que Spotify se conecta en su teléfono; la biblioteca de Spotify aún no se ha probado con una cuenta real.

## Terminado

- Biblioteca local, carpetas elegidas, listas, favoritos, historial y duplicados.
- Reproducción en segundo plano, cola, aleatorio, repetición y recuperación.
- Audio Lab completo, con los modos NORMAL, ADVANCED y REFERENCE.
- Corrección de metadatos, letras sincronizadas y caché.
- Interfaz vertical y horizontal, con la identidad visual 2, botón central y transiciones.
- **0.6.0:** seis widgets, con bordes de pintura o circulares, y tipografía Inter.
- **0.5.0:** selector de salida con Bluetooth, Alexa y DLNA; temas propios, fondos y transparencias.
- **0.4.0:** guía de ecualización en el espectro y reproductor de Spotify con los mandos del local.
- **0.3.0:** pantalla de bloqueo mejorada y modos de portada, letras y espectro.
- Biblioteca limitada a carpetas elegidas e imagen propia para cada grupo.

## Parcial

- **DLNA:** implementado y probado con un equipo simulado. **Sin probar** con televisores, receptores ni altavoces reales.
- **Alexa y Bluetooth:** el selector y los ajustes de Android se abren. **Sin probar** con un Echo ni un altavoz reales.
- **Spotify:** implementado y compilado. Probados con simulación la Web API, la biblioteca, el cifrado y las reglas de cada cuenta. El usuario confirmó la conexión. **Sin probar:** la biblioteca, la cola y los mandos nuevos con una cuenta real.
- **Servicios en línea:** implementados y probados con un servidor simulado. Ver las [pruebas reales](API_INTEGRATIONS.md#estado-de-las-pruebas-reales-2026-12-23).
- **Buscar actualizaciones:** comprobado con la versión publicada; falta el paso por el navegador en un teléfono.
- **ALAC:** se reconoce, pero solo suena si el dispositivo trae decodificador.
- **REFERENCE:** no altera las muestras, pero no garantiza salida bit-perfect.
- **Widgets:** probados en la pantalla de inicio de Google, en el emulador. **Sin probar** en One UI ni en un teléfono.

## Pendiente

- Pruebas en teléfono, Bluetooth, DAC USB y llamada real.
- Medición de batería y CPU en un teléfono.
- Firma de producción.
- Logotipo oficial de Spotify, condiciones de uso y política de privacidad.
- Discord: solo investigado.

## Compilaciones

| APK | Ubicación | Tamaño | Firma |
|---|---|---|---|
| Debug | `app/build/outputs/apk/debug/app-debug.apk` | 81,8 MB | Clave de depuración |
| Release | `app/build/outputs/apk/release/app-release-unsigned.apk` | 6,7 MB | **Sin firmar: no se instala** |

SHA-256:

- Debug: `11baa3f7e9a1923de25f70cd46a6d632d380dacc3568f87e6e182abe261e9ee2` (compilado con Client ID de Spotify)
- Release: `b6359b0504318fe2aed504952c2af8267e91685e0f755fb719a0a31def82223d`

## Pruebas

- **Unitarias:** 81 de 81 correctas.
- **Instrumentadas:** 81 correctas, 0 fallidas, 21 omitidas.
- **Servicios reales (2026-12-23):** 1 correcta y 1 fallida, por el filtro de la red.
- **Dispositivo verificado:** solo el emulador Android 16. Detalle en el [informe de pruebas](TEST_REPORT.md).

## Limitaciones conocidas

- Los equipos DLNA reciben el archivo original: no se les aplica el ecualizador.
- Los Echo solo se conectan por Bluetooth, porque no admiten DLNA.
- Con el DSP activo puede haber una discontinuidad breve entre pistas continuas.
- El limitador mide picos de muestra, no picos reales.
- Las dependencias se fijaron en versiones compatibles con `compileSdk` 36; hay versiones más nuevas.

## Próximas tareas

1. Instalar el APK Debug en un teléfono con Android 15 o superior y escuchar, también con un Echo y un equipo DLNA.
2. Volver a dar permiso a Spotify y probar su biblioteca con una cuenta Premium y otra gratuita.
3. Crear la clave de firma siguiendo la [guía](BUILD_GUIDE.md#firmar-la-versión-release).
4. Definir `tonmeister.contact` antes de distribuir.

El código está en un [repositorio público de GitHub](https://github.com/NikevX-coder/TonMeister). El APK 0.5.0 está en el [repositorio público de versiones](https://github.com/NikevX-coder/TonMeister-Releases/releases/tag/v0.5.0).
