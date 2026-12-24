package com.tonmeister.domain.spotify

import com.tonmeister.domain.metadata.Remote
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

data class SpotifyItem(
    val kind: Kind,
    val id: String,
    val uri: String,
    val title: String,
    val subtitle: String?,
    val imageUrl: String?,
    val durationMs: Long? = null,
    /** Lugar que ocupa en su playlist o álbum. */
    val position: Int? = null,
) {
    enum class Kind { TRACK, ARTIST, ALBUM, PLAYLIST }
}

data class SpotifyPage(val items: List<SpotifyItem>, val nextOffset: Int?)

enum class SpotifyError {
    NOT_CONFIGURED, NOT_INSTALLED, NOT_LOGGED_IN, NOT_AUTHORIZED, OFFLINE, UNSUPPORTED, CONNECTION_LOST, LOGIN_FAILED, COMMAND_FAILED,
}

enum class SpotifyLink { DISCONNECTED, CONNECTING, CONNECTED }

/** [artwork] es la imagen original que entrega Spotify; no se recorta ni se modifica. */
data class SpotifyTrack(
    val uri: String, val title: String, val artist: String?, val album: String?, val durationMs: Long, val artwork: Any? = null,
)

data class SpotifyPlayback(
    val track: SpotifyTrack, val isPlaying: Boolean,
    val canSkipNext: Boolean, val canSkipPrevious: Boolean, val canSeek: Boolean,
)

data class SpotifyState(
    val configured: Boolean = false,
    val installed: Boolean = false,
    val loggedIn: Boolean = false,
    val link: SpotifyLink = SpotifyLink.DISCONNECTED,
    /** Reproducción a demanda, propia de Premium. Null: Spotify todavía no lo ha informado. */
    val onDemand: Boolean? = null,
    val playback: SpotifyPlayback? = null,
    val error: SpotifyError? = null,
    /** Motivo literal que dio Spotify, para poder diagnosticarlo. */
    val errorDetail: String? = null,
    /** Aumenta con cada inicio de sesión: los permisos pueden haber cambiado. */
    val session: Int = 0,
) {
    /**
     * Lo permitido a esta cuenta. Sin la confirmación de Premium solo queda reproducir y pausar: es lo que
     * Spotify recomienda ofrecer a las cuentas gratuitas, que además no pueden desplazarse por la canción.
     */
    val controls get() = SpotifyControls(
        toggle = link == SpotifyLink.CONNECTED && playback != null,
        next = premium && playback?.canSkipNext == true,
        previous = premium && playback?.canSkipPrevious == true,
        seek = premium && playback?.canSeek == true,
        choose = premium,
    )
    private val premium get() = link == SpotifyLink.CONNECTED && onDemand == true
}

data class SpotifyControls(val toggle: Boolean, val next: Boolean, val previous: Boolean, val seek: Boolean, val choose: Boolean)

/** Spotify suena en su propia aplicación. Nada de esto pasa por la cola, la sesión ni el DSP locales. */
interface SpotifyPlayer {
    val state: StateFlow<SpotifyState>
    val positionMs: Flow<Long>

    /** Abre el inicio de sesión oficial de Spotify. */
    fun login()
    /** Borra las credenciales y los datos de la cuenta guardados en el dispositivo. */
    fun logout()

    /** Mantiene el enlace con la aplicación de Spotify mientras la pantalla lo necesita. */
    fun attach()
    fun detach()
    fun retry()

    fun play(uri: String)
    /** Reproduce [context] (playlist o álbum) desde una de sus canciones y sigue con las demás. */
    fun playFrom(context: String, position: Int)
    fun togglePlay()
    fun next()
    fun previous()
    fun seekTo(positionMs: Long)
    /** Abre el elemento en Spotify, o su ficha en la tienda si no está instalado. */
    fun openInSpotify(uri: String?)
    fun dismissError()
}

/** Catálogo de Spotify a través de su Web API. */
interface SpotifyCatalog {
    suspend fun search(query: String, kind: SpotifyItem.Kind, offset: Int = 0): Remote<SpotifyPage>
    suspend fun artistAlbums(artist: SpotifyItem, offset: Int = 0): Remote<SpotifyPage>
    suspend fun albumTracks(album: SpotifyItem, offset: Int = 0): Remote<SpotifyPage>

    /** Lo guardado en la cuenta: canciones, playlists o álbumes. */
    suspend fun saved(kind: SpotifyItem.Kind, offset: Int = 0): Remote<SpotifyPage>
    /** Spotify solo entrega el contenido de las playlists propias o colaborativas. */
    suspend fun playlistTracks(playlist: SpotifyItem, offset: Int = 0): Remote<SpotifyPage>
}

data class SpotifyTokens(val access: String, val refresh: String?, val expiresAtMs: Long) {
    /** Evita que un registro accidental muestre las credenciales. */
    override fun toString() = "SpotifyTokens(***)"
}

interface SpotifyTokenStore {
    val loggedIn: Flow<Boolean>
    suspend fun load(): SpotifyTokens?
    suspend fun save(tokens: SpotifyTokens?)
}
