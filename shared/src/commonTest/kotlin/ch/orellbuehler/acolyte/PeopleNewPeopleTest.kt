package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.api.model.Me
import ch.orellbuehler.acolyte.api.model.PartView
import ch.orellbuehler.acolyte.api.model.Parts
import ch.orellbuehler.acolyte.feature.account.PeopleNotice
import ch.orellbuehler.acolyte.feature.account.PeoplePresenter
import ch.orellbuehler.acolyte.feature.account.ReauthGate
import ch.orellbuehler.acolyte.session.Account
import ch.orellbuehler.acolyte.session.AccountSnapshot
import ch.orellbuehler.acolyte.session.SignInMethod
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PeopleNewPeopleTest {
    private fun account(role: String = "owner"): Account {
        val me =
            Me(id = 1, name = "admin", role = role, perms = listOf("ask", "settings"), hasPassword = true, authMethod = "local_password")
        return Account.from(BASE, SignInMethod.PASSWORD, AccountSnapshot(me, Parts(listOf(PartView(part = "movies", on = true)))))
    }

    private fun gate(account: Account) = ReauthGate({ _, _ -> null }, { account })

    private fun users(
        perms: String,
        toChange: Int,
    ) = """{"users":[{"id":1,"name":"admin","role":"owner","state":"active","perms":["ask"]}],"perms":["ask","save_files"],""" +
        """"new_people":{"perms":$perms,"options":["ask","auto_approve","auto_approve_four_k"],"to_change":$toChange}}"""

    private fun server(): FakeServer {
        val server = FakeServer()
        server.json("GET", "/api/v1/auth/state", """{"needs_setup":false,"ways":["password"],"min_password_length":8}""")
        server.json("GET", "/api/v1/users", users("""["ask"]""", 3))
        server.json("GET", "/api/v1/users/invites", """{"invites":[]}""")
        return server
    }

    private fun presenter(
        server: FakeServer,
        role: String = "owner",
    ): PeoplePresenter {
        val me = account(role)
        return PeoplePresenter(server.api(), { me }, gate(me))
    }

    @Test
    fun theListComesWithTheUsers() =
        runTest {
            val people = presenter(server())
            people.load()
            val state = people.state.value
            assertTrue(state.showNewPeople)
            assertEquals(listOf("ask"), state.newPeople.perms)
            assertEquals(listOf("ask"), state.newPeopleDraft)
            assertEquals(3, state.newPeople.toChange)
            assertFalse(state.newPeopleDirty)
            assertTrue(state.canApplyNewPeople)
            assertTrue("save_files" in state.grantable)
        }

    @Test
    fun anOlderServerSendsNoList() =
        runTest {
            val server = server()
            server.json("GET", "/api/v1/users", """{"users":[],"perms":[]}""")
            val people = presenter(server)
            people.load()
            assertFalse(people.state.value.showNewPeople)
        }

    @Test
    fun fourKGoesWithAutoApprove() =
        runTest {
            val people = presenter(server())
            people.load()
            people.toggleNewPeople("auto_approve_four_k", true)
            assertEquals(listOf("ask", "auto_approve", "auto_approve_four_k"), people.state.value.newPeopleDraft)
            people.toggleNewPeople("auto_approve", false)
            assertEquals(listOf("ask"), people.state.value.newPeopleDraft)
            people.toggleNewPeople("approve", true)
            assertEquals(listOf("ask"), people.state.value.newPeopleDraft)
            people.toggleNewPeople("ask", false)
            assertTrue(people.state.value.newPeopleDirty)
            assertFalse(people.state.value.canApplyNewPeople)
        }

    @Test
    fun saveSendsTheListAndKeepsTheAnswer() =
        runTest {
            val server = server()
            server.json(
                "PUT",
                "/api/v1/users/new-people",
                """{"perms":["ask","auto_approve"],"options":["ask","auto_approve","auto_approve_four_k"],"to_change":5}""",
            )
            val people = presenter(server)
            people.load()
            people.toggleNewPeople("auto_approve", true)
            people.saveNewPeople()
            assertEquals("""{"perms":["ask","auto_approve"]}""", server.request("PUT", "/api/v1/users/new-people").body)
            val state = people.state.value
            assertEquals(PeopleNotice.NEW_PEOPLE_SAVED, state.notice)
            assertEquals(listOf("ask", "auto_approve"), state.newPeople.perms)
            assertEquals(5, state.newPeople.toChange)
            assertFalse(state.newPeopleDirty)
        }

    @Test
    fun saveFailureKeepsTheDraft() =
        runTest {
            val server = server()
            server.json("PUT", "/api/v1/users/new-people", """{"error":"nope"}""", 400)
            val people = presenter(server)
            people.load()
            people.toggleNewPeople("auto_approve", true)
            people.saveNewPeople()
            val state = people.state.value
            assertNotNull(state.actionError)
            assertNull(state.notice)
            assertTrue(state.newPeopleDirty)
            assertEquals(listOf("ask"), state.newPeople.perms)
        }

    @Test
    fun applyReportsHowManyChanged() =
        runTest {
            val server = server()
            server.json("POST", "/api/v1/users/new-people/apply", """{"changed":3,"perms":["ask"]}""")
            val people = presenter(server)
            people.load()
            server.json("GET", "/api/v1/users", users("""["ask"]""", 0))
            people.applyNewPeople()
            val state = people.state.value
            assertEquals(PeopleNotice.NEW_PEOPLE_APPLIED, state.notice)
            assertEquals(3, state.noticeCount)
            assertEquals(0, state.newPeople.toChange)
            assertFalse(state.canApplyNewPeople)
            people.consume()
            assertEquals(0, people.state.value.noticeCount)
        }

    @Test
    fun applyWaitsForUnsavedChanges() =
        runTest {
            val server = server()
            val people = presenter(server)
            people.load()
            people.toggleNewPeople("auto_approve", true)
            people.applyNewPeople()
            assertNull(server.requests.firstOrNull { it.path == "/api/v1/users/new-people/apply" })
        }

    @Test
    fun onlyTheOwnerEdits() =
        runTest {
            val server = server()
            val people = presenter(server, role = "admin")
            people.load()
            assertTrue(people.state.value.showNewPeople)
            assertFalse(people.state.value.canEditNewPeople)
            people.toggleNewPeople("auto_approve", true)
            assertEquals(listOf("ask"), people.state.value.newPeopleDraft)
            people.applyNewPeople()
            assertNull(server.requests.firstOrNull { it.path == "/api/v1/users/new-people/apply" })
        }
}
