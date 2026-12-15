package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.api.model.HeldBetterCopy
import ch.orellbuehler.acolyte.api.model.OwnedTitle
import ch.orellbuehler.acolyte.feature.title.FeedbackKind
import ch.orellbuehler.acolyte.feature.title.HeldFactKind
import ch.orellbuehler.acolyte.feature.title.KeepLook
import ch.orellbuehler.acolyte.feature.title.TitleLibraryLogic
import ch.orellbuehler.acolyte.feature.title.TitlePageExtras
import ch.orellbuehler.acolyte.feature.title.TitlePresenter
import ch.orellbuehler.acolyte.feature.title.TrailerWord
import ch.orellbuehler.acolyte.session.Account
import ch.orellbuehler.acolyte.session.Role
import ch.orellbuehler.acolyte.session.SignInMethod
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TitlePageTest {
    private val account =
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
            serverVersion = "1.4.0",
            avatarPath = null,
            mustSetUpTwoFactor = false,
            isKid = false,
            safeMode = false,
        )

    private val movie =
        """{"id":7,"kind":"movie","name":"Heat","provider_name":"Heat","custom_name":false,"ids":{"tmdb":"949"},"keep_up_to_date":true,
           "artwork":[],"genres":[],"people":[],"tags":[],"versions":[{"id":1,"label":"Main","main":true},{"id":2,"label":"4K","keep_up_to_date":true}],
           "asks":[],"slots":[{"id":11,"version":"Main","version_id":1,"state":"have","length_off":"10 min shorter",
           "file":{"ID":3,"Quality":{"resolution":2160,"hdr":["dv","hdr10"],"audio":"atmos"},
           "MediaInfo":{"video_codec":"hevc","bitrate":54000000,"dv_profile":8,"audio_codec":"truehd","audio_channels":"7.1","runtime_seconds":10200}}}]}"""

    private fun presenter(server: FakeServer) =
        TitlePresenter(server.api(server.client(listOf(FakeServer.SESSION), csrf = "c")), "", "", 7, false, account, "en")

    private fun owned(json: String = movie) = Json { ignoreUnknownKeys = true }.decodeFromString(OwnedTitle.serializer(), json)

    @Test
    fun fileDetailsNameCodecBitrateRangeAudioAndRuntime() {
        val file = owned().slots.first().file!!
        assertEquals(
            listOf("HEVC", "54 Mbps", "Dolby Vision P8 + HDR10", "TrueHD Atmos 7.1", "2h 50m"),
            TitleLibraryLogic.fileDetails(file),
        )
    }

    @Test
    fun bitrateKeepsOneDecimalBelowTenMegabits() {
        assertEquals("5.4 Mbps", TitleLibraryLogic.bitrateWords(5_450_000.0))
        assertEquals("800 kbps", TitleLibraryLogic.bitrateWords(800_000.0))
    }

    @Test
    fun keepLookIsFullPartOrOffForAShow() {
        fun show(
            keep: Boolean,
            newSeasons: String,
            vararg seasons: String,
        ) = owned(
            """{"id":5,"kind":"show","keep_up_to_date":$keep,"show":{"new_seasons":"$newSeasons","seasons":[${seasons.joinToString(
                ",",
            )}]}}""",
        )

        val on = """{"number":1,"keep_up_to_date":true,"episodes":10,"kept":10}"""
        val part = """{"number":2,"keep_up_to_date":true,"episodes":10,"kept":4}"""
        val off = """{"number":3,"keep_up_to_date":false,"episodes":10,"kept":0}"""
        assertEquals(KeepLook.ON, TitleLibraryLogic.keepLook(show(true, "all", on)))
        assertEquals(KeepLook.PART, TitleLibraryLogic.keepLook(show(true, "all", on, part)))
        assertEquals(KeepLook.PART, TitleLibraryLogic.keepLook(show(true, "none", on, off)))
        assertEquals(KeepLook.OFF, TitleLibraryLogic.keepLook(show(true, "none", off)))
        assertEquals(KeepLook.OFF, TitleLibraryLogic.keepLook(show(false, "all", on)))
        assertTrue(TitleLibraryLogic.nextShowKeep(show(true, "all", on, part)))
        assertFalse(TitleLibraryLogic.nextShowKeep(show(true, "all", on)))
    }

    @Test
    fun ownNameIsEmptyWhenItMatchesTheProviderName() {
        val o = owned()
        assertEquals("", TitleLibraryLogic.ownName(" Heat ", o))
        assertEquals("Heat (1995)", TitleLibraryLogic.ownName("Heat (1995)", o))
    }

    @Test
    fun heldRowsCompareTheHeldFilesWithTheRelease() {
        val copy =
            Json { ignoreUnknownKeys = true }.decodeFromString(
                HeldBetterCopy.serializer(),
                """{"release":{"id":9,"size":9000,"points":80,"read":{"resolution":2160,"source":"remux","group":"ABC"}},"slot_id":11,
                   "files":[{"size":4000,"points":50,"read":{"resolution":1080,"source":"web_dl","group":"XYZ"}}]}""",
            )
        val rows = TitlePageExtras.heldRows(copy).associateBy { it.kind }
        assertEquals("1080p", rows.getValue(HeldFactKind.RESOLUTION).was)
        assertEquals("4K", rows.getValue(HeldFactKind.RESOLUTION).now)
        assertEquals("Remux", rows.getValue(HeldFactKind.SOURCE).now)
        assertEquals(4000, rows.getValue(HeldFactKind.SIZE).wasBytes)
        assertEquals("50", rows.getValue(HeldFactKind.POINTS).was)
        assertNull(rows[HeldFactKind.HDR])
    }

    @Test
    fun trailerRowOnlyShowsWhenTheServerAllowsIt() {
        assertNull(TitlePageExtras.trailerRow(null))
        val saved =
            Json.decodeFromString(
                ch.orellbuehler.acolyte.api.model.TitleTrailer
                    .serializer(),
                """{"state":"saved","height":1080,"can":true}""",
            )
        val row = assertNotNull(TitlePageExtras.trailerRow(saved))
        assertEquals(TrailerWord.SAVED_AT, row.word)
        assertTrue(row.again)
        val no = saved.copy(can = false)
        assertNull(TitlePageExtras.trailerRow(no))
    }

    @Test
    fun customNameIsSentAndAnEmptyOneResets() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/titles/7", movie)
            server.json("PUT", "/api/v1/titles/7", """{"title":$movie,"rename_suggested":false}""")
            val title = presenter(server)
            title.load()
            title.setCustomName("Heat (director's cut)")
            assertEquals("""{"custom_name":"Heat (director's cut)"}""", server.request("PUT", "/api/v1/titles/7").body)
            title.setCustomName("Heat")
            assertEquals("""{"custom_name":""}""", server.request("PUT", "/api/v1/titles/7").body)
        }

    @Test
    fun seasonFoldersAreSentAsOnOffOrEmpty() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/titles/7", movie)
            server.json("PUT", "/api/v1/titles/7", """{"title":$movie,"rename_suggested":false}""")
            val title = presenter(server)
            title.load()
            title.setSeasonFolders("off")
            assertEquals("""{"season_folders":"off"}""", server.request("PUT", "/api/v1/titles/7").body)
        }

    @Test
    fun theOwnerMarksAMovieWatched() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/titles/7", movie)
            server.json("GET", "/api/v1/my/watched", """{"enabled":true,"linked":false,"movies":[],"shows":{}}""")
            server.json("PUT", "/api/v1/titles/7/watched", """{"saved":true}""")
            val title = presenter(server)
            title.load()
            title.toggleWatched()
            assertEquals("""{"watched":true}""", server.request("PUT", "/api/v1/titles/7/watched").body)
            assertTrue(title.state.value.watched)
            assertEquals(
                FeedbackKind.MARKED_WATCHED,
                title.state.value.feedback
                    ?.kind,
            )
        }

    @Test
    fun savingTheTrailerPostsAndShowsTheState() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/titles/7", movie)
            server.json("GET", "/api/v1/titles/7/trailer", """{"state":"","can":true}""")
            server.json("POST", "/api/v1/titles/7/trailer", """{"state":"saving","can":true}""", 202)
            val title = presenter(server)
            title.load()
            assertEquals(
                TrailerWord.MISSING,
                title.state.value.trailerRow
                    ?.word,
            )
            title.saveTrailer()
            assertEquals(
                TrailerWord.SAVING,
                title.state.value.trailerRow
                    ?.word,
            )
            assertEquals(
                FeedbackKind.TRAILER_STARTED,
                title.state.value.feedback
                    ?.kind,
            )
        }

    @Test
    fun choosingAHeldCopySendsItsSlots() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/titles/7", movie)
            server.json("POST", "/api/v1/releases/9/choose", """{"sent":true}""")
            val title = presenter(server)
            title.load()
            val copy =
                Json { ignoreUnknownKeys = true }.decodeFromString(
                    HeldBetterCopy.serializer(),
                    """{"release":{"id":9},"slot_ids":[11,12],"files":[]}""",
                )
            assertTrue(title.replaceWithHeld(copy, force = false))
            assertEquals("""{"force":false,"slot_ids":[11,12]}""", server.request("POST", "/api/v1/releases/9/choose").body)
        }

    @Test
    fun removingACopyAsksBeforeDroppingHeldFiles() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/titles/7", movie)
            server.on("DELETE", "/api/v1/titles/7/versions/2") {
                if (it.url.encodedQuery == "held=drop") respondJson("{}", 204) else respondJson("""{"error":"held files","held":3}""", 409)
            }
            val title = presenter(server)
            title.load()
            title.removeVersion(2)
            assertEquals(
                3,
                title.state.value.heldAsk
                    ?.files,
            )
            title.removeVersion(2, dropHeld = true)
            assertNull(title.state.value.heldAsk)
            assertEquals("held=drop", server.request("DELETE", "/api/v1/titles/7/versions/2").query)
        }

    @Test
    fun stoppingACopyWithItsFilesPlansFirstAndAsksForProtectedOnes() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/titles/7", movie)
            var plans = 0
            server.on("POST", "/api/v1/titles/7/delete") {
                val body = (it.body as io.ktor.http.content.TextContent).text
                if ("\"apply\":true" in body) {
                    respondJson("""{"applied":true,"held":[{"file_id":3,"path":"a.mkv"}]}""")
                } else if ("\"acknowledge_protection\":true" in body) {
                    plans++
                    respondJson("""{"held":[{"file_id":3,"path":"a.mkv"}],"kept":[]}""")
                } else {
                    plans++
                    respondJson("""{"held":[],"kept":[{"file_id":3,"path":"a.mkv","why":"protected","reason":"protected"}]}""")
                }
            }
            val title = presenter(server)
            title.load()
            val stop = title.versionStop(2, deleteFiles = true)
            stop.load()
            assertTrue(stop.state.value.needsAcknowledge)
            assertFalse(stop.state.value.ready)
            stop.acknowledge()
            assertTrue(stop.state.value.ready)
            assertEquals(1, stop.state.value.files)
            stop.apply()
            assertTrue(stop.state.value.done)
            val body = server.request("POST", "/api/v1/titles/7/delete").body.orEmpty()
            assertTrue("\"version_id\":2" in body && "\"delete_files\":true" in body && "\"acknowledge_protection\":true" in body, body)
            assertEquals(2, plans)
        }

    @Test
    fun aMovieHasNoShowBadgesAndAShowReadsThemFromItsFiles() {
        val show =
            owned(
                """{"id":5,"kind":"show","show":{},"show_files":[{"Quality":{"resolution":2160,"hdr":["dv"],"audio":"atmos"},"MediaInfo":{}}]}""",
            )
        assertEquals(listOf("4K", "Dolby Vision", "Atmos"), TitleLibraryLogic.showBadges(show.showFiles))
        assertTrue(JsonObject(emptyMap()).isEmpty())
    }
}
