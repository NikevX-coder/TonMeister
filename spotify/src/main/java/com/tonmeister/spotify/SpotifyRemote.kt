package com.tonmeister.spotify

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.core.net.toUri
import com.spotify.android.appremote.api.ConnectionParams
import com.spotify.android.appremote.api.Connector
import com.spotify.android.appremote.api.PlayerApi
import com.spotify.android.appremote.api.SpotifyAppRemote
import com.spotify.android.appremote.api.error.AuthenticationFailedException
import com.spotify.android.appremote.api.error.CouldNotFindSpotifyApp
import com.spotify.android.appremote.api.error.NotLoggedInException
import com.spotify.android.appremote.api.error.OfflineModeException
import com.spotify.android.appremote.api.error.UnsupportedFeatureVersionException
import com.spotify.android.appremote.api.error.UserNotAuthorizedException
import com.spotify.protocol.client.CallResult
import com.spotify.protocol.types.Empty
import com.spotify.protocol.types.Image
import com.spotify.protocol.types.PlayerState
import com.spotify.protocol.types.Repeat
import com.tonmeister.domain.metadata.Remote
import com.tonmeister.domain.playback.PlaybackController
import com.tonmeister.domain.playback.RepeatMode
import com.tonmeister.domain.spotify.SpotifyCatalog
import com.tonmeister.domain.spotify.SpotifyError
import com.tonmeister.domain.spotify.SpotifyItem
import com.tonmeister.domain.spotify.SpotifyLink
import com.tonmeister.domain.spotify.SpotifyPlayback
import com.tonmeister.domain.spotify.SpotifyPlayer
import com.tonmeister.domain.spotify.SpotifyState
import com.tonmeister.domain.spotify.SpotifyTokenStore
import com.tonmeister.domain.spotify.SpotifyTrack
import com.tonmeister.integrations.Pkce
import com.tonmeister.integrations.SpotifyConfig
import com.tonmeister.integrations.SpotifyWebApi
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Mando de la aplicación de Spotify mediante App Remote. El audio nunca entra en Tonmeister.
 * Todo el estado se toca en el hilo principal, que es donde el SDK entrega sus respuestas.
 */
