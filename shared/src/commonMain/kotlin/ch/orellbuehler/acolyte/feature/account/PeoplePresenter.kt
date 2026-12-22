package ch.orellbuehler.acolyte.feature.account

import ch.orellbuehler.acolyte.api.Api
import ch.orellbuehler.acolyte.api.ApiError
import ch.orellbuehler.acolyte.api.ApiResult
import ch.orellbuehler.acolyte.api.AuthEndpoints
import ch.orellbuehler.acolyte.api.LibraryEndpoints
import ch.orellbuehler.acolyte.api.PeopleEndpoints
import ch.orellbuehler.acolyte.api.TitleSupportEndpoints
import ch.orellbuehler.acolyte.api.model.AccountSsoLink
import ch.orellbuehler.acolyte.api.model.AskLimitBody
import ch.orellbuehler.acolyte.api.model.AskLimitRow
import ch.orellbuehler.acolyte.api.model.LibraryFolder
import ch.orellbuehler.acolyte.api.model.PeopleChange
import ch.orellbuehler.acolyte.api.model.PeopleInvite
import ch.orellbuehler.acolyte.api.model.PeopleInviteBody
import ch.orellbuehler.acolyte.api.model.PeopleInviteServer
import ch.orellbuehler.acolyte.api.model.PeopleMediaLinkBody
import ch.orellbuehler.acolyte.api.model.PeopleMediaServer
import ch.orellbuehler.acolyte.api.model.PeopleNewPeople
import ch.orellbuehler.acolyte.api.model.PeopleNewPeopleBody
import ch.orellbuehler.acolyte.api.model.PeopleOwnerServer
import ch.orellbuehler.acolyte.api.model.PeoplePassword
import ch.orellbuehler.acolyte.api.model.PeopleSsoUnlink
import ch.orellbuehler.acolyte.api.model.TitleUser
import ch.orellbuehler.acolyte.api.valueOrNull
import ch.orellbuehler.acolyte.feature.LoadStatus
import ch.orellbuehler.acolyte.feature.Phase
import ch.orellbuehler.acolyte.session.Account
import ch.orellbuehler.acolyte.session.AccountRules
import ch.orellbuehler.acolyte.session.Role
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlin.time.Instant

val PEOPLE_PERMS: List<String> =
    listOf(
        "ask",
        "ask_four_k",
        "auto_approve",
        "auto_approve_shows",
        "auto_approve_four_k",
        "approve",
        "manage_library",
        "settings",
        "save_files",
    )

private val AUTO_APPROVE_KINDS: List<String> = listOf("auto_approve", "auto_approve_shows")

fun permNeeds(
    list: List<String>,
    perm: String,
): List<String> {
    if (perm != "auto_approve_four_k") return emptyList()
    val needs = if ("ask_four_k" in list) emptyList() else listOf("ask_four_k")
    return if (AUTO_APPROVE_KINDS.any { it in list }) needs else needs + AUTO_APPROVE_KINDS
}

fun tickPerm(
    list: List<String>,
    perm: String,
    on: Boolean,
): List<String> {
    var next = if (on) (list + perm).distinct() else list - perm
    if (!on && (perm == "ask_four_k" || (perm in AUTO_APPROVE_KINDS && AUTO_APPROVE_KINDS.none { it in next }))) {
        next = next - "auto_approve_four_k"
    }
    if (on && perm == "auto_approve_four_k") next = (next + permNeeds(next, perm)).distinct()
    return next
}

val PEOPLE_FOLDER_KINDS: List<String> = listOf("movie", "show", "music")

val PEOPLE_RATINGS: List<String> = listOf("G", "PG", "PG-13", "R")

enum class PeoplePreset(
    val perms: List<String>,
    val rating: String,
) {
    ADMIN(listOf("ask", "ask_four_k", "auto_approve", "auto_approve_shows", "approve", "manage_library", "settings"), ""),
    MANAGER(listOf("ask", "ask_four_k", "auto_approve", "auto_approve_shows", "approve", "manage_library"), ""),
    MEMBER(listOf("ask"), ""),
    KID(listOf("ask"), "PG"),
    CUSTOM(emptyList(), ""),
}

