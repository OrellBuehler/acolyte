package ch.orellbuehler.acolyte.api.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class CleanupRuleList(
    val rules: List<CleanupRule> = emptyList(),
    @SerialName("watch_history") val watchHistory: Boolean = false,
    val people: List<CleanupRulePerson> = emptyList(),
)

@Serializable
data class CleanupRulePerson(
    val key: String = "",
    val name: String = "",
    val server: String = "",
)

@Serializable
data class CleanupRule(
    val id: Long = 0,
    val name: String = "",
    val kind: String = "movie",
    @SerialName("applies_to") val appliesTo: String = "",
    @SerialName("library_folder_id") val libraryFolderId: Long? = null,
    val conditions: CleanupConditions = CleanupConditions(),
    @SerialName("grace_days") val graceDays: Int = 0,
    @SerialName("never_add") val neverAdd: Boolean = false,
    @SerialName("plex_label") val plexLabel: Boolean = false,
    val state: String = "preview",
    @SerialName("previewed_at") val previewedAt: String? = null,
)

@Serializable
data class CleanupConditions(
    @SerialName("finished_by") val finishedBy: CleanupFinishedBy? = null,
    @SerialName("last_watched_days") val lastWatchedDays: Int? = null,
    @SerialName("added_unwatched_days") val addedUnwatchedDays: Int? = null,
    @SerialName("asked_by") val askedBy: List<Long> = emptyList(),
    @SerialName("in_collection") val inCollection: String? = null,
    @SerialName("keep_newest") val keepNewest: Int? = null,
)

@Serializable
data class CleanupFinishedBy(
    val people: List<String> = emptyList(),
    val days: Int = 0,
)

@Serializable
internal data class CleanupRuleBody(
    val name: String,
    val kind: String,
    @SerialName("applies_to") val appliesTo: String?,
    @SerialName("library_folder_id") val libraryFolderId: Long?,
    val conditions: CleanupConditions,
    @SerialName("grace_days") val graceDays: Int,
    @SerialName("never_add") val neverAdd: Boolean,
    @SerialName("plex_label") val plexLabel: Boolean,
    val state: String,
)

@Serializable
data class CleanupPreview(
    val matches: List<CleanupMatch> = emptyList(),
    val skipped: List<CleanupMatch> = emptyList(),
    val bytes: Long = 0,
    @SerialName("folder_titles") val folderTitles: Int = 0,
    @SerialName("too_wide") val tooWide: Boolean = false,
    @SerialName("watch_history") val watchHistory: Boolean = false,
    val unread: Boolean = false,
)

@Serializable
data class CleanupMatch(
    @SerialName("title_id") val titleId: Long = 0,
    val kind: String = "",
    val name: String = "",
    val year: Int = 0,
    val bytes: Long = 0,
    val why: List<String> = emptyList(),
    val skip: String = "",
)

@Serializable
data class LeavingList(
    val titles: List<LeavingTitle> = emptyList(),
)

@Serializable
data class LeavingTitle(
    val id: Long = 0,
    val kind: String = "",
    val name: String = "",
    val year: Int = 0,
    val bytes: Long = 0,
    val why: List<String> = emptyList(),
    @SerialName("leaves_at") val leavesAt: String = "",
)

@Serializable
data class TitleKeep(
    val keep: Boolean = false,
    @SerialName("leaves_at") val leavesAt: String? = null,
)

@Serializable
internal data class TitleKeepSet(
    val keep: Boolean,
)

@Serializable
internal data class HoldingDelete(
    val ids: List<Long>,
)

@Serializable
data class RelinkFolders(
    val folders: List<RelinkFolder> = emptyList(),
    val missing: Int = 0,
)

@Serializable
data class RelinkFolder(
    val folder: String = "",
    val found: Int = 0,
)

@Serializable
internal data class RelinkBody(
    val folder: String,
)

@Serializable
data class RelinkResult(
    val folders: Int = 0,
    val unreachable: Int = 0,
    val missing: Int = 0,
    val back: Int = 0,
    val found: Int = 0,
)
