package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.api.ApiJson
import ch.orellbuehler.acolyte.api.model.DownloadRow
import ch.orellbuehler.acolyte.api.model.EventRecord
import ch.orellbuehler.acolyte.api.model.ImportPlanStep
import ch.orellbuehler.acolyte.api.model.ImportRecord
import ch.orellbuehler.acolyte.api.model.OwnedSeason
import ch.orellbuehler.acolyte.api.model.OwnedShow
import ch.orellbuehler.acolyte.api.model.OwnedTitle
import ch.orellbuehler.acolyte.api.model.SubtitleRowView
import ch.orellbuehler.acolyte.api.model.SubtitleSyncInfo
import ch.orellbuehler.acolyte.feature.Tone
import ch.orellbuehler.acolyte.feature.downloads.BarTone
import ch.orellbuehler.acolyte.feature.downloads.DownloadAction
import ch.orellbuehler.acolyte.feature.downloads.DownloadRules
import ch.orellbuehler.acolyte.feature.downloads.HistoryLineKind
import ch.orellbuehler.acolyte.feature.downloads.HistoryNotice
import ch.orellbuehler.acolyte.feature.downloads.HistoryPresenter
import ch.orellbuehler.acolyte.feature.downloads.HistoryRules
import ch.orellbuehler.acolyte.feature.downloads.HistoryVerb
import ch.orellbuehler.acolyte.feature.downloads.ProblemKind
import ch.orellbuehler.acolyte.feature.downloads.QueueStage
import ch.orellbuehler.acolyte.feature.title.FeedbackKind
import ch.orellbuehler.acolyte.feature.title.ReleaseFilesStatus
import ch.orellbuehler.acolyte.feature.title.ReleaseScope
import ch.orellbuehler.acolyte.feature.title.ReleaseScopeKind
import ch.orellbuehler.acolyte.feature.title.TitleAction
import ch.orellbuehler.acolyte.feature.title.TitleLogic
import ch.orellbuehler.acolyte.feature.title.TitlePresenter
import ch.orellbuehler.acolyte.session.Account
import ch.orellbuehler.acolyte.session.Role
import ch.orellbuehler.acolyte.session.SignInMethod
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

class ReleasesToolsTest {
    private fun account() =
        Account(
            serverUrl = BASE,
            serverName = "media",
            method = SignInMethod.PASSWORD,
            userId = 1,
            userName = "admin",
            displayName = "Admin",
            role = Role.OWNER,
            permissions = emptyList(),
            parts = emptyList(),
            serverVersion = "1.3.32",
            avatarPath = null,
            mustSetUpTwoFactor = false,
            isKid = false,
            safeMode = false,
        )

    private val releases =
        """{"releases":[
            {"id":1,"name":"Heat.1995.1080p","size":8000000000,"protocol":"torrent","source_id":4,"source_name":"Alpha","files":3,"passed":true,
             "rank":1,"read":{"resolution":1080}},
            {"id":2,"name":"Heat.1995.720p","size":4000000000,"protocol":"usenet","source_id":5,"source_name":"Beta","passed":true,
             "rank":2,"read":{"resolution":720}}
        ],"total":2,"limit":100,"offset":0,"sources":[{"id":4,"name":"Alpha"},{"id":5,"name":"Beta"}]}"""

