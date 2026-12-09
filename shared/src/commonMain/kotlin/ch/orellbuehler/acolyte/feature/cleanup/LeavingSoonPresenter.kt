package ch.orellbuehler.acolyte.feature.cleanup

import ch.orellbuehler.acolyte.api.Api
import ch.orellbuehler.acolyte.api.ApiError
import ch.orellbuehler.acolyte.api.ApiResult
import ch.orellbuehler.acolyte.api.CleanupEndpoints
import ch.orellbuehler.acolyte.api.Need
import ch.orellbuehler.acolyte.api.model.LeavingTitle
import ch.orellbuehler.acolyte.api.model.TitleKeepSet
import ch.orellbuehler.acolyte.feature.LoadStatus
import ch.orellbuehler.acolyte.feature.Phase
import ch.orellbuehler.acolyte.feature.library.LibraryLogic
import ch.orellbuehler.acolyte.feature.library.TitleArt
import ch.orellbuehler.acolyte.session.Account
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class LeavingRow(
    val title: LeavingTitle,
    val poster: String?,
    val daysLeft: Int,
    val busy: Boolean,
)

data class LeavingSoonState(
    val status: LoadStatus = LoadStatus(),
    val rows: List<LeavingRow> = emptyList(),
    val canKeep: Boolean = false,
    val notice: CleanupNotice? = null,
) {
    val isEmpty: Boolean get() = status.phase == Phase.READY && rows.isEmpty()
}

class LeavingSoonPresenter internal constructor(
    private val api: Api,
    private val account: () -> Account?,
) {
    private val mutableState = MutableStateFlow(LeavingSoonState())
    private val lock = Mutex()
    private var titles: List<LeavingTitle> = emptyList()
    private var art: Map<Long, String>? = null
    private var busy: Set<Long> = emptySet()
    private var sequence = 0

    val state: StateFlow<LeavingSoonState> = mutableState.asStateFlow()

    suspend fun load() {
        if (mutableState.value.status.phase != Phase.READY) refresh()
    }

    suspend fun refresh() {
        lock.withLock {
            mutableState.update { it.copy(status = it.status.started(), canKeep = account()?.can(Need.USERS) == true) }
            when (val result = api.result(CleanupEndpoints.leavingSoon)) {
                is ApiResult.Ok -> {
                    titles = result.value.titles
                    if (art == null && titles.isNotEmpty()) art = TitleArt.load(api)
                    mutableState.update { it.copy(status = LoadStatus.ready) }
                    rebuild()
                }
                is ApiResult.Failed -> mutableState.update { it.copy(status = it.status.failed(result.error)) }
            }
        }
    }

    private fun rebuild() {
        val now = LibraryLogic.now()
        val rows = titles.map { LeavingRow(it, art?.get(it.id), CleanupLogic.daysUntil(it.leavesAt, now), it.id in busy) }
        mutableState.update { it.copy(rows = rows) }
    }

    suspend fun keep(id: Long) {
        val title = titles.firstOrNull { it.id == id } ?: return
        if (id in busy) return
        busy = busy + id
        rebuild()
        when (val result = api.result(CleanupEndpoints.setKeep, TitleKeepSet(true), "id" to id)) {
            is ApiResult.Ok -> {
                titles = titles.filter { it.id != id }
                mutableState.update { it.copy(notice = notice(CleanupNoticeKind.KEPT, title.name)) }
            }
            is ApiResult.Failed -> mutableState.update { it.copy(notice = notice(CleanupNoticeKind.FAILED, title.name, result.error)) }
        }
        busy = busy - id
        rebuild()
    }

    fun dismissNotice(seq: Int) {
        mutableState.update { if (it.notice?.seq == seq) it.copy(notice = null) else it }
    }

    private fun notice(
        kind: CleanupNoticeKind,
        name: String,
        error: ApiError? = null,
    ): CleanupNotice = CleanupNotice(++sequence, kind, name, error)
}
