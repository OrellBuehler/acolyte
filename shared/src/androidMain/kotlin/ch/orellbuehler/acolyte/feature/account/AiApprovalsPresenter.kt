package ch.orellbuehler.acolyte.feature.account

import ch.orellbuehler.acolyte.api.AiApprovalsEndpoints
import ch.orellbuehler.acolyte.api.Api
import ch.orellbuehler.acolyte.api.ApiError
import ch.orellbuehler.acolyte.api.ApiResult
import ch.orellbuehler.acolyte.api.model.AiApproval
import ch.orellbuehler.acolyte.api.model.AiApprovalDecision
import ch.orellbuehler.acolyte.feature.LoadStatus
import ch.orellbuehler.acolyte.feature.Phase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class AiApprovalKind { PLUGIN_TOOL, ASK_SHOW, ASK_MOVIE }

enum class AiVerdict { WAITING, APPROVED, DENIED }

data class AiApprovalRow(
    val approval: AiApproval,
    val verdict: AiVerdict = AiVerdict.WAITING,
) {
    val token: String get() = approval.token

    val kind: AiApprovalKind
        get() =
            when {
                approval.pluginTool.isNotEmpty() -> AiApprovalKind.PLUGIN_TOOL
                approval.kind == "show" -> AiApprovalKind.ASK_SHOW
                else -> AiApprovalKind.ASK_MOVIE
            }

    val subject: String
        get() =
            when {
                approval.pluginTool.isNotEmpty() -> approval.pluginTool
                approval.name.isEmpty() -> "TMDB ${approval.tmdbId}".trim()
                approval.year > 0 -> "${approval.name} (${approval.year})"
                else -> approval.name
            }

    val client: String get() = approval.client

    val minutes: Int get() = maxOf(1, (approval.expiresInS + SECONDS - 1) / SECONDS)

    val shownArgs: String? get() = approval.args.takeIf { approval.pluginTool.isNotEmpty() && it.isNotEmpty() && it != "{}" }

    val approved: Boolean get() = verdict == AiVerdict.APPROVED || (verdict == AiVerdict.WAITING && approval.approved)

    val denied: Boolean get() = verdict == AiVerdict.DENIED

    val waiting: Boolean get() = !approved && !denied

    private companion object {
        const val SECONDS = 60
    }
}

data class AiApprovalsState(
    val status: LoadStatus = LoadStatus(),
    val enabled: Boolean = true,
    val rows: List<AiApprovalRow> = emptyList(),
    val busyToken: String? = null,
    val actionError: ApiError? = null,
) {
    val canDecide: Boolean get() = enabled && busyToken == null

    val isEmpty: Boolean get() = status.phase == Phase.READY && rows.isEmpty()
}

class AiApprovalsPresenter internal constructor(
    private val api: Api,
) {
    private val mutableState = MutableStateFlow(AiApprovalsState())
    private val lock = Mutex()

    val state: StateFlow<AiApprovalsState> = mutableState.asStateFlow()

    suspend fun load() {
        if (mutableState.value.status.phase != Phase.READY) refresh()
    }

    suspend fun refresh() {
        lock.withLock {
            mutableState.update { it.copy(status = it.status.started()) }
            when (val result = api.result(AiApprovalsEndpoints.list)) {
                is ApiResult.Ok ->
                    mutableState.update {
                        it.copy(
                            status = LoadStatus.ready,
                            enabled = result.value.enabled,
                            rows = result.value.approvals.map { approval -> AiApprovalRow(approval) },
                        )
                    }
                is ApiResult.Failed -> mutableState.update { it.copy(status = it.status.failed(result.error)) }
            }
        }
    }

    fun consume() {
        mutableState.update { it.copy(actionError = null) }
    }

    suspend fun decide(
        token: String,
        allow: Boolean,
    ) {
        val current = mutableState.value
        if (!current.canDecide || current.rows.none { it.token == token && it.waiting }) return
        mutableState.update { it.copy(busyToken = token, actionError = null) }
        when (val result = api.result(AiApprovalsEndpoints.decide, AiApprovalDecision(allow), "token" to token)) {
            is ApiResult.Ok ->
                mutableState.update { state ->
                    val verdict = if (allow) AiVerdict.APPROVED else AiVerdict.DENIED
                    state.copy(busyToken = null, rows = state.rows.map { if (it.token == token) it.copy(verdict = verdict) else it })
                }
            is ApiResult.Failed -> {
                mutableState.update { it.copy(busyToken = null, actionError = result.error) }
                refresh()
            }
        }
    }
}
