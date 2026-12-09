package ch.orellbuehler.acolyte.feature.settings.storage

import ch.orellbuehler.acolyte.api.Api
import ch.orellbuehler.acolyte.api.ApiError
import ch.orellbuehler.acolyte.api.ApiResult
import ch.orellbuehler.acolyte.api.Need
import ch.orellbuehler.acolyte.api.StorageEndpoints
import ch.orellbuehler.acolyte.api.model.StorageClearBody
import ch.orellbuehler.acolyte.api.model.StorageLimitsChange
import ch.orellbuehler.acolyte.api.model.StoragePart
import ch.orellbuehler.acolyte.api.model.StorageReport
import ch.orellbuehler.acolyte.feature.LoadStatus
import ch.orellbuehler.acolyte.feature.Phase
import ch.orellbuehler.acolyte.session.Account
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.round

enum class SettingsStoragePart {
    METADATA,
    EXPLORE,
    ARTWORK,
    HISTORY,
    BACKUPS,
    LIBRARY,
    OTHER,
}

enum class SettingsStorageLimit {
    METADATA_MB,
    ARTWORK_GB,
    HISTORY_ROUTINE_DAYS,
}

enum class SettingsStorageNoticeKind {
    LIMIT_SAVED,
    LIMIT_FAILED,
    CLEARED,
    CLEAR_FAILED,
    SHRUNK,
    SHRINK_FAILED,
    NO_ROOM,
}

data class SettingsStorageNotice(
    val id: Int,
    val kind: SettingsStorageNoticeKind,
    val count: Long = 0,
    val error: ApiError? = null,
)

data class SettingsStoragePartRow(
    val part: SettingsStoragePart,
    val wire: String,
    val bytes: Long,
    val items: Long,
    val share: Double,
    val clearable: Boolean,
    val limit: SettingsStorageLimit?,
    val limitValue: Int,
    val limitChoices: List<Int>,
    val rangeDays: Int,
) {
    val percent: String
        get() {
            if (share <= 0) return "0"
            val whole = round(share * PERCENT).toInt()
            return if (whole < 1) "<1" else whole.toString()
        }

    val canClear: Boolean get() = clearable && items > 0
}

data class SettingsStorageSlice(
    val part: SettingsStoragePart,
    val bytes: Long,
    val start: Double,
    val share: Double,
)

data class SettingsStorageState(
    val status: LoadStatus = LoadStatus(),
    val allowed: Boolean = true,
    val total: Long = 0,
    val diskFree: Long = -1,
    val reclaimable: Long = 0,
    val parts: List<SettingsStoragePartRow> = emptyList(),
    val slices: List<SettingsStorageSlice> = emptyList(),
    val busy: String = "",
    val notice: SettingsStorageNotice? = null,
) {
    val loaded: Boolean get() = status.phase == Phase.READY

    val canShrink: Boolean get() = busy.isEmpty() && reclaimable >= SHRINK_MIN_BYTES

    val busyNow: Boolean get() = busy.isNotEmpty()

    fun isBusy(part: SettingsStoragePart): Boolean = busy == part.name

    val shrinking: Boolean get() = busy == COMPACT
}

internal const val PERCENT = 100.0
internal const val SHRINK_MIN_BYTES = 1L shl 20
private const val COMPACT = "compact"
private const val LIMITS = "limits"
private const val HTTP_NO_ROOM = 507

val SETTINGS_STORAGE_RANGES: List<Int> = listOf(1, 3, 7, 30, 0)

private val KEEP_CHOICES: List<Int> = listOf(0, 7, 14, 30, 90, 180, 365)

