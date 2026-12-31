package ch.orellbuehler.acolyte.feature.library

import ch.orellbuehler.acolyte.api.Api
import ch.orellbuehler.acolyte.api.ApiError
import ch.orellbuehler.acolyte.api.ApiResult
import ch.orellbuehler.acolyte.api.LibraryEndpoints
import ch.orellbuehler.acolyte.api.model.DiskFix
import ch.orellbuehler.acolyte.api.model.DiskFixed
import ch.orellbuehler.acolyte.api.model.DiskReport
import ch.orellbuehler.acolyte.feature.LoadStatus
import ch.orellbuehler.acolyte.feature.Phase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class DiskRow(
    val fileId: Long,
    val title: String,
    val path: String,
)

data class DiskTitleRow(
    val id: Long,
    val name: String,
    val files: Int,
)

enum class DiskNoticeKind {
    MARKED_MISSING,
    MARKED_FOUND,
    LOOKING_AGAIN,
    REMOVED,
    FAILED,
}

data class DiskNotice(
    val seq: Int,
    val kind: DiskNoticeKind,
    val count: Int = 0,
    val skipped: Int = 0,
    val notRemoved: List<String> = emptyList(),
    val error: ApiError? = null,
)

data class DiskCheckState(
    val status: LoadStatus = LoadStatus(),
    val folderId: Long = 0,
    val name: String = "",
    val unreadable: Boolean = false,
    val empty: Boolean = false,
    val mostlyGone: Boolean = false,
    val checked: Int = 0,
    val unread: Int = 0,
    val gone: List<DiskRow> = emptyList(),
    val back: List<DiskRow> = emptyList(),
    val stillMissing: List<DiskRow> = emptyList(),
    val stillMissingTotal: Int = 0,
    val stillLeft: Int = 0,
    val stillMostlyGone: Boolean = false,
    val titles: List<DiskTitleRow> = emptyList(),
    val goneTotal: Int = 0,
    val backTotal: Int = 0,
    val titlesTotal: Int = 0,
    val noFiles: Int = 0,
    val picked: Set<Long> = emptySet(),
    val mountedConfirmed: Boolean = false,
    val busy: Boolean = false,
    val notice: DiskNotice? = null,
) {
    val loaded: Boolean get() = status.phase == Phase.READY

    val atRisk: Boolean get() = empty || mostlyGone

    val blocked: Boolean get() = atRisk && !mountedConfirmed

    val asksMounted: Boolean get() = atRisk || (stillMostlyGone && (stillMissing.isNotEmpty() || titles.isNotEmpty()))

    val stillBlocked: Boolean get() = (atRisk || stillMostlyGone) && !mountedConfirmed

    val isClean: Boolean
        get() =
            loaded && !unreadable && goneTotal == 0 && backTotal == 0 && titlesTotal == 0 && stillMissingTotal == 0 && stillLeft == 0

    val stillMissingMore: Int get() = maxOf(0, stillMissingTotal - stillMissing.size)

    val goneMore: Int get() = maxOf(0, goneTotal - gone.size)

    val backMore: Int get() = maxOf(0, backTotal - back.size)

    val titlesMore: Int get() = maxOf(0, titlesTotal - titles.size)
}

