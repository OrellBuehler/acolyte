package ch.orellbuehler.acolyte.feature.cleanup

import ch.orellbuehler.acolyte.api.Api
import ch.orellbuehler.acolyte.api.ApiError
import ch.orellbuehler.acolyte.api.ApiErrorCode
import ch.orellbuehler.acolyte.api.ApiResult
import ch.orellbuehler.acolyte.api.CleanupEndpoints
import ch.orellbuehler.acolyte.api.LibraryEndpoints
import ch.orellbuehler.acolyte.api.TitleSupportEndpoints
import ch.orellbuehler.acolyte.api.model.CleanupMatch
import ch.orellbuehler.acolyte.api.model.CleanupPreview
import ch.orellbuehler.acolyte.api.model.CleanupRule
import ch.orellbuehler.acolyte.api.model.CleanupRulePerson
import ch.orellbuehler.acolyte.api.model.TitleKeepSet
import ch.orellbuehler.acolyte.api.valueOrNull
import ch.orellbuehler.acolyte.feature.LoadStatus
import ch.orellbuehler.acolyte.feature.Phase
import ch.orellbuehler.acolyte.feature.library.LibraryLogic
import ch.orellbuehler.acolyte.feature.settings.SettingsCatalog
import ch.orellbuehler.acolyte.feature.settings.SettingsPage
import ch.orellbuehler.acolyte.session.Account
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class CleanupNoticeKind {
    SAVED,
    TURNED_ON,
    TURNED_OFF,
    REMOVED,
    KEPT,
    UNKEPT,
    NEEDS_PREVIEW,
    FAILED,
}

data class CleanupNotice(
    val seq: Int,
    val kind: CleanupNoticeKind,
    val name: String = "",
    val error: ApiError? = null,
)

data class CleanupRuleRow(
    val id: Long,
    val name: String,
    val kind: String,
    val state: CleanupRuleState,
    val line: List<CleanupLinePart>,
    val canTurnOn: Boolean,
    val busy: Boolean,
)

data class CleanupChoice(
    val id: Long,
    val label: String,
)

data class CleanupPersonRow(
    val key: String,
    val name: String,
    val server: String,
)

data class CleanupEditor(
    val id: Long = 0,
    val draft: CleanupDraft = CleanupDraft(),
    val saving: Boolean = false,
    val error: ApiError? = null,
) {
    val isNew: Boolean get() = id == 0L

    val canSave: Boolean get() = draft.ready && !saving
}

data class CleanupPreviewState(
    val name: String = "",
    val loading: Boolean = true,
    val error: ApiError? = null,
    val matches: List<CleanupMatch> = emptyList(),
    val skipped: List<CleanupMatch> = emptyList(),
    val bytes: Long = 0,
    val folderTitles: Int = 0,
    val tooWide: Boolean = false,
    val unread: Boolean = false,
) {
    val isEmpty: Boolean get() = !loading && error == null && matches.isEmpty() && skipped.isEmpty()
}

data class CleanupRulesState(
    val status: LoadStatus = LoadStatus(),
    val allowed: Boolean = true,
    val rows: List<CleanupRuleRow> = emptyList(),
    val watchHistory: Boolean = false,
    val people: List<CleanupPersonRow> = emptyList(),
    val users: List<CleanupChoice> = emptyList(),
    val folders: List<CleanupFolderChoice> = emptyList(),
    val editor: CleanupEditor? = null,
    val preview: CleanupPreviewState? = null,
    val notice: CleanupNotice? = null,
) {
    val isEmpty: Boolean get() = status.phase == Phase.READY && rows.isEmpty()

    val editorFolders: List<CleanupFolderChoice> get() = folders.filter { it.kind == editor?.draft?.kind }
}

data class CleanupFolderChoice(
    val id: Long,
    val kind: String,
    val label: String,
)

