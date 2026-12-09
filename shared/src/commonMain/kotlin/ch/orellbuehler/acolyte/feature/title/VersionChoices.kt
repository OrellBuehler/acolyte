package ch.orellbuehler.acolyte.feature.title

object VersionChoices {
    const val FOLLOW = "follow"
    const val WANT = "want"
    const val SKIP = "skip"

    val newEpisodes: List<String> = listOf(FOLLOW, WANT, SKIP)

    fun newEpisodes(wire: String): String = if (wire in newEpisodes) wire else FOLLOW

    internal fun toSend(
        choice: String,
        current: String,
    ): String? = choice.takeIf { it in newEpisodes && it != current }
}
