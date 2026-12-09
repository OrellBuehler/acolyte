package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.api.model.OwnedVersion
import ch.orellbuehler.acolyte.feature.Phase
import ch.orellbuehler.acolyte.feature.title.FeedbackKind
import ch.orellbuehler.acolyte.feature.title.TitlePresenter
import ch.orellbuehler.acolyte.feature.title.VersionChoices
import ch.orellbuehler.acolyte.session.Account
import ch.orellbuehler.acolyte.session.Role
import ch.orellbuehler.acolyte.session.SignInMethod
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TitleVersionsTest {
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
            serverVersion = "1.3.32",
            avatarPath = null,
            mustSetUpTwoFactor = false,
            isKid = false,
            safeMode = false,
        )

    private val show =
        """{"id":5,"kind":"show","name":"Lost","ids":{"tmdb":"4607"},"keep_up_to_date":true,"artwork":[],"genres":[],"people":[],"tags":[],
           "versions":[{"id":1,"label":"Main","main":true},{"id":2,"label":"4K","new_episodes":"skip"}],"asks":[],
           "show":{"details_source":"tmdb","seasons":[]}}"""

    private fun FakeServer.owned() {
        json("GET", "/api/v1/titles/5", show)
    }

    private fun presenter(server: FakeServer) =
        TitlePresenter(server.api(server.client(listOf(FakeServer.SESSION), csrf = "c")), "", "", 5, false, account, "en")

    @Test
    fun aVersionWithoutTheFieldFollowsTheShow() {
        val version = Json.decodeFromString(OwnedVersion.serializer(), """{"id":1,"label":"Main"}""")
        assertEquals("follow", version.newEpisodes)
        assertEquals("skip", Json.decodeFromString(OwnedVersion.serializer(), """{"id":1,"new_episodes":"skip"}""").newEpisodes)
    }

    @Test
    fun theChoicesAreFollowWantAndSkip() {
        assertEquals(listOf("follow", "want", "skip"), VersionChoices.newEpisodes)
        assertEquals("want", VersionChoices.newEpisodes("want"))
        assertEquals("follow", VersionChoices.newEpisodes(""))
        assertEquals("follow", VersionChoices.newEpisodes("later"))
        assertEquals("skip", VersionChoices.toSend("skip", VersionChoices.FOLLOW))
        assertNull(VersionChoices.toSend("follow", VersionChoices.FOLLOW))
        assertNull(VersionChoices.toSend("skip", "skip"))
        assertNull(VersionChoices.toSend("nonsense", VersionChoices.FOLLOW))
    }

    @Test
    fun addingAVersionSendsNewEpisodesOnlyWhenItIsNotTheDefault() =
        runTest {
            val server = FakeServer()
            server.owned()
            server.json("POST", "/api/v1/titles/5/versions", """{"id":3,"label":"1080p"}""", 201)
            val title = presenter(server)
            title.load()
            assertTrue(title.addVersion("1080p", 4, 3, true, "", "", "", "follow"))
            assertEquals(
                """{"label":"1080p","pick_rules_id":4,"library_folder_id":3,"keep_up_to_date":true,"audio_languages":[]}""",
                server.request("POST", "/api/v1/titles/5/versions").body,
            )
            assertTrue(title.addVersion("Skip", 4, 3, true, "", "", "", "skip"))
            val body = server.request("POST", "/api/v1/titles/5/versions").body.orEmpty()
            assertTrue("\"new_episodes\":\"skip\"" in body, body)
        }

    @Test
    fun keepAndAddCarriesNewEpisodesToo() =
        runTest {
            val server = FakeServer()
            server.owned()
            server.json("POST", "/api/v1/titles/5/files/9/keep-and-add", """{"id":3,"label":"Own copy"}""", 201)
            val title = presenter(server)
            title.load()
            assertTrue(title.keepAndAdd(9, "Own copy", 0, 0, true, "", "", "", "want"))
            val body = server.request("POST", "/api/v1/titles/5/files/9/keep-and-add").body.orEmpty()
            assertTrue("\"new_episodes\":\"want\"" in body, body)
        }

    @Test
    fun changingAVersionSendsNewEpisodesOnlyWhenItDiffers() =
        runTest {
            val server = FakeServer()
            server.owned()
            server.json("PUT", "/api/v1/titles/5/versions/2", """{}""")
            val title = presenter(server)
            title.load()
            assertTrue(title.changeVersion(2, "4K", 0, true, "", "skip"))
            val same = server.request("PUT", "/api/v1/titles/5/versions/2").body.orEmpty()
            assertTrue("new_episodes" !in same, same)
            assertTrue(title.changeVersion(2, "4K", 0, true, "", "want"))
            val changed = server.request("PUT", "/api/v1/titles/5/versions/2").body.orEmpty()
            assertTrue("\"new_episodes\":\"want\"" in changed, changed)
            server.json("PUT", "/api/v1/titles/5/versions/1", """{}""")
            assertTrue(title.changeVersion(1, "Main", 0, true, "", "follow"))
            assertTrue("new_episodes" !in server.request("PUT", "/api/v1/titles/5/versions/1").body.orEmpty())
        }

    @Test
    fun theShowsDetailsSourceIsChangedFromItsSettings() =
        runTest {
            val server = FakeServer()
            server.owned()
            server.json(
                "PUT",
                "/api/v1/titles/5",
                """{"title":${show.replace("\"details_source\":\"tmdb\"", "\"details_source\":\"tvdb\"")}}""",
            )
            val title = presenter(server)
            title.load()
            assertEquals(Phase.READY, title.state.value.status.phase)
            title.setDetailsSource("tmdb")
            assertTrue(server.requests.none { it.method == "PUT" })
            title.setDetailsSource("tvdb")
            assertEquals("""{"details_source":"tvdb"}""", server.request("PUT", "/api/v1/titles/5").body)
            assertEquals(
                "tvdb",
                title.state.value.owned
                    ?.show
                    ?.detailsSource,
            )
        }

    private val matrixDetails =
        """{"tmdb_id":"603","kind":"movie","name":"The Matrix","year":1999,"genres":[],"people":[],"similar":[],"videos":[],"dates":{},
           "in_library":false,"never_add":true,"ask":null,"streaming":[],"moods":[]}"""

    private val matrixLookup =
        """{"movies":[{"name":"The Matrix","year":1999,"ids":{"tmdb":"603"},"never_add":true,"has_4k":false}]}"""

    @Test
    fun aTitleOnTheNeverAddListIsAllowedAgainFromItsPage() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/metadata/movie/603", matrixDetails)
            server.json("GET", "/api/v1/titles/lookup", matrixLookup)
            server.json("GET", "/api/v1/metadata/movie/603/follow", """{"tmdb_id":"603","following":false}""")
            server.json(
                "GET",
                "/api/v1/never-add",
                """{"never_add":[{"id":3,"kind":"movie","ids":{"tmdb":"603"},"name":"The Matrix"},
                   {"id":4,"kind":"movie","ids":{"tmdb":"1"},"name":"Other"},{"id":5,"kind":"show","ids":{"tmdb":"603"},"name":"Show"}]}""",
            )
            server.json("DELETE", "/api/v1/never-add/3", "", 204)
            val title =
                TitlePresenter(server.api(server.client(listOf(FakeServer.SESSION), csrf = "c")), "movie", "603", 0, false, account, "en")
            title.load()
            assertTrue(title.state.value.neverAdd)
            title.allowAgain()
            assertEquals(
                listOf("/api/v1/never-add/3"),
                server.requests.filter { it.method == "DELETE" }.map { it.path },
            )
            assertEquals(
                FeedbackKind.ALLOWED_AGAIN,
                title.state.value.feedback
                    ?.kind,
            )
        }

    @Test
    fun allowingAgainFailsSoftlyOnAnOldServer() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/metadata/movie/603", matrixDetails)
            server.json("GET", "/api/v1/titles/lookup", matrixLookup)
            server.json("GET", "/api/v1/metadata/movie/603/follow", """{"tmdb_id":"603","following":false}""")
            val title =
                TitlePresenter(server.api(server.client(listOf(FakeServer.SESSION), csrf = "c")), "movie", "603", 0, false, account, "en")
            title.load()
            title.allowAgain()
            assertEquals(
                FeedbackKind.FAILED,
                title.state.value.feedback
                    ?.kind,
            )
            assertTrue(title.state.value.neverAdd)
        }
}
