package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.api.ApiErrorCode
import ch.orellbuehler.acolyte.feature.Phase
import ch.orellbuehler.acolyte.feature.account.AiApprovalKind
import ch.orellbuehler.acolyte.feature.account.AiApprovalsPresenter
import ch.orellbuehler.acolyte.feature.account.AiVerdict
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AiApprovalsTest {
    private val list =
        """{"enabled":true,"approvals":[
            {"token":"t1","tool":"ask_for_title","client":"Claude","approved":false,"expires_in_s":250,
             "made":"2026-12-09T10:00:00Z","tmdb_id":"693134","kind":"movie","name":"Dune","year":2024},
            {"token":"t2","tool":"ask_for_title","client":"","approved":true,"expires_in_s":20,
             "made":"2026-12-09T09:00:00Z","tmdb_id":"1399","kind":"show"},
            {"token":"t3","tool":"plugin.x","client":"Key","approved":false,"expires_in_s":600,
             "made":"2026-12-09T08:00:00Z","plugin_tool":"plugin.x","args":"{\"a\":1}"},
            {"token":"t4","tool":"plugin.y","client":"Key","approved":false,"expires_in_s":60,
             "made":"2026-12-09T07:00:00Z","plugin_tool":"plugin.y","args":"{}"}
        ]}"""

    @Test
    fun rowsReadLikeTheWebPage() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/ai/approvals", list)
            val presenter = AiApprovalsPresenter(server.api())
            presenter.load()
            val state = presenter.state.value
            assertEquals(Phase.READY, state.status.phase)
            assertTrue(state.enabled)
            assertEquals(listOf("t1", "t2", "t3", "t4"), state.rows.map { it.token })
            assertEquals(
                listOf(AiApprovalKind.ASK_MOVIE, AiApprovalKind.ASK_SHOW, AiApprovalKind.PLUGIN_TOOL, AiApprovalKind.PLUGIN_TOOL),
                state.rows.map { it.kind },
            )
            assertEquals(listOf("Dune (2024)", "TMDB 1399", "plugin.x", "plugin.y"), state.rows.map { it.subject })
            assertEquals(listOf(5, 1, 10, 1), state.rows.map { it.minutes })
            assertEquals(listOf(null, null, """{"a":1}""", null), state.rows.map { it.shownArgs })
            assertEquals(listOf(false, true, false, false), state.rows.map { it.approved })
            assertEquals(listOf(true, false, true, true), state.rows.map { it.waiting })
        }

    @Test
    fun approvingAndDenyingSendTheChoiceForThatToken() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/ai/approvals", list)
            server.json("POST", "/api/v1/ai/approvals/t1", """{"approved":true,"expires_in_s":300}""")
            server.json("POST", "/api/v1/ai/approvals/t3", """{"approved":false}""")
            val presenter = AiApprovalsPresenter(server.api())
            presenter.load()
            presenter.decide("t1", true)
            presenter.decide("t3", false)
            assertEquals("""{"allow":true}""", server.request("POST", "/api/v1/ai/approvals/t1").body)
            assertEquals("""{"allow":false}""", server.request("POST", "/api/v1/ai/approvals/t3").body)
            val rows = presenter.state.value.rows
            assertEquals(AiVerdict.APPROVED, rows[0].verdict)
            assertTrue(rows[0].approved)
            assertTrue(rows[2].denied)
            assertFalse(rows[2].waiting)
            assertNull(presenter.state.value.busyToken)
        }

    @Test
    fun anActionThatIsGoneShowsTheErrorAndReloads() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/ai/approvals", list)
            server.json("POST", "/api/v1/ai/approvals/t1", """{"error":"this AI action is not waiting any more"}""", 404)
            val presenter = AiApprovalsPresenter(server.api())
            presenter.load()
            server.json("GET", "/api/v1/ai/approvals", """{"enabled":true,"approvals":[]}""")
            presenter.decide("t1", true)
            assertEquals(
                ApiErrorCode.NOT_FOUND,
                presenter.state.value.actionError
                    ?.code,
            )
            assertTrue(presenter.state.value.isEmpty)
            presenter.consume()
            assertNull(presenter.state.value.actionError)
        }

    @Test
    fun nothingCanBeDecidedWhileTheFeatureIsOff() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/ai/approvals", """{"enabled":false,"approvals":[{"token":"t9","tool":"ask_for_title"}]}""")
            val presenter = AiApprovalsPresenter(server.api())
            presenter.load()
            assertFalse(presenter.state.value.canDecide)
            presenter.decide("t9", true)
            assertTrue(server.requests.none { it.method == "POST" })
        }

    @Test
    fun aKeySessionOrOlderServerFailsSoftly() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/ai/approvals", """{"error":"approve AI actions from your browser"}""", 403)
            val presenter = AiApprovalsPresenter(server.api())
            presenter.load()
            assertEquals(Phase.FAILED, presenter.state.value.status.phase)
            assertEquals(
                ApiErrorCode.FORBIDDEN,
                presenter.state.value.status.error
                    ?.code,
            )
        }
}