fun peoplePreset(
    perms: List<String>,
    maxRating: String,
): PeoplePreset =
    PeoplePreset.entries.firstOrNull { it != PeoplePreset.CUSTOM && it.perms.toSet() == perms.toSet() && it.rating == maxRating }
        ?: PeoplePreset.CUSTOM

fun peopleRatingForShows(rating: String): String =
    when (rating) {
        "G" -> "TV-G"
        "PG" -> "TV-PG"
        "PG-13" -> "TV-14"
        "R" -> "TV-MA"
        else -> ""
    }

enum class PeopleNotice {
    INVITE_REVOKED,
    INVITE_REMOVED,
    SAVED,
    TURNED_OFF,
    TURNED_ON,
    PASSWORD_SET,
    TWO_FACTOR_RESET,
    DELETED,
    SSO_UNLINKED,
    MEDIA_LINKED,
    MEDIA_UNLINKED,
    NEW_PEOPLE_SAVED,
    NEW_PEOPLE_APPLIED,
}

enum class PeopleProblem {
    INVALID_DAYS,
    INVALID_USES,
    PASSWORD_SHORT,
}

data class PeopleInviteDraft(
    val admin: Boolean = false,
    val perms: List<String> = PeoplePreset.MEMBER.perms,
    val rating: String = "",
    val note: String = "",
    val days: Int = 7,
    val maxUses: Int = 1,
    val mediaServer: Long = 0,
    val mediaLibraries: List<String> = emptyList(),
) {
    fun withMediaServer(
        servers: List<PeopleInviteServer>,
        id: Long,
    ): PeopleInviteDraft =
        copy(
            mediaServer = id,
            mediaLibraries =
                servers
                    .firstOrNull { it.id == id }
                    ?.libraries
                    .orEmpty()
                    .map { it.id },
        )

    fun withMediaLibrary(
        id: String,
        on: Boolean,
    ): PeopleInviteDraft = copy(mediaLibraries = if (on) (mediaLibraries + id).distinct() else mediaLibraries - id)
}

data class PeopleFreshInvite(
    val url: String,
    val singleUse: Boolean,
)

data class PeopleFolderPick(
    val kind: String,
    val chosen: Long,
    val options: List<LibraryFolder>,
) {
    val chosenName: String? get() = options.firstOrNull { it.id == chosen }?.shown
}

data class PeopleSsoAsk(
    val userId: Long,
    val link: AccountSsoLink,
)

