package com.tonmeister.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.ListenableFuture
import com.tonmeister.domain.library.LibraryRepository
import com.tonmeister.dlna.Renderer
import com.tonmeister.domain.playback.ListenTracker
import com.tonmeister.domain.playback.NetworkOutputError
import com.tonmeister.domain.playback.PlaybackError
import com.tonmeister.domain.playback.QueueStore
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Único dueño del reproductor. La interfaz y el sistema lo controlan a través de la MediaSession. */
@OptIn(ExperimentalCoroutinesApi::class)
@AndroidEntryPoint
class PlaybackService : MediaSessionService() {
    @Inject lateinit var library: LibraryRepository
    @Inject lateinit var queueStore: QueueStore
    @Inject lateinit var errors: PlaybackErrors
    @Inject lateinit var engine: AudioEngine
    @Inject lateinit var outputs: DlnaOutputs

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    /** Sobrevive al servicio para que la última escritura no se pierda al cerrarlo. */
    private val writes = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    /** Dueño de la cola. Con un equipo DLNA elegido queda en pausa y suena [remote]. */
    private lateinit var player: ExoPlayer
    private var remote: DlnaPlayer? = null
    private val active: Player get() = remote ?: player
    private val playing = PlayingListener()
    private val queue = QueueListener()
    private var session: MediaSession? = null
    private var ticker: Job? = null
    private var saveQueue: Job? = null
    private var consecutiveErrors = 0
    private var shuffleFromCurrent = false
    private var currentDuration = 0L
    private val currentId = MutableStateFlow<Long?>(null)
    private val listens = ListenTracker(SystemClock::elapsedRealtime)

    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this, engine.renderersFactory())
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        player.addListener(queue)
        player.addListener(playing)
        player.addAnalyticsListener(engine.analytics)
        session = MediaSession.Builder(this, player)
            .setCallback(SessionCallback())
            .setBitmapLoader(SessionArtwork(this))
            .apply { launchIntent()?.let(::setSessionActivity) }
            .build()
        setMediaNotificationProvider(DefaultMediaNotificationProvider(this).apply { setSmallIcon(R.drawable.ic_playback_notification) })
        scope.launch { restoreQueue() }
        scope.launch { followEdits() }
        outputs.onVolume = { value -> remote?.setDeviceVolume(value, 0) }
        scope.launch { outputs.target.collect(::moveTo) }
    }

    /** Traslada la reproducción al equipo elegido, o de vuelta, sin perder cola, posición ni sesión. */
    private fun moveTo(renderer: Renderer?) {
        val from = active
        if (renderer == null && remote == null) return
        val wasPlaying = from.playWhenReady && from.playbackState != Player.STATE_ENDED
        from.removeListener(playing)
        val position = remote?.finish() ?: player.currentPosition
        player.playWhenReady = false
        listens.onPlayingChanged(false)
        remote = renderer?.let { r ->
            DlnaPlayer(
                this, player, r, outputs.state.value.volume, outputs::volumeChanged,
                onError = { errors.report(it, player.currentMediaItem?.mediaMetadata?.title?.toString()) },
                // Lo que se oía en otra habitación no debe empezar a sonar de golpe en el teléfono.
                onLost = { remote?.pause(); outputs.leave(NetworkOutputError.LOST) },
            )
        }
        active.addListener(playing)
        session?.player = active
        remote?.start(wasPlaying, position) ?: run {
            player.seekTo(position)
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            player.playWhenReady = wasPlaying
            // Lo que el equipo admitía puede no admitirlo el teléfono.
            queue.onTracksChanged(player.currentTracks)
        }
    }

    /** Una corrección o una portada nueva llegan a la pantalla de bloqueo sin cortar lo que suena. */
    private suspend fun followEdits() = currentId.flatMapLatest { if (it == null) emptyFlow() else library.track(it) }.collect { track ->
        val playing = player.currentMediaItem ?: return@collect
        val updated = track?.toMediaItem() ?: return@collect
        val sameFile = playing.mediaId == updated.mediaId && playing.localConfiguration?.uri == updated.localConfiguration?.uri
        if (sameFile && playing.mediaMetadata != updated.mediaMetadata) player.replaceMediaItem(player.currentMediaItemIndex, updated)
    }

    private fun launchIntent(): PendingIntent? = packageManager.getLaunchIntentForPackage(packageName)?.let {
        PendingIntent.getActivity(this, 0, it.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    /** Deja la última cola lista y en pausa, salvo que el usuario ya haya pedido otra cosa. */
    private suspend fun restoreQueue() {
        val saved = queueStore.load() ?: return
        val restored = savedItems() ?: return
        if (player.mediaItemCount > 0) return
        player.shuffleModeEnabled = saved.shuffle
        player.repeatMode = saved.repeat.toMedia3()
        shuffleFromCurrent = true
        player.setMediaItems(restored.mediaItems, restored.startIndex, restored.startPositionMs)
        player.prepare()
    }

    private suspend fun savedItems(): MediaItemsWithStartPosition? {
        val saved = queueStore.load() ?: return null
        val tracks = library.tracksByIds(saved.trackIds).ifEmpty { return null }
        val currentId = saved.trackIds[saved.index]
        val index = tracks.indexOfFirst { it.id == currentId }
        // Si la cola conserva todas sus pistas, el índice exacto distingue repeticiones de una misma pista.
        val start = if (tracks.size == saved.trackIds.size) saved.index else index.coerceAtLeast(0)
        return MediaItemsWithStartPosition(tracks.map { it.toMediaItem() }, start, if (index >= 0) saved.positionMs else 0)
    }

    private inner class SessionCallback : MediaSession.Callback {
        /** Los controladores solo envían ids; la ubicación del archivo se resuelve siempre en la biblioteca. */
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
        ): ListenableFuture<List<MediaItem>> = scope.future { resolve(mediaItems) }

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaItemsWithStartPosition> = scope.future {
            val resolved = resolve(mediaItems)
            val index = when {
                startIndex == C.INDEX_UNSET || resolved.size == mediaItems.size -> startIndex
                else -> resolved.indexOfFirst { it.mediaId == mediaItems.getOrNull(startIndex)?.mediaId }.coerceAtLeast(0)
            }
            shuffleFromCurrent = true
            MediaItemsWithStartPosition(resolved, index, startPositionMs)
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaItemsWithStartPosition> = scope.future {
            savedItems() ?: throw UnsupportedOperationException("No hay una cola guardada")
        }

        private suspend fun resolve(items: List<MediaItem>) =
            library.tracksByIds(items.mapNotNull { it.mediaId.toLongOrNull() }).map { it.toMediaItem() }
    }

    /** Sigue a lo que suena, sea el teléfono o un equipo DLNA. */
    private inner class PlayingListener : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            listens.onPlayingChanged(isPlaying)
            ticker?.cancel()
            if (isPlaying) {
                consecutiveErrors = 0
                ticker = scope.launch {
                    while (isActive) {
                        currentDuration = active.duration.orZero()
                        delay(POSITION_SAVE_MS)
                        savePosition()
                    }
                }
            } else {
                savePosition()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState != Player.STATE_ENDED) return
            recordListen(null)
            // Al volver, la cola terminada empieza por el principio y no en el último segundo.
            writes.launch { queueStore.savePosition(0, 0) }
        }
    }

    private inner class QueueListener : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            recordListen(mediaItem?.mediaId?.toLongOrNull())
            currentId.value = mediaItem?.mediaId?.toLongOrNull()
            currentDuration = mediaItem?.mediaMetadata?.durationMs ?: 0
            savePosition()
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason != Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) return
            if (shuffleFromCurrent && player.mediaItemCount > 0) {
                shuffleFromCurrent = false
                reshuffle()
            }
            val ids = (0 until player.mediaItemCount).mapNotNull { player.getMediaItemAt(it).mediaId.toLongOrNull() }
            saveQueue?.cancel()
            saveQueue = writes.launch {
                delay(300)
                queueStore.saveQueue(ids)
            }
            savePosition()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            if (shuffleModeEnabled) reshuffle()
            saveModes()
        }
        override fun onRepeatModeChanged(repeatMode: Int) = saveModes()

        /** Sin decodificador, ExoPlayer no da error: avanzaría en silencio hasta el final de la pista. */
        override fun onTracksChanged(tracks: Tracks) {
            // El equipo DLNA puede admitir lo que este teléfono no.
            if (remote != null || tracks.isEmpty || tracks.isTypeSupported(C.TRACK_TYPE_AUDIO)) return
            player.stop()
            skipFailed(PlaybackError.Kind.UNSUPPORTED_FORMAT)
        }

        override fun onPlayerError(error: PlaybackException) { if (remote == null) skipFailed(error.kind()) }

        private fun skipFailed(kind: PlaybackError.Kind) {
            errors.report(kind, player.currentMediaItem?.mediaMetadata?.title?.toString())
            // Sin límite, una cola con todos sus archivos dañados en modo repetir giraría para siempre.
            if (++consecutiveErrors >= player.mediaItemCount.coerceAtMost(MAX_SKIPS)) return
            if (player.hasNextMediaItem() && player.repeatMode != Player.REPEAT_MODE_ONE) {
                player.seekToNextMediaItem()
                player.prepare()
            }
        }
    }

    /** La pista actual encabeza el orden aleatorio: con el orden por defecto, las que cayeran antes no sonarían. */
    private fun reshuffle() {
        val current = player.currentMediaItemIndex
        if (!player.shuffleModeEnabled || current >= player.mediaItemCount) return
        val rest = (0 until player.mediaItemCount).filter { it != current }.shuffled()
        player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder((listOf(current) + rest).toIntArray(), Random.nextLong()))
    }

    private fun recordListen(next: Long?) {
        val done = listens.onTrack(next, currentDuration) ?: return
        val playedAt = System.currentTimeMillis() - (SystemClock.elapsedRealtime() - done.startedAt)
        writes.launch { library.recordPlayback(done.trackId, playedAt, done.listenedMs) }
    }

    private fun savePosition() {
        if (player.mediaItemCount == 0 || active.playbackState == Player.STATE_ENDED) return
        val index = player.currentMediaItemIndex
        val position = active.currentPosition
        writes.launch { queueStore.savePosition(index, position) }
    }

    private fun saveModes() {
        val shuffle = player.shuffleModeEnabled
        val repeat = repeatModeOf(player.repeatMode)
        writes.launch { queueStore.saveModes(shuffle, repeat) }
    }

    override fun onDestroy() {
        savePosition()
        recordListen(null)
        scope.cancel()
        outputs.onVolume = null
        remote?.finish()
        if (remote != null) outputs.leave(null)
        session?.release()
        session = null
        player.removeAnalyticsListener(engine.analytics)
        player.release()
        super.onDestroy()
    }

    private companion object {
        const val POSITION_SAVE_MS = 10_000L
        const val MAX_SKIPS = 10
    }
}
