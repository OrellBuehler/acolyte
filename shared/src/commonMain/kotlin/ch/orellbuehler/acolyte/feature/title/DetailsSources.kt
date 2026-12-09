package ch.orellbuehler.acolyte.feature.title

object DetailsSources {
    val all: List<String> = listOf("tmdb", "tvmaze", "tvdb")

    fun name(wire: String): String =
        when (wire) {
            "tmdb" -> "TMDB"
            "tvmaze" -> "TVMaze"
            "tvdb" -> "TheTVDB"
            else -> wire
        }

    fun current(wire: String): String = wire.ifBlank { "tmdb" }
}
