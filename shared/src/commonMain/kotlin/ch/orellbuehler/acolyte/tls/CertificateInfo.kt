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
) {
    val origin: String get() = if (port == HTTPS_PORT) host else "$host:$port"

    internal fun asPin(): CertificateInfo =
        copy(
            expired = false,
            notYetValid = false,
            nameMismatch = false,
            deviceTrusted = false,
            changed = false,
            previousSha256 = "",
        )

    private companion object {
        const val HTTPS_PORT = 443
    }
}
