package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.api.model.Ask
import ch.orellbuehler.acolyte.api.model.QualityChoice
import ch.orellbuehler.acolyte.feature.account.permNeeds
import ch.orellbuehler.acolyte.feature.account.tickPerm
import ch.orellbuehler.acolyte.feature.requests.AskReviewPresenter
import ch.orellbuehler.acolyte.feature.requests.MAIN_COPY
import ch.orellbuehler.acolyte.feature.requests.PendingKind
import ch.orellbuehler.acolyte.feature.requests.RequestsInbox
import ch.orellbuehler.acolyte.feature.requests.RequestsPresenter
import ch.orellbuehler.acolyte.feature.requests.memberRow
import ch.orellbuehler.acolyte.feature.requests.siblingsOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ApproveCopiesTest {
    private val limit =
        """{"no_limit":false,"pick_many":true,"four_k":{"movie":true,"show":false},"qualities":{
            "movie":[{"id":"standard","name":"","extra":false,"pick_rules_id":0},{"id":"4k","name":"","extra":true,"pick_rules_id":2}],
            "show":[{"id":"standard","name":"","extra":false,"pick_rules_id":0}]}}"""

    private fun movieAsk(
        id: Long,
        line: String = "standard",
    ): String =
        askJson(id)
            .replace(""""tmdb_id":"${100 + id}"""", """"tmdb_id":"101"""")
            .replace(""""ref":"tmdb:${100 + id}"""", """"ref":"tmdb:101"""")
            .replace(""""quality":"standard"""", """"quality":"$line"""")

    private fun server(vararg asks: String): FakeServer {
        val server = FakeServer()
        server.json("GET", "/api/v1/asks/limit", limit)
        server.json("GET", "/api/v1/asks/1", movieAsk(1))
        server.json(
            "GET",
            "/api/v1/asks",
            """{"asks":[${asks.joinToString(",")}],"counts":{"pending":${asks.size}},"total":${asks.size}}""",
        )
        server.json(
            "GET",
            "/api/v1/library-folders",
            """{"library_folders":[{"id":4,"kind":"movie","label":"Films","path":"/m"},{"id":5,"kind":"movie","path":"/m2"},
                {"id":6,"kind":"movie","path":"/look","look_only":true},{"id":7,"kind":"show","path":"/s"}]}""",
        )
        server.json("GET", "/api/v1/pick-rules", """{"pick_rules":[]}""")
        server.json("GET", "/api/v1/reports", """{"open":0,"reports":[]}""")
        server.json("GET", "/api/v1/messages", """{"messages":[],"unread":0,"waiting":0}""")
        return server
    }

    private fun review(server: FakeServer) = AskReviewPresenter(server.api(), { testAccount() }, 1)

    private fun TestScope.requests(server: FakeServer): RequestsPresenter {
        val account = testAccount()
        val inbox = RequestsInbox(server.api()) { account }
        return RequestsPresenter(server.api(), { account }, inbox, backgroundScope)
    }

    private val lines =
        listOf(QualityChoice("standard", "", false, 0), QualityChoice("4k", "", true, 2))

    @Test
    fun theReviewOffersCopiesAndFoldersAndTicksWhatWasAsked() =
        runTest {
            val server = server(movieAsk(1), movieAsk(2, "4k"))
            val review = review(server)
            review.load()
            val s = review.state.value
            assertEquals(listOf(MAIN_COPY, "4k"), s.copies.map { it.key })
            assertEquals(listOf(true, true), s.copies.map { it.ticked })
            assertEquals(listOf("standard"), s.qualityPills.map { it.key })
            assertFalse(s.showsQuality)
            assertEquals(listOf(4L, 5L), s.folders.map { it.id })
            assertTrue(s.showsFolders)
            assertEquals(0L, s.folderId)
            assertTrue(s.declines.isEmpty())
        }

    @Test
    fun withoutAnotherCopyTheReviewKeepsTheQualityRow() =
        runTest {
            val server = server()
            server.json(
                "GET",
                "/api/v1/asks/limit",
                """{"qualities":{"movie":[{"id":"standard","name":"","extra":false},{"id":"hq","name":"HQ","extra":false}],"show":[]}}""",
            )
            val review = review(server)
            review.load()
            val s = review.state.value
            assertTrue(s.copies.isEmpty())
            assertEquals(listOf("standard", "hq"), s.qualityPills.map { it.key })
            assertTrue(s.showsQuality)
        }

    @Test
    fun unticking4kDeclinesItsRequestAndTheFolderGoesToTheMainCopy() =
        runTest {
            val server = server(movieAsk(1), movieAsk(2, "4k"))
            val review = review(server)
            review.load()
            review.setFolder(5)
            review.toggleCopy("4k")
            assertEquals(listOf("4k"), review.state.value.declines)
            val plan = review.plan
            assertEquals(listOf(1L to true, 2L to false), plan.map { it.askId to it.approve })
            assertEquals(5L, plan[0].body.libraryFolderId)
            assertNull(plan[0].body.alsoCopies)
            review.toggleCopy(MAIN_COPY)
            assertFalse(review.state.value.canApprove)
        }

    @Test
    fun aCopyNobodyAskedForGoesAlongAsAnExtraCopy() =
        runTest {
            val server = server(movieAsk(1))
            val review = review(server)
            review.load()
            assertEquals(
                listOf(true, false),
                review.state.value.copies
                    .map { it.ticked },
            )
            review.setFolder(4)
            review.toggleCopy("4k")
            val plan = review.plan
            assertEquals(1, plan.size)
            val also = plan[0].body.alsoCopies
            assertNotNull(also)
            assertEquals(listOf("4k"), also.map { it.quality })
            assertEquals(4L, plan[0].body.libraryFolderId)
            assertEquals(0L, also[0].libraryFolderId)
        }

    @Test
    fun onlyTheFourKCopyApprovesTheRequestAsThatLine() =
        runTest {
            val server = server(movieAsk(1))
            val review = review(server)
            review.load()
            review.toggleCopy("4k")
            review.toggleCopy(MAIN_COPY)
            val plan = review.plan
            assertEquals(listOf(1L to true), plan.map { it.askId to it.approve })
            assertEquals("4k", plan[0].body.quality)
            assertNull(plan[0].body.alsoCopies)
        }

    @Test
    fun approvingSendsEachCopyAndDeclinesTheUntickedOne() =
        runTest {
            val server = server(movieAsk(1), movieAsk(2, "4k"))
            server.json("POST", "/api/v1/asks/1/approve", """{"ask":${movieAsk(1).replace("\"asked\"", "\"approved\"")},"notice":"on"}""")
            server.json("POST", "/api/v1/asks/2/turn-down", """{"ask":${movieAsk(2, "4k").replace("\"asked\"", "\"turned_down\"")}}""")
            val review = review(server)
            review.load()
            review.setFolder(4)
            review.toggleCopy("4k")
            val presenter = requests(server)
            presenter.load()
            presenter.approve(1, review)
            assertEquals(PendingKind.APPROVE, presenter.state.value.pending[1])
            assertEquals(PendingKind.DECLINE, presenter.state.value.pending[2])
            presenter.idle()
            assertTrue(
                presenter.state.value.pending
                    .isEmpty(),
            )
            assertEquals(
                """{"note":"","library_folder_id":4,"pick_rules_id":0}""",
                server.request("POST", "/api/v1/asks/1/approve").body,
            )
            assertEquals("""{"note":""}""", server.request("POST", "/api/v1/asks/2/turn-down").body)
        }

    @Test
    fun theMemberRowFollowsTheCopiesTheLibraryHas() {
        val none = memberRow(lines, copies = emptyList())
        assertEquals(listOf(false, false), none.pills.map { it.disabled })
        val main = memberRow(lines, copies = listOf("main"))
        assertEquals(listOf(true, false), main.pills.map { it.disabled })
        assertEquals("4k", main.selected)
        val both = memberRow(lines, copies = listOf("main", "4k"))
        assertEquals("", both.selected)
        val old = memberRow(lines, inLibrary = true, has4k = false)
        assertEquals(listOf(true, false), old.pills.map { it.disabled })
    }

    @Test
    fun theAutoApprovePermissionsComeInOneForMoviesAndOneForShows() {
        assertEquals(listOf("ask_four_k", "auto_approve", "auto_approve_shows"), permNeeds(listOf("ask"), "auto_approve_four_k"))
        assertEquals(listOf("ask_four_k"), permNeeds(listOf("ask", "auto_approve_shows"), "auto_approve_four_k"))
        val all = listOf("ask", "ask_four_k", "auto_approve", "auto_approve_shows", "auto_approve_four_k")
        assertEquals(all - "auto_approve", tickPerm(all, "auto_approve", false))
        assertEquals(
            listOf("ask", "ask_four_k"),
            tickPerm(listOf("ask", "ask_four_k", "auto_approve_shows", "auto_approve_four_k"), "auto_approve_shows", false),
        )
    }

    @Test
    fun aRequestForOtherSeasonsIsDecidedByItself() {
        val one = Ask(id = 1, kind = "show", tmdbId = "5", state = "asked", seasons = listOf(1))
        val same = one.copy(id = 2, quality = "4k")
        val other = one.copy(id = 3, seasons = listOf(2))
        assertEquals(listOf(2L), siblingsOf(one, listOf(one, same, other)).map { it.id })
    }
}
