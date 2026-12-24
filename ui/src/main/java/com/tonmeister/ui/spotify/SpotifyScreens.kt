package com.tonmeister.ui.spotify

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tonmeister.domain.spotify.SpotifyError
import com.tonmeister.domain.spotify.SpotifyLink
import com.tonmeister.domain.spotify.SpotifyPlayback
import com.tonmeister.domain.spotify.SpotifyPlayer
import com.tonmeister.domain.spotify.SpotifyState
import com.tonmeister.domain.spotify.SpotifyTrack
import com.tonmeister.ui.R
import com.tonmeister.ui.common.EmptyState
import com.tonmeister.ui.player.PlayerHeading
import com.tonmeister.ui.player.PlayerLayout
import com.tonmeister.ui.player.SeekBar
import com.tonmeister.ui.player.Transport
import com.tonmeister.ui.theme.TechnicalText
import com.tonmeister.ui.theme.TmColors

@Composable
internal fun spotifyMessage(e: SpotifyError) = stringResource(
    when (e) {
        SpotifyError.NOT_CONFIGURED -> R.string.spotify_not_configured
        SpotifyError.NOT_INSTALLED -> R.string.spotify_err_not_installed
        SpotifyError.NOT_LOGGED_IN -> R.string.spotify_err_not_logged_in
        SpotifyError.NOT_AUTHORIZED -> R.string.spotify_err_not_authorized
        SpotifyError.OFFLINE -> R.string.spotify_err_offline
        SpotifyError.UNSUPPORTED -> R.string.spotify_err_unsupported
        SpotifyError.CONNECTION_LOST -> R.string.spotify_err_lost
        SpotifyError.LOGIN_FAILED -> R.string.spotify_err_login
        SpotifyError.COMMAND_FAILED -> R.string.spotify_err_command
    },
)

/** Invitación a conectar la cuenta, o por qué no se puede. */
@Composable
fun SpotifyConnect(spotify: SpotifyPlayer) {
    val s by spotify.state.collectAsStateWithLifecycle()
    if (!s.configured) return EmptyState(stringResource(R.string.spotify_not_configured), stringResource(R.string.spotify_not_configured_hint))
    EmptyState(stringResource(R.string.spotify_connect_title), s.error?.let { spotifyMessage(it) } ?: stringResource(R.string.spotify_connect_hint)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Detail(s.errorDetail)
            Button(spotify::login) { Text(stringResource(R.string.spotify_connect)) }
            if (!s.installed) TextButton({ spotify.openInSpotify(null) }) { Text(stringResource(R.string.spotify_get)) }
        }
    }
}

/** Mando de Spotify dentro de la pantalla de reproducción. El audio y la cola son de su aplicación. */
@Composable
fun SpotifyPane(spotify: SpotifyPlayer) {
    val s by spotify.state.collectAsStateWithLifecycle()
    val playback = s.playback
    Box(Modifier.fillMaxSize().testTag("spotify_pane")) {
        if (s.loggedIn && playback != null) return@Box PlayerLayout(square = true, { SpotifyCover(playback.track, it) }) {
            Playback(spotify, s, playback)
            Notes(spotify, s)
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            when {
                !s.loggedIn -> return@Column SpotifyConnect(spotify)
                s.link == SpotifyLink.CONNECTED -> EmptyState(stringResource(R.string.spotify_idle), stringResource(R.string.spotify_idle_hint))
                s.error == null -> Row(Modifier.padding(32.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.spotify_connecting))
                }
            }
            Notes(spotify, s)
        }
    }
}

@Composable
private fun Notes(spotify: SpotifyPlayer, s: SpotifyState) = Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
    s.error?.let { Problem(spotify, it, s.errorDetail) }
    if (s.onDemand == false) Text(stringResource(R.string.spotify_free), Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = TmColors.GrayText, textAlign = TextAlign.Center)
    Text(stringResource(R.string.spotify_scope), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = TmColors.GrayText, textAlign = TextAlign.Center)
}

@Composable
private fun Detail(text: String?) {
    if (text != null) Text(text, Modifier.padding(vertical = 8.dp), style = TechnicalText, color = TmColors.GrayText, textAlign = TextAlign.Center)
}

@Composable
private fun Problem(spotify: SpotifyPlayer, e: SpotifyError, detail: String?) = Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(spotifyMessage(e), color = TmColors.Alert, textAlign = TextAlign.Center)
    Detail(detail)
    when (e) {
        SpotifyError.NOT_AUTHORIZED, SpotifyError.LOGIN_FAILED -> TextButton(spotify::login) { Text(stringResource(R.string.spotify_connect)) }
        SpotifyError.NOT_INSTALLED -> Row {
            TextButton({ spotify.openInSpotify(null) }) { Text(stringResource(R.string.spotify_get)) }
            TextButton(spotify::retry) { Text(stringResource(R.string.spotify_retry)) }
        }
        SpotifyError.COMMAND_FAILED -> TextButton(spotify::dismissError) { Text(stringResource(R.string.close)) }
        else -> TextButton(spotify::retry) { Text(stringResource(R.string.spotify_retry)) }
    }
}

/** Las normas de Spotify piden mostrar la portada entera, sin recortes, efectos ni controles encima. */
@Composable
private fun SpotifyCover(track: SpotifyTrack, modifier: Modifier) {
    val shape = modifier.clip(RoundedCornerShape(8.dp))
    val bitmap = track.artwork as? android.graphics.Bitmap
    if (bitmap != null) Image(bitmap.asImageBitmap(), null, shape, contentScale = ContentScale.Fit)
    else Box(shape.background(TmColors.Graphite), Alignment.Center) { Icon(Icons.Outlined.Album, null, Modifier.size(96.dp), tint = TmColors.Gray) }
}

@Composable
private fun Playback(spotify: SpotifyPlayer, s: SpotifyState, p: SpotifyPlayback) {
    val position by spotify.positionMs.collectAsStateWithLifecycle(0L)
    val c = s.controls
    PlayerHeading(p.track.title, listOfNotNull(p.track.artist, p.track.album).joinToString(" · "), null, p.track.saved) { spotify.setSaved(p.track.saved != true) }
    if (c.seek) SeekBar(p.track.uri, position, p.track.durationMs, onSeek = spotify::seekTo)
    else LinearProgressIndicator(
        { if (p.track.durationMs > 0) (position.toFloat() / p.track.durationMs).coerceIn(0f, 1f) else 0f },
        Modifier.fillMaxWidth().padding(vertical = 20.dp).height(2.dp), trackColor = TmColors.GraphiteHigh, drawStopIndicator = {}, gapSize = 0.dp,
    )
    Transport(
        p.isPlaying, busy = false, p.shuffle, p.repeat, spotify::togglePlay, spotify::previous, spotify::next, { spotify.setShuffle(!p.shuffle) }, { spotify.setRepeat(p.nextRepeat) },
        canPrevious = c.previous, canNext = c.next, canShuffle = c.shuffle, canRepeat = c.repeat,
    )
}
