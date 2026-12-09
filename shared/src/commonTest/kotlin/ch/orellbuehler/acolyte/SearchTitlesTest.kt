package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.feature.discover.CardAction
import ch.orellbuehler.acolyte.feature.discover.CardKind
import ch.orellbuehler.acolyte.feature.discover.SearchPresenter
import ch.orellbuehler.acolyte.feature.discover.isIdTerm
import ch.orellbuehler.acolyte.feature.discover.rankTop
import ch.orellbuehler.acolyte.feature.discover.splitYear
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SearchTitlesTest {
    @Test
    fun anIdTermIsASourceAndANumber() {
        assertTrue(isIdTerm("tmdb:603"))
        assertTrue(isIdTerm(" TVDB : 81189 "))
        assertTrue(isIdTerm("tvmaze:82"))
        assertTrue(isIdTerm("imdb:tt0133093"))
        assertTrue(isIdTerm("tmdbid:603"))
        assertFalse(isIdTerm("imdb:133093"))
        assertFalse(isIdTerm("tmdb:abc"))
        assertFalse(isIdTerm("Dune"))
        assertFalse(isIdTerm("603"))
    }

    @Test
    fun aTrailingYearIsSplitOff() {
        assertEquals("Dune" to 2021, splitYear("Dune 2021"))
        assertEquals("Dune" to 2021, splitYear("Dune (2021)"))
        assertEquals("dune" to 2021, splitYear("dune - 2021"))
        assertEquals("Blade Runner" to 2049, splitYear("Blade Runner 2049"))
        assertNull(splitYear("2012"))
        assertNull(splitYear("Dune 1234"))
        assertNull(splitYear("Dune"))
    }

    private data class Hit(
        val name: String,
        val year: Int,
    )

    @Test
    fun theYearPicksTheRightRemake() {
        val old = Hit("Dune", 1984)
        val new = Hit("Dune", 2021)
        val other = Hit("Dune: Part Two", 2024)
        val groups = listOf(listOf(old, new, other))
        assertEquals(new, rankTop(groups, "Dune 2021", { it.name }, year = { it.year }).first())
        assertEquals(old, rankTop(groups, "Dune 1984", { it.name }, year = { it.year }).first())
        assertEquals(old, rankTop(groups, "Dune", { it.name }, year = { it.year }).first())
    }

    private val tvdbOnly =
        """{"shows":[{"source":"tvdb","name":"Obscure","year":2019,"ids":{"tvdb":"777"}},""" +
            """{"source":"tmdb","name":"Obscure","year":2020,"ids":{"tmdb":"55"}}]}"""

    private fun FakeServer.search(shows: String = tvdbOnly) {
        json("GET", "/api/v1/library/search", """{"titles":[],"people":[]}""")
        json("GET", "/api/v1/titles/lookup", """{"movies":[]}""")
        json("GET", "/api/v1/shows/lookup", shows)
        json("GET", "/api/v1/people/search", """{"people":[{"id":"1","name":"Someone","department":"Acting"}]}""")
        json("GET", "/api/v1/titles/owned", """{"items":[]}""")
    }

    @Test
    fun aShowOnlyTheTvdbListsCanBeAddedByItsReference() =
        runTest {
            val server = FakeServer()
            server.search()
            val api = server.api()
            val presenter = SearchPresenter(api, { discoverAccount(role = "admin", perms = MANAGER_PERMS) }, owned(api), prefs())
            presenter.load()
            presenter.search("Obscure")
            val shows =
                presenter.state.value.results!!
                    .shows
            assertEquals(2, shows.size)
            val tvdb = shows[0]
            assertEquals("", tvdb.tmdb)
            assertEquals("tvdb:777", tvdb.lookupRef)
            assertEquals("tvdb", tvdb.lookupSource)
            assertTrue(tvdb.addsByRef)
            assertFalse(tvdb.opensTitle)
            assertEquals(CardAction.ADD, tvdb.action)
            assertEquals(CardKind.SHOW, tvdb.kind)
            val tmdb = shows[1]
            assertEquals("", tmdb.lookupRef)
            assertFalse(tmdb.addsByRef)
            assertTrue(tmdb.opensTitle)
        }

    @Test
    fun aMemberAsksForAShowOnlyTheTvdbListsToo() =
        runTest {
            val server = FakeServer()
            server.search()
            val api = server.api()
            val presenter = SearchPresenter(api, { discoverAccount() }, owned(api), prefs())
            presenter.load()
            presenter.search("Obscure")
            assertEquals(
                CardAction.ASK,
                presenter.state.value.results!!
                    .shows[0]
                    .action,
            )
        }

    @Test
    fun anIdTermSkipsThePeopleSearch() =
        runTest {
            val server = FakeServer()
            server.search()
            val api = server.api()
            val presenter = SearchPresenter(api, { discoverAccount(role = "admin", perms = MANAGER_PERMS) }, owned(api), prefs())
            presenter.load()
            presenter.search("tmdb:55")
            assertTrue(server.requests.none { it.path == "/api/v1/people/search" })
            assertTrue(
                presenter.state.value.results!!
                    .people
                    .isEmpty(),
            )
            presenter.search("Obscure")
            assertTrue(server.requests.any { it.path == "/api/v1/people/search" })
        }
}
