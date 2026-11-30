package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.api.ApiError
import ch.orellbuehler.acolyte.feature.settings.mediaservers.SettingsMediaServersNoticeKind
import ch.orellbuehler.acolyte.feature.settings.mediaservers.SettingsMediaServersPresenter
import ch.orellbuehler.acolyte.session.Account
import ch.orellbuehler.acolyte.session.Role
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SettingsMediaServersOwnedTest {
    private val servers =
        """{"media_servers":[
            {"id":1,"name":"Plex Home","kind":"plex","url":"http://plex:32400","token":"••••••••","enabled":true},
            {"id":2,"name":"Jelly","kind":"jellyfin","url":"http://jelly:8096","token":"","enabled":true},
            {"id":3,"name":"Music","kind":"subsonic","url":"http://nas:4533","token":"••••••••","enabled":true}]}"""

    private val libraries =
        """{"libraries":[
            {"key":"1","title":"Movies","kind":"movie","on":true,"owned":true,"paths":["/m"],"count":412},
            {"key":"2","title":"Shows","kind":"show","on":true,"owned":false,"paths":["/s"]},
            {"key":"3","title":"Albums","kind":"music","on":false,"owned":false,"paths":[]}],
            "owned":{"movies":412,"shows":0,"read_at":"2026-12-01T10:00:00Z"}}"""

    private fun owner(): Account = testAccount(Role.OWNER, emptyList())

    private fun server(): FakeServer {
        val server = FakeServer()
        server.json("GET", "/api/v1/media-servers", servers)
        server.json("GET", "/api/v1/settings/watch-history", """{"enabled":false}""")
        server.json("GET", "/api/v1/settings/plex-labels", """{"enabled":false,"label":"holyarrs","askers":false}""")
        server.json("GET", "/api/v1/settings/default-tracks", """{"enabled":false,"audio":[],"subtitles":[]}""")
        server.json("GET", "/api/v1/subtitles/languages", """{"languages":[{"code":"en","name":"English"}]}""")
        server.json("GET", "/api/v1/media-servers/1/libraries", libraries)
        return server
    }

    private fun presenter(
        server: FakeServer,
        reauth: suspend (String, String?) -> ApiError? = { _, _ -> null },
    ) = SettingsMediaServersPresenter(server.api(), { owner() }, testGate(owner(), reauth), { "en" })

    @Test
    fun onlyPlexJellyfinAndEmbyWithAStoredTokenCanCountLibrariesAsOwned() =
        runTest {
            val presenter = presenter(server())
            presenter.load()
            assertEquals(
                listOf(true, false, false),
                presenter.state.value.servers
                    .map { it.canCountOwned },
            )
        }

    @Test
    fun openingListsMovieAndShowLibrariesWithTheLastReadAndNeverMusic() =
        runTest {
            val presenter = presenter(server())
            presenter.load()
            presenter.openOwned(1)
            val owned = assertNotNull(presenter.state.value.owned)
            assertFalse(owned.loading)
            assertEquals("Plex Home", owned.name)
            assertEquals(listOf("Movies", "Shows"), owned.libraries.map { it.title })
            assertEquals(listOf(true, false), owned.libraries.map { it.on })
            assertEquals(412, owned.movies)
            assertTrue(owned.wasRead)
            assertFalse(owned.changed)
        }

    @Test
    fun aServerThatCannotCountLibrariesIsNotOpened() =
        runTest {
            val presenter = presenter(server())
            presenter.load()
            presenter.openOwned(3)
            assertNull(presenter.state.value.owned)
        }

    @Test
    fun aFailedReadShowsTheErrorInsideTheSheet() =
        runTest {
            val server = server()
            server.json("GET", "/api/v1/media-servers/1/libraries", """{"error":"offline"}""", 502)
            val presenter = presenter(server)
            presenter.load()
            presenter.openOwned(1)
            val owned = assertNotNull(presenter.state.value.owned)
            assertFalse(owned.loading)
            assertNotNull(owned.error)
            assertFalse(owned.canSave)
        }

    @Test
    fun savingSendsTheKeysInTheServersOrderAndNamesWhetherItReadsNow() =
        runTest {
            val server = server()
            server.json("PUT", "/api/v1/media-servers/1/owned", """{"keys":["1","2"],"reading":true}""")
            val presenter = presenter(server)
            presenter.load()
            presenter.openOwned(1)
            presenter.setOwnedLibrary("2", true)
            assertTrue(
                presenter.state.value.owned!!
                    .changed,
            )
            presenter.saveOwned()
            val body = server.request("PUT", "/api/v1/media-servers/1/owned").body.orEmpty()
            assertEquals("""{"keys":["1","2"]}""", body)
            val s = presenter.state.value
            assertNull(s.owned)
            assertEquals(SettingsMediaServersNoticeKind.OWNED_SAVED_READING, s.notice?.kind)
            assertEquals("Plex Home", s.notice?.name)
        }

    @Test
    fun switchingEveryLibraryOffSendsAnEmptyList() =
        runTest {
            val server = server()
            server.json("PUT", "/api/v1/media-servers/1/owned", """{"keys":[],"reading":false}""")
            val presenter = presenter(server)
            presenter.load()
            presenter.openOwned(1)
            presenter.setOwnedLibrary("1", false)
            presenter.saveOwned()
            assertEquals("""{"keys":[]}""", server.request("PUT", "/api/v1/media-servers/1/owned").body.orEmpty())
            assertEquals(
                SettingsMediaServersNoticeKind.OWNED_SAVED,
                presenter.state.value.notice
                    ?.kind,
            )
        }

    @Test
    fun aRefusedSaveKeepsTheSheetOpenWithTheChoicesAndSaysSo() =
        runTest {
            val server = server()
            server.json("PUT", "/api/v1/media-servers/1/owned", """{"error":"nope"}""", 400)
            val presenter = presenter(server)
            presenter.load()
            presenter.openOwned(1)
            presenter.setOwnedLibrary("2", true)
            presenter.saveOwned()
            val s = presenter.state.value
            val owned = assertNotNull(s.owned)
            assertFalse(owned.saving)
            assertTrue(owned.libraries[1].on)
            assertNotNull(owned.saveError)
            assertNull(s.notice)
        }

    @Test
    fun aSaveThatNeedsAPasswordWaitsForItAndThenGoesThrough() =
        runTest {
            val server = server()
            var proven = false
            server.on("PUT", "/api/v1/media-servers/1/owned") {
                if (proven) {
                    respondJson("""{"keys":["1"],"reading":true}""")
                } else {
                    respondJson("""{"error":"confirm your password","code":"reauth"}""", 403)
                }
            }
            val presenter =
                presenter(server, reauth = { _, _ ->
                    proven = true
                    null
                })
            presenter.load()
            presenter.openOwned(1)
            val job = async { presenter.saveOwned() }
            presenter.reauth.state.first { it.visible }
            assertNull(presenter.state.value.notice)
            presenter.reauth.confirm("secret", "")
            job.await()
            assertNull(presenter.state.value.owned)
            assertEquals(
                SettingsMediaServersNoticeKind.OWNED_SAVED_READING,
                presenter.state.value.notice
                    ?.kind,
            )
        }
}
