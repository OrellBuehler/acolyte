package ch.orellbuehler.acolyte.feature.cleanup

import ch.orellbuehler.acolyte.api.model.CleanupConditions
import ch.orellbuehler.acolyte.api.model.CleanupFinishedBy
import ch.orellbuehler.acolyte.api.model.CleanupRule
import ch.orellbuehler.acolyte.api.model.CleanupRuleBody
import ch.orellbuehler.acolyte.feature.library.LibraryLogic
import kotlin.math.ceil

enum class CleanupRuleState(
    val wire: String,
) {
    PREVIEW("preview"),
    ON("on"),
    OFF("off"),
    ;

    companion object {
        fun of(wire: String): CleanupRuleState = entries.firstOrNull { it.wire == wire } ?: PREVIEW
    }
}

enum class CleanupLineKind {
    FINISHED,
    LAST_WATCHED,
    ADDED_UNWATCHED,
    ASKED_BY,
    GRACE,
}

data class CleanupLinePart(
    val kind: CleanupLineKind,
    val count: Int,
)

data class CleanupDraft(
    val name: String = "",
    val kind: String = "movie",
    val folder: Long = 0,
    val finished: Boolean = true,
    val finishedDays: Int = DEFAULT_FINISHED_DAYS,
    val people: List<String> = emptyList(),
    val lastWatched: Int? = null,
    val addedUnwatched: Int? = null,
    val askedBy: List<Long> = emptyList(),
    val grace: Int = DEFAULT_GRACE_DAYS,
    val neverAdd: Boolean = false,
    val plexLabel: Boolean = false,
    val state: CleanupRuleState = CleanupRuleState.PREVIEW,
    val previewedAt: String? = null,
) {
    val ready: Boolean get() = name.isNotBlank() && hasCondition

    val hasCondition: Boolean get() = finished || lastWatched != null || addedUnwatched != null || askedBy.isNotEmpty()

    internal fun body(state: CleanupRuleState = this.state): CleanupRuleBody =
        CleanupRuleBody(
            name = name.trim(),
            kind = kind,
            libraryFolderId = folder.takeIf { it > 0 },
            conditions =
                CleanupConditions(
                    finishedBy = if (finished) CleanupFinishedBy(people, finishedDays) else null,
                    lastWatchedDays = lastWatched,
                    addedUnwatchedDays = addedUnwatched,
                    askedBy = askedBy,
                ),
            graceDays = grace,
            neverAdd = neverAdd,
            plexLabel = plexLabel,
            state = state.wire,
        )

    companion object {
        const val DEFAULT_FINISHED_DAYS = 30
        const val DEFAULT_GRACE_DAYS = 14
        const val MAX_DAYS = 3650
        const val MAX_GRACE_DAYS = 365
    }
}

object CleanupLogic {
    private const val DAY_MILLIS = 86_400_000.0
    private const val PREVIEW_KEEP_MILLIS = 24 * 3_600_000L

    fun draftOf(rule: CleanupRule): CleanupDraft {
        val c = rule.conditions
        return CleanupDraft(
            name = rule.name,
            kind = rule.kind,
            folder = rule.libraryFolderId ?: 0,
            finished = c.finishedBy != null,
            finishedDays = c.finishedBy?.days ?: CleanupDraft.DEFAULT_FINISHED_DAYS,
            people = c.finishedBy?.people.orEmpty(),
            lastWatched = c.lastWatchedDays,
            addedUnwatched = c.addedUnwatchedDays,
            askedBy = c.askedBy,
            grace = rule.graceDays,
            neverAdd = rule.neverAdd,
            plexLabel = rule.plexLabel,
            state = CleanupRuleState.of(rule.state),
            previewedAt = rule.previewedAt,
        )
    }

    fun mayTurnOn(
        rule: CleanupRule,
        now: Long = LibraryLogic.now(),
    ): Boolean {
        val at = rule.previewedAt?.let { LibraryLogic.millis(it) } ?: return false
        return now - at <= PREVIEW_KEEP_MILLIS
    }

    fun daysUntil(
        at: String,
        now: Long = LibraryLogic.now(),
    ): Int {
        val ms = LibraryLogic.millis(at) ?: return 0
        return ceil((ms - now) / DAY_MILLIS).toInt().coerceAtLeast(0)
    }

    fun line(rule: CleanupRule): List<CleanupLinePart> {
        val c = rule.conditions
        return listOfNotNull(
            c.finishedBy?.let { CleanupLinePart(CleanupLineKind.FINISHED, it.days) },
            c.lastWatchedDays?.let { CleanupLinePart(CleanupLineKind.LAST_WATCHED, it) },
            c.addedUnwatchedDays?.let { CleanupLinePart(CleanupLineKind.ADDED_UNWATCHED, it) },
            c.askedBy.takeIf { it.isNotEmpty() }?.let { CleanupLinePart(CleanupLineKind.ASKED_BY, it.size) },
            CleanupLinePart(CleanupLineKind.GRACE, rule.graceDays),
        )
    }

    fun days(text: String): Int? {
        val digits = text.filter { it.isDigit() }.take(4)
        if (digits.isEmpty()) return null
        return digits.toInt().coerceIn(0, CleanupDraft.MAX_DAYS)
    }

    fun graceDays(text: String): Int {
        val digits = text.filter { it.isDigit() }.take(3)
        return (digits.toIntOrNull() ?: 0).coerceIn(0, CleanupDraft.MAX_GRACE_DAYS)
    }
}
