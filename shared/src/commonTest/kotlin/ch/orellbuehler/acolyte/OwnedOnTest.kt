package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.api.ApiErrorCode
import ch.orellbuehler.acolyte.api.ApiResult
import ch.orellbuehler.acolyte.api.RequestsEndpoints
import ch.orellbuehler.acolyte.api.model.DiscoverItem
import ch.orellbuehler.acolyte.api.model.LookupMovie
import ch.orellbuehler.acolyte.api.model.LookupShow
import ch.orellbuehler.acolyte.api.model.NewAsk
import ch.orellbuehler.acolyte.api.model.OwnedItem
import ch.orellbuehler.acolyte.api.model.TitleAsk
import ch.orellbuehler.acolyte.feature.discover.CardAction
import ch.orellbuehler.acolyte.feature.discover.CardRules
import ch.orellbuehler.acolyte.feature.discover.MarkLabel
import ch.orellbuehler.acolyte.feature.discover.MarkState
import ch.orellbuehler.acolyte.feature.discover.OwnedIndex
import ch.orellbuehler.acolyte.feature.discover.card
import ch.orellbuehler.acolyte.feature.requests.AskFailure
import ch.orellbuehler.acolyte.feature.requests.failureKind
import ch.orellbuehler.acolyte.feature.title.AskOffer
import ch.orellbuehler.acolyte.feature.title.HeroPill
import ch.orellbuehler.acolyte.feature.title.TitlePresenter
import ch.orellbuehler.acolyte.session.Role
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OwnedOnTest {
    private val member = CardRules(staff = false, canManage = false, canAsk = true)
    private val staff = CardRules(staff = true, canManage = true, canAsk = true)
    private val none = OwnedIndex()

    @Test
    fun aCardOnAServerReadsOnItAndMembersCannotAsk() {
        val item = DiscoverItem(tmdbId = "603", kind = "movie", name = "The Matrix", ownedOn = listOf("Debrid Plex", "Other"))
        val card = item.card("trending", member, none)
        assertEquals(MarkState.AVAILABLE, card.mark?.state)
        assertEquals(MarkLabel.ON_SERVER, card.mark?.label)
        assertEquals("Debrid Plex", card.mark?.server)
        assertNull(card.action)
        assertEquals(0L, card.titleId)
    }

    @Test
    fun managersCanStillAddATitleOnAServer() {
        val card = DiscoverItem(tmdbId = "603", kind = "movie", ownedOn = listOf("Debrid Plex")).card("trending", staff, none)
        assertEquals(MarkLabel.ON_SERVER, card.mark?.label)
        assertEquals(CardAction.ADD, card.action)
    }

    @Test
    fun theLibraryAndItsOwnStatesWin() {
        val inLibrary =
            DiscoverItem(
                tmdbId = "1",
                kind = "movie",
                inLibrary = true,
                titleId = 4,
                ownedOn = listOf("Plex"),
            ).card("x", staff, none)
        assertEquals(MarkLabel.IN_LIBRARY, inLibrary.mark?.label)
        val index = OwnedIndex(listOf(OwnedItem(kind = "movie", tmdb = "2", id = 5, state = "downloading", percent = 10.0)))
        val downloading = DiscoverItem(tmdbId = "2", kind = "movie", ownedOn = listOf("Plex")).card("x", member, index)
        assertEquals(MarkLabel.DOWNLOADING, downloading.mark?.label)
        val asked =
            DiscoverItem(
                tmdbId = "3",
                kind = "movie",
                ownedOn = listOf("Plex"),
                ask = TitleAsk(state = "asked"),
            ).card("x", member, none)
        assertEquals(MarkLabel.ON_SERVER, asked.mark?.label)
        assertNull(asked.action)
    }

    @Test
    fun searchResultsCarryTheMark() {
        val movie = LookupMovie(name = "The Matrix", ids = mapOf("tmdb" to "603"), ownedOn = listOf("Emby")).card(member, none)
        assertEquals(MarkLabel.ON_SERVER, movie.mark?.label)
        assertEquals("Emby", movie.mark?.server)
        assertNull(movie.action)
        val show = LookupShow(name = "Lost", ids = mapOf("tmdb" to "4607"), ownedOn = listOf("Jellyfin"), hidden = true).card(member, none)
        assertEquals(MarkLabel.ON_SERVER, show.mark?.label)
    }

    private val ownedMovie =
        """{"tmdb_id":"603","kind":"movie","name":"The Matrix","year":1999,"genres":[],"in_library":false,"title_id":0,
           "owned_on":["Debrid Plex"],"ask":null,"never_add":false,"similar":[{"tmdb_id":"604","kind":"movie","name":"Reloaded",
           "in_library":false,"owned_on":["Debrid Plex"],"ask":null}],"streaming":[],"moods":[]}"""

    private fun FakeServer.titlePage(
        kind: String,
        details: String,
    ) {
        json("GET", "/api/v1/metadata/$kind/603", details)
        json("GET", "/api/v1/titles/lookup", if (kind == "movie") """{"movies":[]}""" else """{"shows":[]}""")
        json("GET", "/api/v1/metadata/$kind/603/follow", """{"tmdb_id":"603","following":false}""")
    }

    @Test
    fun theTitlePageShowsOnServerAndHidesAskForAMovie() =
        runTest {
            val server = FakeServer()
            server.titlePage("movie", ownedMovie)
            val presenter = TitlePresenter(server.api(), "movie", "603", 0, false, testAccount(Role.MEMBER, listOf("ask")), "en")
            presenter.load()
            val state = presenter.state.value
            assertEquals("Debrid Plex", state.ownedOn)
            assertEquals(HeroPill.ON_SERVER, state.pill)
            assertNull(state.askOffer)
            assertEquals(listOf("Debrid Plex"), state.similar.single().ownedOn)
        }

    @Test
    fun aShowOnAServerCanStillBeAskedForSeasons() =
        runTest {
            val server = FakeServer()
            server.titlePage("show", ownedMovie.replace("\"movie\"", "\"show\""))
            val presenter = TitlePresenter(server.api(), "show", "603", 0, false, testAccount(Role.MEMBER, listOf("ask")), "en")
            presenter.load()
            val state = presenter.state.value
            assertEquals(HeroPill.ON_SERVER, state.pill)
            assertEquals(AskOffer.ASK, state.askOffer)
        }

    @Test
    fun managersKeepTheAddActionOnAServer() =
        runTest {
            val server = FakeServer()
            server.titlePage("movie", ownedMovie)
            val presenter = TitlePresenter(server.api(), "movie", "603", 0, false, testAccount(), "en")
            presenter.load()
            val state = presenter.state.value
            assertEquals(HeroPill.ON_SERVER, state.pill)
            assertTrue(state.canAdd)
        }

    @Test
    fun theLookupFeedsTheMarkWhenTheDetailsLackIt() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/metadata/movie/603", ownedMovie.replace("\"owned_on\":[\"Debrid Plex\"],", ""))
            server.json(
                "GET",
                "/api/v1/titles/lookup",
                """{"movies":[{"name":"The Matrix","year":1999,"ids":{"tmdb":"603"},"owned_on":["Plex"]}]}""",
            )
            server.json("GET", "/api/v1/metadata/movie/603/follow", """{"tmdb_id":"603","following":false}""")
            val presenter = TitlePresenter(server.api(), "movie", "603", 0, false, testAccount(Role.MEMBER, listOf("ask")), "en")
            presenter.load()
            assertEquals("Plex", presenter.state.value.ownedOn)
        }

    @Test
    fun anAskRefusedBecauseTheServerHasIt() =
        runTest {
            val server = FakeServer()
            server.json(
                "POST",
                "/api/v1/asks",
                """{"error":"this movie is already on Debrid Plex, ready to watch","title_id":0,"ready":true,"server":"Debrid Plex"}""",
                409,
            )
            val failed = server.api().result(RequestsEndpoints.make, NewAsk(id = "tmdb:603")) as ApiResult.Failed
            assertEquals(ApiErrorCode.CONFLICT, failed.error.code)
            assertEquals("Debrid Plex", failed.error.server)
            assertEquals(AskFailure.ON_SERVER, failed.error.failureKind)
            assertFalse(AskFailure.IN_LIBRARY == failed.error.failureKind)
        }
}
