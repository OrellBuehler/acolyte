package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.api.model.AskShowSeason
import ch.orellbuehler.acolyte.api.model.LookupShow
import ch.orellbuehler.acolyte.feature.Phase
import ch.orellbuehler.acolyte.feature.title.AddTitlePresenter
import ch.orellbuehler.acolyte.feature.title.PILOT_SEASONS
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AddPilotTest {
    private val show =
        LookupShow(
            source = "tmdb",
            name = "Lost",
            ids = mapOf("tmdb" to "4607"),
            seasons = listOf(AskShowSeason(1), AskShowSeason(2)),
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
        json("POST", "/api/v1/shows", """{"title":{"id":9,"kind":"show","name":"Lost"}}""", 201)
    }

    @Test
    fun aPilotOnlyShowKeepsNewSeasonsOff() =
        runTest {
            val server = FakeServer()
            server.choices()
            val add = AddTitlePresenter(server.api(), "show", "Lost", "4607", show, true, false, false, emptyList(), 0, null) {}
            add.load()
            add.setSeasons(PILOT_SEASONS)
            assertTrue(add.state.value.newSeasonsLocked)
            assertEquals("none", add.state.value.newSeasonsShown)
            assertFalse(add.state.value.picksSeasons)
            add.submit()
            val body = server.request("POST", "/api/v1/shows").body.orEmpty()
            assertTrue("\"seasons\":\"pilot\"" in body, body)
            assertTrue("\"new_seasons\":\"none\"" in body, body)
        }

    @Test
    fun otherChoicesKeepTheirNewSeasons() =
        runTest {
            val server = FakeServer()
            server.choices()
            val add = AddTitlePresenter(server.api(), "show", "Lost", "4607", show, true, false, false, emptyList(), 0, null) {}
            add.load()
            add.setSeasons("future")
            assertEquals("all", add.state.value.newSeasonsShown)
            add.setSeasons("latest")
            assertFalse(add.state.value.newSeasonsLocked)
            assertEquals("all", add.state.value.newSeasonsShown)
        }

    @Test
    fun aShowOnlyTheTvdbListsIsLookedUpByItsReference() =
        runTest {
            val server = FakeServer()
            server.choices()
            server.json(
                "GET",
                "/api/v1/shows/lookup",
                """{"shows":[{"source":"tvdb","name":"Obscure","year":2019,"ids":{"tvdb":"777"},"seasons":[{"number":1}]}]}""",
            )
            val add =
                AddTitlePresenter(
                    server.api(),
                    "show",
                    "Obscure",
                    "",
                    null,
                    true,
                    false,
                    false,
                    emptyList(),
                    0,
                    null,
                    emptyList(),
                    "tvdb:777",
                    "tvdb",
                ) {}
            add.load()
            assertEquals(Phase.READY, add.state.value.status.phase)
            assertEquals("term=tvdb%3A777&source=tvdb", server.request("GET", "/api/v1/shows/lookup").query)
            assertEquals("tvdb", add.state.value.source)
            add.submit()
            val body = server.request("POST", "/api/v1/shows").body.orEmpty()
            assertTrue("\"id\":\"tvdb:777\"" in body, body)
            assertTrue("\"details_source\":\"tvdb\"" in body, body)
            assertEquals(9L, add.state.value.addedId)
        }

    @Test
    fun aMissingReferenceFailsTheLoad() =
        runTest {
            val server = FakeServer()
            server.choices()
            server.json("GET", "/api/v1/shows/lookup", """{"shows":[]}""")
            val add =
                AddTitlePresenter(
                    server.api(),
                    "show",
                    "Gone",
                    "",
                    null,
                    true,
                    false,
                    false,
                    emptyList(),
                    0,
                    null,
                    emptyList(),
                    "tvmaze:5",
                    "tvmaze",
                ) {}
            add.load()
            assertEquals(Phase.FAILED, add.state.value.status.phase)
        }
}
