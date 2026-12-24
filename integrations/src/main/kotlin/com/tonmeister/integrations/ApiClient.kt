package com.tonmeister.integrations

import com.tonmeister.domain.metadata.Provider
import com.tonmeister.domain.metadata.Remote
import com.tonmeister.domain.metadata.Remote.Reason
import java.io.IOException
import java.io.InterruptedIOException
import java.net.UnknownHostException
import kotlin.coroutines.resume
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** Caché persistente de respuestas de texto. La implementación vive en el módulo de datos. */
interface ResponseCache {
    suspend fun get(provider: Provider, key: String): Entry?
    suspend fun put(provider: Provider, key: String, body: String?, ttlMs: Long)

    /** [body] null: el proveedor respondió que no existe. */
    data class Entry(val body: String?, val expired: Boolean)
}

/** Espacia las peticiones y respeta Retry-After. Una instancia por proveedor. */
class RateLimiter(
    private val intervalMs: Long,
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
    private val sleep: suspend (Long) -> Unit = { delay(it) },
) {
    private val mutex = Mutex()
    private var next = Long.MIN_VALUE
    @Volatile private var blockedUntil = Long.MIN_VALUE

    fun blockedSeconds(): Long? = (blockedUntil - now()).takeIf { blockedUntil != Long.MIN_VALUE && it > 0 }?.let { it / 1000 + 1 }

    fun block(seconds: Long) {
        // Margen aleatorio del 30 %: evita que muchos clientes reintenten a la vez.
        blockedUntil = now() + (seconds * 1000 * (1 + Random.nextDouble(0.3))).toLong()
    }

    suspend fun acquire() = mutex.withLock {
        val t = now()
        if (next > t) sleep(next - t)
        next = now() + intervalMs
    }
}

class ApiClient(
    private val http: OkHttpClient,
    private val userAgent: String,
    private val cache: ResponseCache,
) {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    /**
     * Orden: caché vigente → red → caché caducada si la red falla.
     * [cacheKey] no incluye claves de API, que no deben quedar guardadas en claro.
     */
    suspend fun <T> json(
        provider: Provider, limiter: RateLimiter, url: HttpUrl, cacheKey: String, ttlMs: Long = TTL_MS, parse: (Json, String) -> T,
    ): Remote<T> {
        fun decode(body: String, cached: Boolean): Remote<T> = try {
            Remote.Success(parse(json, body), cached)
        } catch (_: SerializationException) {
            Remote.Failure(Reason.INVALID_RESPONSE)
        } catch (_: IllegalArgumentException) {
            Remote.Failure(Reason.INVALID_RESPONSE)
        }

        val stored = cache.get(provider, cacheKey)
        if (stored != null && !stored.expired) return stored.body?.let { decode(it, true) } ?: Remote.NotFound
        return when (val fetched = fetch(limiter, url, MAX_JSON)) {
            is Remote.Success -> {
                val body = fetched.value.decodeToString()
                // Solo se guarda lo que se pudo interpretar.
                decode(body, false).also { if (it is Remote.Success) cache.put(provider, cacheKey, body, ttlMs) }
            }
            Remote.NotFound -> Remote.NotFound.also { cache.put(provider, cacheKey, null, NEGATIVE_TTL_MS) }
            is Remote.Failure -> stored?.body?.let { decode(it, true) } ?: fetched
        }
    }

    suspend fun bytes(limiter: RateLimiter, url: HttpUrl): Remote<ByteArray> = fetch(limiter, url, MAX_IMAGE)

    /** Petición con cabeceras o cuerpo propios. No pasa por la caché. */
    suspend fun send(limiter: RateLimiter, request: Request.Builder): Remote<ByteArray> = fetch(limiter, request, MAX_JSON)

    private suspend fun fetch(limiter: RateLimiter, url: HttpUrl, maxBytes: Long) = fetch(limiter, Request.Builder().url(url), maxBytes)

    /** MusicBrainz rechaza a menudo una petición aislada y pide esperar un segundo: se reintenta una sola vez. */
    private suspend fun fetch(limiter: RateLimiter, request: Request.Builder, maxBytes: Long): Remote<ByteArray> {
        val first = attempt(limiter, request, maxBytes)
        val wait = (first as? Remote.Failure)?.takeIf { it.reason == Reason.RATE_LIMITED }?.retryAfterSeconds ?: return first
        if (wait > MAX_WAIT_S) return first
        delay((limiter.blockedSeconds() ?: 0) * 1000)
        return attempt(limiter, request, maxBytes)
    }

    private suspend fun attempt(limiter: RateLimiter, builder: Request.Builder, maxBytes: Long): Remote<ByteArray> {
        limiter.blockedSeconds()?.let { return Remote.Failure(Reason.RATE_LIMITED, it) }
        limiter.acquire()
        val request = builder.header("User-Agent", userAgent).build()
        return http.newCall(request).await(maxBytes) { response ->
            val retry = response.header("Retry-After")?.toLongOrNull()?.coerceIn(1, 3600)
            when (response.code) {
                404 -> Remote.NotFound
                401, 403 -> Remote.Failure(Reason.UNAUTHORIZED)
                // MusicBrainz señala el exceso de peticiones con 503.
                429, 503 -> (retry ?: DEFAULT_BLOCK_S).let { limiter.block(it); Remote.Failure(Reason.RATE_LIMITED, it) }
                in 500..599 -> Remote.Failure(Reason.UNAVAILABLE)
                else -> Remote.Failure(Reason.INVALID_RESPONSE)
            }
        }
    }

    private suspend fun Call.await(maxBytes: Long, onError: (Response) -> Remote<ByteArray>): Remote<ByteArray> =
        suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { cancel() }
            enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = continuation.resume(Remote.Failure(reason(e)))

                override fun onResponse(call: Call, response: Response) {
                    val result = try {
                        response.use {
                            if (!it.isSuccessful) onError(it) else {
                                val source = it.body.source()
                                // Lee como máximo el límite: Content-Length puede faltar o mentir.
                                if (source.request(maxBytes + 1)) Remote.Failure(Reason.INVALID_RESPONSE) else Remote.Success(source.readByteArray())
                            }
                        }
                    } catch (e: IOException) {
                        Remote.Failure(reason(e))
                    }
                    continuation.resume(result)
                }
            })
        }

    private fun reason(e: IOException) = when (e) {
        is InterruptedIOException -> Reason.TIMEOUT
        is UnknownHostException, is java.net.ConnectException, is java.net.NoRouteToHostException -> Reason.OFFLINE
        else -> Reason.UNAVAILABLE
    }

    companion object {
        private const val MAX_WAIT_S = 3L
        const val TTL_MS = 30L * 24 * 3600 * 1000
        const val NEGATIVE_TTL_MS = 3L * 24 * 3600 * 1000
        private const val DEFAULT_BLOCK_S = 10L
        private const val MAX_JSON = 4L * 1024 * 1024
        private const val MAX_IMAGE = 20L * 1024 * 1024

        fun userAgent(version: String, contact: String) =
            "Tonmeister/$version ( ${contact.ifBlank { "Android music player" }} )"
    }
}
