package ch.orellbuehler.acolyte.feature.library

import ch.orellbuehler.acolyte.api.ApiError
import ch.orellbuehler.acolyte.api.model.BulkRemove
import ch.orellbuehler.acolyte.api.model.RelinkSuggestion
import ch.orellbuehler.acolyte.api.model.RelinkSuggestions

data class RemoveKept(
    val reason: String,
    val count: Int,
)

data class RemoveReview(
    val titles: Int,
    val deleteFiles: Boolean = false,
    val neverAdd: Boolean = false,
    val checking: Boolean = true,
    val toGo: Int = 0,
    val files: Int = 0,
    val subtitles: Int = 0,
    val bytes: Long = 0,
    val kept: List<RemoveKept> = emptyList(),
    val protectedNames: List<String> = emptyList(),
    val activeDownloads: Int = 0,
    val holdingDays: Int = 0,
    val deleteAtOnce: Boolean = false,
    val handsOff: Boolean = false,
    val failedNames: List<String> = emptyList(),
    val error: ApiError? = null,
    val running: Boolean = false,
) {
    val keptTotal: Int get() = kept.sumOf { it.count }
    val canConfirm: Boolean get() = !checking && !running && error == null && toGo > 0
    val filesShown: Boolean get() = deleteFiles && !handsOff
}

data class RelinkFolderOption(
    val folder: String,
    val found: Int,
)

data class RelinkRow(
    val key: String,
    val titleId: Long,
    val versionId: Long,
    val name: String,
    val label: String,
    val folder: String,
    val missing: Int,
    val options: List<RelinkFolderOption>,
    val chosen: String,
    val ticked: Boolean,
    val why: String,
)

data class RelinkReview(
    val checking: Boolean = true,
    val rows: List<RelinkRow> = emptyList(),
    val fine: Int = 0,
    val error: ApiError? = null,
    val running: Boolean = false,
) {
    val linkCount: Int get() = rows.count { it.ticked && it.chosen.isNotEmpty() }
    val canConfirm: Boolean get() = !checking && !running && linkCount > 0
    val isEmpty: Boolean get() = !checking && error == null && rows.isEmpty()
}

enum class MissingMode {
    OFF,
    ON,
    ONLY,
}

data class MissingMovie(
    val tmdb: String,
    val name: String,
    val year: Int,
    val poster: String?,
    val added: Boolean,
)

internal object LibraryBulk {
    private val keptReasons = setOf("found", "look_only", "missing", "error", "protected")

    fun removeReview(
        was: RemoveReview,
        plan: BulkRemove,
    ): RemoveReview =
        was.copy(
            checking = false,
            error = null,
            toGo = plan.plans.size - plan.protected.size,
            files = plan.files,
            subtitles = plan.subtitles,
            bytes = plan.bytes,
            kept =
                plan.kept
                    .filter { (reason, count) -> count > 0 && reason in keptReasons }
                    .map { (reason, count) -> RemoveKept(reason, count) }
                    .sortedByDescending { it.count },
            protectedNames = plan.protected,
            activeDownloads = plan.activeDownloads,
            holdingDays = plan.holdingDays,
            deleteAtOnce = plan.deleteAtOnce,
            handsOff = plan.handsOff,
            failedNames = plan.failed.map { it.name.ifEmpty { "#${it.titleId}" } },
        )

    fun relinkKey(
        titleId: Long,
        versionId: Long,
    ): String = "$titleId:$versionId"

    fun relinkReview(answer: RelinkSuggestions): RelinkReview =
        RelinkReview(checking = false, rows = answer.copies.map { relinkRow(it) }, fine = answer.fine)

    private fun relinkRow(c: RelinkSuggestion): RelinkRow =
        RelinkRow(
            key = relinkKey(c.titleId, c.versionId),
            titleId = c.titleId,
            versionId = c.versionId,
            name = c.name,
            label = c.label.takeUnless { it.isEmpty() || it == "Main" }.orEmpty(),
            folder = c.folder,
            missing = c.missing,
            options = c.folders.map { RelinkFolderOption(it.folder, it.found) },
            chosen = c.pick,
            ticked = c.pick.isNotEmpty(),
            why = c.why,
        )

    fun choose(
        rows: List<RelinkRow>,
        key: String,
        folder: String,
    ): List<RelinkRow> = rows.map { if (it.key == key) it.copy(chosen = folder, ticked = folder.isNotEmpty()) else it }

    fun tick(
        rows: List<RelinkRow>,
        key: String,
    ): List<RelinkRow> = rows.map { if (it.key == key && it.chosen.isNotEmpty()) it.copy(ticked = !it.ticked) else it }
}
