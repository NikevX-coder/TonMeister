# Cambios

## 0.1.0 — 2026-12-23

Primera versión funcional, sin publicar.

### Añadido

- Biblioteca local con MediaStore y carpetas elegidas, listas, favoritos, historial y duplicados.
- Reproducción en segundo plano con Media3 y recuperación de la cola.
- Audio Lab: motor DSP de 64 bits, perfiles, medidores y diagnóstico.
- Corrección de metadatos, portadas y letras sincronizadas.
- MusicBrainz, Cover Art Archive, LRCLIB y TheAudioDB, desactivados de fábrica.
- Barra lateral en horizontal.

### Corregido durante las pruebas

- **El DSP no actuaba en FLAC ni en audio de 24 bits.**
- El modo aleatorio podía saltarse canciones.
- Las pistas sin decodificador avanzaban en silencio, sin aviso.
- Un archivo dañado mostraba un error genérico.
- Los FLAC aparecían como PCM.
- El reproductor reaparecía al volver a una sección.
- No se avisaba al retirar el permiso con la biblioteca ya cargada.
- La cabecera de edición se ocultaba al desplazarse.
- MusicBrainz: el álbum prioriza los resultados y una espera breve se reintenta una vez.
