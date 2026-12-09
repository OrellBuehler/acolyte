package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.feature.Phase
import ch.orellbuehler.acolyte.feature.requests.AskOutcome
import ch.orellbuehler.acolyte.feature.requests.AskPresenter
import ch.orellbuehler.acolyte.feature.requests.RequestsInbox
import ch.orellbuehler.acolyte.session.Role
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AskShowRefTest {
    @Test
    fun aShowOnlyTheTvdbListsIsLookedUpByItsReferenceAndAskedByIt() =
        runTest {
            val server = FakeServer()
            server.json(
                "GET",
                "/api/v1/asks/limit",
                """{"no_limit":false,"pick_many":true,"four_k":{"movie":true,"show":true},"qualities":{
                    "show":[{"id":"standard","name":"","extra":false,"pick_rules_id":0}]}}""",
            )
            server.json("GET", "/api/v1/messages", """{"messages":[],"unread":0}""")
            server.json(
                "GET",
                "/api/v1/shows/lookup",
                """{"shows":[{"ids":{"tvdb":"777"},"source":"tvdb","name":"Obscure","seasons":[{"number":1}]}]}""",
            )
            server.json("POST", "/api/v1/asks", """{"ask":${askJson(3, kind = "show")},"joined":false,"already":false}""")
            val inbox = RequestsInbox(server.api()) { testAccount(Role.MEMBER, listOf("ask")) }
            val presenter = AskPresenter(server.api(), inbox, "show", "", false, "tvdb:777", "tvdb")
            presenter.load()
            assertEquals(Phase.READY, presenter.state.value.status.phase)
            assertEquals("Obscure", presenter.state.value.name)
            val query = server.request("GET", "/api/v1/shows/lookup").query
            assertTrue("term=tvdb%3A777" in query && "source=tvdb" in query, query)
            presenter.submit()
            assertEquals(AskOutcome.REQUESTED, presenter.state.value.outcome)
            val body = server.request("POST", "/api/v1/asks").body.orEmpty()
            assertTrue("\"id\":\"tvdb:777\"" in body, body)
        }
}
