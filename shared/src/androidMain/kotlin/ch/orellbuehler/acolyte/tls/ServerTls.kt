package ch.orellbuehler.acolyte.tls

import ch.orellbuehler.acolyte.AcolyteSdk
import okhttp3.OkHttpClient
import java.net.Socket
import java.security.KeyStore
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.SSLSession
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509ExtendedTrustManager
import javax.net.ssl.X509TrustManager

internal class ServerTls(
    trust: TlsTrust,
) {
    private val platform: X509TrustManager = platformTrustManager()

    private val trustManager: X509TrustManager = PinningTrustManager(platform, trust)

    private val socketFactory: SSLSocketFactory =
        SSLContext
            .getInstance("TLS")
            .apply { init(null, arrayOf(trustManager), null) }
            .socketFactory

    private val hostnameVerifier: HostnameVerifier =
        PinningHostnameVerifier(OkHttpClient.Builder().build().hostnameVerifier, trust, platform)

    fun applyTo(builder: OkHttpClient.Builder): OkHttpClient.Builder =
        builder.sslSocketFactory(socketFactory, trustManager).hostnameVerifier(hostnameVerifier)
}

fun OkHttpClient.Builder.honoringServerTrust(sdk: AcolyteSdk): OkHttpClient.Builder = ServerTls(sdk.trust).applyTo(this)

private fun platformTrustManager(): X509TrustManager {
    val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
    factory.init(null as KeyStore?)
    return factory.trustManagers.filterIsInstance<X509TrustManager>().first()
}

internal class PinningTrustManager(
    private val delegate: X509TrustManager,
    private val trust: TlsTrust,
) : X509ExtendedTrustManager() {
    override fun checkServerTrusted(
        chain: Array<X509Certificate>,
        authType: String,
    ) = check(chain, authType, null, null)

    override fun checkServerTrusted(
        chain: Array<X509Certificate>,
        authType: String,
        socket: Socket?,
    ) = check(chain, authType, socket, null)

    override fun checkServerTrusted(
        chain: Array<X509Certificate>,
        authType: String,
        engine: SSLEngine?,
    ) = check(chain, authType, null, engine)

    override fun checkClientTrusted(
        chain: Array<X509Certificate>,
        authType: String,
    ) = delegate.checkClientTrusted(chain, authType)

    override fun checkClientTrusted(
        chain: Array<X509Certificate>,
        authType: String,
        socket: Socket?,
    ) = delegate.checkClientTrusted(chain, authType)

    override fun checkClientTrusted(
        chain: Array<X509Certificate>,
        authType: String,
        engine: SSLEngine?,
    ) = delegate.checkClientTrusted(chain, authType)

    override fun getAcceptedIssuers(): Array<X509Certificate> = delegate.acceptedIssuers

    private fun check(
        chain: Array<X509Certificate>,
        authType: String,
        socket: Socket?,
        engine: SSLEngine?,
    ) {
        val rejection =
            try {
                deviceCheck(chain, authType, socket, engine)
                null
            } catch (e: CertificateException) {
                e
            }
        val leaf = chain.firstOrNull() ?: throw rejection ?: CertificateException("The server sent no certificate")
        val session = (socket as? SSLSocket)?.handshakeSession ?: engine?.handshakeSession
        val host = session?.peerHost ?: engine?.peerHost
        val port = session?.peerPort?.takeIf { it > 0 } ?: engine?.peerPort?.takeIf { it > 0 } ?: socket?.port ?: -1
        if (trust.evaluate(host, port, leaf.encoded, deviceTrusted = rejection == null, nameChecked = false)) return
        throw rejection ?: CertificateException("The certificate is not the one trusted for this server")
    }

    private fun deviceCheck(
        chain: Array<X509Certificate>,
        authType: String,
        socket: Socket?,
        engine: SSLEngine?,
    ) {
        when {
            socket != null && delegate is X509ExtendedTrustManager -> delegate.checkServerTrusted(chain, authType, socket)
            engine != null && delegate is X509ExtendedTrustManager -> delegate.checkServerTrusted(chain, authType, engine)
            else -> delegate.checkServerTrusted(chain, authType)
        }
    }
}

internal class PinningHostnameVerifier(
    private val default: HostnameVerifier,
    private val trust: TlsTrust,
    private val platform: X509TrustManager,
) : HostnameVerifier {
    override fun verify(
        hostname: String,
        session: SSLSession,
    ): Boolean {
        val port = session.peerPort
        val chain =
            try {
                session.peerCertificates.filterIsInstance<X509Certificate>()
            } catch (e: SSLPeerUnverifiedException) {
                emptyList()
            }
        val leaf = chain.firstOrNull() ?: return false
        val pin = trust.pinFor(hostname, port)
        if (pin != null) return Sha256.fingerprint(leaf.encoded) == pin.sha256
        if (default.verify(hostname, session) && validatedByDevice(chain)) {
            trust.nameVerified(hostname, port)
            return true
        }
        return trust.evaluate(hostname, port, leaf.encoded, deviceTrusted = false)
    }

    private fun validatedByDevice(chain: List<X509Certificate>): Boolean =
        try {
            platform.checkServerTrusted(
                chain.toTypedArray(),
                if (chain.first().publicKey.algorithm ==
                    "RSA"
                ) {
                    "ECDHE_RSA"
                } else {
                    "ECDHE_ECDSA"
                },
            )
            true
        } catch (e: CertificateException) {
            false
        }
}
