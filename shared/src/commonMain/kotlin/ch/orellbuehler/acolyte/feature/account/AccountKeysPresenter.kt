package ch.orellbuehler.acolyte.feature.account

import ch.orellbuehler.acolyte.api.Api
import ch.orellbuehler.acolyte.api.ApiError
import ch.orellbuehler.acolyte.api.ApiErrorCode
import ch.orellbuehler.acolyte.api.ApiResult
import ch.orellbuehler.acolyte.api.Need
import ch.orellbuehler.acolyte.api.PeopleEndpoints
import ch.orellbuehler.acolyte.api.model.AccountAddressAnswer
import ch.orellbuehler.acolyte.api.model.AccountAddressTest
import ch.orellbuehler.acolyte.api.model.AccountImportBody
import ch.orellbuehler.acolyte.api.model.AccountImportPerson
import ch.orellbuehler.acolyte.api.model.AccountImportPick
import ch.orellbuehler.acolyte.api.model.AccountImportPreview
import ch.orellbuehler.acolyte.api.model.AccountKey
import ch.orellbuehler.acolyte.api.model.AccountKeyMade
import ch.orellbuehler.acolyte.api.model.AccountKeyMake
import ch.orellbuehler.acolyte.feature.LoadStatus
import ch.orellbuehler.acolyte.feature.Phase
import ch.orellbuehler.acolyte.session.Account
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class AccountKeyScope(
    internal val wire: List<String>,
) {
    READ_WRITE(listOf("read", "write")),
    READ(listOf("read")),
    ALL(listOf("all")),
}

data class AccountKeysState(
    val status: LoadStatus = LoadStatus(),
    val keys: List<AccountKey> = emptyList(),
    val needsSignIn: Boolean = false,
    val unavailable: Boolean = false,
    val locked: Boolean = false,
    val made: AccountKeyMade? = null,
    val busy: Boolean = false,
    val revoked: String? = null,
    val error: ApiError? = null,
) {
    val open: Boolean get() = !needsSignIn && !unavailable && !locked

    val labelMax: Int get() = LABEL_MAX

    internal companion object {
        const val LABEL_MAX = 64
    }
}

class AccountKeysPresenter internal constructor(
    private val api: Api,
    private val account: () -> Account?,
    val reauth: ReauthGate,
) {
    private val mutableState = MutableStateFlow(AccountKeysState())
    private val lock = Mutex()

    val state: StateFlow<AccountKeysState> = mutableState.asStateFlow()

    suspend fun load() {
        if (mutableState.value.status.phase != Phase.READY) refresh()
    }

    suspend fun refresh() {
        lock.withLock {
            val me = account()
            if (me == null || !me.usesCookies || me.via == "api_key") {
                mutableState.update { it.copy(status = LoadStatus.ready, needsSignIn = true) }
                return
            }
            mutableState.update { it.copy(status = it.status.started(), needsSignIn = false) }
            when (val result = reauth.guard { api.result(PeopleEndpoints.keys, "mine" to 1) }) {
                is ApiResult.Ok ->
                    mutableState.update {
                        it.copy(
                            status = LoadStatus.ready,
                            unavailable = false,
                            locked = false,
                            keys =
                                result.value.keys.filter { key ->
                                    key.owner.isEmpty() &&
                                        !(me.can(Need.SETTINGS) && AI_SCOPE in key.scopes)
                                },
                        )
                    }
                is ApiResult.Failed ->
                    mutableState.update {
                        when (result.error.code) {
                            ApiErrorCode.REAUTH -> it.copy(status = LoadStatus.ready, locked = true)
                            ApiErrorCode.FORBIDDEN -> it.copy(status = LoadStatus.ready, unavailable = true)
                            else -> it.copy(status = it.status.failed(result.error))
                        }
                    }
            }
        }
    }

    fun dismissMade() {
        mutableState.update { it.copy(made = null) }
    }

    fun consume() {
        mutableState.update { it.copy(error = null, revoked = null) }
    }

    suspend fun make(
        label: String,
        scope: AccountKeyScope = AccountKeyScope.READ_WRITE,
    ) {
        val trimmed = label.trim()
        if (trimmed.isEmpty() || trimmed.length > AccountKeysState.LABEL_MAX || mutableState.value.busy) return
        mutableState.update { it.copy(busy = true, error = null) }
        when (val result = reauth.guard { api.result(PeopleEndpoints.makeKey, AccountKeyMake(trimmed, scope.wire)) }) {
            is ApiResult.Ok -> {
                mutableState.update { it.copy(busy = false, made = result.value) }
                refresh()
            }
            is ApiResult.Failed -> mutableState.update { it.copy(busy = false, error = result.error) }
        }
    }

    suspend fun revoke(key: AccountKey) {
        if (mutableState.value.busy) return
        mutableState.update { it.copy(busy = true, error = null) }
        when (val result = reauth.guard { api.result(PeopleEndpoints.revokeKey, "id" to key.id) }) {
            is ApiResult.Ok ->
                mutableState.update {
                    it.copy(
                        busy = false,
                        revoked = key.label,
                        keys = it.keys.filter { row -> row.id != key.id },
                        made = it.made?.takeIf { made -> made.id != key.id },
                    )
                }
            is ApiResult.Failed -> mutableState.update { it.copy(busy = false, error = result.error) }
        }
    }

    private companion object {
        const val AI_SCOPE = "mcp"
    }
}

