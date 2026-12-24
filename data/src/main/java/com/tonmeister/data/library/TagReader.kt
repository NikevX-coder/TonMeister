package com.tonmeister.data.library

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.tonmeister.domain.library.TextNormalizer
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

class FileTags(
    val title: String?,
    val artist: String?,
    val album: String?,
    val albumArtist: String?,
    val genre: String?,
    val year: Int?,
    val trackNumber: Int?,
    val discNumber: Int?,
    val durationMs: Long,
    val container: String?,
    val codec: String?,
    val bitrate: Int?,
    val sampleRate: Int?,
    val bitDepth: Int?,
    val channels: Int?,
    val picture: ByteArray?,
)

/** Solo lectura: abre el archivo, extrae etiquetas y formato, y lo cierra. */
class TagReader @Inject constructor(@ApplicationContext private val context: Context) {

    /** Null si Android no reconoce el archivo como audio. */
    fun read(uri: Uri): FileTags? {
        val stream = readStream(uri)
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            fun text(key: Int) = TextNormalizer.clean(retriever.extractMetadata(key))
            fun number(key: Int) = text(key)?.toIntOrNull()?.takeIf { it > 0 }
            val duration = text(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            if (stream == null && duration <= 0) return null
            val container = text(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
            return FileTags(
                title = text(MediaMetadataRetriever.METADATA_KEY_TITLE),
                artist = text(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                album = text(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                albumArtist = text(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
                genre = text(MediaMetadataRetriever.METADATA_KEY_GENRE),
                year = parseYear(text(MediaMetadataRetriever.METADATA_KEY_YEAR))
                    ?: parseYear(text(MediaMetadataRetriever.METADATA_KEY_DATE)),
                trackNumber = parseOrdinal(text(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)),
                discNumber = parseOrdinal(text(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)),
                durationMs = duration,
                container = container,
                // El extractor de Android entrega FLAC ya decodificado y lo declara como PCM.
                codec = if (container == "audio/flac") container else stream?.mime,
                bitrate = number(MediaMetadataRetriever.METADATA_KEY_BITRATE),
                sampleRate = stream?.sampleRate ?: number(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE),
                bitDepth = number(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE) ?: stream?.bitDepth,
                channels = stream?.channels,
                picture = retriever.embeddedPicture,
            )
        } catch (_: RuntimeException) {
            // setDataSource lanza RuntimeException ante archivos corruptos o no reconocidos.
            return null
        } finally {
            retriever.release()
        }
    }

    private class Stream(val mime: String, val sampleRate: Int?, val channels: Int?, val bitDepth: Int?)

    private fun readStream(uri: Uri): Stream? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            (0 until extractor.trackCount).map(extractor::getTrackFormat)
                .firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                ?.let { f ->
                    fun int(key: String) = if (f.containsKey(key)) f.getInteger(key).takeIf { it > 0 } else null
                    Stream(
                        f.getString(MediaFormat.KEY_MIME)!!,
                        int(MediaFormat.KEY_SAMPLE_RATE),
                        int(MediaFormat.KEY_CHANNEL_COUNT),
                        int("bits-per-sample"),
                    )
                }
        } catch (_: java.io.IOException) {
            null
        } catch (_: RuntimeException) {
            null
        } finally {
            extractor.release()
        }
    }

    companion object {
        private val yearPattern = Regex("(?<!\\d)(1[89]\\d{2}|20\\d{2})")

        /** MediaMetadataRetriever devuelve 1904 (época de MP4) cuando la fecha no existe. */
        fun parseYear(text: String?): Int? =
            text?.takeUnless { it.startsWith("19040101") }?.let { yearPattern.find(it)?.value?.toInt() }

        /** Acepta "3" y "3/12". */
        fun parseOrdinal(text: String?): Int? = text?.substringBefore('/')?.trim()?.toIntOrNull()?.takeIf { it > 0 }
    }
}
