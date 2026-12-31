package ch.orellbuehler.acolyte.feature.library

import ch.orellbuehler.acolyte.api.Api
import ch.orellbuehler.acolyte.api.ApiError
import ch.orellbuehler.acolyte.api.ApiErrorCode
import ch.orellbuehler.acolyte.api.ApiResult
import ch.orellbuehler.acolyte.api.TitleEndpoints
import ch.orellbuehler.acolyte.api.model.ChangeMatchBody
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class MatchOption(
    val key: String,
    val name: String,
    val year: Int,
    val poster: String,
    val now: Boolean,
    val inLibrary: Boolean,
    val canUse: Boolean,
) {
    val label: String get() = if (year > 0) "$name ($year)" else name
}

data class ChangeMatchState(
    val kind: String,
    val current: String,
    val term: String,
    val options: List<MatchOption> = emptyList(),
    val looking: Boolean = false,
    val nothing: Boolean = false,
    val using: String = "",
    val error: ApiError? = null,
    val unsupported: Boolean = false,
    val done: Boolean = false,
) {
    val canLook: Boolean get() = term.isNotBlank() && using.isEmpty()

    val idHint: String
        get() =
            when (kind) {
                "show" -> "tvdb:123"
                "music" -> "mbid:<id>"
                else -> "tmdb:123"
            }
}

class ChangeMatchPresenter internal constructor(
    private val api: Api,
    private val titleId: Long,
    private val kind: String,
    name: String,
    year: Int,
    private val source: String,
    private val onChanged: suspend (String) -> Unit,
) {
    private val mutableState =
        MutableStateFlow(ChangeMatchState(kind = kind, current = if (year > 0) "$name ($year)" else name, term = name))
    private val titles = TitleLookup(api)
    private var asked = 0

    val state: StateFlow<ChangeMatchState> = mutableState.asStateFlow()

    fun setTerm(text: String) = mutableState.update { it.copy(term = text) }

    suspend fun look() {
        val text = mutableState.value.term.trim()
        if (text.isEmpty()) return
        val turn = ++asked
        mutableState.update { it.copy(looking = true, nothing = false, error = null) }
        val result = titles.find(kind, text, source, splitYear = false)
        if (turn != asked) return
        mutableState.update {
            when (result) {
                is ApiResult.Ok -> it.copy(looking = false, options = result.value.map(::option), nothing = result.value.isEmpty())
                is ApiResult.Failed -> it.copy(looking = false, error = result.error)
            }
        }
    }

    suspend fun use(key: String) {
        val s = mutableState.value
        val option = s.options.firstOrNull { it.key == key && it.canUse } ?: return
        if (s.using.isNotEmpty() || s.done) return
        mutableState.update { it.copy(using = key, error = null) }
        when (val result = api.result(TitleEndpoints.changeMatch, ChangeMatchBody(key), "id" to titleId)) {
            is ApiResult.Ok -> {
                mutableState.update { it.copy(using = "", done = true) }
                onChanged(option.label)
            }
            is ApiResult.Failed ->
                mutableState.update {
                    it.copy(using = "", error = result.error, unsupported = result.error.code == ApiErrorCode.NOT_FOUND)
                }
        }
    }

    private fun option(found: LookupResult): MatchOption {
        val now = found.titleId == titleId
        return MatchOption(
            key = if (':' in found.key) found.key else "tmdb:${found.key}",
            name = found.name,
            year = found.year,
            poster = found.poster,
            now = now,
            inLibrary = found.inLibrary && !now,
            canUse = !found.inLibrary || (kind == "show" && now),
        )
    }
}
