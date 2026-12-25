# Arquitectura

## Módulos

```mermaid
graph TD
    app[":app"] --> ui[":ui"]
    app --> data[":data"]
    app --> playback[":playback"]
    app --> integrations[":integrations"]
    app --> spotify[":spotify"]
    spotify --> domain
    spotify --> integrations
    app --> domain[":domain"]
    ui --> domain
    data --> domain
    data --> integrations
    playback --> domain
    playback --> dsp[":dsp"]
    playback --> dlna[":dlna"]
    integrations --> domain
    dsp --> domain
```

| Módulo | Tipo | Responsabilidad |
|---|---|---|
| `:domain` | JVM | Modelos, contratos, coincidencia de metadatos, LRC, duplicados, registro de escuchas, filtro de carpetas, versiones |
| `:dsp` | JVM | Filtros, dinámica y motor de procesamiento; sin Android |
| `:integrations` | JVM | Clientes HTTP de los proveedores, de GitHub y de la Web API de Spotify, límites y errores |
| `:dlna` | JVM | Búsqueda SSDP, mando UPnP y servidor local de archivos; sin dependencias |
| `:data` | Android | Room, DataStore, escáner, portadas, repositorios |
| `:playback` | Android | Servicio Media3, sesión multimedia, salida de audio con DSP |
| `:spotify` | Android | Inicio de sesión oficial y mando de la aplicación de Spotify (App Remote) |
| `:ui` | Android | Pantallas Compose y ViewModels |
| `:app` | Android | Punto de entrada y configuración |

## Decisiones

- **La interfaz solo conoce `:domain`.** No importa Media3, Room ni OkHttp.
- **Menos módulos que en la propuesta inicial:** se crean cuando tienen contenido real, no vacíos.
- **`:dsp` e `:integrations` son JVM puros:** sus pruebas corren sin dispositivo.
- **Media3 `UnstableApi`** se usa solo en `:playback`, con versión fijada. Actualizar Media3 exige repetir `FormatTest`.
- **Inyección con Hilt;** estado con `StateFlow`.

## Navegación

- **Barra:** Inicio, Biblioteca, lo que suena, Audio Lab y Ajustes. En horizontal, los mismos elementos en un lateral.
- **Transiciones** (`Motion.kt`): entre secciones, hacia el lado que ocupan; los detalles entran por la derecha; el reproductor, desde abajo.

## Pantalla «Reproduciendo»

- **Fuente:** biblioteca local o Spotify. **Modo**, solo en local: portada, letras o espectro. Ambos se guardan en DataStore (`PlayerPreferences`).
- **Letras:** `LyricsPanel` es el mismo componente en este modo y en la pantalla completa; `LyricsViewModel` no se duplica.
- **Espectro:** solo se calcula mientras se ve. Ver [motor de audio](AUDIO_ENGINE.md#espectro).

## Widgets

- **Código:** `ui/widget`. `Widgets` observa el mismo `PlaybackController` que las pantallas; no hay otra sesión ni otro reproductor.
- **Tecnología:** `RemoteViews` del sistema, sin dependencias añadidas.
- **Dibujo:** `WidgetPainter` genera la pintura y los círculos con semillas fijas y la paleta del tema. Solo se repite si cambian la portada, el tema o el tamaño.
- **Consumo:** sin widgets colocados no hay trabajo. El progreso se actualiza cada 10 s, solo si suena y la pantalla está encendida.
- **Alcance:** música local. Spotify solo está enlazado mientras la aplicación está a la vista.

## Dos fuentes separadas

| | Biblioteca local | Spotify |
|---|---|---|
| Contrato | `PlaybackController` | `SpotifyPlayer`, `SpotifyCatalog` |
| Suena en | `PlaybackService` (Media3 y DSP) | La aplicación de Spotify |
| Cola y sesión multimedia | De Tonmeister | De Spotify |
| Mini reproductor y botón central | Sí | No |

- **Único punto en común:** al iniciar una, se pausa la otra, para que nunca suenen a la vez.
- **Enlace con Spotify:** existe mientras es la fuente elegida y la aplicación está a la vista.

## Salidas de audio

| | Bluetooth, cable y USB | Equipo DLNA |
|---|---|---|
| Quién cambia la salida | Android, desde su propio selector | `AudioOutputs` |
| Qué recibe | El sonido ya procesado | El archivo original |
| Ecualizador y espectro | Sí | No |
| Spotify | Sí | No; tiene Spotify Connect |

- **`DlnaPlayer`** envuelve a ExoPlayer, que queda en pausa y conserva la cola, el aleatorio y la repetición. La `MediaSession` es la misma: solo cambia el reproductor que tiene detrás.
- **Seguimiento:** se pregunta al equipo cada segundo, porque no todos avisan de sus cambios. Sus propios mandos también se reflejan.
- **Si el equipo deja de responder,** la reproducción vuelve al teléfono en pausa.
- **Echo:** Amazon no admite DLNA en ellos. Mostrar Tonmeister dentro de Alexa exigiría una skill certificada y un servidor propio.

## Temas

- **El usuario elige cinco colores** (`AppTheme`); `Palette` calcula los demás y corrige los que no contrastan.
- **`TmColors`** es estado de Compose: cambiar de tema redibuja la interfaz sin reiniciarla.
- **Fondo con portada:** solo de la biblioteca local. Las de Spotify no se pueden alterar.

## Pantalla de bloqueo

- **Una sola `MediaSession`,** la de `PlaybackService`. Media3 publica con ella la notificación, la pantalla de bloqueo, los audífonos y Bluetooth.
- **`SessionArtwork`** entrega la carátula; sin ella, la marca.
- **Correcciones de metadatos o portada:** llegan a la sesión sin cortar la música.
- **Qué se dibuja lo decide Android.** La tarjeta de Android 16 enseña título y artista; el álbum se publica, pero no lo muestra.

## Flujo de reproducción

```mermaid
sequenceDiagram
    participant UI
    participant C as PlaybackController
    participant S as PlaybackService
    participant E as ExoPlayer
    participant D as DspAudioSink
    participant A as AudioTrack
    UI->>C: play(pistas, índice)
    C->>S: MediaController (solo ids)
    S->>S: resuelve ids en la biblioteca
    S->>E: elementos y reproducción
    E->>D: PCM decodificado
    D->>A: PCM procesado
```

Los controladores externos envían identificadores, no rutas: el servicio solo abre archivos de la biblioteca.

## Errores

- Un archivo dañado, ausente, sin permiso o sin decodificador se avisa y se salta, con un máximo de 10 saltos seguidos.
- Los fallos de red son valores (`Remote.Failure`), no excepciones.
- Si una fuente no puede leerse, sus canciones no se dan por eliminadas.
