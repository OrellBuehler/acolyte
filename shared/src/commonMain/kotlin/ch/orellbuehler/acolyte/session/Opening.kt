package ch.orellbuehler.acolyte.session

import ch.orellbuehler.acolyte.nav.Section

enum class OpensOn(
    val wire: String,
    val section: Section,
) {
    HOME("home", Section.HOME),
    EXPLORE("explore", Section.EXPLORE),
    POPULAR("popular", Section.POPULAR),
    LIBRARY("library", Section.LIBRARY),
    ;

    companion object {
        fun of(wire: String): OpensOn = entries.firstOrNull { it.wire == wire.trim().lowercase() } ?: OpensOn.HOME
    }
}
