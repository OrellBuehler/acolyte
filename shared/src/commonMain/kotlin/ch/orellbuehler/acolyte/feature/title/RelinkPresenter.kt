package ch.orellbuehler.acolyte.feature.title

import ch.orellbuehler.acolyte.api.Api
import ch.orellbuehler.acolyte.api.ApiError
import ch.orellbuehler.acolyte.api.ApiResult
import ch.orellbuehler.acolyte.api.CleanupEndpoints
import ch.orellbuehler.acolyte.api.model.RelinkBody
import ch.orellbuehler.acolyte.api.model.RelinkFolder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class RelinkState(
    val label: String,
    val folderName: String,
    val found: List<RelinkFolder> = emptyList(),
    val missing: Int = 0,
    val folder: String = "",
    val saving: Boolean = false,
    val error: ApiError? = null,
    val done: Boolean = false,
) {
    val canSave: Boolean get() = folder.isNotBlank() && !saving && !done
}

class RelinkPresenter internal constructor(
    private val api: Api,
    private val titleId: Long,
    private val versionId: Long,
    label: String,
    folderPath: String,
    private val onRelinked: suspend () -> Unit,
) {
    private val mutableState =
        MutableStateFlow(RelinkState(label, folderPath.trimEnd('/', '\\').substringAfterLast('/').substringAfterLast('\\')))

    val state: StateFlow<RelinkState> = mutableState.asStateFlow()

    suspend fun load() {
        val result = api.result(CleanupEndpoints.relinkFolders, "id" to titleId, "vid" to versionId)
        if (result !is ApiResult.Ok) return
        mutableState.update { s ->
            val best =
                result.value.folders
                    .firstOrNull()
                    ?.takeIf { it.found > 0 }
                    ?.folder
                    .orEmpty()
            s.copy(
                found = result.value.folders,
                missing = result.value.missing,
                folder = s.folder.ifEmpty { best },
            )
        }
    }

    fun setFolder(text: String) = mutableState.update { it.copy(folder = text.take(MAX_FOLDER), error = null) }

    suspend fun save() {
        val s = mutableState.value
        if (!s.canSave) return
        mutableState.update { it.copy(saving = true, error = null) }
        when (val result = api.result(CleanupEndpoints.relink, RelinkBody(s.folder.trim()), "id" to titleId, "vid" to versionId)) {
            is ApiResult.Ok -> {
                mutableState.update { it.copy(saving = false, done = true) }
                onRelinked()
            }
            is ApiResult.Failed -> mutableState.update { it.copy(saving = false, error = result.error) }
        }
    }

    private companion object {
        const val MAX_FOLDER = 300
    }
}
