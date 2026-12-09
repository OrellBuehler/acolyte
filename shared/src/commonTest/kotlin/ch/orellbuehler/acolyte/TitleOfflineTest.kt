package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.feature.Phase
import ch.orellbuehler.acolyte.feature.title.ShowSeasonsPresenter
import ch.orellbuehler.acolyte.feature.title.TitlePresenter
import ch.orellbuehler.acolyte.feature.title.TitleProblem
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TitleOfflineTest {
    private val owned =
        """{"id":7,"kind":"movie","name":"Ember Road","year":2019,"overview":"A drive.","ids":{"tmdb":"900006"},"keep_up_to_date":true,
           "artwork":["/p.jpg"],"genres":["Drama"],"people":[],"tags":["kids"],"versions":[{"id":1,"label":"Main","main":true}],"asks":[],
           "slots":[{"id":11,"version":"Main","version_id":1,"state":"in_library","state_label":"In library"}]}"""

    private fun FakeServer.down(status: Int = 503) {
        json("GET", "/api/v1/metadata/movie/900006", """{"error":"down"}""", status)
        json("GET", "/api/v1/titles/lookup", """{"error":"down"}""", status)
        json("GET", "/api/v1/titles/7", owned)
        json("GET", "/api/v1/events", """{"events":[]}""")
    }

    @Test
    fun aLibraryTitleOpensFromItsStoredRecordWhileMetadataIsDown() =
        runTest {
            val server = FakeServer()
            server.down()
            val presenter = TitlePresenter(server.api(), "movie", "900006", 7, false, testAccount(), "en")
            presenter.load()
            val state = presenter.state.value
            assertEquals(Phase.READY, state.status.phase)
            assertTrue(state.partial)
            assertEquals(TitleProblem.NONE, state.problem)
            assertEquals("Ember Road", state.name)
            assertEquals(2019, state.year)
            assertEquals("A drive.", state.overview)
            assertEquals("/p.jpg", state.poster)
            assertEquals(7L, state.owned?.id)
            assertEquals(listOf("kids"), state.owned?.tags)
        }

    @Test
    fun aTimeoutOrASlowProxyAlsoOpensTheStoredRecord() =
        runTest {
            val server = FakeServer()
            server.down(502)
            val presenter = TitlePresenter(server.api(), "movie", "900006", 7, false, testAccount(), "en")
            presenter.load()
            assertEquals(Phase.READY, presenter.state.value.status.phase)
            assertTrue(presenter.state.value.partial)
        }

    @Test
    fun aTitleOutsideTheLibraryStillFailsWhenMetadataIsDown() =
        runTest {
            val server = FakeServer()
            server.down()
            val presenter = TitlePresenter(server.api(), "movie", "900006", 0, false, testAccount(), "en")
            presenter.load()
            assertEquals(Phase.FAILED, presenter.state.value.status.phase)
        }

    @Test
    fun aBlockedTitleIsNeverOpenedFromTheRecord() =
        runTest {
            val server = FakeServer()
            server.down(403)
            val presenter = TitlePresenter(server.api(), "movie", "900006", 7, false, testAccount(), "en")
            presenter.load()
            assertEquals(TitleProblem.BLOCKED, presenter.state.value.problem)
        }

    @Test
    fun anAnsweringServerIsNotPartial() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/metadata/movie/900006", """{"tmdb_id":"900006","kind":"movie","name":"Ember Road","title_id":7}""")
            server.json("GET", "/api/v1/titles/lookup", """{"movies":[{"name":"Ember Road","ids":{"tmdb":"900006"},"title_id":7}]}""")
            server.json("GET", "/api/v1/titles/7", owned)
            server.json("GET", "/api/v1/events", """{"events":[]}""")
            val presenter = TitlePresenter(server.api(), "movie", "900006", 7, false, testAccount(), "en")
            presenter.load()
            assertFalse(presenter.state.value.partial)
        }

    @Test
    fun theEpisodeListsReloadWhenFilesChange() =
        runTest {
            val server = FakeServer()
            server.down()
            val presenter = TitlePresenter(server.api(), "movie", "900006", 7, false, testAccount(), "en")
            presenter.load()
            assertEquals(0, presenter.state.value.filesRev)
            presenter.reloadOwned()
            assertEquals(0, presenter.state.value.filesRev)
            presenter.reloadOwned(true)
            assertEquals(1, presenter.state.value.filesRev)
        }

    @Test
    fun loadedSeasonsAreReadAgain() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/titles/9/episodes", """{"episodes":[{"id":1,"season":1,"episode":1,"name":"Old name"}]}""")
            val seasons = ShowSeasonsPresenter(server.api(), 9, true) {}
            seasons.toggle(1)
            assertEquals(
                "Old name",
                seasons.state.value
                    .episodesOf(1)
                    .single()
                    .name,
            )
            server.json("GET", "/api/v1/titles/9/episodes", """{"episodes":[{"id":1,"season":1,"episode":1,"name":"New name"}]}""")
            seasons.refreshLoaded()
            assertEquals(
                "New name",
                seasons.state.value
                    .episodesOf(1)
                    .single()
                    .name,
            )
            assertEquals(2, server.requests.count { it.path == "/api/v1/titles/9/episodes" })
        }
}
