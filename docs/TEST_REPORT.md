# Informe de pruebas

- **Versión:** 0.2.0
- **Fecha:** 2026-12-24. Las pruebas automáticas se repitieron todas; las revisiones manuales conservan su fecha original
- **Dispositivo:** emulador `sdk_gphone64_x86_64`, Android 16 (API 36). **No se probó en ningún teléfono real.**
- **Audio de prueba:** archivos sintéticos generados por `tools/generate_test_audio.py`. No se usó música del usuario.

## Resumen de la compilación final

| Conjunto | Ejecutadas | Correctas | Fallidas | Omitidas |
|---|---|---|---|---|
| Unitarias `:domain` | 18 | 18 | 0 | 0 |
| Unitarias `:dsp` | 17 | 17 | 0 | 0 |
| Unitarias `:integrations` (servidor simulado) | 12 | 12 | 0 | 0 |
| Instrumentadas `:data` | 16 | 16 | 0 | 0 |
| Instrumentadas `:playback` | 38 | 17 | 0 | 21 |
| Instrumentadas `:app` | 20 | 20 | 0 | 0 |
| Servicios reales (`LiveProvidersTest`, 2026-12-23) | 2 | 1 | **1** | 0 |
| Lint | — | 0 errores | — | 20 avisos |

- **Omitidas:** 20 combinan una prueba con un formato al que no se aplica. La otra es ALAC, sin decodificador en el emulador.
- **Avisos de lint:** 19 señalan versiones más nuevas y 1 el servicio exportado ([motivo](SECURITY.md#riesgos-aceptados)).

## Reproducción

| Prueba | Resultado | Evidencia | Fecha | Observaciones | Estado |
|---|---|---|---|---|---|
| MP3, AAC, Vorbis, Opus, FLAC, WAV | Se decodifican y pasan por el DSP | `FormatTest`: +6,00 dB medidos (+6,05 en Vorbis) al pedir +6 | 2026-12-23 | FLAC hasta 24 bits / 192 kHz | Correcta |
| ALAC | No se reproduce | `un_formato_sin_decodificador_se_avisa` | 2026-12-23 | La app avisa y salta la pista | Correcta, con límite |
| Archivo dañado o borrado | Se avisa y se salta | `PlaybackTest` | 2026-12-23 | | Correcta |
| Sin metadatos y duplicados | Se muestran y se detectan | `ScannerTest`, `DomainTest` | 2026-12-23 | | Correcta |
| Cambio de pista | Sin muestras perdidas ni añadidas | `FormatTest` | 2026-12-23 | Medido con FLAC 16/44,1 | Correcta |
| Cola, aleatorio y repetición | Según lo esperado | `PlaybackTest` | 2026-12-23 | | Correcta |
| Segundo plano y notificación | Continúa sonando | Revisión manual | 2026-12-23 | | Correcta |
| Llamada entrante | Pausa y reanuda | Llamada simulada | 2026-12-23 | Falta con una llamada real | Parcial |

## Audio

| Prueba | Resultado | Evidencia | Fecha | Observaciones | Estado |
|---|---|---|---|---|---|
| EQ neutro y REFERENCE | Muestras idénticas | `DspEngineTest`, `FormatTest` con WAV | 2026-12-23 | Hasta la entrada de `AudioTrack` | Correcta |
| Ganancias y preamplificación | Coinciden con lo pedido | `DspEngineTest` | 2026-12-23 | | Correcta |
| Recorte y limitador | No supera el techo | `DspEngineTest` | 2026-12-23 | Pico de muestra, no pico real | Correcta |
| Cambio de frecuencia de muestreo | El filtro se recalcula | `DspAudioProcessorTest`, `PlaybackTest` | 2026-12-23 | | Correcta |
| CPU | 4,39 % de un núcleo a 192 kHz | `DspEngineTest` | 2026-12-23 | Equipo de escritorio | Parcial |
| Cambio de dispositivo, Bluetooth, DAC USB | — | — | — | Requiere hardware | **No verificada** |
| Calidad sonora percibida | — | — | — | Requiere escucha real | **No verificada** |

## Biblioteca

| Prueba | Resultado | Evidencia | Fecha | Observaciones | Estado |
|---|---|---|---|---|---|
| Escaneo inicial, incremental y borrados | Conserva favoritos e historial | `ScannerTest` | 2026-12-23 | | Correcta |
| Permiso revocado | La biblioteca no se borra y se avisa | `ScannerTest`, revisión manual | 2026-12-23 | | Correcta |
| Carpeta elegida | Añade un archivo invisible para MediaStore y lo reproduce | Revisión manual | 2026-12-23 | | Correcta |
| Migraciones 1 → 4 | Conservan los datos | `MigrationTest` | 2026-12-24 | También al instalar 0.2.0 sobre 0.1.0 | Correcta |
| Solo carpetas elegidas | Oculta el resto y lo recupera con sus favoritos | `ScannerTest`, `InterfaceTest`, `LibraryAndUpdatesTest` | 2026-12-24 | | Correcta |
| Imagen de grupos | Portada por defecto, cambio y restauración | `ScannerTest`; cambio con el selector de fotos, manual | 2026-12-24 | Manual solo en un álbum | Correcta |
| Recuperación de la cola | Se restaura | `RepositoriesTest`, revisión manual | 2026-12-23 | | Correcta |

## Servicios externos

| Prueba | Resultado | Evidencia | Fecha | Observaciones | Estado |
|---|---|---|---|---|---|
| Sin conexión, tiempo agotado, caída, respuesta no válida, cuota, caché | Se distinguen | `ProvidersTest` | 2026-12-23 | Servidor simulado | Correcta |
| Varias coincidencias | Decide el usuario | `RepositoriesTest` | 2026-12-23 | | Correcta |
| Modo sin conexión en la app | Reproduce y muestra «Sin conexión a Internet» | Revisión manual | 2026-12-23 | | Correcta |
| LRCLIB real | 20 resultados | `LiveProvidersTest` | 2026-12-23 | | Correcta |
| MusicBrainz real | Correcta 2 veces; otras, 503 | `LiveProvidersTest` | 2026-12-23 | Depende de la carga del servicio | Parcial |
| Cover Art Archive real | Conexión rechazada | `LiveProvidersTest` | 2026-12-23 | Un filtro de la red intercepta `archive.org` | **Fallida por la red** |
| TheAudioDB real | Respuesta válida | Consulta directa | 2026-12-23 | No probada desde la app | Parcial |
| Buscar actualizaciones | Una copia 0.1.9 detecta la 0.2.0; la 0.2.0 indica que está al día. Descarta borradores y enlaces ajenos | `ProvidersTest`, revisión manual con la versión publicada | 2026-12-24 | | Correcta |
| Descargar e instalar una actualización | La descarga pública coincide en SHA-256 y se instala sobre la anterior | `curl` y `adb install -r` | 2026-12-24 | No se probó el paso por el navegador del teléfono | Parcial |
| Aplicar desde la app un resultado real | — | — | — | Solo con datos simulados | **No verificada** |

## Interfaz

| Prueba | Resultado | Evidencia | Fecha | Observaciones | Estado |
|---|---|---|---|---|---|
| Navegación, mini reproductor, reproductor y rotación | Según lo esperado | `InterfaceTest` | 2026-12-23 | | Correcta |
| Letra, ecualizador, listas, búsqueda y edición | Según lo esperado | `InterfaceTest` | 2026-12-23 | | Correcta |
| Botón central, búsqueda flotante, carpetas y Acerca de | Según lo esperado | `InterfaceTest` | 2026-12-24 | | Correcta |
| Transiciones | Sección y reproductor | Revisión manual a cámara lenta | 2026-12-24 | La fluidez en un teléfono no se midió | Parcial |
| Icono, arranque, notificación y logotipo | Coinciden con los SVG | Revisión manual | 2026-12-24 | El logotipo usa la letra del sistema, no Montserrat | Correcta |
| Estados vacíos y errores | Se muestran | `InterfaceTest` | 2026-12-23 | | Correcta |
| Lector de pantalla y tabletas | — | — | — | | **No verificada** |

## APK

| Prueba | Resultado | Evidencia | Fecha | Observaciones | Estado |
|---|---|---|---|---|---|
| Debug | Se instala sobre la 0.1.0 y abre | `adb install -r` | 2026-12-24 | | Correcta |
| Release | Se instala, abre y reproduce | Copia firmada con la clave de depuración | 2026-12-24 | El APK entregado no está firmado | Correcta |

## Fallos encontrados y resueltos

- **DSP sin efecto en FLAC y 24 bits:** Media3 omite los procesadores con salida float. Resuelto con `DspAudioSink`.
- **Aleatorio incompleto:** podía saltarse canciones.
- **Botón «Volver a las etiquetas originales» fuera de la pantalla:** la cabecera de edición ahora es fija.
- **Prueba de edición inestable:** el teclado tapaba «Guardar» en el momento de pulsar, y el título modificado hacía fallar otras tres. Tras sincronizarla, pasó 10 de 10 repeticiones.
