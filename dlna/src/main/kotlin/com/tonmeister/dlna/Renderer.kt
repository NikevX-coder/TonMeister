package com.tonmeister.dlna

import java.io.IOException
import java.net.URI

class UpnpException(val code: Int?, message: String) : IOException(message)

enum class TransportState { PLAYING, PAUSED, STOPPED, BUFFERING }

/** Lo que el equipo muestra de una canción. */
class MediaDescription(val title: String, val artist: String?, val album: String?, val mime: String, val size: Long, val durationMs: Long, val artwork: URI?)

/** Mando de un equipo DLNA. Sus funciones bloquean y lanzan [IOException] si no responde o rechaza la orden. */
class Renderer(val info: RendererInfo) {
    private var formats: Set<String>? = null

    fun load(url: URI, media: MediaDescription) {
        call(info.transport, AV, "SetAVTransportURI", "CurrentURI" to url.toString(), "CurrentURIMetaData" to didl(url, media))
    }

    fun play() { call(info.transport, AV, "Play", "Speed" to "1") }
    fun pause() { call(info.transport, AV, "Pause") }
    fun stop() { call(info.transport, AV, "Stop") }
    fun seek(positionMs: Long) { call(info.transport, AV, "Seek", "Unit" to "REL_TIME", "Target" to clock(positionMs)) }

    fun state(): TransportState = when (call(info.transport, AV, "GetTransportInfo")["CurrentTransportState"]) {
        "PLAYING" -> TransportState.PLAYING
        "PAUSED_PLAYBACK" -> TransportState.PAUSED
        "TRANSITIONING" -> TransportState.BUFFERING
        else -> TransportState.STOPPED
    }

    /** Null si el equipo no la informa. */
    fun positionMs(): Long? = call(info.transport, AV, "GetPositionInfo")["RelTime"]?.let(::parseClock)

    /** De 0 a 100. Null si no permite cambiarlo. */
    fun volume(): Int? = info.rendering?.let { call(it, RC, "GetVolume", "Channel" to "Master")["CurrentVolume"]?.toIntOrNull()?.coerceIn(0, 100) }
    fun setVolume(value: Int) { info.rendering?.let { call(it, RC, "SetVolume", "Channel" to "Master", "DesiredVolume" to "${value.coerceIn(0, 100)}") } }

    /** Null si el equipo no declara sus formatos: solo queda intentarlo. */
    fun accepts(mime: String): Boolean? {
        val known = formats ?: runCatching {
            info.connection?.let { call(it, CM, "GetProtocolInfo", instance = false)["Sink"] }.orEmpty()
                .split(',').mapNotNull { it.trim().split(':').getOrNull(2)?.substringBefore(';')?.lowercase()?.ifEmpty { null } }.toSet()
        }.getOrDefault(emptySet()).also { formats = it }
        if (known.isEmpty()) return null
        return "*" in known || "audio/*" in known || known.any { normalized(it) == normalized(mime) }
    }

    private fun call(url: URI, service: String, action: String, vararg arguments: Pair<String, String>, instance: Boolean = true): Map<String, String> {
        val fields = (if (instance) listOf("InstanceID" to "0") else emptyList()) + arguments
        val body = """<?xml version="1.0" encoding="utf-8"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body><u:$action xmlns:u="$service">""" +
            fields.joinToString("") { (k, v) -> "<$k>${Xml.escape(v)}</$k>" } + "</u:$action></s:Body></s:Envelope>"
        val r = LanHttp.post(url, mapOf("Content-Type" to "text/xml; charset=\"utf-8\"", "SOAPACTION" to "\"$service#$action\""), body)
        if (r.code != 200) {
            val code = runCatching { Xml.parse(r.body).text("errorCode")?.toIntOrNull() }.getOrNull()
            throw UpnpException(code, "$action: ${code ?: "HTTP ${r.code}"}")
        }
        val answer = Xml.parse(r.body).all("${action}Response").firstOrNull() ?: return emptyMap()
        return List(answer.childNodes.length) { answer.childNodes.item(it) }.filterIsInstance<org.w3c.dom.Element>().associate { it.localName to it.textContent.trim() }
    }

    companion object {
        private const val AV = "urn:schemas-upnp-org:service:AVTransport:1"
        private const val RC = "urn:schemas-upnp-org:service:RenderingControl:1"
        private const val CM = "urn:schemas-upnp-org:service:ConnectionManager:1"

        internal fun clock(ms: Long): String = (ms.coerceAtLeast(0) / 1000).let { "%d:%02d:%02d".format(java.util.Locale.ROOT, it / 3600, it / 60 % 60, it % 60) }

        internal fun parseClock(s: String): Long? {
            val p = s.substringBefore('.').split(':').map { it.toLongOrNull() ?: return null }
            return if (p.size == 3 && p.all { it >= 0 }) (p[0] * 3600 + p[1] * 60 + p[2]) * 1000 else null
        }

        /** El mismo formato recibe varios nombres según el fabricante. */
        internal fun normalized(mime: String) = when (val m = mime.lowercase()) {
            "audio/x-flac" -> "audio/flac"
            "audio/x-wav", "audio/wave", "audio/vnd.wave" -> "audio/wav"
            "audio/mp3", "audio/x-mp3", "audio/mpeg3" -> "audio/mpeg"
            "audio/x-m4a", "audio/m4a", "audio/mp4a-latm" -> "audio/mp4"
            "audio/aac", "audio/x-aac", "audio/aac-adts" -> "audio/vnd.dlna.adts"
            "application/ogg", "audio/x-ogg", "audio/opus", "audio/vorbis" -> "audio/ogg"
            else -> m
        }

        internal fun didl(url: URI, m: MediaDescription): String = buildString {
            append("""<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/">""")
            append("""<item id="1" parentID="0" restricted="1"><dc:title>${Xml.escape(m.title)}</dc:title>""")
            m.artist?.let { append("<dc:creator>${Xml.escape(it)}</dc:creator><upnp:artist>${Xml.escape(it)}</upnp:artist>") }
            m.album?.let { append("<upnp:album>${Xml.escape(it)}</upnp:album>") }
            m.artwork?.let { append("<upnp:albumArtURI>$it</upnp:albumArtURI>") }
            append("<upnp:class>object.item.audioItem.musicTrack</upnp:class>")
            append("""<res protocolInfo="http-get:*:${m.mime}:$FEATURES" size="${m.size}"""")
            if (m.durationMs > 0) append(""" duration="${clock(m.durationMs)}.000"""")
            append(">$url</res></item></DIDL-Lite>")
        }

        /** Admite saltos por bytes y transmisión continua. */
        internal const val FEATURES = "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000"
    }
}
