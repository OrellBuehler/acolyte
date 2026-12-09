package ch.orellbuehler.acolyte.api.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class AiApprovals(
    val enabled: Boolean = false,
    val approvals: List<AiApproval> = emptyList(),
)

@Serializable
data class AiApproval(
    val token: String = "",
    val tool: String = "",
    val client: String = "",
    val approved: Boolean = false,
    @SerialName("expires_in_s") val expiresInS: Int = 0,
    val made: String = "",
    @SerialName("tmdb_id") val tmdbId: String = "",
    val kind: String = "",
    val name: String = "",
    val year: Int = 0,
    @SerialName("plugin_tool") val pluginTool: String = "",
    val args: String = "",
)

@Serializable
internal data class AiApprovalDecision(
    val allow: Boolean,
)

@Serializable
data class AiApprovalDecided(
    val approved: Boolean = false,
    @SerialName("expires_in_s") val expiresInS: Int = 0,
)