data class AccountImportState(
    val people: List<AccountImportPerson> = emptyList(),
    val picked: Set<String> = emptySet(),
    val kids: Set<String> = emptySet(),
    val previewed: Boolean = false,
    val busy: Boolean = false,
    val made: List<String>? = null,
    val skipped: Int = 0,
    val error: ApiError? = null,
) {
    val importable: List<AccountImportPerson> get() = people.filter { it.linkedTo.isEmpty() }
}

class AccountImportPresenter internal constructor(
    private val api: Api,
    val reauth: ReauthGate,
    private val kind: String,
) {
    private val mutableState = MutableStateFlow(AccountImportState())

    val state: StateFlow<AccountImportState> = mutableState.asStateFlow()

    suspend fun preview(
        adminName: String,
        adminPassword: String,
    ) {
        if (mutableState.value.busy) return
        mutableState.update { it.copy(busy = true, error = null) }
        val body = if (kind == "plex") AccountImportPreview() else AccountImportPreview(adminName.trim(), adminPassword)
        when (val result = api.result(PeopleEndpoints.importPreview, body, "kind" to kind)) {
            is ApiResult.Ok -> {
                val people = result.value.people
                mutableState.update {
                    it.copy(
                        busy = false,
                        previewed = true,
                        people = people,
                        picked = people.filter { p -> p.linkedTo.isEmpty() && !p.serverAdmin }.map { p -> p.id }.toSet(),
                        kids = people.filter { p -> p.kid }.map { p -> p.id }.toSet(),
                        made = null,
                    )
                }
            }
            is ApiResult.Failed -> mutableState.update { it.copy(busy = false, error = result.error) }
        }
    }

    fun toggle(id: String) {
        mutableState.update { it.copy(picked = if (id in it.picked) it.picked - id else it.picked + id) }
    }

    fun toggleKid(id: String) {
        mutableState.update { it.copy(kids = if (id in it.kids) it.kids - id else it.kids + id) }
    }

    suspend fun import() {
        val current = mutableState.value
        if (current.busy || current.picked.isEmpty()) return
        val picks =
            current.people.filter { it.id in current.picked }.map { person ->
                val kid = person.id in current.kids
                AccountImportPick(person.id, kid, if (!kid && person.kid) true else null)
            }
        mutableState.update { it.copy(busy = true, error = null) }
        when (val result = reauth.guard { api.result(PeopleEndpoints.importPeople, AccountImportBody(picks), "kind" to kind) }) {
            is ApiResult.Ok -> mutableState.update { it.copy(busy = false, made = result.value.made, skipped = result.value.skipped) }
            is ApiResult.Failed -> mutableState.update { it.copy(busy = false, error = result.error) }
        }
    }

    suspend fun test(
        serverKind: String,
        url: String,
    ): AccountAddressAnswer? =
        when (val result = api.result(PeopleEndpoints.testAddress, AccountAddressTest(url.trim()), "kind" to serverKind)) {
            is ApiResult.Ok -> result.value
            is ApiResult.Failed -> AccountAddressAnswer(ok = false, message = result.error.message)
        }
}