    @Test
    fun theSourceFilterIsSentAndTheSourcesComeFromTheServer() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/titles/7", """{"id":7,"kind":"movie","name":"Heat","ids":{}}""")
            server.json("GET", "/api/v1/titles/7/releases", releases)
            val title = TitlePresenter(server.api(), "", "", 7, false, account(), "en")
            title.load()
            val presenter = title.releases(ReleaseScope(ReleaseScopeKind.WHOLE))
            presenter.load()
            assertEquals(
                listOf("Alpha", "Beta"),
                presenter.state.value.sources
                    .map { it.name },
            )
            assertEquals("limit=100&offset=0", server.request("GET", "/api/v1/titles/7/releases").query)
            presenter.setSource(5)
            assertEquals("limit=100&offset=0&source_id=5", server.request("GET", "/api/v1/titles/7/releases").query)
            assertEquals(5L, presenter.state.value.sourceId)
            assertTrue(presenter.state.value.filtering)
            server.json(
                "GET",
                "/api/v1/titles/7/releases",
                releases.replace("""{"id":4,"name":"Alpha"},{"id":5,"name":"Beta"}""", """{"id":4,"name":"Alpha"}"""),
            )
            presenter.reload()
            assertEquals(0L, presenter.state.value.sourceId)
            presenter.setSource(4)
            presenter.clearFilters()
            assertEquals(0L, presenter.state.value.sourceId)
            assertFalse(presenter.state.value.filtering)
        }

    @Test
    fun aTorrentListsItsFilesOnce() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/titles/7", """{"id":7,"kind":"movie","name":"Heat","ids":{}}""")
            server.json("GET", "/api/v1/titles/7/releases", releases)
            server.json(
                "GET",
                "/api/v1/release-files/1",
                """{"files":[{"path":"Heat/Heat.mkv","size":7900000000},{"path":"Heat/info.nfo","size":200}],"total":2}""",
            )
            val title = TitlePresenter(server.api(), "", "", 7, false, account(), "en")
            title.load()
            val presenter = title.releases(ReleaseScope(ReleaseScopeKind.WHOLE))
            presenter.load()
            val torrent = presenter.state.value.find(1)!!
            val usenet = presenter.state.value.find(2)!!
            assertEquals(3, TitleLogic.fileCount(torrent))
            assertTrue(TitleLogic.canListFiles(torrent))
            assertFalse(TitleLogic.canListFiles(usenet))
            presenter.toggleFiles(torrent)
            val entry = presenter.state.value.filesOf(1)!!
            assertEquals(ReleaseFilesStatus.READY, entry.status)
            assertEquals(listOf("Heat/Heat.mkv", "Heat/info.nfo"), entry.files.map { it.path })
            assertEquals(1L, presenter.state.value.filesOpen)
            presenter.toggleFiles(torrent)
            assertEquals(0L, presenter.state.value.filesOpen)
            presenter.toggleFiles(torrent)
            assertEquals(1, server.requests.count { it.path == "/api/v1/release-files/1" })
        }

    @Test
    fun aFailedFileListCanBeTriedAgain() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/titles/7", """{"id":7,"kind":"movie","name":"Heat","ids":{}}""")
            server.json("GET", "/api/v1/titles/7/releases", releases)
            server.json("GET", "/api/v1/release-files/1", """{"error":"boom"}""", 500)
            val title = TitlePresenter(server.api(), "", "", 7, false, account(), "en")
            title.load()
            val presenter = title.releases(ReleaseScope(ReleaseScopeKind.WHOLE))
            presenter.load()
            val torrent = presenter.state.value.find(1)!!
            presenter.toggleFiles(torrent)
            assertEquals(
                ReleaseFilesStatus.FAILED,
                presenter.state.value
                    .filesOf(1)!!
                    .status,
            )
            assertTrue(
                presenter.state.value
                    .filesOf(1)!!
                    .retryable,
            )
            server.json("GET", "/api/v1/release-files/1", """{"files":[],"total":0,"reason":"unreadable"}""")
            presenter.toggleFiles(torrent)
            presenter.toggleFiles(torrent)
            assertEquals(
                ReleaseFilesStatus.READY,
                presenter.state.value
                    .filesOf(1)!!
                    .status,
            )
            assertTrue(
                presenter.state.value
                    .filesOf(1)!!
                    .retryable,
            )
        }

    @Test
    fun otherWordsGoWithTheSearchOfASeason() =
        runTest {
            val server = FakeServer()
            server.json(
                "GET",
                "/api/v1/titles/5",
                """{"id":5,"kind":"show","name":"Show","ids":{},"keep_up_to_date":true,"show":{"seasons":[]}}""",
            )
            server.json("GET", "/api/v1/titles/5/releases", """{"releases":[],"total":0,"limit":100,"offset":0}""")
            server.json("POST", "/api/v1/titles/5/search", """{"job_ids":[3]}""", 202)
            val title = TitlePresenter(server.api(), "", "", 5, false, account(), "en")
            title.load()
            val presenter = title.releases(ReleaseScope(ReleaseScopeKind.SEASON, season = 2))
            presenter.load()
            assertTrue(presenter.state.value.canSearchWords)
            presenter.openWords()
            assertEquals("Show", presenter.state.value.words)
            presenter.setWords("Show 2 de")
            presenter.setWords("Show Alt")
            presenter.search()
            assertEquals("""{"season":2,"choose":false,"words":"Show Alt"}""", server.request("POST", "/api/v1/titles/5/search").body)
            presenter.setWords("ab")
            assertFalse(presenter.state.value.wordsOk)
            presenter.search()
            assertEquals(1, server.requests.count { it.method == "POST" && it.path == "/api/v1/titles/5/search" })
            presenter.closeWords()
            assertEquals("", presenter.state.value.words)
        }

    @Test
    fun aLookOnlyRefusalSaysWhyAtOnce() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/titles/7", """{"id":7,"kind":"movie","name":"Heat","ids":{}}""")
            server.json("GET", "/api/v1/titles/7/releases", releases)
            val refusal = """{"error":"this Library folder is look-only: HolyArrs shows it"}"""
            server.json("POST", "/api/v1/releases/1/choose", refusal, 409)
            val title = TitlePresenter(server.api(), "", "", 7, false, account(), "en")
            title.load()
            val presenter = title.releases(ReleaseScope(ReleaseScopeKind.WHOLE))
            presenter.load()
            presenter.pick(presenter.state.value.find(1)!!)
            assertEquals(
                FeedbackKind.LOOK_ONLY,
                presenter.state.value.feedback
                    ?.kind,
            )
            assertTrue(
                presenter.state.value.armed
                    .isEmpty(),
            )
            assertEquals(1, server.requests.count { it.path == "/api/v1/releases/1/choose" })
        }

    @Test
    fun aGrabThatGaveUpIsNotSent() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/titles/7", """{"id":7,"kind":"movie","name":"Heat","ids":{}}""")
            server.json("GET", "/api/v1/titles/7/releases", releases)
            server.json("POST", "/api/v1/releases/1/choose", """{"not_sent":"the Downloader refused it"}""")
            val title = TitlePresenter(server.api(), "", "", 7, false, account(), "en")
            title.load()
            val presenter = title.releases(ReleaseScope(ReleaseScopeKind.WHOLE))
            presenter.load()
            presenter.pick(presenter.state.value.find(1)!!)
            assertEquals(
                FeedbackKind.NOT_SENT,
                presenter.state.value.feedback
                    ?.kind,
            )
            assertFalse(presenter.state.value.isSent(presenter.state.value.find(1)!!))
            server.json("POST", "/api/v1/releases/2/choose", """{"sending":true}""")
            presenter.pick(presenter.state.value.find(2)!!)
            assertTrue(presenter.state.value.isSent(presenter.state.value.find(2)!!))
            server.json(
                "GET",
                "/api/v1/titles/7/releases",
                releases.replace(""""source_id":5,""", """"source_id":5,"state":"turned_down","""),
            )
            presenter.reload()
            assertFalse(presenter.state.value.isSent(presenter.state.value.find(2)!!))
        }

    @Test
    fun searchNowSaysWhenThereWasNothingToSearchFor() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/titles/7", """{"id":7,"kind":"movie","name":"Heat","ids":{}}""")
            server.json("POST", "/api/v1/titles/7/search", """{"job_ids":[]}""", 202)
            val title = TitlePresenter(server.api(), "", "", 7, false, account(), "en")
            title.load()
            title.searchNow()
            assertEquals(
                FeedbackKind.NOTHING_TO_SEARCH,
                title.state.value.feedback
                    ?.kind,
            )
            server.json("POST", "/api/v1/titles/7/search", """{"job_ids":[9]}""", 202)
            title.searchNow()
            assertEquals(
                FeedbackKind.SEARCHING,
                title.state.value.feedback
                    ?.kind,
            )
        }

    @Test
    fun anEmptySearchOfAShowSaysWhichSwitchHelps() {
        fun owned(
            keep: Boolean,
            vararg seasons: OwnedSeason,
        ) = OwnedTitle(id = 5, kind = "show", keepUpToDate = keep, show = OwnedShow(seasons = seasons.toList()))
        assertEquals(FeedbackKind.TURN_SHOW_ON, TitleLogic.emptySearch(owned(false)))
        val off = OwnedSeason(number = 1, episodes = 8, inLibrary = 2, keepUpToDate = false)
        val on = OwnedSeason(number = 2, episodes = 8, inLibrary = 2, keepUpToDate = true)
        assertEquals(FeedbackKind.TURN_SEASONS_ON, TitleLogic.emptySearch(owned(true, off)))
        assertEquals(FeedbackKind.NOTHING_TO_SEARCH, TitleLogic.emptySearch(owned(true, off, on)))
        assertEquals(FeedbackKind.NOTHING_TO_SEARCH, TitleLogic.emptySearch(OwnedTitle(id = 7, kind = "movie")))
    }

    @Test
    fun checkReleasesIsAToolOnEveryTitleThatCanBeAdded() =
        runTest {
            val server = FakeServer()
            server.json(
                "GET",
                "/api/v1/metadata/show/9",
                """{"tmdb_id":"9","kind":"show","name":"Show","in_library":false,"title_id":0,"ask":null}""",
            )
            server.json("GET", "/api/v1/titles/lookup", """{"shows":[{"name":"Show","ids":{"tmdb":"9"},"never_add":false}]}""")
            val title = TitlePresenter(server.api(), "show", "9", 0, false, account(), "en")
            title.load()
            assertTrue(title.state.value.canCheckReleases)
            assertTrue(
                title.state.value.actionGroups
                    .any { TitleAction.CHECK_RELEASES in it },
            )
        }

    private fun subtitle(
        origin: String,
        path: String = "Heat.en.srt",
        sync: SubtitleSyncInfo? = null,
    ) = SubtitleRowView(
        id = 3,
        place = "beside",
        state = "present",
        origin = origin,
        relativePath = path,
        sync = sync,
    )

    @Test
    fun aSyncFixThatKeptItsOriginalCanBeUndone() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/titles/7/subtitles", """{"files":[]}""")
            server.json("POST", "/api/v1/subtitles/3/sync/undo", """{"ID":3,"state":"present"}""")
            val presenter = TitlePresenter(server.api(), "", "", 7, false, account(), "en").subtitles(0)
            assertTrue(presenter.undoSync(3))
            assertEquals("POST", server.request("POST", "/api/v1/subtitles/3/sync/undo").method)
            assertFalse(TitleLogic.canUndoSync(subtitle("fetched")))
            assertTrue(TitleLogic.canUndoSync(subtitle("fetched", sync = SubtitleSyncInfo(original = "Heat.en.srt.orig"))))
            server.json(
                "POST",
                "/api/v1/subtitles/3/sync/undo",
                """{"error":"conflict","code":"conflict","message":"nothing to undo"}""",
                409,
            )
            assertFalse(presenter.undoSync(3))
        }

    @Test
    fun cleaningFoundSubtitlesAsksTheServerForThem() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/titles/7/subtitles", """{"files":[]}""")
            server.json("POST", "/api/v1/subtitles/3/clean", """{"changed":true}""")
            server.json("POST", "/api/v1/titles/7/subtitles/clean", """{"changed":2}""")
            val presenter = TitlePresenter(server.api(), "", "", 7, false, account(), "en").subtitles(0)
            presenter.clean(3)
            assertEquals("", server.request("POST", "/api/v1/subtitles/3/clean").query)
            presenter.clean(3, found = true)
            assertEquals("found=true", server.request("POST", "/api/v1/subtitles/3/clean").query)
            presenter.cleanAll(found = true)
            assertEquals("found=true", server.request("POST", "/api/v1/titles/7/subtitles/clean").query)
            assertTrue(TitleLogic.foundSrt(subtitle("found")))
            assertFalse(TitleLogic.foundSrt(subtitle("found", path = "Heat.en.ass")))
            assertFalse(TitleLogic.foundSrt(subtitle("fetched")))
        }

    private fun download(
        phase: String,
        configure: DownloadRow.() -> DownloadRow = { this },
    ) = DownloadRow(id = 1, phase = phase, canAct = true).configure()

    @Test
    fun downloadingIsBlueAndDoneIsGreen() {
        assertEquals(Tone.INFO, BarTone.GO.tone)
        assertEquals(Tone.OK, BarTone.DONE.tone)
        assertEquals(BarTone.DONE, DownloadRules.barTone(download("done") { copy(state = "finished") }))
        assertEquals(BarTone.DONE, DownloadRules.barTone(download("done") { copy(state = "seeding") }))
        assertEquals(BarTone.GO, DownloadRules.barTone(download("downloading") { copy(progress = 0.4) }))
    }

    @Test
    fun aReadOnlyDownloaderHidesRemoveAndSaysWhy() {
        val locked = download("downloading") { copy(clientLocked = true, protocol = "torrent", downloaderKind = "qbittorrent") }
        assertFalse(DownloadRules.mayRemove(locked))
        assertFalse(DownloadAction.REMOVE in DownloadRules.actions(locked, true))
        assertTrue(DownloadAction.OPEN_DOWNLOADERS in DownloadRules.actions(locked, true))
        assertFalse(DownloadAction.OPEN_DOWNLOADERS in DownloadRules.actions(locked, false))
        assertTrue(DownloadRules.saysCannotChange(locked))
        assertTrue(DownloadRules.mayRemove(locked.copy(downloaderGone = true)))
        assertTrue(DownloadRules.mayRemove(locked.copy(state = "failed")))
        assertFalse(DownloadRules.saysCannotChange(download("downloading")))
        assertTrue(DownloadAction.REMOVE in DownloadRules.actions(download("downloading"), true))
    }

    @Test
    fun aRowWaitingForFilesKeepsItsStatusAndOffersNoReview() {
        val waiting =
            download("waiting_to_import") { copy(text = "Waiting for the files to arrive; the Downloader has not moved them yet") }
        assertTrue(DownloadRules.waitingForFiles(waiting))
        assertEquals(ProblemKind.WAITING_FOR_FILES, DownloadRules.problemOf(waiting)?.kind)
        assertFalse(DownloadRules.showsReview(waiting, true))
        assertTrue(DownloadRules.showsReview(download("waiting_to_import") { copy(text = "Up next") }, true))
        val merged = DownloadRules.withDecisions(listOf(waiting), emptyList())
        assertEquals("waiting_to_import", merged.single().phase)
    }

    @Test
    fun anAlbumsFolderIsShownAsItsPath() {
        fun record(vararg paths: String) = ImportRecord(id = 1, planSteps = paths.map { ImportPlanStep(targetPath = it) })
        assertEquals(
            "/music/Artist/Album",
            DownloadRules.placedFolder(record("/music/Artist/Album/01.flac", "/music/Artist/Album/02.flac")),
        )
        assertEquals("/music/Artist", DownloadRules.placedFolder(record("/music/Artist/A/01.flac", "/music/Artist/B/01.flac")))
        assertEquals("", DownloadRules.placedFolder(record("/a.flac", "/b.flac")))
        assertEquals("", DownloadRules.placedFolder(null))
        assertEquals("D:\\Music\\Album", DownloadRules.placedFolder(record("D:\\Music\\Album\\1.flac", "D:\\Music\\Album\\2.flac")))
    }

    @Test
    fun aLowSpaceOrCheckWarningReadsWarningNotFailed() {
        fun event(
            kind: String,
            data: String,
        ) = EventRecord(
            id = 1,
            kind = kind,
            data = ApiJson.lenient.parseToJsonElement(data).jsonObject,
            summary = "HolyArrs 1.3.27 is out (this is 1.3.23)",
        )
        val low = event("free_space_low", """{"reason":"Only 900 MB are free on Movies"}""")
        assertEquals(HistoryVerb.WARNING, HistoryRules.rowVerb(listOf(low), emptyList()))
        assertEquals(Tone.WAIT, HistoryVerb.WARNING.tone)
        val warn = event("health_broken", """{"check":"update","state":"warning","message":"HolyArrs 1.3.27 is out (this is 1.3.23)"}""")
        assertEquals(HistoryVerb.WARNING, HistoryRules.rowVerb(listOf(warn), emptyList()))
        val line = HistoryRules.lineOf(warn)
        assertEquals(HistoryLineKind.REASON, line.kind)
        assertEquals("HolyArrs 1.3.27 is out", line.text)
        val broken = event("health_broken", """{"state":"error","message":"Downloader NZBGet does not answer"}""")
        assertEquals(HistoryVerb.HEALTH, HistoryRules.rowVerb(listOf(broken), emptyList()))
        assertEquals(Tone.FAIL, HistoryRules.rowVerb(listOf(broken), emptyList()).tone)
        assertEquals("Downloader NZBGet does not answer", HistoryRules.lineOf(broken).text)
        assertEquals(HistoryVerb.SUBTITLES, HistoryRules.verbOf("subtitle_sync_undone"))
    }

    private fun history(server: FakeServer) =
        HistoryPresenter(
            server.api(),
            { downloadsAccount() },
            0,
            0,
            object : Clock {
                override fun now(): Instant = Instant.parse("2026-11-24T12:00:00Z")
            },
            { 3600 },
        )

    @Test
    fun aRefusedRemovalCanBeCancelled() =
        runTest {
            val server = FakeServer()
            server.json(
                "GET",
                "/api/v1/events",
                """{"events":[{"ID":4,"At":"2026-11-24T08:00:00Z","Actor":{"kind":"system"},"Kind":"download_not_removed","TitleID":40,
                    "DownloadID":9,"Summary":"The Downloader refused it","Data":{"removal_refused":true,"delete_files":true},"title_name":"Heat"},
                   {"ID":3,"At":"2026-11-24T07:00:00Z","Actor":{"kind":"system"},"Kind":"download_not_removed","TitleID":41,
                    "DownloadID":10,"Summary":"Could not remove it","Data":null,"title_name":"Lost"}],"total":2,"limit":100,"offset":0}""",
            )
            server.json("POST", "/api/v1/downloads/9/cancel-removal", """{"cancelled":true}""")
            server.json("POST", "/api/v1/downloads/9/remove", """{"id":9,"state":"removed"}""")
            val presenter = history(server)
            presenter.load()
            val items =
                presenter.state.value.days
                    .flatMap { it.items }
            assertEquals(listOf(9L, 0L), items.map { it.refusedRemoval })
            assertNull(items[0].redo)
            presenter.settleRemoval(items[1].key, cancel = true)
            assertEquals(0, server.requests.count { it.path == "/api/v1/downloads/10/cancel-removal" })
            presenter.settleRemoval(items[0].key, cancel = true)
            assertEquals(1, server.requests.count { it.path == "/api/v1/downloads/9/cancel-removal" })
            assertEquals(HistoryNotice.REMOVAL_CANCELLED, presenter.state.value.notice)
            assertEquals(
                listOf(0L, 0L),
                presenter.state.value.days
                    .flatMap { it.items }
                    .map { it.refusedRemoval },
            )
        }

    @Test
    fun aRefusedRemovalCanBeRemovedKeepingTheFiles() =
        runTest {
            val server = FakeServer()
            server.json(
                "GET",
                "/api/v1/events",
                """{"events":[{"ID":4,"At":"2026-11-24T08:00:00Z","Actor":{"kind":"system"},"Kind":"download_not_removed","TitleID":40,
                    "DownloadID":9,"Summary":"The Downloader refused it","Data":{"removal_refused":true},"title_name":"Heat"}],
                    "total":1,"limit":100,"offset":0}""",
            )
            server.json("POST", "/api/v1/downloads/9/remove", """{"id":9,"state":"removed","client_note":"still there"}""")
            val presenter = history(server)
            presenter.load()
            val key =
                presenter.state.value.days
                    .first()
                    .items
                    .first()
                    .key
            presenter.settleRemoval(key, cancel = false)
            assertEquals(
                """{"delete_files":false,"turn_down":false,"search_again":false}""",
                server.request("POST", "/api/v1/downloads/9/remove").body,
            )
            assertEquals(HistoryNotice.REMOVAL_FAILED, presenter.state.value.notice)
            server.json("POST", "/api/v1/downloads/9/remove", """{"id":9,"state":"removed"}""")
            presenter.settleRemoval(key, cancel = false)
            assertEquals(HistoryNotice.REMOVAL_KEPT, presenter.state.value.notice)
            assertTrue(key in presenter.state.value.settled)
        }

    @Test
    fun aFailedDownloadThatWasReplacedStillReadsFailedButQuiet() {
        val replaced = download("failed") { copy(replaced = true, state = "failed") }
        assertEquals(QueueStage.DONE, DownloadRules.stageOf(replaced))
        assertTrue(DownloadRules.didFail(replaced))
        assertEquals(ch.orellbuehler.acolyte.feature.downloads.StatusWord.FAILED, DownloadRules.statusWord(replaced))
    }

    @Test
    fun downloadRowsCarryTheirToneAndWhyTheyCannotChange() {
        val raw = ch.orellbuehler.acolyte.feature.downloads.DownloadsDerive
        val none = emptyMap<Long, List<ch.orellbuehler.acolyte.api.model.Decision>>()
        val empty =
            ch.orellbuehler.acolyte.feature.downloads
                .DownloadsRaw()
        val going = raw.item(download("downloading") { copy(progress = 0.4) }, empty, true, true, none)
        assertEquals(Tone.INFO, going.barTone)
        assertEquals(Tone.INFO, going.tone)
        val locked = raw.item(download("downloading") { copy(clientLocked = true, progress = 0.4) }, empty, true, true, none)
        assertTrue(locked.cannotChange)
        assertFalse(DownloadAction.REMOVE in locked.actions)
        val replaced = raw.item(download("failed") { copy(replaced = true, state = "failed", progress = 0.5) }, empty, true, true, none)
        assertEquals(Tone.IDLE, replaced.tone)
        assertEquals(ch.orellbuehler.acolyte.feature.downloads.StatusWord.FAILED, replaced.word)
        assertEquals(0.5, replaced.progress)
    }
}
