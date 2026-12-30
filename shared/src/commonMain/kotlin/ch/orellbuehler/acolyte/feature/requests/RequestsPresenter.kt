package ch.orellbuehler.acolyte.feature.requests

import ch.orellbuehler.acolyte.api.Api
import ch.orellbuehler.acolyte.api.ApiError
import ch.orellbuehler.acolyte.api.ApiJson
import ch.orellbuehler.acolyte.api.ApiResult
import ch.orellbuehler.acolyte.api.Need
import ch.orellbuehler.acolyte.api.Part
import ch.orellbuehler.acolyte.api.ReportsEndpoints
import ch.orellbuehler.acolyte.api.RequestsEndpoints
import ch.orellbuehler.acolyte.api.model.ApproveBody
import ch.orellbuehler.acolyte.api.model.Ask
import ch.orellbuehler.acolyte.api.model.AskCounts
import ch.orellbuehler.acolyte.api.model.AskDecision
import ch.orellbuehler.acolyte.api.model.AskList
import ch.orellbuehler.acolyte.api.model.AskTurnDownBody
import ch.orellbuehler.acolyte.api.model.RemoveAsks
import ch.orellbuehler.acolyte.api.onFailure
import ch.orellbuehler.acolyte.api.onSuccess
import ch.orellbuehler.acolyte.api.valueOrNull
import ch.orellbuehler.acolyte.feature.LoadStatus
import ch.orellbuehler.acolyte.feature.Phase
import ch.orellbuehler.acolyte.live.LiveEvent
import ch.orellbuehler.acolyte.session.Account
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlin.time.Clock

enum class PendingKind {
    APPROVE,
    DECLINE,
}

enum class RequestsNoteKind {
    APPROVED,
    DECLINED,
    APPROVED_MANY,
    APPROVE_FAILED,
    DECLINE_FAILED,
    ALREADY_DECIDED,
    NOTICE,
    REMOVED,
    NOTHING_TO_REMOVE,
    REMOVE_FAILED,
    TAKEN_BACK,
    TAKE_BACK_FAILED,
}

enum class ClearKind {
    FAILED,
    FINISHED,
}

data class RequestsNote(
    val id: Long,
    val kind: RequestsNoteKind,
    val name: String = "",
    val count: Int = 0,
    val by: String = "",
    val state: String = "",
    val text: String = "",
    val error: ApiError? = null,
    val keys: List<Long> = emptyList(),
) {
    val undoable: Boolean get() = keys.isNotEmpty()
}

