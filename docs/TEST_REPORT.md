# Informe de pruebas

- **Versión:** 0.6.0
- **Fecha:** 2026-12-24. Las pruebas automáticas se repitieron todas; las revisiones manuales conservan su fecha original
- **Dispositivo:** emulador `sdk_gphone64_x86_64`, Android 16 (API 36). **No se probó en ningún teléfono real.**
- **Audio de prueba:** archivos sintéticos generados por `tools/generate_test_audio.py`. No se usó música del usuario.

## Resumen de la compilación final

| Conjunto | Ejecutadas | Correctas | Fallidas | Omitidas |
|---|---|---|---|---|
| Unitarias `:domain` | 26 | 26 | 0 | 0 |
| Unitarias `:dsp` | 26 | 26 | 0 | 0 |
| Unitarias `:integrations` (servidor simulado) | 23 | 23 | 0 | 0 |
| Unitarias `:dlna` (equipo simulado) | 6 | 6 | 0 | 0 |
| Instrumentadas `:data` | 18 | 18 | 0 | 0 |
| Instrumentadas `:playback` | 38 | 17 | 0 | 21 |
| Instrumentadas `:app` | 46 | 46 | 0 | 0 |
| Servicios reales (`LiveProvidersTest`, 2026-12-23) | 2 | 1 | **1** | 0 |
| Lint | — | 0 errores | — | 35 avisos |

