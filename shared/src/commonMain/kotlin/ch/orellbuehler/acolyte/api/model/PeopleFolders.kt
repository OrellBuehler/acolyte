package ch.orellbuehler.acolyte.api.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class PersonFolders(
    val movie: Long = 0,
    val show: Long = 0,
    val music: Long = 0,
) {
    fun of(kind: String): Long =
        when (kind) {
            "movie" -> movie
            "show" -> show
            else -> music
        }

    fun with(
        kind: String,
        id: Long,
    ): PersonFolders =
        when (kind) {
            "movie" -> copy(movie = id)
            "show" -> copy(show = id)
            else -> copy(music = id)
        }
}

@Serializable
data class AskLimitRow(
    @SerialName("user_id") val userId: Long = 0,
    val name: String = "",
    val role: String = "",
    @SerialName("movies_per_week") val moviesPerWeek: Int? = null,
    @SerialName("shows_per_week") val showsPerWeek: Int? = null,
    @SerialName("music_per_week") val musicPerWeek: Int? = null,
    @SerialName("no_limit") val noLimit: Boolean = false,
    val folders: PersonFolders = PersonFolders(),
)

@Serializable
data class AskLimits(
    val limits: List<AskLimitRow> = emptyList(),
)

@Serializable
internal data class AskLimitBody(
    @SerialName("movies_per_week") val moviesPerWeek: Int?,
    @SerialName("shows_per_week") val showsPerWeek: Int?,
    @SerialName("music_per_week") val musicPerWeek: Int?,
    val folders: PersonFolders,
)
