package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.feature.Phase
import ch.orellbuehler.acolyte.feature.settings.storage.SETTINGS_STORAGE_RANGES
import ch.orellbuehler.acolyte.feature.settings.storage.SettingsStorageGroupsPresenter
import ch.orellbuehler.acolyte.feature.settings.storage.SettingsStorageLimit
import ch.orellbuehler.acolyte.feature.settings.storage.SettingsStorageNoticeKind
import ch.orellbuehler.acolyte.feature.settings.storage.SettingsStoragePart
import ch.orellbuehler.acolyte.feature.settings.storage.SettingsStoragePlaceKind
import ch.orellbuehler.acolyte.feature.settings.storage.SettingsStoragePresenter
import ch.orellbuehler.acolyte.feature.settings.storage.SettingsStorageStrategy
import ch.orellbuehler.acolyte.session.Role
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val REPORT =
    """{"parts":[
        {"id":"metadata","bytes":3145728,"items":120,"clearable":true,"limit":512},
        {"id":"artwork","bytes":1048576000,"items":4000,"clearable":true,"limit":5},
        {"id":"history","bytes":2097152,"items":900,"clearable":true,"days_kept":30},
        {"id":"backups","bytes":0,"items":0,"clearable":false},
        {"id":"library","bytes":9000000,"items":20,"clearable":false},
        {"id":"brand_new","bytes":1000,"items":1,"clearable":false}],
        "total":1062000000,"disk_free":5000000000,"reclaimable":4194304,"artwork_gb":5,"artwork_gb_choices":[1,2,5,10,20],
        "metadata_mb":512,"metadata_mb_choices":[64,128,256],"history_routine_days":30,"history_other_days":0}"""

class SettingsStorageTest {
    private fun owner() = testAccount(Role.OWNER, emptyList())

    private fun admin() = testAccount(Role.ADMIN, listOf("settings", "manage_library"))