class SettingsStoragePresenter internal constructor(
    private val api: Api,
    private val account: () -> Account?,
) {
    private val mutableState = MutableStateFlow(SettingsStorageState())
    private val lock = Mutex()
    private var report: StorageReport? = null
    private var ranges: Map<String, Int> = emptyMap()
    private var noticeId = 0

    val state: StateFlow<SettingsStorageState> = mutableState.asStateFlow()

    suspend fun load() {
        if (mutableState.value.status.phase != Phase.READY) refresh()
    }

    suspend fun refresh() {
        lock.withLock {
            val me = account()
            if (me == null || !me.can(Need.OWNER)) {
                mutableState.update { it.copy(status = LoadStatus.ready, allowed = false) }
                return
            }
            mutableState.update { it.copy(status = it.status.started(), allowed = true) }
            when (val result = api.result(StorageEndpoints.report)) {
                is ApiResult.Ok -> show(result.value, LoadStatus.ready)
                is ApiResult.Failed -> mutableState.update { it.copy(status = it.status.failed(result.error)) }
            }
        }
    }

    fun setRange(
        part: SettingsStoragePart,
        days: Int,
    ) {
        if (days !in SETTINGS_STORAGE_RANGES) return
        ranges = ranges + (wireOf(part) to days)
        report?.let { show(it, mutableState.value.status) }
    }

    suspend fun setLimit(
        limit: SettingsStorageLimit,
        value: Int,
    ) {
        val body =
            when (limit) {
                SettingsStorageLimit.METADATA_MB -> StorageLimitsChange(metadataMb = value)
                SettingsStorageLimit.ARTWORK_GB -> StorageLimitsChange(artworkGb = value)
                SettingsStorageLimit.HISTORY_ROUTINE_DAYS -> StorageLimitsChange(historyRoutineDays = value)
            }
        act(LIMITS) {
            when (val result = api.result(StorageEndpoints.setLimits, body)) {
                is ApiResult.Ok -> {
                    show(result.value, mutableState.value.status)
                    notice(SettingsStorageNoticeKind.LIMIT_SAVED)
                }
                is ApiResult.Failed -> {
                    notice(SettingsStorageNoticeKind.LIMIT_FAILED, error = result.error)
                    reread()
                }
            }
        }
    }

    suspend fun clear(part: SettingsStoragePart) {
        val row = mutableState.value.parts.firstOrNull { it.part == part } ?: return
        if (!row.canClear) return
        act(part.name) {
            when (val result = api.result(StorageEndpoints.clear, StorageClearBody(row.wire, row.rangeDays))) {
                is ApiResult.Ok -> {
                    reread()
                    notice(SettingsStorageNoticeKind.CLEARED, result.value.cleared)
                }
                is ApiResult.Failed -> notice(SettingsStorageNoticeKind.CLEAR_FAILED, error = result.error)
            }
        }
    }

    suspend fun shrink() {
        if (!mutableState.value.canShrink) return
        act(COMPACT) {
            when (val result = api.result(StorageEndpoints.compact)) {
                is ApiResult.Ok -> {
                    reread()
                    notice(SettingsStorageNoticeKind.SHRUNK)
                }
                is ApiResult.Failed -> {
                    val noRoom = result.error.status == HTTP_NO_ROOM
                    notice(if (noRoom) SettingsStorageNoticeKind.NO_ROOM else SettingsStorageNoticeKind.SHRINK_FAILED, error = result.error)
                }
            }
        }
    }

    fun dismissNotice() = mutableState.update { it.copy(notice = null) }

    private suspend fun act(
        key: String,
        block: suspend () -> Unit,
    ) {
        if (account()?.can(Need.OWNER) != true || mutableState.value.busyNow) return
        mutableState.update { it.copy(busy = key) }
        try {
            block()
        } finally {
            mutableState.update { it.copy(busy = "") }
        }
    }

    private suspend fun reread() {
        val result = api.result(StorageEndpoints.report)
        if (result is ApiResult.Ok) show(result.value, LoadStatus.ready)
    }

    private fun notice(
        kind: SettingsStorageNoticeKind,
        count: Long = 0,
        error: ApiError? = null,
    ) = mutableState.update { it.copy(notice = SettingsStorageNotice(++noticeId, kind, count, error)) }

    private fun show(
        value: StorageReport,
        status: LoadStatus,
    ) {
        report = value
        val used = value.parts.filter { it.bytes > 0 }.sortedByDescending { it.bytes }
        val sum = used.sumOf { it.bytes }
        var at = 0.0
        val slices =
            used.map { part ->
                val share = if (sum > 0) part.bytes.toDouble() / sum else 0.0
                SettingsStorageSlice(partOf(part.id), part.bytes, at, share).also { at += share }
            }
        mutableState.update {
            it.copy(
                status = status,
                total = value.total,
                diskFree = value.diskFree,
                reclaimable = value.reclaimable,
                parts = value.parts.map { part -> row(value, part) },
                slices = slices,
            )
        }
    }

    private fun row(
        value: StorageReport,
        part: StoragePart,
    ): SettingsStoragePartRow {
        val kind = partOf(part.id)
        val limit =
            when (kind) {
                SettingsStoragePart.METADATA -> SettingsStorageLimit.METADATA_MB
                SettingsStoragePart.ARTWORK -> SettingsStorageLimit.ARTWORK_GB
                SettingsStoragePart.HISTORY -> SettingsStorageLimit.HISTORY_ROUTINE_DAYS
                else -> null
            }
        val (current, choices) =
            when (limit) {
                SettingsStorageLimit.METADATA_MB -> value.metadataMb to value.metadataMbChoices
                SettingsStorageLimit.ARTWORK_GB -> value.artworkGb to value.artworkGbChoices
                SettingsStorageLimit.HISTORY_ROUTINE_DAYS -> value.historyRoutineDays to KEEP_CHOICES
                null -> 0 to emptyList()
            }
        return SettingsStoragePartRow(
            part = kind,
            wire = part.id,
            bytes = part.bytes,
            items = part.items,
            share = if (value.total > 0) part.bytes.toDouble() / value.total else 0.0,
            clearable = part.clearable,
            limit = limit,
            limitValue = current,
            limitChoices = if (limit == null || current in choices) choices else listOf(current) + choices,
            rangeDays = ranges[part.id] ?: 1,
        )
    }

    private fun partOf(wire: String): SettingsStoragePart =
        SettingsStoragePart.entries.firstOrNull { it.name.lowercase() == wire } ?: SettingsStoragePart.OTHER

    private fun wireOf(part: SettingsStoragePart): String = part.name.lowercase()
}
