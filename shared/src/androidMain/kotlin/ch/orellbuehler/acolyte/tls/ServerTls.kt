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

class ServerTls internal constructor(
    trust: TlsTrust,
) {
    val trustManager: X509TrustManager = PinningTrustManager(platformTrustManager(), trust)

    val socketFactory: SSLSocketFactory =
        SSLContext
            .getInstance("TLS")
            .apply { init(null, arrayOf(trustManager), null) }
            .socketFactory

    val hostnameVerifier: HostnameVerifier = PinningHostnameVerifier(OkHttpClient.Builder().build().hostnameVerifier, trust)
}

fun AcolyteSdk.serverTls(): ServerTls = ServerTls(trust)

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
        if (trust.evaluate(host, port, leaf.encoded, deviceTrusted = rejection == null)) return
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
) : HostnameVerifier {
    override fun verify(
        hostname: String,
        session: SSLSession,
    ): Boolean {
        val pin = trust.pinFor(hostname, session.peerPort)
        if (pin == null) return default.verify(hostname, session)
        val leaf =
            try {
                session.peerCertificates.firstOrNull() as? X509Certificate
            } catch (e: SSLPeerUnverifiedException) {
                null
            }
        return leaf != null && Sha256.fingerprint(leaf.encoded) == pin.sha256
    }
}
