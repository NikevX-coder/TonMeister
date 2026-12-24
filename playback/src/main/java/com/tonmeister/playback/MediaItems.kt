package com.tonmeister.playback

import android.net.Uri
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.ParserException
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.upstream.Loader
import com.tonmeister.domain.model.Track
import com.tonmeister.domain.playback.PlaybackError
import com.tonmeister.domain.playback.QueueItem
import com.tonmeister.domain.playback.RepeatMode
import java.io.EOFException
import java.io.File

internal fun Track.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(id.toString())
    .setUri(uri.toUri())
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setAlbumArtist(albumArtist)
            .setGenre(genre)
            .setRecordingYear(year)
            .setTrackNumber(trackNumber)
            .setDiscNumber(discNumber)
            .setDurationMs(durationMs.takeIf { it > 0 })
            .setArtworkUri(artworkPath?.let { Uri.fromFile(File(it)) })
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .build(),
    )
    .build()

internal fun MediaItem.toQueueItem() = QueueItem(
    trackId = mediaId.toLongOrNull() ?: -1,
    title = mediaMetadata.title?.toString().orEmpty(),
    artist = mediaMetadata.artist?.toString(),
    artworkUri = mediaMetadata.artworkUri?.toString(),
)

internal fun RepeatMode.toMedia3() = when (this) {
    RepeatMode.OFF -> Player.REPEAT_MODE_OFF
    RepeatMode.ALL -> Player.REPEAT_MODE_ALL
    RepeatMode.ONE -> Player.REPEAT_MODE_ONE
}

internal fun repeatModeOf(value: Int) = when (value) {
    Player.REPEAT_MODE_ALL -> RepeatMode.ALL
    Player.REPEAT_MODE_ONE -> RepeatMode.ONE
    else -> RepeatMode.OFF
}

internal fun Long.orZero() = if (this == C.TIME_UNSET) 0 else this

internal fun PlaybackException.kind(): PlaybackError.Kind = when (errorCode) {
    PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> PlaybackError.Kind.FILE_NOT_FOUND
    PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> PlaybackError.Kind.NO_PERMISSION
    PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
    PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED -> PlaybackError.Kind.UNSUPPORTED_FORMAT
    PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
    PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
    PlaybackException.ERROR_CODE_DECODING_FAILED -> PlaybackError.Kind.CORRUPT_FILE
    PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
    PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED -> PlaybackError.Kind.AUDIO_OUTPUT
    else -> when {
        cause is SecurityException -> PlaybackError.Kind.NO_PERMISSION
        // Un extractor que se sale de los datos o falla al leerlos: el contenido no es el que anuncia la cabecera.
        generateSequence(cause) { it.cause }.any { it is EOFException || it is ParserException || it is Loader.UnexpectedLoaderException } ->
            PlaybackError.Kind.CORRUPT_FILE
        else -> PlaybackError.Kind.UNKNOWN
    }
}