data class RequestsState(
    val status: LoadStatus = LoadStatus(),
    val approver: Boolean = false,
    val canAsk: Boolean = false,
    val manager: Boolean = false,
    val myId: Long = 0,
    val pages: List<RequestPage> = emptyList(),
    val asks: List<Ask> = emptyList(),
    val counts: AskCounts = AskCounts(),
    val listed: AskCounts = AskCounts(),
    val total: Int = 0,
    val chosenMemberTab: MemberTab? = null,
    val approverTab: ApproverTab = ApproverTab.WAITING,
    val kind: KindFilter = KindFilter.ALL,
    val stage: Stage? = null,
    val pending: Map<Long, PendingKind> = emptyMap(),
    val limits: List<LimitLine> = emptyList(),
    val newIds: Set<Long> = emptySet(),
    val reportsOpen: Int = -1,
    val hasOwnReports: Boolean = false,
    val loadingMore: Boolean = false,
    val busy: Boolean = false,
    val note: RequestsNote? = null,
) {
    val pendingIds: List<Long> get() = pending.keys.toList()

    fun pendingOf(id: Long): PendingKind? = pending[id]

    val effective: List<Ask>
        get() =
            asks.map { ask ->
                when (pending[ask.id]) {
                    PendingKind.APPROVE -> ask.copy(state = APPROVED, adding = true, problem = "")
                    PendingKind.DECLINE -> ask.copy(state = TURNED_DOWN)
                    null -> ask
                }
            }

    val kinds: List<KindFilter>
        get() {
            val present = asks.map { it.kind }.toSet()
            return KindFilter.entries.filter { it == KindFilter.ALL || it.wire in present }.takeIf { it.size > 2 } ?: emptyList()
        }

    private val byKind: List<Ask> get() = effective.filter { kind == KindFilter.ALL || it.kind == kind.wire }

    val memberCounts: Map<MemberTab, Int> get() = MemberTab.entries.associateWith { tab -> byKind.count { it.memberTab == tab } }

    val memberTab: MemberTab get() = chosenMemberTab ?: firstMemberTab(byKind)

    val memberTabs: List<MemberTab>
        get() = MemberTab.entries.filter { it != MemberTab.FAILED || (memberCounts[MemberTab.FAILED] ?: 0) > 0 }

    val approverCounts: Map<ApproverTab, Int>
        get() {
            val viewed = ApproverTab.entries.associateWith { tab -> byKind.count { it.approverTab == tab } }
            if (kind != KindFilter.ALL) return viewed
            return ApproverTab.entries.associateWith { tab ->
                maxOf(0, counts.of(tab) + (viewed[tab] ?: 0) - listed.of(tab))
            }
        }

    val failedCount: Int
        get() {
            val viewed = byKind.count { it.isFailed }
            if (kind != KindFilter.ALL) return viewed
            return maxOf(0, counts.failed + viewed - listed.failed)
        }

    private val tabAsks: List<Ask>
        get() = if (approver) byKind.filter { it.approverTab == approverTab } else byKind.filter { it.memberTab == memberTab }

    val stages: List<Stage> get() = if (approver) stagesIn(tabAsks).takeIf { it.size > 1 } ?: emptyList() else emptyList()

    val stageCounts: Map<Stage, Int> get() = tabAsks.groupingBy { it.life.stage }.eachCount()

    val shown: List<Ask>
        get() =
            if (approver) {
                approverSort(approverTab, tabAsks.filter { stage == null || it.life.stage == stage })
            } else {
                tabAsks
            }

    val filtersOn: Int get() = (if (stage != null) 1 else 0) + (if (kind != KindFilter.ALL) 1 else 0)

    val loaded: Int get() = if (approver) listed.of(approverTab) else asks.size

    val counted: Int get() = if (approver) counts.of(approverTab) else total

    val isCut: Boolean get() = loaded < counted

    val isComplete: Boolean get() = asks.size >= total

    val waitingToApprove: Int
        get() {
            val loaded = shown.count { it.isWaiting && it.id !in pending }
            if (kind != KindFilter.ALL || stage != null) return loaded
            return maxOf(loaded, counts.pending - listed.pending + effective.count { it.isWaiting && it.id !in pending })
        }

    val canApproveAll: Boolean get() = approver && approverTab == ApproverTab.WAITING && waitingToApprove > 1

    val clearable: ClearKind?
        get() =
            when {
                !approver -> null
                approverTab == ApproverTab.PROCESSING && failedCount > 0 -> ClearKind.FAILED
                approverTab == ApproverTab.DONE && (approverCounts[ApproverTab.DONE] ?: 0) > 0 -> ClearKind.FINISHED
                else -> null
            }

    val clearCount: Int
        get() =
            when (clearable) {
                ClearKind.FAILED -> if (stage == null) failedCount else shown.count { it.isFailed }
                ClearKind.FINISHED -> if (stage == null) approverCounts[ApproverTab.DONE] ?: 0 else shown.size
                null -> 0
            }

    val isEmpty: Boolean get() = status.phase == Phase.READY && asks.isEmpty()

    fun ask(id: Long): Ask? = effective.firstOrNull { it.id == id }

    fun isPending(id: Long): Boolean = id in pending
}

