package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.api.Need
import ch.orellbuehler.acolyte.feature.account.AccountDevicesPresenter
import ch.orellbuehler.acolyte.nav.Section
import ch.orellbuehler.acolyte.session.MemoryStore
import ch.orellbuehler.acolyte.session.SessionState
import ch.orellbuehler.acolyte.session.SignInMethod
import ch.orellbuehler.acolyte.session.SignInStep
import ch.orellbuehler.acolyte.session.SignInWay
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppSignInTest {
    private val cookie = SET_COOKIE to "holyarrs_session=s1; Path=/holyarrs/; Max-Age=600"

    private fun FakeServer.cookieSignIn() {
        json("GET", "/api/v1/auth/state", """{"needs_setup":false,"ways":["password","jellyfin"],"min_password_length":8}""")
        json("POST", "/api/v1/auth/login", """{"name":"admin","csrf":"c"}""", 200, cookie)
        json("POST", "/api/v1/auth/media-server/jellyfin", """{"name":"admin","csrf":"c"}""", 200, cookie)
        bootstrapRoutes()
    }

    private fun FakeServer.tokenMade() {
        json(
            "POST",
            "/api/v1/auth/app-tokens",
            """{"id":7,"device":"Living room TV","token":"hak_app","expires_after_idle_days":90}""",
            201,
        )
        json("POST", "/api/v1/auth/logout", "", 204)
    }

    @Test
    fun televisionSignInSwitchesToAnAppSignIn() =
        runTest {
            val server = FakeServer()
            server.cookieSignIn()
            server.tokenMade()
            val store = MemoryStore()
            val sdk = server.sdk(backgroundScope, store)
            val flow = sdk.signIn("Living room TV")
            flow.connect(BASE)
            flow.signIn("admin", "pw")
            assertEquals(SignInStep.DONE, flow.state.value.step)

            assertEquals("""{"device":"Living room TV"}""", server.request("POST", "/api/v1/auth/app-tokens").body)
            assertEquals("c", server.request("POST", "/api/v1/auth/app-tokens").headers["X-CSRF-Token"])
            assertEquals("hak_app", server.request("GET", "/api/v1/auth/me").headers["X-Api-Key"])
            assertTrue(server.request("POST", "/api/v1/auth/logout").headers.containsKey("Cookie"))
            assertTrue(server.requests.none { it.path == "/api/v1/app/about" })

            val account = assertIs<SessionState.SignedIn>(sdk.session.state.value).account
            assertTrue(account.appSignIn)
            assertEquals(SignInMethod.API_KEY, account.method)
            assertFalse(account.usesCookies)
            assertEquals("admin", account.userName)

            val saved = store.read("connection").orEmpty()
            assertTrue("hak_app" in saved)
            assertTrue("s1" !in saved)
            assertTrue("\"appSignIn\":true" in saved)

            assertNull(sdk.session.refresh())
            assertEquals("hak_app", server.requests.last { it.path == "/api/v1/auth/me" }.headers["X-Api-Key"])
            assertFalse(
                server.requests
                    .last { it.path == "/api/v1/auth/me" }
                    .headers
                    .containsKey("Cookie"),
            )
        }

    @Test
    fun mediaServerAndTwoFactorSignInsAskToo() =
        runTest {
            val server = FakeServer()
            server.cookieSignIn()
            server.tokenMade()
            val sdk = server.sdk(backgroundScope)
            val flow = sdk.signIn("TV")
            flow.connect(BASE)
            flow.signIn("admin", "pw", SignInWay.JELLYFIN)
            assertTrue(assertIs<SessionState.SignedIn>(sdk.session.state.value).account.appSignIn)

            val second = FakeServer()
            second.cookieSignIn()
            second.tokenMade()
            second.json("POST", "/api/v1/auth/login", """{"two_factor":true,"ticket":"t1"}""")
            second.json("POST", "/api/v1/auth/login/two-factor", """{"name":"admin","csrf":"c"}""", 200, cookie)
            val other = second.sdk(backgroundScope)
            val twoFactor = other.signIn("TV")
            twoFactor.connect(BASE)
            twoFactor.signIn("admin", "pw")
            assertEquals(SignInStep.TWO_FACTOR, twoFactor.state.value.step)
            assertTrue(second.requests.none { it.path == "/api/v1/auth/app-tokens" })
            twoFactor.verify("123456")
            assertEquals(SignInStep.DONE, twoFactor.state.value.step)
            assertTrue(assertIs<SessionState.SignedIn>(other.session.state.value).account.appSignIn)
        }

    @Test
    fun olderServerKeepsTheCookieSession() =
        runTest {
            val server = FakeServer()
            server.cookieSignIn()
            val sdk = server.sdk(backgroundScope)
            val flow = sdk.signIn("TV")
            flow.connect(BASE)
            flow.signIn("admin", "pw")
            assertEquals(SignInStep.DONE, flow.state.value.step)
            val account = assertIs<SessionState.SignedIn>(sdk.session.state.value).account
            assertFalse(account.appSignIn)
            assertEquals(SignInMethod.PASSWORD, account.method)
            assertTrue(server.requests.none { it.path == "/api/v1/auth/logout" })
            assertNull(server.request("GET", "/api/v1/auth/me").headers["X-Api-Key"])
        }

    @Test
    fun refusedAppSignInKeepsTheCookieSession() =
        runTest {
            val server = FakeServer()
            server.cookieSignIn()
            server.json("POST", "/api/v1/auth/app-tokens", """{"error":"confirm","code":"reauth"}""", 403)
            val sdk = server.sdk(backgroundScope)
            val flow = sdk.signIn("TV")
            flow.connect(BASE)
            flow.signIn("admin", "pw")
            assertFalse(assertIs<SessionState.SignedIn>(sdk.session.state.value).account.appSignIn)
            assertTrue(server.requests.none { it.path == "/api/v1/auth/logout" })
        }

    @Test
    fun anAppSignInThatDoesNotWorkIsRemovedAgain() =
        runTest {
            val server = FakeServer()
            server.cookieSignIn()
            server.tokenMade()
            server.on("GET", "/api/v1/auth/me") { request ->
                if (request.headers["X-Api-Key"] !=
                    null
                ) {
                    respondJson("""{"error":"API key not accepted"}""", 401)
                } else {
                    respondJson(meJson())
                }
            }
            server.json("DELETE", "/api/v1/auth/app-tokens/7", "", 204)
            val sdk = server.sdk(backgroundScope)
            val flow = sdk.signIn("TV")
            flow.connect(BASE)
            flow.signIn("admin", "pw")
            assertEquals(SignInStep.DONE, flow.state.value.step)
            assertFalse(assertIs<SessionState.SignedIn>(sdk.session.state.value).account.appSignIn)
            assertNotNull(server.requests.firstOrNull { it.method == "DELETE" && it.path == "/api/v1/auth/app-tokens/7" })
            assertTrue(server.requests.none { it.path == "/api/v1/auth/logout" })
        }

    @Test
    fun phonesNeverAsk() =
        runTest {
            val server = FakeServer()
            server.cookieSignIn()
            server.tokenMade()
            val sdk = server.sdk(backgroundScope)
            val flow = sdk.signIn()
            flow.connect(BASE)
            flow.signIn("admin", "pw")
            assertTrue(server.requests.none { it.path == "/api/v1/auth/app-tokens" })
            assertFalse(assertIs<SessionState.SignedIn>(sdk.session.state.value).account.appSignIn)
        }

    @Test
    fun firstRunSetupIsNotAnAppSignIn() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/auth/state", """{"needs_setup":true,"ways":["password"],"min_password_length":8}""")
            server.json("POST", "/api/v1/auth/setup", """{"name":"owner","csrf":"c"}""", 201, cookie)
            server.bootstrapRoutes()
            server.tokenMade()
            val sdk = server.sdk(backgroundScope)
            val flow = sdk.signIn("TV")
            flow.connect(BASE)
            flow.createOwner("owner", "", "longenough1")
            assertTrue(server.requests.none { it.path == "/api/v1/auth/app-tokens" })
        }

    @Test
    fun restartKeepsTheAppSignInAndSignOutForgetsIt() =
        runTest {
            val server = FakeServer()
            server.cookieSignIn()
            server.tokenMade()
            val store = MemoryStore()
            val first = server.sdk(backgroundScope, store)
            val flow = first.signIn("TV")
            flow.connect(BASE)
            flow.signIn("admin", "pw")

            val second = server.sdk(backgroundScope, store)
            second.session.restore()
            val account = assertIs<SessionState.SignedIn>(second.session.state.value).account
            assertTrue(account.appSignIn)
            assertEquals("hak_app", server.requests.last { it.path == "/api/v1/auth/me" }.headers["X-Api-Key"])

            val logouts = server.requests.count { it.path == "/api/v1/auth/logout" }
            second.session.signOut()
            assertEquals(logouts, server.requests.count { it.path == "/api/v1/auth/logout" })
            assertTrue(server.requests.none { it.method == "DELETE" && it.path.startsWith("/api/v1/auth/app-tokens") })
            val out = assertIs<SessionState.SignedOut>(second.session.state.value)
            assertEquals("admin", out.lastUserName)
            assertTrue("hak_app" !in store.read("connection").orEmpty())
        }

    @Test
    fun anAppSignInReachesOnlyTheEverydayRoutes() =
        runTest {
            val server = FakeServer()
            server.cookieSignIn()
            server.tokenMade()
            val sdk = server.sdk(backgroundScope)
            val flow = sdk.signIn("TV")
            flow.connect(BASE)
            flow.signIn("admin", "pw")
            val account = assertIs<SessionState.SignedIn>(sdk.session.state.value).account
            assertEquals(ch.orellbuehler.acolyte.session.Role.OWNER, account.role)
            for (need in listOf(Need.MANAGE_LIBRARY, Need.SETTINGS, Need.USERS, Need.OWNER, Need.SAVE_FILES, Need.SELF)) {
                assertFalse(account.can(need), need.name)
            }
            for (need in listOf(Need.PUBLIC, Need.SIGNED_IN, Need.ASK, Need.APPROVE, Need.AUTO_APPROVE)) {
                assertTrue(account.can(need), need.name)
            }
            assertFalse(account.managesLibrary)
            assertFalse(account.canSaveFiles)
            assertTrue(account.libraryTools.isEmpty())
            assertTrue(Section.SETTINGS !in account.sections)
            assertTrue(Section.HEALTH !in account.sections)
            assertTrue(Section.PEOPLE !in account.sections)
            assertTrue(Section.DOWNLOADS in account.sections)
            assertTrue(Section.CALENDAR in account.sections)
            assertFalse(account.setupOpen)
            assertFalse(account.setupSkipped)
        }

    private val listJson =
        """{"app_tokens":[
            {"id":1,"device":"Bedroom TV","hint":"…ab12","created_at":"2026-12-01T10:00:00Z","expires_at":"2027-03-01T10:00:00Z"},
            {"id":2,"device":"Living room TV","hint":"…cd34","created_at":"2026-12-02T10:00:00Z","last_used_at":"2026-12-14T10:00:00Z",
             "expires_at":"2027-03-14T10:00:00Z"}
        ]}"""

    @Test
    fun devicesListAndRemoveMyAppSignIns() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/auth/sessions", """{"sessions":[{"id":"a","device":"Phone","current":true}]}""")
            server.json("GET", "/api/v1/auth/app-tokens", listJson)
            server.json("DELETE", "/api/v1/auth/app-tokens/1", "", 204)
            val devices = AccountDevicesPresenter(server.api(), null)
            devices.load()
            assertEquals(
                listOf(2L, 1L),
                devices.state.value.orderedAppTokens
                    .map { it.id },
            )
            assertEquals(
                "2026-12-14T10:00:00Z",
                devices.state.value.appTokens[1]
                    .lastUsedAt,
            )
            devices.removeAppToken(devices.state.value.appTokens[0])
            assertEquals("Bedroom TV", devices.state.value.removedApp)
            assertEquals(
                listOf(2L),
                devices.state.value.appTokens
                    .map { it.id },
            )
            devices.consume()
            assertNull(devices.state.value.removedApp)
        }

    @Test
    fun peopleManagersListAndRemoveAPersonsAppSignIns() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/users/5/sessions", """{"sessions":[]}""")
            server.json("GET", "/api/v1/users/5/app-tokens", listJson)
            server.json("DELETE", "/api/v1/users/5/app-tokens/2", "", 204)
            val devices = AccountDevicesPresenter(server.api(), 5)
            devices.load()
            assertEquals(2, devices.state.value.appTokens.size)
            devices.removeAppToken(
                devices.state.value.appTokens
                    .first { it.id == 2L },
            )
            assertEquals(
                listOf(1L),
                devices.state.value.appTokens
                    .map { it.id },
            )
            assertNotNull(server.requests.firstOrNull { it.method == "DELETE" && it.path == "/api/v1/users/5/app-tokens/2" })
        }

    @Test
    fun anOlderServerWithoutAppSignInsStillListsDevices() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/auth/sessions", """{"sessions":[{"id":"a","device":"Phone","current":true}]}""")
            val devices = AccountDevicesPresenter(server.api(), null)
            devices.load()
            assertEquals(1, devices.state.value.sessions.size)
            assertTrue(
                devices.state.value.appTokens
                    .isEmpty(),
            )
            assertNull(devices.state.value.status.error)
        }

    @Test
    fun failedRemoveKeepsTheRow() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/auth/sessions", """{"sessions":[]}""")
            server.json("GET", "/api/v1/auth/app-tokens", listJson)
            server.json("DELETE", "/api/v1/auth/app-tokens/1", """{"error":"no such app sign-in"}""", 404)
            val devices = AccountDevicesPresenter(server.api(), null)
            devices.load()
            devices.removeAppToken(devices.state.value.appTokens[0])
            assertEquals(2, devices.state.value.appTokens.size)
            assertNotNull(devices.state.value.actionError)
            assertNull(devices.state.value.removedApp)
        }
}
