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
        val validated: List<String> = emptyList(),
        val epoch: Long = 0,
        val anchor: String? = null,
    ) {
        fun with(
            serverPin: CertificateInfo? = this.serverPin,
            pendingPin: CertificateInfo? = this.pendingPin,
            rejections: List<Rejection> = this.rejections,
            seq: Long = this.seq,
            validated: List<String> = this.validated,
            epoch: Long = this.epoch,
            anchor: String? = this.anchor,
        ) = State(serverPin, pendingPin, rejections, seq, validated, epoch, anchor)
    }

    private val state = AtomicReference(State())

    private inline fun update(block: (State) -> State) {
        while (true) {
            val current = state.load()
            if (state.compareAndSet(current, block(current))) return
        }
    }

    fun setServerPin(pin: CertificateInfo?) = update { it.with(serverPin = pin?.stored(), epoch = it.epoch + 1) }

    fun setPendingPin(pin: CertificateInfo?) =
        update {
            val next = pin?.stored()
            if (it.pendingPin?.sha256 == next?.sha256) it.with(pendingPin = next) else it.with(pendingPin = next, epoch = it.epoch + 1)
        }

    fun clearPin(
        host: String,
        port: Int,
    ) {
        val name = normalizeHost(host)
        update {
            it.with(
                serverPin = it.serverPin?.takeUnless { pin -> pin.host == name && pin.port == port },
                pendingPin = it.pendingPin?.takeUnless { pin -> pin.host == name && pin.port == port },
                epoch = it.epoch + 1,
            )
        }
    }

    private fun CertificateInfo.stored(): CertificateInfo = asPin().let { it.copy(host = normalizeHost(it.host)) }

    fun serverPin(): CertificateInfo? = state.load().serverPin

    fun epoch(): Long = state.load().epoch

    fun pinFor(
        host: String,
        port: Int,
    ): CertificateInfo? {
        val current = state.load()
        val name = normalizeHost(host)
        return listOfNotNull(current.pendingPin, current.serverPin).firstOrNull { it.host == name && it.port == port }
    }

    fun isValidated(
        host: String,
        port: Int,
    ): Boolean = key(normalizeHost(host), port) in state.load().validated

    fun setAnchor(origin: Pair<String, Int>?) = update { it.with(anchor = origin?.let { (host, port) -> key(host, port) }) }

    fun rememberValidated(origin: Pair<String, Int>?) {
        origin ?: return
        markValidated(origin.first, origin.second)
    }

    fun nameVerified(
        host: String,
        port: Int,
    ) = markValidated(normalizeHost(host), port)

    fun forget(
        host: String,
        port: Int,
    ) {
        clearPin(host, port)
        forgetValidated(normalizeHost(host), port)
    }

    private fun markValidated(
        name: String,
        port: Int,
    ) {
        val entry = key(name, port)
        if (state.load().validated.lastOrNull() == entry) return
        update { it.with(validated = bounded(it.validated - entry + entry, it.anchor)) }
    }

    private fun bounded(
        entries: List<String>,
        anchor: String?,
    ): List<String> {
        val kept = entries.toMutableList()
        while (kept.size > MAX_VALIDATED) {
            val oldest = kept.indexOfFirst { it != anchor }
            if (oldest < 0) break
            kept.removeAt(oldest)
        }
        return kept
    }

    private fun forgetValidated(
        name: String,
        port: Int,
    ) {
        val entry = key(name, port)
        update { it.with(validated = it.validated - entry, epoch = it.epoch + 1) }
    }

    fun mark(): Long = state.load().seq

    fun rejectionSince(
        mark: Long,
        host: String,
        port: Int,
    ): CertificateInfo? {
        val name = normalizeHost(host)
        val info =
            state
                .load()
                .rejections
                .lastOrNull { it.seq > mark && it.info.host == name && it.info.port == port }
                ?.info ?: return null
        val pin = pinFor(name, port)
        if (pin?.sha256 == info.sha256) return null
        return info.copy(
            changed = pin != null,
            previousSha256 = pin?.sha256.orEmpty(),
            previouslyValid = pin == null && isValidated(name, port),
        )
    }

    fun evaluate(
        host: String?,
        port: Int,
        certificate: ByteArray,
        deviceTrusted: Boolean,
        nameChecked: Boolean = true,
    ): Boolean {
        val name = host?.let { normalizeHost(it) }?.takeIf { it.isNotEmpty() } ?: return deviceTrusted
        val pin = pinFor(name, port)
        if (pin == null && deviceTrusted) {
            if (nameChecked) markValidated(name, port)
            return true
        }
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
            subject = DisplayText.clean(summary?.subject.orEmpty()),
            issuer = DisplayText.clean(summary?.issuer.orEmpty()),
            notBeforeMillis = summary?.notBeforeMillis ?: 0,
            notAfterMillis = summary?.notAfterMillis ?: 0,
            names =
                summary
                    ?.names
                    .orEmpty()
                    .take(DisplayText.MAX_NAMES)
                    .map { DisplayText.clean(it) }
                    .filter { it.isNotEmpty() },
            selfSigned = summary?.selfSigned ?: false,
            expired = summary != null && now > summary.notAfterMillis,
            notYetValid = summary != null && now < summary.notBeforeMillis,
            nameMismatch = summary == null || !X509.matchesHost(host, summary),
            deviceTrusted = deviceTrusted,
            changed = pin != null,
            previousSha256 = pin?.sha256.orEmpty(),
            previouslyValid = pin == null && isValidated(host, port),
        )
    }

    private fun reject(info: CertificateInfo) =
        update {
            val seq = it.seq + 1
            it.with(rejections = (it.rejections + Rejection(seq, info)).takeLast(MAX_REJECTIONS), seq = seq)
        }

    fun pinForUrl(baseUrl: String): CertificateInfo? = originOf(baseUrl)?.let { (host, port) -> pinFor(host, port) }

    fun isValidatedUrl(baseUrl: String): Boolean = originOf(baseUrl)?.let { (host, port) -> isValidated(host, port) } ?: false

    companion object {
        private const val MAX_REJECTIONS = 8
        private const val MAX_VALIDATED = 16

        private fun key(
            host: String,
            port: Int,
        ) = "$host:$port"

        fun originOf(baseUrl: String): Pair<String, Int>? =
            try {
                Url(baseUrl).let { normalizeHost(it.host).takeIf { host -> host.isNotEmpty() }?.let { host -> host to it.port } }
            } catch (e: IllegalArgumentException) {
                null
            } catch (e: IllegalStateException) {
                null
            }

        fun normalizeHost(host: String): String = HostName.normalize(host)
    }
}
