package com.tonmeister.ui.spotify

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.tonmeister.ui.R
import com.tonmeister.ui.common.EmptyState
import com.tonmeister.ui.player.PlayButton
import com.tonmeister.ui.player.SeekBar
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
fun SpotifyPane(spotify: SpotifyPlayer, onSearch: () -> Unit) {
    val s by spotify.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().testTag("spotify_pane").verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val playback = s.playback
        when {
            !s.loggedIn -> SpotifyConnect(spotify)
            else -> {
                if (playback != null) Playback(spotify, s, playback)
                else if (s.link == SpotifyLink.CONNECTED) EmptyState(stringResource(R.string.spotify_idle), stringResource(R.string.spotify_idle_hint))
                else if (s.error == null) Row(Modifier.padding(32.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.spotify_connecting))
                }
                s.error?.let { Problem(spotify, it, s.errorDetail) }
                if (s.onDemand == false) Text(stringResource(R.string.spotify_free), Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = TmColors.GrayText, textAlign = TextAlign.Center)
                TextButton(onSearch) {
                    Icon(Icons.Outlined.Search, null, Modifier.size(18.dp))
                    Text(stringResource(R.string.spotify_search), Modifier.padding(start = 8.dp))
                }
                TextButton({ spotify.openInSpotify(playback?.track?.uri) }) {
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(18.dp))
                    Text(stringResource(if (s.installed) R.string.spotify_open else R.string.spotify_get), Modifier.padding(start = 8.dp))
                }
                Text(stringResource(R.string.spotify_scope), style = MaterialTheme.typography.bodySmall, color = TmColors.GrayText, textAlign = TextAlign.Center)
            }
        }
    }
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
        SpotifyError.COMMAND_FAILED -> TextButton(spotify::dismissError) { Text(stringResource(R.string.close)) }
        else -> TextButton(spotify::retry) { Text(stringResource(R.string.spotify_retry)) }
    }
}

@Composable
private fun Playback(spotify: SpotifyPlayer, s: SpotifyState, p: SpotifyPlayback) {
    val position by spotify.positionMs.collectAsStateWithLifecycle(0L)
    val c = s.controls
    // Las normas de Spotify piden mostrar la portada entera, sin recortes, efectos ni controles encima.
    BoxWithConstraints(Modifier.fillMaxWidth(), Alignment.Center) {
        val art = Modifier.size(minOf(maxWidth, 280.dp)).clip(RoundedCornerShape(8.dp))
        val bitmap = p.track.artwork as? android.graphics.Bitmap
        if (bitmap != null) Image(bitmap.asImageBitmap(), null, art, contentScale = ContentScale.Fit)
        else Box(art.background(TmColors.Graphite), Alignment.Center) { Icon(Icons.Outlined.Album, null, Modifier.size(96.dp), tint = TmColors.Gray) }
    }
    Spacer(Modifier.height(16.dp))
    Text(p.track.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
    p.track.artist?.let { Text(it, color = TmColors.Silver, textAlign = TextAlign.Center) }
    p.track.album?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = TmColors.GrayText, textAlign = TextAlign.Center) }
    if (c.seek) SeekBar(p.track.uri, position, p.track.durationMs, onSeek = spotify::seekTo)
    else LinearProgressIndicator(
        { if (p.track.durationMs > 0) (position.toFloat() / p.track.durationMs).coerceIn(0f, 1f) else 0f },
        Modifier.fillMaxWidth().padding(vertical = 20.dp).height(2.dp), trackColor = TmColors.GraphiteHigh, drawStopIndicator = {}, gapSize = 0.dp,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(spotify::previous, Modifier.size(56.dp), enabled = c.previous) { Icon(Icons.Filled.SkipPrevious, stringResource(R.string.previous), Modifier.size(36.dp)) }
        PlayButton(p.isPlaying, busy = false, spotify::togglePlay)
        IconButton(spotify::next, Modifier.size(56.dp), enabled = c.next) { Icon(Icons.Filled.SkipNext, stringResource(R.string.next), Modifier.size(36.dp)) }
    }
}
