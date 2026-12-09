package ch.orellbuehler.acolyte.feature.settings.storage

import ch.orellbuehler.acolyte.api.Api
import ch.orellbuehler.acolyte.api.ApiError
import ch.orellbuehler.acolyte.api.ApiResult
import ch.orellbuehler.acolyte.api.LibraryEndpoints
import ch.orellbuehler.acolyte.api.Need
import ch.orellbuehler.acolyte.api.StorageGroupsEndpoints
import ch.orellbuehler.acolyte.api.model.LibraryFolder
import ch.orellbuehler.acolyte.api.model.StorageGroup
import ch.orellbuehler.acolyte.api.model.StorageGroupInput
import ch.orellbuehler.acolyte.api.model.StorageGroupList
import ch.orellbuehler.acolyte.api.model.StorageGroupsChange
import ch.orellbuehler.acolyte.api.model.StoragePlace
import ch.orellbuehler.acolyte.api.valueOrNull
import ch.orellbuehler.acolyte.feature.LoadStatus
import ch.orellbuehler.acolyte.feature.Phase
import ch.orellbuehler.acolyte.session.Account
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.roundToLong

enum class SettingsStorageStrategy(
    val wire: String,
) {
    MOST_FREE("most_free"),
    MOST_FREE_PERCENT("most_free_percent"),
    ROUND_ROBIN("round_robin"),
    MANUAL("manual"),
    ;

    companion object {
        fun of(wire: String): SettingsStorageStrategy = entries.firstOrNull { it.wire == wire } ?: MOST_FREE
    }
}

enum class SettingsStoragePlaceKind {
    FIRST,
    FOLDER,
    PICK,
    NONE,
}

data class SettingsStorageFolder(
    val id: Long,
    val kind: String,
    val label: String,
    val path: String,
)

data class SettingsStorageGroupRow(
    val id: Long,
    val name: String,
    val strategy: SettingsStorageStrategy,
    val minFreeSpace: Long,
    val enabled: Boolean,
    val folders: List<SettingsStorageFolder>,
    val position: Int,
    val canUp: Boolean,
    val canDown: Boolean,
)

data class SettingsStoragePlaceLine(
    val kind: String,
    val place: SettingsStoragePlaceKind,
    val folder: String,
    val group: String,
)

data class SettingsStorageEditorFolder(
    val id: Long,
    val kind: String,
    val label: String,
    val path: String,
    val otherGroup: String,
    val picked: Boolean,
) {
    val locked: Boolean get() = otherGroup.isNotEmpty()
}

data class SettingsStorageGroupEditor(
    val id: Long = 0,
    val name: String = "",
    val strategy: SettingsStorageStrategy = SettingsStorageStrategy.MOST_FREE,
    val minFreeGb: String = "0",
    val enabled: Boolean = true,
    val picked: List<Long> = emptyList(),
    val choices: List<SettingsStorageEditorFolder> = emptyList(),
    val saving: Boolean = false,
    val error: ApiError? = null,
) {
    val isNew: Boolean get() = id == 0L

    val nameValid: Boolean get() = name.trim().let { it.isNotEmpty() && it.length <= NAME_MAX }

    val minFreeValid: Boolean get() = minFreeBytes() != null

    val canSave: Boolean get() = !saving && nameValid && minFreeValid

    val order: List<SettingsStorageEditorFolder> get() = picked.mapNotNull { id -> choices.firstOrNull { it.id == id } }

    internal fun minFreeBytes(): Long? {
        val text = minFreeGb.trim().replace(',', '.')
        if (text.isEmpty()) return 0
        val gb = text.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 } ?: return null
        return (gb * GB).roundToLong()
    }
}

data class SettingsStorageGroupsState(
    val status: LoadStatus = LoadStatus(),
    val allowed: Boolean = true,
    val canEdit: Boolean = false,
    val on: Boolean = false,
    val groups: List<SettingsStorageGroupRow> = emptyList(),
    val places: List<SettingsStoragePlaceLine> = emptyList(),
    val editor: SettingsStorageGroupEditor? = null,
    val busy: Boolean = false,
    val error: ApiError? = null,
    val savedCount: Int = 0,
) {
    val loaded: Boolean get() = status.phase == Phase.READY

    val isEmpty: Boolean get() = loaded && groups.isEmpty()
}

private const val NAME_MAX = 100
private const val MIN_FREE_MAX = 8
private const val GB = 1024.0 * 1024.0 * 1024.0
private val KINDS = listOf("movie", "show", "music")

