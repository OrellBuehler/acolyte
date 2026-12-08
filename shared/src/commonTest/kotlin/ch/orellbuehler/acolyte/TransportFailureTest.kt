package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.api.ApiClient
import ch.orellbuehler.acolyte.api.ApiErrorCode
import ch.orellbuehler.acolyte.api.ApiException
import ch.orellbuehler.acolyte.api.ApiResult
import ch.orellbuehler.acolyte.api.AuthEndpoints
import ch.orellbuehler.acolyte.api.Credentials
import ch.orellbuehler.acolyte.tls.CertificateInfo
import ch.orellbuehler.acolyte.tls.TlsTrust
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.writeStringUtf8
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TransportFailureTest {
    private class HandshakeFailed : Exception("TLS handshake failed")

    private val trust = TlsTrust()
    private val prompts = mutableListOf<CertificateInfo>()

    private fun client(
        handler: suspend io.ktor.client.engine.mock.MockRequestHandleScope.(HttpRequestData) -> io.ktor.client.request.HttpResponseData,
    ) = ApiClient(
        BASE,
        Credentials(),
        MockEngine(MockEngineConfig().apply { addHandler { handler(it) } }),
        language = { "en" },
        trust = trust,
    ).also { it.onCertificate = { info -> prompts += info } }

    private fun rejectElsewhere() {
        assertTrue(!trust.evaluate("media.example.com", 443, TestCertificates.selfSigned, deviceTrusted = false))
    }

    private suspend fun io.ktor.client.engine.mock.MockRequestHandleScope.failingBody(): io.ktor.client.request.HttpResponseData {
        val channel = ByteChannel()
        channel.writeStringUtf8("data: 1\n")
        channel.flush()
        channel.cancel(Exception("Read timed out"))
        return respond(channel, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"))
    }

    @Test
    fun aStreamThatFailsAfterItsHeadersNeverRaisesACertificatePrompt() =
        runTest {
            val client =
                client {
                    rejectElsewhere()
                    failingBody()
                }
            val failure = assertFailsWith<ApiException> { client.live(null, onOpen = {}, onLine = {}) }
            assertNull(failure.error.certificate)
            assertEquals(ApiErrorCode.TIMEOUT, failure.error.code)
            assertTrue(prompts.isEmpty())
        }

    @Test
    fun aBodyThatFailsAfterItsHeadersNeverRaisesACertificatePrompt() =
        runTest {
            val client =
                client {
                    rejectElsewhere()
                    failingBody()
                }
            val failed = assertIs<ApiResult.Failed>(client.result(AuthEndpoints.state))
            assertNull(failed.error.certificate)
            assertTrue(failed.error.code != ApiErrorCode.TLS)
            assertTrue(prompts.isEmpty())
        }

    @Test
    fun aFailureBeforeTheHeadersStillRaisesTheRefusedCertificate() =
        runTest {
            val client =
                client {
                    rejectElsewhere()
                    throw HandshakeFailed()
                }
            val failed = assertIs<ApiResult.Failed>(client.result(AuthEndpoints.state))
            assertEquals(ApiErrorCode.TLS, failed.error.code)
            assertEquals(TestCertificates.SELF_SIGNED_SHA256, assertNotNull(failed.error.certificate).sha256)
            assertEquals(1, prompts.size)
        }
}
