package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.api.ApiErrorCode
import ch.orellbuehler.acolyte.session.InviteTarget
import ch.orellbuehler.acolyte.session.MemoryStore
import ch.orellbuehler.acolyte.session.SessionState
import ch.orellbuehler.acolyte.session.SignInErrorCode
import ch.orellbuehler.acolyte.session.SignInFlow
import ch.orellbuehler.acolyte.session.SignInStep
import ch.orellbuehler.acolyte.tls.Sha256
import io.ktor.http.URLProtocol
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TlsSessionTest {
    private class HandshakeFailed(
        message: String,
    ) : Exception(message)

    private class Refused : Exception("Connection refused")

    private val stateJson = """{"needs_setup":false,"ways":["password"],"min_password_length":8}"""
    private var presented: ByteArray = TestCertificates.selfSigned
    private var deviceTrusts = false
    private var httpsRefused = false
    private var handshakeMessage = "TLS handshake failed"
    private val schemes = mutableListOf<String>()

    private fun FakeServer.serve() {
        json("GET", "/api/v1/auth/state", stateJson)
        json(
            "POST",
            "/api/v1/auth/login",
            """{"name":"admin","csrf":"c"}""",
            200,
            SET_COOKIE to "holyarrs_session=s1; Path=/holyarrs/; Max-Age=600",
        )
        bootstrapRoutes()
    }

    private fun FakeServer.handshakes(sdk: AcolyteSdk) {
        beforeRequest = {
            schemes += it.url.protocol.name
            if (it.url.protocol == URLProtocol.HTTPS) {
                if (httpsRefused) throw Refused()
                if (!sdk.trust.evaluate(it.url.host, it.url.port, presented, deviceTrusts)) throw HandshakeFailed(handshakeMessage)
            }
        }
    }

    private suspend fun signedIn(
        server: FakeServer,
        sdk: AcolyteSdk,
    ) {
        server.serve()
        server.handshakes(sdk)
        val flow = sdk.signIn()
        flow.connect(BASE)
        flow.trustShown()
        flow.signIn("admin", "pw")
        assertIs<SessionState.SignedIn>(sdk.session.state.value)
    }

    private suspend fun SignInFlow.trustShown() = trustCertificate(assertNotNull(state.value.certificate).sha256)

    private suspend fun signedInWithTheDeviceTrust(
        server: FakeServer,
        sdk: AcolyteSdk,
    ) {
        server.serve()
        server.handshakes(sdk)
        presented = TestCertificates.caLeaf
        deviceTrusts = true
        val flow = sdk.signIn()
        flow.connect(BASE)
        assertNull(flow.state.value.certificate)
        flow.signIn("admin", "pw")
        assertIs<SessionState.SignedIn>(sdk.session.state.value)
    }

    private fun changedCertificate(): ByteArray =
        TestCertificates.selfSigned.copyOf().also {
            it[it.size - 1] =
                (it[it.size - 1] + 1).toByte()
        }

    @Test
    fun anUntrustedCertificateIsOfferedAndNothingIsStored() =
        runTest {
            val server = FakeServer()
            server.serve()
            val store = MemoryStore()
            val sdk = server.sdk(backgroundScope, store)
            server.handshakes(sdk)
            val flow = sdk.signIn()
            flow.connect(BASE)

            val state = flow.state.value
            assertEquals(SignInStep.SERVER, state.step)
            assertEquals(SignInErrorCode.TLS, state.error?.code)
            val prompt = assertNotNull(state.certificate)
            assertEquals("media.example.com", prompt.host)
            assertEquals(443, prompt.port)
            assertEquals(TestCertificates.SELF_SIGNED_SHA256, prompt.sha256)
            assertTrue(prompt.selfSigned)
            assertTrue(prompt.nameMismatch)
            assertFalse(prompt.changed)
            assertNull(sdk.session.trustedCertificate.value)
            assertNull(store.read("connection"))
            assertTrue(server.requests.none { it.path == "/api/v1/auth/login" })
        }

    @Test
    fun decliningLeavesTheErrorAndTheNextTryAsksAgain() =
        runTest {
            val server = FakeServer()
            server.serve()
            val sdk = server.sdk(backgroundScope)
            server.handshakes(sdk)
            val flow = sdk.signIn()
            flow.connect(BASE)
            flow.declineCertificate(assertNotNull(flow.state.value.certificate).sha256)
            assertNull(flow.state.value.certificate)
            assertEquals(
                SignInErrorCode.TLS,
                flow.state.value.error
                    ?.code,
            )

            flow.connect(BASE)
            assertNotNull(flow.state.value.certificate)
            assertEquals(SignInStep.SERVER, flow.state.value.step)
        }

    @Test
    fun trustingPinsTheCertificateWithTheServerAndASecondLaunchKeepsIt() =
        runTest {
            val server = FakeServer()
            val store = MemoryStore()
            val sdk = server.sdk(backgroundScope, store)
            signedIn(server, sdk)

            val pin = assertNotNull(sdk.session.trustedCertificate.value)
            assertEquals(TestCertificates.SELF_SIGNED_SHA256, pin.sha256)
            assertEquals("media.example.com", pin.host)
            assertTrue(store.read("connection")!!.contains(TestCertificates.SELF_SIGNED_SHA256))

            val relaunched = server.sdk(backgroundScope, store)
            server.handshakes(relaunched)
            relaunched.session.restore()
            assertIs<SessionState.SignedIn>(relaunched.session.state.value)
            assertNull(relaunched.session.certificate.value)
            assertEquals(
                TestCertificates.SELF_SIGNED_SHA256,
                relaunched.session.trustedCertificate.value
                    ?.sha256,
            )
        }

    @Test
    fun theTrustStaysWithTheServerAfterSigningOutAndOnlyThere() =
        runTest {
            val server = FakeServer()
            val store = MemoryStore()
            val sdk = server.sdk(backgroundScope, store)
            signedIn(server, sdk)
            server.on("POST", "/api/v1/auth/logout") { respondJson("", 204) }
            sdk.session.signOut()
            assertTrue(store.read("connection")!!.contains(TestCertificates.SELF_SIGNED_SHA256))

            val flow = sdk.signIn()
            flow.connect(BASE)
            assertNull(flow.state.value.certificate)
            assertEquals(SignInStep.CREDENTIALS, flow.state.value.step)

            assertFalse(sdk.trust.evaluate("other.example.com", 443, TestCertificates.selfSigned, false))
            assertFalse(sdk.trust.evaluate("media.example.com", 8443, TestCertificates.selfSigned, false))
        }

    @Test
    fun signingInToAnotherServerForgetsTheOldPin() =
        runTest {
            val server = FakeServer()
            val store = MemoryStore()
            val sdk = server.sdk(backgroundScope, store)
            signedIn(server, sdk)
            assertNotNull(sdk.session.trustedCertificate.value)

            presented = TestCertificates.caLeaf
            deviceTrusts = true
            val again = sdk.signIn()
            again.connect("https://other.example.com/holyarrs")
            assertNull(again.state.value.certificate)
            again.signIn("admin", "pw")
            assertIs<SessionState.SignedIn>(sdk.session.state.value)
            assertNull(sdk.session.trustedCertificate.value)
            assertFalse(store.read("connection")!!.contains(TestCertificates.SELF_SIGNED_SHA256))
        }

    @Test
    fun aChangedCertificateBlocksTheSessionAndAsksAgain() =
        runTest {
            val server = FakeServer()
            val store = MemoryStore()
            val sdk = server.sdk(backgroundScope, store)
            signedIn(server, sdk)

            presented = TestCertificates.caLeaf
            val error = sdk.session.refresh()
            assertEquals(ApiErrorCode.TLS, error?.code)
            val alert = assertNotNull(sdk.session.certificate.value)
            assertTrue(alert.changed)
            assertEquals(TestCertificates.CA_LEAF_SHA256, alert.sha256)
            assertEquals(TestCertificates.SELF_SIGNED_SHA256, alert.previousSha256)
            assertEquals(
                TestCertificates.SELF_SIGNED_SHA256,
                sdk.session.trustedCertificate.value
                    ?.sha256,
            )

            assertTrue(sdk.session.trustCertificate(alert.sha256))
            assertNull(sdk.session.certificate.value)
            assertEquals(
                TestCertificates.CA_LEAF_SHA256,
                sdk.session.trustedCertificate.value
                    ?.sha256,
            )
            assertTrue(store.read("connection")!!.contains(TestCertificates.CA_LEAF_SHA256))
            assertFalse(store.read("connection")!!.contains(TestCertificates.SELF_SIGNED_SHA256))
            assertIs<SessionState.SignedIn>(sdk.session.state.value)
        }

    @Test
    fun dismissingTheAlertDoesNotRepeatItForTheSameCertificate() =
        runTest {
            val server = FakeServer()
            val sdk = server.sdk(backgroundScope)
            signedIn(server, sdk)
            presented = TestCertificates.caLeaf
            sdk.session.refresh()
            val shown = assertNotNull(sdk.session.certificate.value)

            sdk.session.dismissCertificate(shown.sha256)
            assertNull(sdk.session.certificate.value)
            sdk.session.refresh()
            assertNull(sdk.session.certificate.value)
            assertEquals(
                TestCertificates.SELF_SIGNED_SHA256,
                sdk.session.trustedCertificate.value
                    ?.sha256,
            )

            val other = changedCertificate()
            presented = other
            sdk.session.refresh()
            assertNotEquals(shown.sha256, assertNotNull(sdk.session.certificate.value).sha256)

            presented = TestCertificates.selfSigned
            assertNull(sdk.session.refresh())
            assertIs<SessionState.SignedIn>(sdk.session.state.value)
        }

    @Test
    fun dismissingSomethingElseThanTheShownCertificateDoesNothing() =
        runTest {
            val server = FakeServer()
            val sdk = server.sdk(backgroundScope)
            signedIn(server, sdk)
            presented = TestCertificates.caLeaf
            sdk.session.refresh()
            assertNotNull(sdk.session.certificate.value)

            sdk.session.dismissCertificate(TestCertificates.SELF_SIGNED_SHA256)
            assertNotNull(sdk.session.certificate.value)
        }

    @Test
    fun aNewCertificateTheDeviceTrustsClearsThePinInsteadOfReplacingIt() =
        runTest {
            val server = FakeServer()
            val store = MemoryStore()
            val sdk = server.sdk(backgroundScope, store)
            signedIn(server, sdk)

            presented = TestCertificates.caLeaf
            deviceTrusts = true
            sdk.session.refresh()
            val alert = assertNotNull(sdk.session.certificate.value)
            assertTrue(alert.deviceTrusted)

            assertTrue(sdk.session.trustCertificate(alert.sha256))
            assertNull(sdk.session.trustedCertificate.value)
            assertNull(sdk.session.certificate.value)
            assertFalse(store.read("connection")!!.contains(TestCertificates.SELF_SIGNED_SHA256))
            assertFalse(store.read("connection")!!.contains(TestCertificates.CA_LEAF_SHA256))
        }

    @Test
    fun removingTheTrustGoesBackToNormalChecks() =
        runTest {
            val server = FakeServer()
            val store = MemoryStore()
            val sdk = server.sdk(backgroundScope, store)
            signedIn(server, sdk)

            sdk.session.removeCertificateTrust()
            assertNull(sdk.session.trustedCertificate.value)
            assertFalse(store.read("connection")!!.contains(TestCertificates.SELF_SIGNED_SHA256))
            val alert = assertNotNull(sdk.session.certificate.value)
            assertFalse(alert.changed)
            assertEquals(TestCertificates.SELF_SIGNED_SHA256, alert.sha256)
        }

    @Test
    fun signingOutClearsThePendingAlert() =
        runTest {
            val server = FakeServer()
            val sdk = server.sdk(backgroundScope)
            signedIn(server, sdk)
            presented = TestCertificates.caLeaf
            sdk.session.refresh()
            assertNotNull(sdk.session.certificate.value)
            server.on("POST", "/api/v1/auth/logout") { respondJson("", 204) }
            sdk.session.signOut()
            assertNull(sdk.session.certificate.value)
        }

    @Test
    fun aSchemeLessAddressStopsAtTheCertificatePromptInsteadOfTryingHttp() =
        runTest {
            val server = FakeServer()
            server.serve()
            val sdk = server.sdk(backgroundScope)
            server.handshakes(sdk)
            val flow = sdk.signIn()
            flow.connect("media.example.com/holyarrs")

            assertNotNull(flow.state.value.certificate)
            assertEquals(
                SignInErrorCode.TLS,
                flow.state.value.error
                    ?.code,
            )
            assertEquals(listOf("https"), schemes.distinct())
        }

    @Test
    fun aSchemeLessAddressFallsBackToHttpWhenHttpsIsRefused() =
        runTest {
            val server = FakeServer()
            server.serve()
            val sdk = server.sdk(backgroundScope)
            server.handshakes(sdk)
            httpsRefused = true
            val flow = sdk.signIn()
            flow.connect("media.example.com/holyarrs")

            assertNull(flow.state.value.certificate)
            assertEquals(SignInStep.CREDENTIALS, flow.state.value.step)
            assertEquals("http://media.example.com/holyarrs", flow.state.value.serverUrl)
            assertEquals(listOf("https", "http"), schemes.distinct())
        }

    @Test
    fun aKnownHttpsServerIsNeverDowngradedToHttp() =
        runTest {
            val server = FakeServer()
            val sdk = server.sdk(backgroundScope)
            signedIn(server, sdk)
            server.on("POST", "/api/v1/auth/logout") { respondJson("", 204) }
            sdk.session.signOut()
            schemes.clear()

            httpsRefused = true
            val flow = sdk.signIn()
            flow.connect("media.example.com/holyarrs")
            assertEquals(SignInStep.SERVER, flow.state.value.step)
            assertEquals(
                SignInErrorCode.UNREACHABLE,
                flow.state.value.error
                    ?.code,
            )
            assertEquals(listOf("https"), schemes.distinct())
        }

    @Test
    fun aChangedCertificateOfAKnownServerStopsASchemeLessSignInAtThePrompt() =
        runTest {
            val server = FakeServer()
            val sdk = server.sdk(backgroundScope)
            signedIn(server, sdk)
            server.on("POST", "/api/v1/auth/logout") { respondJson("", 204) }
            sdk.session.signOut()
            schemes.clear()

            presented = TestCertificates.caLeaf
            val flow = sdk.signIn()
            flow.connect("media.example.com/holyarrs")
            val prompt = assertNotNull(flow.state.value.certificate)
            assertTrue(prompt.changed)
            assertEquals(TestCertificates.CA_LEAF_SHA256, prompt.sha256)
            assertEquals(listOf("https"), schemes.distinct())
            assertNull(
                flow.state.value.serverUrl
                    .takeIf { it.isNotEmpty() },
            )
        }

    @Test
    fun trustingAnotherFingerprintThanTheShownOneDoesNothingAtSignIn() =
        runTest {
            val server = FakeServer()
            server.serve()
            val sdk = server.sdk(backgroundScope)
            server.handshakes(sdk)
            val flow = sdk.signIn()
            flow.connect(BASE)
            val shown = assertNotNull(flow.state.value.certificate)

            flow.trustCertificate(TestCertificates.CA_LEAF_SHA256)
            assertEquals(shown, flow.state.value.certificate)
            assertNull(sdk.session.trustedCertificate.value)
            assertEquals(SignInStep.SERVER, flow.state.value.step)

            flow.declineCertificate(TestCertificates.CA_LEAF_SHA256)
            assertEquals(shown, flow.state.value.certificate)

            flow.trustCertificate(shown.sha256)
            assertEquals(SignInStep.CREDENTIALS, flow.state.value.step)
        }

    @Test
    fun trustingAnotherFingerprintThanTheShownOneDoesNothingInASession() =
        runTest {
            val server = FakeServer()
            val sdk = server.sdk(backgroundScope)
            signedIn(server, sdk)
            presented = TestCertificates.caLeaf
            sdk.session.refresh()
            val shown = assertNotNull(sdk.session.certificate.value)

            assertFalse(sdk.session.trustCertificate(TestCertificates.SELF_SIGNED_SHA256))
            assertEquals(shown, sdk.session.certificate.value)
            assertEquals(
                TestCertificates.SELF_SIGNED_SHA256,
                sdk.session.trustedCertificate.value
                    ?.sha256,
            )
        }

    @Test
    fun aCertificateThatShowsUpUnderAnOpenPromptDoesNotReplaceIt() =
        runTest {
            val server = FakeServer()
            val sdk = server.sdk(backgroundScope)
            signedIn(server, sdk)
            presented = TestCertificates.caLeaf
            sdk.session.refresh()
            val shown = assertNotNull(sdk.session.certificate.value)

            val other = changedCertificate()
            presented = other
            sdk.session.refresh()
            assertEquals(shown, sdk.session.certificate.value)

            val otherSha = Sha256.fingerprint(other)
            assertFalse(sdk.session.trustCertificate(otherSha))
            presented = TestCertificates.caLeaf
            assertTrue(sdk.session.trustCertificate(shown.sha256))
            assertEquals(
                TestCertificates.CA_LEAF_SHA256,
                sdk.session.trustedCertificate.value
                    ?.sha256,
            )
        }

    @Test
    fun decliningAfterTrustingDoesNotWipeThePin() =
        runTest {
            val server = FakeServer()
            val store = MemoryStore()
            val sdk = server.sdk(backgroundScope, store)
            server.serve()
            server.handshakes(sdk)
            val flow = sdk.signIn()
            flow.connect(BASE)
            flow.trustShown()
            flow.declineCertificate(TestCertificates.SELF_SIGNED_SHA256)
            flow.signIn("admin", "pw")

            assertIs<SessionState.SignedIn>(sdk.session.state.value)
            assertEquals(
                TestCertificates.SELF_SIGNED_SHA256,
                sdk.session.trustedCertificate.value
                    ?.sha256,
            )
            assertTrue(store.read("connection")!!.contains(TestCertificates.SELF_SIGNED_SHA256))
        }

    @Test
    fun aServerThatValidatedNormallyBeforeIsBlockedInsteadOfOfferedForTrust() =
        runTest {
            val server = FakeServer()
            val store = MemoryStore()
            val sdk = server.sdk(backgroundScope, store)
            signedInWithTheDeviceTrust(server, sdk)
            assertTrue(store.read("connection")!!.contains("\"validated\":true"))

            presented = TestCertificates.selfSigned
            deviceTrusts = false
            sdk.session.refresh()
            val alert = assertNotNull(sdk.session.certificate.value)
            assertTrue(alert.previouslyValid)
            assertFalse(alert.canTrust)
            assertFalse(alert.changed)

            assertFalse(sdk.session.trustCertificate(alert.sha256))
            assertEquals(alert, sdk.session.certificate.value)
            assertNull(sdk.session.trustedCertificate.value)
            assertFalse(store.read("connection")!!.contains(TestCertificates.SELF_SIGNED_SHA256))
        }

    @Test
    fun theBlockSurvivesARestartAndASignOut() =
        runTest {
            val server = FakeServer()
            val store = MemoryStore()
            val sdk = server.sdk(backgroundScope, store)
            signedInWithTheDeviceTrust(server, sdk)
            server.on("POST", "/api/v1/auth/logout") { respondJson("", 204) }
            sdk.session.signOut()

            presented = TestCertificates.selfSigned
            deviceTrusts = false
            val relaunched = server.sdk(backgroundScope, store)
            server.handshakes(relaunched)
            val flow = relaunched.signIn()
            flow.connect(BASE)
            val prompt = assertNotNull(flow.state.value.certificate)
            assertTrue(prompt.previouslyValid)

            flow.trustCertificate(prompt.sha256)
            assertEquals(prompt, flow.state.value.certificate)
            assertEquals(SignInStep.SERVER, flow.state.value.step)
            assertNull(relaunched.session.trustedCertificate.value)
        }

    @Test
    fun forgettingTheServerLiftsTheBlockSoItCanBeTrustedAgain() =
        runTest {
            val server = FakeServer()
            val store = MemoryStore()
            val sdk = server.sdk(backgroundScope, store)
            signedInWithTheDeviceTrust(server, sdk)
            presented = TestCertificates.selfSigned
            deviceTrusts = false
            sdk.session.refresh()
            assertTrue(assertNotNull(sdk.session.certificate.value).previouslyValid)

            sdk.session.forgetServer()
            assertIs<SessionState.SignedOut>(sdk.session.state.value)
            assertNull(sdk.session.certificate.value)
            val kept = assertNotNull(store.read("connection"))
            assertTrue(kept.contains(BASE))
            assertFalse(kept.contains("\"validated\":true"))
            assertFalse(kept.contains("holyarrs_session"))

            val flow = sdk.signIn()
            flow.connect(BASE)
            val prompt = assertNotNull(flow.state.value.certificate)
            assertFalse(prompt.previouslyValid)
            assertTrue(prompt.canTrust)
            flow.trustCertificate(prompt.sha256)
            flow.signIn("admin", "pw")
            assertIs<SessionState.SignedIn>(sdk.session.state.value)
            assertEquals(
                TestCertificates.SELF_SIGNED_SHA256,
                sdk.session.trustedCertificate.value
                    ?.sha256,
            )
        }

    @Test
    fun forgettingFromTheSignInPromptLiftsTheBlockToo() =
        runTest {
            val server = FakeServer()
            val store = MemoryStore()
            val sdk = server.sdk(backgroundScope, store)
            signedInWithTheDeviceTrust(server, sdk)
            server.on("POST", "/api/v1/auth/logout") { respondJson("", 204) }
            sdk.session.signOut()

            presented = TestCertificates.selfSigned
            deviceTrusts = false
            val flow = sdk.signIn()
            flow.connect(BASE)
            assertTrue(assertNotNull(flow.state.value.certificate).previouslyValid)

            flow.forgetServer()
            assertNull(flow.state.value.certificate)
            val kept = assertNotNull(store.read("connection"))
            assertTrue(kept.contains(BASE))
            assertFalse(kept.contains("\"validated\":true"))

            flow.connect(BASE)
            val prompt = assertNotNull(flow.state.value.certificate)
            assertFalse(prompt.previouslyValid)
        }

    @Test
    fun theBlockOfTheStoredServerSurvivesManyOtherValidatedOrigins() =
        runTest {
            val server = FakeServer()
            val sdk = server.sdk(backgroundScope)
            signedInWithTheDeviceTrust(server, sdk)
            repeat(40) { assertTrue(sdk.trust.evaluate("cdn$it.example.net", 443, TestCertificates.caLeaf, deviceTrusted = true)) }

            presented = TestCertificates.selfSigned
            deviceTrusts = false
            sdk.session.refresh()
            val alert = assertNotNull(sdk.session.certificate.value)
            assertTrue(alert.previouslyValid)
            assertFalse(alert.canTrust)
        }

    @Test
    fun forgettingTheServerKeepsItsAddressSoASchemeLessRetypeStaysOnHttps() =
        runTest {
            val server = FakeServer()
            val store = MemoryStore()
            val sdk = server.sdk(backgroundScope, store)
            signedInWithTheDeviceTrust(server, sdk)
            presented = TestCertificates.selfSigned
            deviceTrusts = false
            sdk.session.refresh()
            sdk.session.forgetServer()
            schemes.clear()

            httpsRefused = true
            val flow = sdk.signIn()
            flow.connect("media.example.com/holyarrs")
            assertEquals(SignInStep.SERVER, flow.state.value.step)
            assertEquals(listOf("https"), schemes.distinct())
        }

    @Test
    fun trustingThePromptedCertificateRetriesOnlyThatHttpsAddress() =
        runTest {
            val server = FakeServer()
            server.serve()
            val sdk = server.sdk(backgroundScope)
            server.handshakes(sdk)
            val flow = sdk.signIn()
            flow.connect("media.example.com/holyarrs")
            assertNotNull(flow.state.value.certificate)
            schemes.clear()

            httpsRefused = true
            flow.trustShown()

            assertEquals(SignInStep.SERVER, flow.state.value.step)
            assertFalse(flow.state.value.plainHttp)
            assertEquals(listOf("https"), schemes.distinct())
        }

    @Test
    fun aCertificateThatRotatesBetweenThePromptAndTheRetryIsPromptedAgain() =
        runTest {
            val server = FakeServer()
            server.serve()
            val sdk = server.sdk(backgroundScope)
            server.handshakes(sdk)
            val flow = sdk.signIn()
            flow.connect("media.example.com/holyarrs")
            assertEquals(TestCertificates.SELF_SIGNED_SHA256, assertNotNull(flow.state.value.certificate).sha256)

            val rotated = changedCertificate()
            presented = rotated
            flow.trustShown()

            val second = assertNotNull(flow.state.value.certificate)
            assertEquals(Sha256.fingerprint(rotated), second.sha256)
            assertTrue(second.changed)
            assertEquals(TestCertificates.SELF_SIGNED_SHA256, second.previousSha256)
            assertEquals(SignInStep.SERVER, flow.state.value.step)
            assertNull(sdk.session.trustedCertificate.value)

            flow.trustShown()
            assertEquals(SignInStep.CREDENTIALS, flow.state.value.step)
            assertEquals("https://media.example.com/holyarrs", flow.state.value.serverUrl)
        }

    @Test
    fun decliningThePromptLeavesNothingToTrustLater() =
        runTest {
            val server = FakeServer()
            server.serve()
            val sdk = server.sdk(backgroundScope)
            server.handshakes(sdk)
            val flow = sdk.signIn()
            flow.connect("media.example.com/holyarrs")
            val shown = assertNotNull(flow.state.value.certificate)
            flow.declineCertificate(shown.sha256)
            schemes.clear()

            flow.trustCertificate(shown.sha256)

            assertEquals(SignInStep.SERVER, flow.state.value.step)
            assertTrue(schemes.isEmpty())
        }

    @Test
    fun theCredentialsStepSaysWhenTheAddressIsNotEncrypted() =
        runTest {
            val server = FakeServer()
            server.serve()
            val sdk = server.sdk(backgroundScope)
            server.handshakes(sdk)
            httpsRefused = true
            val flow = sdk.signIn()
            flow.connect("media.example.com/holyarrs")
            assertEquals(SignInStep.CREDENTIALS, flow.state.value.step)
            assertTrue(flow.state.value.plainHttp)

            httpsRefused = false
            presented = TestCertificates.caLeaf
            deviceTrusts = true
            val secure = sdk.signIn()
            secure.connect("media.example.com/holyarrs")
            assertEquals(SignInStep.CREDENTIALS, secure.state.value.step)
            assertFalse(secure.state.value.plainHttp)
        }

    @Test
    fun aHandshakeFailureWordedLikeATimeoutStillOffersTheCertificate() =
        runTest {
            val server = FakeServer()
            server.serve()
            val sdk = server.sdk(backgroundScope)
            server.handshakes(sdk)
            handshakeMessage = "timeout verifying the certificate for media.example.com: CN=media.example.com, SAN=[a, b]"
            val flow = sdk.signIn()
            flow.connect(BASE)

            assertEquals(
                SignInErrorCode.TLS,
                flow.state.value.error
                    ?.code,
            )
            assertEquals(TestCertificates.SELF_SIGNED_SHA256, assertNotNull(flow.state.value.certificate).sha256)
        }

    @Test
    fun anInviteLinkToAKnownHttpsServerNeverGoesOverHttp() =
        runTest {
            val server = FakeServer()
            val sdk = server.sdk(backgroundScope)
            signedIn(server, sdk)
            server.on("POST", "/api/v1/auth/logout") { respondJson("", 204) }
            sdk.session.signOut()
            server.json("GET", "/api/v1/auth/invites/tok", """{"role":"member","note":"","max_rating":"","rating_country":""}""")
            schemes.clear()

            sdk.invite(InviteTarget("http://Media.Example.com/holyarrs/", "tok")).load()

            assertEquals(listOf("https"), schemes.distinct())
        }

    @Test
    fun aNormallyValidatedServerWithoutTheBlockStillValidatesAfterwards() =
        runTest {
            val server = FakeServer()
            val sdk = server.sdk(backgroundScope)
            signedInWithTheDeviceTrust(server, sdk)
            assertNull(sdk.session.certificate.value)
            assertNull(sdk.session.refresh())
            assertNull(sdk.session.certificate.value)
        }

    @Test
    fun signingInWithAChangedCertificateTheDeviceTrustsDoesNotPinIt() =
        runTest {
            val server = FakeServer()
            val store = MemoryStore()
            val sdk = server.sdk(backgroundScope, store)
            signedIn(server, sdk)
            server.on("POST", "/api/v1/auth/logout") { respondJson("", 204) }
            sdk.session.signOut()

            presented = TestCertificates.caLeaf
            deviceTrusts = true
            val flow = sdk.signIn()
            flow.connect(BASE)
            val prompt = assertNotNull(flow.state.value.certificate)
            assertTrue(prompt.changed)
            assertTrue(prompt.deviceTrusted)

            flow.trustCertificate(prompt.sha256)
            assertNull(flow.state.value.certificate)
            assertEquals(SignInStep.CREDENTIALS, flow.state.value.step)
            flow.signIn("admin", "pw")

            assertIs<SessionState.SignedIn>(sdk.session.state.value)
            assertNull(sdk.session.trustedCertificate.value)
            assertFalse(store.read("connection")!!.contains(TestCertificates.SELF_SIGNED_SHA256))
            assertFalse(store.read("connection")!!.contains(TestCertificates.CA_LEAF_SHA256))
            assertTrue(sdk.trust.evaluate("media.example.com", 443, TestCertificates.caLeaf, true))
            assertFalse(sdk.trust.evaluate("media.example.com", 443, TestCertificates.selfSigned, false))
        }

    @Test
    fun theTrustEpochMovesWheneverThePinChanges() =
        runTest {
            val server = FakeServer()
            val sdk = server.sdk(backgroundScope)
            val before = sdk.trustEpoch
            signedIn(server, sdk)
            val trusted = sdk.trustEpoch
            assertNotEquals(before, trusted)

            sdk.session.removeCertificateTrust()
            assertNotEquals(trusted, sdk.trustEpoch)
        }
}