data class PeopleState(
    val status: LoadStatus = LoadStatus(),
    val users: List<TitleUser> = emptyList(),
    val invites: List<PeopleInvite> = emptyList(),
    val viewerId: Long = 0,
    val viewerOwner: Boolean = false,
    val viewerPerms: List<String> = emptyList(),
    val busy: Boolean = false,
    val fresh: PeopleFreshInvite? = null,
    val notice: PeopleNotice? = null,
    val noticeName: String = "",
    val noticeCount: Int = 0,
    val problem: PeopleProblem? = null,
    val actionError: ApiError? = null,
    val noWayIn: PeopleSsoAsk? = null,
    val servers: List<PeopleMediaServer> = emptyList(),
    val ownerServers: List<PeopleOwnerServer> = emptyList(),
    val inviteServers: List<PeopleInviteServer> = emptyList(),
    val minPasswordLength: Int = 8,
    val newPeople: PeopleNewPeople = PeopleNewPeople(),
    val newPeopleDraft: List<String> = emptyList(),
    val askLimits: List<AskLimitRow> = emptyList(),
    val libraryFolders: List<LibraryFolder> = emptyList(),
) {
    fun folderPicks(user: TitleUser): List<PeopleFolderPick> {
        val row = askLimits.firstOrNull { it.userId == user.id } ?: return emptyList()
        return PEOPLE_FOLDER_KINDS.mapNotNull { kind ->
            val options = libraryFolders.filter { it.kind == kind }
            val chosen = row.folders.of(kind)
            if (options.isEmpty()) null else PeopleFolderPick(kind, if (options.any { it.id == chosen }) chosen else 0, options)
        }
    }

    val showNewPeople: Boolean get() = newPeople.options.isNotEmpty()

    val canEditNewPeople: Boolean get() = viewerOwner

    val newPeopleDirty: Boolean get() = newPeopleDraft.toSet() != newPeople.perms.toSet()

    val canApplyNewPeople: Boolean get() = viewerOwner && !newPeopleDirty && newPeople.toChange > 0 && !busy

    val grantable: List<String> get() = if (viewerOwner) PEOPLE_PERMS else PEOPLE_PERMS.filter { it in viewerPerms }

    val canMakeAdmin: Boolean get() = viewerOwner

    fun inviteServer(draft: PeopleInviteDraft): PeopleInviteServer? =
        if (viewerOwner && !draft.admin) inviteServers.firstOrNull { it.id == draft.mediaServer } else null

    fun inviteMediaBlocked(draft: PeopleInviteDraft): Boolean = inviteServer(draft) != null && draft.mediaLibraries.isEmpty()

    fun mayChange(user: TitleUser): Boolean = user.role != "owner" && user.id != viewerId && (viewerOwner || user.role == "member")

    fun maySeeDevices(user: TitleUser): Boolean = user.id != viewerId && (viewerOwner || user.role == "member")

    fun isKid(user: TitleUser): Boolean = user.maxRating.isNotEmpty()

    fun presetOf(user: TitleUser): PeoplePreset = peoplePreset(user.perms, user.maxRating)

    val openInvites: List<PeopleInvite> get() = invites.filter { it.isOpen }
}

enum class PeopleInviteState {
    OPEN,
    USED,
    ENDED,
}

val PeopleInvite.isOpen: Boolean get() = state == PeopleInviteState.OPEN

val PeopleInvite.state: PeopleInviteState
    get() {
        val full = maxUses > 0 && uses >= maxUses
        val expired =
            !neverExpires &&
                try {
                    Instant.parse(expiresAt) < Clock.System.now()
                } catch (e: IllegalArgumentException) {
                    false
                }
        return when {
            usedAt.isNotEmpty() && maxUses == 1 -> PeopleInviteState.USED
            usedAt.isNotEmpty() || full || expired -> PeopleInviteState.ENDED
            else -> PeopleInviteState.OPEN
        }
    }