@Singleton
class SpotifyRemote @Inject constructor(
    @ApplicationContext private val context: Context,
    private val config: SpotifyConfig,
    private val tokens: SpotifyTokenStore,
    private val web: SpotifyWebApi,
    private val local: PlaybackController,
) : SpotifyPlayer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(SpotifyState(configured = config.configured, installed = installed()))
    override val state = _state.asStateFlow()

    private var remote: SpotifyAppRemote? = null
    private var attached = false
    /** Distingue la conexión vigente de las respuestas tardías de otra ya abandonada. */
    private var generation = 0
    private var failures = 0
    private var retrying: Job? = null
    private var position = 0L
    private var positionAt = 0L

    override val positionMs = flow {
        while (true) {
            val p = _state.value.playback
            val elapsed = if (p?.isPlaying == true) SystemClock.elapsedRealtime() - positionAt else 0
            emit(if (p == null) 0L else (position + elapsed).coerceIn(0, p.track.durationMs.coerceAtLeast(0)))
            delay(250)
        }
    }.distinctUntilChanged().flowOn(Dispatchers.Main.immediate)

    init {
        scope.launch {
            tokens.loggedIn.collect { on ->
                _state.update { it.copy(loggedIn = on) }
                if (on) connect() else disconnect()
            }
        }
        // Nunca suenan las dos fuentes a la vez.
        scope.launch {
            local.state.map { it.isPlaying }.distinctUntilChanged().collect { if (it && _state.value.playback?.isPlaying == true) remote?.playerApi?.pause() }
        }
    }

    private fun installed() = SpotifyAppRemote.isSpotifyInstalled(context)

    override fun login() {
        if (!config.configured) return fail(SpotifyError.NOT_CONFIGURED)
        dismissError()
        context.startActivity(Intent(context, SpotifyLoginActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    internal fun finishLogin(code: String, pkce: Pkce) {
        scope.launch {
            when (val r = web.login(code, pkce)) {
                is Remote.Success -> _state.update { it.copy(session = it.session + 1) }
                is Remote.Failure -> loginFailed("token: ${r.reason}")
                Remote.NotFound -> loginFailed("token: 404")
            }
        }
    }

    internal fun loginFailed(detail: String?) = fail(SpotifyError.LOGIN_FAILED, detail)

    override fun logout() {
        scope.launch {
            remote?.takeIf { _state.value.playback?.isPlaying == true }?.playerApi?.pause()
            tokens.save(null)
            dismissError()
        }
    }

    override fun attach() {
        attached = true
        failures = 0
        _state.update { it.copy(installed = installed()) }
        connect()
    }

    /** La música sigue en Spotify; solo se cierra el mando, como pide su documentación. */
    override fun detach() {
        attached = false
        disconnect()
    }

    override fun retry() {
        failures = 0
        dismissError()
        _state.update { it.copy(installed = installed()) }
        connect()
    }

    private fun connect() {
        val s = _state.value
        if (!attached || !s.configured || !s.loggedIn || s.link != SpotifyLink.DISCONNECTED) return
        if (!s.installed) return fail(SpotifyError.NOT_INSTALLED)
        retrying?.cancel()
        val mine = ++generation
        _state.update { it.copy(link = SpotifyLink.CONNECTING, error = null, errorDetail = null) }
        val params = ConnectionParams.Builder(config.clientId).setRedirectUri(SpotifyConfig.REDIRECT_URI).showAuthView(false).build()
        SpotifyAppRemote.connect(context, params, object : Connector.ConnectionListener {
            override fun onConnected(r: SpotifyAppRemote) {
                if (mine != generation) return SpotifyAppRemote.disconnect(r)
                remote = r
                failures = 0
                _state.update { it.copy(link = SpotifyLink.CONNECTED, error = null, errorDetail = null) }
                r.userApi.subscribeToCapabilities().setEventCallback { c -> if (mine == generation) _state.update { it.copy(onDemand = c.canPlayOnDemand) } }
                r.playerApi.subscribeToPlayerState().setEventCallback { p -> if (mine == generation) publish(p) }
            }

            /** También avisa aquí cuando se pierde un enlace que ya funcionaba. */
            override fun onFailure(t: Throwable) {
                if (mine != generation) return
                disconnect()
                val error = when (t) {
                    is CouldNotFindSpotifyApp -> SpotifyError.NOT_INSTALLED
                    is NotLoggedInException -> SpotifyError.NOT_LOGGED_IN
                    is UserNotAuthorizedException, is AuthenticationFailedException -> SpotifyError.NOT_AUTHORIZED
                    is OfflineModeException -> SpotifyError.OFFLINE
                    is UnsupportedFeatureVersionException -> SpotifyError.UNSUPPORTED
                    else -> SpotifyError.CONNECTION_LOST
                }
                if (error != SpotifyError.CONNECTION_LOST || failures >= MAX_RETRIES) return fail(error, listOfNotNull(t.javaClass.simpleName, t.message).joinToString(": "))
                retrying = scope.launch {
                    delay(1000L shl failures++)
                    connect()
                }
            }
        })
    }

    private fun disconnect() {
        generation++
        retrying?.cancel()
        remote?.let(SpotifyAppRemote::disconnect)
        remote = null
        _state.update { it.copy(link = SpotifyLink.DISCONNECTED, onDemand = null, playback = null) }
    }

    private fun publish(p: PlayerState) {
        position = p.playbackPosition
        positionAt = SystemClock.elapsedRealtime()
        val t = p.track ?: return _state.update { it.copy(playback = null) }
        val old = _state.value.playback?.track?.takeIf { it.uri == t.uri }
        val r = p.playbackRestrictions
        _state.update {
            it.copy(
                playback = SpotifyPlayback(
                    SpotifyTrack(
                        t.uri, t.name.orEmpty(), t.artists?.mapNotNull { a -> a.name }?.joinToString(", ")?.ifEmpty { null }, t.album?.name, t.duration, old?.artwork,
                        item(SpotifyItem.Kind.ALBUM, t.album?.uri, t.album?.name), item(SpotifyItem.Kind.ARTIST, t.artist?.uri, t.artist?.name), old?.saved,
                    ),
                    isPlaying = !p.isPaused, canSkipNext = r.canSkipNext, canSkipPrevious = r.canSkipPrev, canSeek = r.canSeek,
                    shuffle = p.playbackOptions.isShuffling,
                    repeat = when (p.playbackOptions.repeatMode) { Repeat.ONE -> RepeatMode.ONE; Repeat.ALL -> RepeatMode.ALL; else -> RepeatMode.OFF },
                    canShuffle = r.canToggleShuffle, canRepeatAll = r.canRepeatContext, canRepeatOne = r.canRepeatTrack,
                ),
            )
        }
        if (old == null) remote?.userApi?.getLibraryState(t.uri)?.setResultCallback { l -> track(t.uri) { it.copy(saved = if (l.isAdded || l.canAdd) l.isAdded else null) } }
        if (old?.artwork == null && t.imageUri != null) {
            remote?.imagesApi?.getImage(t.imageUri, Image.Dimension.LARGE)?.setResultCallback { image: Bitmap -> track(t.uri) { it.copy(artwork = image) } }
        }
    }

    /** Completa la canción [uri] si todavía es la que suena. */
    private fun track(uri: String, change: (SpotifyTrack) -> SpotifyTrack) = _state.update { s ->
        val now = s.playback
        if (now?.track?.uri != uri) s else s.copy(playback = now.copy(track = change(now.track)))
    }

    private fun item(kind: SpotifyItem.Kind, uri: String?, name: String?): SpotifyItem? {
        val prefix = "spotify:${kind.name.lowercase()}:"
        if (uri?.startsWith(prefix) != true || name.isNullOrEmpty()) return null
        return SpotifyItem(kind, uri.removePrefix(prefix), uri, name, null, null)
    }

    private fun command(allowed: Boolean, call: PlayerApi.() -> CallResult<Empty>) {
        if (allowed) remote?.playerApi?.call()?.setErrorCallback { fail(SpotifyError.COMMAND_FAILED, it.message) }
    }

    private fun pauseLocal() { if (local.state.value.isPlaying) local.togglePlay() }

    override fun play(uri: String) {
        if (!_state.value.controls.choose) return
        pauseLocal()
        command(true) { play(uri) }
    }

    override fun playFrom(context: String, position: Int) {
        if (!_state.value.controls.choose) return
        pauseLocal()
        command(true) { skipToIndex(context, position) }
    }

    override fun togglePlay() {
        val playing = _state.value.playback?.isPlaying == true
        if (!_state.value.controls.toggle) return
        if (!playing) pauseLocal()
        command(true) { if (playing) pause() else resume() }
    }

    override fun next() = command(_state.value.controls.next) { skipNext() }
    override fun previous() = command(_state.value.controls.previous) { skipPrevious() }
    override fun seekTo(positionMs: Long) = command(_state.value.controls.seek) { seekTo(positionMs) }

    override fun setShuffle(on: Boolean) = command(_state.value.controls.shuffle) { setShuffle(on) }
    override fun setRepeat(mode: RepeatMode) = command(_state.value.controls.repeat) {
        setRepeat(when (mode) { RepeatMode.OFF -> Repeat.OFF; RepeatMode.ONE -> Repeat.ONE; RepeatMode.ALL -> Repeat.ALL })
    }
    override fun addToQueue(uri: String) = command(_state.value.controls.choose) { queue(uri) }

    override fun setSaved(saved: Boolean) {
        val uri = _state.value.playback?.track?.uri ?: return
        val api = remote?.userApi ?: return
        (if (saved) api.addToLibrary(uri) else api.removeFromLibrary(uri))
            .setResultCallback { track(uri) { it.copy(saved = saved) }; libraryChanged() }
            .setErrorCallback { fail(SpotifyError.COMMAND_FAILED, it.message) }
    }

    override fun libraryChanged() = _state.update { it.copy(changes = it.changes + 1) }

    override fun openInSpotify(uri: String?) {
        val target = if (installed()) (uri ?: "spotify:").toUri() else "market://details?id=$PACKAGE".toUri()
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            fail(SpotifyError.NOT_INSTALLED)
        }
    }

    private fun fail(e: SpotifyError, detail: String? = null) = _state.update { it.copy(error = e, errorDetail = detail?.take(200)) }
    override fun dismissError() = _state.update { it.copy(error = null, errorDetail = null) }

    private companion object {
        const val MAX_RETRIES = 3
        const val PACKAGE = "com.spotify.music"
    }
}

@Module
@InstallIn(SingletonComponent::class)
interface SpotifyModule {
    @Binds fun player(impl: SpotifyRemote): SpotifyPlayer
    @Binds fun catalog(impl: SpotifyWebApi): SpotifyCatalog
}
