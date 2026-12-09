package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.api.Api
import ch.orellbuehler.acolyte.api.ApiJson
import ch.orellbuehler.acolyte.api.model.Ask
import ch.orellbuehler.acolyte.api.model.AskList
import ch.orellbuehler.acolyte.api.model.AskStep
import ch.orellbuehler.acolyte.feature.Tone
import ch.orellbuehler.acolyte.feature.requests.AskDownloadPhase
import ch.orellbuehler.acolyte.feature.requests.RequestsInbox
import ch.orellbuehler.acolyte.feature.requests.RequestsPresenter
import ch.orellbuehler.acolyte.feature.requests.Stage
import ch.orellbuehler.acolyte.feature.requests.StepKind
import ch.orellbuehler.acolyte.feature.requests.downloadProgress
import ch.orellbuehler.acolyte.feature.requests.inFlight
import ch.orellbuehler.acolyte.feature.requests.life
import ch.orellbuehler.acolyte.feature.requests.stepKind
import ch.orellbuehler.acolyte.live.LiveEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RequestsProgressTest {
    private fun approved(
        step: String? = "downloading",
        download: String =
            """{"phase":"downloading","downloads":1,"size":4000,"size_done":1000,"size_left":3000,"progress":0.25,"eta":600}""",
    ): Ask {
        val stepJson = step?.let { ""","step":{"kind":"$it"}""" }.orEmpty()
        val downloadJson = if (download.isEmpty()) "" else ""","download":$download"""
        return ApiJson.lenient.decodeFromString(Ask.serializer(), askJson(1, "approved", titleId = 4, extra = stepJson + downloadJson))
    }

    @Test
    fun notKeptIsAStillStageNotProcessing() {
        val ask = approved("not_kept", "")
        assertEquals(Stage.NOT_KEPT, ask.life.stage)
        assertEquals(Tone.WAIT, ask.life.tone)
        assertFalse(ask.inFlight)
        assertEquals(Stage.PROCESSING, approved(null, "").life.stage)
        assertEquals(Stage.PROCESSING, Ask(state = "approved", titleId = 4, step = AskStep("something_new")).life.stage)
    }

    @Test
    fun downloadFillsTheLineBetweenGettingAndEnd() {
        val none = approved(download = "").life.progress
        val quarter = approved().life.progress
        val full = approved(download = """{"phase":"downloading","progress":1.0}""").life.progress
        assertEquals(0.45f + (0.92f - 0.45f) * 0.15f, none, 0.0001f)
        assertEquals(0.45f + (0.92f - 0.45f) * (0.15f + 0.75f * 0.25f), quarter, 0.0001f)
        assertEquals(0.45f + (0.92f - 0.45f) * 0.9f, full, 0.0001f)
        val importing = approved("importing", """{"phase":"importing","progress":1.0}""").life.progress
        assertEquals(0.92f - 0.03f, importing, 0.0001f)
        val outOfRange = approved(download = """{"phase":"downloading","progress":7.0}""").life.progress
        assertEquals(full, outOfRange, 0.0001f)
    }

    @Test
    fun progressWordsFromTheDownload() {
        val progress = assertNotNull(approved().downloadProgress)
        assertEquals(AskDownloadPhase.DOWNLOADING, progress.phase)
        assertEquals(25, progress.percent)
        assertEquals(4000, progress.size)
        assertEquals(1000, progress.done)
        assertEquals(600, progress.etaSeconds)
        assertTrue(progress.showsPercent)
        assertTrue(progress.showsDone)
        assertTrue(progress.showsEta)
        assertFalse(progress.showsPhase)

        val unsized = assertNotNull(approved(download = """{"phase":"stalled","downloads":2,"progress":0.5}""").downloadProgress)
        assertEquals(AskDownloadPhase.STALLED, unsized.phase)
        assertFalse(unsized.showsSize)
        assertFalse(unsized.showsEta)
        assertTrue(unsized.showsPhase)
        assertEquals(50, unsized.percent)

        val waiting =
            assertNotNull(
                approved("importing", """{"phase":"waiting_to_import","size":900,"size_done":900,"progress":1}""").downloadProgress,
            )
        assertFalse(waiting.showsPercent)
        assertTrue(waiting.showsSize)
        assertFalse(waiting.showsDone)

        assertNull(approved(download = "").downloadProgress)
        assertNull(approved(download = """{"phase":"unheard_of","progress":0.5}""").downloadProgress)
        assertNull(Ask(state = "asked", download = approved().download).downloadProgress)
        assertNull(Ask(state = "approved", titleId = 0, download = approved().download).downloadProgress)
    }

    @Test
    fun answersDecodeWithAndWithoutTheDownload() {
        val list =
            ApiJson.lenient.decodeFromString(
                AskList.serializer(),
                """{"asks":[${askJson(1, "approved", titleId = 4, extra = ""","download":{"phase":"paused","progress":0.1}""")}],""" +
                    """"counts":{"pending":0,"processing":1,"done":3,"failed":0,"turned_down":2},"total":1}""",
            )
        assertEquals(2, list.counts.turnedDown)
        assertEquals(
            "paused",
            list.asks
                .single()
                .download
                ?.phase,
        )
        assertNull(
            list.asks
                .single()
                .download
                ?.eta,
        )
        val old =
            ApiJson.lenient.decodeFromString(
                AskList.serializer(),
                """{"asks":[],"counts":{"pending":1,"processing":0,"done":0,"failed":0}}""",
            )
        assertEquals(0, old.counts.turnedDown)
        assertNull(ApiJson.lenient.decodeFromString(Ask.serializer(), askJson(2)).download)
    }

    private fun TestScope.presenter(
        server: FakeServer,
        events: List<LiveEvent>,
    ): RequestsPresenter {
        val client = server.client(listOf(FakeServer.SESSION))
        val api = Api({ client }, flowOf(*events.toTypedArray()))
        val account = testAccount()
        return RequestsPresenter(api, { account }, RequestsInbox(api) { account }, backgroundScope)
    }

    private fun FakeServer.stubs(vararg asks: String) {
        json("GET", "/api/v1/reports", """{"open":0,"reports":[]}""")
        json("GET", "/api/v1/messages", """{"messages":[],"unread":0,"waiting":0}""")
        on("POST", "/api/v1/messages/read") { respondJson("", 204) }
        json(
            "GET",
            "/api/v1/asks",
            """{"asks":[${asks.joinToString(
                ",",
            )}],"counts":{"pending":0,"processing":${asks.size},"done":0,"failed":0},"total":${asks.size}}""",
        )
    }

    private val taken = LiveEvent("ask_removed", Json.parseToJsonElement("""{"id":1}"""), "e-end")

    private suspend fun RequestsPresenter.untilTaken() {
        withContext(Dispatchers.Default) { withTimeout(10_000) { state.first { it.asks.isEmpty() } } }
    }

    private fun readsOf(server: FakeServer) = server.requests.toList().count { it.method == "GET" && it.path == "/api/v1/asks" }

    private val downloading =
        ""","step":{"kind":"downloading"},"download":{"phase":"downloading","size":100,"size_done":10,"progress":0.1}"""

    @Test
    fun anAskEventKeepsTheDownloadItDoesNotCarry() =
        runTest {
            val server = FakeServer()
            server.stubs(askJson(1, "approved", titleId = 4, extra = downloading))
            val event =
                LiveEvent(
                    "ask",
                    Json.parseToJsonElement(askJson(1, "approved", titleId = 4, extra = ""","step":{"kind":"downloading"}""")),
                    "e-1",
                )
            val presenter = presenter(server, listOf(event))
            presenter.load()
            backgroundScope.launch { presenter.watch() }
            runCurrent()
            val ask =
                presenter.state.value.asks
                    .single()
            assertEquals(0.1, ask.download?.progress)
            assertEquals(1, readsOf(server))
        }

    @Test
    fun anAskThatIsNoLongerApprovedLosesItsDownload() =
        runTest {
            val server = FakeServer()
            server.stubs(askJson(1, "approved", titleId = 4, extra = downloading))
            val event = LiveEvent("ask", Json.parseToJsonElement(askJson(1, "available", titleId = 4)), "e-1")
            val presenter = presenter(server, listOf(event))
            presenter.load()
            backgroundScope.launch { presenter.watch() }
            runCurrent()
            val ask =
                presenter.state.value.asks
                    .single()
            assertEquals("available", ask.state)
            assertNull(ask.download)
        }

    @Test
    fun downloadEventsReadTheListAgainOnceInAWhile() =
        runTest {
            val server = FakeServer()
            server.stubs(askJson(1, "approved", titleId = 4, extra = downloading))
            val events =
                listOf(
                    LiveEvent("download", Json.parseToJsonElement("""{"ID":9,"State":"downloading"}"""), "e-1"),
                    LiveEvent("dl", Json.parseToJsonElement("""{"upsert":[{"id":9}]}"""), "e-2"),
                    LiveEvent("title", Json.parseToJsonElement("""{"id":4}"""), "e-3"),
                    taken,
                )
            val presenter = presenter(server, events)
            presenter.load()
            backgroundScope.launch { presenter.watch() }
            presenter.untilTaken()
            assertEquals(2, readsOf(server))
        }

    @Test
    fun downloadEventsReadNothingWhenNothingIsOnTheWay() =
        runTest {
            val server = FakeServer()
            server.stubs(askJson(1, "available", titleId = 4))
            val events = listOf(LiveEvent("download", Json.parseToJsonElement("""{"ID":9,"State":"downloading"}"""), "e-1"), taken)
            val presenter = presenter(server, events)
            presenter.load()
            backgroundScope.launch { presenter.watch() }
            presenter.untilTaken()
            assertEquals(1, readsOf(server))
        }

    @Test
    fun theStepKindReadsNotKept() {
        assertEquals(StepKind.NOT_KEPT, approved("not_kept", "").stepKind)
    }
}
