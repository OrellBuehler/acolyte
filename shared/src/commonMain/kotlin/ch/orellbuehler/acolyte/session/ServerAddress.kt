package ch.orellbuehler.acolyte.session

import ch.orellbuehler.acolyte.tls.HostName
import io.ktor.http.URLBuilder
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.encodedPath

internal object ServerAddress {
    private val TRAILING = listOf("/api/v1", "/login", "/welcome", "/live")
    private const val HTTP_PREFIX = "http://"
    private const val ASCII_LIMIT = 0x80

    fun candidates(input: String): List<String> {
        val text = input.trim()
        if (text.isEmpty() || text.any { it.isWhitespace() }) return emptyList()
        val hasScheme = text.contains("://")
        if (hasScheme && !text.startsWith("http://", ignoreCase = true) && !text.startsWith("https://", ignoreCase = true)) {
            return emptyList()
        }
        val raw = if (hasScheme) listOf(text) else listOf("https://$text", "http://$text")
        return raw.mapNotNull { normalize(it) }.distinct()
    }

    fun keepKnownScheme(
        candidates: List<String>,
        known: String?,
    ): List<String> {
        if (known == null || candidates.size < 2) return candidates
        val knownOrigin = httpsOrigin(known) ?: return candidates
        val match = candidates.firstOrNull { httpsOrigin(it) == knownOrigin } ?: return candidates
        return listOf(match)
    }

    fun upgradeToKnown(
        address: String,
        known: String?,
    ): String {
        val url = parse(address)?.takeIf { it.protocol == URLProtocol.HTTP } ?: return address
        val knownOrigin = known?.let { httpsOrigin(it) } ?: return address
        val typedOrigin = HostName.normalize(url.host) to (url.specifiedPort.takeIf { it != 0 } ?: URLProtocol.HTTPS.defaultPort)
        if (typedOrigin != knownOrigin) return address
        return normalize("https://" + address.trim().substring(HTTP_PREFIX.length)) ?: address
    }

    private fun httpsOrigin(text: String): Pair<String, Int>? {
        val url = parse(text)?.takeIf { it.protocol == URLProtocol.HTTPS } ?: return null
        return HostName.normalize(url.host) to url.port
    }

    private fun parse(text: String): Url? =
        try {
            Url(text)
        } catch (e: IllegalArgumentException) {
            null
        } catch (e: IllegalStateException) {
            null
        }

    fun normalize(text: String): String? {
        val url =
            try {
                Url(text)
            } catch (e: Exception) {
                return null
            }
        if (url.host.isEmpty() || (url.protocol != URLProtocol.HTTP && url.protocol != URLProtocol.HTTPS)) return null
        var path = url.encodedPath.trimEnd('/')
        var trimmed = true
        while (trimmed) {
            trimmed = false
            for (suffix in TRAILING) {
                val at = path.indexOf(suffix)
                if (at >= 0 && (at + suffix.length == path.length || path[at + suffix.length] == '/')) {
                    path = path.substring(0, at).trimEnd('/')
                    trimmed = true
                }
            }
        }
        val host = if (url.host.all { it.code < ASCII_LIMIT }) url.host else HostName.normalize(url.host)
        val builder = URLBuilder(protocol = url.protocol, host = host, port = url.specifiedPort)
        builder.encodedPath = path
        return builder.buildString().trimEnd('/')
    }

    fun displayName(baseUrl: String): String =
        try {
            val url = Url(baseUrl)
            val port = if (url.specifiedPort != 0 && url.specifiedPort != url.protocol.defaultPort) ":${url.specifiedPort}" else ""
            url.host + port + url.encodedPath.trimEnd('/')
        } catch (e: Exception) {
            baseUrl
        }
}
