package com.tonmeister.domain

import com.tonmeister.domain.appearance.AppTheme
import com.tonmeister.domain.appearance.Appearance
import com.tonmeister.domain.appearance.Palette
import com.tonmeister.domain.appearance.Palette.Companion.contrast
import com.tonmeister.domain.appearance.Themes
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceTest {
    private fun check(t: AppTheme) {
        val p = Palette.of(t)
        for (ground in listOf(p.background, p.bar, p.panel, p.panelHigh)) {
            assertTrue("$t texto", contrast(p.text, ground) >= 5.5)
            assertTrue("$t secundario", contrast(p.muted, ground) >= 4.4)
            assertTrue("$t acento", contrast(p.accent, ground) >= 4.4)
        }
        assertTrue("$t sobre acento", contrast(p.onAccent, p.accent) >= 4.0)
    }

    @Test fun `todos los temas incluidos se leen bien`() = Themes.all.forEach(::check)

    @Test fun `cualquier combinacion del usuario se puede leer`() {
        val r = Random(5)
        repeat(3_000) {
            fun color() = r.nextInt() or (0xFF shl 24)
            check(AppTheme("propio-1", "x", color(), color(), color(), color(), color()))
        }
    }

    @Test fun `el tema original conserva sus tonos y el claro se reconoce`() {
        assertEquals(Palette.default, Palette.of(Themes.default))
        assertEquals(listOf("titanio"), Themes.all.filter { Palette.of(it).light }.map { it.id })
    }

    @Test fun `guardar elige el tema y borrarlo vuelve al original`() {
        val mine = Themes.default.copy(id = "propio-1", name = "Mío")
        val a = Appearance().with(mine)
        assertEquals(mine, a.theme)
        assertEquals(listOf("Otro"), a.with(mine.copy(name = "Otro")).custom.map { it.name })
        assertEquals(Appearance(), a.without("propio-1"))
        assertEquals(Themes.default, Appearance(selected = "ya no existe").theme)
    }
}
