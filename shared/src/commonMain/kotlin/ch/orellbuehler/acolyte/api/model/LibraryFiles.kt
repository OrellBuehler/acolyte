package ch.orellbuehler.acolyte.api.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class StatFile(
    val id: Long = 0,
    @SerialName("title_id") val titleId: Long = 0,
    val title: String = "",
    val path: String = "",
    val size: Long = 0,
)

@Serializable
internal data class StatsCheckBody(
    @SerialName("file_ids") val fileIds: List<Long>,
)

@Serializable
data class StatsChecked(
    val files: List<StatsCheckedFile> = emptyList(),
)

@Serializable
data class StatsCheckedFile(
    val id: Long = 0,
    val title: String = "",
    val path: String = "",
    val result: String = "",
    val facts: List<String> = emptyList(),
    val reason: String = "",
)