class LibraryDiskCheckPresenter internal constructor(
    private val api: Api,
    private val folderId: Long,
    name: String,
) {
    private val mutableState = MutableStateFlow(DiskCheckState(folderId = folderId, name = name))
    private val lock = Mutex()
    private var seq = 0

    val state: StateFlow<DiskCheckState> = mutableState.asStateFlow()

    suspend fun load() {
        if (mutableState.value.status.phase != Phase.READY) refresh()
    }

    suspend fun refresh() {
        lock.withLock { read() }
    }

    private suspend fun read() {
        mutableState.update { it.copy(status = it.status.started()) }
        when (val result = api.result(LibraryEndpoints.diskCheck, "id" to folderId)) {
            is ApiResult.Ok -> mutableState.update { apply(it, result.value) }
            is ApiResult.Failed -> mutableState.update { it.copy(status = it.status.failed(result.error)) }
        }
    }

    private fun apply(
        state: DiskCheckState,
        report: DiskReport,
    ): DiskCheckState =
        state.copy(
            status = LoadStatus.ready,
            unreadable = report.reason.isNotEmpty(),
            empty = report.empty,
            mostlyGone = report.mostlyGone,
            checked = report.checked,
            unread = report.unread,
            gone = report.gone.map { DiskRow(it.fileId, it.title, it.path) },
            back = report.back.map { DiskRow(it.fileId, it.title, it.path) },
            stillMissing = report.stillMissing.map { DiskRow(it.fileId, it.title, it.path) },
            stillMissingTotal = report.stillMissingTotal,
            stillLeft = report.stillLeft,
            stillMostlyGone = report.stillMostlyGone,
            titles = report.titles.map { DiskTitleRow(it.id, it.name, it.files) },
            goneTotal = report.goneTotal,
            backTotal = report.backTotal,
            titlesTotal = report.titlesTotal,
            noFiles = report.noFiles,
            picked = emptySet(),
        )

    fun toggleTitle(id: Long) {
        mutableState.update { it.copy(picked = if (id in it.picked) it.picked - id else it.picked + id) }
    }

    fun confirmMounted(confirmed: Boolean) {
        mutableState.update { it.copy(mountedConfirmed = confirmed) }
    }

    fun pickAllTitles() {
        mutableState.update { it.copy(picked = it.titles.map { t -> t.id }.toSet()) }
    }

    fun dismissNotice(seq: Int) {
        mutableState.update { if (it.notice?.seq == seq) it.copy(notice = null) else it }
    }

    suspend fun markMissing() {
        val now = mutableState.value
        if (now.gone.isEmpty() || now.blocked) return
        fix(DiskFix(missing = now.gone.map { it.fileId }, mounted = now.atRisk && now.mountedConfirmed)) {
            DiskNoticeKind.MARKED_MISSING to
                it.missing
        }
    }

    suspend fun markFound() {
        val now = mutableState.value
        if (now.back.isEmpty()) return
        fix(DiskFix(present = now.back.map { it.fileId })) { DiskNoticeKind.MARKED_FOUND to it.present }
    }

    suspend fun lookAgain() {
        val now = mutableState.value
        if (now.stillMissing.isEmpty() || now.stillBlocked) return
        fix(DiskFix(lookAgain = now.stillMissing.map { it.fileId }, mounted = now.asksMounted && now.mountedConfirmed)) {
            DiskNoticeKind.LOOKING_AGAIN to it.lookAgain
        }
    }

    suspend fun removePicked() {
        val now = mutableState.value
        if (now.picked.isEmpty() || now.stillBlocked) return
        val mounted = now.asksMounted && now.mountedConfirmed
        fix(DiskFix(remove = now.titles.map { it.id }.filter { it in now.picked }, mounted = mounted)) {
            DiskNoticeKind.REMOVED to it.removed
        }
    }

    private suspend fun fix(
        body: DiskFix,
        kind: (DiskFixed) -> Pair<DiskNoticeKind, Int>,
    ) {
        lock.withLock {
            mutableState.update { it.copy(busy = true) }
            val notice =
                when (val result = api.result(LibraryEndpoints.diskFix, body, "id" to folderId)) {
                    is ApiResult.Ok -> {
                        val (noticeKind, count) = kind(result.value)
                        DiskNotice(++seq, noticeKind, count, result.value.skipped, result.value.notRemoved.filter { it.isNotEmpty() })
                    }
                    is ApiResult.Failed -> DiskNotice(++seq, DiskNoticeKind.FAILED, error = result.error)
                }
            read()
            mutableState.update { it.copy(busy = false, notice = notice) }
        }
    }
}
