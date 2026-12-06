package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.session.MemoryStore
import ch.orellbuehler.acolyte.session.SessionState
import ch.orellbuehler.acolyte.session.SignInErrorCode
import ch.orellbuehler.acolyte.session.SignInStep
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TlsSessionTest {
    private class HandshakeFailed : Exception("TLS handshake failed")

    private val stateJson = """{"needs_setup":false,"ways":["password"],"min_password_length":8}"""
    private var presented: ByteArray = TestCertificates.selfSigned
    private var deviceTrusts = false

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
            if (!sdk.trust.evaluate(it.url.host, it.url.port, presented, deviceTrusts)) throw HandshakeFailed()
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
        flow.trustCertificate()
        flow.signIn("admin", "pw")
        assertIs<SessionState.SignedIn>(sdk.session.state.value)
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
            flow.declineCertificate()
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
            assertEquals(ch.orellbuehler.acolyte.api.ApiErrorCode.TLS, error?.code)
            val alert = assertNotNull(sdk.session.certificate.value)
            assertTrue(alert.changed)
            assertEquals(TestCertificates.CA_LEAF_SHA256, alert.sha256)
            assertEquals(TestCertificates.SELF_SIGNED_SHA256, alert.previousSha256)
            assertEquals(
                TestCertificates.SELF_SIGNED_SHA256,
                sdk.session.trustedCertificate.value
                    ?.sha256,
            )

            sdk.session.trustCertificate()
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
            assertNotNull(sdk.session.certificate.value)

            sdk.session.dismissCertificate()
            assertNull(sdk.session.certificate.value)
            sdk.session.refresh()
            assertNull(sdk.session.certificate.value)
            assertEquals(
                TestCertificates.SELF_SIGNED_SHA256,
                sdk.session.trustedCertificate.value
                    ?.sha256,
            )

            presented = ByteArray(0) + TestCertificates.selfSigned
            assertIs<SessionState.SignedIn>(sdk.session.state.value)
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

            sdk.session.trustCertificate()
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
}
