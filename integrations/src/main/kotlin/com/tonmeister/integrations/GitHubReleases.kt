package com.tonmeister.integrations

import com.tonmeister.domain.metadata.Remote
import com.tonmeister.domain.update.AppRelease
import com.tonmeister.domain.update.AppVersion
import com.tonmeister.domain.update.ReleaseSource
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * https://docs.github.com/rest/releases/releases — sin credenciales: 60 peticiones por hora y dirección IP.
 * Un repositorio privado responde 404. No se usa la caché: una respuesta antigua ocultaría versiones nuevas.
 */
class GitHubReleases(
    private val api: ApiClient,
    private val repository: String,
    private val base: HttpUrl = "https://api.github.com/".toHttpUrl(),
    private val limiter: RateLimiter = RateLimiter(1_000),
) : ReleaseSource {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    @Serializable private class Release(
        @SerialName("tag_name") val tag: String,
        @SerialName("html_url") val page: String,
        val body: String? = null,
        val draft: Boolean = false,
        val assets: List<Asset> = emptyList(),
    )
    @Serializable private class Asset(val name: String, val size: Long = 0, @SerialName("browser_download_url") val url: String)

    override val repositoryUrl = "https://github.com/$repository"

    override suspend fun releases(): Remote<List<AppRelease>> {
        val url = base.newBuilder().addPathSegments("repos/$repository/releases").addQueryParameter("per_page", "20").build()
        return when (val r = api.bytes(limiter, url)) {
            is Remote.Success -> try {
                Remote.Success(json.decodeFromString<List<Release>>(r.value.decodeToString()).mapNotNull(::release))
            } catch (_: SerializationException) {
                Remote.Failure(Remote.Reason.INVALID_RESPONSE)
            }
            // Sin credenciales, 403 solo puede significar que se agotó la cuota.
            is Remote.Failure -> if (r.reason == Remote.Reason.UNAUTHORIZED) Remote.Failure(Remote.Reason.RATE_LIMITED) else r
            Remote.NotFound -> Remote.NotFound
        }
    }

    /** Null si es un borrador, no tiene APK o sus enlaces no pertenecen al repositorio. */
    private fun release(r: Release): AppRelease? {
        val version = AppVersion.parse(r.tag)?.takeUnless { r.draft } ?: return null
        val apk = r.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) && it.url.startsWith("$repositoryUrl/") } ?: return null
        if (!r.page.startsWith("$repositoryUrl/")) return null
        return AppRelease(version, r.body.orEmpty().trim(), r.page, apk.url, apk.size)
    }
}
