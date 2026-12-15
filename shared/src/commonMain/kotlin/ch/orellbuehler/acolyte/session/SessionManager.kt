package ch.orellbuehler.acolyte.session

import ch.orellbuehler.acolyte.api.Api
import ch.orellbuehler.acolyte.api.ApiClient
import ch.orellbuehler.acolyte.api.ApiError
import ch.orellbuehler.acolyte.api.ApiErrorCode
import ch.orellbuehler.acolyte.api.ApiException
import ch.orellbuehler.acolyte.api.ApiJson
import ch.orellbuehler.acolyte.api.ApiResult
import ch.orellbuehler.acolyte.api.AppEndpoints
import ch.orellbuehler.acolyte.api.AuthEndpoints
import ch.orellbuehler.acolyte.api.Credentials
import ch.orellbuehler.acolyte.api.SessionCookies
import ch.orellbuehler.acolyte.api.StoredCookie
import ch.orellbuehler.acolyte.api.model.Parts
import ch.orellbuehler.acolyte.api.model.Reauth
import ch.orellbuehler.acolyte.api.valueOrNull
import ch.orellbuehler.acolyte.live.LiveEvent
import ch.orellbuehler.acolyte.live.LiveStatus
import ch.orellbuehler.acolyte.live.LiveUpdates
import ch.orellbuehler.acolyte.tls.CertificateInfo
import ch.orellbuehler.acolyte.tls.TlsTrust
import io.ktor.client.engine.HttpClientEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlin.concurrent.Volatile
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

sealed class SessionState {
    data object Restoring : SessionState()

    data class SignedOut(
        val lastServerUrl: String?,
        val lastUserName: String?,
        val expired: Boolean,
    ) : SessionState()

    data class SignedIn(
        val account: Account,
    ) : SessionState()
}

@Serializable
internal data class StoredConnection(
    val baseUrl: String,
    val userName: String = "",
    val method: SignInMethod = SignInMethod.PASSWORD,
    val apiKey: String? = null,
    val cookies: List<StoredCookie> = emptyList(),
    val csrf: String? = null,
    val account: AccountSnapshot? = null,
    val pin: CertificateInfo? = null,
    val validated: Boolean = false,
    val discreet: Boolean = false,
    val appSignIn: Boolean = false,
) {
    val hasCredentials: Boolean get() = apiKey != null || cookies.any { it.name.startsWith(SessionCookies.SESSION_COOKIE) }

    fun signedOut(): StoredConnection =
        StoredConnection(baseUrl = baseUrl, userName = userName, method = method, pin = pin, validated = validated, discreet = discreet)
}