class CleanupRulesPresenter internal constructor(
    private val api: Api,
    private val account: () -> Account?,
) {
    private val mutableState = MutableStateFlow(CleanupRulesState())
    private val lock = Mutex()
    private var rules: List<CleanupRule> = emptyList()
    private var busy: Set<Long> = emptySet()
    private var sequence = 0
    private var previewSequence = 0
    private var editorSequence = 0

    val state: StateFlow<CleanupRulesState> = mutableState.asStateFlow()

    suspend fun load() {
        if (mutableState.value.status.phase != Phase.READY) refresh()
    }

    suspend fun refresh() {
        lock.withLock {
            val me = account()
            if (me == null || !SettingsCatalog.mayOpen(me, SettingsPage.CLEANUP_RULES)) {
                mutableState.update { it.copy(status = LoadStatus.ready, allowed = false) }
                return
            }
            mutableState.update { it.copy(status = it.status.started()) }
            coroutineScope {
                val list = async { api.result(CleanupEndpoints.rules) }
                val users = async { api.result(TitleSupportEndpoints.users).valueOrNull() }
                val folders = async { api.result(LibraryEndpoints.folders).valueOrNull() }
                val answer = list.await()
                val people = users.await()
                val places = folders.await()
                when (answer) {
                    is ApiResult.Ok -> {
                        rules = answer.value.rules
                        mutableState.update { s ->
                            s.copy(
                                status = LoadStatus.ready,
                                allowed = true,
                                watchHistory = answer.value.watchHistory,
                                people = answer.value.people.map { it.row() },
                                users = people?.users?.map { CleanupChoice(it.id, it.name) } ?: s.users,
                                folders =
                                    places?.libraryFolders?.map { CleanupFolderChoice(it.id, it.kind, it.shown) } ?: s.folders,
                            )
                        }
                        rebuild()
                    }
                    is ApiResult.Failed -> mutableState.update { it.copy(status = it.status.failed(answer.error)) }
                }
            }
        }
    }

    private fun CleanupRulePerson.row() = CleanupPersonRow(key, name, server)

    private fun rebuild() {
        val now = LibraryLogic.now()
        val rows =
            rules.map {
                CleanupRuleRow(
                    id = it.id,
                    name = it.name,
                    kind = it.kind,
                    state = CleanupRuleState.of(it.state),
                    line = CleanupLogic.line(it),
                    canTurnOn = CleanupLogic.mayTurnOn(it, now),
                    busy = it.id in busy,
                )
            }
        mutableState.update { it.copy(rows = rows) }
    }

    fun openNew() {
        editorSequence++
        val kind = "movie"
        mutableState.update {
            it.copy(editor = CleanupEditor(draft = CleanupDraft(kind = kind, finished = it.watchHistory)))
        }
    }

    fun openEdit(id: Long) {
        val rule = rules.firstOrNull { it.id == id } ?: return
        editorSequence++
        mutableState.update { it.copy(editor = CleanupEditor(id = rule.id, draft = CleanupLogic.draftOf(rule))) }
    }

    fun closeEditor() {
        editorSequence++
        mutableState.update { it.copy(editor = null) }
    }

    private fun edit(change: (CleanupDraft) -> CleanupDraft) =
        mutableState.update { s -> s.editor?.let { e -> s.copy(editor = e.copy(draft = change(e.draft), error = null)) } ?: s }

    fun setName(name: String) = edit { it.copy(name = name.take(MAX_NAME)) }

    fun setKind(kind: String) = edit { if (kind == "movie" || kind == "show") it.copy(kind = kind, folder = 0) else it }

    fun setFolder(id: Long) = edit { it.copy(folder = id) }

    fun setFinished(on: Boolean) = edit { it.copy(finished = on && mutableState.value.watchHistory) }

    fun setFinishedDays(text: String) = edit { it.copy(finishedDays = CleanupLogic.days(text)) }

    fun togglePerson(key: String) = edit { it.copy(people = if (key in it.people) it.people - key else it.people + key) }

    fun setLastWatched(text: String) = edit { it.copy(lastWatched = CleanupLogic.days(text)) }

    fun setAddedUnwatched(text: String) = edit { it.copy(addedUnwatched = CleanupLogic.days(text)) }

    fun toggleAsker(id: Long) = edit { it.copy(askedBy = if (id in it.askedBy) it.askedBy - id else it.askedBy + id) }

    fun setCollection(name: String) = edit { it.copy(collection = name.take(MAX_NAME)) }

    fun setGrace(text: String) = edit { it.copy(grace = CleanupLogic.graceDays(text)) }

    fun setNeverAdd(on: Boolean) = edit { it.copy(neverAdd = on) }

    fun setPlexLabel(on: Boolean) = edit { it.copy(plexLabel = on) }

    suspend fun save() {
        val editor = mutableState.value.editor ?: return
        if (!editor.canSave) return
        val mine = editorSequence
        mutableState.update { s -> s.copy(editor = s.editor?.copy(saving = true, error = null)) }
        val body = editor.draft.body()
        val result =
            if (editor.isNew) {
                api.result(CleanupEndpoints.add, body)
            } else {
                api.result(CleanupEndpoints.change, body, "id" to editor.id)
            }
        when (result) {
            is ApiResult.Ok -> {
                val shown = if (mine == editorSequence) null else mutableState.value.editor
                mutableState.update { it.copy(editor = shown, notice = notice(CleanupNoticeKind.SAVED, result.value.name)) }
                refresh()
            }
            is ApiResult.Failed ->
                if (mine == editorSequence) {
                    mutableState.update { s -> s.copy(editor = s.editor?.copy(saving = false, error = result.error)) }
                } else {
                    mutableState.update { it.copy(notice = notice(CleanupNoticeKind.FAILED, body.name, result.error)) }
                }
        }
    }

    suspend fun turnOn(id: Long) = setState(id, CleanupRuleState.ON)

    suspend fun turnOff(id: Long) = setState(id, CleanupRuleState.OFF)

    private suspend fun setState(
        id: Long,
        next: CleanupRuleState,
    ) {
        val rule = rules.firstOrNull { it.id == id } ?: return
        if (id in busy) return
        busy = busy + id
        rebuild()
        val body = CleanupLogic.draftOf(rule).body(next)
        when (val result = api.result(CleanupEndpoints.change, body, "id" to id)) {
            is ApiResult.Ok -> {
                val kind = if (next == CleanupRuleState.ON) CleanupNoticeKind.TURNED_ON else CleanupNoticeKind.TURNED_OFF
                mutableState.update { it.copy(notice = notice(kind, rule.name)) }
            }
            is ApiResult.Failed -> {
                val kind = if (result.error.code == ApiErrorCode.CONFLICT) CleanupNoticeKind.NEEDS_PREVIEW else CleanupNoticeKind.FAILED
                mutableState.update { it.copy(notice = notice(kind, rule.name, result.error)) }
            }
        }
        busy = busy - id
        refresh()
    }

    suspend fun remove(id: Long) {
        val rule = rules.firstOrNull { it.id == id } ?: return
        if (id in busy) return
        busy = busy + id
        rebuild()
        when (val result = api.result(CleanupEndpoints.remove, "id" to id)) {
            is ApiResult.Ok -> mutableState.update { it.copy(notice = notice(CleanupNoticeKind.REMOVED, rule.name)) }
            is ApiResult.Failed -> mutableState.update { it.copy(notice = notice(CleanupNoticeKind.FAILED, rule.name, result.error)) }
        }
        busy = busy - id
        refresh()
    }

    suspend fun previewRule(id: Long) {
        val rule = rules.firstOrNull { it.id == id } ?: return
        val mine = ++previewSequence
        mutableState.update { it.copy(preview = CleanupPreviewState(name = rule.name)) }
        val result = api.result(CleanupEndpoints.preview, "id" to id)
        if (mine == previewSequence) showPreview(rule.name, result)
        if (result is ApiResult.Ok) refresh()
    }

    suspend fun previewDraft() {
        val editor = mutableState.value.editor ?: return
        if (!editor.draft.ready) return
        val mine = ++previewSequence
        mutableState.update { it.copy(preview = CleanupPreviewState(name = editor.draft.name.trim())) }
        val result = api.result(CleanupEndpoints.previewNew, editor.draft.body(CleanupRuleState.PREVIEW))
        if (mine != previewSequence) return
        showPreview(editor.draft.name.trim(), result)
    }

    private fun showPreview(
        name: String,
        result: ApiResult<CleanupPreview>,
    ) {
        mutableState.update {
            when (result) {
                is ApiResult.Ok ->
                    it.copy(
                        preview =
                            CleanupPreviewState(
                                name = name,
                                loading = false,
                                matches = result.value.matches,
                                skipped = result.value.skipped,
                                bytes = result.value.bytes,
                                folderTitles = result.value.folderTitles,
                                tooWide = result.value.tooWide,
                                unread = result.value.unread,
                            ),
                    )
                is ApiResult.Failed -> it.copy(preview = CleanupPreviewState(name = name, loading = false, error = result.error))
            }
        }
    }

    fun closePreview() {
        previewSequence++
        mutableState.update { it.copy(preview = null) }
    }

    suspend fun keep(titleId: Long) {
        val preview = mutableState.value.preview ?: return
        val match = preview.matches.firstOrNull { it.titleId == titleId } ?: return
        when (val result = api.result(CleanupEndpoints.setKeep, TitleKeepSet(true), "id" to titleId)) {
            is ApiResult.Ok ->
                mutableState.update { s ->
                    s.preview?.let { p ->
                        s.copy(
                            preview =
                                p.copy(
                                    matches = p.matches.filter { it.titleId != titleId },
                                    bytes = (p.bytes - match.bytes).coerceAtLeast(0),
                                ),
                            notice = notice(CleanupNoticeKind.KEPT, match.name),
                        )
                    } ?: s
                }
            is ApiResult.Failed -> mutableState.update { it.copy(notice = notice(CleanupNoticeKind.FAILED, match.name, result.error)) }
        }
    }

    fun dismissNotice(seq: Int) {
        mutableState.update { if (it.notice?.seq == seq) it.copy(notice = null) else it }
    }

    private fun notice(
        kind: CleanupNoticeKind,
        name: String = "",
        error: ApiError? = null,
    ): CleanupNotice = CleanupNotice(++sequence, kind, name, error)

    private companion object {
        const val MAX_NAME = 100
    }
}
