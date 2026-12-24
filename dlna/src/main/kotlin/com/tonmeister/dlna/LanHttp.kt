package com.tonmeister.dlna

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI

/**
 * Cliente HTTP mínimo para la red local. DLNA no admite HTTPS; con sockets propios, limitados a direcciones privadas,
 * el resto de la aplicación conserva la prohibición de enviar tráfico sin cifrar.
 */
internal object LanHttp {
    class Response(val code: Int, val body: String)

    fun get(url: URI) = request("GET", url, emptyMap(), null)
    fun post(url: URI, headers: Map<String, String>, body: String) = request("POST", url, headers, body)

    private fun request(method: String, url: URI, headers: Map<String, String>, body: String?): Response {
        if (url.scheme != "http" || url.host == null) throw IOException("Dirección no admitida")
        val address = InetAddress.getByName(url.host)
        if (!address.isLocal()) throw IOException("El equipo no está en la red local")
        val port = if (url.port > 0) url.port else 80
        val payload = body?.toByteArray()
        Socket().use { socket ->
            socket.connect(InetSocketAddress(address, port), TIMEOUT_MS)
            socket.soTimeout = TIMEOUT_MS
            val path = (url.rawPath.orEmpty().ifEmpty { "/" }) + (url.rawQuery?.let { "?$it" } ?: "")
            val head = buildString {
                append("$method $path HTTP/1.1\r\nHost: ${url.host}:$port\r\nConnection: close\r\n")
                headers.forEach { (k, v) -> append("$k: $v\r\n") }
                if (payload != null) append("Content-Length: ${payload.size}\r\n")
                append("\r\n")
            }
            socket.getOutputStream().apply {
                write(head.toByteArray())
                payload?.let(::write)
                flush()
            }
            val input = BufferedInputStream(socket.getInputStream())
            val code = input.line().split(' ').getOrNull(1)?.toIntOrNull() ?: throw IOException("Respuesta no válida")
            val fields = input.headers()
            val bytes = when {
                fields["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true -> input.chunked()
                else -> input.upTo(fields["content-length"]?.toLongOrNull() ?: Long.MAX_VALUE)
            }
            return Response(code, bytes.decodeToString())
        }
    }

    private fun InputStream.upTo(length: Long): ByteArray {
        if (length != Long.MAX_VALUE && length !in 0..MAX_BODY) throw IOException("Respuesta demasiado grande")
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (out.size() < length) {
            val n = read(buffer, 0, minOf(buffer.size.toLong(), length - out.size()).toInt())
            if (n < 0) break
            out.write(buffer, 0, n)
            if (out.size() > MAX_BODY) throw IOException("Respuesta demasiado grande")
        }
        return out.toByteArray()
    }

    private fun InputStream.chunked(): ByteArray {
        val out = ByteArrayOutputStream()
        while (true) {
            val size = line().substringBefore(';').trim().toLongOrNull(16) ?: throw IOException("Respuesta no válida")
            if (size == 0L) return out.toByteArray()
            if (size !in 0..MAX_BODY || out.size() + size > MAX_BODY) throw IOException("Respuesta demasiado grande")
            out.write(upTo(size))
            line()
        }
    }

    const val TIMEOUT_MS = 5_000
    private const val MAX_BODY = 512L * 1024
}

internal fun InetAddress.isLocal() = isSiteLocalAddress || isLinkLocalAddress || isLoopbackAddress

/** Lee una línea de cabecera, con límite: el otro extremo no es de confianza. */
internal fun InputStream.line(): String {
    val out = StringBuilder()
    while (true) {
        val c = read()
        if (c < 0) { if (out.isEmpty()) throw IOException("Conexión cerrada") else break }
        if (c == '\n'.code) break
        if (c != '\r'.code) out.append(c.toChar())
        if (out.length > 8192) throw IOException("Cabecera demasiado larga")
    }
    return out.toString()
}

internal fun InputStream.headers(): Map<String, String> {
    val fields = HashMap<String, String>()
    while (true) {
        val l = line()
        if (l.isEmpty()) return fields
        if (fields.size > 64) throw IOException("Demasiadas cabeceras")
        fields[l.substringBefore(':').trim().lowercase()] = l.substringAfter(':', "").trim()
    }
}
