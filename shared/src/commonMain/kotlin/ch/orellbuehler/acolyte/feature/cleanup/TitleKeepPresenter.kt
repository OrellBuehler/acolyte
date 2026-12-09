package ch.orellbuehler.acolyte.feature.cleanup

import ch.orellbuehler.acolyte.api.Api
import ch.orellbuehler.acolyte.api.ApiError
import ch.orellbuehler.acolyte.api.ApiResult
import ch.orellbuehler.acolyte.api.CleanupEndpoints
import ch.orellbuehler.acolyte.api.Need
import ch.orellbuehler.acolyte.api.model.TitleKeepSet
import ch.orellbuehler.acolyte.session.Account
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class TitleKeepState(
    val loaded: Boolean = false,
    val keep: Boolean = false,
    val leavesAt: String = "",
    val daysLeft: Int = 0,
    val canKeep: Boolean = false,
    val busy: Boolean = false,
    val notice: CleanupNotice? = null,
) {
    val leaving: Boolean get() = leavesAt.isNotEmpty()

    val visible: Boolean get() = loaded && (leaving || canKeep)
}

class TitleKeepPresenter internal constructor(
    private val api: Api,
    private val account: () -> Account?,
    private val titleId: Long,
) {
    private val mutableState = MutableStateFlow(TitleKeepState())
    private val lock = Mutex()
    private var sequence = 0

    val state: StateFlow<TitleKeepState> = mutableState.asStateFlow()

    suspend fun load() {
        if (!mutableState.value.loaded) refresh()
    }

    suspend fun refresh() {
        lock.withLock {
            val canKeep = account()?.can(Need.USERS) == true
            when (val result = api.result(CleanupEndpoints.keep, "id" to titleId)) {
                is ApiResult.Ok -> {
                    val at = result.value.leavesAt.orEmpty()
                    mutableState.update {
                        it.copy(
                            loaded = true,
                            keep = result.value.keep,
                            leavesAt = at,
                            daysLeft = CleanupLogic.daysUntil(at),
                            canKeep = canKeep,
                        )
                    }
                }
                is ApiResult.Failed -> mutableState.update { it.copy(loaded = false) }
            }
        }
    }

    suspend fun setKeep(on: Boolean) {
        val s = mutableState.value
        if (!s.canKeep || s.busy || on == s.keep) return
        mutableState.update { it.copy(busy = true) }
        when (val result = api.result(CleanupEndpoints.setKeep, TitleKeepSet(on), "id" to titleId)) {
            is ApiResult.Ok ->
                mutableState.update {
                    val at = if (on) "" else it.leavesAt
                    it.copy(
                        busy = false,
                        keep = on,
                        leavesAt = at,
                        daysLeft = CleanupLogic.daysUntil(at),
                        notice = notice(if (on) CleanupNoticeKind.KEPT else CleanupNoticeKind.UNKEPT),
                    )
                }
            is ApiResult.Failed ->
                mutableState.update { it.copy(busy = false, notice = notice(CleanupNoticeKind.FAILED, result.error)) }
        }
    }

    fun dismissNotice(seq: Int) {
        mutableState.update { if (it.notice?.seq == seq) it.copy(notice = null) else it }
    }

    private fun notice(
        kind: CleanupNoticeKind,
        error: ApiError? = null,
    ): CleanupNotice = CleanupNotice(++sequence, kind, error = error)
}
