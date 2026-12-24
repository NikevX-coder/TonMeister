![Tonmeister](docs/brand/tonmeister-wordmark.svg)

# Tonmeister

*High Fidelity Music Experience.* Reproductor de música local para Android con motor DSP propio.

- **Desarrollado por:** BlackNoise. Inc
- **Versión del código:** 0.2.0, preliminar. La última publicada es la 0.1.0
- **Requisitos:** Android 15 (API 35) o superior
- **Tecnología:** Kotlin, Jetpack Compose, Media3, Room, Hilt

## Descargar

**[Descargar Tonmeister 0.1.0 (APK, 79 MB)](https://github.com/NikevX-coder/TonMeister/releases/download/v0.1.0/Tonmeister-0.1.0-debug.apk)** · [Todas las versiones](https://github.com/NikevX-coder/TonMeister/releases)

- **Acceso:** el repositorio es privado. Inicia sesión en GitHub con una cuenta que tenga permiso; si no, verás un error 404.
- **Instalación:** abre el APK en el teléfono y permite instalar aplicaciones de ese origen.
- **Compilación Debug,** firmada con una clave de desarrollo. Una futura versión con firma de producción exigirá desinstalar esta, y se perderán listas, favoritos e historial.
- **Probada solo en un emulador** con Android 16.
- **SHA-256:** `69ebc43252211df649659cba65876715675627226c0427919288f61777be3b18`

## Qué hace

- **Biblioteca:** todo el dispositivo o solo las carpetas que elijas; imagen propia para álbumes, artistas, géneros, carpetas y listas; escaneo incremental, álbumes, artistas, géneros, carpetas, listas, favoritos, historial y duplicados.
- **Reproducción:** segundo plano, notificación y pantalla bloqueada, cola editable, aleatorio, repetición y recuperación de la última cola.
- **Audio Lab:** preamplificación, ecualizador gráfico de 10 bandas y paramétrico de 8, paso alto y bajo, graves, anchura estéreo, compresor, limitador, perfiles, medidores y diagnóstico de la salida.
- **Metadatos y letras:** correcciones que no tocan el archivo, letras incorporadas o sincronizadas, y consultas opcionales a MusicBrainz, Cover Art Archive, LRCLIB y TheAudioDB.

- **Actualizaciones:** consulta manual de las versiones publicadas en GitHub. **Requiere que sean públicas.**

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

Requiere JDK 17 o superior y el SDK de Android 36. Detalles en la [guía de compilación](docs/BUILD_GUIDE.md).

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
