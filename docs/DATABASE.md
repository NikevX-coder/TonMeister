# Base de datos

Room, archivo `tonmeister.db`, **versión 4**. Los esquemas de cada versión están en `data/schemas`.

```mermaid
erDiagram
    artists ||--o{ tracks : interpreta
    albums ||--o{ tracks : contiene
    artworks |o--o{ tracks : ilustra
    artworks |o--o{ albums : ilustra
    artworks |o--o{ artists : ilustra
    artworks |o--o{ metadata_overrides : ilustra
    artworks ||--o{ group_artworks : ilustra
    tracks ||--o| metadata_overrides : corrige
    tracks ||--o| favorites : marca
    tracks ||--o| lyrics : tiene
    tracks ||--o{ playback_history : registra
    playlists ||--o{ playlist_tracks : ordena
    tracks ||--o{ playlist_tracks : aparece
    tracks ||--o{ queue_items : espera
    audio_profiles ||--o{ audio_bands : define
    provider_cache {
        text provider PK
        text cacheKey PK
        text body
        int expiresAt
    }
```

## Reglas

- **`track_view`** reúne los metadatos efectivos: primero la corrección, después la etiqueta original. Solo muestra pistas disponibles.
- **Un archivo ausente no se borra:** queda con `available = 0` y recupera favoritos, listas e historial si reaparece en la misma ruta.
- **Las imágenes** se guardan en disco; la base conserva su ruta y su SHA-256 para no repetirlas.
- **`group_artworks`** guarda la imagen elegida para un álbum, artista, género, carpeta o lista. Sin ella se usa la portada de una pista del grupo.
- **Las carpetas excluidas** se tratan como archivos ausentes: se ocultan sin perder nada.
- **Los ajustes y la posición de la cola** están en DataStore, no en Room.

## Migraciones

| Paso | Cambio |
|---|---|
| 1 → 2 | `audio_profiles`, `audio_bands` |
| 2 → 3 | `lyrics`, `provider_cache` |
| 3 → 4 | `group_artworks`; `track_view` incorpora la imagen elegida del álbum |

No hay migración destructiva: si faltara una, la app fallaría en lugar de borrar datos. `MigrationTest` comprueba el recorrido completo.
