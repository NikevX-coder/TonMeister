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
- **Requiere un repositorio público.** Uno privado responde 404 y la app indica que no hay versiones disponibles. No se incluye un token, porque se podría extraer del APK.
- **Límite de GitHub sin cuenta:** 60 consultas por hora y dirección IP.

## Comportamiento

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
- **GitHub (2026-12-24):** desde la app, el repositorio propio respondió 404 por ser privado. Con un repositorio público de ejemplo se detectó y mostró la versión nueva.
- **Repetir:** `.\gradlew.bat :integrations:test "-Ptonmeister.live" --tests "*Live*"`
