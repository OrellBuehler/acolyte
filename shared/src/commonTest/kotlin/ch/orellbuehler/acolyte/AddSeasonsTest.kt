package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.api.model.AskShowSeason
import ch.orellbuehler.acolyte.api.model.LookupShow
import ch.orellbuehler.acolyte.api.model.TitleAsk
import ch.orellbuehler.acolyte.api.model.TitleSeasonBrief
import ch.orellbuehler.acolyte.feature.title.AddSeasons
import ch.orellbuehler.acolyte.feature.title.AddTitlePresenter
import ch.orellbuehler.acolyte.feature.title.PICK_SEASONS
import ch.orellbuehler.acolyte.feature.title.SeasonRow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AddSeasonsTest {
    @Test
    fun ordersSeasonsAndMarksTheAskedOnes() {
        assertEquals(
            listOf(SeasonRow(0, false), SeasonRow(1, false), SeasonRow(2, true)),
            AddSeasons.rows(listOf(2, 0, 1), listOf(2), true),
        )
    }

    @Test
    fun aWholeShowAskCoversEverySeason() {
        assertTrue(AddSeasons.rows(listOf(1, 2), emptyList(), true).all { it.asked })
        assertFalse(AddSeasons.rows(listOf(1), emptyList(), false).single().asked)
        assertTrue(AddSeasons.rows(emptyList(), emptyList(), false).isEmpty())
    }

    @Test
    fun selectAllLeavesSpecialsAndAskedSeasonsOff() {
        assertEquals(listOf(1), AddSeasons.selectAll(AddSeasons.rows(listOf(0, 1, 2), listOf(2), true)))
        assertEquals(listOf(0), AddSeasons.selectAll(listOf(SeasonRow(0, false))))
    }

    @Test
    fun aTurnedDownAskCoversNothingAndCountsComeFromTheDetails() {
        val show =
            LookupShow(
                seasons = listOf(AskShowSeason(1), AskShowSeason(2)),
                ask = TitleAsk(state = "turned_down", seasons = listOf(1)),
            )
        val rows =
            AddSeasons.rows(
                show,
                listOf(TitleSeasonBrief(number = 1, episodeCount = 8), TitleSeasonBrief(number = 2, episodeCount = 1)),
            )
        assertEquals(listOf(SeasonRow(1, false, 8), SeasonRow(2, false, 1)), rows)
    }

    private val show =
        LookupShow(
            source = "tmdb",
            name = "Lost",
            ids = mapOf("tmdb" to "4607"),
            seasons = listOf(AskShowSeason(0), AskShowSeason(1), AskShowSeason(2), AskShowSeason(3)),
            ask = TitleAsk(state = "asked", seasons = listOf(3)),
        )

    private fun FakeServer.choices() {
        json("GET", "/api/v1/library-folders", """{"library_folders":[{"id":3,"path":"/t","kind":"show","label":"TV","health":"ok"}]}""")
        json("GET", "/api/v1/pick-rules", """{"pick_rules":[{"id":4,"name":"Standard","kinds":[],"preset":true}]}""")
        json("GET", "/api/v1/settings/title-defaults", """{"show":{"library_folder_id":3,"pick_rules_id":4,"keep_up_to_date":true}}""")
        json(
            "GET",
            "/api/v1/settings/shows",
            """{"season_choice":"all","new_seasons":"all","episode_order":"aired","details_source":"tmdb"}""",
        )
    }

    private fun presenter(server: FakeServer) =
        AddTitlePresenter(
            server.api(),
            "show",
            "Lost",
            "4607",
            show,
            true,
            false,
            false,
            emptyList(),
            0,
            null,
            listOf(TitleSeasonBrief(number = 1, episodeCount = 25)),
        ) {}

    @Test
    fun pickingSeasonsSendsSeasonNumbersInsteadOfTheChoice() =
        runTest {
            val server = FakeServer()
            server.choices()
            server.json("POST", "/api/v1/shows", """{"title":{"id":9,"kind":"show","name":"Lost"}}""", 201)
            val add = presenter(server)
            add.load()
            assertTrue(add.state.value.canPickSeasons)
            assertEquals(
                listOf(0, 1, 2, 3),
                add.state.value.seasonRows
                    .map { it.number },
            )
            assertEquals(
                25,
                add.state.value.seasonRows[1]
                    .episodes,
            )
            add.setSeasons(PICK_SEASONS)
            assertFalse(add.state.value.canSubmit)
            add.toggleSeason(3, true)
            assertTrue(
                add.state.value.chosenSeasons
                    .isEmpty(),
            )
            add.toggleAllSeasons()
            assertEquals(listOf(1, 2), add.state.value.chosenSeasons)
            assertTrue(add.state.value.allSeasonsChosen)
            add.toggleSeason(0, true)
            add.toggleSeason(1, false)
            assertEquals(listOf(0, 2), add.state.value.chosenSeasons)
            add.toggleAllSeasons()
            assertEquals(listOf(1, 2), add.state.value.chosenSeasons)
            add.toggleAllSeasons()
            assertTrue(
                add.state.value.chosenSeasons
                    .isEmpty(),
            )
            assertFalse(add.state.value.canSubmit)
            add.toggleSeason(2, true)
            assertTrue(add.state.value.canSubmit)
            add.submit()
            val body = server.request("POST", "/api/v1/shows").body.orEmpty()
            assertTrue("\"season_numbers\":[2]" in body, body)
            assertFalse("\"seasons\"" in body, body)
            assertEquals(9L, add.state.value.addedId)
        }

    @Test
    fun otherChoicesStillSendTheSeasonsWord() =
        runTest {
            val server = FakeServer()
            server.choices()
            server.json("POST", "/api/v1/shows", """{"title":{"id":9,"kind":"show","name":"Lost"}}""", 201)
            val add = presenter(server)
            add.load()
            add.setSeasons("latest")
            add.toggleSeason(1, true)
            add.submit()
            val body = server.request("POST", "/api/v1/shows").body.orEmpty()
            assertTrue("\"seasons\":\"latest\"" in body, body)
            assertFalse("season_numbers" in body, body)
        }

    @Test
    fun withoutSeasonsThereIsNothingToPick() =
        runTest {
            val server = FakeServer()
            val add =
                AddTitlePresenter(server.api(), "show", "Lost", "4607", null, false, false, false, emptyList(), 0, null) {}
            assertFalse(add.state.value.canPickSeasons)
        }
}
