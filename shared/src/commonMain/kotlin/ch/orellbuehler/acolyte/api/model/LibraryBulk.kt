package ch.orellbuehler.acolyte.api.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class TitlesDelete(
    val ids: List<Long>,
    @SerialName("delete_files") val deleteFiles: Boolean,
    @SerialName("never_add") val neverAdd: Boolean,
    val apply: Boolean,
)

@Serializable
internal data class BulkRemove(
    val plans: List<RemovePlan> = emptyList(),
    val files: Int = 0,
    val subtitles: Int = 0,
    val bytes: Long = 0,
    val kept: Map<String, Int> = emptyMap(),
    val protected: List<String> = emptyList(),
    @SerialName("active_downloads") val activeDownloads: Int = 0,
    @SerialName("holding_days") val holdingDays: Int = 0,
    @SerialName("delete_at_once") val deleteAtOnce: Boolean = false,
    @SerialName("hands_off") val handsOff: Boolean = false,
    val applied: Int = 0,
    val failed: List<BulkFail> = emptyList(),
)

@Serializable
internal data class BulkFail(
    @SerialName("title_id") val titleId: Long = 0,
    val name: String = "",
    val error: String = "",
)

@Serializable
internal data class RelinkSuggestBody(
    val ids: List<Long>,
)

@Serializable
internal data class RelinkSuggestions(
    val copies: List<RelinkSuggestion> = emptyList(),
    val fine: Int = 0,
)

@Serializable
internal data class RelinkSuggestion(
    @SerialName("title_id") val titleId: Long = 0,
    val name: String = "",
    val kind: String = "",
    @SerialName("version_id") val versionId: Long = 0,
    val label: String = "",
    val folder: String = "",
    val missing: Int = 0,
    val folders: List<RelinkCandidate> = emptyList(),
    val pick: String = "",
    val why: String = "",
)

@Serializable
internal data class RelinkCandidate(
    val folder: String = "",
    val found: Int = 0,
)

@Serializable
internal data class RelinkManyBody(
    val links: List<RelinkLink>,
)

@Serializable
internal data class RelinkLink(
    @SerialName("title_id") val titleId: Long,
    @SerialName("version_id") val versionId: Long,
    val folder: String,
)

@Serializable
internal data class RelinkResults(
    val results: List<RelinkOutcome> = emptyList(),
)

@Serializable
internal data class RelinkOutcome(
    @SerialName("title_id") val titleId: Long = 0,
    @SerialName("version_id") val versionId: Long = 0,
    val folder: String = "",
    val name: String = "",
    val found: Int = 0,
    val error: String = "",
)

@Serializable
internal data class DiskReport(
    @SerialName("folder_id") val folderId: Long = 0,
    val reason: String = "",
    val empty: Boolean = false,
    @SerialName("mostly_gone") val mostlyGone: Boolean = false,
    val checked: Int = 0,
    val unread: Int = 0,
    val gone: List<DiskEntry> = emptyList(),
    val back: List<DiskEntry> = emptyList(),
    val titles: List<DiskTitle> = emptyList(),
    @SerialName("still_missing") val stillMissing: List<DiskEntry> = emptyList(),
    @SerialName("still_missing_total") val stillMissingTotal: Int = 0,
    @SerialName("still_left") val stillLeft: Int = 0,
    @SerialName("still_mostly_gone") val stillMostlyGone: Boolean = false,
    @SerialName("gone_total") val goneTotal: Int = 0,
    @SerialName("back_total") val backTotal: Int = 0,
    @SerialName("titles_total") val titlesTotal: Int = 0,
    @SerialName("no_files") val noFiles: Int = 0,
)

@Serializable
internal data class DiskEntry(
    @SerialName("file_id") val fileId: Long = 0,
    val title: String = "",
    val path: String = "",
)

@Serializable
internal data class DiskTitle(
    val id: Long = 0,
    val name: String = "",
    val files: Int = 0,
)

@Serializable
internal data class DiskFix(
    val missing: List<Long> = emptyList(),
    val present: List<Long> = emptyList(),
    @SerialName("look_again") val lookAgain: List<Long> = emptyList(),
    val remove: List<Long> = emptyList(),
    val mounted: Boolean = false,
)

@Serializable
internal data class DiskFixed(
    val missing: Int = 0,
    val present: Int = 0,
    @SerialName("look_again") val lookAgain: Int = 0,
    val removed: Int = 0,
    val skipped: Int = 0,
    @SerialName("not_removed") val notRemoved: List<String> = emptyList(),
)

@Serializable
internal data class CollectionsMissing(
    val collections: List<CollectionMissing> = emptyList(),
)

@Serializable
internal data class CollectionMissing(
    @SerialName("tmdb_id") val tmdbId: String = "",
    val parts: List<DiscoverItem> = emptyList(),
    val coming: Int = 0,
    val unread: Boolean = false,
)

@Serializable
internal data class KeepComplete(
    @SerialName("keep_complete") val keepComplete: Boolean,
)

@Serializable
internal data class KeepCompleteAnswer(
    val id: Long = 0,
    @SerialName("keep_complete") val keepComplete: Boolean = false,
)
