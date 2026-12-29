package ch.orellbuehler.acolyte.feature.library

import ch.orellbuehler.acolyte.api.Api
import ch.orellbuehler.acolyte.api.ApiResult
import ch.orellbuehler.acolyte.api.LibraryEndpoints
import kotlinx.coroutines.delay

data class LookupResult(
    val key: String,
    val name: String,
    val year: Int,
    val poster: String,
    val titleId: Long,
) {
    val inLibrary: Boolean get() = titleId > 0
}

internal class TitleLookup(
    private val api: Api,
) {
    suspend fun find(
        kind: String,
        text: String,
        source: String = "",
        splitYear: Boolean = true,
    ): ApiResult<List<LookupResult>> =
        when (kind) {
            "music" -> artists(text)
            "show" -> shows(text, source)
            else -> movies(text, splitYear)
        }

    private suspend fun shows(
        text: String,
        source: String,
    ): ApiResult<List<LookupResult>> =
        when (val r = api.result(LibraryEndpoints.lookupShows, "term" to text, "source" to source.ifEmpty { null })) {
            is ApiResult.Ok ->
                ApiResult.Ok(
                    r.value.shows
                        .map { LookupResult(showKey(it.source, it.ids), it.name, it.year, it.poster, it.titleId) }
                        .filter { it.key.isNotEmpty() },
                )
            is ApiResult.Failed -> r
        }

    private suspend fun movies(
        text: String,
        splitYear: Boolean,
    ): ApiResult<List<LookupResult>> {
        val match = if (splitYear) YEAR.matchEntire(text) else null
        val r =
            if (match != null) {
                api.result(LibraryEndpoints.lookupMovies, "term" to match.groupValues[1], "year" to match.groupValues[2])
            } else {
                api.result(LibraryEndpoints.lookupMovies, "term" to text)
            }
        return when (r) {
            is ApiResult.Ok ->
                ApiResult.Ok(
                    r.value.movies
                        .map { LookupResult(it.ids["tmdb"].orEmpty(), it.name, it.year, it.poster, it.titleId) }
                        .filter { it.key.isNotEmpty() },
                )
            is ApiResult.Failed -> r
        }
    }

    private suspend fun artists(text: String): ApiResult<List<LookupResult>> {
        repeat(ARTIST_TRIES) {
            when (val r = api.result(LibraryEndpoints.lookupArtists, "term" to text)) {
                is ApiResult.Ok -> {
                    if (!r.value.pending || it == ARTIST_TRIES - 1) {
                        return ApiResult.Ok(
                            r.value.artists.map { a ->
                                val name = if (a.disambiguation.isNotEmpty()) "${a.name} (${a.disambiguation})" else a.name
                                LookupResult("mbid:${a.mbid}", name, 0, a.image, a.titleId)
                            },
                        )
                    }
                }
                is ApiResult.Failed -> return r
            }
            delay(ARTIST_WAIT)
        }
        return ApiResult.Ok(emptyList())
    }

    private fun showKey(
        source: String,
        ids: Map<String, String>,
    ): String {
        for (k in listOf(source, "tmdb", "tvdb", "tvmaze", "imdb")) ids[k]?.takeIf { it.isNotEmpty() }?.let { return "$k:$it" }
        return ""
    }

    private companion object {
        val YEAR = Regex("^(.*?)\\s+\\(?((?:19|20)\\d\\d)\\)?$")
        const val ARTIST_TRIES = 6
        const val ARTIST_WAIT = 1_500L
    }
}