class RequestsPresenter internal constructor(
    private val api: Api,
    private val account: () -> Account?,
    private val inbox: RequestsInbox,
    private val scope: CoroutineScope,
) {
    private val mutableState = MutableStateFlow(RequestsState())
    private val lock = Mutex()
    private val undo = UndoQueue<Long>(scope)
    private var noteId = 0L
    private var changes = 0

    val state: StateFlow<RequestsState> = mutableState.asStateFlow()

    suspend fun load() {
        if (mutableState.value.status.phase != Phase.READY) refresh()
    }

    suspend fun refresh() = read(quiet = false)

    private suspend fun read(quiet: Boolean) = lock.withLock { readLocked(quiet) }

    private suspend fun readLocked(quiet: Boolean) {
        val me = account()
        val approver = me?.can(Need.APPROVE) == true
        val canAsk = me?.can(Need.ASK) == true
        val manager = me?.can(Need.MANAGE_LIBRARY) == true
        val first = mutableState.value.status.phase != Phase.READY
        if (!quiet) mutableState.update { it.copy(status = it.status.started()) }
        coroutineScope {
            val limitAnswer = async { if (canAsk && !approver) api.result(RequestsEndpoints.limit).valueOrNull() else null }
            val reports = async { api.result(ReportsEndpoints.list, "limit" to 1).valueOrNull() }
            val newIds = if (first) inbox.markRead() else emptySet()
            when (val result = readList(approver)) {
                is ApiResult.Ok ->
                    mutableState.update {
                        it.copy(
                            status = LoadStatus.ready,
                            approver = approver,
                            canAsk = canAsk,
                            manager = manager,
                            myId = me?.userId ?: 0,
                            pages = me?.requestPages().orEmpty(),
                            asks = result.value.asks,
                            counts = result.value.counts,
                            listed = countsOf(result.value.asks),
                            total = result.value.total,
                            newIds = it.newIds + newIds,
                        )
                    }
                is ApiResult.Failed ->
                    if (!quiet || first) mutableState.update { it.copy(status = it.status.failed(result.error)) }
            }
            val limit = limitAnswer.await()
            val reportList = reports.await()
            mutableState.update {
                it.copy(
                    limits = limitLines(limit, enabledKinds(me)),
                    reportsOpen = if (manager) reportList?.open ?: 0 else -1,
                    hasOwnReports = reportList?.reports?.isNotEmpty() == true,
                )
            }
        }
    }

    private suspend fun readList(approver: Boolean): ApiResult<AskList> {
        repeat(READ_TRIES) {
            val before = changes
            val result = if (approver) readTabs() else readOwn()
            if (before == changes || result is ApiResult.Failed) return result
        }
        return if (approver) readTabs() else readOwn()
    }

    private suspend fun readOwn(): ApiResult<AskList> =
        api.result(
            RequestsEndpoints.asks,
            "limit" to
                mutableState.value.asks.size
                    .coerceIn(PAGE, MAX_RELOAD),
        )

    private suspend fun readTabs(): ApiResult<AskList> {
        val had = mutableState.value
        val first =
            when (val result = api.result(RequestsEndpoints.asks, "limit" to PAGE)) {
                is ApiResult.Ok -> result.value
                is ApiResult.Failed -> return result
            }
        val rest =
            readStates(ApproverTab.entries.flatMap { it.states }, first.asks, first.counts) { state ->
                val loaded = had.asks.count { it.state == state }
                if (state in had.approverTab.states) maxOf(loaded, PAGE) else minOf(loaded, PAGE)
            }
        return when (rest) {
            is ApiResult.Ok -> ApiResult.Ok(first.copy(asks = first.asks + unknown(first.asks, rest.value)))
            is ApiResult.Failed -> rest
        }
    }

    private suspend fun readStates(
        states: List<String>,
        held: List<Ask>,
        counts: AskCounts,
        want: (String) -> Int,
    ): ApiResult<List<Ask>> {
        val out = mutableListOf<Ask>()
        for (state in states) {
            var offset = held.count { it.state == state }
            val end = minOf(want(state), counts.of(state))
            while (offset < end) {
                val limit = minOf(BULK, end - offset)
                when (val page = api.result(RequestsEndpoints.asks, "state" to state, "limit" to limit, "offset" to offset)) {
                    is ApiResult.Failed -> return page
                    is ApiResult.Ok -> {
                        out += page.value.asks
                        offset += page.value.asks.size
                        if (page.value.asks.isEmpty()) break
                    }
                }
            }
        }
        return ApiResult.Ok(out)
    }

    suspend fun loadMore() {
        val current = mutableState.value
        if (!current.isCut || current.loadingMore) return
        mutableState.update { it.copy(loadingMore = true) }
        lock.withLock { if (mutableState.value.approver) readTab(more = true) else readOwnMore() }
        mutableState.update { it.copy(loadingMore = false) }
    }

    private suspend fun readOwnMore() {
        api
            .result(RequestsEndpoints.asks, "limit" to PAGE, "offset" to mutableState.value.asks.size)
            .onSuccess { page -> mutableState.update { it.joined(page.asks).copy(counts = page.counts, total = page.total) } }
    }

    private suspend fun readTab(more: Boolean) {
        val current = mutableState.value
        if (!current.approver || !current.isCut) return
        val result =
            readStates(current.approverTab.states, current.asks, current.counts) { state ->
                if (more) current.asks.count { it.state == state } + PAGE else PAGE
            }
        val page = result.valueOrNull() ?: return
        if (unknown(mutableState.value.asks, page).isEmpty()) {
            readLocked(quiet = true)
        } else {
            mutableState.update { it.joined(page) }
        }
    }

    fun setMemberTab(tab: MemberTab) = mutableState.update { it.copy(chosenMemberTab = tab) }

    fun setApproverTab(tab: ApproverTab) {
        mutableState.update { it.copy(approverTab = tab, stage = null) }
        if (mutableState.value.isCut) scope.launch { lock.withLock { readTab(more = false) } }
    }

    fun setKind(kind: KindFilter) = mutableState.update { it.copy(kind = kind, stage = null, chosenMemberTab = null) }

    fun setStage(stage: Stage?) = mutableState.update { it.copy(stage = stage) }

    fun clearStage() = mutableState.update { it.copy(stage = null) }

    fun clearFilters() = mutableState.update { it.copy(stage = null, kind = KindFilter.ALL) }

    fun dismissNote() = mutableState.update { it.copy(note = null) }

    fun approve(
        id: Long,
        review: AskReviewPresenter? = null,
    ) {
        val ask = mutableState.value.ask(id) ?: return
        val plan = review?.plan?.takeIf { it.isNotEmpty() } ?: listOf(ReviewDecision(id, true, ApproveBody(), ask.name))
        val known = plan.mapNotNull { d -> mutableState.value.ask(d.askId)?.let { it to d.approve } }
        hold(known.filter { it.second }.map { it.first }, PendingKind.APPROVE)
        hold(known.filter { !it.second }.map { it.first }, PendingKind.DECLINE)
        note(RequestsNoteKind.APPROVED, name = ask.name, keys = listOf(id))
        undo.hold(id, onUndone = { plan.forEach { release(it.askId) } }) { plan.forEachIndexed { i, d -> sendDecision(d, quiet = i > 0) } }
    }

    fun decline(
        id: Long,
        reason: String,
    ) {
        val ask = mutableState.value.ask(id) ?: return
        val body = AskTurnDownBody(reason.trim().take(NOTE_MAX))
        hold(listOf(ask), PendingKind.DECLINE)
        note(RequestsNoteKind.DECLINED, name = ask.name, keys = listOf(id))
        undo.hold(id, onUndone = { release(id) }) { sendDecline(ask, body) }
    }

    suspend fun approveAll() {
        val current = mutableState.value
        if (!current.canApproveAll) return
        mutableState.update { it.copy(busy = true) }
        var targets = current.shown.filter { it.isWaiting && it.id !in current.pending }
        if (current.isCut && current.kind == KindFilter.ALL && current.stage == null) {
            val all = mutableListOf<Ask>()
            var offset = 0
            while (true) {
                val page = api.result(RequestsEndpoints.asks, "state" to ASKED, "limit" to BULK, "offset" to offset).valueOrNull() ?: break
                all += page.asks
                offset += page.asks.size
                if (page.asks.size < BULK) break
            }
            if (all.isNotEmpty()) {
                mutableState.update { it.joined(all) }
                targets = all.filter { it.id !in current.pending }
            }
        }
        mutableState.update { it.copy(busy = false) }
        if (targets.isEmpty()) return
        hold(targets, PendingKind.APPROVE)
        note(RequestsNoteKind.APPROVED_MANY, count = targets.size, keys = targets.map { it.id })
        targets.forEach { ask -> undo.hold(ask.id, onUndone = { release(ask.id) }) { sendApprove(ask, ApproveBody(), quietNotice = true) } }
    }

    fun undo(keys: List<Long>) {
        keys.forEach { undo.undo(it) }
        mutableState.update { it.copy(note = null) }
    }

    fun undoOne(id: Long) = undo(listOf(id))

    fun flush() = undo.flush()

    internal suspend fun idle() = undo.idle()

    suspend fun remove(id: Long) {
        val ask = mutableState.value.ask(id) ?: return
        mutableState.update { it.copy(busy = true) }
        val result =
            if (ask.isWaiting) {
                api.result(RequestsEndpoints.remove, RemoveAsks(ids = listOf(id)))
            } else {
                api.result(RequestsEndpoints.takeBack, "id" to id)
            }
        when (result) {
            is ApiResult.Ok -> {
                change { asks -> asks.filter { it.id != id } }
                mutableState.update { it.copy(busy = false) }
                note(RequestsNoteKind.REMOVED, count = 1)
                inbox.refresh()
                read(quiet = true)
            }
            is ApiResult.Failed -> {
                mutableState.update { it.copy(busy = false) }
                note(RequestsNoteKind.REMOVE_FAILED, name = ask.name, error = result.error)
            }
        }
    }

    suspend fun clear(which: ClearKind) {
        val current = mutableState.value
        val filter = if (which == ClearKind.FAILED) "failed" else "finished"
        val body =
            if (current.stage == null && current.kind == KindFilter.ALL) {
                RemoveAsks(filter = filter)
            } else {
                val ids =
                    current.shown
                        .filter {
                            if (which ==
                                ClearKind.FAILED
                            ) {
                                it.isFailed
                            } else {
                                it.approverTab == ApproverTab.DONE
                            }
                        }.map { it.id }
                if (ids.isEmpty()) {
                    note(RequestsNoteKind.NOTHING_TO_REMOVE)
                    return
                }
                RemoveAsks(ids = ids, only = filter)
            }
        mutableState.update { it.copy(busy = true) }
        api
            .result(RequestsEndpoints.remove, body)
            .onSuccess { answer ->
                mutableState.update { it.copy(busy = false) }
                note(if (answer.removed > 0) RequestsNoteKind.REMOVED else RequestsNoteKind.NOTHING_TO_REMOVE, count = answer.removed)
                inbox.refresh()
                read(quiet = true)
            }.onFailure { error ->
                mutableState.update { it.copy(busy = false) }
                note(RequestsNoteKind.REMOVE_FAILED, error = error)
            }
    }

    suspend fun takeBack(id: Long): ApiError? {
        val ask = mutableState.value.ask(id) ?: return null
        mutableState.update { it.copy(busy = true) }
        return when (val result = api.result(RequestsEndpoints.takeBack, "id" to id)) {
            is ApiResult.Ok -> {
                change { asks -> asks.filter { it.id != id } }
                mutableState.update { it.copy(busy = false) }
                note(RequestsNoteKind.TAKEN_BACK, name = ask.name)
                inbox.refresh()
                read(quiet = true)
                null
            }
            is ApiResult.Failed -> {
                mutableState.update { it.copy(busy = false) }
                result.error
            }
        }
    }

    suspend fun watch() {
        coroutineScope {
            launch {
                while (true) {
                    delay(POLL_MILLIS)
                    val s = mutableState.value
                    val short = s.approver && s.loaded < minOf(PAGE, s.counted)
                    if (s.status.phase == Phase.READY && (short || s.asks.any { it.inFlight })) read(quiet = true)
                }
            }
            var again: Job? = null

            fun readSoon() {
                if (again?.isActive == true) return
                again =
                    launch {
                        delay(READ_SOON_MILLIS)
                        read(quiet = true)
                    }
            }
            var lastRead = 0L
            api.live.collect { event ->
                when (event.topic) {
                    in PROGRESS_TOPICS -> {
                        val s = mutableState.value
                        val now = Clock.System.now().toEpochMilliseconds()
                        if (s.status.phase == Phase.READY && s.asks.any { it.inFlight } && now - lastRead >= PROGRESS_GAP_MILLIS) {
                            lastRead = now
                            read(quiet = true)
                        }
                    }
                    ASK_TOPIC -> if (!patch(event)) readSoon()
                    ASK_REMOVED_TOPIC -> {
                        val id = (event.data as? JsonObject)?.get("id")?.jsonPrimitive?.longOrNull ?: return@collect
                        val s = mutableState.value
                        if (s.asks.none { it.id == id } && !s.isComplete) readSoon()
                        change { asks -> asks.filter { it.id != id } }
                    }
                    LiveEvent.RESYNC -> read(quiet = true)
                }
            }
        }
    }

    private fun patch(event: LiveEvent): Boolean {
        val ask =
            try {
                ApiJson.lenient.decodeFromJsonElement(Ask.serializer(), event.data)
            } catch (e: IllegalArgumentException) {
                return true
            }
        val s = mutableState.value
        if (ask.id == 0L || (!s.approver && !ask.mine)) return true
        val held = s.asks.firstOrNull { it.id == ask.id }
        if (held == null) {
            change { listOf(ask) + it }
            return s.isComplete
        }
        replace(if (ask.download == null && ask.state == APPROVED) ask.copy(download = held.download) else ask)
        return true
    }

    private fun change(edit: (List<Ask>) -> List<Ask>) {
        changes++
        mutableState.update { it.changed(edit(it.asks)) }
    }

    private fun hold(
        asks: List<Ask>,
        kind: PendingKind,
    ) = mutableState.update { s -> s.copy(pending = s.pending + asks.associate { it.id to kind }) }

    private fun release(id: Long) = mutableState.update { s -> s.copy(pending = s.pending - id) }

    private suspend fun sendDecision(
        decision: ReviewDecision,
        quiet: Boolean,
    ) {
        val ask = mutableState.value.ask(decision.askId) ?: Ask(id = decision.askId, name = decision.name)
        if (decision.approve) {
            sendApprove(ask, decision.body, quietNotice = quiet)
        } else {
            sendDecline(ask, AskTurnDownBody())
        }
    }

    private suspend fun sendApprove(
        ask: Ask,
        body: ApproveBody,
        quietNotice: Boolean = false,
    ) {
        settle(ask, api.result(RequestsEndpoints.approve, body, "id" to ask.id), RequestsNoteKind.APPROVE_FAILED, quietNotice)
    }

    private suspend fun sendDecline(
        ask: Ask,
        body: AskTurnDownBody,
    ) {
        settle(ask, api.result(RequestsEndpoints.turnDown, body, "id" to ask.id), RequestsNoteKind.DECLINE_FAILED, quietNotice = true)
    }

    private suspend fun settle(
        ask: Ask,
        result: ApiResult<AskDecision>,
        failed: RequestsNoteKind,
        quietNotice: Boolean,
    ) {
        when (result) {
            is ApiResult.Ok -> {
                replace(result.value.ask)
                release(ask.id)
                if (result.value.notice.isNotBlank() &&
                    !quietNotice
                ) {
                    note(RequestsNoteKind.NOTICE, name = ask.name, text = result.value.notice)
                }
            }
            is ApiResult.Failed -> {
                release(ask.id)
                if (askFailure(result.error) == AskFailure.ALREADY_DECIDED) {
                    val fresh = api.result(RequestsEndpoints.ask, "id" to ask.id).valueOrNull()
                    if (fresh != null) replace(fresh)
                    note(
                        RequestsNoteKind.ALREADY_DECIDED,
                        name = ask.name,
                        by = fresh?.deciderName.orEmpty(),
                        state = fresh?.state.orEmpty(),
                    )
                } else {
                    note(failed, name = ask.name, error = result.error)
                }
            }
        }
        inbox.refresh()
    }

    private fun replace(ask: Ask) {
        if (ask.id == 0L) return
        change { asks -> asks.map { if (it.id == ask.id) ask else it } }
    }

    private fun note(
        kind: RequestsNoteKind,
        name: String = "",
        count: Int = 0,
        by: String = "",
        state: String = "",
        text: String = "",
        error: ApiError? = null,
        keys: List<Long> = emptyList(),
    ) {
        noteId++
        val next = RequestsNote(noteId, kind, name, count, by, state, text, error, keys)
        mutableState.update { it.copy(note = next) }
    }

    private fun enabledKinds(me: Account?): List<LimitKind> {
        me ?: return emptyList()
        return listOfNotNull(
            LimitKind.MOVIES.takeIf { me.isOn(Part.MOVIES) },
            LimitKind.SHOWS.takeIf { me.isOn(Part.SHOWS) },
            LimitKind.MUSIC.takeIf { me.isOn(Part.MUSIC) && !me.isKid },
        )
    }

    private companion object {
        const val PAGE = 200
        const val BULK = 500
        const val MAX_RELOAD = 700
        const val READ_TRIES = 2
        const val POLL_MILLIS = 15_000L
        const val READ_SOON_MILLIS = 1_000L
        const val ASK_TOPIC = "ask"
        const val ASK_REMOVED_TOPIC = "ask_removed"
        const val PROGRESS_GAP_MILLIS = 10_000L
        val PROGRESS_TOPICS = setOf("dl", "download", "import", "slot")
    }
}

