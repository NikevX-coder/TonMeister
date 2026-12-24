package com.tonmeister.data.library

import com.tonmeister.data.db.GroupArtworkEntity
import com.tonmeister.data.db.TonmeisterDatabase
import com.tonmeister.domain.model.GroupKind

/** Imágenes elegidas por el usuario. Sin ellas, las consultas usan la portada de uno de los discos del grupo. */
class GroupImages(private val db: TonmeisterDatabase, private val artwork: ArtworkStore) {
    fun has(kind: GroupKind, key: String) = db.library().hasGroupArtwork(kind.name, key)

    suspend fun set(kind: GroupKind, key: String, image: ByteArray?): Boolean {
        if (image == null) {
            db.library().removeGroupArtwork(kind.name, key)
            return true
        }
        val id = artwork.save(image, "user") ?: return false
        db.library().setGroupArtwork(GroupArtworkEntity(kind.name, key, id))
        return true
    }
}
