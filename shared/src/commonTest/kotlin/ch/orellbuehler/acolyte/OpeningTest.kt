package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.api.model.Me
import ch.orellbuehler.acolyte.api.model.PartView
import ch.orellbuehler.acolyte.api.model.Parts
import ch.orellbuehler.acolyte.feature.account.AccountProfilePresenter
import ch.orellbuehler.acolyte.feature.account.AccountSaved
import ch.orellbuehler.acolyte.nav.Section
import ch.orellbuehler.acolyte.session.Account
import ch.orellbuehler.acolyte.session.AccountSnapshot
import ch.orellbuehler.acolyte.session.OpensOn
import ch.orellbuehler.acolyte.session.SignInMethod
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class OpeningTest {
    private fun account(
        role: String = "admin",
        perms: List<String> = listOf("ask", "approve", "manage_library"),
        opensOn: String,
        off: List<String> = emptyList(),
        seen: Boolean = true,
        setupOpen: Boolean = false,
        setupSkipped: Boolean = false,
        mustTwoFactor: Boolean = false,
    ): Account {
        val parts = listOf("movies", "shows", "music", "wishlist").map { PartView(part = it, on = it !in off) }
        val views = if (seen) JsonObject(mapOf("welcome.seen" to JsonPrimitive("1"))) else JsonObject(emptyMap())
        val me =
            Me(
                id = 2,
                name = "sam",
                role = role,
                perms = perms,
                opensOn = opensOn,
                views = views,
                setupOpen = setupOpen,
                setupSkipped = setupSkipped,
                mustTwoFactor = mustTwoFactor,
            )
        return Account.from(BASE, SignInMethod.PASSWORD, AccountSnapshot(me, Parts(parts)))
    }

    @Test
    fun missingOrUnknownOpensOnHome() {
        assertEquals(Section.HOME, account(opensOn = "").opening)
        assertEquals(Section.HOME, account(opensOn = "home").opening)
        assertEquals(Section.HOME, account(opensOn = "downloads").opening)
        assertEquals(0, account(opensOn = "").openingTab)
        assertNull(account(opensOn = "").openingPushed)
    }

    @Test
    fun managerOpensOnATab() {
        val explore = account(opensOn = "explore")
        assertEquals(Section.EXPLORE, explore.opening)
        assertEquals(1, explore.openingTab)
        assertNull(explore.openingPushed)
        val library = account(opensOn = "library")
        assertEquals(Section.LIBRARY, library.opening)
        assertEquals(2, library.openingTab)
        assertEquals(Section.LIBRARY, account(opensOn = "Library ").opening)
    }

    @Test
    fun popularIsNotATabSoItIsPushed() {
        val popular = account(opensOn = "popular")
        assertEquals(Section.POPULAR, popular.opening)
        assertEquals(0, popular.openingTab)
        assertEquals(Section.POPULAR, popular.openingPushed)
    }

    @Test
    fun exploreIsPushedWhereItIsNotATab() {
        val member = account(role = "member", perms = listOf("ask"), opensOn = "explore")
        assertEquals(Section.EXPLORE, member.opening)
        assertEquals(0, member.openingTab)
        assertEquals(Section.EXPLORE, member.openingPushed)
        assertEquals(listOf(OpensOn.HOME, OpensOn.EXPLORE, OpensOn.POPULAR, OpensOn.LIBRARY), member.opensOnChoices)
    }

    @Test
    fun hiddenSectionFallsBackToHome() {
        val noMedia = account(role = "member", perms = emptyList(), opensOn = "library", off = listOf("movies", "shows", "music"))
        assertEquals(listOf(OpensOn.HOME), noMedia.opensOnChoices)
        assertEquals(OpensOn.HOME, noMedia.opensOnPick)
        assertEquals(Section.HOME, noMedia.opening)
        assertNull(noMedia.openingPushed)
    }

    @Test
    fun homeStaysFirstWhileSomethingWaitsThere() {
        assertEquals(Section.HOME, account(opensOn = "explore", seen = false).opening)
        assertEquals(Section.EXPLORE, account(role = "owner", opensOn = "explore", seen = false).opening)
        assertEquals(Section.HOME, account(role = "owner", opensOn = "explore", setupOpen = true).opening)
        assertEquals(Section.HOME, account(role = "owner", opensOn = "explore", setupSkipped = true).opening)
        assertEquals(Section.HOME, account(opensOn = "explore", mustTwoFactor = true).opening)
    }

    @Test
    fun savingOpensOnPutsTheChoice() =
        runTest {
            val server = FakeServer()
            server.json("PUT", "/api/v1/my/opens-on", """{"display_name":"Adm","username":"admin","language":"","opens_on":"explore"}""")
            var refreshed = 0
            val presenter = AccountProfilePresenter(server.api(), { null }) { refreshed++ }
            presenter.saveOpensOn("explore")
            assertEquals("""{"opens_on":"explore"}""", server.request("PUT", "/api/v1/my/opens-on").body)
            assertEquals("explore", presenter.state.value.profile.opensOn)
            assertEquals(AccountSaved.OPENS_ON, presenter.state.value.saved)
            assertEquals(1, refreshed)
        }

    @Test
    fun failedSaveKeepsTheOldPickAndShowsTheError() =
        runTest {
            val server = FakeServer()
            server.json("PUT", "/api/v1/my/opens-on", """{"error":"no"}""", 400)
            val presenter = AccountProfilePresenter(server.api(), { null }) {}
            presenter.saveOpensOn("popular")
            assertEquals("", presenter.state.value.profile.opensOn)
            assertNotNull(presenter.state.value.actionError)
            assertNull(presenter.state.value.saved)
        }
}
