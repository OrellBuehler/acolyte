package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.api.model.Me
import ch.orellbuehler.acolyte.api.model.PartView
import ch.orellbuehler.acolyte.api.model.Parts
import ch.orellbuehler.acolyte.feature.account.AiConnectPresenter
import ch.orellbuehler.acolyte.feature.account.ReauthGate
import ch.orellbuehler.acolyte.feature.account.state
import ch.orellbuehler.acolyte.session.Account
import ch.orellbuehler.acolyte.session.AccountSnapshot
import ch.orellbuehler.acolyte.session.SignInMethod
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AiConnectTest {
    private fun account(
        role: String = "owner",
        perms: List<String> = listOf("ask", "settings"),
        hasPassword: Boolean = true,
        authMethod: String = "local_password",
        off: List<String> = emptyList(),
    ): Account {
        val parts = listOf("movies", "wishlist").map { PartView(part = it, on = it !in off) }
        val me =
            Me(id = 1, name = "admin", role = role, perms = perms, hasPassword = hasPassword, authMethod = authMethod, twoFactor = true)
        return Account.from(BASE, SignInMethod.PASSWORD, AccountSnapshot(me, Parts(parts)))
    }

    private fun gate(
        account: Account = account(),
        reauth: suspend (String, String?) -> ch.orellbuehler.acolyte.api.ApiError? = { _, _ -> null },
    ) = ReauthGate(reauth, { account })

    @Test
    fun aiConnectReadsTheAuthorizeQuery() =
        runTest {
            val server = FakeServer()
            server.json(
                "GET",
                "/api/v1/auth/ai-connect",
                """{"client_name":"Claude","returns_to":"claude.ai","local":false,"enabled":true,"deny_url":"https://x/?error=access_denied"}""",
            )
            server.json("POST", "/api/v1/auth/ai-connect", """{"redirect":"https://claude.ai/cb?code=1&state=s"}""")
            val link =
                "https://media.example.com/holyarrs/ai?response_type=code&client_id=hai_1&redirect_uri=https%3A%2F%2Fclaude.ai%2Fcb" +
                    "&state=s&scope=mcp"
            val ai = AiConnectPresenter(server.api(), { account() }, gate(), link)
            ai.load()
            assertTrue(ai.state.value.mayAllow)
            assertEquals("Claude", ai.state.value.info.clientName)
            val sent = server.request("GET", "/api/v1/auth/ai-connect").query
            assertTrue(sent.contains("client_id=hai_1"))
            assertTrue(sent.contains("redirect_uri=https%3A%2F%2Fclaude.ai%2Fcb"))
            ai.allow()
            assertEquals(
                """{"query":"response_type=code&client_id=hai_1&redirect_uri=https%3A%2F%2Fclaude.ai%2Fcb&state=s&scope=mcp"}""",
                server.request("POST", "/api/v1/auth/ai-connect").body,
            )
            assertEquals("https://claude.ai/cb?code=1&state=s", ai.state.value.redirect)

            val bad = AiConnectPresenter(server.api(), { account() }, gate(), "https://x/nothing")
            assertFalse(bad.state.value.valid)
        }

    @Test
    fun memberCannotAllowAi() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/auth/ai-connect", """{"client_name":"Claude","enabled":true}""")
            val ai = AiConnectPresenter(server.api(), { account(role = "member", perms = listOf("ask")) }, gate(), "x?response_type=code")
            ai.load()
            assertFalse(ai.state.value.mayAllow)
            ai.allow()
            assertTrue(server.requests.none { it.method == "POST" })
        }
}
