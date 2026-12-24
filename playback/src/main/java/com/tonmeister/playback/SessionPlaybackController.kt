package com.tonmeister.playback

import android.content.ComponentName
import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.tonmeister.domain.audio.AudioEngineMonitor
import com.tonmeister.domain.audio.ResponseCalculator
import com.tonmeister.domain.model.Track
import com.tonmeister.domain.playback.AudioOutputs
import com.tonmeister.domain.playback.PlaybackController
import com.tonmeister.domain.playback.PlaybackState
import com.tonmeister.domain.playback.QueueItem
import com.tonmeister.domain.playback.RepeatMode
import com.tonmeister.domain.player.SpectrumMonitor
import com.tonmeister.dsp.EqResponse
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Implementa el contrato de dominio con un MediaController conectado a [PlaybackService]. */
@Singleton
class SessionPlaybackController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val errors: PlaybackErrors,
) : PlaybackController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val connecting = Mutex()
    private var controller: MediaController? = null
    private var queue: List<QueueItem> = emptyList()
    private val player = MutableStateFlow(PlaybackState())

    override val state = combine(player, errors.last) { s, e -> s.copy(error = e) }
        .stateIn(scope, SharingStarted.Eagerly, PlaybackState())

    override val positionMs: Flow<Long> = flow {
        while (true) {
            emit(controller?.currentPosition ?: 0L)
            delay(200)
        }
    }.distinctUntilChanged().flowOn(Dispatchers.Main.immediate)

    init {
        scope.launch { runCatching { connect() } }
    }

    private suspend fun connect(): MediaController = connecting.withLock {
        controller?.takeIf { it.isConnected } ?: with(Unit) {
            val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            val new = MediaController.Builder(context, token).setListener(object : MediaController.Listener {
                override fun onDisconnected(controller: MediaController) {
                    this@SessionPlaybackController.controller = null
                    player.value = player.value.copy(connected = false, isPlaying = false)
                }
            }).buildAsync().await()
            new.addListener(object : Player.Listener {
                override fun onTimelineChanged(timeline: Timeline, reason: Int) = readQueue(new)
                override fun onEvents(player: Player, events: Player.Events) = publish(new)
            })
            controller = new
            readQueue(new)
            publish(new)
            new
        }
    }

    private fun readQueue(c: MediaController) {
        queue = List(c.mediaItemCount) { c.getMediaItemAt(it).toQueueItem() }
    }

    private fun publish(c: MediaController) {
        player.value = PlaybackState(
            connected = true,
            current = queue.getOrNull(c.currentMediaItemIndex),
            index = if (queue.isEmpty()) -1 else c.currentMediaItemIndex,
            queue = queue,
            isPlaying = c.isPlaying,
            isBuffering = c.playbackState == Player.STATE_BUFFERING && c.playWhenReady,
            durationMs = c.duration.orZero().takeIf { it > 0 } ?: (c.currentMediaItem?.mediaMetadata?.durationMs ?: 0),
            shuffle = c.shuffleModeEnabled,
            repeat = repeatModeOf(c.repeatMode),
            hasNext = c.hasNextMediaItem(),
            hasPrevious = c.hasPreviousMediaItem(),
        )
    }

    /** Conecta si hace falta: una orden dada mientras el servicio arranca no se pierde. */
    private fun command(action: MediaController.() -> Unit) {
        scope.launch { (controller?.takeIf { it.isConnected } ?: connect()).action() }
    }

    override fun play(tracks: List<Track>, startIndex: Int, shuffle: Boolean?) {
        if (tracks.isEmpty()) return
        errors.dismiss()
        command {
            shuffle?.let { shuffleModeEnabled = it }
            val start = if (shuffle == true && startIndex < 0) tracks.indices.random() else startIndex.coerceIn(tracks.indices)
            setMediaItems(tracks.map { it.toMediaItem() }, start, C.TIME_UNSET)
            prepare()
            play()
        }
    }

    override fun addToQueue(tracks: List<Track>) = command {
        addMediaItems(tracks.map { it.toMediaItem() })
        if (playbackState == Player.STATE_IDLE) prepare()
    }

    override fun playNext(tracks: List<Track>) = command {
        addMediaItems(if (mediaItemCount == 0) 0 else currentMediaItemIndex + 1, tracks.map { it.toMediaItem() })
        if (playbackState == Player.STATE_IDLE) prepare()
    }

    override fun togglePlay() = command {
        if (isPlaying) pause() else {
            if (playbackState == Player.STATE_IDLE) prepare()
            if (playbackState == Player.STATE_ENDED) seekToDefaultPosition(0)
            play()
        }
    }

    override fun stop() = command {
        pause()
        seekTo(0)
        stop()
    }

    override fun next() = command { seekToNextMediaItem() }
    override fun previous() = command { seekToPrevious() }
    override fun seekTo(positionMs: Long) = command { seekTo(positionMs) }
    override fun skipToIndex(index: Int) = command {
        if (index in 0 until mediaItemCount) {
            seekToDefaultPosition(index)
            if (playbackState == Player.STATE_IDLE) prepare()
            play()
        }
    }
    override fun removeFromQueue(index: Int) = command { if (index in 0 until mediaItemCount) removeMediaItem(index) }
    override fun moveInQueue(from: Int, to: Int) = command {
        if (from in 0 until mediaItemCount && to in 0 until mediaItemCount) moveMediaItem(from, to)
    }
    override fun clearQueue() = command { clearMediaItems() }
    override fun setShuffle(enabled: Boolean) = command { shuffleModeEnabled = enabled }
    override fun setRepeat(mode: RepeatMode) = command { repeatMode = mode.toMedia3() }
    override fun dismissError() = errors.dismiss()
}

@Module
@InstallIn(SingletonComponent::class)
interface PlaybackModule {
    @Binds fun controller(impl: SessionPlaybackController): PlaybackController
    @Binds fun outputs(impl: DlnaOutputs): AudioOutputs
    @Binds fun monitor(impl: AudioEngine): AudioEngineMonitor
    @Binds fun spectrum(impl: AudioEngine): SpectrumMonitor

    companion object {
        @Provides fun response(): ResponseCalculator = EqResponse
    }
}
