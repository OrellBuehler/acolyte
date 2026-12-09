package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.feature.music.MusicAlbumStateKey
import ch.orellbuehler.acolyte.feature.music.MusicLeftoversPresenter
import ch.orellbuehler.acolyte.feature.music.MusicLibraryAlbumPresenter
import ch.orellbuehler.acolyte.feature.music.MusicLibraryArtistPresenter
import ch.orellbuehler.acolyte.feature.music.MusicNoteKind
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MusicEditionTest {
    private val title = 7L

    private fun FakeServer.artist(albums: String) {
        json(
            "GET",
            "/api/v1/titles/$title",
            """{"id":$title,"kind":"artist","name":"Nirvana","keep_up_to_date":true,
               "artist":{"mbid":"m1","albums":3,"included":2,"tracks":20,"in_library":20,"missing":0,"better_wanted":3}}""",
        )
        json("GET", "/api/v1/titles/$title/albums", """{"albums":[$albums]}""")
        json("GET", "/api/v1/pick-rules", """{"pick_rules":[]}""")
        json("GET", "/api/v1/library-folders", """{"library_folders":[]}""")
        json("GET", "/api/v1/library/unmatched-music", """{"total":0,"artists":[]}""")
    }

    private val albums =
        """{"id":11,"mbid":"a","name":"Nevermind","type":"album","release_date":"1991-09-24","included":true,"keep_up_to_date":true,
            "tracks":12,"in_library":12,"better_wanted":2,"state":"complete"},
           {"id":12,"mbid":"b","name":"Bleach","type":"album","release_date":"1989-06-15","included":true,"keep_up_to_date":true,
            "tracks":8,"in_library":8,"better_wanted":1,"state":"downloading"},
           {"id":13,"mbid":"c","name":"In Utero","type":"album","release_date":"1993-09-21","included":false,"state":"not_included"},
           {"id":14,"mbid":"d","name":"Nevermind (Deluxe)","type":"album","release_date":"1991-09-24","included":true,"edition":true,
            "keep_up_to_date":false,"tracks":0,"state":"failed"}"""

    @Test
    fun theArtistFindsBetterCopiesWhenNothingIsMissing() =
        runTest {
            val server = FakeServer()
            server.artist(albums)
            server.json("POST", "/api/v1/titles/$title/search", """{"job_ids":[1]}""")
            val presenter = MusicLibraryArtistPresenter(server.api(), { testAccount() }, title) { "2026-11-24" }
            presenter.load()
            val state = presenter.state.value
            assertEquals(3, state.betterCount)
            assertTrue(state.canFindBetter)
            assertTrue(state.albums.first { it.id == 11L }.canFindBetter)
            assertFalse(state.albums.first { it.id == 13L }.canFindBetter)
            assertEquals(MusicAlbumStateKey.DOWNLOADING, state.albums.first { it.id == 12L }.state)
            assertEquals(MusicAlbumStateKey.FAILED, state.albums.first { it.id == 14L }.state)
            assertTrue(state.albums.first { it.id == 14L }.edition)
            presenter.searchBetter()
            assertEquals("{}", server.request("POST", "/api/v1/titles/$title/search").body)
            assertEquals(
                MusicNoteKind.SEARCHING_BETTER,
                presenter.state.value.note
                    ?.kind,
            )
            assertEquals(
                3,
                presenter.state.value.note
                    ?.count,
            )
        }

    @Test
    fun aSingleAlbumCanBeIncluded() =
        runTest {
            val server = FakeServer()
            server.artist(albums)
            server.json("PUT", "/api/v1/albums/13", """{"id":13,"name":"In Utero","included":true}""")
            val presenter = MusicLibraryArtistPresenter(server.api(), { testAccount() }, title) { "2026-11-24" }
            presenter.load()
            presenter.includeAlbum(13)
            assertEquals("""{"include":true}""", server.request("PUT", "/api/v1/albums/13").body)
            assertEquals(
                MusicNoteKind.INCLUDED,
                presenter.state.value.note
                    ?.kind,
            )
            presenter.includeAlbum(11)
            assertEquals(1, server.requests.count { it.method == "PUT" })
        }

    private fun FakeServer.album(edition: Boolean = false) {
        json(
            "GET",
            "/api/v1/albums/11",
            """{"title_id":$title,"album":{"id":11,"name":"Nevermind","type":"album","release_date":"1991-09-24","included":false,
               "tracks":0,"state":"not_included","edition":$edition},"pressings":[{"id":1,"name":"CD","track_count":12,"chosen":true},
               {"id":2,"name":"Deluxe","track_count":20}]}""",
        )
        json("GET", "/api/v1/albums/11/tracks", """{"album_id":11,"tracks":[]}""")
        json("GET", "/api/v1/titles/$title", """{"id":$title,"kind":"artist","name":"Nirvana"}""")
        json("GET", "/api/v1/titles/$title/albums", """{"albums":[]}""")
    }

    @Test
    fun anAlbumPageIncludesTheAlbumAndKeepsAnotherEdition() =
        runTest {
            val server = FakeServer()
            server.album(edition = true)
            server.json("PUT", "/api/v1/albums/11", """{"id":15,"name":"Nevermind (Deluxe)"}""", 201)
            val presenter = MusicLibraryAlbumPresenter(server.api(), { testAccount() }, title, 11) { "2026-11-24" }
            presenter.load()
            assertTrue(presenter.state.value.edition)
            assertFalse(presenter.state.value.included)
            presenter.include()
            assertEquals("""{"include":true}""", server.request("PUT", "/api/v1/albums/11").body)
            presenter.keepEdition(2)
            assertEquals("""{"keep_edition":2}""", server.request("PUT", "/api/v1/albums/11").body)
            assertEquals(15L, presenter.state.value.keptEdition)
            assertEquals(
                MusicNoteKind.EDITION_KEPT,
                presenter.state.value.note
                    ?.kind,
            )
            presenter.editionOpened()
            assertEquals(0L, presenter.state.value.keptEdition)
        }

    @Test
    fun unmatchedFilesNameTheirPressing() =
        runTest {
            val server = FakeServer()
            server.json(
                "GET",
                "/api/v1/titles/$title/leftovers",
                """{"leftovers":[
                    {"file_id":1,"relative_path":"a.flac","size":5,"reason":"music_other_pressing","music":{"pressing":"Deluxe","album_name":"Nevermind"}},
                    {"file_id":2,"relative_path":"b.flac","size":5,"reason":"music_other_edition","music":{"owner":"","pressing":"Remaster"}},
                    {"file_id":3,"relative_path":"c.flac","size":5,"reason":"music_no_release"},
                    {"file_id":4,"relative_path":"d.flac","size":5,"reason":"music_recording_off"}]}""",
            )
            server.json("GET", "/api/v1/titles/$title/albums", """{"albums":[]}""")
            val presenter = MusicLeftoversPresenter(server.api(), title) {}
            presenter.load()
            val rows = presenter.state.value.open
            assertEquals(
                listOf("music_other_pressing", "music_other_edition", "music_no_release", "music_recording_off"),
                rows.map { it.reason },
            )
            assertEquals(listOf("Deluxe", "Remaster", "", ""), rows.map { it.owner })
        }
}
