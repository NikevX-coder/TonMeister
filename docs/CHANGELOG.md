# Cambios

## 0.6.0 — sin publicar

### Añadido

- **Widgets con bordes de pintura:** Pincelada, Salpicadura y Pintura fresca.
- **Widgets con bordes circulares:** Disco, Órbita y Cápsula.
- Todos muestran la portada, controlan la música local y usan los colores del tema. Funcionan con la aplicación cerrada.
- **Ajustes › Widgets:** vista previa de cada uno y botón para añadirlo a la pantalla de inicio.

### Cambiado

- **Tipografía Inter** en lugar de Manrope en toda la aplicación, incluida en el APK (licencia OFL). Los widgets usan la del sistema, porque Android no carga ahí fuentes propias.

## 0.5.0 — 2026-12-24

### Añadido

- **Selector de salida** en el reproductor y en Ajustes: altavoces, audífonos y Echo con Alexa por Bluetooth, y equipos DLNA de la red local.
- **Reproducción en equipos DLNA:** cola, progreso, pausa, saltos y volumen del equipo desde Tonmeister. Al volver, sigue por donde iba.
- **Apariencia:** siete temas, uno de ellos claro, y hasta 20 propios con cinco colores a elegir.
- **Fondo y transparencias:** liso, degradado o la portada desenfocada; paneles y barras translúcidos; resplandores opcionales.

### Cambiado

- Los tonos de texto y los intermedios se calculan a partir del tema para que siempre haya contraste. El tema original conserva los suyos.

## 0.4.0 — 2026-12-24

### Añadido

- **Guía de ecualización en el espectro:** resalta las bandas que sobresalen de forma sostenida, con su frecuencia, y propone cuánto bajar y dónde.
- **Reproductor de Spotify a la par del local:** aleatorio, repetición, favorito, cola, menú de la canción y vista horizontal.
- **Menú de las canciones de Spotify:** añadir a la cola o a una playlist, ir al álbum o al artista.

### Cambiado

- «Buscar en Spotify» y «Abrir en Spotify» salen de la pantalla de reproducción. La búsqueda sigue en Inicio y Biblioteca; el enlace a Spotify, que sus normas exigen, queda en el menú de la canción.
- **Permisos de Spotify:** ver la cola y añadir a playlists exige volver a dar permiso una vez.

## 0.3.0 — 2026-12-24

### Añadido

- **Modos en «Reproduciendo»:** portada con animación ambiental, letras sincronizadas y espectro de frecuencias con sensibilidad ajustable. La elección se recuerda.
- **Spotify como fuente aparte:** inicio de sesión oficial, búsqueda y control de su aplicación. Requiere configurar un Client ID.
- **Biblioteca de Spotify:** playlists, canciones y álbumes guardados. Las cuentas ya conectadas deben volver a dar permiso una vez.
- **Acceso rápido Local / Spotify** en Inicio y Biblioteca. La búsqueda y la barra inferior siguen la fuente elegida.
- **Buscar letra** desde el aviso de «Sin letra».

### Cambiado

- **Rediseño completo:** logotipo e icono nuevos y paleta obsidiana, grafito, plata y cian. El violeta queda para la marca y el espectro, y el dorado, para la calidad del archivo.
- **Inicio** abre con una portada en grande y ordena lo más escuchado. **Biblioteca** pasa a cuadrículas con filtros. Géneros, artistas y listas cambian de imagen con una pulsación larga.
- **Reproductor:** portada protagonista, letra grande con la línea actual iluminada y espectro de cian a violeta con marcas de pico. La cola pasa a la cabecera.
- **Ajustes** se agrupa en paneles y los controles deslizantes son más finos.
- **Tipografía Manrope** en toda la aplicación, incluida en el APK (licencia OFL).
- **Pantalla de bloqueo, audífonos y Bluetooth:** la sesión publica también género y año, usa la marca si falta la carátula y recoge las correcciones sin cortar la música.
- **Letra sincronizada:** al saltar a otro punto, la línea actual queda siempre a la vista.

## 0.2.0 — 2026-12-24

### Añadido

- **Identidad visual:** icono, icono monocromo, pantalla de arranque, notificación y logotipo a partir de los SVG de `docs/brand`.
- **Botón central** con la portada y el avance de lo que suena; abre el reproductor.
- **Carpetas de la biblioteca:** permite usar solo las elegidas y ocultar el resto.
- **Imagen de álbumes, artistas, géneros, carpetas y listas:** por defecto, la portada de uno de sus discos; se puede cambiar y restaurar.
- **Buscar actualizaciones** en las versiones de GitHub.
- **Acerca de:** enlaces a GitHub y autoría de BlackNoise. Inc.

### Cambiado

- **Búsqueda:** sale de la barra y pasa a un botón flotante en Inicio y Biblioteca.
- **Transiciones** según el sentido de la navegación; el reproductor sube y baja.
- La barra marca siempre la sección actual, también al volver con «Atrás».

## 0.1.0 — 2026-12-23

Primera versión funcional, preliminar.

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
