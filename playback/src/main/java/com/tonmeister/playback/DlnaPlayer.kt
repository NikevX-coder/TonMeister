package com.tonmeister.playback

import android.content.Context
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.PowerManager
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.tonmeister.dlna.MediaDescription
import com.tonmeister.dlna.MediaServer
import com.tonmeister.dlna.Renderer
import com.tonmeister.dlna.ServedFile
import com.tonmeister.dlna.TransportState
import com.tonmeister.dlna.UpnpException
import com.tonmeister.domain.playback.PlaybackError
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Reproduce en un equipo DLNA la cola de [exo], que permanece en pausa: conserva la lista, el orden aleatorio y la
 * repetición, y este reproductor aporta el estado y la posición del equipo. Todo ocurre en el hilo principal salvo la red.
 */
internal class DlnaPlayer(
    private val context: Context, private val exo: ExoPlayer, private val renderer: Renderer, volume: Int?,
    private val onVolume: (Int) -> Unit, private val onError: (PlaybackError.Kind) -> Unit, private val onLost: () -> Unit,
) : ForwardingSimpleBasePlayer(exo) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var server: MediaServer? = null
    private var order: Job? = null
    private var wantPlay = false
    /** La pista actual está cargada en el equipo. */
    private var loaded = false
    /** El equipo ha llegado a sonar con ella. Algunos tardan y mientras dicen que están detenidos. */
    private var confirmed = false
    private var loadedAt = 0L
    private var sounding = false
    private var buffering = false
    private var ended = false
    private var position = 0L
    private var positionAt = 0L
    private var volume = volume
    /** Tras una orden, el equipo tarda en reflejarla: hasta entonces no se atiende a lo que diga. */
    private var settleUntil = 0L

    @Suppress("DEPRECATION") // Sin sustituto que funcione con la pantalla apagada.
    private val wifi = context.getSystemService(WifiManager::class.java).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "tonmeister:dlna").apply { setReferenceCounted(false) }
    private val awake = context.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tonmeister:dlna").apply { setReferenceCounted(false) }

    private val queue = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = changed(exo.currentPosition)
    }

    /** Toma el relevo desde [startMs]. */
    fun start(play: Boolean, startMs: Long) {
        exo.addListener(queue)
        wantPlay = play
        changed(startMs)
        scope.launch { follow() }
    }

    /** Detiene el equipo y devuelve la posición en la que iba. */
    fun finish(): Long {
        val at = now()
        exo.removeListener(queue)
        scope.cancel()
        hold(false)
        val s = server
        // No espera: si el equipo ya no está, la reproducción vuelve al teléfono igualmente.
        CoroutineScope(Dispatchers.IO).launch { runCatching { renderer.stop() }; s?.close() }
        return at
    }

    override fun getState(): State {
        val base = super.getState()
        val b = base.buildUpon().setPlayerError(null).setDeviceInfo(DEVICE).setIsLoading(false)
            .setPlayWhenReady(wantPlay, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST).setPlaybackSuppressionReason(PLAYBACK_SUPPRESSION_REASON_NONE)
        volume?.let {
            b.setDeviceVolume(it).setAvailableCommands(
                base.availableCommands.buildUpon()
                    .addAll(COMMAND_GET_DEVICE_VOLUME, COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS, COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS).build(),
            )
        }
        if (exo.mediaItemCount == 0) return b.setPlaybackState(if (base.playbackState == STATE_ENDED) STATE_ENDED else STATE_IDLE).build()
        val at = now()
        val moving = if (sounding && wantPlay && !buffering) PositionSupplier.getExtrapolating(at, 1f) else PositionSupplier.getConstant(at)
        return b.setPlaybackState(if (ended) STATE_ENDED else if (buffering) STATE_BUFFERING else STATE_READY)
            .setContentPositionMs(moving).setContentBufferedPositionMs(moving).setTotalBufferedDurationMs(PositionSupplier.ZERO).build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        val at = now()
        wantPlay = playWhenReady
        place(at)
        when {
            exo.mediaItemCount == 0 -> Unit
            playWhenReady && !loaded -> load(if (ended) 0 else at)
            playWhenReady -> send { withIo { renderer.play() }; sounding = true; place(at) }
            loaded -> {
                sounding = false
                send { try { withIo { renderer.pause() } } catch (_: UpnpException) { withIo { renderer.stop() }; loaded = false } }
            }
        }
        hold(playWhenReady)
        return done()
    }

    override fun handlePrepare(): ListenableFuture<*> {
        // Con la cola en reposo, preparar solo sirve para conocer la duración.
        exo.prepare()
        return done()
    }

    override fun handleStop(): ListenableFuture<*> {
        wantPlay = false
        sounding = false
        loaded = false
        hold(false)
        send { withIo { renderer.stop() } }
        return done()
    }

    override fun handleRelease(): ListenableFuture<*> = done()

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        val same = mediaItemIndex == exo.currentMediaItemIndex || mediaItemIndex == C.INDEX_UNSET
        val target = if (positionMs == C.TIME_UNSET) 0 else positionMs
        super.handleSeek(mediaItemIndex, positionMs, seekCommand)
        exo.playWhenReady = false
        if (same) {
            val again = ended
            ended = false
            place(target)
            if (loaded && !again) send { withIo { renderer.seek(target) } } else changed(target)
        }
        return done()
    }

    override fun handleSetDeviceVolume(deviceVolume: Int, flags: Int): ListenableFuture<*> {
        val value = deviceVolume.coerceIn(0, 100)
        if (volume == null) return done()
        volume = value
        onVolume(value)
        scope.launch { runCatching { withIo { renderer.setVolume(value) } } }
        invalidateState()
        return done()
    }

    override fun handleIncreaseDeviceVolume(flags: Int) = handleSetDeviceVolume((volume ?: 0) + VOLUME_STEP, flags)
    override fun handleDecreaseDeviceVolume(flags: Int) = handleSetDeviceVolume((volume ?: 0) - VOLUME_STEP, flags)

    private fun done(): ListenableFuture<*> = Futures.immediateVoidFuture()
    private suspend fun <T> withIo(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    private fun now(): Long {
        val elapsed = if (sounding && !buffering) SystemClock.elapsedRealtime() - positionAt else 0
        val length = duration().takeIf { it > 0 } ?: Long.MAX_VALUE
        return (position + elapsed).coerceIn(0, length)
    }

    private fun duration() = exo.duration.orZero().takeIf { it > 0 } ?: (exo.currentMediaItem?.mediaMetadata?.durationMs ?: 0)

    private fun place(ms: Long) {
        position = ms
        positionAt = SystemClock.elapsedRealtime()
    }

    private fun changed(startMs: Long) {
        loaded = false
        sounding = false
        ended = false
        place(startMs)
        if (wantPlay && exo.mediaItemCount > 0) load(startMs) else {
            buffering = false
            // Lo anterior no debe seguir sonando en el equipo.
            send { withIo { renderer.stop() } }
        }
        hold(wantPlay)
        invalidateState()
    }

    /** Cada orden sustituye a la anterior, que se abandona en cuanto acaba su petición en curso. */
    private fun send(block: suspend () -> Unit) {
        val previous = order
        order = scope.launch {
            previous?.cancelAndJoin()
            settleUntil = SystemClock.elapsedRealtime() + SETTLE_MS
            try {
                block()
            } catch (_: UpnpException) {
                // Una orden que no admite, como saltar: el seguimiento devolverá la posición real.
            } catch (_: IOException) {
                // El seguimiento decide si el equipo se ha perdido.
            }
            settleUntil = SystemClock.elapsedRealtime() + SETTLE_MS
            if (isActive) invalidateState()
        }
    }

    private fun load(startMs: Long) {
        val item = exo.currentMediaItem ?: return
        buffering = true
        loaded = false
        confirmed = false
        ended = false
        place(startMs)
        invalidateState()
        send {
            try {
                val media = withIo { describe(item) }
                if (withIo { renderer.accepts(media.description.mime) } == false) return@send reject(PlaybackError.Kind.UNSUPPORTED_FORMAT)
                withIo {
                    runCatching { renderer.stop() }
                    renderer.load(media.url, media.description)
                    renderer.play()
                }
                // Muchos equipos solo admiten saltar cuando ya están reproduciendo.
                if (startMs > 1_000) runCatching { withIo { renderer.seek(startMs) } }
                loaded = true
                loadedAt = SystemClock.elapsedRealtime()
                sounding = true
                buffering = false
                place(startMs)
            } catch (e: UpnpException) {
                reject(if (e.code in UNSUPPORTED) PlaybackError.Kind.UNSUPPORTED_FORMAT else PlaybackError.Kind.AUDIO_OUTPUT)
            } catch (_: java.io.FileNotFoundException) {
                reject(PlaybackError.Kind.FILE_NOT_FOUND)
            } catch (_: SecurityException) {
                reject(PlaybackError.Kind.NO_PERMISSION)
            }
        }
    }

    private fun reject(kind: PlaybackError.Kind) {
        buffering = false
        wantPlay = false
        hold(false)
        onError(kind)
    }

    private class Prepared(val url: java.net.URI, val description: MediaDescription)

    private fun describe(item: MediaItem): Prepared {
        val s = server ?: MediaServer(InetAddress.getByName(renderer.info.transport.host)).also { server = it }
        val uri = item.localConfiguration?.uri ?: throw java.io.FileNotFoundException()
        val meta = item.mediaMetadata
        val audio = served(uri, context.contentResolver.getType(uri) ?: "application/octet-stream")
        val art = meta.artworkUri?.let { runCatching { served(it, "image/jpeg") }.getOrNull() }
        val urls = s.publish(*listOfNotNull(audio, art).toTypedArray())
        return Prepared(
            urls[0], MediaDescription(
                meta.title?.toString().orEmpty(), meta.artist?.toString(), meta.albumTitle?.toString(), audio.mime, audio.size, meta.durationMs ?: 0, urls.getOrNull(1),
            ),
        )
    }

    private fun served(uri: Uri, mime: String): ServedFile {
        val size = context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: throw java.io.FileNotFoundException()
        if (size <= 0) throw java.io.FileNotFoundException()
        return ServedFile(mime, size) { offset -> open(uri, offset) }
    }

    private fun open(uri: Uri, offset: Long): InputStream {
        val file = context.contentResolver.openAssetFileDescriptor(uri, "r") ?: throw java.io.FileNotFoundException()
        val input = FileInputStream(file.fileDescriptor)
        input.channel.position(file.startOffset + offset)
        return object : java.io.FilterInputStream(input) { override fun close() { super.close(); file.close() } }
    }

    /** El equipo no avisa de sus cambios: se le pregunta cada segundo mientras suena. */
    private suspend fun follow() {
        var failures = 0
        while (scope.isActive) {
            delay(if (wantPlay) 1_000 else 3_000)
            if (order?.isActive == true || !loaded) continue
            val asked = SystemClock.elapsedRealtime()
            val answer = withIo { runCatching { renderer.state() to runCatching { renderer.positionMs() }.getOrNull() } }
            if (answer.isFailure) {
                if (++failures >= MAX_FAILURES) return onLost()
                continue
            }
            failures = 0
            if (asked < settleUntil || order?.isActive == true || !loaded) continue
            val (state, at) = answer.getOrThrow()
            apply(state, at)
        }
    }

    private fun apply(state: TransportState, at: Long?) {
        when (state) {
            TransportState.PLAYING -> {
                confirmed = true
                buffering = false
                // También puede haberse reanudado desde el propio equipo.
                wantPlay = true
                val expected = now()
                val moved = !sounding || (at != null && kotlin.math.abs(at - expected) > DRIFT_MS)
                sounding = true
                if (moved) place(at ?: expected)
                hold(true)
            }
            TransportState.BUFFERING -> { place(now()); buffering = true }
            TransportState.PAUSED -> { place(at ?: now()); buffering = false; sounding = false; wantPlay = false; hold(false) }
            TransportState.STOPPED -> {
                if (!confirmed && SystemClock.elapsedRealtime() - loadedAt < START_MS) { place(position); buffering = true; return invalidateState() }
                val last = now()
                val length = duration()
                val finished = wantPlay && length > 0 && last >= length - END_MARGIN_MS
                sounding = false
                buffering = false
                loaded = false
                if (finished) return advance()
                // Se detuvo desde el equipo: queda en pausa donde iba.
                place(last)
                wantPlay = false
                hold(false)
            }
        }
        invalidateState()
    }

    private fun advance() {
        when {
            exo.repeatMode == Player.REPEAT_MODE_ONE -> changed(0)
            // Con una sola pista en repetición, la siguiente es ella misma y no hay cambio de elemento.
            exo.hasNextMediaItem() && exo.nextMediaItemIndex == exo.currentMediaItemIndex -> changed(0)
            exo.hasNextMediaItem() -> exo.seekToNextMediaItem()
            else -> {
                place(duration())
                ended = true
                hold(false)
                invalidateState()
            }
        }
    }

    /** Con la pantalla apagada, el teléfono debe seguir sirviendo el archivo. */
    private fun hold(on: Boolean) {
        if (on) { wifi.acquire(); awake.acquire(MAX_AWAKE_MS) } else { if (wifi.isHeld) wifi.release(); if (awake.isHeld) awake.release() }
    }

    private companion object {
        val DEVICE: DeviceInfo = DeviceInfo.Builder(DeviceInfo.PLAYBACK_TYPE_REMOTE).setMinVolume(0).setMaxVolume(100).build()
        const val VOLUME_STEP = 4
        const val SETTLE_MS = 1_500L
        const val DRIFT_MS = 1_500L
        const val END_MARGIN_MS = 4_000L
        const val MAX_FAILURES = 5
        const val START_MS = 10_000L
        const val MAX_AWAKE_MS = 60 * 60 * 1000L
        /** Tipo no admitido, contenido no admitido y formato de reproducción no admitido. */
        val UNSUPPORTED = setOf(704, 714, 716)
    }
}
