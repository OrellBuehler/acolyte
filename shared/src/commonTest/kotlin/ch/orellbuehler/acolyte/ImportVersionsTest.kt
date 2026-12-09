package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.feature.discover.ExplorePresenter
import ch.orellbuehler.acolyte.feature.discover.ExploreType
import ch.orellbuehler.acolyte.feature.discover.PopularPresenter
import ch.orellbuehler.acolyte.feature.library.LibraryImportPresenter
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ImportVersionsTest {
    private fun FakeServer.showFolder(kind: String = "show") {
        json("GET", "/api/v1/library-folders", """{"library_folders":[{"id":3,"kind":"$kind","path":"/shows","label":"Shows"}]}""")
        json("POST", "/api/v1/library-folders/3/scan", """{"job_id":1,"dry_run":true}""", 202)
        json(
            "GET",
            "/api/v1/jobs/1",
            """{"ID":1,"State":"done","Result":{"plan":{"kind":"$kind","library_folder_id":3,"path":"/shows","total":3,"folders":[
                {"folder":"Dark","parsed_name":"Dark","status":"matched","match":{"tmdb_id":"70523","name":"Dark","year":2017,"score":0.95},"others":[]},
                {"folder":"Dark 4K","parsed_name":"Dark","status":"version","version":"4K","match":{"tmdb_id":"70523","name":"Dark","year":2017,"score":0.95},
                 "others":[]},
                {"folder":"Lost 1080p","parsed_name":"Lost","status":"version","version":"","match":{"tmdb_id":"4607","name":"Lost","year":2004,"score":0.9},
                 "others":[]}],"counts":{}}}}""",
        )
        json("POST", "/api/v1/library-folders/3/adopt", """{"job_id":2}""", 202)
        json("GET", "/api/v1/jobs/2", """{"ID":2,"State":"done","Result":{"results":[{"folder":"Dark","title_id":40}]}}""")
    }

    @Test
    fun aShowFolderAsksWhichSeasonsToKeepAndSendsTheChoice() =
        runTest {
            val server = FakeServer()
            server.showFolder()
            val presenter = LibraryImportPresenter(server.api()) { true }
            presenter.load()
            presenter.scan()
            val state = presenter.state.value
            assertTrue(state.asksSeasons)
            assertEquals(listOf("all", "future", "have", "latest", "pilot", "none"), state.seasonChoices)
            assertEquals("future", state.seasons)
            presenter.setSeasons("pilot")
            assertEquals("pilot", presenter.state.value.seasons)
            presenter.adopt()
            val body = server.request("POST", "/api/v1/library-folders/3/adopt").body.orEmpty()
            assertTrue("\"seasons\":\"pilot\"" in body, body)
        }

    @Test
    fun aFolderOfAnotherVersionIsListedAndOnlyFourKIsPicked() =
        runTest {
            val server = FakeServer()
            server.showFolder()
            val presenter = LibraryImportPresenter(server.api()) { true }
            presenter.load()
            presenter.scan()
            val rows = presenter.state.value.rows
            assertEquals(listOf("Dark", "Dark 4K", "Lost 1080p"), rows.map { it.folder })
            assertEquals(listOf("matched", "version", "version"), rows.map { it.status })
            assertEquals("4K", rows[1].version)
            assertEquals(listOf(true, true, false), rows.map { it.ticked })
            assertTrue(rows[2].canTick)
        }

    @Test
    fun moviesNeverAskForSeasons() =
        runTest {
            val server = FakeServer()
            server.showFolder("movie")
            server.json("GET", "/api/v1/library-folders/3/tidy", """{"hash":"x","moves":[],"blocked":[],"undo_files":0}""")
            val presenter = LibraryImportPresenter(server.api()) { true }
            presenter.load()
            presenter.scan()
            assertFalse(presenter.state.value.asksSeasons)
            presenter.adopt()
            assertFalse("seasons" in server.request("POST", "/api/v1/library-folders/3/adopt").body.orEmpty())
        }

    @Test
    fun exploreAndPopularListOnlyTheTypesThatAreOn() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/explore/head", """{"hero":[],"head":[]}""")
            server.json("GET", "/api/v1/explore/new", """{"type":"all","page":0,"more":false,"hero":[],"rail":[],"rows":[]}""")
            val api = server.api()
            val all = ExploreType.shown(discoverAccount())
            assertEquals(listOf(ExploreType.ALL, ExploreType.MOVIES, ExploreType.SHOWS), all)
            val noShows = discoverAccount(off = listOf("shows"))
            assertEquals(listOf(ExploreType.ALL, ExploreType.MOVIES), ExploreType.shown(noShows))
            val explore = ExplorePresenter(api, { noShows }, owned(api), prefs(), "CH", "UTC")
            explore.load()
            assertEquals(listOf(ExploreType.ALL, ExploreType.MOVIES), explore.state.value.types)
            val popular = PopularPresenter(api, { noShows }, owned(api), prefs()) { "2026-12-01" }
            popular.load()
            assertEquals(listOf(ExploreType.ALL, ExploreType.MOVIES), popular.state.value.types)
        }
}