class PeoplePresenter internal constructor(
    private val api: Api,
    private val account: () -> Account?,
    val reauth: ReauthGate,
) {
    private val mutableState = MutableStateFlow(PeopleState())
    private val lock = Mutex()

    val state: StateFlow<PeopleState> = mutableState.asStateFlow()

    suspend fun load() {
        if (mutableState.value.status.phase != Phase.READY) refresh()
    }

    suspend fun refresh() {
        lock.withLock {
            mutableState.update { it.copy(status = it.status.started()) }
            var minimum: Int? = null
            val (users, invites) =
                coroutineScope {
                    val u = async { api.result(TitleSupportEndpoints.users) }
                    val i = async { api.result(PeopleEndpoints.invites) }
                    minimum = api.result(AuthEndpoints.state).valueOrNull()?.minPasswordLength
                    u.await() to i.await()
                }
            if (users is ApiResult.Failed) {
                mutableState.update { it.copy(status = it.status.failed(users.error)) }
                return
            }
            val me = account()
            mutableState.update {
                it
                    .copy(
                        status = LoadStatus.ready,
                        users = (users as ApiResult.Ok).value.users,
                        invites = invites.valueOrNull()?.invites ?: it.invites,
                        viewerId = me?.userId ?: 0,
                        viewerOwner = me?.role == Role.OWNER,
                        viewerPerms = me?.permissions.orEmpty(),
                        minPasswordLength = minimum ?: it.minPasswordLength,
                    ).withNewPeople((users as ApiResult.Ok).value.newPeople, reset = true)
            }
        }
    }

    fun consume() {
        mutableState.update { it.copy(notice = null, noticeName = "", noticeCount = 0, problem = null, actionError = null) }
    }

    fun dismissInvite() {
        mutableState.update { it.copy(fresh = null) }
    }

    fun dismissNoWayIn() {
        mutableState.update { it.copy(noWayIn = null) }
    }

    suspend fun makeInvite(draft: PeopleInviteDraft) {
        val owner = mutableState.value.viewerOwner
        val admin = draft.admin && owner
        val days = if (admin) maxOf(draft.days, 1) else draft.days
        val uses = if (admin) 1 else draft.maxUses
        val unlimitedOk = owner && !admin
        if (days !in (if (unlimitedOk) 0 else 1)..30) return problem(PeopleProblem.INVALID_DAYS)
        if (uses !in (if (unlimitedOk) 0 else 1)..1000) return problem(PeopleProblem.INVALID_USES)
        val kid = !admin && draft.rating.isNotEmpty()
        val media = mutableState.value.inviteServer(draft.copy(admin = admin))
        if (media != null && draft.mediaLibraries.isEmpty()) return
        val body =
            PeopleInviteBody(
                role = if (admin) "admin" else "member",
                perms = draft.perms,
                note = draft.note.trim().take(100),
                days = days,
                maxUses = uses,
                maxRating = if (kid) draft.rating else "",
                ratingCountry = "US",
                mediaServer = media?.id,
                mediaLibraries = media?.let { m -> draft.mediaLibraries.takeIf { it.size < m.libraries.size } },
            )
        if (!begin()) return
        when (val result = reauth.guard { api.result(PeopleEndpoints.makeInvite, body) }) {
            is ApiResult.Ok -> {
                val base = account()?.serverUrl.orEmpty()
                mutableState.update {
                    it.copy(busy = false, fresh = PeopleFreshInvite(base + result.value.path, result.value.maxUses == 1))
                }
                reload()
            }
            is ApiResult.Failed -> fail(result.error)
        }
    }

    suspend fun revokeInvite(invite: PeopleInvite) {
        val notice = if (invite.isOpen) PeopleNotice.INVITE_REVOKED else PeopleNotice.INVITE_REMOVED
        act(notice, invite.note) { reauth.guard { api.result(PeopleEndpoints.revokeInvite, "id" to invite.id) } }
    }

    suspend fun save(
        user: TitleUser,
        admin: Boolean,
        perms: List<String>,
        rating: String,
    ) {
        val owner = mutableState.value.viewerOwner
        val body =
            PeopleChange(
                role = if (owner) (if (admin) "admin" else "member") else null,
                perms = perms,
                maxRating = if (admin) "" else rating,
                ratingCountry = "US",
            )
        act(PeopleNotice.SAVED, user.name) { reauth.guard { api.result(PeopleEndpoints.change, body, "id" to user.id) } }
    }

    fun toggleNewPeople(
        perm: String,
        on: Boolean,
    ) {
        mutableState.update { state ->
            if (!state.viewerOwner || perm !in state.newPeople.options) return@update state
            val next = tickPerm(state.newPeopleDraft, perm, on)
            state.copy(newPeopleDraft = state.newPeople.options.filter { it in next }, actionError = null)
        }
    }

    suspend fun saveNewPeople() {
        val state = mutableState.value
        if (!state.viewerOwner || !state.newPeopleDirty || !begin()) return
        val body = PeopleNewPeopleBody(state.newPeopleDraft)
        when (val result = reauth.guard { api.result(PeopleEndpoints.newPeople, body) }) {
            is ApiResult.Ok ->
                mutableState.update {
                    it.copy(busy = false, notice = PeopleNotice.NEW_PEOPLE_SAVED).withNewPeople(result.value, reset = true)
                }
            is ApiResult.Failed -> fail(result.error)
        }
    }

    suspend fun applyNewPeople() {
        if (!mutableState.value.canApplyNewPeople || !begin()) return
        when (val result = reauth.guard { api.result(PeopleEndpoints.applyNewPeople) }) {
            is ApiResult.Ok -> {
                mutableState.update {
                    it.copy(busy = false, notice = PeopleNotice.NEW_PEOPLE_APPLIED, noticeCount = result.value.changed)
                }
                reload()
            }
            is ApiResult.Failed -> fail(result.error)
        }
    }

    suspend fun turnOff(user: TitleUser) {
        act(PeopleNotice.TURNED_OFF, user.name) {
            reauth.guard { api.result(PeopleEndpoints.change, PeopleChange(state = "disabled"), "id" to user.id) }
        }
    }

    suspend fun turnOn(user: TitleUser) {
        act(PeopleNotice.TURNED_ON, user.name) {
            reauth.guard { api.result(PeopleEndpoints.change, PeopleChange(state = "active"), "id" to user.id) }
        }
    }

    suspend fun setPassword(
        user: TitleUser,
        password: String,
    ) {
        if (!AccountRules.validPassword(password, mutableState.value.minPasswordLength)) return problem(PeopleProblem.PASSWORD_SHORT)
        act(PeopleNotice.PASSWORD_SET, user.name) {
            reauth.guard { api.result(PeopleEndpoints.setPassword, PeoplePassword(password), "id" to user.id) }
        }
    }

    suspend fun resetTwoFactor(user: TitleUser) {
        act(PeopleNotice.TWO_FACTOR_RESET, user.name) { reauth.guard { api.result(PeopleEndpoints.resetTwoFactor, "id" to user.id) } }
    }

    suspend fun delete(user: TitleUser) {
        act(PeopleNotice.DELETED, user.name) { reauth.guard { api.result(PeopleEndpoints.remove, "id" to user.id) } }
    }

    suspend fun unlinkSso(
        user: TitleUser,
        link: AccountSsoLink,
        confirmed: Boolean = false,
    ) {
        if (!begin()) return
        val body = PeopleSsoUnlink(link.kind, link.issuer, if (confirmed) true else null)
        when (val result = reauth.guard { api.result(PeopleEndpoints.ssoUnlink, body, "id" to user.id) }) {
            is ApiResult.Ok -> {
                mutableState.update { it.copy(busy = false, notice = PeopleNotice.SSO_UNLINKED, noticeName = user.name, noWayIn = null) }
                reload()
            }
            is ApiResult.Failed ->
                if (result.error.serverCode == "no_way_in") {
                    mutableState.update { it.copy(busy = false, noWayIn = PeopleSsoAsk(user.id, link)) }
                } else {
                    fail(result.error)
                }
        }
    }

    suspend fun confirmNoWayIn() {
        val ask = mutableState.value.noWayIn ?: return
        val user = mutableState.value.users.firstOrNull { it.id == ask.userId } ?: return
        unlinkSso(user, ask.link, confirmed = true)
    }

    suspend fun loadFolders() {
        val limits =
            api
                .result(PeopleEndpoints.askLimits)
                .valueOrNull()
                ?.limits
                .orEmpty()
        val folders =
            if (limits.isEmpty()) {
                emptyList()
            } else {
                api
                    .result(LibraryEndpoints.folders)
                    .valueOrNull()
                    ?.libraryFolders
                    .orEmpty()
            }
        mutableState.update { it.copy(askLimits = limits, libraryFolders = folders) }
    }

    suspend fun setFolder(
        user: TitleUser,
        kind: String,
        folderId: Long,
    ) {
        if (!begin()) return
        val row =
            when (val read = api.result(PeopleEndpoints.askLimits)) {
                is ApiResult.Ok -> read.value.limits.firstOrNull { it.userId == user.id }
                is ApiResult.Failed -> return fail(read.error)
            }
        if (row == null) {
            mutableState.update { it.copy(busy = false) }
            return
        }
        val folders = row.folders.with(kind, folderId)
        val body = AskLimitBody(row.moviesPerWeek, row.showsPerWeek, row.musicPerWeek, folders)
        when (val result = reauth.guard { api.result(PeopleEndpoints.setAskLimit, body, "id" to user.id) }) {
            is ApiResult.Ok ->
                mutableState.update { state ->
                    state.copy(
                        busy = false,
                        notice = PeopleNotice.SAVED,
                        noticeName = user.name,
                        askLimits = state.askLimits.map { if (it.userId == user.id) row.copy(folders = folders) else it },
                    )
                }
            is ApiResult.Failed -> fail(result.error)
        }
    }

    suspend fun loadServers() {
        if (!mutableState.value.viewerOwner) return
        mutableState.update { it.copy(servers = emptyList(), ownerServers = emptyList()) }
        when (val result = api.result(PeopleEndpoints.mediaAccounts)) {
            is ApiResult.Ok ->
                mutableState.update { it.copy(servers = result.value.servers, ownerServers = result.value.ownerServers) }
            is ApiResult.Failed -> mutableState.update { it.copy(actionError = result.error) }
        }
    }

    suspend fun loadInviteMedia() {
        if (!mutableState.value.viewerOwner) return
        val servers =
            api
                .result(PeopleEndpoints.inviteMedia)
                .valueOrNull()
                ?.servers
                .orEmpty()
        mutableState.update { it.copy(inviteServers = servers) }
    }

    suspend fun linkMedia(
        user: TitleUser,
        serverId: Long,
        accountId: String,
    ) {
        val body = PeopleMediaLinkBody(serverId, accountId)
        act(PeopleNotice.MEDIA_LINKED, user.name) { reauth.guard { api.result(PeopleEndpoints.mediaLink, body, "id" to user.id) } }
    }

    suspend fun unlinkMedia(
        user: TitleUser,
        kind: String,
    ) {
        act(PeopleNotice.MEDIA_UNLINKED, user.name) {
            reauth.guard { api.result(PeopleEndpoints.mediaUnlink, "id" to user.id, "kind" to kind) }
        }
    }

    private suspend fun reload() {
        lock.withLock {
            val list = api.result(TitleSupportEndpoints.users).valueOrNull()
            val invites = api.result(PeopleEndpoints.invites).valueOrNull()?.invites
            mutableState.update {
                val next = it.copy(users = list?.users ?: it.users, invites = invites ?: it.invites)
                if (list == null) next else next.withNewPeople(list.newPeople, reset = !it.newPeopleDirty)
            }
        }
    }

    private fun PeopleState.withNewPeople(
        fresh: PeopleNewPeople?,
        reset: Boolean,
    ): PeopleState {
        if (fresh == null) return this
        return copy(newPeople = fresh, newPeopleDraft = if (reset) fresh.perms else newPeopleDraft)
    }

    private fun problem(problem: PeopleProblem) {
        mutableState.update { it.copy(problem = problem) }
    }

    private fun begin(): Boolean {
        if (mutableState.value.busy) return false
        mutableState.update { it.copy(busy = true, actionError = null, problem = null, notice = null) }
        return true
    }

    private fun fail(error: ApiError) {
        mutableState.update { it.copy(busy = false, actionError = error) }
    }

    private suspend fun <T> act(
        notice: PeopleNotice,
        name: String,
        block: suspend () -> ApiResult<T>,
    ) {
        if (!begin()) return
        when (val result = block()) {
            is ApiResult.Ok -> {
                mutableState.update { it.copy(busy = false, notice = notice, noticeName = name) }
                reload()
            }
            is ApiResult.Failed -> fail(result.error)
        }
    }
}
