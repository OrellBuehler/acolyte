package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.feature.library.LibraryFilter
import ch.orellbuehler.acolyte.feature.library.LibraryKind
import ch.orellbuehler.acolyte.feature.library.LibraryLogic
import ch.orellbuehler.acolyte.feature.library.LibraryNoticeKind
import ch.orellbuehler.acolyte.feature.library.LibraryPrefs
import ch.orellbuehler.acolyte.feature.library.LibraryPresenter
import ch.orellbuehler.acolyte.feature.library.LibraryRenamePresenter
import ch.orellbuehler.acolyte.feature.library.LibrarySort
import ch.orellbuehler.acolyte.feature.library.LibraryStatsPresenter
import ch.orellbuehler.acolyte.feature.library.SavedFilter
import ch.orellbuehler.acolyte.feature.library.StatsCheckResult
import ch.orellbuehler.acolyte.feature.library.StatusFilter
import ch.orellbuehler.acolyte.feature.library.TagsMode
import ch.orellbuehler.acolyte.session.MemoryStore
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LibraryWaveTest {
    private val grid =
        """{"titles":[
            {"id":1,"kind":"movie","name":"Heat","year":1995,"keep_up_to_date":true,"ids":{"tmdb":"949"},
             "added_at":"2026-01-01T00:00:00Z","slots":[{"id":5,"state":"better_wanted"}],"copy":{"file_id":11,"version_id":21,"codec":"h264"}},
            {"id":2,"kind":"movie","name":"Alien","year":1979,"keep_up_to_date":true,"ids":{"tmdb":"348"},
             "added_at":"2026-02-01T00:00:00Z","slots":[{"id":6,"state":"in_library"}]},
            {"id":3,"kind":"movie","name":"The Thing","year":1982,"keep_up_to_date":false,"slots":[{"id":7,"state":"better_wanted"}]},
            {"id":4,"kind":"show","name":"Dark","keep_up_to_date":true,"slots":[]}
        ]}"""

    private fun FakeServer.library() {
        json("GET", "/api/v1/titles", grid)
        json("GET", "/api/v1/my/watched", """{"enabled":false}""")
        json("GET", "/api/v1/collections", """{"collections":[]}""")
        json("GET", "/api/v1/holding", """{"count":0}""")
        json("GET", "/api/v1/subtitles/missing", """{"missing":[],"total":0,"titles":[]}""")
    }

    private fun presenter(
        server: FakeServer,
        kind: LibraryKind? = LibraryKind.MOVIE,
        store: MemoryStore = MemoryStore(),
    ) = LibraryPresenter(server.api(), { libraryAccount() }, LibraryPrefs(store), kind)

    @Test
    fun retagAddsRemovesAndReplaces() {
        assertEquals(listOf("a", "b"), LibraryLogic.retag(listOf("a"), listOf(" B "), TagsMode.ADD))
        assertEquals(listOf("a"), LibraryLogic.retag(listOf("a"), listOf("a", "a"), TagsMode.ADD))
        assertEquals(listOf("a"), LibraryLogic.retag(listOf("a", "b"), listOf("b", "c"), TagsMode.REMOVE))
        assertEquals(listOf("x"), LibraryLogic.retag(listOf("a", "b"), listOf("x"), TagsMode.REPLACE))
        assertTrue(LibraryLogic.retag(listOf("a"), emptyList(), TagsMode.REPLACE).isEmpty())
        assertEquals(20, LibraryLogic.retag(List(20) { "t$it" }, listOf("more"), TagsMode.ADD).size)
        assertTrue(LibraryLogic.sameTags(listOf("a", "b"), listOf("b", "a")))
        assertFalse(LibraryLogic.sameTags(listOf("a"), listOf("a", "b")))
    }

    @Test
    fun bulkTagsSaveOnlyTheTitlesThatChange() =
        runTest {
            val server = FakeServer()
            server.library()
            server.json("GET", "/api/v1/titles/1", """{"id":1,"kind":"movie","name":"Heat","tags":["kids"]}""")
            server.json("GET", "/api/v1/titles/2", """{"id":2,"kind":"movie","name":"Alien","tags":["kids","new"]}""")
            server.json("GET", "/api/v1/titles/3", """{"id":3,"kind":"movie","name":"The Thing"}""", 500)
            server.json("PUT", "/api/v1/titles/1", """{"title":{"id":1}}""")
            server.json("PUT", "/api/v1/titles/2", """{"title":{"id":2}}""")
            val presenter = presenter(server)
            presenter.load()
            presenter.startSelecting()
            presenter.selectAll()
            presenter.retagSelected(TagsMode.ADD, listOf("New"))
            assertEquals("""{"tags":["kids","new"]}""", server.request("PUT", "/api/v1/titles/1").body)
            assertTrue(server.requests.none { it.method == "PUT" && it.path == "/api/v1/titles/2" })
            val notice = presenter.state.value.notice!!
            assertEquals(LibraryNoticeKind.TAGS_CHANGED, notice.kind)
            assertEquals(2, notice.count)
            assertEquals(3, notice.total)
            assertTrue(presenter.state.value.selecting)
        }

    @Test
    fun replacingWithNoTagsTakesEveryTagOff() =
        runTest {
            val server = FakeServer()
            server.library()
            server.json("GET", "/api/v1/titles/1", """{"id":1,"kind":"movie","name":"Heat","tags":["kids"]}""")
            server.json("PUT", "/api/v1/titles/1", """{"title":{"id":1}}""")
            val presenter = presenter(server)
            presenter.load()
            presenter.startSelecting()
            presenter.toggle(1)
            presenter.retagSelected(TagsMode.REPLACE, emptyList())
            assertEquals("""{"tags":[]}""", server.request("PUT", "/api/v1/titles/1").body)
        }

    @Test
    fun searchAllBetterSendsTheKindAndCountsTheList() =
        runTest {
            val server = FakeServer()
            server.library()
            server.json("POST", "/api/v1/search/better", """{"job_ids":[3]}""", 202)
            val presenter = presenter(server)
            presenter.load()
            var state = presenter.state.value
            assertEquals(2, state.betterCount)
            assertFalse(state.canSearchAllBetter)
            presenter.setStatus(StatusFilter.BETTER.wire)
            state = presenter.state.value
            assertTrue(state.canSearchAllBetter)
            presenter.searchAllBetter()
            assertEquals("""{"kind":"movie"}""", server.request("POST", "/api/v1/search/better").body)
            val notice = presenter.state.value.notice!!
            assertEquals(LibraryNoticeKind.BETTER_SEARCHING, notice.kind)
            assertEquals(2, notice.count)
        }

    @Test
    fun theMusicListOpensOnArtistsAndOffersTheBetterSearch() =
        runTest {
            val server = FakeServer()
            server.json(
                "GET",
                "/api/v1/titles",
                """{"titles":[
                    {"id":8,"kind":"artist","name":"Portishead","keep_up_to_date":true,"artist":{"tracks":4,"in_library":4,"better_wanted":2}},
                    {"id":1,"kind":"movie","name":"Heat","slots":[]}
                ]}""",
            )
            server.json("GET", "/api/v1/my/watched", """{"enabled":false}""")
            server.json("GET", "/api/v1/collections", """{"collections":[]}""")
            server.json("GET", "/api/v1/holding", """{"count":0}""")
            server.json("GET", "/api/v1/subtitles/missing", """{"missing":[],"total":0,"titles":[]}""")
            server.json("POST", "/api/v1/search/better", """{"job_ids":[3]}""", 202)
            val presenter = presenter(server, LibraryKind.ARTIST)
            presenter.load()
            var state = presenter.state.value
            assertEquals(LibraryKind.ARTIST, state.kind)
            assertEquals(listOf(LibraryKind.ARTIST), state.kinds)
            assertEquals(listOf(8L), state.items.map { it.id })
            assertTrue(state.canSearchAllBetter)
            presenter.searchAllBetter()
            assertEquals("""{"kind":"artist"}""", server.request("POST", "/api/v1/search/better").body)
            state = presenter.state.value
            assertEquals(1, state.notice?.count)
        }

    @Test
    fun theSortIsKeptAndComesBackWithASavedFilter() =
        runTest {
            val server = FakeServer()
            server.library()
            val store = MemoryStore()
            val first = presenter(server, store = store)
            first.load()
            assertEquals(LibrarySort.ADDED, first.state.value.sort)
            assertFalse(first.state.value.canSaveFilter)
            first.setSort(LibrarySort.TITLE)
            assertTrue(first.state.value.canSaveFilter)
            first.saveFilter("By name")
            first.setSort(LibrarySort.YEAR)
            first.setStatus("better")

            val second = presenter(server, store = store)
            assertEquals(LibrarySort.YEAR, second.state.value.sort)
            assertTrue(second.state.value.descending)
            second.load()
            second.applySavedFilter("By name")
            val state = second.state.value
            assertEquals(LibrarySort.TITLE, state.sort)
            assertTrue(state.savedFilters.single().active)

            val third = presenter(server, store = store)
            assertEquals(LibrarySort.TITLE, third.state.value.sort)
        }

    @Test
    fun aSavedFilterWithoutASortLeavesTheSortAlone() =
        runTest {
            val server = FakeServer()
            server.library()
            val store = MemoryStore()
            val me = libraryAccount()
            LibraryPrefs(
                store,
            ).saveFilters(
                "${me.userId}@${me.serverName}",
                LibraryKind.MOVIE,
                listOf(SavedFilter("Old", LibraryFilter(status = StatusFilter.BETTER))),
            )
            val presenter = presenter(server, store = store)
            presenter.load()
            presenter.setSort(LibrarySort.TITLE)
            presenter.applySavedFilter("Old")
            assertEquals(LibrarySort.TITLE, presenter.state.value.sort)
            assertEquals(StatusFilter.BETTER, presenter.state.value.filter.status)
        }

    @Test
    fun renamingChosenTitlesPreviewsAndAppliesTheirIds() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/titles", """{"titles":[]}""")
            server.json(
                "POST",
                "/api/v1/rename/preview",
                """{"plan_hash":"abc","steps":[{"file_id":4,"title_id":1,"title_name":"Heat","from":"/m/Heat/a.mkv","to":"/m/Heat (1995)/a.mkv"}]}""",
            )
            server.json("POST", "/api/v1/rename", """{"job_id":9}""", 202)
            server.json("GET", "/api/v1/jobs/9", """{"ID":9,"State":"done","Progress":1,"Result":{"renamed":1}}""")
            val presenter = LibraryRenamePresenter(server.api(), { libraryAccount() }, listOf(1L, 2L))
            presenter.load()
            assertEquals("""{"title_ids":[1,2]}""", server.request("POST", "/api/v1/rename/preview").body)
            assertTrue(server.requests.none { it.method == "GET" && it.path == "/api/v1/rename" })
            assertEquals(1, presenter.state.value.changes.size)
            presenter.rename()
            assertEquals("""{"plan_hash":"abc","title_ids":[1,2]}""", server.request("POST", "/api/v1/rename").body)
            assertEquals(
                LibraryNoticeKind.RENAMED,
                presenter.state.value.notice
                    ?.kind,
            )
        }

    @Test
    fun theWholeLibraryRenameStillUsesTheOldPreview() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/titles", """{"titles":[]}""")
            server.json("GET", "/api/v1/rename", """{"plan_hash":"abc","steps":[]}""")
            val presenter = LibraryRenamePresenter(server.api(), { libraryAccount() })
            presenter.load()
            assertTrue(presenter.state.value.isEmpty)
            assertNull(server.requests.firstOrNull { it.path == "/api/v1/rename/preview" })
        }

    @Test
    fun statsListTheFilesBehindABucketAndCheckThem() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/library/stats/watched", """{"enabled":false,"people":[]}""")
            var page = 0
            server.on("GET", "/api/v1/library/stats") { request ->
                val after = request.url.parameters["after"]
                when {
                    request.url.parameters["bucket"] == null ->
                        respondJson(
                            """{"kinds":[{"kind":"movies","titles":2,"files":60,"bytes":10,"facts":{"hdr":[{"value":"sdr","files":60,"bytes":10}]}}]}""",
                        )
                    after == null -> {
                        page++
                        respondJson(
                            """{"files":[${(1..50).joinToString(
                                ",",
                            ) { """{"id":$it,"title_id":7,"title":"Heat","path":"/m/$it.mkv","size":5}""" }}],"next":50}""",
                        )
                    }
                    else -> {
                        page++
                        respondJson(
                            """{"files":[${(51..60).joinToString(
                                ",",
                            ) { """{"id":$it,"title_id":8,"title":"Alien","path":"/m/$it.mkv","size":6}""" }}]}""",
                        )
                    }
                }
            }
            server.on("POST", "/api/v1/library/stats/check") { request ->
                val ids = Regex("\\d+").findAll((request.body as io.ktor.http.content.TextContent).text).map { it.value.toLong() }.toList()
                respondJson(
                    """{"files":[${ids.joinToString(",") { id ->
                        val result = if (id % 2 == 0L) "read" else "failed"
                        """{"id":$id,"title":"T$id","path":"/m/$id.mkv","result":"$result","facts":["1080p"],"reason":"${if (result == "failed") "bad" else ""}"}"""
                    }}]}""",
                )
            }
            val presenter = LibraryStatsPresenter(server.api()) { libraryAccount() }
            presenter.load()
            presenter.openFiles("movies", "hdr", "sdr", 60)
            var files = presenter.state.value.files!!
            assertEquals(50, files.rows.size)
            assertTrue(files.hasMore)
            val first = server.requests.last { it.path == "/api/v1/library/stats" && it.query.contains("bucket") }
            assertTrue(first.query.contains("kind=movies"))
            assertTrue(first.query.contains("fact=hdr"))
            assertTrue(first.query.contains("bucket=sdr"))
            assertFalse(first.query.contains("after"))
            presenter.loadMoreFiles()
            files = presenter.state.value.files!!
            assertEquals(60, files.rows.size)
            assertFalse(files.hasMore)
            assertTrue(
                server.requests
                    .last { it.path == "/api/v1/library/stats" }
                    .query
                    .contains("after=50"),
            )

            presenter.checkFiles()
            files = presenter.state.value.files!!
            assertFalse(files.checking)
            assertEquals(60, files.checked.size)
            assertEquals(6, server.requests.count { it.path == "/api/v1/library/stats/check" })
            assertEquals(listOf(StatsCheckResult.FAILED, StatsCheckResult.READ), files.groups.map { it.result })
            assertEquals(
                "1080p · bad",
                files.groups
                    .first()
                    .files
                    .first()
                    .details,
            )
            assertTrue(page >= 2)
            presenter.closeFiles()
            assertNull(presenter.state.value.files)
        }

    @Test
    fun statsNameTheFactThatHoldsTheUncheckedFiles() =
        runTest {
            val server = FakeServer()
            server.json(
                "GET",
                "/api/v1/library/stats",
                """{"kinds":[{"kind":"music","titles":1,"files":4,"bytes":9,"facts":{"container":[{"value":"flac","files":3,"bytes":8},
                    {"value":"unchecked","files":1,"bytes":1}]}}]}""",
            )
            server.json("GET", "/api/v1/library/stats/watched", """{"enabled":false,"people":[]}""")
            val presenter = LibraryStatsPresenter(server.api()) { libraryAccount() }
            presenter.load()
            val kind = presenter.state.value.current!!
            assertEquals("container", kind.uncheckedFact)
            assertEquals(1, kind.unchecked)
        }
}
