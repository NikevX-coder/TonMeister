# Seguridad y privacidad

## Permisos

| Permiso | Motivo |
|---|---|
| `READ_MEDIA_AUDIO` | Leer la música |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `WAKE_LOCK` | Reproducir en segundo plano |
| `INTERNET` | Servicios opcionales y búsqueda de actualizaciones |
| `ACCESS_NETWORK_STATE`, `RECEIVE_BOOT_COMPLETED` | Los añade WorkManager, que ejecuta el escaneo |

## Medidas

- **Archivos del usuario:** solo lectura. Las correcciones viven en la base de datos.
- **Red:** solo HTTPS; las redirecciones no pueden bajar a HTTP y las respuestas tienen tamaño máximo.
- **Clave de TheAudioDB:** la aporta el usuario y se cifra con AES-256-GCM y Android Keystore. No se guarda en la caché ni en el código.
- **Imágenes recibidas:** se validan y recodifican antes de guardarlas.
- **Actualizaciones:** solo se aceptan enlaces al propio repositorio, y Android rechaza un APK firmado con otra clave.
- **Imágenes elegidas:** se usa el selector de fotos de Android, sin permiso para leer la galería.
- **Copias de seguridad de Android:** desactivadas.
- **Sin analíticas, cuentas ni publicidad.**

## Riesgos aceptados

- **El servicio de reproducción está exportado,** porque el sistema y los audífonos lo necesitan. Otra app del dispositivo podría controlar la reproducción, pero solo con ids de la biblioteca. Lint lo señala.
- **La clave de TheAudioDB viaja en la URL,** porque así lo exige su API.
- **No se ha hecho una auditoría de seguridad externa.**

## Firma

`keystore.properties` y los almacenes de claves están excluidos de Git. El proyecto no contiene ni genera claves de producción.