class SettingsStorageGroupsPresenter internal constructor(
    private val api: Api,
    private val account: () -> Account?,
) {
    private val mutableState = MutableStateFlow(SettingsStorageGroupsState())
    private val lock = Mutex()
    private var folders: List<LibraryFolder> = emptyList()
    private var groups: List<StorageGroup> = emptyList()

    val state: StateFlow<SettingsStorageGroupsState> = mutableState.asStateFlow()

    suspend fun load() {
        if (mutableState.value.status.phase != Phase.READY) refresh()
    }

    suspend fun refresh() {
        lock.withLock {
            val me = account()
            if (me == null || !me.can(Need.MANAGE_LIBRARY)) {
                mutableState.update { it.copy(status = LoadStatus.ready, allowed = false) }
                return
            }
            mutableState.update { it.copy(status = it.status.started(), allowed = true, canEdit = me.can(Need.SETTINGS)) }
            val (list, library) =
                coroutineScope {
                    val a = async { api.result(StorageGroupsEndpoints.list) }
                    val b = async { api.result(LibraryEndpoints.folders) }
                    a.await() to b.await()
                }
            if (library is ApiResult.Ok) folders = library.value.libraryFolders
            when (list) {
                is ApiResult.Ok -> {
                    apply(list.value, LoadStatus.ready)
                    loadPlaces()
                }
                is ApiResult.Failed -> mutableState.update { it.copy(status = it.status.failed(list.error)) }
            }
        }
    }

    suspend fun setOn(on: Boolean) = change(StorageGroupsChange(on = on))

    suspend fun move(
        id: Long,
        by: Int,
    ) {
        val ids = groups.map { it.id }
        val i = ids.indexOf(id)
        val j = i + by
        if (i < 0 || j < 0 || j >= ids.size) return
        change(
            StorageGroupsChange(
                order =
                    ids.toMutableList().also {
                        it[i] = ids[j]
                        it[j] = ids[i]
                    },
            ),
        )
    }

    suspend fun setEnabled(
        id: Long,
        enabled: Boolean,
    ) {
        if (!begin()) return
        try {
            when (val result = api.result(StorageGroupsEndpoints.edit, StorageGroupInput(enabled = enabled), "id" to id)) {
                is ApiResult.Ok -> reread()
                is ApiResult.Failed -> mutableState.update { it.copy(error = result.error) }
            }
        } finally {
            end()
        }
    }

    suspend fun remove(id: Long) {
        if (!begin()) return
        try {
            when (val result = api.result(StorageGroupsEndpoints.remove, "id" to id)) {
                is ApiResult.Ok -> reread()
                is ApiResult.Failed -> mutableState.update { it.copy(error = result.error) }
            }
        } finally {
            end()
        }
    }

    fun openNew() = openEditor(SettingsStorageGroupEditor())

    fun openEdit(id: Long) {
        val group = groups.firstOrNull { it.id == id } ?: return
        openEditor(
            SettingsStorageGroupEditor(
                id = group.id,
                name = group.name,
                strategy = SettingsStorageStrategy.of(group.strategy),
                minFreeGb = gbText(group.minFreeSpace),
                enabled = group.enabled,
                picked = group.libraryFolderIds,
            ),
        )
    }

    fun closeEditor() = mutableState.update { it.copy(editor = null) }

    fun setName(text: String) = editor { it.copy(name = text.take(NAME_MAX), error = null) }

    fun setStrategy(strategy: SettingsStorageStrategy) = editor { it.copy(strategy = strategy, error = null) }

    fun setMinFree(text: String) =
        editor { it.copy(minFreeGb = text.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(MIN_FREE_MAX), error = null) }

    fun setGroupEnabled(on: Boolean) = editor { it.copy(enabled = on, error = null) }

    fun toggleFolder(
        id: Long,
        on: Boolean,
    ) = editor { e ->
        val choice = e.choices.firstOrNull { it.id == id }
        when {
            choice == null || choice.locked -> e
            on && id !in e.picked -> e.copy(picked = e.picked + id, choices = e.withPicked(e.picked + id), error = null)
            !on -> e.copy(picked = e.picked - id, choices = e.withPicked(e.picked - id), error = null)
            else -> e
        }
    }

    fun moveFolder(
        id: Long,
        by: Int,
    ) = editor { e ->
        val i = e.picked.indexOf(id)
        val j = i + by
        if (i < 0 || j < 0 || j >= e.picked.size) {
            e
        } else {
            e.copy(
                picked =
                    e.picked.toMutableList().also {
                        it[i] = e.picked[j]
                        it[j] = id
                    },
            )
        }
    }

    suspend fun save() {
        val editor = mutableState.value.editor ?: return
        if (!editor.canSave || !mutableState.value.canEdit) return
        mutableState.update { it.copy(editor = editor.copy(saving = true, error = null)) }
        val body =
            StorageGroupInput(
                name = editor.name.trim(),
                strategy = editor.strategy.wire,
                minFreeSpace = editor.minFreeBytes(),
                enabled = editor.enabled,
                libraryFolderIds = editor.picked,
            )
        val result =
            if (editor.isNew) {
                api.result(StorageGroupsEndpoints.add, body)
            } else {
                api.result(StorageGroupsEndpoints.edit, body, "id" to editor.id)
            }
        when (result) {
            is ApiResult.Ok -> {
                mutableState.update { it.copy(editor = null, savedCount = it.savedCount + 1) }
                reread()
            }
            is ApiResult.Failed -> mutableState.update { it.copy(editor = it.editor?.copy(saving = false, error = result.error)) }
        }
    }

    fun dismissError() = mutableState.update { it.copy(error = null) }

    private suspend fun change(body: StorageGroupsChange) {
        if (!begin()) return
        try {
            when (val result = api.result(StorageGroupsEndpoints.change, body)) {
                is ApiResult.Ok -> {
                    apply(result.value, mutableState.value.status)
                    loadPlaces()
                }
                is ApiResult.Failed -> mutableState.update { it.copy(error = result.error) }
            }
        } finally {
            end()
        }
    }

    private suspend fun reread() {
        when (val result = api.result(StorageGroupsEndpoints.list)) {
            is ApiResult.Ok -> {
                apply(result.value, LoadStatus.ready)
                loadPlaces()
            }
            is ApiResult.Failed -> mutableState.update { it.copy(error = result.error) }
        }
    }

    private fun begin(): Boolean {
        val s = mutableState.value
        if (!s.canEdit || s.busy) return false
        mutableState.update { it.copy(busy = true, error = null) }
        return true
    }

    private fun end() = mutableState.update { it.copy(busy = false) }

    private fun editor(change: (SettingsStorageGroupEditor) -> SettingsStorageGroupEditor) =
        mutableState.update { s -> s.copy(editor = s.editor?.let(change)) }

    private fun openEditor(base: SettingsStorageGroupEditor) {
        if (!mutableState.value.canEdit) return
        val choices =
            folders
                .filter { !it.lookOnly }
                .map { folder ->
                    val other = groups.firstOrNull { it.id != base.id && folder.id in it.libraryFolderIds }
                    SettingsStorageEditorFolder(
                        folder.id,
                        folder.kind,
                        folder.shown,
                        folder.path,
                        other?.name.orEmpty(),
                        folder.id in base.picked,
                    )
                }
        val picked = base.picked.filter { id -> choices.any { c -> c.id == id } }
        mutableState.update { it.copy(editor = base.copy(choices = choices, picked = picked)) }
    }

    private fun SettingsStorageGroupEditor.withPicked(ids: List<Long>): List<SettingsStorageEditorFolder> =
        choices.map { it.copy(picked = it.id in ids) }

    private fun apply(
        list: StorageGroupList,
        status: LoadStatus,
    ) {
        groups = list.storageGroups
        val byId = folders.associateBy { it.id }
        val rows =
            groups.mapIndexed { index, group ->
                SettingsStorageGroupRow(
                    id = group.id,
                    name = group.name,
                    strategy = SettingsStorageStrategy.of(group.strategy),
                    minFreeSpace = group.minFreeSpace,
                    enabled = group.enabled,
                    folders = group.libraryFolderIds.map { id -> byId[id]?.let(::folderOf) ?: missing(id) },
                    position = index + 1,
                    canUp = index > 0,
                    canDown = index < groups.size - 1,
                )
            }
        mutableState.update { it.copy(status = status, on = list.on, groups = rows) }
    }

    private suspend fun loadPlaces() {
        if (!mutableState.value.on) {
            mutableState.update { it.copy(places = emptyList()) }
            return
        }
        val kinds = KINDS.filter { kind -> folders.any { it.kind == kind && !it.lookOnly } }
        val lines =
            coroutineScope {
                kinds
                    .map { kind ->
                        async { api.result(StorageGroupsEndpoints.place, "kind" to kind).valueOrNull()?.let { lineOf(kind, it) } }
                    }.awaitAll()
            }
        mutableState.update { it.copy(places = lines.filterNotNull()) }
    }

    private fun lineOf(
        kind: String,
        place: StoragePlace,
    ): SettingsStoragePlaceLine {
        val folder = place.libraryFolder
        val shown = folder?.let { it.label.ifBlank { it.path } }.orEmpty()
        val type =
            when {
                !place.grouped -> SettingsStoragePlaceKind.FIRST
                folder != null -> SettingsStoragePlaceKind.FOLDER
                place.choices.isNotEmpty() -> SettingsStoragePlaceKind.PICK
                else -> SettingsStoragePlaceKind.NONE
            }
        return SettingsStoragePlaceLine(kind, type, shown, place.group)
    }

    private fun folderOf(folder: LibraryFolder) = SettingsStorageFolder(folder.id, folder.kind, folder.shown, folder.path)

    private fun missing(id: Long) = SettingsStorageFolder(id, "", "#$id", "")

    private fun gbText(bytes: Long): String {
        val tenths = (bytes / GB * 10).roundToLong()
        return if (tenths % 10 == 0L) (tenths / 10).toString() else "${tenths / 10}.${tenths % 10}"
    }
}
