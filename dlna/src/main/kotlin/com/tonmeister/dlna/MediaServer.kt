package com.tonmeister.dlna

import java.io.BufferedInputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.security.SecureRandom
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Contenido que se puede leer desde cualquier punto. */
class ServedFile(val mime: String, val size: Long, val open: (offset: Long) -> InputStream)

/**
 * Entrega al equipo elegido, y solo a él, los archivos publicados en cada momento. Las direcciones son aleatorias y dejan
 * de valer al publicar otros; no hay listados ni acceso al resto de la biblioteca.
 */
class MediaServer(private val client: InetAddress) : Closeable {
    private val socket = ServerSocket()
    private val workers = ThreadPoolExecutor(0, 8, 10, TimeUnit.SECONDS, SynchronousQueue()) { r -> Thread(r, "dlna-archivo").apply { isDaemon = true } }
    @Volatile private var files = emptyMap<String, ServedFile>()
    private val local = localAddressTowards(client)

    init {
        socket.bind(InetSocketAddress(local, 0))
        Thread({ accept() }, "dlna-servidor").apply { isDaemon = true }.start()
    }

    /** Sustituye lo publicado. Conserva lo anterior una vez, por si el equipo aún lo está terminando. */
    @Synchronized fun publish(vararg new: ServedFile): List<URI> {
        val named = new.map { token() to it }
        files = files.entries.toList().takeLast(KEPT).associate { it.key to it.value } + named
        return named.map { (t, f) -> URI("http", null, local.hostAddress, socket.localPort, "/$t.${extension(f.mime)}", null, null) }
    }

    override fun close() {
        files = emptyMap()
        runCatching { socket.close() }
        workers.shutdownNow()
    }

    private fun accept() {
        while (!socket.isClosed) {
            val s = try { socket.accept() } catch (_: IOException) { return }
            if (s.inetAddress != client) { runCatching { s.close() }; continue }
            try { workers.execute { s.use { runCatching { answer(it) } } } } catch (_: java.util.concurrent.RejectedExecutionException) { runCatching { s.close() } }
        }
    }

    private fun answer(s: Socket) {
        s.soTimeout = 15_000
        val input = BufferedInputStream(s.getInputStream())
        val request = input.line().split(' ')
        val fields = input.headers()
        val out = s.getOutputStream()
        fun head(status: String, vararg lines: String) = out.write(("HTTP/1.1 $status\r\nConnection: close\r\n" + lines.joinToString("") { "$it\r\n" } + "\r\n").toByteArray())
        val method = request.getOrNull(0)
        val file = files[request.getOrNull(1).orEmpty().removePrefix("/").substringBefore('?').substringBefore('.')]
        if (method != "GET" && method != "HEAD") return head("405 Method Not Allowed", "Content-Length: 0")
        if (file == null) return head("404 Not Found", "Content-Length: 0")
        val asked = fields["range"]
        val range = range(asked, file.size)
        if (asked != null && range == null) return head("416 Range Not Satisfiable", "Content-Range: bytes */${file.size}", "Content-Length: 0")
        val (from, to) = range ?: (0L to file.size - 1)
        val common = arrayOf(
            "Content-Type: ${file.mime}", "Content-Length: ${to - from + 1}", "Accept-Ranges: bytes",
            "transferMode.dlna.org: ${if (file.mime.startsWith("image/")) "Interactive" else "Streaming"}", "contentFeatures.dlna.org: ${Renderer.FEATURES}",
        )
        // El archivo se abre antes de responder: si ya no existe, el equipo recibe un error y no una respuesta vacía.
        val content = if (method == "HEAD") null else try { file.open(from) } catch (_: Exception) { return head("404 Not Found", "Content-Length: 0") }
        if (range == null) head("200 OK", *common) else head("206 Partial Content", *common, "Content-Range: bytes $from-$to/${file.size}")
        content?.use { source ->
            val buffer = ByteArray(64 * 1024)
            var left = to - from + 1
            while (left > 0) {
                val n = source.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                if (n < 0) break
                out.write(buffer, 0, n)
                left -= n
            }
        }
        out.flush()
    }

    companion object {
        /** Una pista y su portada. */
        private const val KEPT = 2

        private fun token() = ByteArray(16).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }

        internal fun range(header: String?, size: Long): Pair<Long, Long>? {
            val (a, b) = Regex("bytes=(\\d*)-(\\d*)").matchEntire(header?.trim() ?: return null)?.destructured ?: return null
            val from = a.toLongOrNull()
            val to = b.toLongOrNull()
            return when {
                from != null -> from to minOf(to ?: Long.MAX_VALUE, size - 1)
                to != null && to > 0 -> maxOf(0, size - to) to size - 1
                else -> return null
            }.takeIf { it.first <= it.second && it.first < size }
        }

        internal fun extension(mime: String) = when (Renderer.normalized(mime)) {
            "audio/flac" -> "flac"; "audio/wav" -> "wav"; "audio/mpeg" -> "mp3"; "audio/mp4" -> "m4a"; "audio/vnd.dlna.adts" -> "aac"; "audio/ogg" -> "ogg"
            "image/jpeg" -> "jpg"; "image/png" -> "png"
            else -> "bin"
        }

        /** La dirección de este dispositivo que el equipo puede alcanzar. «Conectar» en UDP no envía nada. */
        private fun localAddressTowards(remote: InetAddress): InetAddress = DatagramSocket().use { it.connect(remote, 9); it.localAddress }
    }
}
