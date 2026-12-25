![Tonmeister](docs/brand/tonmeister-wordmark-v2.svg)

# Tonmeister

*High Fidelity Music Experience.* Reproductor de música local para Android con motor DSP propio y Spotify como fuente aparte.

- **Desarrollado por:** BlackNoise. Inc
- **Versión del código:** 0.6.0, preliminar
- **Requisitos:** Android 15 (API 35) o superior
- **Tecnología:** Kotlin, Jetpack Compose, Media3, Room, Hilt

## Descargar

**[Descargar Tonmeister 0.6.0 (APK, 82 MB)](https://github.com/NikevX-coder/TonMeister-Releases/releases/download/v0.6.0/Tonmeister-0.6.0-debug.apk)** · [Todas las versiones](https://github.com/NikevX-coder/TonMeister-Releases/releases)

- **Acceso:** la descarga es pública. El código está en este repositorio, también público.
- **Instalación:** abre el APK en el teléfono y permite instalar aplicaciones de ese origen.
- **Compilación Debug,** firmada con una clave de desarrollo. Una futura versión con firma de producción exigirá desinstalar esta, y se perderán listas, favoritos e historial.
- **Probada en un emulador** con Android 16. La biblioteca y los mandos nuevos de Spotify aún no se han probado con una cuenta real, ni las salidas con un Echo, altavoces o equipos DLNA reales, ni los widgets en un teléfono.
- **Spotify en modo de desarrollo:** solo pueden conectarse las cuentas autorizadas por el desarrollador, con un máximo de 5.
- **SHA-256:** `11baa3f7e9a1923de25f70cd46a6d632d380dacc3568f87e6e182abe261e9ee2`

## Qué hace

- **Biblioteca:** todo el dispositivo o solo las carpetas que elijas; imagen propia para álbumes, artistas, géneros, carpetas y listas; escaneo incremental, álbumes, artistas, géneros, carpetas, listas, favoritos, historial y duplicados.
- **Reproducción:** segundo plano, notificación y pantalla bloqueada, cola editable, aleatorio, repetición y recuperación de la última cola.
- **Pantalla de bloqueo, audífonos y Bluetooth:** carátula, título, artista, álbum, progreso y controles, según lo que muestre cada sistema.
- **Reproduciendo:** tres modos, que se recuerdan: portada, letras sincronizadas y espectro de frecuencias con guía de ecualización.
- **Spotify (requiere configuración):** búsqueda, biblioteca, cola y control de su aplicación, que es la que suena. Sin DSP, letras ni espectro.
- **Audio Lab:** preamplificación, ecualizador gráfico de 10 bandas y paramétrico de 8, paso alto y bajo, graves, anchura estéreo, compresor, limitador, perfiles, medidores y diagnóstico de la salida.
- **Salidas:** altavoces, audífonos y Echo con Alexa por Bluetooth, y equipos DLNA de la red. Los equipos DLNA reciben el archivo original, sin ecualizador.
- **Apariencia:** siete temas y los que crees, fondo liso, degradado o con la portada, y transparencias.
- **Widgets:** seis para la pantalla de inicio, tres con bordes de pintura y tres circulares, con los colores del tema.
- **Metadatos y letras:** correcciones que no tocan el archivo, letras incorporadas o sincronizadas, y consultas opcionales a MusicBrainz, Cover Art Archive, LRCLIB y TheAudioDB.
- **Actualizaciones:** consulta manual de las versiones publicadas en GitHub.

La reproducción local no necesita Internet. Los servicios en línea vienen **desactivados**.

## Formatos

| Formato | Reconocido | Decodificado en el emulador API 36 | Pasa por el DSP |
|---|---|---|---|
| MP3, AAC (M4A y ADTS), Ogg Vorbis, Opus | Sí | Sí | Sí |
| FLAC 16/44,1, 24/96 y 24/192 | Sí | Sí | Sí |
| WAV 16 y 24 bits | Sí | Sí | Sí |
| ALAC | Sí | **No**: no hay decodificador; la app avisa y salta la pista | Solo si el dispositivo lo decodifica |

La decodificación depende de los códecs de cada dispositivo.

## Compilar

```powershell
.\gradlew.bat assembleDebug
```

Requiere JDK 17 o superior y el SDK de Android 36. Spotify queda deshabilitado hasta indicar un [Client ID propio](docs/BUILD_GUIDE.md#configurar-spotify). Detalles en la [guía de compilación](docs/BUILD_GUIDE.md).

## Documentación

- [Auditoría del entorno](docs/ENVIRONMENT_AUDIT.md)
- [Arquitectura](docs/ARCHITECTURE.md)
- [Motor de audio](docs/AUDIO_ENGINE.md)
- [Base de datos](docs/DATABASE.md)
- [Servicios externos](docs/API_INTEGRATIONS.md)
- [Seguridad y privacidad](docs/SECURITY.md)
- [Informe de pruebas](docs/TEST_REPORT.md)
- [Informe de entrega](docs/DELIVERY_REPORT.md)
- [Hoja de ruta](docs/ROADMAP.md)
- [Cambios](docs/CHANGELOG.md)
