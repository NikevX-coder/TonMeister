package com.tonmeister.data.library

import com.tonmeister.data.db.AlbumEntity
import com.tonmeister.data.db.ArtistEntity
import com.tonmeister.data.db.ScanDao
import com.tonmeister.domain.library.TextNormalizer
import javax.inject.Inject

/** Asigna artista y álbum según los metadatos efectivos. Debe ejecutarse dentro de una transacción. */
class TrackLinker @Inject constructor(private val dao: ScanDao) {
    suspend fun relink(trackIds: List<Long>) {
        for (row in trackIds.chunked(500).flatMap { dao.linkRows(it) }) {
            val artistId = row.artist?.let { artistId(it) }
            val albumId = row.album?.let { title ->
                val key = albumKey(title, row.albumArtist, row.folder)
                val album = dao.album(key)
                    ?: AlbumEntity(title = title, albumArtist = row.albumArtist, albumKey = key).let { it.copy(id = dao.insertAlbum(it)) }
                if (album.artworkId == null && row.artworkId != null) dao.setAlbumArtwork(album.id, row.artworkId)
                album.id
            }
            dao.link(row.id, artistId, albumId)
        }
    }

    private suspend fun artistId(name: String): Long {
        val key = TextNormalizer.key(name)
        return dao.artistId(key) ?: dao.insertArtist(ArtistEntity(name = name, nameKey = key))
    }

    companion object {
        /** Sin artista de álbum se usa la carpeta: agrupa recopilaciones y no mezcla "Greatest Hits" ajenos. */
        fun albumKey(title: String, albumArtist: String?, folder: String): String =
            TextNormalizer.key(title) + "|" + (albumArtist?.let { "a:" + TextNormalizer.key(it) } ?: "f:$folder")
    }
}
