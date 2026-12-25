package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.feature.discover.ExploreTitleStatsPresenter
import ch.orellbuehler.acolyte.session.Account
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ExploreTitleStatsTest {
    private fun server() =
        FakeServer().apply {
            json("GET", "/api/v1/explore/title-stats", """{"days":30,"layers":[{"layer":"time","shown":10,"opens":2,"asks":1}]}""")
        }

    private suspend fun askedFor(
        server: FakeServer,
        account: Account,
    ): List<String> {
        val presenter = ExploreTitleStatsPresenter(server.api()) { account }
        presenter.refresh()
        return presenter.layers.value.map { it.layer }
    }

    @Test
    fun theOwnerGetsTheLayers() =
        runTest {
            assertEquals(listOf("time"), askedFor(server(), discoverAccount(role = "owner")))
        }

    @Test
    fun adminsAndHeldServersAskForNothing() =
        runTest {
            val server = server()
            assertTrue(askedFor(server, discoverAccount(role = "admin", perms = MANAGER_PERMS)).isEmpty())
            assertTrue(askedFor(server, discoverAccount(role = "owner").copy(held = listOf("row_title_stats"))).isEmpty())
            assertTrue(server.requests.isEmpty())
        }
}
