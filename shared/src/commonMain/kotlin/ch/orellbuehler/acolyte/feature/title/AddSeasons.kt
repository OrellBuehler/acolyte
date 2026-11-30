package ch.orellbuehler.acolyte.feature.title

import ch.orellbuehler.acolyte.api.model.AskShowSeason
import ch.orellbuehler.acolyte.api.model.LookupShow
import ch.orellbuehler.acolyte.api.model.TitleSeasonBrief

data class SeasonRow(
    val number: Int,
    val asked: Boolean,
    val episodes: Int = 0,
)

internal object AddSeasons {
    fun rows(
        show: LookupShow?,
        briefs: List<TitleSeasonBrief>,
    ): List<SeasonRow> {
        val numbers =
            show
                ?.seasons
                .orEmpty()
                .map(AskShowSeason::number)
                .ifEmpty { briefs.map { it.number } }
        val ask = show?.ask?.takeIf { it.state != "turned_down" }
        return rows(numbers, ask?.seasons.orEmpty(), ask != null, briefs.associate { it.number to it.episodeCount })
    }

    fun rows(
        seasons: List<Int>,
        askedSeasons: List<Int>,
        asked: Boolean,
        episodes: Map<Int, Int> = emptyMap(),
    ): List<SeasonRow> {
        val whole = asked && askedSeasons.isEmpty()
        return seasons.distinct().sorted().map { SeasonRow(it, whole || it in askedSeasons, episodes[it] ?: 0) }
    }

    fun selectAll(rows: List<SeasonRow>): List<Int> {
        val open = rows.filter { !it.asked }
        val real = open.filter { it.number > 0 }
        return (real.ifEmpty { open }).map { it.number }
    }
}
