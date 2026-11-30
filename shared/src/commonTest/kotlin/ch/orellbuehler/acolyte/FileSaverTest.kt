package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.api.ApiErrorCode
import ch.orellbuehler.acolyte.api.Need
import ch.orellbuehler.acolyte.api.model.Me
import ch.orellbuehler.acolyte.api.model.Parts
import ch.orellbuehler.acolyte.feature.title.FileSaver
import ch.orellbuehler.acolyte.feature.title.SaveNames
import ch.orellbuehler.acolyte.feature.title.TitleAccess
import ch.orellbuehler.acolyte.image.Images
import ch.orellbuehler.acolyte.session.Account
import ch.orellbuehler.acolyte.session.AccountSnapshot
import ch.orellbuehler.acolyte.session.SignInMethod
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FileSaverTest {
    private fun account(
        role: String,
        perms: List<String>,
        maxRating: String = "",
    ): Account =
        Account.from(
            BASE,
            SignInMethod.PASSWORD,
            AccountSnapshot(Me(id = 2, name = "sam", role = role, perms = perms, maxRating = maxRating), Parts(emptyList())),
        )

    @Test
    fun ownerAndGrantedMayTheOthersMayNot() {
        assertTrue(account("owner", emptyList()).canSaveFiles)
        assertTrue(account("member", listOf("save_files")).canSaveFiles)
        assertFalse(account("member", listOf("ask")).canSaveFiles)
        assertFalse(account("admin", listOf("manage_library", "settings")).canSaveFiles)
        assertEquals("save_files", Need.SAVE_FILES.wire)
    }

    @Test
    fun aKidNeverMay() {
        assertFalse(account("owner", emptyList(), maxRating = "PG").canSaveFiles)
        assertFalse(account("member", listOf("save_files"), maxRating = "PG").canSaveFiles)
        assertTrue(TitleAccess.of(account("member", listOf("save_files")), "movie").saveFiles)
        assertFalse(TitleAccess.of(account("member", listOf("save_files"), maxRating = "G"), "movie").saveFiles)
        assertFalse(TitleAccess.of(null, "movie").saveFiles)
    }

    @Test
    fun preparesTheUrlAndTheSessionHeader() =
        runTest {
            val server = FakeServer()
            server.on("GET", "/api/v1/titles/7/files/42/save") { respond("", HttpStatusCode.PartialContent) }
            val client = server.client(listOf(FakeServer.SESSION))
            val saver = FileSaver({ client }, Images { client })
            val result = saver.prepare(7, 42, "Heat (1995) [1080p].mkv")
            val request = assertNotNull(result.request)
            assertNull(result.error)
            assertEquals("$BASE/api/v1/titles/7/files/42/save", request.url)
            assertEquals(mapOf("Cookie" to "holyarrs_session=token-1"), request.headers)
            assertEquals("Heat (1995) [1080p].mkv", request.fileName)
            val probe = server.request("GET", "/api/v1/titles/7/files/42/save")
            assertEquals("bytes=1-1", probe.headers["Range"])
        }

    @Test
    fun apiKeyGoesAsTheKeyHeader() =
        runTest {
            val server = FakeServer()
            server.on("GET", "/api/v1/titles/7/files/42/save") { respond("x", HttpStatusCode.OK) }
            val client = server.client(apiKey = "hak_1")
            val request = assertNotNull(FileSaver({ client }, Images { client }).prepare(7, 42, "a.mkv").request)
            assertEquals(mapOf("X-Api-Key" to "hak_1"), request.headers)
        }

    @Test
    fun aRotatedCookieFromTheCheckIsUsed() =
        runTest {
            val server = FakeServer()
            server.on("GET", "/api/v1/titles/7/files/42/save") {
                respond(
                    "",
                    HttpStatusCode.PartialContent,
                    io.ktor.http.headersOf("Set-Cookie", "holyarrs_session=token-2; Path=/holyarrs/; Max-Age=600; HttpOnly"),
                )
            }
            val client = server.client(listOf(FakeServer.SESSION))
            val saver = FileSaver({ client }, Images { client })
            val request = assertNotNull(saver.prepare(7, 42, "a.mkv").request)
            assertEquals(mapOf("Cookie" to "holyarrs_session=token-2"), request.headers)
            saver.storeCookies(request.url, listOf("holyarrs_session=token-3; Path=/holyarrs/; Max-Age=600; HttpOnly"))
            assertEquals(mapOf("Cookie" to "holyarrs_session=token-3"), Images { client }.headers(request.url))
        }

    @Test
    fun notSaveableAndForbiddenAreTheNormalErrors() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/titles/7/files/1/save", """{"error":"not found"}""", 404)
            server.json("GET", "/api/v1/titles/7/files/2/save", """{"error":"forbidden"}""", 403)
            server.on("GET", "/api/v1/titles/7/files/3/save") { respond("", HttpStatusCode.RequestedRangeNotSatisfiable) }
            val client = server.client(listOf(FakeServer.SESSION))
            val saver = FileSaver({ client }, Images { client })
            assertEquals(ApiErrorCode.NOT_FOUND, saver.prepare(7, 1, "a.mkv").error?.code)
            assertEquals(ApiErrorCode.FORBIDDEN, saver.prepare(7, 2, "a.mkv").error?.code)
            assertNotNull(saver.prepare(7, 3, "a.mkv").request)
            assertEquals(ApiErrorCode.UNAUTHORIZED, FileSaver({ null }, Images { null }).prepare(7, 1, "a.mkv").error?.code)
        }

    @Test
    fun fileNamesAreMadeSafe() {
        assertEquals("Heat (1995).mkv", SaveNames.choose("Movies/Heat (1995)/Heat (1995).mkv"))
        assertEquals("a.mkv", SaveNames.choose("C:\\x\\a.mkv"))
        assertEquals("Amélie.mkv", SaveNames.choose("Amélie.mkv"))
        assertEquals("a b.mkv", SaveNames.choose("a\u0000 b?.mkv"))
        assertEquals("file", SaveNames.choose(""))
        assertEquals("file", SaveNames.choose("../.."))
        val long = SaveNames.choose("x".repeat(400) + ".mkv")
        assertEquals(180, long.length)
        assertTrue(long.endsWith(".mkv"))
    }
}
