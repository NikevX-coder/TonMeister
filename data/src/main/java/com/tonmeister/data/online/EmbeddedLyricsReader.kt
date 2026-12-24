package com.tonmeister.data.online

import android.content.Context
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.BinaryFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import androidx.media3.inspector.MetadataRetriever
import dagger.hilt.android.qualifiers.ApplicationContext
import java.nio.charset.Charset
import java.util.concurrent.ExecutionException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Letras incrustadas: USLT (ID3), LYRICS / UNSYNCEDLYRICS (Vorbis) y ©lyr (MP4). */
@OptIn(UnstableApi::class)
class EmbeddedLyricsReader @Inject constructor(@ApplicationContext private val context: Context) {
    suspend fun read(uri: String): String? = withContext(Dispatchers.IO) {
        try {
            withTimeoutOrNull(10_000) {
                MetadataRetriever.Builder(context, MediaItem.fromUri(uri.toUri())).build().use { retriever ->
                    val groups = retriever.retrieveTrackGroups().await()
                    (0 until groups.length).asSequence()
                        .flatMap { g -> groups[g].let { group -> (0 until group.length).asSequence().map { group.getFormat(it) } } }
                        .mapNotNull { it.metadata }
                        .flatMap { m -> (0 until m.length()).asSequence().map { m[it] } }
                        .firstNotNullOfOrNull(::text)
                }
            }
        } catch (_: ExecutionException) {
            null
        } catch (_: java.io.IOException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }

    private fun text(entry: androidx.media3.common.Metadata.Entry): String? = when (entry) {
        is VorbisComment -> entry.value.takeIf { entry.key.uppercase() in setOf("LYRICS", "UNSYNCEDLYRICS", "SYNCEDLYRICS") }
        is TextInformationFrame -> entry.values.firstOrNull().takeIf { entry.id == "USLT" }
        is BinaryFrame -> if (entry.id == "USLT" || entry.id == "ULT") decodeUslt(entry.data) else null
        else -> null
    }?.trim()?.takeIf { it.isNotEmpty() }

    companion object {
        /** Trama USLT: codificación (1 byte), idioma (3), descripción terminada en nulo y texto. */
        fun decodeUslt(data: ByteArray): String? {
            if (data.size < 5) return null
            val wide = data[0].toInt() == 1 || data[0].toInt() == 2
            val charset: Charset = when (data[0].toInt()) {
                0 -> Charsets.ISO_8859_1
                1 -> Charsets.UTF_16
                2 -> Charsets.UTF_16BE
                3 -> Charsets.UTF_8
                else -> return null
            }
            var i = 4
            val step = if (wide) 2 else 1
            while (i + step <= data.size) {
                val end = if (wide) data[i].toInt() == 0 && data[i + 1].toInt() == 0 else data[i].toInt() == 0
                i += step
                if (end) return String(data, i, data.size - i, charset).trimEnd('\u0000')
            }
            return null
        }
    }
}
