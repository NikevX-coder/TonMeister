# Informe de entrega

**Versión 0.3.0 · 2026-12-24 · sin publicar.** La parte local funciona en el emulador. El usuario confirmó que Spotify se conecta en su teléfono; la biblioteca de Spotify aún no se ha probado con una cuenta real.

## Terminado

- Biblioteca local, carpetas elegidas, listas, favoritos, historial y duplicados.
- Reproducción en segundo plano, cola, aleatorio, repetición y recuperación.
- Audio Lab completo, con los modos NORMAL, ADVANCED y REFERENCE.
- Corrección de metadatos, letras sincronizadas y caché.
- Interfaz vertical y horizontal, con la identidad visual 2, botón central y transiciones.
- **0.3.0:** pantalla de bloqueo mejorada y modos de portada, letras y espectro.
- Biblioteca limitada a carpetas elegidas e imagen propia para cada grupo.

## Parcial

- **Spotify:** implementado y compilado. Probados con simulación la Web API, la biblioteca, el cifrado y las reglas de cada cuenta. El usuario confirmó la conexión. **Sin probar:** la biblioteca con una cuenta real y cada control por separado.
- **Servicios en línea:** implementados y probados con un servidor simulado. Ver las [pruebas reales](API_INTEGRATIONS.md#estado-de-las-pruebas-reales-2026-12-23).
- **Buscar actualizaciones:** comprobado con la versión publicada; falta el paso por el navegador en un teléfono.
- **ALAC:** se reconoce, pero solo suena si el dispositivo trae decodificador.
- **REFERENCE:** no altera las muestras, pero no garantiza salida bit-perfect.

## Pendiente

- Pruebas en teléfono, Bluetooth, DAC USB y llamada real.
- Medición de batería y CPU en un teléfono.
- Firma de producción.
- Logotipo oficial de Spotify, condiciones de uso y política de privacidad.
- Discord: solo investigado.

## Compilaciones

| APK | Ubicación | Tamaño | Firma |
|---|---|---|---|
| Debug | `app/build/outputs/apk/debug/app-debug.apk` | 81,2 MB | Clave de depuración |
| Release | `app/build/outputs/apk/release/app-release-unsigned.apk` | 6,0 MB | **Sin firmar: no se instala** |

SHA-256:

- Debug: `d5da2160fde1d2b1023171b5ccb3d7c076d4dcbe708ecc7df1bb5d1af866ecbc` (compilado con Client ID de Spotify)
- Release: `0d4e549e3aca156b5550f0db619338bafb25d5495e09dfec9a3284b8d67affd1`

## Pruebas

- **Unitarias:** 63 de 63 correctas.
- **Instrumentadas:** 65 correctas, 0 fallidas, 21 omitidas.
- **Servicios reales (2026-12-23):** 1 correcta y 1 fallida, por el filtro de la red.
- **Dispositivo verificado:** solo el emulador Android 16. Detalle en el [informe de pruebas](TEST_REPORT.md).

## Limitaciones conocidas

- Con el DSP activo puede haber una discontinuidad breve entre pistas continuas.
- El limitador mide picos de muestra, no picos reales.
- Las dependencias se fijaron en versiones compatibles con `compileSdk` 36; hay versiones más nuevas.

## Próximas tareas

1. Instalar el APK Debug en un teléfono con Android 15 o superior y escuchar.
2. Volver a dar permiso a Spotify y probar su biblioteca con una cuenta Premium y otra gratuita.
3. Crear la clave de firma siguiendo la [guía](BUILD_GUIDE.md#firmar-la-versión-release).
4. Definir `tonmeister.contact` antes de distribuir.

El código está en un [repositorio público de GitHub](https://github.com/NikevX-coder/TonMeister). El APK publicado sigue siendo el 0.2.0, en el [repositorio público de versiones](https://github.com/NikevX-coder/TonMeister-Releases/releases/tag/v0.2.0).
