package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.api.model.AccountKey
import ch.orellbuehler.acolyte.api.model.Me
import ch.orellbuehler.acolyte.api.model.PartView
import ch.orellbuehler.acolyte.api.model.Parts
import ch.orellbuehler.acolyte.feature.account.AccountKeysPresenter
import ch.orellbuehler.acolyte.feature.account.ReauthGate
import ch.orellbuehler.acolyte.feature.account.ReauthMode
import ch.orellbuehler.acolyte.feature.settings.mediaservers.SettingsMediaServersForm
import ch.orellbuehler.acolyte.feature.settings.mediaservers.SettingsMediaServersLogic
import ch.orellbuehler.acolyte.feature.settings.signin.SettingsSignInPresenter
import ch.orellbuehler.acolyte.feature.settings.signin.SettingsSignInWayKind
import ch.orellbuehler.acolyte.session.Account
import ch.orellbuehler.acolyte.session.AccountSnapshot
import ch.orellbuehler.acolyte.session.MemoryStore
import ch.orellbuehler.acolyte.session.Role
import ch.orellbuehler.acolyte.session.ServerAddress
import ch.orellbuehler.acolyte.session.SessionState
import ch.orellbuehler.acolyte.session.SignInErrorCode
import ch.orellbuehler.acolyte.session.SignInMethod
import ch.orellbuehler.acolyte.session.SignInStep
import ch.orellbuehler.acolyte.session.SignInWay
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SignInSiloDiscreetTest {
    private val cookie = "holyarrs_session=s1; Path=/holyarrs/; Max-Age=600"

    private fun state(
        ways: String = """"password","silo"""",
        extra: String = "",
    ) = """{"needs_setup":false,"ways":[$ways],"min_password_length":8$extra}"""

    @Test
    fun siloSignsInThroughTheMediaServerRoute() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/auth/state", state())
            server.json("POST", "/api/v1/auth/media-server/silo", """{"name":"ann","csrf":"c"}""", 200, SET_COOKIE to cookie)
            server.bootstrapRoutes()
            val sdk = server.sdk(backgroundScope)
            val flow = sdk.signIn()
            flow.connect(BASE)
            assertEquals(listOf(SignInWay.PASSWORD, SignInWay.SILO), flow.state.value.ways)
            assertTrue(SignInWay.SILO.inApp)
            flow.signIn(" ann ", "pw", SignInWay.SILO)
            assertEquals(SignInStep.DONE, flow.state.value.step)
            assertEquals("""{"name":"ann","password":"pw"}""", server.request("POST", "/api/v1/auth/media-server/silo").body)
            val account = assertIs<SessionState.SignedIn>(sdk.session.state.value).account
            assertEquals(SignInMethod.MEDIA_SERVER, account.method)
        }

    @Test
    fun anOlderServerWithoutTheFlagIsNotDiscreet() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/auth/state", state())
            val flow = server.sdk(backgroundScope).signIn()
            flow.connect(BASE)
            assertFalse(flow.state.value.discreet)
        }

    @Test
    fun discreetServerHidesTheRememberedName() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/auth/state", state(extra = ""","discreet_signin":true"""))
            server.json("POST", "/api/v1/auth/login", """{"name":"admin","csrf":"c"}""", 200, SET_COOKIE to cookie)
            server.bootstrapRoutes()
            val store = MemoryStore()
            val sdk = server.sdk(backgroundScope, store)
            val flow = sdk.signIn()
            flow.connect(BASE)
            assertTrue(flow.state.value.discreet)
            flow.signIn("admin", "pw")
            assertEquals("", flow.state.value.userName)
            assertIs<SessionState.SignedIn>(sdk.session.state.value)
            assertFalse(store.read("connection")!!.contains("\"userName\":\"admin\""))

            val next = server.sdk(backgroundScope, store).signIn()
            assertTrue(next.state.value.discreet)
            assertEquals("", next.state.value.userName)
            assertEquals("media.example.com/holyarrs", next.state.value.serverInput)
        }

    @Test
    fun aPlainServerStillRemembersTheName() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/auth/state", state())
            server.json("POST", "/api/v1/auth/login", """{"name":"admin","csrf":"c"}""", 200, SET_COOKIE to cookie)
            server.bootstrapRoutes()
            val store = MemoryStore()
            val flow = server.sdk(backgroundScope, store).signIn()
            flow.connect(BASE)
            flow.signIn("admin", "pw")
            val next = server.sdk(backgroundScope, store).signIn()
            assertFalse(next.state.value.discreet)
            assertEquals("admin", next.state.value.userName)
        }

    @Test
    fun theFirstRunSetupIsNeverDiscreet() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/auth/state", state(extra = ""","setup_open":true,"discreet_signin":true"""))
            val flow = server.sdk(backgroundScope).signIn()
            flow.connect(BASE)
            assertFalse(flow.state.value.discreet)
        }

    @Test
    fun aDroppedCookieIsExplained() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/auth/state", state())
            server.json("POST", "/api/v1/auth/login", """{"name":"admin","csrf":"c"}""")
            server.json("GET", "/api/v1/auth/me", """{"error":"sign in first"}""", 401)
            val sdk = server.sdk(backgroundScope)
            val flow = sdk.signIn()
            flow.connect(BASE)
            flow.signIn("admin", "pw")
            assertEquals(
                SignInErrorCode.COOKIE_LOST,
                flow.state.value.error
                    ?.code,
            )
            assertEquals(SignInStep.CREDENTIALS, flow.state.value.step)
            assertNull(
                (sdk.session.state.value as? SessionState.SignedIn),
            )
        }

    @Test
    fun serverNamesWithAccentsAreKeptInTheirAsciiForm() {
        assertEquals("https://xn--bcher-kva.example/holyarrs", ServerAddress.normalize("https://bücher.example/holyarrs/login"))
        assertEquals("https://xn--bcher-kva.example", ServerAddress.normalize("https://BÜCHER.Example"))
        assertEquals("https://xn--bcher-kva.example", ServerAddress.normalize("https://xn--bcher-kva.example/"))
        assertEquals("http://nas.lan:8080", ServerAddress.normalize("http://nas.lan:8080"))
    }

    @Test
    fun siloHasTheFieldsOfJellyfinAndNoPeopleImport() {
        val silo = SettingsMediaServersForm(kind = "silo")
        assertTrue(silo.isSilo)
        assertTrue(silo.takesWebUrl)
        assertTrue(silo.takesPathMap)
        assertFalse(silo.takesUsername)
        assertEquals("http://192.168.1.10:8090", silo.urlExample)
        assertTrue(SettingsMediaServersLogic.ownsKind("silo"))
        assertEquals("Silo", SettingsMediaServersLogic.testApp("Silo 1.2.0"))
        assertFalse(SettingsSignInWayKind.SILO.importsPeople)
        assertTrue(SettingsSignInWayKind.JELLYFIN.importsPeople)
    }

    @Test
    fun siloSettingsAreReadAndSavedUnderTheirOwnKey() =
        runTest {
            val server = FakeServer()
            server.json(
                "GET",
                "/api/v1/auth/settings",
                """{"media_sign_in":["silo"],"silo":{"on":true,"url":"http://10.0.0.7:8090","join":"nobody","allow":""}}""",
            )
            server.json("GET", "/api/v1/users", """{"users":[]}""")
            val account = testAccount(Role.OWNER, listOf("settings"))
            val presenter = SettingsSignInPresenter(server.api(), { account }, testGate(account))
            presenter.load()
            val silo = presenter.state.value.way(SettingsSignInWayKind.SILO)
            assertTrue(silo.on)
            assertEquals("http://10.0.0.7:8090", silo.url)
            assertFalse(presenter.state.value.canImport(SettingsSignInWayKind.SILO))
        }

    @Test
    fun siloPeopleSignInAgainBeforeRiskyChanges() =
        runTest {
            val server = FakeServer()
            server.json("DELETE", "/api/v1/auth/keys/4", """{"error":"confirm","code":"reauth"}""", 403)
            val me = Me(id = 1, name = "ann", role = "owner", hasPassword = false, authMethod = "silo")
            val account = Account.from(BASE, SignInMethod.MEDIA_SERVER, AccountSnapshot(me, Parts(listOf(PartView(part = "movies")))))
            val gate = ReauthGate({ _, _ -> null }, { account })
            val keys = AccountKeysPresenter(server.api(), { account }, gate)
            val job = async { keys.revoke(AccountKey(id = 4, label = "x")) }
            assertEquals(ReauthMode.SIGN_IN_AGAIN, gate.state.first { it.visible }.mode)
            gate.cancel()
            job.await()
        }
}
