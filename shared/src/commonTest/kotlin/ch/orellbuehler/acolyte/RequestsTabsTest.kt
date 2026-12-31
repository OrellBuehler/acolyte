package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.feature.requests.ApproverTab
import ch.orellbuehler.acolyte.feature.requests.RequestsInbox
import ch.orellbuehler.acolyte.feature.requests.RequestsPresenter
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RequestsTabsTest {
    private val states = mutableMapOf<Long, String>()

    private fun stock(
        asked: Int = 0,
        approved: Int = 0,
        available: Int = 0,
        turnedDown: Int = 0,
    ) {
        states.clear()
        var id = 0L
        repeat(turnedDown) { states[++id] = "turned_down" }
        repeat(available) { states[++id] = "available" }
        repeat(approved) { states[++id] = "approved" }
        repeat(asked) { states[++id] = "asked" }
    }

    private fun server(knowsTurnedDown: Boolean = true) =
        FakeServer().apply {
            json("GET", "/api/v1/reports", """{"open":0,"reports":[]}""")
            json("GET", "/api/v1/messages", """{"messages":[],"unread":0,"waiting":0}""")
            on("POST", "/api/v1/messages/read") { respondJson("", 204) }
            json("POST", "/api/v1/asks/remove", """{"removed":1}""")
            on("GET", "/api/v1/asks") { request ->
                val asked = request.url.parameters
                val list = states.entries.sortedByDescending { it.key }.filter { asked["state"] == null || it.value == asked["state"] }
                val limit = asked["limit"]!!.toInt()
                val page = list.drop(asked["offset"]?.toInt() ?: 0).take(limit)
                val declined = states.values.count { it == "turned_down" }
                val counts =
                    """{"pending":${states.values.count { it == "asked" }},"processing":${states.values.count { it == "approved" }},""" +
                        """"done":${declined + states.values.count { it == "available" }},"failed":0""" +
                        (if (knowsTurnedDown) ""","turned_down":$declined""" else "") + "}"
                respondJson("""{"asks":[${page.joinToString(",") { askJson(it.key, it.value) }}],"counts":$counts,"total":${list.size}}""")
            }
        }

    private fun TestScope.presenter(server: FakeServer): RequestsPresenter {
        server.dispatcher = StandardTestDispatcher(testScheduler)
        val api = server.api()
        val account = testAccount()
        return RequestsPresenter(api, { account }, RequestsInbox(api) { account }, this)
    }

    private fun FakeServer.reads() = requests.filter { it.method == "GET" && it.path == "/api/v1/asks" }.map { it.query }

    @Test
    fun aTabHiddenBehindNewerRequestsIsReadOnItsOwn() =
        runTest {
            stock(asked = 3, approved = 250, turnedDown = 2)
            states.keys.toList().forEach { if (states[it] == "asked") states[it - 253] = states.remove(it)!! }
            val server = server()
            val presenter = presenter(server)
            presenter.load()
            val s = presenter.state.value
            assertEquals(3, s.loaded)
            assertEquals(3, s.counted)
            assertFalse(s.isCut)
            assertEquals(3, s.shown.size)
            assertEquals(listOf("limit=200", "state=asked&limit=3&offset=0"), server.reads())
        }

    @Test
    fun anotherTabFillsWhenItOpensAndTurnsItsPages() =
        runTest {
            stock(asked = 200, approved = 230)
            val server = server()
            val presenter = presenter(server)
            presenter.load()
            assertEquals(listOf("limit=200"), server.reads())
            presenter.setApproverTab(ApproverTab.PROCESSING)
            assertEquals(0, presenter.state.value.loaded)
            assertTrue(presenter.state.value.isCut)
            advanceUntilIdle()
            assertEquals(200, presenter.state.value.loaded)
            assertEquals("state=approved&limit=200&offset=0", server.reads().last())
            presenter.loadMore()
            assertEquals(230, presenter.state.value.loaded)
            assertFalse(presenter.state.value.isCut)
            assertEquals("state=approved&limit=30&offset=200", server.reads().last())
            val reads = server.reads().size
            presenter.loadMore()
            assertEquals(reads, server.reads().size)
        }

    @Test
    fun theFinishedTabReadsBothOfItsStates() =
        runTest {
            stock(asked = 200, available = 4, turnedDown = 3)
            val presenter = presenter(server())
            presenter.load()
            presenter.setApproverTab(ApproverTab.DONE)
            advanceUntilIdle()
            assertEquals(7, presenter.state.value.loaded)
            assertEquals(
                4,
                presenter.state.value.shown
                    .count { it.state == "available" },
            )
            assertFalse(presenter.state.value.isCut)
        }

    @Test
    fun anOlderServerWithoutTheTurnedDownCountStillFillsTheTab() =
        runTest {
            stock(asked = 200, available = 4, turnedDown = 3)
            val presenter = presenter(server(knowsTurnedDown = false))
            presenter.load()
            presenter.setApproverTab(ApproverTab.DONE)
            advanceUntilIdle()
            assertEquals(7, presenter.state.value.loaded)
            assertEquals(7, presenter.state.value.counted)
            assertFalse(presenter.state.value.isCut)
        }

    @Test
    fun aPageWithNothingNewReadsTheListAgainOnce() =
        runTest {
            stock(asked = 210)
            val server = server()
            val presenter = presenter(server)
            presenter.load()
            assertEquals(200, presenter.state.value.loaded)
            states.keys
                .sortedDescending()
                .take(5)
                .forEach { states.remove(it) }
            (1L..5L).forEach { states.remove(it) }
            presenter.loadMore()
            assertEquals(200, presenter.state.value.counted)
            assertEquals(
                states.keys.toSet(),
                presenter.state.value.asks
                    .map { it.id }
                    .toSet(),
            )
            assertFalse(presenter.state.value.isCut)
            assertEquals(listOf("limit=200", "state=asked&limit=10&offset=200", "limit=200"), server.reads())
        }

    @Test
    fun aRefreshKeepsWhatTheOpenTabHadLoaded() =
        runTest {
            stock(asked = 200, approved = 230)
            val presenter = presenter(server())
            presenter.load()
            presenter.setApproverTab(ApproverTab.PROCESSING)
            advanceUntilIdle()
            presenter.loadMore()
            presenter.refresh()
            assertEquals(230, presenter.state.value.loaded)
            presenter.setApproverTab(ApproverTab.WAITING)
            advanceUntilIdle()
            assertEquals(200, presenter.state.value.loaded)
        }

    @Test
    fun aRemovedRequestLeavesTheCounts() =
        runTest {
            stock(asked = 3, approved = 2)
            val server = server()
            val presenter = presenter(server)
            presenter.load()
            val id =
                presenter.state.value.shown
                    .first()
                    .id
            states.remove(id)
            presenter.remove(id)
            assertEquals(2, presenter.state.value.counted)
            assertEquals(4, presenter.state.value.total)
            assertEquals(2, presenter.state.value.approverCounts[ApproverTab.WAITING])
        }
}
