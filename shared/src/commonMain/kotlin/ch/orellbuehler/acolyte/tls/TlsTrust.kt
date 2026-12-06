package ch.orellbuehler.acolyte.tls

import io.ktor.http.Url
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Clock

@OptIn(ExperimentalAtomicApi::class)
internal class TlsTrust(
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private class Rejection(
        val seq: Long,
        val info: CertificateInfo,
    )

    private class State(
        val serverPin: CertificateInfo? = null,
        val pendingPin: CertificateInfo? = null,
        val rejections: List<Rejection> = emptyList(),
        val seq: Long = 0,
    )

    private val state = AtomicReference(State())

    private inline fun update(block: (State) -> State) {
        while (true) {
            val current = state.load()
            if (state.compareAndSet(current, block(current))) return
        }
    }

    fun setServerPin(pin: CertificateInfo?) = update { State(pin?.asPin(), it.pendingPin, it.rejections, it.seq) }

    fun setPendingPin(pin: CertificateInfo?) = update { State(it.serverPin, pin?.asPin(), it.rejections, it.seq) }

    fun serverPin(): CertificateInfo? = state.load().serverPin

    fun pinFor(
        host: String,
        port: Int,
    ): CertificateInfo? {
        val current = state.load()
        val name = normalizeHost(host)
        return listOfNotNull(current.pendingPin, current.serverPin).firstOrNull { it.host == name && it.port == port }
    }

    fun mark(): Long = state.load().seq

    fun rejectionSince(
        mark: Long,
        host: String,
        port: Int,
    ): CertificateInfo? {
        val name = normalizeHost(host)
        return state
            .load()
            .rejections
            .lastOrNull { it.seq > mark && it.info.host == name && it.info.port == port }
            ?.info
    }

    fun evaluate(
        host: String?,
        port: Int,
        certificate: ByteArray,
        deviceTrusted: Boolean,
    ): Boolean {
        val name = host?.let { normalizeHost(it) }?.takeIf { it.isNotEmpty() } ?: return deviceTrusted
        val pin = pinFor(name, port)
        if (pin == null && deviceTrusted) return true
        val fingerprint = Sha256.fingerprint(certificate)
        if (pin != null && pin.sha256 == fingerprint) return true
        reject(describe(name, port, certificate, fingerprint, deviceTrusted, pin))
        return false
    }

    private fun describe(
        host: String,
        port: Int,
        certificate: ByteArray,
        fingerprint: String,
        deviceTrusted: Boolean,
        pin: CertificateInfo?,
    ): CertificateInfo {
        val now = clock()
        val summary = X509.parse(certificate)
        return CertificateInfo(
            host = host,
            port = port,
            sha256 = fingerprint,
            subject = summary?.subject.orEmpty(),
            issuer = summary?.issuer.orEmpty(),
            notBeforeMillis = summary?.notBeforeMillis ?: 0,
            notAfterMillis = summary?.notAfterMillis ?: 0,
            names = summary?.names.orEmpty(),
            selfSigned = summary?.selfSigned ?: false,
            expired = summary != null && now > summary.notAfterMillis,
            notYetValid = summary != null && now < summary.notBeforeMillis,
            nameMismatch = summary == null || !X509.matchesHost(host, summary),
            deviceTrusted = deviceTrusted,
            changed = pin != null,
            previousSha256 = pin?.sha256.orEmpty(),
        )
    }

    private fun reject(info: CertificateInfo) =
        update {
            val seq = it.seq + 1
            State(it.serverPin, it.pendingPin, (it.rejections + Rejection(seq, info)).takeLast(MAX_REJECTIONS), seq)
        }

    fun pinForUrl(baseUrl: String): CertificateInfo? = originOf(baseUrl)?.let { (host, port) -> pinFor(host, port) }

    companion object {
        private const val MAX_REJECTIONS = 8

        fun originOf(baseUrl: String): Pair<String, Int>? =
            try {
                Url(baseUrl).let { normalizeHost(it.host) to it.port }
            } catch (e: IllegalArgumentException) {
                null
            }

        fun normalizeHost(host: String): String =
            host
                .trim()
                .trim('[', ']')
                .trimEnd('.')
                .lowercase()
    }
}
