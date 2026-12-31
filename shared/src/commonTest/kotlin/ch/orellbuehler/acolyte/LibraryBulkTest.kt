package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.api.ApiErrorCode
import ch.orellbuehler.acolyte.feature.Phase
import ch.orellbuehler.acolyte.feature.library.ActiveFilter
import ch.orellbuehler.acolyte.feature.library.DiskNoticeKind
import ch.orellbuehler.acolyte.feature.library.KeptFilter
import ch.orellbuehler.acolyte.feature.library.LibraryDiskCheckPresenter
import ch.orellbuehler.acolyte.feature.library.LibraryKind
import ch.orellbuehler.acolyte.feature.library.LibraryNoticeKind
import ch.orellbuehler.acolyte.feature.library.LibraryPrefs
import ch.orellbuehler.acolyte.feature.library.LibraryPresenter
import ch.orellbuehler.acolyte.feature.library.MissingMode
import ch.orellbuehler.acolyte.session.Account
import ch.orellbuehler.acolyte.session.MemoryStore
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LibraryBulkTest {
    private val grid =
        """{"titles":[
            {"id":1,"kind":"movie","name":"Heat","year":1995,"keep_up_to_date":true,"extra_copies":1,
             "slots":[{"id":5,"version_id":21,"state":"in_library","file":{"ID":11,"State":"present","Quality":{"resolution":1080}}}],
             "versions":[{"id":21,"label":"Main","main":true,"library_folder_id":1}]},
            {"id":2,"kind":"movie","name":"Alien","year":1979,"keep_up_to_date":true,
             "slots":[{"id":6,"version_id":22,"state":"in_library","file":{"ID":12,"State":"present","Quality":{"resolution":2160}}},
                      {"id":7,"version_id":23,"state":"in_library","file":{"ID":13,"State":"present","Quality":{"resolution":1080}}}],
             "versions":[{"id":22,"label":"Main","main":true,"library_folder_id":1},{"id":23,"label":"1080","main":false,"library_folder_id":2}]},
            {"id":3,"kind":"movie","name":"The Thing","year":1982,"keep_up_to_date":false,
             "slots":[{"id":8,"version_id":24,"state":"wanted"}],
             "versions":[{"id":24,"label":"Main","main":true,"library_folder_id":2}]},
            {"id":4,"kind":"show","name":"Dark","keep_up_to_date":true,"resolutions":[720,1080],"slots":[],
             "show":{"status":"ended","episodes":26,"missing":0,"in_library":26,"seasons":[{"number":1,"keep_up_to_date":true,"aired":26}]}}
        ]}"""

    private val folders =
        """{"library_folders":[
            {"id":1,"path":"/movies","kind":"movie","label":"Movies"},
            {"id":2,"path":"/movies4k","kind":"movie","label":"4K"},
            {"id":3,"path":"/shows","kind":"show","label":"Shows"}]}"""

    private fun FakeServer.library() {
        json("GET", "/api/v1/titles", grid)
        json("GET", "/api/v1/library-folders", folders)
        json(
            "GET",
            "/api/v1/collections",
            """{"collections":[{"id":9,"name":"Alien Collection","source_id":"tmdb:8091","title_ids":[2]}]}""",
        )
    }

    private fun presenter(
        server: FakeServer,
        account: Account = libraryAccount(),
    ) = LibraryPresenter(server.api(), { account }, LibraryPrefs(MemoryStore()), LibraryKind.MOVIE)

    @Test
    fun folderFilterNarrowsTitlesAndCountsPerFolder() =
        runTest {
            val server = FakeServer()
            server.library()
            val presenter = presenter(server)
            presenter.load()
            var state = presenter.state.value
            assertEquals(setOf("Movies" to 2, "4K" to 2), state.folderOptions.map { it.label to it.count }.toSet())
            presenter.setFolder(2)
            state = presenter.state.value
            assertEquals(listOf(2L, 3L), state.items.map { it.id }.sorted())
            assertEquals(listOf(ActiveFilter.FOLDER), state.chips.map { it.filter })
            assertEquals("4K", state.chips.single().label)
            presenter.setStatus("have")
            assertEquals(
                listOf(2L),
                presenter.state.value.items
                    .map { it.id },
            )
            presenter.setFolder(2)
            presenter.setStatus("all")
            assertEquals(3, presenter.state.value.items.size)
        }

    @Test
    fun folderOptionsOnlyForManagersWithSeveralFolders() =
        runTest {
            val server = FakeServer()
            server.library()
            val plain = presenter(server, libraryAccount(role = "member", perms = listOf("ask")))
            plain.load()
            assertTrue(
                plain.state.value.folderOptions
                    .isEmpty(),
            )
            val shows = presenter(server)
            shows.load()
            shows.setKind(LibraryKind.SHOW)
            assertTrue(
                shows.state.value.folderOptions
                    .isEmpty(),
            )
        }

    @Test
    fun resolutionAndMoreThanOneCopyFilters() =
        runTest {
            val server = FakeServer()
            server.library()
            val presenter = presenter(server)
            presenter.load()
            var state = presenter.state.value
            assertEquals(listOf("4K", "1080p"), state.resolutionOptions.map { it.label })
            assertEquals(listOf(1, 2), state.resolutionOptions.map { it.count })
            assertEquals(2, state.copiesOption?.count)
            presenter.setResolution(2160)
            assertEquals(
                listOf(2L),
                presenter.state.value.items
                    .map { it.id },
            )
            presenter.setResolution(2160)
            presenter.toggleCopies()
            state = presenter.state.value
            assertEquals(listOf(1L, 2L), state.items.map { it.id }.sorted())
            assertEquals(listOf(ActiveFilter.COPIES), state.chips.map { it.filter })
            presenter.removeChip(ActiveFilter.COPIES)
            presenter.setKind(LibraryKind.SHOW)
            assertEquals(
                listOf("1080p", "720p"),
                presenter.state.value.resolutionOptions
                    .map { it.label },
            )
        }

    @Test
    fun addedForLaterIsKeptLater() =
        runTest {
            val server = FakeServer()
            server.library()
            val presenter = presenter(server)
            presenter.load()
            assertEquals(
                1,
                presenter.state.value.keptOptions
                    .first { it.id == "later" }
                    .count,
            )
            presenter.toggleKept("later")
            val state = presenter.state.value
            assertEquals(KeptFilter.LATER, state.filter.kept)
            assertEquals(listOf(3L), state.items.map { it.id })
            assertEquals("later", state.chips.single().id)
        }

    @Test
    fun removingSeveralShowsThePlanThenApplies() =
        runTest {
            val server = FakeServer()
            server.library()
            val plan =
                """{"plans":[{"title_id":1,"name":"Heat"},{"title_id":2,"name":"Alien"}],"files":3,"subtitles":1,"bytes":3000,
                    "kept":{"found":2,"kept":5,"missing":1},"protected":["Alien"],"active_downloads":1,"holding_days":7,
                    "delete_at_once":false,"hands_off":false,"applied":0,"failed":[]}"""
            server.json("POST", "/api/v1/titles/delete", plan)
            val presenter = presenter(server)
            presenter.load()
            presenter.startSelecting()
            presenter.selectAll()
            presenter.reviewRemove()
            var review = assertNotNull(presenter.state.value.removeReview)
            assertEquals(3, review.titles)
            assertEquals(1, review.toGo)
            assertEquals(listOf("found" to 2, "missing" to 1), review.kept.map { it.reason to it.count })
            assertEquals(3, review.keptTotal)
            assertEquals(listOf("Alien"), review.protectedNames)
            assertTrue(review.canConfirm)
            var body = server.request("POST", "/api/v1/titles/delete").body.orEmpty()
            assertTrue(body.contains("\"apply\":false"))
            assertTrue(body.contains("\"delete_files\":false"))
            presenter.setRemoveFiles(true)
            presenter.setRemoveNeverAdd(true)
            review = assertNotNull(presenter.state.value.removeReview)
            assertTrue(review.filesShown)
            assertTrue(
                server
                    .request("POST", "/api/v1/titles/delete")
                    .body
                    .orEmpty()
                    .contains("\"delete_files\":true"),
            )
            server.json("POST", "/api/v1/titles/delete", plan.replace("\"applied\":0", "\"applied\":1"))
            presenter.applyRemove()
            body = server.request("POST", "/api/v1/titles/delete").body.orEmpty()
            assertTrue(body.contains("\"apply\":true"))
            assertTrue(body.contains("\"never_add\":true"))
            val state = presenter.state.value
            assertNull(state.removeReview)
            assertFalse(state.selecting)
            assertEquals(LibraryNoticeKind.REMOVED, state.notice?.kind)
            assertEquals(1, state.notice?.count)
        }

    @Test
    fun handsOffNeverSendsDeleteFiles() =
        runTest {
            val server = FakeServer()
            server.library()
            server.json("POST", "/api/v1/titles/delete", """{"plans":[{"title_id":1,"name":"Heat"}],"hands_off":true}""")
            val presenter = presenter(server, libraryAccount(handsOff = true))
            presenter.load()
            presenter.startSelecting()
            presenter.toggle(1)
            presenter.reviewRemove()
            presenter.setRemoveFiles(true)
            assertTrue(
                server
                    .request("POST", "/api/v1/titles/delete")
                    .body
                    .orEmpty()
                    .contains("\"delete_files\":false"),
            )
            assertFalse(presenter.state.value.canRelink)
        }

    @Test
    fun aRefusedPlanShowsTheError() =
        runTest {
            val server = FakeServer()
            server.library()
            server.json("POST", "/api/v1/titles/delete", """{"error":"send 1 to 1000 ids"}""", 400)
            val presenter = presenter(server)
            presenter.load()
            presenter.startSelecting()
            presenter.toggle(1)
            presenter.reviewRemove()
            val review = assertNotNull(presenter.state.value.removeReview)
            assertNotNull(review.error)
            assertFalse(review.canConfirm)
            presenter.cancelRemove()
            assertNull(presenter.state.value.removeReview)
        }

    @Test
    fun relinkTicksOnlyTheSureOnesAndSendsTheChosenFolder() =
        runTest {
            val server = FakeServer()
            server.library()
            server.json(
                "POST",
                "/api/v1/titles/relink/suggest",
                """{"copies":[
                    {"title_id":1,"name":"Heat","kind":"movie","version_id":21,"label":"Main","folder":"Heat (1995)","missing":1,
                     "folders":[{"folder":"Heat 1995","found":1}],"pick":"Heat 1995"},
                    {"title_id":2,"name":"Alien","kind":"movie","version_id":22,"label":"4K","folder":"Alien","missing":2,
                     "folders":[{"folder":"Alien A","found":2},{"folder":"Alien B","found":2}],"pick":"","why":"several"}],"fine":1}""",
            )
            server.json(
                "POST",
                "/api/v1/titles/relink",
                """{"results":[{"title_id":1,"version_id":21,"folder":"Heat 1995","name":"Heat","found":1},
                    {"title_id":2,"version_id":22,"folder":"Alien B","name":"Alien","found":0,"error":"nope"}]}""",
            )
            val presenter = presenter(server)
            presenter.load()
            presenter.startSelecting()
            presenter.selectAll()
            presenter.reviewRelink()
            var review = assertNotNull(presenter.state.value.relinkReview)
            assertEquals(1, review.fine)
            assertEquals(listOf(true, false), review.rows.map { it.ticked })
            assertEquals(listOf("", "4K"), review.rows.map { it.label })
            assertEquals(1, review.linkCount)
            presenter.toggleRelink("2:22")
            assertEquals(
                1,
                presenter.state.value.relinkReview
                    ?.linkCount,
            )
            presenter.chooseRelink("2:22", "Alien B")
            review = assertNotNull(presenter.state.value.relinkReview)
            assertEquals(2, review.linkCount)
            presenter.chooseRelink("2:22", "")
            assertEquals(
                1,
                presenter.state.value.relinkReview
                    ?.linkCount,
            )
            presenter.chooseRelink("2:22", "Alien B")
            presenter.applyRelink()
            val body = server.request("POST", "/api/v1/titles/relink").body.orEmpty()
            assertTrue(body.contains("\"folder\":\"Alien B\""))
            assertTrue(body.contains("\"version_id\":21"))
            val state = presenter.state.value
            assertNull(state.relinkReview)
            assertEquals(LibraryNoticeKind.RELINKED, state.notice?.kind)
            assertEquals(1, state.notice?.count)
            assertTrue(state.notice?.partly == true)
        }

    @Test
    fun relinkWithNothingMissingSaysSo() =
        runTest {
            val server = FakeServer()
            server.library()
            server.json("POST", "/api/v1/titles/relink/suggest", """{"copies":[],"fine":2}""")
            val presenter = presenter(server)
            presenter.load()
            presenter.startSelecting()
            presenter.toggle(1)
            presenter.reviewRelink()
            val review = assertNotNull(presenter.state.value.relinkReview)
            assertTrue(review.isEmpty)
            assertEquals(2, review.fine)
        }

    @Test
    fun groupsShowMissingMoviesAndKeepComplete() =
        runTest {
            val server = FakeServer()
            server.library()
            server.json(
                "GET",
                "/api/v1/collections/missing",
                """{"collections":[{"tmdb_id":"8091","coming":1,"parts":[
                    {"tmdb_id":"679","kind":"movie","name":"Aliens","year":1986,"poster":"/p.jpg","in_library":false},
                    {"tmdb_id":"8077","kind":"movie","name":"Alien 3","year":1992,"in_library":false,"ask":{"id":4,"state":"asked"}}]}]}""",
            )
            server.json("PUT", "/api/v1/collections/9/keep", """{"id":9,"keep_complete":true}""")
            val presenter = presenter(server)
            presenter.load()
            assertTrue(presenter.state.value.canGroup)
            presenter.setGrouped(true)
            presenter.setMissingMode(MissingMode.ON)
            assertEquals("ids=8091", server.request("GET", "/api/v1/collections/missing").query)
            var group =
                presenter.state.value.groups
                    .single { it.id == 9L }
            assertEquals(listOf("Aliens", "Alien 3"), group.missing.map { it.name })
            assertEquals(1, group.coming)
            assertTrue(group.lookedUp)
            assertEquals(2, group.addable)
            assertTrue(group.canKeep)
            assertEquals(1, group.items.size)
            presenter.setKeepComplete(9, true)
            group =
                presenter.state.value.groups
                    .single { it.id == 9L }
            assertTrue(group.keepComplete)
            assertEquals("""{"keep_complete":true}""", server.request("PUT", "/api/v1/collections/9/keep").body)
            assertEquals(
                LibraryNoticeKind.COMPLETE_ON,
                presenter.state.value.notice
                    ?.kind,
            )
            presenter.setMissingMode(MissingMode.ONLY)
            group =
                presenter.state.value.groups
                    .single { it.id == 9L }
            assertTrue(group.items.isEmpty())
            assertNotNull(presenter.addMissing(9))
            presenter.setGrouped(false)
            assertEquals(MissingMode.OFF, presenter.state.value.missingMode)
        }

    @Test
    fun peopleWhoAskGetOnlyWhatTheyMayAsk() =
        runTest {
            val server = FakeServer()
            server.library()
            server.json(
                "GET",
                "/api/v1/collections/missing",
                """{"collections":[{"tmdb_id":"8091","parts":[
                    {"tmdb_id":"679","kind":"movie","name":"Aliens","year":1986},
                    {"tmdb_id":"8077","kind":"movie","name":"Alien 3","year":1992,"ask":{"id":4,"state":"asked"}}]}]}""",
            )
            val presenter = presenter(server, libraryAccount(role = "member", perms = listOf("ask")))
            presenter.load()
            presenter.setGrouped(true)
            presenter.setMissingMode(MissingMode.ON)
            val group =
                presenter.state.value.groups
                    .single { it.id == 9L }
            assertEquals(1, group.addable)
            assertFalse(group.canKeep)
        }

    @Test
    fun diskCheckReportsFixesAndRereads() =
        runTest {
            val server = FakeServer()
            val report =
                """{"folder_id":3,"empty":false,"mostly_gone":true,"checked":10,"unread":1,
                    "gone":[{"file_id":7,"title":"Heat","path":"Heat/heat.mkv"}],"back":[{"file_id":8,"title":"Alien","path":"Alien/a.mkv"}],
                    "titles":[{"id":5,"name":"Ghost","files":2},{"id":6,"name":"Void","files":1}],
                    "gone_total":3,"back_total":1,"titles_total":2,"no_files":4}"""
            server.json("GET", "/api/v1/library-folders/3/disk-check", report)
            server.json(
                "POST",
                "/api/v1/library-folders/3/disk-check",
                """{"missing":1,"present":0,"removed":1,"skipped":1,"not_removed":["Void"]}""",
            )
            val presenter = LibraryDiskCheckPresenter(server.api(), 3, "Movies")
            presenter.load()
            var state = presenter.state.value
            assertEquals(Phase.READY, state.status.phase)
            assertTrue(state.atRisk)
            assertEquals(2, state.goneMore)
            assertEquals(0, state.titlesMore)
            assertFalse(state.isClean)
            assertTrue(state.blocked)
            presenter.markMissing()
            assertTrue(server.requests.none { it.method == "POST" })
            presenter.confirmMounted(true)
            presenter.markMissing()
            assertEquals(
                """{"missing":[7],"present":[],"look_again":[],"remove":[],"mounted":true}""",
                server.request("POST", "/api/v1/library-folders/3/disk-check").body,
            )
            assertEquals(
                DiskNoticeKind.MARKED_MISSING,
                presenter.state.value.notice
                    ?.kind,
            )
            assertEquals(
                1,
                presenter.state.value.notice
                    ?.count,
            )
            presenter.toggleTitle(6)
            presenter.removePicked()
            assertEquals(
                """{"missing":[],"present":[],"look_again":[],"remove":[6],"mounted":true}""",
                server.request("POST", "/api/v1/library-folders/3/disk-check").body,
            )
            state = presenter.state.value
            assertEquals(DiskNoticeKind.REMOVED, state.notice?.kind)
            assertEquals(listOf("Void"), state.notice?.notRemoved)
            assertTrue(state.picked.isEmpty())
            presenter.markFound()
            assertEquals(
                """{"missing":[],"present":[8],"look_again":[],"remove":[],"mounted":false}""",
                server.request("POST", "/api/v1/library-folders/3/disk-check").body,
            )
        }

    @Test
    fun filesMarkedMissingEarlierAreLookedForAgain() =
        runTest {
            val server = FakeServer()
            server.json(
                "GET",
                "/api/v1/library-folders/3/disk-check",
                """{"folder_id":3,"checked":4,"still_missing":[{"file_id":9,"title":"Heat","path":"Heat/heat.mkv"}],
                    "still_missing_total":3,"still_left":2,"still_mostly_gone":true}""",
            )
            server.json("POST", "/api/v1/library-folders/3/disk-check", """{"look_again":1,"not_removed":[]}""")
            val presenter = LibraryDiskCheckPresenter(server.api(), 3, "Movies")
            presenter.load()
            val state = presenter.state.value
            assertFalse(state.isClean)
            assertFalse(state.blocked)
            assertTrue(state.asksMounted)
            assertEquals(2, state.stillMissingMore)
            presenter.lookAgain()
            assertTrue(server.requests.none { it.method == "POST" })
            presenter.confirmMounted(true)
            presenter.lookAgain()
            assertEquals(
                """{"missing":[],"present":[],"look_again":[9],"remove":[],"mounted":true}""",
                server.request("POST", "/api/v1/library-folders/3/disk-check").body,
            )
            val notice = presenter.state.value.notice!!
            assertEquals(DiskNoticeKind.LOOKING_AGAIN, notice.kind)
            assertEquals(1, notice.count)
        }

    @Test
    fun unreadableFolderIsNotACleanBill() =
        runTest {
            val server = FakeServer()
            server.json(
                "GET",
                "/api/v1/library-folders/3/disk-check",
                """{"folder_id":3,"reason":"the folder is not there or cannot be read"}""",
            )
            val presenter = LibraryDiskCheckPresenter(server.api(), 3, "Movies")
            presenter.load()
            assertTrue(presenter.state.value.unreadable)
            assertFalse(presenter.state.value.isClean)
        }

    @Test
    fun aFailedFixSaysSoAndKeepsTheReport() =
        runTest {
            val server = FakeServer()
            server.json(
                "GET",
                "/api/v1/library-folders/3/disk-check",
                """{"folder_id":3,"gone":[{"file_id":7,"title":"Heat","path":"h"}],"gone_total":1,"mostly_gone":true}""",
            )
            server.json("POST", "/api/v1/library-folders/3/disk-check", """{"error":"most files in this folder are gone at once"}""", 409)
            val presenter = LibraryDiskCheckPresenter(server.api(), 3, "Movies")
            presenter.load()
            presenter.confirmMounted(true)
            presenter.markMissing()
            val notice = assertNotNull(presenter.state.value.notice)
            assertEquals(DiskNoticeKind.FAILED, notice.kind)
            assertNotNull(notice.error)
            assertEquals(1, presenter.state.value.gone.size)
            assertEquals(ApiErrorCode.CONFLICT, notice.error?.code)
        }
}
