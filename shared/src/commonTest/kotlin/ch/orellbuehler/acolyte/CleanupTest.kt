package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.api.ApiErrorCode
import ch.orellbuehler.acolyte.api.model.CleanupConditions
import ch.orellbuehler.acolyte.api.model.CleanupFinishedBy
import ch.orellbuehler.acolyte.api.model.CleanupRule
import ch.orellbuehler.acolyte.feature.Phase
import ch.orellbuehler.acolyte.feature.cleanup.CleanupLineKind
import ch.orellbuehler.acolyte.feature.cleanup.CleanupLogic
import ch.orellbuehler.acolyte.feature.cleanup.CleanupNoticeKind
import ch.orellbuehler.acolyte.feature.cleanup.CleanupRuleState
import ch.orellbuehler.acolyte.feature.cleanup.CleanupRulesPresenter
import ch.orellbuehler.acolyte.feature.cleanup.LeavingSoonPresenter
import ch.orellbuehler.acolyte.feature.cleanup.TitleKeepPresenter
import ch.orellbuehler.acolyte.feature.library.LibraryLogic
import ch.orellbuehler.acolyte.feature.settings.SettingsCatalog
import ch.orellbuehler.acolyte.feature.settings.SettingsPage
import ch.orellbuehler.acolyte.feature.settings.SettingsPageText
import ch.orellbuehler.acolyte.session.Role
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class CleanupTest {
    private val hour = 3_600_000L

    private fun at(offsetHours: Long) = Instant.fromEpochMilliseconds(LibraryLogic.now() + offsetHours * hour).toString()

    private fun rules(previewed: String = at(-2)) =
        """{"rules":[{"id":4,"name":"Old movies","kind":"movie","library_folder_id":9,
            "conditions":{"finished_by":{"people":["1:a"],"days":30},"last_watched_days":90},
            "grace_days":14,"never_add":true,"plex_label":false,"state":"preview","previewed_at":"$previewed"}],
            "watch_history":true,"people":[{"key":"1:a","name":"Sam","server":"Plex"}]}"""

    private val folders =
        """{"library_folders":[{"id":9,"kind":"movie","path":"/m","label":"Movies"},{"id":10,"kind":"show","path":"/s","label":"Shows"}]}"""

    private val users = """{"users":[{"id":2,"name":"Kim"}],"perms":[]}"""

    private fun server(previewed: String = at(-2)): FakeServer {
        val server = FakeServer()
        server.json("GET", "/api/v1/library/cleanup-rules", rules(previewed))
        server.json("GET", "/api/v1/library-folders", folders)
        server.json("GET", "/api/v1/users", users)
        return server
    }

    private fun presenter(
        server: FakeServer,
        role: Role = Role.OWNER,
    ) = CleanupRulesPresenter(server.api()) { testAccount(role, listOf("users", "manage_library", "settings")) }

    @Test
    fun theRulesLoadWithTheirWordsFoldersAndPeople() =
        runTest {
            val p = presenter(server())
            p.load()
            val s = p.state.value
            assertEquals(Phase.READY, s.status.phase)
            val row = s.rows.single()
            assertEquals("Old movies", row.name)
            assertEquals(CleanupRuleState.PREVIEW, row.state)
            assertTrue(row.canTurnOn)
            assertEquals(
                listOf(CleanupLineKind.FINISHED, CleanupLineKind.LAST_WATCHED, CleanupLineKind.GRACE),
                row.line.map { it.kind },
            )
            assertEquals(30, row.line.first().count)
            assertTrue(s.watchHistory)
            assertEquals("Sam", s.people.single().name)
            assertEquals("Kim", s.users.single().label)
            assertEquals(listOf("Movies", "Shows"), s.folders.map { it.label })
        }

    @Test
    fun aRulePreviewedMoreThanADayAgoCannotBeTurnedOn() =
        runTest {
            val p = presenter(server(previewed = at(-30)))
            p.load()
            assertFalse(
                p.state.value.rows
                    .single()
                    .canTurnOn,
            )
        }

    @Test
    fun aPersonWithoutUsersOrWithTheMediaPartOffGetsNotAllowed() =
        runTest {
            val server = server()
            val p = CleanupRulesPresenter(server.api()) { testAccount(Role.MEMBER, listOf("manage_library")) }
            p.load()
            assertFalse(p.state.value.allowed)
            assertEquals(0, server.requests.size)
        }

    @Test
    fun theCatalogOffersThePageToPeopleWithUsers() {
        assertTrue(SettingsPage.CLEANUP_RULES in SettingsCatalog.pages(testAccount(Role.ADMIN, listOf("manage_library"))))
        assertFalse(SettingsPage.CLEANUP_RULES in SettingsCatalog.pages(testAccount(Role.MEMBER, listOf("manage_library", "settings"))))
    }

    @Test
    fun theSettingsSearchFindsThePageByItsWords() {
        val texts =
            listOf(
                SettingsPageText("library_folders", "Library folders", "Where the files live", "Library"),
                SettingsPageText("cleanup_rules", "Clean-up rules", "Rules that pick movies and shows to leave", "Library"),
            )
        assertEquals(listOf("cleanup_rules"), SettingsCatalog.search("leaving soon", texts))
        assertEquals(listOf("cleanup_rules"), SettingsCatalog.search("clean up", texts))
    }

    @Test
    fun aNewRuleStartsInPreviewAndIsSavedWithItsConditions() =
        runTest {
            val server = server()
            server.json("POST", "/api/v1/library/cleanup-rules", """{"id":5,"name":"x","kind":"show","state":"preview"}""", 201)
            val p = presenter(server)
            p.load()
            p.openNew()
            assertTrue(
                p.state.value.editor!!
                    .draft.finished,
            )
            assertFalse(
                p.state.value.editor!!
                    .canSave,
            )
            p.setName("Shows nobody watches")
            p.setKind("show")
            p.setFolder(10)
            p.setFinished(false)
            p.setLastWatched("120")
            p.setAddedUnwatched("")
            p.toggleAsker(2)
            p.setGrace("21")
            p.setNeverAdd(true)
            assertTrue(
                p.state.value.editor!!
                    .canSave,
            )
            p.save()
            val body = server.request("POST", "/api/v1/library/cleanup-rules").body.orEmpty()
            assertTrue(body.contains(""""name":"Shows nobody watches""""))
            assertTrue(body.contains(""""kind":"show""""))
            assertTrue(body.contains(""""library_folder_id":10"""))
            assertTrue(body.contains(""""last_watched_days":120"""))
            assertTrue(body.contains(""""asked_by":[2]"""))
            assertTrue(body.contains(""""grace_days":21"""))
            assertTrue(body.contains(""""never_add":true"""))
            assertTrue(body.contains(""""state":"preview""""))
            assertFalse(body.contains("finished_by"))
            assertFalse(body.contains("added_unwatched_days"))
            assertNull(p.state.value.editor)
            assertEquals(
                CleanupNoticeKind.SAVED,
                p.state.value.notice
                    ?.kind,
            )
        }

    @Test
    fun withoutWatchHistoryTheFinishedConditionStartsOff() =
        runTest {
            val server = server()
            server.json(
                "GET",
                "/api/v1/library/cleanup-rules",
                """{"rules":[],"watch_history":false,"people":[]}""",
            )
            val p = presenter(server)
            p.load()
            p.openNew()
            assertFalse(
                p.state.value.editor!!
                    .draft.finished,
            )
            p.setFinished(true)
            assertFalse(
                p.state.value.editor!!
                    .draft.finished,
            )
            assertTrue(p.state.value.isEmpty)
        }

    @Test
    fun editingKeepsTheRulesStateAndSendsItsId() =
        runTest {
            val server = server()
            server.json("PUT", "/api/v1/library/cleanup-rules/4", """{"id":4,"name":"Renamed"}""")
            val p = presenter(server)
            p.load()
            p.openEdit(4)
            val draft =
                p.state.value.editor!!
                    .draft
            assertEquals("Old movies", draft.name)
            assertEquals(9L, draft.folder)
            assertEquals(listOf("1:a"), draft.people)
            p.setName("Renamed")
            p.togglePerson("1:a")
            p.save()
            val body = server.request("PUT", "/api/v1/library/cleanup-rules/4").body.orEmpty()
            assertTrue(body.contains(""""name":"Renamed""""))
            assertTrue(body.contains(""""people":[]"""))
        }

    @Test
    fun conditionsTheEditorDoesNotShowSurviveAChange() =
        runTest {
            val server = server()
            server.json(
                "GET",
                "/api/v1/library/cleanup-rules",
                """{"rules":[{"id":4,"name":"Old episodes","kind":"show","applies_to":"episodes","library_folder_id":null,
                    "conditions":{"keep_newest":3,"in_collection":"Done"},"grace_days":14,"state":"preview","previewed_at":"${at(-2)}"}],
                    "watch_history":true,"people":[]}""",
            )
            server.json("PUT", "/api/v1/library/cleanup-rules/4", """{"id":4,"name":"Old episodes"}""")
            val p = presenter(server)
            p.load()
            assertEquals(
                listOf(CleanupLineKind.IN_COLLECTION, CleanupLineKind.KEEP_NEWEST, CleanupLineKind.GRACE),
                p.state.value.rows
                    .single()
                    .line
                    .map { it.kind },
            )
            p.turnOn(4)
            val on = server.request("PUT", "/api/v1/library/cleanup-rules/4").body.orEmpty()
            assertTrue(on.contains(""""applies_to":"episodes""""))
            assertTrue(on.contains(""""keep_newest":3"""))
            assertTrue(on.contains(""""in_collection":"Done""""))
            p.openEdit(4)
            p.setCollection(" Watched ")
            p.save()
            val saved =
                server.requests
                    .last { it.method == "PUT" }
                    .body
                    .orEmpty()
            assertTrue(saved.contains(""""in_collection":"Watched""""))
            assertTrue(saved.contains(""""keep_newest":3"""))
        }

    @Test
    fun turningOnSendsTheWholeRuleAndAConflictSaysToPreviewFirst() =
        runTest {
            val server = server()
            server.json("PUT", "/api/v1/library/cleanup-rules/4", """{"error":"preview the rule first"}""", 409)
            val p = presenter(server)
            p.load()
            p.turnOn(4)
            val body = server.request("PUT", "/api/v1/library/cleanup-rules/4").body.orEmpty()
            assertTrue(body.contains(""""state":"on""""))
            assertTrue(body.contains(""""last_watched_days":90"""))
            assertEquals(
                CleanupNoticeKind.NEEDS_PREVIEW,
                p.state.value.notice
                    ?.kind,
            )
        }

    @Test
    fun turningOffAndRemovingReloadTheList() =
        runTest {
            val server = server()
            server.json("PUT", "/api/v1/library/cleanup-rules/4", """{"id":4}""")
            server.json("DELETE", "/api/v1/library/cleanup-rules/4", "", 204)
            val p = presenter(server)
            p.load()
            p.turnOff(4)
            assertEquals(
                CleanupNoticeKind.TURNED_OFF,
                p.state.value.notice
                    ?.kind,
            )
            assertTrue(
                server
                    .request("PUT", "/api/v1/library/cleanup-rules/4")
                    .body
                    .orEmpty()
                    .contains(""""state":"off""""),
            )
            p.remove(4)
            assertEquals(
                CleanupNoticeKind.REMOVED,
                p.state.value.notice
                    ?.kind,
            )
            assertEquals(3, server.requests.count { it.method == "GET" && it.path == "/api/v1/library/cleanup-rules" })
        }

    private val preview =
        """{"matches":[{"title_id":7,"kind":"movie","name":"Heat","year":1995,"bytes":4000,"why":["finished_by"]},
            {"title_id":8,"kind":"movie","name":"Ronin","bytes":1000,"why":["last_watched"]}],
            "skipped":[{"title_id":9,"kind":"movie","name":"Alien","bytes":0,"why":[],"skip":"keep"}],
            "bytes":5000,"folder_titles":40,"too_wide":true,"watch_history":true}"""

    @Test
    fun aSavedRulesPreviewListsMatchesAndSkippedTitles() =
        runTest {
            val server = server()
            server.json("GET", "/api/v1/library/cleanup-rules/4/preview", preview)
            val p = presenter(server)
            p.load()
            p.previewRule(4)
            val s = p.state.value.preview!!
            assertFalse(s.loading)
            assertEquals(listOf(7L, 8L), s.matches.map { it.titleId })
            assertEquals("keep", s.skipped.single().skip)
            assertEquals(5000L, s.bytes)
            assertEquals(40, s.folderTitles)
            assertTrue(s.tooWide)
            p.closePreview()
            assertNull(p.state.value.preview)
        }

    @Test
    fun aSlowPreviewDoesNotShowUnderAnotherRuleButStillReadsTheList() =
        runTest {
            val server = server()
            val gate = CompletableDeferred<Unit>()
            server.on("GET", "/api/v1/library/cleanup-rules/4/preview") {
                gate.await()
                respondJson(preview)
            }
            val p = presenter(server)
            p.load()
            val slow = async { p.previewRule(4) }
            while (p.state.value.preview == null) yield()
            p.closePreview()
            gate.complete(Unit)
            slow.await()
            assertNull(p.state.value.preview)
            assertEquals(2, server.requests.count { it.path == "/api/v1/library/cleanup-rules" })
        }

    @Test
    fun aLateSaveLeavesTheEditorOpenedSince() =
        runTest {
            val server = server()
            val gate = CompletableDeferred<Unit>()
            server.on("PUT", "/api/v1/library/cleanup-rules/4") {
                gate.await()
                respondJson("""{"id":4,"name":"Renamed"}""")
            }
            val p = presenter(server)
            p.load()
            p.openEdit(4)
            val save = async { p.save() }
            while (p.state.value.editor
                    ?.saving != true
            ) {
                yield()
            }
            p.closeEditor()
            p.openNew()
            gate.complete(Unit)
            save.await()
            assertEquals(
                true,
                p.state.value.editor
                    ?.isNew,
            )
            assertEquals(
                false,
                p.state.value.editor
                    ?.saving,
            )
        }

    @Test
    fun aDraftIsPreviewedWithoutSavingAndKeepTakesATitleOffTheList() =
        runTest {
            val server = server()
            server.json("POST", "/api/v1/library/cleanup-rules/preview", preview)
            server.json("PUT", "/api/v1/titles/7/keep", """{"keep":true}""")
            val p = presenter(server)
            p.load()
            p.openNew()
            p.setName("Try")
            p.previewDraft()
            assertEquals(
                "Try",
                p.state.value.preview!!
                    .name,
            )
            assertTrue(
                server
                    .request("POST", "/api/v1/library/cleanup-rules/preview")
                    .body
                    .orEmpty()
                    .contains(""""state":"preview""""),
            )
            p.keep(7)
            val s = p.state.value.preview!!
            assertEquals(listOf(8L), s.matches.map { it.titleId })
            assertEquals(1000L, s.bytes)
            assertEquals("""{"keep":true}""", server.request("PUT", "/api/v1/titles/7/keep").body)
            assertEquals(
                CleanupNoticeKind.KEPT,
                p.state.value.notice
                    ?.kind,
            )
        }

    @Test
    fun aFailedPreviewIsKeptInTheSheet() =
        runTest {
            val server = server()
            server.json("GET", "/api/v1/library/cleanup-rules/4/preview", """{"error":"clean-up rules are not running"}""", 404)
            val p = presenter(server)
            p.load()
            p.previewRule(4)
            assertEquals(
                ApiErrorCode.NOT_FOUND,
                p.state.value.preview!!
                    .error
                    ?.code,
            )
        }

    @Test
    fun theLogicHandlesDaysAndTheOneHourWindow() {
        assertEquals(null, CleanupLogic.days(""))
        assertEquals(3650, CleanupLogic.days("99999"))
        assertEquals(12, CleanupLogic.days("1a2"))
        assertEquals(365, CleanupLogic.graceDays("999"))
        assertEquals(0, CleanupLogic.graceDays("0"))
        assertEquals(null, CleanupLogic.graceDays(""))
        val now = 1_000_000_000_000L
        val rule = CleanupRule(id = 1, previewedAt = Instant.fromEpochMilliseconds(now - 23 * hour).toString())
        assertTrue(CleanupLogic.mayTurnOn(rule, now))
        assertFalse(CleanupLogic.mayTurnOn(rule.copy(previewedAt = Instant.fromEpochMilliseconds(now - 25 * hour).toString()), now))
        assertFalse(CleanupLogic.mayTurnOn(rule.copy(previewedAt = null), now))
        assertEquals(3, CleanupLogic.daysUntil(Instant.fromEpochMilliseconds(now + 2 * 24 * hour + 1).toString(), now))
        assertEquals(0, CleanupLogic.daysUntil(Instant.fromEpochMilliseconds(now - hour).toString(), now))
        val draft =
            CleanupLogic.draftOf(
                CleanupRule(
                    name = "n",
                    conditions = CleanupConditions(finishedBy = CleanupFinishedBy(listOf("k"), 5), askedBy = listOf(3)),
                    libraryFolderId = null,
                ),
            )
        assertTrue(draft.finished)
        assertEquals(0L, draft.folder)
        assertTrue(draft.ready)
        assertFalse(draft.copy(finished = false, askedBy = emptyList()).ready)
        assertTrue(draft.copy(finished = false, askedBy = emptyList(), collection = "Old").ready)
        assertFalse(draft.copy(finishedDays = null).ready)
        assertTrue(draft.copy(finished = false, finishedDays = null).ready)
        assertFalse(draft.copy(grace = null).ready)
    }

    private val leaving =
        """{"titles":[{"id":7,"kind":"movie","name":"Heat","year":1995,"bytes":4000,"why":["finished_by"],"leaves_at":"${at(50)}"},
            {"id":8,"kind":"show","name":"Dark","bytes":10,"why":[],"leaves_at":"${at(10)}"}]}"""

    @Test
    fun leavingSoonListsTheTitlesWithTheirDaysLeftAndLetsStaffKeepOne() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/library/leaving-soon", leaving)
            server.json("GET", "/api/v1/titles", """{"titles":[{"id":7,"kind":"movie","name":"Heat","artwork":["/a.jpg"]}]}""")
            server.json("PUT", "/api/v1/titles/7/keep", """{"keep":true}""")
            val p = LeavingSoonPresenter(server.api()) { testAccount(Role.OWNER, listOf("users")) }
            p.load()
            val s = p.state.value
            assertTrue(s.canKeep)
            assertEquals(listOf(7L, 8L), s.rows.map { it.title.id })
            assertEquals(3, s.rows.first().daysLeft)
            assertEquals("/a.jpg", s.rows.first().poster)
            p.keep(7)
            assertEquals(
                listOf(8L),
                p.state.value.rows
                    .map { it.title.id },
            )
            assertEquals(
                CleanupNoticeKind.KEPT,
                p.state.value.notice
                    ?.kind,
            )
        }

    @Test
    fun aMemberSeesTheListButCannotKeep() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/library/leaving-soon", """{"titles":[]}""")
            val p = LeavingSoonPresenter(server.api()) { testAccount(Role.MEMBER, listOf("ask")) }
            p.load()
            assertFalse(p.state.value.canKeep)
            assertTrue(p.state.value.isEmpty)
        }

    @Test
    fun theKeepRowShowsTheLeaveDayAndFlipsTheMark() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/titles/7/keep", """{"keep":false,"leaves_at":"${at(30)}"}""")
            server.json("PUT", "/api/v1/titles/7/keep", """{"keep":true}""")
            val p = TitleKeepPresenter(server.api(), { testAccount(Role.OWNER, listOf("users")) }, 7)
            p.load()
            var s = p.state.value
            assertTrue(s.visible)
            assertTrue(s.leaving)
            assertEquals(2, s.daysLeft)
            p.setKeep(true)
            s = p.state.value
            assertTrue(s.keep)
            assertFalse(s.leaving)
            assertEquals(CleanupNoticeKind.KEPT, s.notice?.kind)
            assertEquals("""{"keep":true}""", server.request("PUT", "/api/v1/titles/7/keep").body)
        }

    @Test
    fun aMemberSeesOnlyTheLeaveDayAndNothingWhenTheTitleStays() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/titles/7/keep", """{"keep":false,"leaves_at":null}""")
            val p = TitleKeepPresenter(server.api(), { testAccount(Role.MEMBER, listOf("ask")) }, 7)
            p.load()
            assertFalse(p.state.value.visible)
            p.setKeep(true)
            assertEquals(0, server.requests.count { it.method == "PUT" })
        }

    @Test
    fun anOldServerWithoutTheKeepRouteHidesTheRow() =
        runTest {
            val server = FakeServer()
            val p = TitleKeepPresenter(server.api(), { testAccount(Role.OWNER, listOf("users")) }, 7)
            p.load()
            assertFalse(p.state.value.visible)
        }
}