- **Omitidas:** 20 combinan una prueba con un formato al que no se aplica. La otra es ALAC, sin decodificador en el emulador.
- **Avisos de lint:** casi todos señalan versiones más nuevas. Los demás son los contenedores de los widgets, que fijan su tamaño y no sobran, el servicio exportado ([motivo](SECURITY.md#riesgos-aceptados)), un recurso sin uso y una mejora de estilo.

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

## Pantalla de bloqueo y sesión multimedia

| Prueba | Resultado | Evidencia | Fecha | Observaciones | Estado |
|---|---|---|---|---|---|
| Datos publicados en Android | Carátula de 300 px o más, título, artista, álbum, duración y progreso, en una sola sesión | `LockScreenTest` | 2026-12-24 | | Correcta |
| Botones externos | Pausa, reproducir, siguiente, anterior y desplazarse | `LockScreenTest` | 2026-12-24 | Teclas simuladas | Correcta |
| Tarjeta de la pantalla de bloqueo | Carátula de fondo, título, artista, progreso y tres controles | Revisión manual | 2026-12-24 | Android 16 no dibuja el álbum | Correcta |
| Audífonos y Bluetooth reales | — | — | — | Requiere hardware | **No verificada** |
| Marca sin carátula y corrección en vivo | — | — | — | Implementadas, sin prueba propia | **No verificada** |

## Salidas de audio

| Prueba | Resultado | Evidencia | Fecha | Observaciones | Estado |
|---|---|---|---|---|---|
| Buscar un equipo DLNA y enviarle la música | Suena desde el mismo punto y al volver continúa | `NetworkOutputTest`, `InterfaceTest` | 2026-12-24 | Equipo simulado en el emulador, con búsqueda por la red | Correcta |
| Cola, pausa, saltos, volumen y mandos del equipo | Se reflejan en ambos sentidos | `NetworkOutputTest` | 2026-12-24 | Equipo simulado | Correcta |
| Formato no admitido y equipo que desaparece | Se avisa; al perderse, queda en pausa en el teléfono | `NetworkOutputTest` | 2026-12-24 | Equipo simulado | Correcta |
| Servidor de archivos y respuestas maliciosas | Solo atiende al equipo elegido; rechaza direcciones ajenas y DTD | `DlnaTest` | 2026-12-24 | | Correcta |
| Selector de salida y ajustes de Bluetooth de Android | Se abren | Revisión manual | 2026-12-24 | Emulador, sin equipos vinculados | Correcta |
| Echo con Alexa, altavoz Bluetooth o equipo DLNA reales | — | — | — | Requiere hardware | **No verificada** |

## Apariencia

| Prueba | Resultado | Evidencia | Fecha | Observaciones | Estado |
|---|---|---|---|---|---|
| Contraste | Suficiente en los 7 temas y en 3.000 combinaciones al azar | `AppearanceTest` | 2026-12-24 | Sobre fondo liso | Correcta |
| Crear, aplicar y eliminar un tema | Según lo esperado | `InterfaceTest` | 2026-12-24 | | Correcta |
| Tema claro, portada de fondo, transparencia y horizontal | Se leen bien | Revisión manual | 2026-12-24 | Sin medir la fluidez en un teléfono | Correcta |

## Widgets

| Prueba | Resultado | Evidencia | Fecha | Observaciones | Estado |
|---|---|---|---|---|---|
| Enlazar los seis y seguir a la música | Título, portada y estado al día | `WidgetTest` | 2026-12-24 | | Correcta |
| Botones | Pausan, reanudan y cambian de pista | `WidgetTest`, revisión manual | 2026-12-24 | | Correcta |
| Colores del tema | Cambian con el tema elegido | `WidgetTest` | 2026-12-24 | | Correcta |
| Tamaños mínimo, normal y grande | Ningún texto ni botón queda cortado | `WidgetTest`, revisión visual | 2026-12-24 | | Correcta |
| Añadir desde Ajustes | Android pide confirmación y lo coloca | `InterfaceTest`, revisión manual | 2026-12-24 | Pantalla de inicio de Google | Correcta |
| Reproducir con la aplicación cerrada | Continúa la última cola por donde iba | Revisión manual, sin proceso previo | 2026-12-24 | | Correcta |
| One UI y otras pantallas de inicio, consumo | — | — | — | Requiere un teléfono | **No verificada** |

## Modos de reproducción

| Prueba | Resultado | Evidencia | Fecha | Observaciones | Estado |
|---|---|---|---|---|---|
| Cambiar entre los tres modos | Se recuerda y no corta la música | `InterfaceTest`, `RepositoriesTest` | 2026-12-24 | Vertical y horizontal revisados | Correcta |
| Letras | Línea activa y corrección de ±0,25 s | `InterfaceTest`, revisión manual | 2026-12-24 | Archivo de prueba con tres líneas | Correcta |
| Espectro | Cada tono sube su barra; se vacía en pausa | `SpectrumTest`, `PlaybackTest` | 2026-12-24 | | Correcta |
| Guía de ecualización | Señala el exceso, calla con una mezcla equilibrada y el aviso desaparece al corregir | `BalanceGuideTest`, `PlaybackTest`, revisión visual | 2026-12-24 | Señales sintéticas; sin probar con música comercial ni en un teléfono | Correcta |
| Espectro y señal | REFERENCE entrega los mismos bytes con el espectro activo | `FormatTest` con WAV | 2026-12-24 | | Correcta |
| Batería, memoria y fluidez | — | — | — | Requiere un teléfono | **No verificada** |

## Spotify

| Prueba | Resultado | Evidencia | Fecha | Observaciones | Estado |
|---|---|---|---|---|---|
| PKCE, renovación, permiso retirado, búsqueda y errores | Según lo esperado | `SpotifyWebApiTest` | 2026-12-24 | Servidor simulado | Correcta |
| Funciones según la cuenta | Sin reproducción a demanda, solo reproducir y pausar | `SpotifyStateTest` | 2026-12-24 | Solo la regla, sin cuentas reales | Correcta |
| Credenciales | Cifradas; se borran al desconectar | `RepositoriesTest` | 2026-12-24 | | Correcta |
| Sin configurar y sin conectar | Se explican y no afectan a lo local | `InterfaceTest`, revisión manual | 2026-12-24 | La segunda, con un identificador ficticio y sin iniciar sesión | Correcta |
| Abrir el navegador y volver a la app | Distingue rechazo, código no válido y estado ajeno, y muestra el motivo | Revisión manual con respuestas simuladas | 2026-12-24 | Client ID real, sin iniciar sesión | Correcta |
| Reproductor: aleatorio, repetición, favorito, cola, menú y añadir a playlist | Según lo esperado | `SpotifyLibraryTest`, `SpotifyWebApiTest`, `SpotifyStateTest` | 2026-12-24 | Cuenta y servidor simulados; sin probar con Spotify real | Correcta |
| Biblioteca: playlists, canciones, álbumes, permiso que falta y playlist ajena | Según lo esperado | `SpotifyLibraryTest`, `SpotifyWebApiTest` | 2026-12-24 | Cuenta y servidor simulados | Correcta |
| Inicio de sesión real y conexión | Funciona | Informe del usuario en su teléfono | 2026-12-24 | Sin detalle de cada control | Parcial |
| Biblioteca con una cuenta real | — | — | — | Requiere volver a dar permiso | **No verificada** |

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
| Descarga pública de la 0.6.0 | Tamaño y SHA-256 iguales a los del APK probado | `curl` sin sesión | 2026-12-24 | | Correcta |
| Descarga pública de la 0.5.0 | Tamaño y SHA-256 iguales a los del APK probado | `curl` sin sesión | 2026-12-24 | | Correcta |
| Descarga pública de la 0.4.0 | Tamaño y SHA-256 iguales a los del APK probado | `curl` sin sesión | 2026-12-24 | | Correcta |
| Descarga pública de la 0.3.0 | Tamaño y SHA-256 iguales a los del APK probado | `curl` sin sesión | 2026-12-24 | Una primera descarga llegó cortada; la segunda, completa | Correcta |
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
| Debug 0.6.0 | Se instala y pasa las 46 pruebas de la aplicación | `adb install -r`, suite `:app` | 2026-12-24 | | Correcta |
| Release 0.6.0 | Se instala, abre, reproduce y actualiza los widgets | Copia firmada con la clave de depuración | 2026-12-24 | El APK entregado no está firmado | Correcta |
| Debug 0.5.0 | Se instala y pasa las 41 pruebas de la aplicación | `adb install -r`, suite `:app` | 2026-12-24 | | Correcta |
| Release 0.5.0 | Se instala, abre, busca equipos y cambia de tema | Copia firmada con la clave de depuración | 2026-12-24 | El APK entregado no está firmado. No se probó DLNA con esta variante | Correcta |
| Debug 0.3.0 | Se instala y abre | `adb install -r` | 2026-12-24 | | Correcta |
| Release 0.3.0 | Se instala, abre, reproduce y cambia de modo | Copia firmada con la clave de depuración | 2026-12-24 | El APK entregado no está firmado | Correcta |

## Fallos encontrados y resueltos

- **Widgets que retenían los avisos de Android (0.6.0):** con la cola vacía, cada uno esperaba 4 s y retrasaba los demás avisos a la aplicación. Ahora solo espera el primero, al arrancar.
- **Volumen DLNA perdido al conectar (0.5.0):** un cambio en ese instante no llegaba al equipo.
- **Fondos de gris medio ilegibles (0.5.0):** ni el texto claro ni el oscuro contrastaban; la paleta ahora ajusta también el fondo.
- **DSP sin efecto en FLAC y 24 bits:** Media3 omite los procesadores con salida float. Resuelto con `DspAudioSink`.
- **Aleatorio incompleto:** podía saltarse canciones.
- **Botón «Volver a las etiquetas originales» fuera de la pantalla:** la cabecera de edición ahora es fija.
- **Release no compilaba con App Remote (0.3.0):** faltaba una regla de R8 para Jackson, opcional en ese SDK.
- **Mandos fuera de la vista en horizontal (0.3.0):** el selector de fuente pasó a la cabecera.
- **Prueba de edición inestable:** el teclado tapaba «Guardar» en el momento de pulsar, y el título modificado hacía fallar otras tres. Tras sincronizarla, pasó 10 de 10 repeticiones.
