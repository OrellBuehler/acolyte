package ch.orellbuehler.acolyte.api.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class HeldBetterList(
    val held: List<HeldBetterCopy> = emptyList(),
)

@Serializable
data class HeldBetterCopy(
    @SerialName("release") val candidate: TitleRelease = TitleRelease(),
    @SerialName("slot_id") val slotId: Long = 0,
    @SerialName("slot_ids") val slotIds: List<Long> = emptyList(),
    val version: String = "",
    val episode: String = "",
    val files: List<HeldBetterFile> = emptyList(),
)

@Serializable
data class HeldBetterFile(
    val size: Long = 0,
    val step: String = "",
    val points: Int = 0,
    val read: TitleReleaseRead? = null,
)

@Serializable
data class TitleTrailer(
    val state: String = "",
    val height: Int = 0,
    val can: Boolean = false,
)

@Serializable
internal data class WatchedMark(
    val watched: Boolean,
    val season: Int? = null,
    val episode: Int? = null,
)

@Serializable
data class WatchedSaved(
    val saved: Boolean = false,
)

@Serializable
internal data class LeftoverVersionBody(
    val label: String,
)

@Serializable
data class LeftoverVersion(
    @SerialName("version_id") val versionId: Long = 0,
    val label: String = "",
    val edition: String = "",
)
