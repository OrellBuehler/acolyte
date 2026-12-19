package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.feature.title.SubtitlesPresenter
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SubtitlesEpisodeTest {
    private fun file(
        id: Long,
        item: Long,
        origin: String,
    ) = """{"file_id":$id,"item_id":$item,"relative_path":"S01/$id.mkv","wish":{"languages":[{"language":"en"}],"from":"default"},""" +
        """"subtitles":[{"ID":$id,"file_id":$id,"language":"en","place":"beside","state":"present","origin":"$origin",""" +
        """"relative_path":"S01/$id.en.srt"}]}"""

    private fun files(vararg files: String) = """{"wishes":[],"files":[${files.joinToString(",")}]}"""

    private val double = file(11, 101, "found")

    private val title = files(double, file(12, 103, "found"), file(13, 104, "fetched"))

    private fun FakeServer.subtitles(
        episode: String,
        all: String = title,
    ) = on("GET", "/api/v1/titles/7/subtitles") { request ->
        respondJson(if (request.url.parameters["item_id"] != null) episode else all)
    }

    @Test
    fun anEpisodeAsksForItsOwnFilesAndKeepsAllOfThem() =
        runTest {
            val server = FakeServer()
            server.subtitles(files(double))
            val presenter = SubtitlesPresenter(server.api(), 7, 102, movie = false, settings = false)
            presenter.load()
            assertEquals("item_id=102", server.request("GET", "/api/v1/titles/7/subtitles").query)
            assertEquals(
                listOf(11L),
                presenter.state.value.files
                    .map { it.fileId },
            )
            assertEquals(1, presenter.state.value.foundCount)
            assertEquals(1, server.requests.size)
        }

    @Test
    fun aMovieAndTheShowListAskForTheWholeTitle() =
        runTest {
            val server = FakeServer()
            server.subtitles(files(double))
            SubtitlesPresenter(server.api(), 7, 0, movie = true, settings = false).load()
            SubtitlesPresenter(server.api(), 7, 0, movie = false, settings = false).load()
            assertEquals(listOf("", ""), server.requests.map { it.query })
        }

    @Test
    fun cleanAllInAnEpisodeCountsTheFoundSubtitlesOfTheWholeTitle() =
        runTest {
            val server = FakeServer()
            server.subtitles(files(double))
            val presenter = SubtitlesPresenter(server.api(), 7, 102, movie = false, settings = false)
            presenter.load()
            assertEquals(1, presenter.state.value.foundCount)
            assertEquals(2, presenter.foundInTitle())
            assertEquals(listOf("item_id=102", ""), server.requests.map { it.query })
            assertEquals("", presenter.state.value.busy)
            assertEquals(1, presenter.state.value.foundCount)
        }

    @Test
    fun cleanAllOfAMovieCountsWhatItLoaded() =
        runTest {
            val server = FakeServer()
            server.subtitles(files(double), files(double, file(12, 103, "found")))
            val presenter = SubtitlesPresenter(server.api(), 7, 0, movie = true, settings = false)
            presenter.load()
            assertEquals(2, presenter.foundInTitle())
            assertEquals(1, server.requests.size)
        }

    @Test
    fun cleanAllInAnEpisodeStopsWhenTheTitleCannotBeRead() =
        runTest {
            val server = FakeServer()
            server.on("GET", "/api/v1/titles/7/subtitles") { request ->
                if (request.url.parameters["item_id"] != null) respondJson(files(double)) else respondJson("""{"error":"boom"}""", 500)
            }
            val presenter = SubtitlesPresenter(server.api(), 7, 102, movie = false, settings = false)
            presenter.load()
            assertNull(presenter.state.value.feedback)
            assertNull(presenter.foundInTitle())
            assertNotNull(presenter.state.value.feedback)
            assertEquals("", presenter.state.value.busy)
        }
}
