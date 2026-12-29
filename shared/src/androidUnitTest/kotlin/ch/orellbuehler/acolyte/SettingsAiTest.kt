package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.api.ApiError
import ch.orellbuehler.acolyte.api.ApiErrorCode
import ch.orellbuehler.acolyte.feature.Phase
import ch.orellbuehler.acolyte.feature.settings.keys.SettingsAiPresenter
import ch.orellbuehler.acolyte.feature.settings.keys.SettingsKeysNoticeKind
import ch.orellbuehler.acolyte.session.Account
import ch.orellbuehler.acolyte.session.Role
import ch.orellbuehler.acolyte.session.SignInMethod
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SettingsAiTest {
    private val reauthJson = """{"error":"confirm your local password again before using this route","code":"reauth"}"""

    private val keysJson =
        """{"keys":[{"id":1,"label":"Home Assistant","hint":"…ab12","created_at":"2026-11-01T10:00:00.000000000Z",
            "last_used_at":"2026-11-20T08:00:00.000000000Z","scopes":["all"]},
            {"id":2,"label":"Claude Desktop","hint":"…cd34","created_at":"2026-11-02T10:00:00.000000000Z","scopes":["mcp"],
            "mcp_groups":["plugins","add","see"]}]}"""

    private fun owner(): Account = testAccount(Role.OWNER, emptyList())

    private fun ai(
        server: FakeServer,
        account: Account = owner(),
        reauth: suspend (String, String?) -> ApiError? = { _, _ -> null },
    ) = SettingsAiPresenter(server.api(), { account }, testGate(account, reauth))

    private fun aiServer(enabled: Boolean = false): FakeServer =
        FakeServer().apply {
            json("GET", "/api/v1/settings/ai", """{"enabled":$enabled,"path":"/api/v1/mcp","versions":["2025-11-25"]}""")
            json("GET", "/api/v1/auth/keys", keysJson)
        }

    @Test
    fun aiPageForTheOwner() =
        runTest {
            val presenter = ai(aiServer(enabled = true))
            presenter.load()
            val s = presenter.state.value
            assertEquals(Phase.READY, s.status.phase)
            assertTrue(s.available)
            assertTrue(s.enabled)
            assertTrue(s.isOwner)
            assertTrue(s.canManageKeys)
            assertTrue(s.canChange)
            assertFalse(s.changeNeedsSession)
            assertEquals("https://media.example.com/holyarrs/api/v1/mcp", s.address)
            assertEquals(listOf("Claude Desktop"), s.keys.map { it.label })
            assertEquals(listOf("see", "add", "plugins"), s.keys[0].groups)
            assertEquals(listOf("see", "add", "control", "settings", "delete", "admin", "approve"), s.offeredGroups)
            assertEquals(listOf("see", "add", "control", "settings"), s.defaultGroups)
        }

    @Test
    fun anAdminCanChangeKeysButNotTheSwitch() =
        runTest {
            val server = aiServer()
            val presenter = ai(server, testAccount(Role.ADMIN, listOf("settings")))
            presenter.load()
            assertFalse(presenter.state.value.isOwner)
            assertTrue(presenter.state.value.canChange)
            presenter.setEnabled(true)
            assertTrue(server.requests.none { it.method == "PUT" })
            assertFalse(presenter.state.value.enabled)
        }

    @Test
    fun aMemberWithoutSettingsSeesNoKeys() =
        runTest {
            val server = aiServer()
            val presenter = ai(server, testAccount(Role.MEMBER, listOf("ask")))
            presenter.load()
            val s = presenter.state.value
            assertFalse(s.canManageKeys)
            assertFalse(s.canChange)
            assertTrue(s.keys.isEmpty())
            assertTrue(server.requests.none { it.path == "/api/v1/auth/keys" })
        }

    @Test
    fun aKeySignedInAccountCannotChangeKeys() =
        runTest {
            val account = owner().copy(method = SignInMethod.API_KEY)
            val presenter = ai(aiServer(), account)
            presenter.load()
            assertTrue(presenter.state.value.changeNeedsSession)
        }

    @Test
    fun theAiPageIsUnavailableWhileHeldBackOrNotFound() =
        runTest {
            val held = FakeServer()
            val heldPresenter = ai(held, owner().copy(held = listOf("ai_apps")))
            heldPresenter.load()
            assertFalse(heldPresenter.state.value.available)
            assertEquals(Phase.READY, heldPresenter.state.value.status.phase)
            assertTrue(held.requests.isEmpty())
            val missing = FakeServer()
            missing.json("GET", "/api/v1/settings/ai", """{"error":"not found"}""", 404)
            missing.json("GET", "/api/v1/auth/keys", keysJson)
            val presenter = ai(missing)
            presenter.load()
            assertFalse(presenter.state.value.available)
            assertEquals(Phase.READY, presenter.state.value.status.phase)
        }

    @Test
    fun theAiSwitchFlipsAtOnceAndRollsBackOnFailure() =
        runTest {
            val server = aiServer()
            val presenter = ai(server)
            var seenWhileSaving: Boolean? = null
            server.on("PUT", "/api/v1/settings/ai") {
                seenWhileSaving = presenter.state.value.enabled
                respondJson("""{"enabled":true,"path":"/api/v1/mcp","versions":[]}""")
            }
            presenter.load()
            presenter.setEnabled(true)
            assertEquals(true, seenWhileSaving)
            assertEquals("""{"enabled":true}""", server.request("PUT", "/api/v1/settings/ai").body)
            val on = presenter.state.value
            assertTrue(on.enabled)
            assertEquals(SettingsKeysNoticeKind.AI_ON, on.notice?.kind)
            server.json("PUT", "/api/v1/settings/ai", """{"error":"nope"}""", 500)
            presenter.setEnabled(false)
            val s = presenter.state.value
            assertTrue(s.enabled)
            assertFalse(s.saving)
            assertEquals(SettingsKeysNoticeKind.AI_SAVE_FAILED, s.notice?.kind)
        }

    @Test
    fun anAiKeyIsMadeWithTheTickedGroupsInScreenOrder() =
        runTest {
            val server = aiServer()
            server.json(
                "POST",
                "/api/v1/auth/keys",
                """{"id":9,"label":"Cursor","scopes":["mcp"],"key":"hak_ai","mcp_groups":["see","add","admin"]}""",
                201,
            )
            val presenter = ai(server)
            presenter.load()
            presenter.makeKey("  ", listOf("see"))
            assertTrue(server.requests.none { it.method == "POST" })
            presenter.makeKey(" Cursor ", listOf("admin", "plugins", "bogus", "see", "add"))
            assertEquals(
                """{"label":"Cursor","scopes":["mcp"],"mcp_groups":["see","add","admin"]}""",
                server.request("POST", "/api/v1/auth/keys").body,
            )
            val s = presenter.state.value
            assertEquals("hak_ai", s.fresh?.key)
            assertEquals(9L, s.fresh?.id)
            assertFalse(s.making)
            presenter.dismissFresh()
            assertNull(presenter.state.value.fresh)
        }

    @Test
    fun changingAKeyKeepsItsPluginsBoxAndCountsTheSave() =
        runTest {
            val server = aiServer()
            server.json("PUT", "/api/v1/auth/keys/2", """{"id":2,"label":"Claude Desktop","mcp_groups":["see","control","plugins"]}""")
            val presenter = ai(server)
            presenter.load()
            presenter.changeGroups(2, listOf("control", "see"))
            assertEquals("""{"mcp_groups":["see","control","plugins"]}""", server.request("PUT", "/api/v1/auth/keys/2").body)
            val s = presenter.state.value
            assertEquals(listOf("see", "control", "plugins"), s.keys[0].groups)
            assertEquals(1, s.changedCount)
            assertFalse(s.changing)
            assertNull(s.changeError)
            assertEquals(SettingsKeysNoticeKind.GROUPS_SAVED, s.notice?.kind)
            assertEquals("Claude Desktop", s.notice?.name)
        }

    @Test
    fun changingAKeyShowsAForbiddenAnswerInline() =
        runTest {
            val server = aiServer()
            server.json("PUT", "/api/v1/auth/keys/2", """{"error":"only the owner and admins may change a key, signed in"}""", 403)
            val presenter = ai(server)
            presenter.load()
            presenter.changeGroups(2, listOf("see"))
            var s = presenter.state.value
            assertEquals(ApiErrorCode.FORBIDDEN, s.changeError?.code)
            assertEquals("only the owner and admins may change a key, signed in", s.changeDetail)
            assertEquals(0, s.changedCount)
            assertFalse(s.changing)
            assertEquals(listOf("see", "add", "plugins"), s.keys[0].groups)
            presenter.clearChangeError()
            s = presenter.state.value
            assertNull(s.changeError)
            presenter.changeGroups(99, listOf("see"))
            assertEquals(1, server.requests.count { it.method == "PUT" })
        }

    @Test
    fun aMemberCannotChangeKeys() =
        runTest {
            val server = aiServer()
            val presenter = ai(server, testAccount(Role.MEMBER, listOf("settings")))
            presenter.load()
            presenter.changeGroups(2, listOf("see"))
            assertTrue(server.requests.none { it.method == "PUT" })
        }

    @Test
    fun revokingAnAiKeyGoesThroughThePasswordPrompt() =
        runTest {
            val server = aiServer()
            var deletes = 0
            server.on("DELETE", "/api/v1/auth/keys/2") {
                deletes++
                if (deletes == 1) respondJson(reauthJson, 403) else respondJson("", 204)
            }
            val presenter = ai(server)
            presenter.load()
            val job = async { presenter.revokeKey(2) }
            presenter.reauth.state.first { it.visible }
            assertEquals(2L, presenter.state.value.revokingId)
            presenter.reauth.confirm("pw", "123456")
            job.await()
            val s = presenter.state.value
            assertTrue(s.keys.isEmpty())
            assertFalse(presenter.reauth.state.value.visible)
            assertEquals(SettingsKeysNoticeKind.KEY_REVOKED, s.notice?.kind)
            assertEquals("Claude Desktop", s.notice?.name)
        }
}
