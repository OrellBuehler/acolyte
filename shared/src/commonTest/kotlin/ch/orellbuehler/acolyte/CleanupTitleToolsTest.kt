package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.api.model.GridSlot
import ch.orellbuehler.acolyte.api.model.GridTitle
import ch.orellbuehler.acolyte.api.model.OwnedFile
import ch.orellbuehler.acolyte.api.model.OwnedSlot
import ch.orellbuehler.acolyte.api.model.OwnedTitle
import ch.orellbuehler.acolyte.api.model.OwnedVersion
import ch.orellbuehler.acolyte.api.model.SlotFile
import ch.orellbuehler.acolyte.feature.Phase
import ch.orellbuehler.acolyte.feature.library.LibraryDeletedPresenter
import ch.orellbuehler.acolyte.feature.library.LibraryLogic
import ch.orellbuehler.acolyte.feature.library.LibraryNoticeKind
import ch.orellbuehler.acolyte.feature.library.StatusFilter
import ch.orellbuehler.acolyte.feature.title.FeedbackKind
import ch.orellbuehler.acolyte.feature.title.RelinkPresenter
import ch.orellbuehler.acolyte.feature.title.RemovePresenter
import ch.orellbuehler.acolyte.feature.title.TitleLogic
import ch.orellbuehler.acolyte.feature.title.TitleState
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CleanupTitleToolsTest {
    private fun file(
        id: Long,
        state: String = "present",
    ) = OwnedFile(id = id, relativePath = "Heat/Heat.mkv", state = state)

    private fun owned(
        vararg slots: Pair<Long, OwnedFile?>,
        mainId: Long = 1,
    ) = OwnedTitle(
        id = 7,
        kind = "movie",
        name = "Heat",
        versions =
            slots.map { (versionId, _) ->
                OwnedVersion(id = versionId, label = if (versionId == mainId) "Main" else "4K $versionId", main = versionId == mainId)
            },
        slots = slots.mapIndexed { i, (versionId, file) -> OwnedSlot(id = 10L + i, versionId = versionId, file = file) },
    )

    private fun state(owned: OwnedTitle) = TitleState(kind = "movie", tmdb = "1", libraryId = 7, owned = owned)

    @Test
    fun aMainCopyWhoseFileIsGoneCanBeRemovedWhenAnotherVersionExists() {
        val cards = state(owned(1L to file(1, "missing"), 2L to file(2))).slotCards
        val main = cards.first { it.main }
        assertTrue(main.fileMissing)
        assertTrue(main.relinkable)
        assertTrue(main.removable)
        assertEquals("4K 2", main.nextMain)
        val other = cards.first { !it.main }
        assertFalse(other.fileMissing)
        assertFalse(other.relinkable)
        assertTrue(other.removable)
        assertEquals("", other.nextMain)
    }

    @Test
    fun aLoneMainCopyCannotBeRemovedAndAPresentFileIsNotRelinked() {
        val gone = state(owned(1L to file(1, "missing"))).slotCards.single()
        assertFalse(gone.removable)
        assertTrue(gone.relinkable)
        val here = state(owned(1L to file(1), 2L to file(2))).slotCards.first { it.main }
        assertFalse(here.removable)
        assertFalse(here.relinkable)
    }

    @Test
    fun aCopyWithNoFileOffersRelinkToo() {
        val card = state(owned(1L to null, 2L to file(2))).slotCards.first { it.main }
        assertTrue(card.relinkable)
        assertFalse(card.fileMissing)
        assertFalse(card.removable)
    }

    @Test
    fun theNextMainIsTheOldestVersionWithAFileElseTheOldest() {
        val title = owned(1L to file(1, "missing"), 3L to file(3, "missing"), 2L to null, 4L to file(4))
        assertEquals("4K 4", TitleLogic.nextMain(title, 1))
        val none = owned(1L to file(1, "missing"), 3L to null, 2L to null)
        assertEquals("4K 2", TitleLogic.nextMain(none, 1))
        assertEquals("", TitleLogic.nextMain(owned(1L to file(1)), 1))
    }

    @Test
    fun theFileMissingFilterReadsMovieSlotsAndNeverMatchesShows() {
        val gone = GridTitle(kind = "movie", slots = listOf(GridSlot(state = "in_library", file = SlotFile(state = "missing"))))
        val here = GridTitle(kind = "movie", slots = listOf(GridSlot(state = "in_library", file = SlotFile(state = "present"))))
        assertTrue(LibraryLogic.matches(gone, StatusFilter.FILE_MISSING))
        assertFalse(LibraryLogic.matches(here, StatusFilter.FILE_MISSING))
        assertFalse(LibraryLogic.matches(GridTitle(kind = "show"), StatusFilter.FILE_MISSING))
        assertEquals("file_missing", StatusFilter.FILE_MISSING.wire)
    }

    @Test
    fun relinkListsTheFoundFoldersAndPicksTheBestOne() =
        runTest {
            val server = FakeServer()
            server.json(
                "GET",
                "/api/v1/titles/7/versions/3/relink",
                """{"folders":[{"folder":"Heat (1995)","found":2},{"folder":"Heat","found":0}],"missing":2}""",
            )
            server.json("POST", "/api/v1/titles/7/versions/3/relink", """{"folders":1,"unreachable":0,"missing":0,"back":2,"found":2}""")
            var done = 0
            val p = RelinkPresenter(server.api(), 7, 3, "Main", "/movies/Heat (1994)/") { done++ }
            assertEquals("Heat (1994)", p.state.value.folderName)
            p.load()
            val s = p.state.value
            assertEquals("Heat (1995)", s.folder)
            assertEquals(2, s.missing)
            assertEquals(2, s.found.size)
            assertTrue(s.canSave)
            p.setFolder("  Heat 1995 ")
            p.save()
            assertEquals("""{"folder":"Heat 1995"}""", server.request("POST", "/api/v1/titles/7/versions/3/relink").body)
            assertTrue(p.state.value.done)
            assertEquals(1, done)
        }

    @Test
    fun relinkOnAnOldServerStillTakesATypedNameAndShowsTheRefusal() =
        runTest {
            val server = FakeServer()
            server.json("POST", "/api/v1/titles/7/versions/3/relink", """{"error":"that folder is not in the library folder"}""", 400)
            val p = RelinkPresenter(server.api(), 7, 3, "Main", "") { }
            p.load()
            assertEquals("", p.state.value.folder)
            assertFalse(p.state.value.canSave)
            p.setFolder("Heat")
            p.save()
            assertFalse(p.state.value.done)
            assertEquals(
                "that folder is not in the library folder",
                p.state.value.error
                    ?.message,
            )
        }

    @Test
    fun deleteNowIsForTheOwnerAndDeletesThePickedFiles() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/titles", """{"titles":[]}""")
            server.json(
                "GET",
                "/api/v1/holding",
                """{"files":[{"id":1,"path":"Heat/Heat.mkv","title_id":5,"title":"Heat"},{"id":2,"path":"Heat/old.mkv","title_id":5}]}""",
            )
            server.json("GET", "/api/v1/settings/files", """{"holding_days":7}""")
            server.json(
                "POST",
                "/api/v1/holding/delete",
                """{"results":[{"id":1,"result":"deleted"},{"id":2,"result":"not in a holding folder"}]}""",
            )
            val p = LibraryDeletedPresenter(server.api(), { libraryAccount() }, 0)
            p.load()
            assertTrue(p.state.value.canDeleteNow)
            p.toggle(1)
            p.toggle(2)
            p.deleteNow()
            assertEquals("""{"ids":[1,2]}""", server.request("POST", "/api/v1/holding/delete").body)
            assertEquals(
                LibraryNoticeKind.DELETED_NOW,
                p.state.value.notice
                    ?.kind,
            )
            assertEquals(
                1,
                p.state.value.notice
                    ?.count,
            )
            assertEquals(0, p.state.value.selectedCount)
        }

    @Test
    fun deleteNowReportsAFileThatCouldNotGo() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/titles", """{"titles":[]}""")
            server.json("GET", "/api/v1/holding", """{"files":[{"id":1,"path":"Heat/Heat.mkv","title_id":5,"title":"Heat"}]}""")
            server.json("GET", "/api/v1/settings/files", """{"holding_days":7}""")
            server.json("POST", "/api/v1/holding/delete", """{"results":[{"id":1,"result":"permission denied"}]}""")
            val p = LibraryDeletedPresenter(server.api(), { libraryAccount() }, 0)
            p.load()
            p.toggle(1)
            p.deleteNow()
            val notice = p.state.value.notice!!
            assertEquals(LibraryNoticeKind.DELETE_FAILED, notice.kind)
            assertEquals("Heat.mkv", notice.name)
            assertEquals("permission denied", notice.error?.message)
        }

    @Test
    fun deleteNowIsHiddenFromAdminsAndWhenHandsOff() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/titles", """{"titles":[]}""")
            server.json("GET", "/api/v1/holding", """{"files":[{"id":1,"path":"a.mkv","title_id":5}]}""")
            server.json("GET", "/api/v1/settings/files", """{"holding_days":7}""")
            val admin = LibraryDeletedPresenter(server.api(), { libraryAccount(role = "admin") }, 0)
            admin.load()
            assertFalse(admin.state.value.canDeleteNow)
            admin.toggle(1)
            admin.deleteNow()
            assertEquals(0, server.requests.count { it.method == "POST" })
            val hands = LibraryDeletedPresenter(server.api(), { libraryAccount(handsOff = true) }, 0)
            hands.load()
            assertFalse(hands.state.value.canDeleteNow)
            assertEquals(Phase.READY, hands.state.value.status.phase)
        }

    private fun removeServer(
        atOnce: Boolean,
        deleted: Boolean,
    ): FakeServer {
        val server = FakeServer()
        server.on("POST", "/api/v1/titles/7/delete") { request ->
            val applied = (request.body as io.ktor.http.content.TextContent).text.contains("\"apply\":true")
            respondJson(
                """{"name":"Heat","scope":"title","applied":$applied,"held":[{"file_id":5,"path":"a.mkv","deleted":$deleted}],
                   "kept":[],"holding_days":7,"delete_at_once":$atOnce}""",
            )
        }
        return server
    }

    @Test
    fun deletingAtOnceHasNoUndoAndSaysItIsForGood() =
        runTest {
            val remove = RemovePresenter(removeServer(atOnce = true, deleted = true).api(), 7, "Heat", false, -1, emptyList(), false) { }
            remove.setDeleteFiles(true)
            assertTrue(remove.state.value.forGood)
            remove.apply()
            val s = remove.state.value
            assertTrue(s.done)
            assertTrue(s.heldIds.isEmpty())
            assertEquals(FeedbackKind.DELETED_FOR_GOOD, s.feedback?.kind)
        }

    @Test
    fun aFileThatCouldNotBeDroppedStillWaitsInRecentlyDeletedWithUndo() =
        runTest {
            val remove = RemovePresenter(removeServer(atOnce = false, deleted = false).api(), 7, "Heat", false, -1, emptyList(), false) { }
            remove.setDeleteFiles(true)
            assertFalse(remove.state.value.forGood)
            remove.apply()
            val s = remove.state.value
            assertEquals(listOf(5L), s.heldIds)
            assertEquals(FeedbackKind.DELETED, s.feedback?.kind)
            assertEquals(7, s.feedback?.count)
        }

    @Test
    fun anOldServerAnswersWithoutTheAtOnceFields() =
        runTest {
            val server = FakeServer()
            server.json(
                "POST",
                "/api/v1/titles/7/delete",
                """{"name":"Heat","applied":true,"held":[{"file_id":5,"path":"a.mkv"}],"holding_days":3}""",
            )
            val remove = RemovePresenter(server.api(), 7, "Heat", false, -1, emptyList(), false) { }
            remove.load()
            assertFalse(remove.state.value.forGood)
            remove.apply()
            assertEquals(listOf(5L), remove.state.value.heldIds)
            assertEquals(
                3,
                remove.state.value.feedback
                    ?.count,
            )
            assertNull(remove.state.value.planError)
        }
}