internal data class LastConnection(
    val server: String?,
    val userName: String?,
    val discreet: Boolean,
)

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalAtomicApi::class)
class SessionManager internal constructor(
    private val store: SecureStore,
    private val engineFactory: () -> HttpClientEngine,
    private val appVersion: String,
    private val scope: CoroutineScope,
    private val trust: TlsTrust = TlsTrust(),
) {
    private class Active(
        val client: ApiClient,
        connection: StoredConnection,
        val live: LiveUpdates,
    ) {
        private val stored = AtomicReference(connection)

        var connection: StoredConnection
            get() = stored.load()
            set(value) = stored.store(value)

        inline fun change(block: (StoredConnection) -> StoredConnection) {
            while (true) {
                val current = stored.load()
                if (stored.compareAndSet(current, block(current))) return
            }
        }
    }

    private val mutableState = MutableStateFlow<SessionState>(SessionState.Restoring)
    private val active = MutableStateFlow<Active?>(null)
    private val lock = Mutex()
    private val mutableCertificate = MutableStateFlow<CertificateInfo?>(null)
    private val mutablePin = MutableStateFlow<CertificateInfo?>(null)

    @Volatile
    private var dismissed: List<String> = emptyList()

    val state: StateFlow<SessionState> = mutableState.asStateFlow()

    val certificate: StateFlow<CertificateInfo?> = mutableCertificate.asStateFlow()

    val trustedCertificate: StateFlow<CertificateInfo?> = mutablePin.asStateFlow()

    val account: Account? get() = (mutableState.value as? SessionState.SignedIn)?.account

    val liveStatus: StateFlow<LiveStatus> =
        active
            .flatMapLatest { it?.live?.status ?: flowOf(LiveStatus.OFF) }
            .stateIn(scope, SharingStarted.Eagerly, LiveStatus.OFF)

    internal val liveEvents: Flow<LiveEvent> = active.flatMapLatest { it?.live?.events ?: emptyFlow() }

    internal val api: Api = Api({ active.value?.client }, liveEvents)

    internal val client: ApiClient? get() = active.value?.client

    suspend fun restore() {
        lock.withLock {
            if (mutableState.value !is SessionState.Restoring) return
            val stored = load()
            applyStored(stored)
            if (stored == null || !stored.hasCredentials) {
                mutableState.value = SessionState.SignedOut(stored?.baseUrl, stored?.userName, expired = false)
                return
            }
            activate(stored)
            stored.account?.let {
                mutableState.value =
                    SessionState.SignedIn(Account.from(stored.baseUrl, stored.method, it, stored.appSignIn))
            }
        }
        val error = refresh()
        if (error != null && mutableState.value is SessionState.Restoring) {
            lock.withLock {
                val current = active.value
                end(current)
                mutableState.value = SessionState.SignedOut(current?.connection?.baseUrl, current?.connection?.userName, expired = false)
            }
        }
    }

    suspend fun refresh(): ApiError? {
        val current = active.value ?: return null
        return when (val result = bootstrap(current.client, current.connection.appSignIn)) {
            is BootResult.Ok -> {
                lock.withLock {
                    if (active.value !== current) return null
                    if (result.snapshot.me.csrf
                            .isNotEmpty()
                    ) {
                        current.client.credentials.csrf = result.snapshot.me.csrf
                    }
                    current.change { it.copy(account = result.snapshot) }
                    persist(current)
                    mutableState.value =
                        SessionState.SignedIn(
                            Account.from(
                                current.connection.baseUrl,
                                current.connection.method,
                                result.snapshot,
                                current.connection.appSignIn,
                            ),
                        )
                }
                null
            }
            is BootResult.Failed -> {
                if (result.error.code == ApiErrorCode.UNAUTHORIZED) expire(current)
                result.error
            }
        }
    }

    suspend fun reauth(
        password: String,
        code: String? = null,
    ): ApiError? {
        val current = active.value ?: return ApiError(ApiErrorCode.UNAUTHORIZED, 401)
        return when (val result = current.client.result(AuthEndpoints.reauth, Reauth(password, code?.trim()?.ifEmpty { null }))) {
            is ApiResult.Ok -> {
                if (result.value.csrf.isNotEmpty()) current.client.credentials.csrf = result.value.csrf
                null
            }
            is ApiResult.Failed -> result.error
        }
    }

    suspend fun trustCertificate(sha256: String): Boolean {
        lock.withLock {
            val info = mutableCertificate.value ?: return false
            if (info.sha256 != sha256 || !info.canTrust) return false
            val current = active.value ?: return false
            if (TlsTrust.originOf(current.connection.baseUrl) != info.host to info.port) {
                mutableCertificate.value = null
                return false
            }
            val pin = info.pinToStore()
            applyPin(pin)
            current.change { it.copy(pin = pin) }
            persist(current)
            dismissed = emptyList()
            mutableCertificate.value = null
            reconnect(current)
        }
        refresh()
        return true
    }

    fun dismissCertificate(sha256: String) {
        val info = mutableCertificate.value ?: return
        if (info.sha256 != sha256) return
        dismissed = (dismissed + info.sha256).takeLast(MAX_DISMISSED)
        mutableCertificate.value = null
    }

    suspend fun removeCertificateTrust() {
        lock.withLock {
            val current = active.value
            applyPin(null)
            dismissed = emptyList()
            if (current != null) {
                current.change { it.copy(pin = null) }
                persist(current)
                reconnect(current)
            } else {
                load()?.let { save(it.copy(pin = null)) }
            }
        }
        refresh()
    }

    suspend fun forgetServer() {
        val connection = active.value?.connection ?: load()
        val (host, port) = connection?.let { TlsTrust.originOf(it.baseUrl) } ?: return
        forgetOrigin(host, port)
    }

    internal suspend fun forgetOrigin(
        host: String,
        port: Int,
    ) {
        lock.withLock {
            trust.forget(host, port)
            trust.setPendingPin(null)
            val current = active.value
            val connection = current?.connection ?: load()
            if (connection != null && TlsTrust.originOf(connection.baseUrl) == TlsTrust.normalizeHost(host) to port) {
                end(current)
                applyPin(null)
                dismissed = emptyList()
                save(
                    StoredConnection(
                        baseUrl = connection.baseUrl,
                        userName = connection.userName,
                        method = connection.method,
                        discreet = connection.discreet,
                    ),
                )
                mutableState.value = SessionState.SignedOut(connection.baseUrl, connection.userName, expired = false)
            }
            mutableCertificate.value = null
        }
    }

    suspend fun signOut() {
        val current = active.value
        if (current != null && current.connection.apiKey == null) {
            withContext(NonCancellable) { current.client.result(AuthEndpoints.logout) }
        }
        lock.withLock {
            val connection = current?.connection ?: load()
            end(current)
            connection?.let { save(it.signedOut()) }
            mutableState.value = SessionState.SignedOut(connection?.baseUrl, connection?.userName, expired = false)
        }
    }

    internal fun newClient(
        baseUrl: String,
        credentials: Credentials,
    ): ApiClient = ApiClient(baseUrl, credentials, engineFactory(), appVersion, trust = trust)

    internal fun trustForSignIn(info: CertificateInfo?) {
        if (info == null) {
            trust.setPendingPin(null)
            return
        }
        val pin = info.pinToStore()
        if (pin != null) {
            trust.setPendingPin(pin)
            return
        }
        trust.clearPin(info.host, info.port)
        trust.setPendingPin(null)
        if (mutablePin.value?.let { it.host == info.host && it.port == info.port } == true) mutablePin.value = null
    }

    internal suspend fun establish(
        client: ApiClient,
        connection: StoredConnection,
    ): ApiError? {
        val snapshot =
            when (val result = bootstrap(client, connection.appSignIn)) {
                is BootResult.Ok -> result.snapshot
                is BootResult.Failed -> return result.error
            }
        lock.withLock {
            end(active.value)
            if (snapshot.me.csrf.isNotEmpty()) client.credentials.csrf = snapshot.me.csrf
            val pin = trust.pinForUrl(connection.baseUrl)
            val stored =
                connection.copy(
                    cookies = client.credentials.cookies.snapshot(),
                    csrf = client.credentials.csrf,
                    account = snapshot,
                    pin = pin,
                    validated = trust.isValidatedUrl(connection.baseUrl),
                )
            val next = Active(client, stored, LiveUpdates(client, scope))
            wire(next)
            active.value = next
            applyPin(pin)
            trust.setAnchor(TlsTrust.originOf(stored.baseUrl))
            trust.setPendingPin(null)
            dismissed = emptyList()
            save(stored)
            mutableState.value = SessionState.SignedIn(Account.from(stored.baseUrl, stored.method, snapshot, stored.appSignIn))
        }
        return null
    }

    internal fun knownServer(): String? = active.value?.connection?.baseUrl ?: load()?.baseUrl

    internal fun lastConnection(): LastConnection {
        val stored = load()
        if (active.value == null) applyStored(stored)
        return LastConnection(stored?.baseUrl, stored?.userName, stored?.discreet == true)
    }

    private fun activate(stored: StoredConnection) {
        val credentials = Credentials(stored.apiKey, SessionCookies(stored.cookies), stored.csrf)
        val client = newClient(stored.baseUrl, credentials)
        val next = Active(client, stored, LiveUpdates(client, scope))
        wire(next)
        active.value = next
    }

    private fun wire(target: Active) {
        target.client.credentials.onChange = { persist(target) }
        target.client.onUnauthorized = { scope.launch { expire(target) } }
        target.client.onCertificate = { info -> raise(target, info) }
    }

    private fun raise(
        target: Active,
        info: CertificateInfo,
    ) {
        if (active.value !== target || info.sha256 in dismissed) return
        mutableCertificate.compareAndSet(null, info)
    }

    private fun applyPin(pin: CertificateInfo?) {
        trust.setServerPin(pin)
        mutablePin.value = pin
    }

    private fun applyStored(stored: StoredConnection?) {
        applyPin(stored?.pin)
        val origin = stored?.let { TlsTrust.originOf(it.baseUrl) }
        trust.setAnchor(origin)
        if (stored?.validated == true) trust.rememberValidated(origin)
    }

    private fun reconnect(current: Active) {
        end(current)
        activate(current.connection)
    }

    private suspend fun expire(target: Active) {
        lock.withLock {
            if (active.value !== target) return
            end(target)
            save(target.connection.signedOut())
            mutableState.value = SessionState.SignedOut(target.connection.baseUrl, target.connection.userName, expired = true)
        }
    }

    private fun end(target: Active?) {
        target ?: return
        target.client.credentials.onChange = {}
        target.client.onUnauthorized = {}
        target.client.onCertificate = {}
        mutableCertificate.value = null
        if (active.value === target) active.value = null
        target.client.close()
    }

    private fun persist(target: Active) {
        if (active.value !== target && mutableState.value !is SessionState.Restoring) return
        val credentials = target.client.credentials
        target.change {
            it.copy(
                cookies = credentials.cookies.snapshot(),
                csrf = credentials.csrf,
                validated = it.validated || trust.isValidatedUrl(it.baseUrl),
            )
        }
        while (true) {
            val snapshot = target.connection
            save(snapshot)
            if (target.connection === snapshot) return
        }
    }

    private fun load(): StoredConnection? =
        store.read(KEY)?.let {
            try {
                ApiJson.lenient.decodeFromString(StoredConnection.serializer(), it)
            } catch (e: IllegalArgumentException) {
                null
            }
        }

    private fun save(connection: StoredConnection) {
        store.write(KEY, ApiJson.lenient.encodeToString(StoredConnection.serializer(), connection))
    }

    private sealed interface BootResult {
        data class Ok(
            val snapshot: AccountSnapshot,
        ) : BootResult

        data class Failed(
            val error: ApiError,
        ) : BootResult
    }

    private suspend fun bootstrap(
        client: ApiClient,
        appSignIn: Boolean,
    ): BootResult =
        try {
            coroutineScope {
                val parts = async { client.result(AppEndpoints.parts).valueOrNull() ?: Parts() }
                val profile = async { client.result(AppEndpoints.profile).valueOrNull() }
                val me = client.call(AuthEndpoints.me)
                val version =
                    if (!appSignIn &&
                        (me.role == "owner" || "settings" in me.perms)
                    ) {
                        client.result(AppEndpoints.about).valueOrNull()?.version
                    } else {
                        null
                    }
                BootResult.Ok(AccountSnapshot(me, parts.await(), profile.await(), version))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            BootResult.Failed(e.error)
        }

    private companion object {
        const val KEY = "connection"
        const val MAX_DISMISSED = 16
    }
}
