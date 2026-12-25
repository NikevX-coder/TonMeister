# Seguridad y privacidad

## Permisos

| Permiso | Motivo |
|---|---|
| `READ_MEDIA_AUDIO` | Leer la música |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `WAKE_LOCK` | Reproducir en segundo plano |
| `INTERNET` | Servicios opcionales, Spotify, búsqueda de actualizaciones y equipos DLNA |
| `ACCESS_WIFI_STATE` | Mantener la Wi-Fi activa mientras un equipo DLNA lee el archivo |
| `ACCESS_NETWORK_STATE`, `RECEIVE_BOOT_COMPLETED` | Los añade WorkManager, que ejecuta el escaneo |

## Medidas

- **Archivos del usuario:** solo lectura. Las correcciones viven en la base de datos.
- **Red:** solo HTTPS, salvo con equipos DLNA (ver riesgos); las redirecciones no pueden bajar a HTTP y las respuestas tienen tamaño máximo.
- **Clave de TheAudioDB:** la aporta el usuario y se cifra con AES-256-GCM y Android Keystore. No se guarda en la caché ni en el código.
- **Cuenta de Spotify:** se entra en la página o aplicación de Spotify; la contraseña no pasa por Tonmeister. Se usa PKCE, sin secreto de cliente.
- **Credenciales de Spotify:** cifradas con AES-256-GCM y Android Keystore. «Desconectar Spotify» las borra. El permiso se retira del todo en la página de la cuenta de Spotify.
- **Permisos de la cuenta de Spotify:** controlar la reproducción, leer la biblioteca, las playlists y la cola, y añadir canciones a playlists. Solo se escribe en la cuenta cuando el usuario marca un favorito o elige una playlist.
- **Datos de Spotify:** ni resultados ni imágenes se guardan en disco.
- **Imágenes recibidas:** se validan y recodifican antes de guardarlas.
- **Actualizaciones:** solo se aceptan enlaces al propio repositorio, y Android rechaza un APK firmado con otra clave.
- **Imágenes elegidas:** se usa el selector de fotos de Android, sin permiso para leer la galería.
- **Copias de seguridad de Android:** desactivadas.
- **Búsqueda de equipos DLNA:** solo al abrir el selector de salida o repetirla. No envía datos del usuario.
- **Servidor de archivos para DLNA:** existe solo mientras se usa un equipo. Atiende únicamente a su dirección, con enlaces aleatorios a la pista actual y la anterior; no da acceso al resto de la biblioteca.
- **Respuestas de los equipos DLNA:** solo se aceptan de direcciones privadas y del equipo que respondió, con tamaño máximo y sin DTD.
- **Widgets:** sus receptores no están exportados. El título y la portada quedan visibles en la pantalla de inicio.
- **Sin analíticas, cuentas propias ni publicidad.**

## Riesgos aceptados

- **DLNA viaja sin cifrar ni autenticar** dentro de la red local, porque el estándar no lo contempla. Quien controle esa red podría ver o alterar lo que se envía al equipo. La aplicación lo avisa y el resto de su tráfico sigue exigiendo HTTPS.
- **El servicio de reproducción está exportado,** porque el sistema y los audífonos lo necesitan. Otra app del dispositivo podría controlar la reproducción, pero solo con ids de la biblioteca. Lint lo señala.
- **La actividad que recibe la respuesta de Spotify está exportada,** porque la abre el navegador. Se comprueban `state` y PKCE antes de aceptar un código.
- **App Remote se descarga por HTTPS** de las versiones oficiales de Spotify en GitHub, sin verificar su huella en la compilación.
- **La clave de TheAudioDB viaja en la URL,** porque así lo exige su API.
- **No se ha hecho una auditoría de seguridad externa.**

## Firma

`keystore.properties` y los almacenes de claves están excluidos de Git. El proyecto no contiene ni genera claves de producción.
