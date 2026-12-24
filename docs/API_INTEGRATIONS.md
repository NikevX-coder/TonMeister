# Servicios externos

Los de metadatos son opcionales, se activan por separado en Ajustes y vienen **desactivados**.

| Servicio | Uso | Clave | Límite aplicado |
|---|---|---|---|
| [MusicBrainz](https://musicbrainz.org/doc/MusicBrainz_API) | Grabaciones y álbumes | No | 1 petición cada 1,1 s |
| [Cover Art Archive](https://musicbrainz.org/doc/Cover_Art_Archive/API) | Portadas | No | 1 petición por segundo |
| [LRCLIB](https://lrclib.net/docs) | Letras | No | 1 petición cada 0,5 s |
| [TheAudioDB](https://www.theaudiodb.com/free_music_api) | Fotos de artistas | Del usuario | 1 petición cada 2,1 s |

## Actualizaciones

- **Origen:** [versiones de GitHub](https://docs.github.com/rest/releases/releases) del repositorio indicado en `tonmeister.repository` (`gradle.properties`).
- **Cuándo:** solo al pulsar «Buscar actualizaciones». No envía datos de la biblioteca.
- **Qué se ofrece:** la versión más alta, si supera a la instalada, no es un borrador e incluye un APK del mismo repositorio. Admite versiones preliminares.
- **Descarga:** la hace el navegador; la app no pide permiso para instalar paquetes.
- **Repositorio de descargas:** [TonMeister-Releases](https://github.com/NikevX-coder/TonMeister-Releases), público y solo con los APK. La consulta es anónima: no se incluye un token, porque se podría extraer del APK.
- **Límite de GitHub sin cuenta:** 60 consultas por hora y dirección IP.

## Spotify

| Herramienta oficial | Uso |
|---|---|
| [App Remote SDK](https://developer.spotify.com/documentation/android) 0.8.0 | Reproducir, pausar, saltar, desplazarse, aleatorio, repetición, añadir a la cola, guardar la canción, estado, carátula y capacidades |
| [Authentication Library](https://github.com/spotify/android-auth) 5.0.0 | Inicio de sesión con PKCE; permisos `app-remote-control`, `user-library-read`, `playlist-read-private`, `playlist-read-collaborative`, `user-read-playback-state` (cola), `playlist-modify-private` y `playlist-modify-public` (añadir a una playlist) |
| [Web API](https://developer.spotify.com/documentation/web-api) | Buscar canciones, artistas y álbumes; álbumes de un artista y pistas de un álbum; playlists, canciones y álbumes guardados; leer la cola; añadir una canción a una playlist |

- **Configuración:** [guía de compilación](BUILD_GUIDE.md#configurar-spotify).
- **Cuenta:** la Web API ya no informa del plan. Se usa la capacidad «reproducción a demanda» de App Remote. Sin ella, o mientras no se conoce, solo se ofrece reproducir y pausar, y las canciones se abren en Spotify.
- **Errores:** sin instalar, sin sesión, sin permiso, sin conexión, versión antigua y enlace perdido se distinguen. Un enlace perdido se reintenta 3 veces.
- **Playlists de otras personas:** en modo de desarrollo Spotify no entrega sus canciones, solo las de las propias o colaborativas. Se pueden reproducir o abrir en Spotify.
- **Cola:** Spotify permite leerla y añadir al final, no ordenarla, quitar canciones ni elegir «Reproducir a continuación».
- **Enlace obligatorio:** sus normas piden que títulos y portadas enlacen con Spotify. Está en el menú de cada canción y en la cabecera de cada playlist o álbum.
- **Lo que no hace, por las normas de Spotify:** pasar por el DSP, mostrar letras de LRCLIB o un espectro, mezclar colas, ni recortar o animar sus carátulas.

**Límites que conviene conocer antes de distribuir:**

- **Modo de desarrollo:** el titular necesita Premium y solo pueden usarla las cuentas añadidas, con un máximo de 5. Ampliarlo exige la aprobación de Spotify.
- **La [política](https://developer.spotify.com/policy)** restringe el uso comercial y la integración con contenido de otros servicios. Conviene confirmar con Spotify que admite un reproductor que también ofrece biblioteca local.
- **Falta** el logotipo oficial de Spotify en la atribución; hoy es texto. También unas condiciones de uso y una política de privacidad propias.

## Comportamiento de los servicios de metadatos

- **Se envía** el título, el artista y, en MusicBrainz, el álbum. Nunca el archivo.
- **Coincidencias:** se puntúan título, artista, álbum, duración y versión. El título solo nunca basta.
- **Metadatos:** nada cambia hasta que el usuario elige un candidato.
- **Letras:** se guardan solas únicamente con una coincidencia segura; si no, elige el usuario.
- **Caché:** en Room, con caducidad. Si la red falla, se usa la copia caducada.
- **Cuotas:** se respeta `Retry-After`. Una espera de hasta 3 s se reintenta una sola vez.
- **Errores diferenciados:** desactivado, sin conexión, tiempo agotado, cuota, respuesta no válida, no disponible y clave no válida.

## Antes de distribuir

- **`tonmeister.contact`** en `gradle.properties` está vacío. MusicBrainz pide un contacto en el User-Agent.
- **TheAudioDB** exige citar la fuente y una suscripción de pago para publicar en tiendas de aplicaciones.
- **Las letras** pueden tener derechos de autor: revisa las condiciones aplicables a tu caso.

## Estado de las pruebas reales (2026-12-23)

- **MusicBrainz:** respondió correctamente en 2 consultas. En varias más devolvió «servidor ocupado» (503).
- **LRCLIB:** 20 resultados, con coincidencia segura.
- **Cover Art Archive:** la descarga **no se completó** en la prueba final. El servicio redirige a `archive.org`, y la red usada presentó para ese dominio un certificado de un filtro de contenidos («MSP Filtering»). El cliente lo rechazó, que es lo correcto. Falta repetirla en una red sin ese filtro.
- **TheAudioDB:** búsqueda directa correcta con la clave pública de prueba; no se probó desde la app.
- **GitHub (2026-12-24):** una copia 0.1.9 detectó la 0.2.0, y la 0.2.0 indica que está al día.
- **Repetir:** `.\gradlew.bat :integrations:test "-Ptonmeister.live" --tests "*Live*"`
