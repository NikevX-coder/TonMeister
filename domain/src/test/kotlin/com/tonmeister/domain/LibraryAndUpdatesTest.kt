package com.tonmeister.domain

import com.tonmeister.domain.library.FolderFilter
import com.tonmeister.domain.library.FolderTree
import com.tonmeister.domain.update.AppRelease
import com.tonmeister.domain.update.AppVersion
import com.tonmeister.domain.update.newerThan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryAndUpdatesTest {
    @Test fun `una carpeta elegida incluye sus subcarpetas y nada mas`() {
        val f = FolderFilter(true, setOf("primary/Music/Jazz"))
        assertTrue(f.accepts("primary/Music/Jazz"))
        assertTrue(f.accepts("primary/Music/Jazz/Miles"))
        assertFalse(f.accepts("primary/Music/Jazz2"))
        assertFalse(f.accepts("primary/Music"))
    }

    @Test fun `sin seleccion o con el modo apagado no se filtra`() {
        assertTrue(FolderFilter(true, emptySet()).accepts("x"))
        assertTrue(FolderFilter(false, setOf("a")).accepts("x"))
    }

    @Test fun `elegir la carpeta superior sustituye a sus subcarpetas`() {
        val f = FolderFilter(true, setOf("a/b", "a/b/c", "ab")).with("a", true)
        assertEquals(setOf("a", "ab"), f.selected)
        assertEquals(setOf("ab"), f.with("a", false).selected)
    }

    @Test fun `el arbol agrega las carpetas superiores y suma sus canciones`() {
        val t = FolderTree(mapOf("primary/Music/B" to 2, "primary/Music/a/x" to 3, "primary/Music" to 1, "1234-ABCD/Rock" to 5))
        assertEquals(listOf("1234-ABCD", "primary"), t.roots)
        val all = t.visible(setOf("primary", "primary/Music", "primary/Music/a"))
        assertEquals(listOf("1234-ABCD", "primary", "primary/Music", "primary/Music/a", "primary/Music/a/x", "primary/Music/B"), all.map { it.path })
        assertEquals(listOf(5, 6, 6, 3, 3, 2), all.map { it.trackCount })
        assertEquals(listOf(0, 0, 1, 2, 3, 2), all.map { it.depth })
        assertFalse(all.last().hasChildren)
    }

    @Test fun `las versiones se ordenan por numero y no por texto`() {
        val ordered = listOf("0.1.0-alpha", "0.1.0-alpha.2", "0.1.0-alpha.10", "0.1.0-beta", "v0.1.0", "0.2", "0.2.1", "0.10.0", "1.0.0+7")
        val parsed = ordered.map { AppVersion.parse(it)!! }
        assertEquals(parsed, parsed.shuffled(java.util.Random(7)).sorted())
        assertEquals(0, AppVersion.parse("0.2")!!.compareTo(AppVersion.parse("0.2.0")!!))
        listOf("", "latest", "v", "1.2.x", "99999999999.0").forEach { assertNull(it, AppVersion.parse(it)) }
    }

    @Test fun `solo se ofrece una version superior a la instalada`() {
        fun r(v: String) = AppRelease(AppVersion.parse(v)!!, "", "", "", 0)
        val list = listOf(r("0.1.0"), r("0.3.0"), r("0.2.0"))
        assertEquals("0.3.0", list.newerThan(AppVersion.parse("0.2.0")!!)!!.version.toString())
        assertNull(list.newerThan(AppVersion.parse("0.3.0")!!))
        assertNull(list.newerThan(AppVersion.parse("0.4.0")!!))
        assertNull(emptyList<AppRelease>().newerThan(AppVersion.parse("0.1.0")!!))
    }
}
