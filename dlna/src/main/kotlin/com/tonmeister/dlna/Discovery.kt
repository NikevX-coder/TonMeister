package com.tonmeister.dlna

import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.net.URI
import org.w3c.dom.Document
import org.w3c.dom.Element

/** Equipo de la red capaz de reproducir música. */
data class RendererInfo(val id: String, val name: String, val model: String?, val transport: URI, val rendering: URI?, val connection: URI?)

/** Busca reproductores DLNA con SSDP. Sus funciones bloquean: se llaman fuera del hilo principal. */
object Discovery {
    /** Pregunta por todas las interfaces locales y entrega cada equipo una vez, según responden. */
    fun search(durationMs: Long = 4_000, active: () -> Boolean = { true }, onFound: (RendererInfo) -> Unit) {
        val sockets = localAddresses().mapNotNull { runCatching { DatagramSocket(InetSocketAddress(it, 0)).apply { soTimeout = 150 } }.getOrNull() }
        if (sockets.isEmpty()) throw IOException("Sin red local")
        try {
            val seen = HashSet<String>()
            val end = System.nanoTime() + durationMs * 1_000_000
            var sent = 0
            var next = 0L
            val buffer = ByteArray(4096)
            while (System.nanoTime() < end && active()) {
                // UDP no garantiza la entrega: se repite la pregunta.
                if (sent < 3 && System.nanoTime() >= next) {
                    sent++
                    next = System.nanoTime() + 700_000_000
                    val group = InetAddress.getByName(GROUP)
                    for (s in sockets) TARGETS.forEach { t -> runCatching { question(t).let { s.send(DatagramPacket(it, it.size, group, PORT)) } } }
                }
                for (s in sockets) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    try { s.receive(packet) } catch (_: SocketTimeoutException) { continue }
                    val location = location(String(packet.data, 0, packet.length), packet.address) ?: continue
                    if (seen.size < MAX_DEVICES && seen.add(location.toString())) runCatching { describe(location) }.getOrNull()?.let(onFound)
                }
            }
        } finally {
            sockets.forEach(DatagramSocket::close)
        }
    }

    private fun question(target: String) =
        "M-SEARCH * HTTP/1.1\r\nHOST: $GROUP:$PORT\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: $target\r\n\r\n".toByteArray()

    /** Solo vale la dirección del propio equipo que responde: así no puede dirigir las peticiones a otro sitio. */
    internal fun location(reply: String, from: InetAddress): URI? {
        if (!reply.startsWith("HTTP/1.1 200") && !reply.startsWith("HTTP/1.0 200")) return null
        val value = reply.lineSequence().firstOrNull { it.startsWith("location:", ignoreCase = true) }?.substringAfter(':')?.trim() ?: return null
        val uri = runCatching { URI(value) }.getOrNull() ?: return null
        return uri.takeIf { it.scheme == "http" && it.host == from.hostAddress && from.isLocal() }
    }

    fun describe(location: URI): RendererInfo? {
        val r = LanHttp.get(location)
        return if (r.code == 200) parse(r.body, location) else null
    }

    internal fun parse(xml: String, location: URI): RendererInfo? {
        val doc = Xml.parse(xml)
        val base = doc.text("URLBase")?.let { runCatching { URI(it) }.getOrNull() }?.takeIf { it.host == location.host } ?: location
        // El reproductor puede estar dentro de otro equipo: vale el que ofrece AVTransport.
        val device = doc.all("device").firstOrNull { d -> d.services().any { it.first.contains(":AVTransport:") } } ?: return null
        val services = device.services()
        fun control(name: String): URI? = services.firstOrNull { it.first.contains(":$name:") }?.second
            ?.let { runCatching { base.resolve(it) }.getOrNull() }?.takeIf { it.scheme == "http" && it.host == location.host }
        return RendererInfo(
            id = device.child("UDN") ?: return null,
            name = device.child("friendlyName")?.take(80)?.ifBlank { null } ?: location.host,
            model = device.child("modelName")?.take(80),
            transport = control("AVTransport") ?: return null, rendering = control("RenderingControl"), connection = control("ConnectionManager"),
        )
    }

    private fun Element.services(): List<Pair<String, String>> = children("serviceList").flatMap { it.children("service") }.mapNotNull { s ->
        (s.child("serviceType") ?: return@mapNotNull null) to (s.child("controlURL") ?: return@mapNotNull null)
    }

    private fun localAddresses(): List<InetAddress> = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        .filter { runCatching { it.isUp && !it.isLoopback && it.supportsMulticast() }.getOrDefault(false) }
        .flatMap { it.inetAddresses.toList() }.filter { it is Inet4Address && it.isSiteLocalAddress }

    private const val GROUP = "239.255.255.250"
    private const val PORT = 1900
    private const val MAX_DEVICES = 50
    private val TARGETS = listOf("urn:schemas-upnp-org:device:MediaRenderer:1", "urn:schemas-upnp-org:service:AVTransport:1")
}

internal object Xml {
    fun parse(xml: String): Document {
        // Sin DTD no hay entidades externas ni expansiones maliciosas; ningún equipo UPnP las necesita.
        if (xml.contains("<!DOCTYPE", ignoreCase = true)) throw IOException("XML no admitido")
        return try {
            javax.xml.parsers.DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder()
                .apply { setErrorHandler(null) }.parse(xml.trim().trimStart('\uFEFF').byteInputStream())
        } catch (e: org.xml.sax.SAXException) {
            throw IOException("XML no válido", e)
        }
    }

    fun escape(s: String) = s.filter { it >= ' ' || it == '\t' }.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}

internal fun Document.all(name: String): List<Element> = getElementsByTagNameNS("*", name).let { l -> List(l.length) { l.item(it) as Element } }
internal fun Document.text(name: String) = all(name).firstOrNull()?.textContent?.trim()?.ifEmpty { null }
internal fun Element.children(name: String): List<Element> = List(childNodes.length) { childNodes.item(it) }.filterIsInstance<Element>().filter { it.localName == name }
internal fun Element.child(name: String) = children(name).firstOrNull()?.textContent?.trim()?.ifEmpty { null }