internal fun countsOf(asks: List<Ask>): AskCounts =
    AskCounts(
        pending = asks.count { it.approverTab == ApproverTab.WAITING },
        processing = asks.count { it.approverTab == ApproverTab.PROCESSING },
        done = asks.count { it.approverTab == ApproverTab.DONE },
        failed = asks.count { it.isFailed },
        turnedDown = asks.count { it.state == TURNED_DOWN },
    )

internal operator fun AskCounts.plus(other: AskCounts): AskCounts =
    AskCounts(
        pending + other.pending,
        processing + other.processing,
        done + other.done,
        failed + other.failed,
        turnedDown?.plus(other.turnedDown ?: 0),
    )

internal operator fun AskCounts.minus(other: AskCounts): AskCounts =
    AskCounts(
        pending - other.pending,
        processing - other.processing,
        done - other.done,
        failed - other.failed,
        turnedDown?.minus(other.turnedDown ?: 0),
    )

internal fun AskCounts.of(tab: ApproverTab): Int =
    when (tab) {
        ApproverTab.WAITING -> pending
        ApproverTab.PROCESSING -> processing
        ApproverTab.DONE -> done
    }

internal fun AskCounts.of(state: String): Int =
    when (state) {
        ASKED -> pending
        APPROVED -> processing
        TURNED_DOWN -> turnedDown ?: done
        else -> done - (turnedDown ?: 0)
    }

internal val ApproverTab.states: List<String>
    get() =
        when (this) {
            ApproverTab.WAITING -> listOf(ASKED)
            ApproverTab.PROCESSING -> listOf(APPROVED)
            ApproverTab.DONE -> listOf(AVAILABLE, TURNED_DOWN)
        }

private fun unknown(
    held: List<Ask>,
    read: List<Ask>,
): List<Ask> {
    val known = held.map { it.id }.toSet()
    return read.filter { it.id !in known }.distinctBy { it.id }
}

private fun RequestsState.joined(read: List<Ask>): RequestsState {
    val all = asks + unknown(asks, read)
    return copy(asks = all, listed = countsOf(all))
}

private fun RequestsState.changed(after: List<Ask>): RequestsState {
    val now = countsOf(after)
    return copy(asks = after, listed = now, counts = counts + now - listed, total = total + after.size - asks.size)
}
