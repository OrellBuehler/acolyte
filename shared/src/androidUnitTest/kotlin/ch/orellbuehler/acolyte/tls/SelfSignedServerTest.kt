package ch.orellbuehler.acolyte.tls

import ch.orellbuehler.acolyte.AcolyteSdk
import ch.orellbuehler.acolyte.PARTS_JSON
import ch.orellbuehler.acolyte.api.ApiErrorCode
import ch.orellbuehler.acolyte.meJson
import ch.orellbuehler.acolyte.session.MemoryStore
import ch.orellbuehler.acolyte.session.SessionState
import ch.orellbuehler.acolyte.session.SignInErrorCode
import ch.orellbuehler.acolyte.session.SignInStep
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpsConfigurator
import com.sun.net.httpserver.HttpsServer
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.file.Files
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.X509Certificate
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLException
import javax.net.ssl.X509ExtendedTrustManager
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SelfSignedServerTest {
    private class Identity(
        val context: SSLContext,
        val fingerprint: String,
    )

    private val directory = Files.createTempDirectory("acolyte-tls").toFile()
    private var server: HttpsServer? = null
    private var extra: HttpsServer? = null

    @Volatile
    private var redirectTo = ""

    @AfterTest
    fun cleanUp() {
        server?.stop(0)
        extra?.stop(0)
        directory.deleteRecursively()
    }

    private fun identity(
        name: String,
        subject: String,
        alternative: String,
    ): Identity {
        val file = File(directory, "$name.p12")
        val keytool = File(System.getProperty("java.home"), "bin/keytool").absolutePath
        val process =
            ProcessBuilder(
                keytool,
                "-genkeypair",
                "-alias",
                "server",
                "-keyalg",
                "RSA",
                "-keysize",
                "2048",
                "-sigalg",
                "SHA256withRSA",
                "-dname",
                subject,
                "-ext",
                "san=$alternative",
                "-validity",
                "30",
                "-keystore",
                file.absolutePath,
                "-storetype",
                "PKCS12",
                "-storepass",
                PASSWORD,
                "-keypass",
                PASSWORD,
            ).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        assertEquals(0, process.waitFor(), "keytool failed: $output")
        val store = KeyStore.getInstance("PKCS12")
        file.inputStream().use { store.load(it, PASSWORD.toCharArray()) }
        val certificate = store.getCertificate("server") as X509Certificate
        val keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        keys.init(store, PASSWORD.toCharArray())
        val context = SSLContext.getInstance("TLS").apply { init(keys.keyManagers, null, null) }
        val digest = MessageDigest.getInstance("SHA-256").digest(certificate.encoded)
        return Identity(context, digest.joinToString(":") { "%02X".format(it) })
    }

    private fun serve(
        identity: Identity,
        port: Int = 0,
    ): Int {
        server?.stop(0)
        val https = HttpsServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0)
        https.httpsConfigurator = HttpsConfigurator(identity.context)
        https.createContext("/") { exchange -> answer(exchange) }
        https.start()
        server = https
        return https.address.port
    }

    private fun serveAlso(identity: Identity): Int {
        extra?.stop(0)
        val https = HttpsServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        https.httpsConfigurator = HttpsConfigurator(identity.context)
        https.createContext("/") { exchange -> answer(exchange) }
        https.start()
        extra = https
        return https.address.port
    }

    private fun answer(exchange: HttpExchange) {
        val path = exchange.requestURI.path.removePrefix("/holyarrs")
        val (status, body) =
            when ("${exchange.requestMethod} $path") {
                "GET /api/v1/auth/state" -> 200 to """{"needs_setup":false,"ways":["password"],"min_password_length":8}"""
                "POST /api/v1/auth/login" -> {
                    exchange.responseHeaders.add("Set-Cookie", "holyarrs_session=s1; Path=/holyarrs/; Max-Age=600")
                    200 to """{"name":"admin","csrf":"c"}"""
                }
                "GET /api/v1/auth/me" -> 200 to meJson()
                "GET /api/v1/parts" -> 200 to PARTS_JSON
                "GET /api/v1/my/profile" -> 200 to """{"display_name":"The Admin","username":"admin"}"""
                "GET /api/v1/app/about" -> 200 to """{"version":"1.3.0","go":"go1.26"}"""
                "GET /redirect" -> {
                    exchange.responseHeaders.add("Location", redirectTo)
                    302 to ""
                }
                else -> 404 to """{"error":"not found"}"""
            }
        val bytes = body.toByteArray()
        exchange.responseHeaders.add("Content-Type", "application/json")
        exchange.sendResponseHeaders(status, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    private val home = identity("home", "CN=nas.local, O=Home Lab", "dns:nas.local")

    private suspend fun signIn(
        sdk: AcolyteSdk,
        address: String,
    ) {
        val flow = sdk.signIn()
        flow.connect(address)
        assertEquals(
            SignInErrorCode.TLS,
            flow.state.value.error
                ?.code,
        )
        flow.trustCertificate(assertNotNull(flow.state.value.certificate).sha256)
        assertEquals(SignInStep.CREDENTIALS, flow.state.value.step)
        flow.signIn("admin", "secret")
        assertIs<SessionState.SignedIn>(sdk.session.state.value)
    }

    @Test
    fun anUnknownSelfSignedCertificateIsRefusedAndDescribed() =
        runBlocking<Unit> {
            val port = serve(home)
            val sdk = AcolyteSdk(MemoryStore(), "test")
            val flow = sdk.signIn()
            flow.connect("https://127.0.0.1:$port/holyarrs")

            assertEquals(SignInStep.SERVER, flow.state.value.step)
            assertEquals(
                SignInErrorCode.TLS,
                flow.state.value.error
                    ?.code,
            )
            val offered = assertNotNull(flow.state.value.certificate)
            assertEquals(home.fingerprint, offered.sha256)
            assertEquals("127.0.0.1", offered.host)
            assertEquals(port, offered.port)
            assertTrue(offered.selfSigned)
            assertTrue(offered.nameMismatch)
            assertFalse(offered.deviceTrusted)
            assertFalse(offered.changed)
            assertTrue(offered.subject.contains("CN=nas.local"), offered.subject)
            assertTrue(offered.names.contains("nas.local"), offered.names.toString())
        }

    @Test
    fun decliningLeavesTheServerRefused() =
        runBlocking<Unit> {
            val port = serve(home)
            val sdk = AcolyteSdk(MemoryStore(), "test")
            val flow = sdk.signIn()
            flow.connect("https://127.0.0.1:$port/holyarrs")
            flow.declineCertificate(assertNotNull(flow.state.value.certificate).sha256)
            flow.connect("https://127.0.0.1:$port/holyarrs")
            assertEquals(
                SignInErrorCode.TLS,
                flow.state.value.error
                    ?.code,
            )
            assertNotNull(flow.state.value.certificate)
        }

    @Test
    fun trustingTheCertificatePinsItForThatHostAndPortOnly() =
        runBlocking<Unit> {
            val port = serve(home)
            val store = MemoryStore()
            val sdk = AcolyteSdk(store, "test")
            signIn(sdk, "https://127.0.0.1:$port/holyarrs")

            val pin = assertNotNull(sdk.session.trustedCertificate.value)
            assertEquals(home.fingerprint, pin.sha256)
            assertTrue(store.read("connection")!!.contains(home.fingerprint))
            assertNull(sdk.session.refresh())

            val otherPort = serveAlso(home)
            val other = sdk.signIn()
            other.connect("https://127.0.0.1:$otherPort/holyarrs")
            assertEquals(
                SignInErrorCode.TLS,
                other.state.value.error
                    ?.code,
            )
            assertEquals(
                otherPort,
                other.state.value.certificate
                    ?.port,
            )
        }

    @Test
    fun aPlainOkHttpClientHonoursTheSameDecision() =
        runBlocking<Unit> {
            val port = serve(home)
            val sdk = AcolyteSdk(MemoryStore(), "test")
            signIn(sdk, "https://127.0.0.1:$port/holyarrs")

            val client =
                OkHttpClient
                    .Builder()
                    .honoringServerTrust(sdk)
                    .dns { name -> listOf(InetAddress.getByAddress(name, InetAddress.getLoopbackAddress().address)) }
                    .build()
            val pinned = Request.Builder().url("https://127.0.0.1:$port/holyarrs/api/v1/auth/state").build()
            client.newCall(pinned).execute().use { assertEquals(200, it.code) }

            val unpinned = Request.Builder().url("https://localhost:$port/holyarrs/api/v1/auth/state").build()
            val failure = runCatching { client.newCall(unpinned).execute().close() }.exceptionOrNull()
            assertIs<SSLException>(failure, "the unpinned host must fail the handshake, got $failure")
        }

    @Test
    fun aDifferentCertificateOnThePinnedHostIsBlockedUntilConfirmed() =
        runBlocking<Unit> {
            val port = serve(home)
            val store = MemoryStore()
            val sdk = AcolyteSdk(store, "test")
            signIn(sdk, "https://127.0.0.1:$port/holyarrs")

            val replacement = identity("replacement", "CN=nas.local, O=Home Lab", "dns:nas.local")
            serve(replacement, port)

            val error = sdk.session.refresh()
            assertEquals(ApiErrorCode.TLS, error?.code)
            val alert = assertNotNull(sdk.session.certificate.value)
            assertTrue(alert.changed)
            assertEquals(replacement.fingerprint, alert.sha256)
            assertEquals(home.fingerprint, alert.previousSha256)
            assertEquals(
                home.fingerprint,
                sdk.session.trustedCertificate.value
                    ?.sha256,
            )
            assertIs<SessionState.SignedIn>(sdk.session.state.value)

            assertTrue(sdk.session.trustCertificate(alert.sha256))
            assertNull(sdk.session.certificate.value)
            assertEquals(
                replacement.fingerprint,
                sdk.session.trustedCertificate.value
                    ?.sha256,
            )
            assertNull(sdk.session.refresh())
            assertTrue(store.read("connection")!!.contains(replacement.fingerprint))
        }

    @Test
    fun removingTheTrustBlocksTheServerAgain() =
        runBlocking<Unit> {
            val port = serve(home)
            val store = MemoryStore()
            val sdk = AcolyteSdk(store, "test")
            signIn(sdk, "https://127.0.0.1:$port/holyarrs")

            sdk.session.removeCertificateTrust()
            assertNull(sdk.session.trustedCertificate.value)
            assertFalse(store.read("connection")!!.contains(home.fingerprint))
            assertEquals(ApiErrorCode.TLS, sdk.session.refresh()?.code)
            assertEquals(
                home.fingerprint,
                sdk.session.certificate.value
                    ?.sha256,
            )
        }

    @Test
    fun aRestartKeepsTheTrust() =
        runBlocking<Unit> {
            val port = serve(home)
            val store = MemoryStore()
            signIn(AcolyteSdk(store, "test"), "https://127.0.0.1:$port/holyarrs")

            val restarted = AcolyteSdk(store, "test")
            restarted.session.restore()
            assertIs<SessionState.SignedIn>(restarted.session.state.value)
            assertNull(restarted.session.certificate.value)
            assertEquals(
                home.fingerprint,
                restarted.session.trustedCertificate.value
                    ?.sha256,
            )
        }

    @Test
    fun aPinnedHostRedirectingElsewhereGetsNoRelaxedVerification() =
        runBlocking<Unit> {
            val port = serve(home)
            val sdk = AcolyteSdk(MemoryStore(), "test")
            signIn(sdk, "https://127.0.0.1:$port/holyarrs")

            val otherPort = serveAlso(home)
            redirectTo = "https://localhost:$otherPort/holyarrs/api/v1/auth/state"
            val client = loopbackClient(sdk)
            val direct = Request.Builder().url("https://127.0.0.1:$port/holyarrs/api/v1/auth/state").build()
            client.newCall(direct).execute().use { assertEquals(200, it.code) }

            val redirected = Request.Builder().url("https://127.0.0.1:$port/redirect").build()
            val failure = runCatching { client.newCall(redirected).execute().close() }.exceptionOrNull()
            assertIs<SSLException>(failure, "the redirect target must not inherit the pin, got $failure")
        }

    @Test
    fun aPinnedHostRedirectingToAnotherPortOfTheSameNameGetsNoRelaxedVerification() =
        runBlocking<Unit> {
            val port = serve(home)
            val sdk = AcolyteSdk(MemoryStore(), "test")
            signIn(sdk, "https://127.0.0.1:$port/holyarrs")

            val otherPort = serveAlso(home)
            redirectTo = "https://127.0.0.1:$otherPort/holyarrs/api/v1/auth/state"
            val redirected = Request.Builder().url("https://127.0.0.1:$port/redirect").build()
            val failure = runCatching { loopbackClient(sdk).newCall(redirected).execute().close() }.exceptionOrNull()
            assertIs<SSLException>(failure, "another port is another origin, got $failure")
        }

    private val acceptsEveryChain =
        object : X509ExtendedTrustManager() {
            override fun checkClientTrusted(
                chain: Array<X509Certificate>,
                authType: String,
            ) = Unit

            override fun checkClientTrusted(
                chain: Array<X509Certificate>,
                authType: String,
                socket: Socket?,
            ) = Unit

            override fun checkClientTrusted(
                chain: Array<X509Certificate>,
                authType: String,
                engine: SSLEngine?,
            ) = Unit

            override fun checkServerTrusted(
                chain: Array<X509Certificate>,
                authType: String,
            ) = Unit

            override fun checkServerTrusted(
                chain: Array<X509Certificate>,
                authType: String,
                socket: Socket?,
            ) = Unit

            override fun checkServerTrusted(
                chain: Array<X509Certificate>,
                authType: String,
                engine: SSLEngine?,
            ) = Unit

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }

    private fun deviceValidatedClient(
        trust: TlsTrust,
        nameMatches: Boolean,
    ): OkHttpClient {
        val manager = PinningTrustManager(acceptsEveryChain, trust)
        val context = SSLContext.getInstance("TLS").apply { init(null, arrayOf(manager), null) }
        return OkHttpClient
            .Builder()
            .sslSocketFactory(context.socketFactory, manager)
            .hostnameVerifier(PinningHostnameVerifier({ _, _ -> nameMatches }, trust) { _, _, _ -> true })
            .dns { name -> listOf(InetAddress.getByAddress(name, InetAddress.getLoopbackAddress().address)) }
            .build()
    }

    @Test
    fun aChainTheDeviceTrustsWithTheRightNameIsAcceptedAndRemembered() =
        runBlocking<Unit> {
            val port = serve(home)
            val trust = TlsTrust()
            val request = Request.Builder().url("https://127.0.0.1:$port/holyarrs/api/v1/auth/state").build()
            assertFalse(trust.isValidated("127.0.0.1", port))
            deviceValidatedClient(trust, nameMatches = true).newCall(request).execute().use { assertEquals(200, it.code) }
            assertTrue(trust.isValidated("127.0.0.1", port))
            assertNull(trust.rejectionSince(0, "127.0.0.1", port))
        }

    @Test
    fun aChainTheDeviceTrustsWithTheWrongNameIsRefusedAndOffered() =
        runBlocking<Unit> {
            val port = serve(home)
            val trust = TlsTrust()
            val request = Request.Builder().url("https://127.0.0.1:$port/holyarrs/api/v1/auth/state").build()
            val failure =
                runCatching {
                    deviceValidatedClient(
                        trust,
                        nameMatches = false,
                    ).newCall(request).execute().close()
                }.exceptionOrNull()
            assertIs<SSLException>(failure, "the wrong name must fail, got $failure")

            val offered = assertNotNull(trust.rejectionSince(0, "127.0.0.1", port))
            assertEquals(home.fingerprint, offered.sha256)
            assertTrue(offered.nameMismatch)
            assertFalse(offered.previouslyValid)
            assertFalse(trust.isValidated("127.0.0.1", port))
        }

    @Test
    fun aWrongNameOnAServerThatValidatedBeforeIsMarkedPreviouslyValid() =
        runBlocking<Unit> {
            val port = serve(home)
            val trust = TlsTrust()
            val request = Request.Builder().url("https://127.0.0.1:$port/holyarrs/api/v1/auth/state").build()
            deviceValidatedClient(trust, nameMatches = true).newCall(request).execute().close()

            val failure =
                runCatching {
                    deviceValidatedClient(
                        trust,
                        nameMatches = false,
                    ).newCall(request).execute().close()
                }.exceptionOrNull()
            assertIs<SSLException>(failure)
            val offered = assertNotNull(trust.rejectionSince(0, "127.0.0.1", port))
            assertTrue(offered.previouslyValid)
            assertFalse(offered.canTrust)
        }

    private fun clientSkippingTheTrustManager(
        trust: TlsTrust,
        validator: ChainValidator,
    ): OkHttpClient {
        val context = SSLContext.getInstance("TLS").apply { init(null, arrayOf(acceptsEveryChain), null) }
        return OkHttpClient
            .Builder()
            .sslSocketFactory(context.socketFactory, acceptsEveryChain)
            .hostnameVerifier(PinningHostnameVerifier({ _, _ -> true }, trust, validator))
            .dns { name -> listOf(InetAddress.getByAddress(name, InetAddress.getLoopbackAddress().address)) }
            .build()
    }

    @Test
    fun aChainNobodyValidatedIsRefusedWhenTheTrustManagerWasSkipped() =
        runBlocking<Unit> {
            val port = serve(home)
            val trust = TlsTrust()
            val request = Request.Builder().url("https://127.0.0.1:$port/holyarrs/api/v1/auth/state").build()

            val failure =
                runCatching {
                    clientSkippingTheTrustManager(
                        trust,
                    ) { _, _, _ -> false }.newCall(request).execute().close()
                }.exceptionOrNull()

            assertIs<SSLException>(failure, "a chain nobody validated must fail, got $failure")
            assertFalse(trust.isValidated("127.0.0.1", port))
            assertEquals(home.fingerprint, assertNotNull(trust.rejectionSince(0, "127.0.0.1", port)).sha256)
        }

    @Test
    fun theChainIsValidatedForTheNameThatWasRequested() =
        runBlocking<Unit> {
            val port = serve(home)
            val trust = TlsTrust()
            val seen = mutableListOf<String>()
            val request = Request.Builder().url("https://127.0.0.1:$port/holyarrs/api/v1/auth/state").build()
            val client =
                clientSkippingTheTrustManager(trust) { chain, _, host ->
                    seen += host
                    chain.isNotEmpty()
                }

            client.newCall(request).execute().use { assertEquals(200, it.code) }

            assertEquals(listOf("127.0.0.1"), seen)
            assertTrue(trust.isValidated("127.0.0.1", port))
        }

    private fun loopbackClient(sdk: AcolyteSdk): OkHttpClient =
        OkHttpClient
            .Builder()
            .honoringServerTrust(sdk)
            .followRedirects(true)
            .followSslRedirects(true)
            .dns { name -> listOf(InetAddress.getByAddress(name, InetAddress.getLoopbackAddress().address)) }
            .build()

    private companion object {
        const val PASSWORD = "changeit"
    }
}
