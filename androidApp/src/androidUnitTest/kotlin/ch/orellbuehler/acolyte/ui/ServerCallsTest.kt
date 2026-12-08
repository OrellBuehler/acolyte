package ch.orellbuehler.acolyte.ui

import ch.orellbuehler.acolyte.AcolyteSdk
import ch.orellbuehler.acolyte.session.MemoryStore
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame

class ServerCallsTest {
    private val request = Request.Builder().url("https://example.com/").build()

    @Test
    fun theClientIsKeptWhileTheTrustStaysTheSame() {
        var builds = 0
        val calls = ServerCalls(AcolyteSdk(MemoryStore(), "test")) { builds++ }
        calls.newCall(request)
        calls.newCall(request)
        assertEquals(1, builds)
    }

    @Test
    fun theClientIsRebuiltWhenTheTrustChanges() =
        runBlocking<Unit> {
            var builds = 0
            val sdk = AcolyteSdk(MemoryStore(), "test")
            val calls = ServerCalls(sdk) { builds++ }
            calls.newCall(request)
            sdk.session.removeCertificateTrust()
            calls.newCall(request)
            calls.newCall(request)
            assertEquals(2, builds)
        }

    @Test
    fun oneInstanceServesEverythingOfAnSdk() {
        val first = AcolyteSdk(MemoryStore(), "test")
        val second = AcolyteSdk(MemoryStore(), "test")
        assertSame(ServerCalls.forSdk(first), ServerCalls.forSdk(first))
        assertNotSame(ServerCalls.forSdk(first), ServerCalls.forSdk(second))
    }
}
