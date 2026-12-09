package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.api.model.CalendarRow
import ch.orellbuehler.acolyte.feature.downloads.CalendarFollows
import ch.orellbuehler.acolyte.feature.downloads.CalendarNoticeKind
import ch.orellbuehler.acolyte.feature.downloads.CalendarPresenter
import ch.orellbuehler.acolyte.feature.downloads.CalendarRules
import ch.orellbuehler.acolyte.feature.downloads.Day
import ch.orellbuehler.acolyte.feature.downloads.EntryDot
import ch.orellbuehler.acolyte.feature.downloads.Month
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

class CalendarKeptTest {
    private val today = Day(2026, 11, 24)
    private val zurich = { _: Long -> 3600 }

    private fun episode(
        state: String = "wanted",
        date: String = "2026-11-20T00:00:00Z",
        kept: Boolean = true,
        titleId: Long = 5,
        itemId: Long = 101,
    ) = CalendarRow(
        titleId = titleId,
        name = "Lost",
        kind = "episode",
        date = date,
        itemId = itemId,
        season = 1,
        episode = 1,
        tmdb = "4607",
        state = state,
        keepUpToDate = kept,
    )

    @Test
    fun aRowWithoutTheFlagCountsAsKept() {
        val row =
            Json { ignoreUnknownKeys = true }.decodeFromString(
                CalendarRow.serializer(),
                """{"title_id":5,"name":"Lost","kind":"episode"}""",
            )
        assertTrue(row.keepUpToDate)
        assertFalse(
            Json.decodeFromString(CalendarRow.serializer(), """{"title_id":5,"keep_up_to_date":false}""").keepUpToDate,
        )
    }

    @Test
    fun theKeptFilterShowsWhatTheLibraryKeepsUpToDate() {
        val kept = episode()
        val off = episode(kept = false)
        assertTrue(CalendarRules.followsOk(kept, CalendarFollows.KEPT))
        assertFalse(CalendarRules.followsOk(off, CalendarFollows.KEPT))
        assertTrue(CalendarRules.followsOk(off, CalendarFollows.LIBRARY))
    }

    @Test
    fun aDateNotKeptUpToDateIsNeitherMissingNorUpcoming() {
        assertEquals(EntryDot.NOT_KEPT, CalendarRules.dot(episode(kept = false), today, zurich))
        assertEquals(
            EntryDot.NOT_KEPT,
            CalendarRules.dot(episode(state = "not_out_yet", date = "2026-11-28T00:00:00Z", kept = false), today, zurich),
        )
        assertEquals(EntryDot.HAVE, CalendarRules.dot(episode(state = "in_library", kept = false), today, zurich))
        assertEquals(EntryDot.GETTING, CalendarRules.dot(episode(state = "downloading", kept = false), today, zurich))
        assertEquals(EntryDot.PROBLEM, CalendarRules.dot(episode(state = "failed", kept = false), today, zurich))
        assertEquals(EntryDot.MISSING, CalendarRules.dot(episode(), today, zurich))
        assertEquals(EntryDot.MISSING, CalendarRules.dot(episode(titleId = 0, itemId = 0, kept = false), today, zurich))
    }

    @Test
    fun theBulkSearchLeavesOutWhatIsNotKeptButOneDateCanStillBeSearched() {
        val rows = listOf(episode(kept = false), episode(itemId = 102))
        val groups = CalendarRules.groups(rows, today, manager = true, offset = zurich)
        assertEquals(listOf(102L), CalendarRules.missing(groups, today, zurich).map { it.itemId })
        val off = CalendarRules.groups(listOf(episode(kept = false)), today, manager = true, offset = zurich)
        assertEquals(EntryDot.NOT_KEPT, off.single().dot)
        assertTrue(off.single().canSearch)
    }

    @Test
    fun aFollowedShowNotInTheLibraryHasItsOwnKeyAndNoSearch() {
        val waiting = episode(titleId = 0, itemId = 0, state = "")
        assertEquals("t4607s1e1", CalendarRules.entryKey(waiting))
        assertEquals("e101", CalendarRules.entryKey(episode()))
        val other = waiting.copy(tmdb = "999", name = "Other")
        val groups = CalendarRules.groups(listOf(waiting, other, episode()), today, manager = true, offset = zurich)
        assertEquals(3, groups.size)
        val lost = groups.first { it.lead.titleId == 0L && it.lead.tmdb == "4607" }
        assertFalse(lost.canSearch)
        assertTrue(CalendarRules.missing(groups, today, zurich).none { it.titleId == 0L })
    }

    private val clock =
        object : Clock {
            override fun now(): Instant = Instant.parse("2026-11-24T12:00:00Z")
        }

    private val answer =
        """{"from":"2026-10-25","to":"2026-12-07","titles":"all","my_follows":1,"people":1,"dates":[
            {"title_id":0,"name":"Waiting","kind":"episode","date":"2026-11-26T00:00:00Z","season":1,"episode":2,"tmdb":"777",
             "following":true,"timed":false}
        ]}"""

    @Test
    fun aWaitingShowIsFollowedAndUnfollowedByItsTmdbId() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/calendar", answer)
            server.json("DELETE", "/api/v1/metadata/show/777/follow", """{"tmdb_id":"777","following":false}""")
            server.json("PUT", "/api/v1/metadata/show/777/follow", """{"tmdb_id":"777","following":true}""")
            val presenter = CalendarPresenter(server.api(), { downloadsAccount() }, clock, zurich)
            presenter.load()
            val waiting =
                presenter.state.value.days[0]
                    .groups[0]
            assertEquals("show", presenter.link(waiting)?.kind)
            assertEquals("777", presenter.link(waiting)?.tmdb)
            presenter.follow(waiting, on = false)
            assertEquals(1, server.requests.count { it.method == "DELETE" && it.path == "/api/v1/metadata/show/777/follow" })
            assertEquals(
                CalendarNoticeKind.UNFOLLOWED,
                presenter.state.value.notice
                    ?.kind,
            )
            assertEquals(0, presenter.state.value.myFollows)
            assertTrue(
                presenter.state.value.days
                    .isEmpty(),
            )
        }

    @Test
    fun todayWorksWhenNothingIsComingUp() =
        runTest {
            val server = FakeServer()
            server.json(
                "GET",
                "/api/v1/calendar",
                """{"from":"2026-10-25","to":"2026-12-07","titles":"all","my_follows":0,"people":1,"dates":[]}""",
            )
            val presenter = CalendarPresenter(server.api(), { downloadsAccount() }, clock, zurich)
            presenter.load()
            presenter.next()
            presenter.goToday()
            assertEquals(Month(2026, 11), presenter.state.value.month)
            assertEquals(today, presenter.state.value.selected)
        }
}
