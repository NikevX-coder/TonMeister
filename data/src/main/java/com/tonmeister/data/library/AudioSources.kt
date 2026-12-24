package com.tonmeister.data.library

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject

/** Archivo encontrado, sin abrirlo todavía. */
data class FoundFile(
    val uri: Uri,
    val source: String,
    val path: String,
    val fileName: String,
    val sizeBytes: Long,
    val dateModified: Long,
    val genreHint: String? = null,
) {
    val folder: String get() = path.substringBeforeLast('/', "")
}

const val SOURCE_MEDIASTORE = "mediastore"

class MediaStoreSource @Inject constructor(@ApplicationContext private val context: Context) {
    fun hasPermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** Null si la consulta no pudo hacerse: no debe confundirse con una biblioteca vacía. */
    fun list(): List<FoundFile>? {
        val base = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val columns = arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.VOLUME_NAME, MediaStore.Audio.Media.RELATIVE_PATH,
            MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.SIZE, MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.GENRE,
        )
        return context.contentResolver.query(base, columns, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null, null)?.use { c ->
            buildList {
                while (c.moveToNext()) {
                    val volume = c.getString(1) ?: MediaStore.VOLUME_EXTERNAL_PRIMARY
                    val name = c.getString(3) ?: continue
                    add(
                        FoundFile(
                            uri = ContentUris.withAppendedId(MediaStore.Audio.Media.getContentUri(volume), c.getLong(0)),
                            source = SOURCE_MEDIASTORE,
                            path = "${volumeLabel(volume)}/${c.getString(2).orEmpty().trim('/')}/$name".replace("//", "/"),
                            fileName = name,
                            sizeBytes = c.getLong(4),
                            dateModified = c.getLong(5) * 1000,
                            genreHint = c.getString(6),
                        ),
                    )
                }
            }
        }
    }

    private fun volumeLabel(volume: String) =
        if (volume == MediaStore.VOLUME_EXTERNAL_PRIMARY) "primary" else volume.lowercase(Locale.ROOT)
}

class SafSource @Inject constructor(@ApplicationContext private val context: Context) {
    fun isAccessible(tree: Uri): Boolean =
        context.contentResolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission }

    fun displayName(tree: Uri): String =
        DocumentsContract.getTreeDocumentId(tree).substringAfterLast('/').substringAfterLast(':')
            .ifEmpty { DocumentsContract.getTreeDocumentId(tree) }

    /** Null si alguna parte del árbol no pudo leerse, para no dar por eliminados archivos que siguen ahí. */
    fun list(tree: Uri): List<FoundFile>? {
        val out = mutableListOf<FoundFile>()
        val pending = ArrayDeque(listOf(DocumentsContract.getTreeDocumentId(tree) to ""))
        val visited = hashSetOf<String>()
        val columns = arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED,
        )
        while (pending.isNotEmpty()) {
            val (dirId, relative) = pending.removeFirst()
            if (!visited.add(dirId)) continue
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, dirId)
            val cursor = try {
                context.contentResolver.query(children, columns, null, null, null)
            } catch (_: SecurityException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            } ?: return null
            cursor.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0)
                    val name = c.getString(1) ?: continue
                    val mime = c.getString(2).orEmpty()
                    val childPath = "$relative/$name"
                    if (mime == Document.MIME_TYPE_DIR) pending += id to childPath
                    else if (isAudio(name, mime)) {
                        out += FoundFile(
                            uri = DocumentsContract.buildDocumentUriUsingTree(tree, id),
                            source = tree.toString(),
                            path = documentPath(tree, id, childPath),
                            fileName = name,
                            sizeBytes = c.getLong(3),
                            dateModified = c.getLong(4),
                        )
                    }
                }
            }
        }
        return out
    }

    /** El proveedor de almacenamiento usa ids "volumen:ruta", comparables con MediaStore. */
    private fun documentPath(tree: Uri, id: String, relative: String): String =
        if (tree.authority == "com.android.externalstorage.documents") {
            "${id.substringBefore(':').lowercase(Locale.ROOT)}/${id.substringAfter(':')}"
        } else {
            "${tree.authority}/${displayName(tree)}$relative"
        }

    companion object {
        private val extensions = setOf("mp3", "flac", "wav", "aac", "m4a", "ogg", "oga", "opus", "alac", "mka")

        fun isAudio(name: String, mime: String): Boolean =
            (mime.startsWith("audio/") && !mime.contains("mpegurl")) ||
                name.substringAfterLast('.', "").lowercase(Locale.ROOT) in extensions
    }
}
