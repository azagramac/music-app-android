package dev.azagra.music.providers

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/**
 * Builds deterministic, credential-free cache keys for Media3 [androidx.media3.datasource.cache.SimpleCache]
 * so rotating Subsonic salts/tokens (`t`, `s`, `u`, `p`) or Jellyfin `api_key` values never cause
 * redundant re-downloads of already cached tracks, while distinct transcode/quality parameters
 * remain isolated under distinct cache keys.
 */
object StableAudioCacheKey {
    private val VOLATILE_AUTH_PARAMS = setOf(
        "t",
        "s",
        "u",
        "p",
        "c",
        "v",
        "f",
        "api_key",
        "token",
        "auth",
        "passphrase",
        "salt",
        "x-emby-token",
        "x-mediabrowser-token",
        "deviceid",
    )

    /**
     * Produces a canonical, token-free cache key for [url].
     * Pure JVM implementation (no Android `Uri` dependency).
     */
    fun buildStableCacheKey(
        url: String,
        providerId: String? = null,
        remoteId: String? = null,
    ): String {
        val parsed = runCatching { URI(url.trim()) }.getOrNull() ?: return url.trim()
        val host = parsed.host?.lowercase().orEmpty()
        val portPart = if (parsed.port > 0) ":${parsed.port}" else ""
        val path = parsed.rawPath.orEmpty()

        val stableParams = ArrayList<Pair<String, String>>()
        val rawQuery = parsed.rawQuery
        if (!rawQuery.isNullOrBlank()) {
            for (pair in rawQuery.split('&')) {
                if (pair.isBlank()) continue
                val eq = pair.indexOf('=')
                val rawKey = if (eq >= 0) pair.substring(0, eq) else pair
                val rawVal = if (eq >= 0) pair.substring(eq + 1) else ""
                val key = decodePart(rawKey).trim()
                if (key.isEmpty()) continue
                if (key.lowercase() in VOLATILE_AUTH_PARAMS) continue
                stableParams.add(key.lowercase() to decodePart(rawVal).trim())
            }
        }
        stableParams.sortWith(compareBy<Pair<String, String>>({ it.first }, { it.second }))

        val prefix = if (!providerId.isNullOrBlank() && !remoteId.isNullOrBlank()) {
            "prov:${providerId.trim()}:${remoteId.trim()}|"
        } else {
            ""
        }
        val querySuffix = if (stableParams.isEmpty()) {
            ""
        } else {
            "?" + stableParams.joinToString("&") { "${it.first}=${it.second}" }
        }
        return "$prefix$host$portPart$path$querySuffix"
    }

    private fun decodePart(part: String): String = runCatching {
        URLDecoder.decode(part, StandardCharsets.UTF_8.name())
    }.getOrDefault(part)
}