    @Test
    fun theReportBecomesRowsAndSlices() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/storage", REPORT)
            val presenter = SettingsStoragePresenter(server.api()) { owner() }
            presenter.load()
            val s = presenter.state.value
            assertEquals(Phase.READY, s.status.phase)
            assertTrue(s.allowed)
            assertEquals(1062000000, s.total)
            assertEquals(5000000000, s.diskFree)
            assertTrue(s.canShrink)
            assertEquals(
                listOf(
                    SettingsStoragePart.METADATA,
                    SettingsStoragePart.ARTWORK,
                    SettingsStoragePart.HISTORY,
                    SettingsStoragePart.BACKUPS,
                    SettingsStoragePart.LIBRARY,
                    SettingsStoragePart.OTHER,
                ),
                s.parts.map { it.part },
            )
            assertEquals(SettingsStoragePart.ARTWORK, s.slices.first().part)
            assertEquals(5, s.parts[1].limitValue)
            assertEquals(listOf(1, 2, 5, 10, 20), s.parts[1].limitChoices)
            assertEquals(SettingsStorageLimit.HISTORY_ROUTINE_DAYS, s.parts[2].limit)
            assertEquals(30, s.parts[2].limitValue)
            assertTrue(s.parts[2].limitChoices.contains(30))
            assertTrue(s.parts[0].canClear)
            assertFalse(s.parts[3].canClear)
            assertEquals("<1", s.parts[5].percent)
            assertEquals("99", s.parts[1].percent)
        }

    @Test
    fun aValueTheChoicesLackStaysSelectable() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/storage", REPORT.replace("\"metadata_mb\":512", "\"metadata_mb\":999"))
            val presenter = SettingsStoragePresenter(server.api()) { owner() }
            presenter.load()
            assertEquals(
                listOf(999, 64, 128, 256),
                presenter.state.value.parts[0]
                    .limitChoices,
            )
        }

    @Test
    fun onlyTheOwnerGetsTheStoragePage() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/storage", REPORT)
            val presenter = SettingsStoragePresenter(server.api()) { admin() }
            presenter.load()
            assertFalse(presenter.state.value.allowed)
            assertEquals(0, server.requests.size)
        }

    @Test
    fun aLimitIsSavedAndTheNewReportShown() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/storage", REPORT)
            server.json("PUT", "/api/v1/storage/limits", REPORT.replace("\"artwork_gb\":5", "\"artwork_gb\":10"))
            val presenter = SettingsStoragePresenter(server.api()) { owner() }
            presenter.load()
            presenter.setLimit(SettingsStorageLimit.ARTWORK_GB, 10)
            assertEquals("""{"artwork_gb":10}""", server.request("PUT", "/api/v1/storage/limits").body)
            val s = presenter.state.value
            assertEquals(10, s.parts[1].limitValue)
            assertEquals(SettingsStorageNoticeKind.LIMIT_SAVED, s.notice?.kind)
            assertFalse(s.busyNow)
        }

    @Test
    fun aRefusedLimitIsReportedAndReread() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/storage", REPORT)
            server.json("PUT", "/api/v1/storage/limits", """{"error":"artwork_gb is 1, 2, 5, 10 or 20"}""", 400)
            val presenter = SettingsStoragePresenter(server.api()) { owner() }
            presenter.load()
            presenter.setLimit(SettingsStorageLimit.HISTORY_ROUTINE_DAYS, 7)
            assertEquals("""{"history_routine_days":7}""", server.request("PUT", "/api/v1/storage/limits").body)
            val s = presenter.state.value
            assertEquals(SettingsStorageNoticeKind.LIMIT_FAILED, s.notice?.kind)
            assertNotNull(s.notice?.error)
            assertEquals(2, server.requests.count { it.method == "GET" && it.path == "/api/v1/storage" })
        }

    @Test
    fun clearingAPartSendsItsRange() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/storage", REPORT)
            server.json("POST", "/api/v1/storage/clear", """{"cleared":120}""")
            val presenter = SettingsStoragePresenter(server.api()) { owner() }
            presenter.load()
            assertEquals(listOf(1, 3, 7, 30, 0), SETTINGS_STORAGE_RANGES)
            presenter.setRange(SettingsStoragePart.HISTORY, 7)
            presenter.setRange(SettingsStoragePart.HISTORY, 5)
            assertEquals(
                7,
                presenter.state.value.parts[2]
                    .rangeDays,
            )
            presenter.clear(SettingsStoragePart.HISTORY)
            assertEquals("""{"part":"history","days":7}""", server.request("POST", "/api/v1/storage/clear").body)
            val notice = presenter.state.value.notice
            assertEquals(SettingsStorageNoticeKind.CLEARED, notice?.kind)
            assertEquals(120, notice?.count)
            presenter.clear(SettingsStoragePart.BACKUPS)
            assertEquals(1, server.requests.count { it.method == "POST" })
        }

    @Test
    fun shrinkingTheDatabaseNeedsRoomOnTheDisk() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/storage", REPORT)
            server.on("POST", "/api/v1/storage/compact") { respond("""{"error":"no room"}""", HttpStatusCode.fromValue(507)) }
            val presenter = SettingsStoragePresenter(server.api()) { owner() }
            presenter.load()
            presenter.shrink()
            assertEquals(
                SettingsStorageNoticeKind.NO_ROOM,
                presenter.state.value.notice
                    ?.kind,
            )
            server.json("POST", "/api/v1/storage/compact", """{"ok":true}""")
            presenter.shrink()
            assertEquals(
                SettingsStorageNoticeKind.SHRUNK,
                presenter.state.value.notice
                    ?.kind,
            )
            presenter.dismissNotice()
            assertNull(presenter.state.value.notice)
        }

    private val folders =
        """{"library_folders":[
            {"id":1,"path":"/movies/a","kind":"movie","label":"Fast","storage_group":"Movies"},
            {"id":2,"path":"/movies/b","kind":"movie","label":"","storage_group":"Movies"},
            {"id":3,"path":"/movies/c","kind":"movie","label":"","storage_group":""},
            {"id":4,"path":"/shows/a","kind":"show","label":"","look_only":true},
            {"id":5,"path":"/shows/b","kind":"show","label":"","storage_group":"Other"}]}"""

    private val groups =
        """{"on":true,"storage_groups":[
            {"id":10,"name":"Movies","priority":1,"strategy":"most_free","min_free_space":10737418240,"enabled":true,
            "library_folder_ids":[1,2]},
            {"id":11,"name":"Other","priority":2,"strategy":"manual","min_free_space":0,"enabled":false,"library_folder_ids":[5]}]}"""

    private fun groupsServer(): FakeServer {
        val server = FakeServer()
        server.json("GET", "/api/v1/storage-groups", groups)
        server.json("GET", "/api/v1/library-folders", folders)
        server.json(
            "GET",
            "/api/v1/storage-groups/place",
            """{"grouped":true,"library_folder":{"id":1,"path":"/movies/a","label":"Fast"},"group":"Movies"}""",
        )
        return server
    }

    private fun groupsPresenter(
        server: FakeServer,
        role: Role = Role.OWNER,
        perms: List<String> = listOf("settings", "manage_library"),
    ) = SettingsStorageGroupsPresenter(server.api()) { testAccount(role, perms) }

    @Test
    fun groupsListTheirFoldersAndWhereANewTitleGoes() =
        runTest {
            val server = groupsServer()
            val presenter = groupsPresenter(server)
            presenter.load()
            val s = presenter.state.value
            assertEquals(Phase.READY, s.status.phase)
            assertTrue(s.on && s.canEdit)
            assertEquals(listOf("Movies", "Other"), s.groups.map { it.name })
            assertEquals(listOf("Fast", "/movies/b"), s.groups[0].folders.map { it.label })
            assertEquals(SettingsStorageStrategy.MANUAL, s.groups[1].strategy)
            assertFalse(s.groups[1].enabled)
            assertFalse(s.groups[0].canUp)
            assertTrue(s.groups[0].canDown)
            assertEquals(listOf("movie", "show"), s.places.map { it.kind })
            assertEquals(SettingsStoragePlaceKind.FOLDER, s.places[0].place)
            assertEquals("Fast", s.places[0].folder)
            assertEquals("Movies", s.places[0].group)
            assertEquals(2, server.requests.count { it.path == "/api/v1/storage-groups/place" })
            val placed = server.requests.toList().filter { it.path == "/api/v1/storage-groups/place" }
            assertEquals(setOf("kind=movie", "kind=show"), placed.map { it.query }.toSet())
        }

    @Test
    fun peopleWithoutTheSettingsRightCanOnlyLook() =
        runTest {
            val server = groupsServer()
            val presenter = groupsPresenter(server, Role.MEMBER, listOf("manage_library"))
            presenter.load()
            assertFalse(presenter.state.value.canEdit)
            presenter.setOn(false)
            presenter.openNew()
            assertNull(presenter.state.value.editor)
            assertEquals(0, server.requests.count { it.method == "PUT" })
            val none = groupsPresenter(groupsServer(), Role.MEMBER, listOf("ask"))
            none.load()
            assertFalse(none.state.value.allowed)
        }

    @Test
    fun theSwitchAndTheOrderGoThroughOneEndpoint() =
        runTest {
            val server = groupsServer()
            server.json("PUT", "/api/v1/storage-groups", groups.replace("\"on\":true", "\"on\":false"))
            val presenter = groupsPresenter(server)
            presenter.load()
            presenter.setOn(false)
            assertEquals("""{"on":false}""", server.request("PUT", "/api/v1/storage-groups").body)
            assertFalse(presenter.state.value.on)
            presenter.move(11, -1)
            assertEquals("""{"order":[11,10]}""", server.request("PUT", "/api/v1/storage-groups").body)
            presenter.move(10, -1)
            assertEquals(2, server.requests.count { it.method == "PUT" })
        }

    @Test
    fun aGroupIsSwitchedOffRemovedAndSaved() =
        runTest {
            val server = groupsServer()
            server.json("PUT", "/api/v1/storage-groups/10", """{"id":10}""")
            server.on("DELETE", "/api/v1/storage-groups/11") { respond("", HttpStatusCode.NoContent) }
            server.json("POST", "/api/v1/storage-groups", """{"id":12}""", 201)
            val presenter = groupsPresenter(server)
            presenter.load()
            presenter.setEnabled(10, false)
            assertEquals("""{"enabled":false}""", server.request("PUT", "/api/v1/storage-groups/10").body)
            presenter.remove(11)
            assertEquals(1, server.requests.count { it.method == "DELETE" })
            presenter.openNew()
            var editor = presenter.state.value.editor
            assertNotNull(editor)
            assertEquals(listOf(1L, 2L, 3L, 5L), editor.choices.map { it.id })
            assertEquals(listOf("Movies", "Movies", "", "Other"), editor.choices.map { it.otherGroup })
            assertFalse(editor.canSave)
            presenter.setName("  Fast disks ")
            presenter.setStrategy(SettingsStorageStrategy.ROUND_ROBIN)
            presenter.setMinFree("2,5")
            presenter.toggleFolder(1, true)
            presenter.toggleFolder(3, true)
            presenter.toggleFolder(3, false)
            presenter.toggleFolder(3, true)
            presenter.moveFolder(3, -1)
            editor = presenter.state.value.editor
            assertNotNull(editor)
            assertEquals(listOf(3L), editor.picked)
            assertTrue(editor.canSave)
            presenter.save()
            val body = server.request("POST", "/api/v1/storage-groups").body.orEmpty()
            assertTrue(body.contains("\"name\":\"Fast disks\""))
            assertTrue(body.contains("\"strategy\":\"round_robin\""))
            assertTrue(body.contains("\"min_free_space\":2684354560"))
            assertTrue(body.contains("\"library_folder_ids\":[3]"))
            assertNull(presenter.state.value.editor)
            assertEquals(1, presenter.state.value.savedCount)
        }

    @Test
    fun anEditorOpensWithTheGroupsOwnFoldersPickedInOrder() =
        runTest {
            val server = groupsServer()
            val presenter = groupsPresenter(server)
            presenter.load()
            presenter.openEdit(10)
            val editor = presenter.state.value.editor
            assertNotNull(editor)
            assertEquals(listOf(1L, 2L), editor.picked)
            assertEquals("10", editor.minFreeGb)
            assertEquals(listOf(3L), editor.choices.filter { !it.locked && !it.picked }.map { it.id })
            assertTrue(editor.choices.first { it.id == 5L }.locked)
            presenter.moveFolder(1, 1)
            assertEquals(
                listOf(2L, 1L),
                presenter.state.value.editor
                    ?.picked,
            )
            presenter.setMinFree("1.2.3")
            assertFalse(
                presenter.state.value.editor
                    ?.canSave ?: true,
            )
            presenter.closeEditor()
            assertNull(presenter.state.value.editor)
        }
}
