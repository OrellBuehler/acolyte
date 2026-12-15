package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.api.Api
import ch.orellbuehler.acolyte.api.ApiJson
import ch.orellbuehler.acolyte.api.model.Decision
import ch.orellbuehler.acolyte.api.model.DecisionCopy
import ch.orellbuehler.acolyte.api.model.DecisionRead
import ch.orellbuehler.acolyte.api.model.DownloadRow
import ch.orellbuehler.acolyte.api.model.DownloaderSettings
import ch.orellbuehler.acolyte.feature.Phase
import ch.orellbuehler.acolyte.feature.acquisition.downloaders.SettingsDownloaderRulesPresenter
import ch.orellbuehler.acolyte.feature.acquisition.downloaders.SettingsDownloaderSwitch
import ch.orellbuehler.acolyte.feature.downloads.CompareSide
import ch.orellbuehler.acolyte.feature.downloads.DecisionCompare
import ch.orellbuehler.acolyte.feature.downloads.DownloadBadges
import ch.orellbuehler.acolyte.feature.downloads.DownloadGroups
import ch.orellbuehler.acolyte.feature.downloads.DownloadsPresenter
import ch.orellbuehler.acolyte.feature.downloads.LabelFixed
import ch.orellbuehler.acolyte.feature.downloads.LabelKind
import ch.orellbuehler.acolyte.feature.downloads.LabelPick
import ch.orellbuehler.acolyte.live.LiveStatus
import ch.orellbuehler.acolyte.session.Role
import io.ktor.http.content.TextContent
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class Downloads14Test {
    private val view =
        """{"downloads":[
            {"id":21,"state":"seeding","phase":"done","progress":1,"name":"Heat.1995.1080p","title":"Heat","title_id":40,"kind":"movie",
             "can_act":true,"protocol":"torrent","downloader_kind":"qbittorrent","downloader_id":2,"hash":"h1","size":1000,"ratio":1.0,
             "tracker":"a.example","group":"g1","automatic":true,"category":"movies","tags":["keep"],"requested_by":"sam",
             "up_speed":100,"seeds":3,"updated_at":"2026-11-20T10:00:00Z"},
            {"id":22,"state":"stalled","phase":"stalled","progress":1,"name":"Heat.1995.1080p.b","title":"Heat","title_id":40,"kind":"movie",
             "can_act":true,"protocol":"torrent","downloader_kind":"qbittorrent","downloader_id":2,"hash":"h2","size":1000,"ratio":3.0,
             "tracker":"b.example","group":"g1","category":"movies","up_speed":50,"seeds":2,"updated_at":"2026-11-20T10:00:00Z"},
            {"id":23,"state":"downloading","phase":"downloading","progress":0.3,"active":true,"name":"Lost.S01","title":"Lost","kind":"show",
             "can_act":true,"protocol":"torrent","downloader_kind":"qbittorrent","downloader_id":2,"hash":"h3","tracker":"a.example",
             "category":"shows","requested_by":"ana","updated_at":"2026-11-20T10:00:00Z"},
            {"id":24,"state":"downloading","phase":"downloading","progress":0.1,"active":true,"name":"Alone","title":"Alone","kind":"movie",
             "can_act":true,"protocol":"torrent","downloader_kind":"qbittorrent","downloader_id":3,"hash":"h4","group":"g1",
             "updated_at":"2026-11-20T10:00:00Z"}
        ],"clients":[],"outside_total":0,"next_cursor":""}"""

    private class Setup(
        val server: FakeServer,
        val presenter: DownloadsPresenter,
    )

    private fun setup(): Setup {
        val server = FakeServer()
        server.json("GET", "/api/v1/downloads/view", view)
        server.json("GET", "/api/v1/imports", """{"imports":[]}""")
        server.json("GET", "/api/v1/needs-decision", """{"items":[],"count":0}""")
        server.json("GET", "/api/v1/titles", """{"titles":[]}""")
        server.json("GET", "/api/v1/downloaders", """{"downloaders":[]}""")
        server.json("GET", "/api/v1/settings/downloaders", "{}")
        server.json("GET", "/api/v1/downloads/clients", """{"clients":[]}""")
        server.json("GET", "/api/v1/downloads/matches", """{"matches":[],"counts":{},"pending":0}""")
        server.json("POST", "/api/v1/downloads/refresh", """{"ok":true}""")
        val account = downloadsAccount()
        val client = server.client(listOf(FakeServer.SESSION), csrf = "token")
        val api = Api({ client }, MutableSharedFlow(extraBufferCapacity = 16))
        val badges = DownloadBadges(api, { account })
        return Setup(server, DownloadsPresenter(api, MutableStateFlow(LiveStatus.LIVE), badges, { account }))
    }

    private fun rows(): List<DownloadRow> =
        ApiJson.lenient
            .decodeFromString(
                ch.orellbuehler.acolyte.api.model.DownloadsView
                    .serializer(),
                view,
            ).downloads

    @Test
    fun crossSeedsShowAsOneRow() {
        val grouped = DownloadGroups.group(rows())
        assertEquals(listOf(21L, 23L, 24L), grouped.map { it.id })
        val one = grouped.first()
        assertEquals(listOf(21L, 22L), one.members.map { it.id })
        assertEquals("stalled", one.phase)
        assertEquals(5, one.seeds)
        assertEquals(150, one.upSpeed)
        assertEquals(4.0, one.ratio)
        assertEquals("a.example +1", DownloadGroups.trackerLine(one))
        assertEquals(listOf(21L, 22L, 23L, 24L), DownloadGroups.expand(grouped).map { it.id })
    }

    @Test
    fun theLeadIsTheOneHolyArrsSent() {
        val outside = rows()[0].copy(outside = true, clientItem = true, id = 0)
        assertEquals(22L, DownloadGroups.lead(listOf(outside, rows()[1])).id)
    }

    @Test
    fun theListShowsOneRowPerGroupAndCountsIt() =
        runTest {
            val s = setup()
            s.presenter.load()
            val state = s.presenter.state.value
            assertEquals(Phase.READY, state.status.phase)
            assertEquals(3, state.total)
            val item = assertNotNull(state.item("d21"))
            assertEquals(2, item.copies.size)
            assertEquals("a.example +1", item.trackerLine)
            assertEquals(listOf("d21", "d22"), s.presenter.removePlan(listOf("d21"))?.keys)
        }

    @Test
    fun filtersNarrowByWhoCategoryAndTag() =
        runTest {
            val s = setup()
            s.presenter.load()
            val options = s.presenter.state.value.labelOptions
            assertEquals(listOf(LabelFixed.AUTOMATIC, null, null), options.who.map { it.fixed })
            assertEquals(listOf("ana", "sam"), options.who.filter { it.fixed == null }.map { it.label })
            assertEquals(listOf("movies", "shows"), options.category.filter { it.fixed == null }.map { it.label })
            assertEquals(LabelFixed.MISSING, options.category.first().fixed)
            s.presenter.setLabel(LabelKind.WHO, DownloadGroups.AUTOMATIC)
            assertEquals(
                listOf("d21"),
                s.presenter.state.value.items
                    .map { it.key },
            )
            assertEquals(1, s.presenter.state.value.filter.filtersOn)
            s.presenter.setLabel(LabelKind.WHO, "")
            s.presenter.setLabel(LabelKind.CATEGORY, "=shows")
            assertEquals(
                listOf("d23"),
                s.presenter.state.value.items
                    .map { it.key },
            )
            s.presenter.setLabel(LabelKind.CATEGORY, "")
            s.presenter.setLabel(LabelKind.TAG, "=keep")
            assertEquals(
                listOf("d21"),
                s.presenter.state.value.items
                    .map { it.key },
            )
            s.presenter.setLabel(LabelKind.TAG, DownloadGroups.NONE)
            assertEquals(
                listOf("d23", "d24"),
                s.presenter.state.value.items
                    .map { it.key },
            )
            s.presenter.clearFilters()
            assertEquals(3, s.presenter.state.value.items.size)
            assertEquals(0, s.presenter.state.value.filter.filtersOn)
        }

    @Test
    fun aPickWhoseRowsAreGoneStopsNarrowing() {
        val options = DownloadGroups.allOptions(rows())
        val live = DownloadGroups.live(LabelPick(who = "=zed", category = "=movies"), options)
        assertEquals("", live.who)
        assertEquals("=movies", live.category)
        assertTrue(DownloadGroups.options(rows().map { it.copy(requestedBy = "", automatic = false) }, LabelKind.WHO).isEmpty())
    }

    @Test
    fun aDeletedPersonShowsTheirName() {
        val options = DownloadGroups.options(listOf(rows()[0].copy(requestedBy = "bo⁣12")), LabelKind.WHO)
        val gone = options.first { it.fixed == null }
        assertEquals("bo", gone.label)
        assertTrue(gone.gone)
    }

    @Test
    fun checkAgainReadsEveryDownloaderThenReloads() =
        runTest {
            val s = setup()
            s.presenter.load()
            val before = s.server.recorded().count { it.path == "/api/v1/downloads/view" }
            s.presenter.checkAgain()
            val requests = s.server.recorded()
            assertEquals(1, requests.count { it.method == "POST" && it.path == "/api/v1/downloads/refresh" })
            assertTrue(requests.count { it.path == "/api/v1/downloads/view" } > before)
            assertFalse(s.presenter.state.value.refreshing)
            assertEquals(null, s.presenter.state.value.actionError)
        }

    @Test
    fun checkAgainFailureLandsInTheState() =
        runTest {
            val s = setup()
            s.server.json("POST", "/api/v1/downloads/refresh", """{"error":"nope"}""", 500)
            s.presenter.load()
            s.presenter.checkAgain()
            assertNotNull(s.presenter.state.value.actionError)
            assertFalse(s.presenter.state.value.refreshing)
        }

    @Test
    fun theCopyOnDiskSitsBesideTheDownload() {
        val d =
            Decision(
                why = "conflict",
                hasCopy = true,
                copy =
                    DecisionCopy(
                        name = "The.Dark.Knight.2008.IMAX.mkv",
                        size = 35561900680,
                        runtime = 152,
                        read =
                            DecisionRead(
                                resolution = 2160,
                                source = "bluray",
                                hdr = listOf("dv"),
                                channels = "5.1",
                                edition = listOf("IMAX"),
                                group = "E",
                            ),
                    ),
                incoming =
                    DecisionCopy(
                        name = "x",
                        size = 8_000_000_000,
                        read = DecisionRead(resolution = 1080, source = "web_dl", group = "GRP"),
                    ),
            )
        val lines = DecisionCompare.lines(d)
        assertEquals(listOf(CompareSide.ON_DISK, CompareSide.DOWNLOADED), lines.map { it.side })
        assertEquals(
            "33.1 GB · 4K · BluRay · Dolby Vision · 5.1 · IMAX · 152m · -E".replace("33.1", "33"),
            lines[0].facts.replace("33.1", "33"),
        )
        assertEquals("7.5 GB · 1080p · WEB-DL · -GRP", lines[1].facts)
        assertTrue(DecisionCompare.lines(Decision(why = "ran_out")).isEmpty())
        assertEquals(1, DecisionCompare.lines(Decision(incoming = DecisionCopy(name = "x", size = 1024))).size)
        assertEquals("1.0 KB", DecisionCompare.bytes(1024))
    }

    @Test
    fun decisionsReadTheCopyFields() {
        val d =
            ApiJson.lenient.decodeFromString(
                Decision.serializer(),
                """{"slot_id":1,"has_copy":true,"copy":{"name":"a.mkv","size":5,"read":{"resolution":1080,"edition":["IMAX"]},"runtime":90},"incoming":{"name":"b"}}""",
            )
        assertEquals(90, d.copy?.runtime)
        assertEquals(listOf("IMAX"), d.copy?.read?.edition)
        assertEquals("b", d.incoming?.name)
    }

    @Test
    fun theSwitchesSendAutoDownloadsAndRemoveStalled() =
        runTest {
            val server = FakeServer()
            server.json(
                "GET",
                "/api/v1/settings/downloaders",
                """{"remove_failed":true,"remove_stalled":true,"auto_downloads":true,"downloads_auto_import":false}""",
            )
            server.on("PUT", "/api/v1/settings/downloaders") { respondJson((it.body as TextContent).text) }
            val presenter = SettingsDownloaderRulesPresenter(server.api()) { testAccount(Role.OWNER, emptyList()) }
            presenter.load()
            val loaded = presenter.state.value
            assertTrue(loaded.flag(SettingsDownloaderSwitch.AUTO_DOWNLOADS))
            assertTrue(loaded.flag(SettingsDownloaderSwitch.REMOVE_STALLED))
            assertFalse(loaded.flag(SettingsDownloaderSwitch.AUTO_IMPORT))
            assertTrue(loaded.showRemoveStalled)
            presenter.setSwitch(SettingsDownloaderSwitch.AUTO_DOWNLOADS, false)
            presenter.setSwitch(SettingsDownloaderSwitch.REMOVE_STALLED, false)
            presenter.setSwitch(SettingsDownloaderSwitch.AUTO_IMPORT, true)
            presenter.save()
            val body = server.request("PUT", "/api/v1/settings/downloaders").body.orEmpty()
            assertTrue("\"auto_downloads\":false" in body, body)
            assertTrue("\"remove_stalled\":false" in body, body)
            assertTrue("\"downloads_auto_import\":true" in body, body)
            presenter.setSwitch(SettingsDownloaderSwitch.REMOVE_FAILED, false)
            assertFalse(presenter.state.value.showRemoveStalled)
        }

    @Test
    fun settingsKeepTheirDefaultsWhenTheServerLeavesFieldsOut() {
        val s = ApiJson.lenient.decodeFromString(DownloaderSettings.serializer(), "{}")
        assertTrue(s.autoDownloads)
        assertTrue(s.removeStalled)
        assertFalse(s.downloadsAutoImport)
    }

    private val ownedShow =
        """{"id":5,"kind":"show","name":"Lost","ids":{"tmdb":"4607"},"keep_up_to_date":true,"artwork":[],"genres":[],"people":[],"tags":[],
           "versions":[{"id":1,"label":"Main","main":true,"downloader_id":2,"category":"tv"}],"asks":[],
           "show":{"details_source":"tmdb","seasons":[]}}"""

    private fun title(server: FakeServer) =
        ch.orellbuehler.acolyte.feature.title.TitlePresenter(
            server.api(server.client(listOf(FakeServer.SESSION), csrf = "c")),
            "",
            "",
            5,
            false,
            testAccount(Role.OWNER, emptyList()),
            "en",
        )

    @Test
    fun aVersionCarriesItsDownloaderAndCategory() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/titles/5", ownedShow)
            server.json("POST", "/api/v1/titles/5/versions", """{"id":3,"label":"4K"}""", 201)
            server.json("PUT", "/api/v1/titles/5/versions/1", "{}")
            val presenter = title(server)
            presenter.load()
            val version =
                presenter.state.value.owned
                    ?.versions
                    ?.first()
            assertEquals(2L, version?.downloaderId)
            assertEquals("tv", version?.category)
            assertTrue(presenter.addVersion("4K", 4, 3, true, "", "", "", "follow", 2, " uhd "))
            val added = server.request("POST", "/api/v1/titles/5/versions").body.orEmpty()
            assertTrue("\"downloader_id\":2" in added && "\"category\":\"uhd\"" in added, added)
            assertTrue(presenter.addVersion("Plain", 4, 3, true, "", "", "", "follow"))
            val plain = server.request("POST", "/api/v1/titles/5/versions").body.orEmpty()
            assertTrue("downloader_id" !in plain && "category" !in plain, plain)
            assertTrue(presenter.changeVersion(1, "Main", 0, true, "", "follow", 0, ""))
            val cleared = server.request("PUT", "/api/v1/titles/5/versions/1").body.orEmpty()
            assertTrue("\"downloader_id\":0" in cleared && "\"category\":\"\"" in cleared, cleared)
        }
}
