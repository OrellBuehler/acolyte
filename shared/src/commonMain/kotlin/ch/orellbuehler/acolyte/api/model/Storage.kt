package ch.orellbuehler.acolyte.api.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class StorageDetail(
    val kind: String = "",
    val items: Long = 0,
    val bytes: Long = 0,
)

@Serializable
data class StoragePart(
    val id: String = "",
    val bytes: Long = 0,
    val items: Long = 0,
    val clearable: Boolean = false,
    val limit: Long = 0,
    @SerialName("days_kept") val daysKept: Int? = null,
    val detail: List<StorageDetail> = emptyList(),
)

@Serializable
data class StorageReport(
    val parts: List<StoragePart> = emptyList(),
    val total: Long = 0,
    @SerialName("disk_free") val diskFree: Long = -1,
    val reclaimable: Long = 0,
    @SerialName("artwork_gb") val artworkGb: Int = 0,
    @SerialName("artwork_gb_choices") val artworkGbChoices: List<Int> = emptyList(),
    @SerialName("metadata_mb") val metadataMb: Int = 0,
    @SerialName("metadata_mb_choices") val metadataMbChoices: List<Int> = emptyList(),
    @SerialName("history_routine_days") val historyRoutineDays: Int = 30,
    @SerialName("history_other_days") val historyOtherDays: Int = 0,
)

@Serializable
internal data class StorageLimitsChange(
    @SerialName("artwork_gb") val artworkGb: Int? = null,
    @SerialName("metadata_mb") val metadataMb: Int? = null,
    @SerialName("history_routine_days") val historyRoutineDays: Int? = null,
    @SerialName("history_other_days") val historyOtherDays: Int? = null,
)

@Serializable
internal data class StorageClearBody(
    val part: String,
    val days: Int = 0,
)

@Serializable
data class StorageCleared(
    val cleared: Long = 0,
)

@Serializable
data class StorageCompacted(
    val ok: Boolean = false,
)

@Serializable
data class StorageGroup(
    val id: Long = 0,
    val name: String = "",
    val priority: Int = 0,
    val strategy: String = "most_free",
    @SerialName("min_free_space") val minFreeSpace: Long = 0,
    val enabled: Boolean = true,
    @SerialName("library_folder_ids") val libraryFolderIds: List<Long> = emptyList(),
)

@Serializable
data class StorageGroupList(
    val on: Boolean = false,
    @SerialName("storage_groups") val storageGroups: List<StorageGroup> = emptyList(),
)

@Serializable
internal data class StorageGroupsChange(
    val on: Boolean? = null,
    val order: List<Long>? = null,
)

@Serializable
internal data class StorageGroupInput(
    val name: String? = null,
    val strategy: String? = null,
    @SerialName("min_free_space") val minFreeSpace: Long? = null,
    val enabled: Boolean? = null,
    @SerialName("library_folder_ids") val libraryFolderIds: List<Long>? = null,
)

@Serializable
data class StoragePlaceFolder(
    val id: Long = 0,
    val path: String = "",
    val label: String = "",
)

@Serializable
data class StoragePlaceChoice(
    val id: Long = 0,
    val path: String = "",
    val label: String = "",
    @SerialName("free_space") val freeSpace: Long = 0,
)

@Serializable
data class StoragePlace(
    val grouped: Boolean = false,
    @SerialName("library_folder") val libraryFolder: StoragePlaceFolder? = null,
    val group: String = "",
    val choices: List<StoragePlaceChoice> = emptyList(),
    val passed: List<String> = emptyList(),
    val error: String = "",
)
