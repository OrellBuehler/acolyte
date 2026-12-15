package ch.orellbuehler.acolyte.api.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class AppToken(
    val id: Long = 0,
    val device: String = "",
    val hint: String = "",
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("last_used_at") val lastUsedAt: String = "",
    @SerialName("expires_at") val expiresAt: String = "",
)

@Serializable
data class AppTokens(
    @SerialName("app_tokens") val appTokens: List<AppToken> = emptyList(),
)

@Serializable
internal data class AppTokenMake(
    val device: String,
)

@Serializable
internal data class AppTokenMade(
    val id: Long = 0,
    val device: String = "",
    val token: String = "",
    @SerialName("expires_after_idle_days") val expiresAfterIdleDays: Int = 0,
)
