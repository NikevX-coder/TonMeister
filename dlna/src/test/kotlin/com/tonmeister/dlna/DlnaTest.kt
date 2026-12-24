package com.tonmeister.dlna

import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URI
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DlnaTest {
    private val loopback = InetAddress.getByName("127.0.0.1")
    private val data = ByteArray(200_000) { (it * 31).toByte() }
    private fun file(mime: String = "audio/flac") = ServedFile(mime, data.size.toLong()) { data.inputStream().apply { skip(it) } }
    private fun open(u: URI, range: String? = null, method: String = "GET") =
        (u.toURL().openConnection() as HttpURLConnection).apply { requestMethod = method; range?.let { setRequestProperty("Range", it) } }

    @Test fun `solo se aceptan descripciones del equipo que responde`() {
        val from = InetAddress.getByName("192.168.1.20")
        fun reply(l: String) = "HTTP/1.1 200 OK\r\nLOCATION: $l\r\nST: x\r\n\r\n"
        assertEquals(URI("http://192.168.1.20:80/d.xml"), Discovery.location(reply("http://192.168.1.20:80/d.xml"), from))
        assertNull(Discovery.location(reply("http://192.168.1.1/d.xml"), from))
        assertNull(Discovery.location(reply("https://192.168.1.20/d.xml"), from))
        assertNull(Discovery.location(reply("http://8.8.8.8/d.xml"), InetAddress.getByName("8.8.8.8")))
        assertNull(Discovery.location("NOTIFY * HTTP/1.1\r\nLOCATION: http://192.168.1.20/d.xml", from))
        assertThrows(IOException::class.java) { LanHttp.get(URI("http://8.8.8.8/")) }
    }

    @Test fun `una descripcion ajena, con DTD o sin reproductor se rechaza`() {
        val at = URI("http://192.168.1.20:8000/a/d.xml")
        val i = Discovery.parse(FakeRenderer.DESCRIPTION, at)!!
        assertEquals(listOf("Sala & comedor", "Simulado", URI("http://192.168.1.20:8000/AVTransport")), listOf(i.name, i.model, i.transport))
        assertNull(Discovery.parse(FakeRenderer.DESCRIPTION.replace("<controlURL>/AVTransport", "<controlURL>http://10.0.0.9/x"), at))
        assertNull(Discovery.parse(FakeRenderer.DESCRIPTION.replace(":AVTransport:", ":Otro:"), at))
        assertThrows(IOException::class.java) { Discovery.parse("<!DOCTYPE x [<!ENTITY a SYSTEM \"file:///etc/passwd\">]>" + FakeRenderer.DESCRIPTION, at) }
        assertThrows(IOException::class.java) { Discovery.parse("<html>", at) }
    }

    @Test fun `se controla un equipo de principio a fin`() = FakeRenderer().use { fake ->
        val r = Renderer(Discovery.describe(fake.location)!!)
        assertEquals("AVTransport 701", 701, assertThrows(UpnpException::class.java) { r.play() }.code)
        MediaServer(loopback).use { server ->
            val url = server.publish(file()).single()
            r.load(url, MediaDescription("Uno & \"dos\" <3>", "Artista", null, "audio/flac", data.size.toLong(), 61_000, null))
            r.play()
            assertEquals(data.size, fake.downloaded)
            assertEquals(TransportState.PLAYING, r.state())
            val item = Xml.parse(fake.metadata)
            assertEquals("Uno & \"dos\" <3>", item.text("title"))
            assertEquals("0:01:01.000", item.all("res").single().getAttribute("duration"))
        }
        r.seek(12_000)
        assertTrue(r.positionMs()!! in 12_000..14_000)
        r.pause()
        assertEquals(TransportState.PAUSED, r.state())
        r.setVolume(140)
        assertEquals(100, r.volume())
        assertEquals(listOf(true, true, false), listOf("audio/x-flac", "audio/wav", "audio/opus").map(r::accepts))
    }

    @Test fun `el servidor entrega intervalos y olvida lo anterior`() = MediaServer(loopback).use { server ->
        val first = server.publish(file()).single()
        open(first, "bytes=1000-1999").let {
            assertEquals(206, it.responseCode)
            assertEquals("bytes 1000-1999/200000", it.getHeaderField("Content-Range"))
            assertArrayEquals(data.copyOfRange(1000, 2000), it.inputStream.readBytes())
        }
        assertArrayEquals(data.copyOfRange(199_900, 200_000), open(first, "bytes=-100").inputStream.readBytes())
        assertEquals(416, open(first, "bytes=200000-").responseCode)
        open(first, method = "HEAD").let { assertEquals(listOf(200, "200000"), listOf(it.responseCode, it.getHeaderField("Content-Length"))) }
        assertEquals(404, open(first.resolve("/0.flac")).responseCode)
        val second = server.publish(file("audio/mpeg"), file("image/png"))
        assertNotEquals(first, second[0])
        assertTrue(second[0].path.endsWith(".mp3"))
        assertEquals("La anterior sigue una vez", 200, open(first).responseCode)
        server.publish(file(), file("image/png"))
        assertEquals(404, open(first).responseCode)
    }

    @Test fun `otro dispositivo de la red no recibe nada`() {
        MediaServer(InetAddress.getByName("127.0.0.2")).use { server ->
            val port = server.publish(file()).single().port
            val host = server.publish(file()).single().host
            assertThrows(IOException::class.java) { java.net.Socket(host, port, InetAddress.getByName("127.0.0.1"), 0).use { s ->
                s.soTimeout = 2000
                s.getOutputStream().write("GET / HTTP/1.1\r\n\r\n".toByteArray())
                if (s.getInputStream().read() < 0) throw IOException("cerrada")
            } }
        }
    }

    @Test fun `tiempos en el formato de UPnP`() {
        assertEquals("1:02:03", Renderer.clock(3_723_900))
        assertEquals(3_723_000L, Renderer.parseClock("01:02:03.500"))
        assertNull(Renderer.parseClock("NOT_IMPLEMENTED"))
    }
}
