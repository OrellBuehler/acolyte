package ch.orellbuehler.acolyte.api.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class MusicApplyBody(
    val monitor: Boolean? = null,
    @SerialName("title_ids") val titleIds: List<Long>? = null,
)

@Serializable
data class MusicApplied(
    val artists: Int = 0,
)
