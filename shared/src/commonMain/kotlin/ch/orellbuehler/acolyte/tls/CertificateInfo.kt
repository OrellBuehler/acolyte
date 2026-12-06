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

    private const val SUPPLEMENTARY = 0x10000
    private const val HIGH_START = 0xD800
    private const val LOW_START = 0xDC00
    private const val TAGS_START = 0xE0000
    private const val TAGS_END = 0xE01EF
    private const val FORMAT_START = 0x1BCA0
    private const val FORMAT_END = 0x1BCA3
    private const val SHORTHAND_START = 0x13430
    private const val SHORTHAND_END = 0x1343F
    private const val MUSICAL_START = 0x1D173
    private const val MUSICAL_END = 0x1D17A
    private const val PRIVATE_PLANES = 0xF0000

    fun clean(
        text: String,
        limit: Int = LIMIT,
    ): String {
        val out = StringBuilder()
        var space = true
        var i = 0
        while (i < text.length) {
            val c = text[i]
            val pair = c.isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate()
            val point = if (pair) SUPPLEMENTARY + ((c.code - HIGH_START) shl 10) + (text[i + 1].code - LOW_START) else c.code
            i += if (pair) 2 else 1
            when {
                c.isSurrogate() && !pair -> Unit
                pair && hiddenSupplementary(point) -> Unit
                !pair && (c.isWhitespace() || c.category == CharCategory.SPACE_SEPARATOR) -> {
                    if (!space) out.append(' ')
                    space = true
                }
                !pair && hidden(c) -> Unit
                else -> {
                    out.append(text.substring(i - (if (pair) 2 else 1), i))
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

    private fun hiddenSupplementary(point: Int): Boolean =
        point in TAGS_START..TAGS_END ||
            point in FORMAT_START..FORMAT_END ||
            point in SHORTHAND_START..SHORTHAND_END ||
            point in MUSICAL_START..MUSICAL_END ||
            point >= PRIVATE_PLANES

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
