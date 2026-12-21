package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.api.model.Me
import ch.orellbuehler.acolyte.api.model.PartView
import ch.orellbuehler.acolyte.api.model.Parts
import ch.orellbuehler.acolyte.feature.account.PEOPLE_PERMS
import ch.orellbuehler.acolyte.feature.account.PeopleInviteDraft
import ch.orellbuehler.acolyte.feature.account.PeoplePresenter
import ch.orellbuehler.acolyte.feature.account.PeoplePreset
import ch.orellbuehler.acolyte.feature.account.ReauthGate
import ch.orellbuehler.acolyte.feature.account.peoplePreset
import ch.orellbuehler.acolyte.feature.account.tickPerm
import ch.orellbuehler.acolyte.session.Account
import ch.orellbuehler.acolyte.session.AccountSnapshot
import ch.orellbuehler.acolyte.session.SignInMethod
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PeopleFourKAndInviteMediaTest {
    private fun account(role: String = "owner"): Account {
        val me = Me(id = 1, name = "admin", role = role, perms = listOf("ask", "ask_four_k", "settings"), hasPassword = true)
        return Account.from(BASE, SignInMethod.PASSWORD, AccountSnapshot(me, Parts(listOf(PartView(part = "movies", on = true)))))
    }

    private fun server(): FakeServer {
        val server = FakeServer()
        server.json("GET", "/api/v1/auth/state", """{"needs_setup":false,"ways":["password"],"min_password_length":8}""")
        server.json(
            "GET",
            "/api/v1/users",
            """{"users":[{"id":1,"name":"admin","role":"owner","state":"active","perms":["ask"]}],"perms":["ask"],""" +
                """"new_people":{"perms":["ask"],"options":["ask","ask_four_k","auto_approve","auto_approve_four_k"],"to_change":0}}""",
        )
        server.json("GET", "/api/v1/users/invites", """{"invites":[]}""")
        server.json(
            "GET",
            "/api/v1/users/invite-media",
            """{"servers":[""" +
                """{"id":4,"name":"Home Jellyfin","kind":"jellyfin",""" +
                """"libraries":[{"id":"a","name":"Movies"},{"id":"b","name":"Shows"}]},""" +
                """{"id":5,"name":"Old Emby","kind":"emby","libraries":[],"error":"the emby server did not answer"}]}""",
        )
        server.json(
            "POST",
            "/api/v1/users/invites",
            """{"id":"h9","path":"/invite/tok9","role":"member","max_uses":1,"never_expires":false,"media_server":4}""",
            201,
        )
        return server
    }

    private fun presenter(
        server: FakeServer,
        role: String = "owner",
    ): PeoplePresenter {
        val me = account(role)
        return PeoplePresenter(server.api(), { me }, ReauthGate({ _, _ -> null }, { me }))
    }

    @Test
    fun askingFor4kIsAPermissionTheOwnerGrants() {
        assertTrue("ask_four_k" in PEOPLE_PERMS)
        assertEquals(PEOPLE_PERMS.indexOf("ask") + 1, PEOPLE_PERMS.indexOf("ask_four_k"))
        assertTrue("ask_four_k" in PeoplePreset.ADMIN.perms)
        assertTrue("ask_four_k" in PeoplePreset.MANAGER.perms)
        assertEquals(listOf("ask"), PeoplePreset.MEMBER.perms)
        assertEquals(
            PeoplePreset.MANAGER,
            peoplePreset(listOf("manage_library", "ask", "approve", "ask_four_k", "auto_approve", "auto_approve_shows"), ""),
        )
        assertEquals(PeoplePreset.CUSTOM, peoplePreset(listOf("ask", "ask_four_k"), ""))
        assertTrue(account().can(ch.orellbuehler.acolyte.api.Need.ASK_FOUR_K))
        assertTrue(account("member").can(ch.orellbuehler.acolyte.api.Need.ASK_FOUR_K))
    }

    @Test
    fun ticksKeepThePermissionsThatNeedEachOtherTogether() {
        assertEquals(listOf("ask", "ask_four_k"), tickPerm(listOf("ask"), "ask_four_k", true))
        assertEquals(listOf("ask", "ask_four_k"), tickPerm(listOf("ask", "ask_four_k"), "ask_four_k", true))
        assertEquals(
            setOf("ask", "ask_four_k", "auto_approve", "auto_approve_shows", "auto_approve_four_k"),
            tickPerm(listOf("ask"), "auto_approve_four_k", true).toSet(),
        )
        val all = listOf("ask", "ask_four_k", "auto_approve", "auto_approve_four_k")
        assertEquals(listOf("ask", "auto_approve"), tickPerm(all, "ask_four_k", false))
        assertEquals(listOf("ask", "ask_four_k"), tickPerm(all, "auto_approve", false))
    }

    @Test
    fun newPeopleDefaultsFollowTheSameTicks() =
        runTest {
            val people = presenter(server())
            people.load()
            people.toggleNewPeople("auto_approve_four_k", true)
            assertEquals(listOf("ask", "ask_four_k", "auto_approve", "auto_approve_four_k"), people.state.value.newPeopleDraft)
            people.toggleNewPeople("ask_four_k", false)
            assertEquals(listOf("ask", "auto_approve"), people.state.value.newPeopleDraft)
        }

    @Test
    fun theOwnerSeesTheServersAnInviteCanMakeAccountsOn() =
        runTest {
            val people = presenter(server())
            people.load()
            people.loadInviteMedia()
            val servers = people.state.value.inviteServers
            assertEquals(listOf("Home Jellyfin", "Old Emby"), servers.map { it.name })
            assertEquals(listOf("a", "b"), servers[0].libraries.map { it.id })
            assertEquals("the emby server did not answer", servers[1].error)
        }

    @Test
    fun anAdminNeverAsksForThem() =
        runTest {
            val server = server()
            val people = presenter(server, "admin")
            people.load()
            people.loadInviteMedia()
            assertTrue(
                people.state.value.inviteServers
                    .isEmpty(),
            )
            assertTrue(server.requests.none { it.path == "/api/v1/users/invite-media" })
        }

    @Test
    fun aServerHasEveryLibraryTickedAtFirst() =
        runTest {
            val people = presenter(server())
            people.load()
            people.loadInviteMedia()
            val picked = PeopleInviteDraft().withMediaServer(people.state.value.inviteServers, 4)
            assertEquals(listOf("a", "b"), picked.mediaLibraries)
            assertEquals(listOf("b"), picked.withMediaLibrary("a", false).mediaLibraries)
            assertEquals(listOf("b", "a"), picked.withMediaLibrary("a", false).withMediaLibrary("a", true).mediaLibraries)
            assertEquals(emptyList(), PeopleInviteDraft().withMediaServer(people.state.value.inviteServers, 0).mediaLibraries)
        }

    @Test
    fun everyLibraryTickedSendsNoneSoNewOnesAreSeenToo() =
        runTest {
            val server = server()
            val people = presenter(server)
            people.load()
            people.loadInviteMedia()
            val draft = PeopleInviteDraft().withMediaServer(people.state.value.inviteServers, 4)
            people.makeInvite(draft)
            assertEquals(
                """{"role":"member","perms":["ask"],"note":"","days":7,"max_uses":1,"max_rating":"","rating_country":"US","media_server":4}""",
                server.request("POST", "/api/v1/users/invites").body,
            )
        }

    @Test
    fun somePickedLibrariesAreSentByTheirIds() =
        runTest {
            val server = server()
            val people = presenter(server)
            people.load()
            people.loadInviteMedia()
            val draft = PeopleInviteDraft().withMediaServer(people.state.value.inviteServers, 4).withMediaLibrary("a", false)
            people.makeInvite(draft)
            val body = server.request("POST", "/api/v1/users/invites").body.orEmpty()
            assertTrue(""""media_server":4,"media_libraries":["b"]""" in body)
        }

    @Test
    fun aServerWithNoLibraryTickedIsBlocked() =
        runTest {
            val server = server()
            val people = presenter(server)
            people.load()
            people.loadInviteMedia()
            val draft = PeopleInviteDraft().withMediaServer(people.state.value.inviteServers, 4)
            val none = draft.withMediaLibrary("a", false).withMediaLibrary("b", false)
            assertTrue(people.state.value.inviteMediaBlocked(none))
            assertFalse(people.state.value.inviteMediaBlocked(draft))
            assertFalse(people.state.value.inviteMediaBlocked(PeopleInviteDraft()))
            people.makeInvite(none)
            assertTrue(server.requests.none { it.method == "POST" && it.path == "/api/v1/users/invites" })
        }

    @Test
    fun noServerAndAdminInvitesSendNoMediaFields() =
        runTest {
            val server = server()
            val people = presenter(server)
            people.load()
            people.loadInviteMedia()
            people.makeInvite(PeopleInviteDraft())
            assertFalse("media" in server.request("POST", "/api/v1/users/invites").body.orEmpty())
            val media = PeopleInviteDraft(admin = true).withMediaServer(people.state.value.inviteServers, 4)
            people.makeInvite(media)
            assertFalse("media" in server.request("POST", "/api/v1/users/invites").body.orEmpty())
        }

    @Test
    fun theInviteListNamesTheServer() =
        runTest {
            val server = server()
            server.json(
                "GET",
                "/api/v1/users/invites",
                """{"invites":[{"id":"h1","role":"member","media_server":4,"media_server_name":"Home Jellyfin"},""" +
                    """{"id":"h2","role":"member","media_server":9},{"id":"h3","role":"member"}]}""",
            )
            val people = presenter(server)
            people.load()
            val invites = people.state.value.invites
            assertEquals("Home Jellyfin", invites[0].mediaServerName)
            assertEquals(9, invites[1].mediaServer)
            assertEquals("", invites[1].mediaServerName)
            assertEquals(0, invites[2].mediaServer)
        }

    @Test
    fun serversWithoutAccountsCountForTheOwner() =
        runTest {
            val server = server()
            server.json(
                "GET",
                "/api/v1/users/media-accounts",
                """{"servers":[],"owner_servers":[{"id":4,"name":"Living room","kind":"kodi","account":"Kodi"},
                    {"id":5,"name":"Cellar","kind":"kodi","error":"no answer"}]}""",
            )
            val people = presenter(server)
            people.load()
            people.loadServers()
            val state = people.state.value
            assertEquals(emptyList(), state.servers)
            assertEquals(listOf("Living room", "Cellar"), state.ownerServers.map { it.name })
            assertEquals("Kodi", state.ownerServers[0].account)
            assertEquals("no answer", state.ownerServers[1].error)
        }
}
