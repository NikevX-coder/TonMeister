package com.tonmeister.domain

import com.tonmeister.domain.library.DuplicateFinder
import com.tonmeister.domain.library.TextNormalizer
import com.tonmeister.domain.lyrics.LrcParser
import com.tonmeister.domain.metadata.Matcher
import com.tonmeister.domain.metadata.TrackQuery
import com.tonmeister.domain.model.AudioFormatInfo
import com.tonmeister.domain.model.DuplicateReason
import com.tonmeister.domain.model.Track
import com.tonmeister.domain.playback.ListenTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainTest {
    private val query = TrackQuery("Tren al Sur", "Los Prisioneros", "Corazones", 336_000)

    @Test fun `coincidencia exacta es segura`() {
        assertTrue(Matcher.score(query, "Tren al sur", "LOS PRISIONEROS", "Corazones", 335_000) >= Matcher.CONFIDENT)
    }

    @Test fun `el titulo solo nunca basta`() {
        assertTrue(Matcher.score(query, "Tren al Sur", "Otra Banda", null, 200_000) < Matcher.PLAUSIBLE)
        assertTrue(Matcher.score(query, "Tren al Sur", null, null, null) < Matcher.CONFIDENT)
        assertTrue(Matcher.score(query.copy(artist = null, durationMs = 0), "Tren al Sur", "Cualquiera", null, 100_000) < Matcher.CONFIDENT)
    }

    @Test fun `una version en vivo no se confunde con la de estudio`() {
        val studio = Matcher.score(query, "Tren al Sur", "Los Prisioneros", "Corazones", 336_000)
        val live = Matcher.score(query, "Tren al Sur (en vivo)", "Los Prisioneros", "Estadio Nacional", 336_000)
        assertTrue(live < Matcher.CONFIDENT && studio - live >= Matcher.MARGIN)
        assertTrue(Matcher.score(query, "Tren al Sur", "Los Prisioneros", null, 336_000, "live, 2001") < Matcher.CONFIDENT)
    }

    @Test fun `remasterizado y colaboraciones no penalizan`() {
        assertTrue(Matcher.score(query, "Tren al Sur - Remastered 2011", "Los Prisioneros", "Corazones", 336_000) >= Matcher.CONFIDENT)
        assertTrue(Matcher.score(query, "Tren al Sur (feat. Alguien)", "Los Prisioneros feat. Alguien", null, 336_000) >= Matcher.CONFIDENT)
    }

    @Test fun `la duracion distinta impide la coincidencia segura`() {
        assertTrue(Matcher.score(query, "Tren al Sur", "Los Prisioneros", "Corazones", 260_000) < Matcher.CONFIDENT)
    }

    @Test fun `un titulo con parentesis propios se conserva`() {
        assertEquals("i can t get no satisfaction", Matcher.parseTitle("(I Can't Get No) Satisfaction").base)
        assertEquals("live and let die", Matcher.parseTitle("Live and Let Die").base)
    }

    @Test fun `dos candidatos parejos no son una coincidencia segura`() {
        assertFalse(Matcher.isConfident(listOf(0.95, 0.94)))
        assertTrue(Matcher.isConfident(listOf(0.95, 0.80)))
        assertFalse(Matcher.isConfident(emptyList()))
    }

    @Test fun `normaliza acentos y conserva otros alfabetos`() {
        assertEquals("cancion n 1", TextNormalizer.key("  Canción Nº 1!").replace("no", "n"))
        assertEquals("東京", TextNormalizer.key("東京"))
        assertEquals("!!!", TextNormalizer.key("!!!"))
        assertNull(TextNormalizer.clean(" \u0000 "))
    }

    @Test fun `LRC con marcas multiples, desfase y palabras`() {
        val lines = LrcParser.parse("[ti:x]\n[offset:+500]\n[00:10.50][01:02.5]Hola <00:11.00>mundo\n[00:05.123]\ntexto suelto")
        assertEquals(listOf(4_623L, 10_000L, 62_000L), lines.map { it.timeMs })
        assertEquals("Hola mundo", lines[1].text)
        assertEquals("", lines[0].text)
        assertFalse(LrcParser.isLrc("solo texto\n[Coro]"))
        assertTrue(LrcParser.isLrc("[00:01.00]a\n[00:02.00]b"))
    }

    @Test fun `la linea activa sigue la posicion`() {
        val lines = LrcParser.parse("[00:01.00]a\n[00:05.00]b\n[00:05.00]c")
        assertEquals(listOf(-1, 0, 0, 2, 2), listOf(0L, 1_000L, 4_999L, 5_000L, 90_000L).map { LrcParser.activeIndex(lines, it) })
        assertEquals(-1, LrcParser.activeIndex(emptyList(), 10))
    }

    private fun track(id: Long, title: String, artist: String?, ms: Long, size: Long) = Track(
        id, "u$id", title, artist, null, null, null, null, null, null, ms, AudioFormatInfo(null, "audio/flac", null, null, null, null),
        size, "f", null, null, null, false, false,
    )

    @Test fun `duplicados exactos y posibles sin repetir el grupo`() {
        val groups = DuplicateFinder.find(
            listOf(
                track(1, "Uno", "A", 100_000, 500), track(2, "Uno", "A", 100_000, 500),
                track(3, "Dos", "B", 200_000, 10), track(4, "DÓS", "b", 201_000, 20), track(5, "Dos", "B", 260_000, 30),
                track(6, "Tres", null, 5_000, 1), track(7, "Tres", null, 5_000, 2),
            ),
        )
        assertEquals(listOf(DuplicateReason.SAME_FILE_CONTENT to listOf(1L, 2L), DuplicateReason.SAME_RECORDING to listOf(3L, 4L)), groups.map { g -> g.reason to g.tracks.map { it.id } })
    }

    @Test fun `solo cuenta como escuchada la reproduccion real`() {
        var now = 0L
        val t = ListenTracker { now }
        t.onTrack(1, 0)
        t.onPlayingChanged(true); now += 20_000
        t.onPlayingChanged(false); now += 60_000
        t.onPlayingChanged(true); now += 5_000
        assertNull(t.onTrack(2, 200_000))
        now += 31_000
        assertEquals(31_000L, t.onTrack(2, 200_000)!!.listenedMs)
        now += 11_000
        assertEquals(2L, t.onTrack(null, 20_000)!!.trackId)
    }
}
