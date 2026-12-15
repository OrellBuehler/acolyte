package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.api.model.Me
import ch.orellbuehler.acolyte.api.model.PartView
import ch.orellbuehler.acolyte.api.model.Parts
import ch.orellbuehler.acolyte.api.model.PeopleInvite
import ch.orellbuehler.acolyte.feature.account.PeopleInviteState
import ch.orellbuehler.acolyte.feature.account.PeopleNotice
import ch.orellbuehler.acolyte.feature.account.PeoplePresenter
import ch.orellbuehler.acolyte.feature.account.ReauthGate
import ch.orellbuehler.acolyte.feature.account.isOpen
import ch.orellbuehler.acolyte.feature.account.permNeeds
import ch.orellbuehler.acolyte.feature.account.state
import ch.orellbuehler.acolyte.feature.requests.RequestSettingsPresenter
import ch.orellbuehler.acolyte.feature.requests.SettingsFlag
import ch.orellbuehler.acolyte.session.Account
import ch.orellbuehler.acolyte.session.AccountSnapshot
import ch.orellbuehler.acolyte.session.Role
import ch.orellbuehler.acolyte.session.SignInMethod
import io.ktor.http.content.TextContent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PeopleFoldersAndNeedsTest {
    private fun account(): Account {
        val me = Me(id = 1, name = "admin", role = "owner", perms = listOf("ask", "ask_four_k", "settings"), hasPassword = true)
        return Account.from(BASE, SignInMethod.PASSWORD, AccountSnapshot(me, Parts(listOf(PartView(part = "movies", on = true)))))
    }

    private fun server(): FakeServer {
        val server = FakeServer()
        server.json("GET", "/api/v1/auth/state", """{"needs_setup":false,"ways":["password"],"min_password_length":8}""")
        server.json(
            "GET",
            "/api/v1/users",
            """{"users":[{"id":1,"name":"admin","role":"owner","state":"active","perms":["ask"]},""" +
                """{"id":2,"name":"ana","role":"member","state":"active","perms":["ask"]}],"perms":["ask"]}""",
        )
        server.json("GET", "/api/v1/users/invites", """{"invites":[]}""")
        server.json(
            "GET",
            "/api/v1/ask-limits",
            """{"limits":[{"user_id":2,"name":"ana","role":"member","movies_per_week":3,"shows_per_week":null,"music_per_week":0,""" +
                """"no_limit":false,"used":{"movies":1,"shows":0,"music":0},"qualities":{"movie":null,"show":null},""" +
                """"folders":{"movie":11,"show":0,"music":0}}],"lines":{"movie":[],"show":[]}}""",
        )
        server.json(
            "GET",
            "/api/v1/library-folders",
            """{"library_folders":[{"id":10,"path":"/movies","kind":"movie","label":"Movies"},""" +
                """{"id":11,"path":"/uhd","kind":"movie","label":""},{"id":20,"path":"/shows","kind":"show","label":"Shows"}]}""",
        )
        server.json("PUT", "/api/v1/ask-limits/2", """{"user_id":2,"movies_per_week":3,"shows_per_week":null,"music_per_week":0}""")
        server.json("DELETE", "/api/v1/users/invites/h1", "", 204)
        return server
    }

    private fun presenter(server: FakeServer): PeoplePresenter {
        val me = account()
        return PeoplePresenter(server.api(), { me }, ReauthGate({ _, _ -> null }, { me }))
    }

    @Test
    fun fourKAutoApproveNamesWhatItStillNeeds() {
        assertEquals(listOf("ask_four_k", "auto_approve", "auto_approve_shows"), permNeeds(listOf("ask"), "auto_approve_four_k"))
        assertEquals(emptyList(), permNeeds(listOf("ask", "ask_four_k", "auto_approve_shows"), "auto_approve_four_k"))
        assertEquals(listOf("ask_four_k"), permNeeds(listOf("ask", "auto_approve"), "auto_approve_four_k"))
        assertEquals(listOf("auto_approve", "auto_approve_shows"), permNeeds(listOf("ask", "ask_four_k"), "auto_approve_four_k"))
        assertEquals(emptyList(), permNeeds(listOf("ask", "ask_four_k", "auto_approve"), "auto_approve_four_k"))
        assertEquals(emptyList(), permNeeds(emptyList(), "ask_four_k"))
        assertEquals(emptyList(), permNeeds(emptyList(), "auto_approve"))
    }

    @Test
    fun anEndedLinkCanBeRemovedAnOpenOneIsRevoked() {
        val future = "2999-01-01T00:00:00Z"
        val past = "2001-01-01T00:00:00Z"
        assertTrue(PeopleInvite(id = "a", maxUses = 1, expiresAt = future).isOpen)
        assertEquals(PeopleInviteState.USED, PeopleInvite(id = "a", maxUses = 1, usedAt = past, expiresAt = future).state)
        assertEquals(PeopleInviteState.ENDED, PeopleInvite(id = "a", maxUses = 5, uses = 2, usedAt = past, expiresAt = future).state)
        assertEquals(PeopleInviteState.ENDED, PeopleInvite(id = "a", maxUses = 5, uses = 5, expiresAt = future).state)
        assertEquals(PeopleInviteState.ENDED, PeopleInvite(id = "a", maxUses = 1, expiresAt = past).state)
        assertTrue(PeopleInvite(id = "a", maxUses = 5, uses = 2, expiresAt = future).isOpen)
    }

    @Test
    fun removingAnEndedLinkSaysRemovedNotTakenBack() =
        runTest {
            val server = server()
            val people = presenter(server)
            people.load()
            people.revokeInvite(PeopleInvite(id = "h1", maxUses = 1, usedAt = "2001-01-01T00:00:00Z", expiresAt = "2999-01-01T00:00:00Z"))
            assertEquals(PeopleNotice.INVITE_REMOVED, people.state.value.notice)
            assertEquals(1, server.requests.count { it.method == "DELETE" && it.path == "/api/v1/users/invites/h1" })
            people.consume()
            people.revokeInvite(PeopleInvite(id = "h1", maxUses = 1, expiresAt = "2999-01-01T00:00:00Z"))
            assertEquals(PeopleNotice.INVITE_REVOKED, people.state.value.notice)
        }

    @Test
    fun foldersOfAPersonAreOnlyOfferedForKindsWithAFolder() =
        runTest {
            val server = server()
            val people = presenter(server)
            people.load()
            people.loadFolders()
            val ana =
                people.state.value.users
                    .first { it.id == 2L }
            val picks = people.state.value.folderPicks(ana)
            assertEquals(listOf("movie", "show"), picks.map { it.kind })
            assertEquals(listOf(10L, 11L), picks[0].options.map { it.id })
            assertEquals(11L, picks[0].chosen)
            assertEquals("/uhd", picks[0].chosenName)
            assertEquals(0L, picks[1].chosen)
            assertNull(picks[1].chosenName)
            assertTrue(
                people.state.value
                    .folderPicks(
                        people.state.value.users
                            .first { it.id == 1L },
                    ).isEmpty(),
            )
        }

    @Test
    fun aFolderChoiceKeepsTheStoredLimitsAndTheOtherFolders() =
        runTest {
            val server = server()
            val people = presenter(server)
            people.load()
            people.loadFolders()
            val ana =
                people.state.value.users
                    .first { it.id == 2L }
            people.setFolder(ana, "show", 20)
            assertEquals(
                """{"movies_per_week":3,"music_per_week":0,"folders":{"movie":11,"show":20,"music":0}}""",
                server.request("PUT", "/api/v1/ask-limits/2").body,
            )
            assertEquals(PeopleNotice.SAVED, people.state.value.notice)
            assertEquals(
                20L,
                people.state.value
                    .folderPicks(ana)[1]
                    .chosen,
            )
            people.setFolder(ana, "movie", 0)
            assertEquals(
                """{"movies_per_week":3,"music_per_week":0,"folders":{"movie":0,"show":0,"music":0}}""",
                server.request("PUT", "/api/v1/ask-limits/2").body,
            )
        }

    @Test
    fun withoutTheLimitsEndpointNoFolderIsOffered() =
        runTest {
            val server = server()
            server.json("GET", "/api/v1/ask-limits", """{"error":"this part is off"}""", 409)
            val people = presenter(server)
            people.load()
            people.loadFolders()
            val ana =
                people.state.value.users
                    .first { it.id == 2L }
            assertTrue(
                people.state.value
                    .folderPicks(ana)
                    .isEmpty(),
            )
            assertFalse(people.state.value.busy)
            people.setFolder(ana, "movie", 10)
            assertTrue(server.requests.none { it.method == "PUT" && it.path == "/api/v1/ask-limits/2" })
            assertFalse(people.state.value.busy)
        }

    @Test
    fun theWatchlistAddSwitchAndTheLinesOwnFoldersSurviveASave() =
        runTest {
            val server = FakeServer()
            server.json(
                "GET",
                "/api/v1/settings/asks",
                """{"movies_per_week":10,"shows_per_week":10,"music_per_week":10,"plex_watchlist_add":true,""" +
                    """"qualities":{"movie":[{"id":"own-1","name":"Remux","extra":true,"ready":true,"pick_rules_id":2,""" +
                    """"folder_id":7,"own_copy":true}],"show":[]}}""",
            )
            server.json("GET", "/api/v1/library-folders", """{"library_folders":[]}""")
            server.json("GET", "/api/v1/pick-rules", """{"pick_rules":[]}""")
            server.json("GET", "/api/v1/settings/asks/plex-friends", """{"on":false,"owner_linked":false,"people":[]}""")
            server.json("GET", "/api/v1/settings/asks/streaming-cleanup", """{"running":false,"found":[]}""")
            server.on("PUT", "/api/v1/settings/asks") { respondJson((it.body as TextContent).text) }
            val presenter = RequestSettingsPresenter(server.api()) { testAccount(Role.OWNER, emptyList()) }
            presenter.load()
            assertTrue(presenter.state.value.flag(SettingsFlag.PLEX_ADD))
            assertTrue(presenter.state.value.flagEnabled(SettingsFlag.PLEX_ADD))
            presenter.setFlag(SettingsFlag.PLEX_ADD, false)
            assertTrue(presenter.state.value.dirty)
            presenter.save()
            val body = server.request("PUT", "/api/v1/settings/asks").body.orEmpty()
            assertTrue(""""plex_watchlist_add":false""" in body)
            assertTrue(""""folder_id":7,"own_copy":true""" in body)
        }
}
