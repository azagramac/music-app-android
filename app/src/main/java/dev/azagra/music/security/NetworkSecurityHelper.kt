package dev.azagra.music.security

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/**
 * Evaluates cleartext (HTTP) server URLs and restricts unencrypted HTTP traffic
 * to local/private networks (LAN, loopback, Tailscale/CGNAT, `.local`/`.lan` hostnames),
 * while rejecting cleartext HTTP requests to public Internet hosts.
 */
object NetworkSecurityHelper {

    fun isHttpUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        return trimmed.startsWith("http://", ignoreCase = true)
    }

    fun isLocalOrPrivateHost(host: String): Boolean {
        val normalized = host.trim().lowercase().removeSurrounding("[", "]")
        if (normalized.isEmpty()) return false
        if (normalized == "localhost" || normalized == "::1") return true
        if (normalized.endsWith(".local") ||
            normalized.endsWith(".lan") ||
            normalized.endsWith(".home") ||
            normalized.endsWith(".internal") ||
            normalized.endsWith(".home.arpa")
        ) {
            return true
        }
        // Single-label hostname without dot (e.g., "nas", "jellyfin")
        if (!normalized.contains('.') && !normalized.contains(':')) return true

        // IPv6 ULA (fc00::/7) and link-local (fe80::/10)
        if (normalized.contains(':')) {
            return normalized.startsWith("fc") ||
                normalized.startsWith("fd") ||
                normalized.startsWith("fe8") ||
                normalized.startsWith("fe9") ||
                normalized.startsWith("fea") ||
                normalized.startsWith("feb")
        }

        // IPv4 private / loopback / link-local / CGNAT (Tailscale 100.64.0.0/10)
        val octets = normalized.split(".")
        if (octets.size == 4) {
            val a = octets[0].toIntOrNull() ?: return false
            val b = octets[1].toIntOrNull() ?: return false
            val c = octets[2].toIntOrNull() ?: return false
            val d = octets[3].toIntOrNull() ?: return false
            if (a !in 0..255 || b !in 0..255 || c !in 0..255 || d !in 0..255) return false

            return when {
                a == 127 -> true // 127.0.0.0/8 loopback
                a == 10 -> true // 10.0.0.0/8 RFC1918
                a == 192 && b == 168 -> true // 192.168.0.0/16 RFC1918
                a == 172 && b in 16..31 -> true // 172.16.0.0/12 RFC1918
                a == 169 && b == 254 -> true // 169.254.0.0/16 link-local
                a == 100 && b in 64..127 -> true // 100.64.0.0/10 CGNAT / Tailscale
                else -> false
            }
        }

        return false
    }

    fun isCleartextAllowedForUrl(rawUrl: String): Boolean {
        val parsed = rawUrl.trim().toHttpUrlOrNull() ?: return false
        return isCleartextAllowedForUrl(parsed)
    }

    fun isCleartextAllowedForUrl(url: HttpUrl): Boolean {
        if (url.isHttps) return true
        return isLocalOrPrivateHost(url.host)
    }

    fun isPublicHttpUrl(rawUrl: String): Boolean {
        if (!isHttpUrl(rawUrl)) return false
        val parsed = rawUrl.trim().toHttpUrlOrNull() ?: return false
        return !isLocalOrPrivateHost(parsed.host)
    }
}

/**
 * OkHttp interceptor that permits HTTPS everywhere and HTTP only on local/private/VPN networks.
 * Prevents credentials and auth tokens from leaking over public cleartext HTTP.
 */
class CleartextGuardInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!NetworkSecurityHelper.isCleartextAllowedForUrl(request.url)) {
            throw IOException(
                "Cleartext HTTP to public host '${request.url.host}' is blocked. Use HTTPS or a local/VPN network."
            )
        }
        return chain.proceed(request)
    }
}
