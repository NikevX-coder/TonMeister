package com.tonmeister.domain

import com.tonmeister.domain.playback.RepeatMode
import com.tonmeister.domain.spotify.SpotifyControls
import com.tonmeister.domain.spotify.SpotifyLink
import com.tonmeister.domain.spotify.SpotifyPlayback
import com.tonmeister.domain.spotify.SpotifyState
import com.tonmeister.domain.spotify.SpotifyTrack
import org.junit.Assert.assertEquals
import org.junit.Test

class SpotifyStateTest {
    private val playing = SpotifyPlayback(SpotifyTrack("u", "t", null, null, 1000), isPlaying = true, canSkipNext = true, canSkipPrevious = true, canSeek = true)
    private val linked = SpotifyState(configured = true, installed = true, loggedIn = true, link = SpotifyLink.CONNECTED, playback = playing)

    @Test fun `solo una cuenta con reproduccion a demanda elige, salta y se desplaza`() {
        val basic = SpotifyControls(toggle = true, next = false, previous = false, seek = false, choose = false)
        assertEquals(basic, linked.copy(onDemand = false).controls)
        assertEquals("Mientras no se sabe, como una cuenta gratuita", basic, linked.copy(onDemand = null).controls)
        assertEquals(SpotifyControls(true, true, true, true, true), linked.copy(onDemand = true).controls)
    }

    @Test fun `se respetan las restricciones de la pista y la falta de conexion`() {
        val ad = linked.copy(onDemand = true, playback = playing.copy(canSkipNext = false, canSeek = false))
        assertEquals(SpotifyControls(toggle = true, next = false, previous = true, seek = false, choose = true), ad.controls)
        assertEquals(SpotifyControls(false, false, false, false, false), linked.copy(onDemand = true, link = SpotifyLink.DISCONNECTED).controls)
    }

    @Test fun `aleatorio y repeticion siguen a la cuenta y a lo que admite la pista`() {
        val all = playing.copy(canShuffle = true, canRepeatAll = true)
        assertEquals(listOf(true, true), linked.copy(onDemand = true, playback = all).controls.run { listOf(shuffle, repeat) })
        assertEquals(listOf(false, false), linked.copy(onDemand = false, playback = all).controls.run { listOf(shuffle, repeat) })
        assertEquals(RepeatMode.ALL, all.nextRepeat)
        assertEquals("Sin repetir canción, vuelve a desactivado", RepeatMode.OFF, all.copy(repeat = RepeatMode.ALL).nextRepeat)
        assertEquals(RepeatMode.ONE, all.copy(repeat = RepeatMode.ALL, canRepeatOne = true).nextRepeat)
    }

    @Test fun `solo las canciones admiten cola y playlists`() {
        assertEquals("x", playing.track.copy(uri = "spotify:track:x").item?.id)
        assertEquals(null, playing.track.copy(uri = "spotify:episode:x").item)
    }
}
