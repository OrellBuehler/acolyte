package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.feature.title.SubtitlesPresenter
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class SubtitleWishTest {
    @Test
    fun savingAWishKeepsTheAudioCondition() =
        runTest {
            val server = FakeServer()
            server.json(
                "GET",
                "/api/v1/titles/7/subtitles",
                """{"wishes":[{"ID":1,"item_id":0,"version_id":0,"languages":[{"language":"en","hearing_impaired":"normal","audio":"missing"}]}],"files":[]}""",
            )
            server.json("PUT", "/api/v1/titles/7/subtitle-wish", "{}")
            val presenter = SubtitlesPresenter(server.api(), 7, 0, movie = true, settings = false)
            presenter.load()
            presenter.startEdit()
            presenter.saveEdit()
            assertEquals(
                """{"languages":[{"language":"en","hearing_impaired":"normal","forced":false,"audio":"missing"}]}""",
                server.request("PUT", "/api/v1/titles/7/subtitle-wish").body,
            )
        }
}
