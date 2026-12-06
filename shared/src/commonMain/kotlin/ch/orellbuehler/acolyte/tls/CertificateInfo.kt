package ch.orellbuehler.acolyte.tls

import kotlinx.serialization.Serializable

@Serializable
data class CertificateInfo(
    val host: String,
    val port: Int,
    val sha256: String,
    val subject: String = "",
    val issuer: String = "",
    val notBeforeMillis: Long = 0,
    val notAfterMillis: Long = 0,
    val names: List<String> = emptyList(),
    val selfSigned: Boolean = false,
    val expired: Boolean = false,
    val notYetValid: Boolean = false,
    val nameMismatch: Boolean = false,
    val deviceTrusted: Boolean = false,
    val changed: Boolean = false,
    val previousSha256: String = "",
    val previouslyValid: Boolean = false,
) {
    val origin: String get() = if (port == HTTPS_PORT) host else "$host:$port"

    val canTrust: Boolean get() = !previouslyValid

    internal fun asPin(): CertificateInfo =
        copy(
            expired = false,
            notYetValid = false,
            nameMismatch = false,
            deviceTrusted = false,
            changed = false,
            previousSha256 = "",
            previouslyValid = false,
        )

    internal fun pinToStore(): CertificateInfo? = if (deviceTrusted) null else asPin()

    private companion object {
        const val HTTPS_PORT = 443
    }
}

internal object DisplayText {
    const val LIMIT = 120
    const val MAX_NAMES = 8

    fun clean(
        text: String,
        limit: Int = LIMIT,
    ): String {
        val out = StringBuilder()
        var space = true
        for (c in text) {
            when {
                c.isWhitespace() || c.category == CharCategory.SPACE_SEPARATOR -> {
                    if (!space) out.append(' ')
                    space = true
                }
                hidden(c) -> Unit
                else -> {
                    out.append(c)
                    space = false
                }
            }
        }
        val trimmed = out.toString().trimEnd()
        if (trimmed.length <= limit) return trimmed
        var end = limit - 1
        if (end > 0 && trimmed[end - 1].isHighSurrogate()) end--
        return trimmed.substring(0, end).trimEnd() + "…"
    }

    private fun hidden(c: Char): Boolean =
        when (c.category) {
            CharCategory.CONTROL,
            CharCategory.FORMAT,
            CharCategory.LINE_SEPARATOR,
            CharCategory.PARAGRAPH_SEPARATOR,
            CharCategory.PRIVATE_USE,
            CharCategory.UNASSIGNED,
            -> true
            else -> false
        }
}
