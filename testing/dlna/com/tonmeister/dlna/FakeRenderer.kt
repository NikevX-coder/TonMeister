package com.tonmeister.dlna

import java.io.Closeable
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/**
 * Equipo DLNA simulado en este mismo dispositivo: descarga de verdad lo que se le ordena reproducir y se detiene al cabo de
 * su duración. No comparte código con lo que prueba. Con [announce] responde también a las búsquedas en la red.
 */
class FakeRenderer(
    private val address: InetAddress = InetAddress.getByName("127.0.0.1"), announce: Boolean = false,
    private val sink: String = "http-get:*:audio/flac:*,http-get:*:audio/mpeg:*,http-get:*:audio/x-wav:*",
) : Closeable {
    private val socket = ServerSocket().apply { bind(InetSocketAddress(address, 0)) }
    val location = URI("http://${address.hostAddress}:${socket.localPort}/desc.xml")
    val actions = CopyOnWriteArrayList<String>()
    @Volatile var metadata = ""
    @Volatile var downloaded = 0
    @Volatile var volume = 30
    @Volatile var state = "NO_MEDIA_PRESENT"
    @Volatile private var url: URI? = null
    @Volatile private var lengthMs = Long.MAX_VALUE
    @Volatile private var base = 0L
    @Volatile private var since = 0L
    private val search = if (announce) MulticastSocket(1900).apply { joinGroup(InetSocketAddress(GROUP, 1900), NetworkInterface.getByInetAddress(address)) } else null

    val positionMs get() = if (state == "PLAYING") base + (System.nanoTime() - since) / 1_000_000 else base
    val title get() = Regex("<dc:title>(.*?)</dc:title>").find(metadata)?.groupValues?.get(1)

    init {
        thread(isDaemon = true) {
            while (!socket.isClosed) {
                val s = runCatching { socket.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { s.use { runCatching { serve(it) } } }
            }
        }
        search?.let { group -> thread(isDaemon = true) { DatagramSocket(InetSocketAddress(address, 0)).use { reply -> runCatching { while (true) answer(group, reply) } } } }
    }

    private fun answer(group: MulticastSocket, reply: DatagramSocket) {
        val p = DatagramPacket(ByteArray(2048), 2048)
        group.receive(p)
        if (!String(p.data, 0, p.length).startsWith("M-SEARCH")) return
        val text = "HTTP/1.1 200 OK\r\nCACHE-CONTROL: max-age=1800\r\nLOCATION: $location\r\nST: urn:schemas-upnp-org:device:MediaRenderer:1\r\nUSN: uuid:1\r\n\r\n".toByteArray()
        reply.send(DatagramPacket(text, text.size, p.address, p.port))
    }

    /** Como si se pulsara un botón del propio equipo. */
    @Synchronized fun press(new: String) { base = if (new == "STOPPED") 0 else positionMs; since = System.nanoTime(); state = new }

    override fun close() { socket.close(); search?.close() }

    private fun InputStream.text() = buildString { while (true) { val c = read(); if (c < 0 || c == '\n'.code) break; if (c != '\r'.code) append(c.toChar()) } }
    private fun InputStream.fields() = generateSequence { text().ifEmpty { null } }.associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }

    private fun serve(s: Socket) {
        val input = s.getInputStream().buffered()
        val request = input.text()
        val fields = input.fields()
        val body = ByteArray(fields["content-length"]?.toInt() ?: 0).also { var n = 0; while (n < it.size) n += input.read(it, n, it.size - n) }.decodeToString()
        val (status, answer) = if (request.startsWith("GET")) "200 OK" to DESCRIPTION else act(fields["soapaction"]!!.trim('"').substringAfter('#'), body)
        val bytes = answer.toByteArray()
        // Por trozos, como muchos equipos reales.
        s.getOutputStream().apply {
            write("HTTP/1.1 $status\r\nTransfer-Encoding: chunked\r\n\r\n${bytes.size.toString(16)}\r\n".toByteArray()); write(bytes); write("\r\n0\r\n\r\n".toByteArray()); flush()
        }
    }

    private fun download(u: URI): Int = Socket(u.host, u.port).use { s ->
        s.getOutputStream().write("GET ${u.rawPath} HTTP/1.1\r\nHost: ${u.host}\r\n\r\n".toByteArray())
        val input = s.getInputStream().buffered()
        if (!input.text().contains(" 200 ")) return -1
        input.fields()
        input.readBytes().size
    }

    @Synchronized private fun act(action: String, body: String): Pair<String, String> {
        fun field(name: String) = Regex("<$name>(.*?)</$name>", RegexOption.DOT_MATCHES_ALL).find(body)!!.groupValues[1]
            .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&amp;", "&")
        if (positionMs >= lengthMs && state == "PLAYING") press("STOPPED")
        if (!action.startsWith("Get")) actions += action
        val out = when (action) {
            "SetAVTransportURI" -> {
                url = URI(field("CurrentURI"))
                metadata = field("CurrentURIMetaData")
                lengthMs = Regex("duration=\"(.*?)\"").find(metadata)?.let { ms(it.groupValues[1]) } ?: Long.MAX_VALUE
                press("STOPPED"); ""
            }
            "Play" -> {
                downloaded = download(url ?: return fault(701))
                if (downloaded < 0) return fault(716)
                press("PLAYING"); ""
            }
            "Pause" -> { press("PAUSED_PLAYBACK"); "" }
            "Stop" -> { press("STOPPED"); "" }
            "Seek" -> { base = ms(field("Target")); since = System.nanoTime(); "" }
            "SetVolume" -> { volume = field("DesiredVolume").toInt(); "" }
            "GetVolume" -> "<CurrentVolume>$volume</CurrentVolume>"
            "GetTransportInfo" -> "<CurrentTransportState>$state</CurrentTransportState>"
            "GetPositionInfo" -> (positionMs / 1000).let { "<RelTime>${it / 3600}:${it / 60 % 60}:${it % 60}</RelTime>" }
            "GetProtocolInfo" -> "<Source></Source><Sink>$sink</Sink>"
            else -> return fault(401)
        }
        return "200 OK" to """<?xml version="1.0"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body><u:${action}Response xmlns:u="x">$out</u:${action}Response></s:Body></s:Envelope>"""
    }

    private fun ms(clock: String) = clock.substringBefore('.').split(':').fold(0L) { t, p -> t * 60 + p.toLong() } * 1000

    private fun fault(code: Int) = "500 Internal Server Error" to
        """<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body><s:Fault><detail><UPnPError xmlns="urn:schemas-upnp-org:control-1-0"><errorCode>$code</errorCode></UPnPError></detail></s:Fault></s:Body></s:Envelope>"""

    companion object {
        private val GROUP = InetAddress.getByName("239.255.255.250")
        private fun service(name: String) = "<service><serviceType>urn:schemas-upnp-org:service:$name:1</serviceType><controlURL>/$name</controlURL></service>"
        const val NAME = "Sala & comedor"
        val DESCRIPTION = """<?xml version="1.0"?><root xmlns="urn:schemas-upnp-org:device-1-0"><device><friendlyName>Sala &amp; comedor</friendlyName><modelName>Simulado</modelName><UDN>uuid:1</UDN>
            <serviceList>${service("AVTransport")}${service("RenderingControl")}${service("ConnectionManager")}</serviceList></device></root>"""

        /** Dirección de este dispositivo en su red local. */
        fun lan(): InetAddress = NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback && it.supportsMulticast() }
            .flatMap { it.inetAddresses.toList() }.first { it is java.net.Inet4Address && it.isSiteLocalAddress }
    }
}
