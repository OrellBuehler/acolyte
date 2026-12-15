package ch.orellbuehler.acolyte.session

import ch.orellbuehler.acolyte.api.AccountEndpoints
import ch.orellbuehler.acolyte.api.ApiClient
import ch.orellbuehler.acolyte.api.ApiError
import ch.orellbuehler.acolyte.api.ApiErrorCode
import ch.orellbuehler.acolyte.api.ApiResult
import ch.orellbuehler.acolyte.api.AuthEndpoints
import ch.orellbuehler.acolyte.api.Credentials
import ch.orellbuehler.acolyte.api.SignInExtraEndpoints
import ch.orellbuehler.acolyte.api.model.AccountEmpty
import ch.orellbuehler.acolyte.api.model.AccountPicture
import ch.orellbuehler.acolyte.api.model.AccountPlexFinish
import ch.orellbuehler.acolyte.api.model.AccountResetCode
import ch.orellbuehler.acolyte.api.model.AccountResetFinish
import ch.orellbuehler.acolyte.api.model.AccountSetupOwner
import ch.orellbuehler.acolyte.api.model.AppTokenMake
import ch.orellbuehler.acolyte.api.model.PasswordSignIn
import ch.orellbuehler.acolyte.api.model.SignInAnswer
import ch.orellbuehler.acolyte.api.model.TwoFactorSignIn
import ch.orellbuehler.acolyte.tls.CertificateInfo
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

enum class SignInStep {
    SERVER,
    CREDENTIALS,
    TWO_FACTOR,
    SETUP,
    RESET_CODE,
    RESET_PASSWORD,
    DONE,
}

enum class SignInWay(
    internal val wire: String,
    val inApp: Boolean,
) {
    PASSWORD("password", true),
    JELLYFIN("jellyfin", true),
    EMBY("emby", true),
    SILO("silo", true),
    PLEX("plex", true),
    OIDC("oidc", false),
    FORWARD_AUTH("forward_auth", false),
}

enum class SignInErrorCode {
    INVALID_ADDRESS,
    UNREACHABLE,
    TLS,
    NOT_HOLYARRS,
    NEEDS_SETUP,
    HOST_REFUSED,
    WRONG_CREDENTIALS,
    WRONG_CODE,
    SIGN_IN_ENDED,
    KEY_REJECTED,
    NOT_ALLOWED,
    WAY_OFF,
    RATE_LIMITED,
    INVALID_NAME,
    PASSWORD_SHORT,
    NAME_TAKEN,
    OWNER_EXISTS,
    PLEX_TIMEOUT,
    RESET_CODE_WRONG,
    INVITE_GONE,
    LINKED,
    COOKIE_LOST,
    SERVER,
}

data class SignInError(
    val code: SignInErrorCode,
    val message: String = "",
    val retryAfterSeconds: Int? = null,
)

data class SignInState(
    val step: SignInStep = SignInStep.SERVER,
    val serverInput: String = "",
    val serverUrl: String = "",
    val serverName: String = "",
    val ways: List<SignInWay> = emptyList(),
    val otherWays: List<SignInWay> = emptyList(),
    val userName: String = "",
    val hostRefused: String? = null,
    val minPasswordLength: Int = 8,
    val configUnmapped: Boolean = false,
    val ownerReset: Boolean = false,
    val ownerResetEnv: Boolean = false,
    val resetCodeMade: Boolean = false,
    val resetName: String = "",
    val plexUrl: String? = null,
    val discreet: Boolean = false,
    val busy: Boolean = false,
    val error: SignInError? = null,
    val certificate: CertificateInfo? = null,
) {
    val plainHttp: Boolean
        get() = step != SignInStep.SERVER && step != SignInStep.DONE && serverUrl.startsWith("http://", ignoreCase = true)
}

class SignInFlow internal constructor(
    private val sessions: SessionManager,
    private val appSignInDevice: String? = null,
) {
    private val lock = Mutex()
    private var client: ApiClient? = null
    private var ticket: String? = null
    private var pendingMethod = SignInMethod.PASSWORD
    private var promptedUrl: String? = null

    private val mutableState: MutableStateFlow<SignInState>

    init {
        val last = sessions.lastConnection()
        mutableState =
            MutableStateFlow(
                SignInState(
                    serverInput = last.server?.let { ServerAddress.displayName(it) }.orEmpty(),
                    userName = last.userName.takeUnless { last.discreet }.orEmpty(),
                    discreet = last.discreet,
                ),
            )
    }

    val state: StateFlow<SignInState> = mutableState.asStateFlow()

    suspend fun connect(address: String) {
        attempt {
            val candidates = ServerAddress.keepKnownScheme(ServerAddress.candidates(address), sessions.knownServer())
            probeServer(candidates, address.trim())
        }
    }

    private suspend fun probeServer(
        candidates: List<String>,
        input: String,
    ) {
        if (candidates.isEmpty()) {
            fail(SignInError(SignInErrorCode.INVALID_ADDRESS))
            return
        }
        promptedUrl = null
        mutableState.update { it.copy(serverInput = input) }
        var best: ApiError? = null
        for (url in candidates) {
            val probe = sessions.newClient(url, Credentials())
            when (val result = probe.result(AuthEndpoints.state)) {
                is ApiResult.Ok -> {
                    val answer = result.value
                    when {
                        answer.ways.isEmpty() -> best = better(best, ApiError(ApiErrorCode.INVALID_RESPONSE, 200))
                        answer.needsSetup -> {
                            replaceClient(probe)
                            mutableState.update {
                                it.copy(
                                    step = SignInStep.SETUP,
                                    serverUrl = url,
                                    serverName = ServerAddress.displayName(url),
                                    minPasswordLength = answer.minPasswordLength,
                                    configUnmapped = answer.configUnmapped,
                                    hostRefused = answer.hostRefused?.takeIf { refused -> refused.isNotBlank() },
                                    discreet = false,
                                    busy = false,
                                    error = null,
                                )
                            }
                            return
                        }
                        else -> {
                            replaceClient(probe)
                            val discreet = answer.discreetSignin && !answer.setupOpen
                            val ways = answer.ways.mapNotNull { wire -> SignInWay.entries.firstOrNull { it.wire == wire } }
                            mutableState.update {
                                it.copy(
                                    step = SignInStep.CREDENTIALS,
                                    serverUrl = url,
                                    serverName = ServerAddress.displayName(url),
                                    ways = ways.filter { way -> way.inApp }.ifEmpty { listOf(SignInWay.PASSWORD) },
                                    otherWays = ways.filterNot { way -> way.inApp },
                                    hostRefused = answer.hostRefused?.takeIf { refused -> refused.isNotBlank() },
                                    minPasswordLength = answer.minPasswordLength,
                                    ownerReset = answer.ownerReset,
                                    ownerResetEnv = answer.ownerResetEnv,
                                    discreet = discreet,
                                    userName = if (discreet) "" else it.userName,
                                    busy = false,
                                    error = null,
                                )
                            }
                            return
                        }
                    }
                }
                is ApiResult.Failed -> {
                    best = better(best, result.error)
                    if (result.error.certificate != null) {
                        probe.close()
                        promptedUrl = url
                        fail(serverError(result.error), result.error.certificate)
                        return
                    }
                }
            }
            probe.close()
        }
        fail(serverError(best), best?.certificate)
    }

    suspend fun trustCertificate(sha256: String) {
        val info = mutableState.value.certificate ?: return
        if (info.sha256 != sha256 || !info.canTrust) return
        val url = promptedUrl ?: return
        sessions.trustForSignIn(info)
        mutableState.update { it.copy(certificate = null, error = null) }
        attempt { probeServer(listOf(url), mutableState.value.serverInput) }
    }

    fun declineCertificate(sha256: String) {
        if (mutableState.value.certificate?.sha256 != sha256) return
        promptedUrl = null
        sessions.trustForSignIn(null)
        mutableState.update { it.copy(certificate = null) }
    }

    suspend fun forgetServer() {
        val info = mutableState.value.certificate ?: return
        promptedUrl = null
        sessions.forgetOrigin(info.host, info.port)
        replaceClient(null)
        mutableState.update { it.copy(certificate = null, error = null, step = SignInStep.SERVER) }
    }

    suspend fun signIn(
        name: String,
        password: String,
        way: SignInWay = SignInWay.PASSWORD,
    ) {
        attempt {
            val current = client ?: return@attempt
            val body = PasswordSignIn(name.trim(), password)
            mutableState.update { it.copy(userName = if (it.discreet) "" else name.trim()) }
            val result =
                when (way) {
                    SignInWay.JELLYFIN, SignInWay.EMBY, SignInWay.SILO ->
                        current.result(AuthEndpoints.mediaServerLogin, body, "kind" to way.wire)
                    else -> current.result(AuthEndpoints.login, body)
                }
            pendingMethod = if (way == SignInWay.PASSWORD) SignInMethod.PASSWORD else SignInMethod.MEDIA_SERVER
            handleAnswer(current, result)
        }
    }

    suspend fun verify(code: String) {
        attempt {
            val current = client ?: return@attempt
            val pending = ticket ?: return@attempt
            val cleaned = code.trim().replace(" ", "")
            handleAnswer(current, current.result(AuthEndpoints.twoFactor, TwoFactorSignIn(pending, cleaned)))
        }
    }

    suspend fun useApiKey(key: String) {
        attempt {
            val url = mutableState.value.serverUrl.ifEmpty { return@attempt }
            val trimmed = key.trim()
            if (trimmed.isEmpty()) {
                fail(SignInError(SignInErrorCode.KEY_REJECTED))
                return@attempt
            }
            val keyed = sessions.newClient(url, Credentials(apiKey = trimmed))
            val discreet = mutableState.value.discreet
            val stored = StoredConnection(baseUrl = url, method = SignInMethod.API_KEY, apiKey = trimmed, discreet = discreet)
            val error = sessions.establish(keyed, stored)
            if (error == null) {
                replaceClient(null)
                mutableState.update { it.copy(step = SignInStep.DONE, busy = false, error = null) }
            } else {
                keyed.close()
                fail(
                    when (error.code) {
                        ApiErrorCode.UNAUTHORIZED -> SignInError(SignInErrorCode.KEY_REJECTED, error.message)
                        ApiErrorCode.FORBIDDEN -> SignInError(SignInErrorCode.NOT_ALLOWED, error.message)
                        else -> serverError(error)
                    },
                )
            }
        }
    }

    suspend fun createOwner(
        name: String,
        displayName: String,
        password: String,
        picture: ByteArray? = null,
    ) {
        attempt {
            val current = client ?: return@attempt
            val minimum = mutableState.value.minPasswordLength
            val trimmed = name.trim()
            when {
                !AccountRules.validName(trimmed) -> return@attempt fail(SignInError(SignInErrorCode.INVALID_NAME))
                !AccountRules.validPassword(password, minimum) -> return@attempt fail(SignInError(SignInErrorCode.PASSWORD_SHORT))
            }
            mutableState.update { it.copy(userName = trimmed) }
            pendingMethod = SignInMethod.PASSWORD
            val body = AccountSetupOwner(trimmed, password, displayName.trim().ifEmpty { trimmed })
            handleAnswer(current, current.result(SignInExtraEndpoints.setup, body), appSignIn = false)
            if (picture != null && mutableState.value.step == SignInStep.DONE) {
                sessions.client?.result(AccountEndpoints.avatarPut, AccountPicture(picture, "image/jpeg"))
            }
        }
    }

    suspend fun signInWithPlex() {
        attempt {
            val current = client ?: return@attempt
            val started =
                when (val result = current.result(SignInExtraEndpoints.plexStart)) {
                    is ApiResult.Ok -> result.value
                    is ApiResult.Failed -> return@attempt fail(plexError(result.error))
                }
            pendingMethod = SignInMethod.MEDIA_SERVER
            mutableState.update { it.copy(plexUrl = started.authUrl) }
            try {
                repeat(PLEX_POLLS) {
                    delay(PLEX_POLL_MILLIS)
                    when (val result = current.result(SignInExtraEndpoints.plexFinish, AccountPlexFinish(started.id))) {
                        is ApiResult.Ok -> {
                            if (!result.value.waiting) {
                                handleAnswer(current, result)
                                return@attempt
                            }
                        }
                        is ApiResult.Failed -> {
                            if (result.error.code != ApiErrorCode.RATE_LIMITED) {
                                handleAnswer(current, result)
                                return@attempt
                            }
                        }
                    }
                }
                fail(SignInError(SignInErrorCode.PLEX_TIMEOUT))
            } finally {
                mutableState.update { it.copy(plexUrl = null) }
            }
        }
    }

    fun startReset() {
        val current = mutableState.value
        if (current.step != SignInStep.CREDENTIALS || !current.ownerReset) return
        mutableState.update {
            it.copy(step = SignInStep.RESET_CODE, error = null, resetCodeMade = it.ownerResetEnv, resetName = "")
        }
    }

    suspend fun makeResetCode() {
        attempt {
            val current = client ?: return@attempt
            when (val result = current.result(SignInExtraEndpoints.resetCode, AccountEmpty())) {
                is ApiResult.Ok -> mutableState.update { it.copy(resetCodeMade = true) }
                is ApiResult.Failed -> fail(serverError(result.error))
            }
        }
    }

    suspend fun checkResetCode(code: String) {
        attempt {
            val current = client ?: return@attempt
            when (val result = current.result(SignInExtraEndpoints.resetCheck, AccountResetCode(code.trim()))) {
                is ApiResult.Ok -> mutableState.update { it.copy(step = SignInStep.RESET_PASSWORD, resetName = result.value.name) }
                is ApiResult.Failed -> fail(resetError(result.error))
            }
        }
    }

    suspend fun finishReset(
        code: String,
        name: String,
        password: String,
    ) {
        attempt {
            val current = client ?: return@attempt
            val trimmed = name.trim()
            when {
                !AccountRules.validName(trimmed) -> return@attempt fail(SignInError(SignInErrorCode.INVALID_NAME))
                !AccountRules.validPassword(password, mutableState.value.minPasswordLength) ->
                    return@attempt fail(SignInError(SignInErrorCode.PASSWORD_SHORT))
            }
            when (val result = current.result(SignInExtraEndpoints.resetFinish, AccountResetFinish(code.trim(), trimmed, password))) {
                is ApiResult.Ok -> {
                    mutableState.update { it.copy(userName = trimmed, step = SignInStep.CREDENTIALS) }
                    pendingMethod = SignInMethod.PASSWORD
                    handleAnswer(current, current.result(AuthEndpoints.login, PasswordSignIn(trimmed, password)), appSignIn = false)
                }
                is ApiResult.Failed -> fail(resetError(result.error))
            }
        }
    }

    fun back() {
        val step = mutableState.value.step
        if (mutableState.value.busy) return
        when (step) {
            SignInStep.TWO_FACTOR -> {
                ticket = null
                mutableState.update { it.copy(step = SignInStep.CREDENTIALS, error = null) }
            }
            SignInStep.CREDENTIALS, SignInStep.SETUP -> {
                replaceClient(null)
                mutableState.update { it.copy(step = SignInStep.SERVER, error = null) }
            }
            SignInStep.RESET_CODE, SignInStep.RESET_PASSWORD -> {
                mutableState.update { it.copy(step = SignInStep.CREDENTIALS, error = null, resetCodeMade = false, resetName = "") }
            }
            else -> Unit
        }
    }

    fun clearError() {
        mutableState.update { it.copy(error = null) }
    }

    fun close() {
        replaceClient(null)
    }

    private suspend inline fun attempt(crossinline block: suspend () -> Unit) {
        if (!lock.tryLock()) return
        try {
            promptedUrl = null
            mutableState.update { it.copy(busy = true, error = null, certificate = null) }
            block()
        } finally {
            mutableState.update { it.copy(busy = false) }
            lock.unlock()
        }
    }

    private suspend fun handleAnswer(
        current: ApiClient,
        result: ApiResult<SignInAnswer>,
        appSignIn: Boolean = true,
    ) {
        when (result) {
            is ApiResult.Ok -> {
                val answer = result.value
                if (answer.twoFactor && answer.ticket.isNotEmpty()) {
                    ticket = answer.ticket
                    mutableState.update { it.copy(step = SignInStep.TWO_FACTOR) }
                    return
                }
                current.credentials.csrf = answer.csrf
                val discreet = mutableState.value.discreet
                val connection =
                    StoredConnection(
                        baseUrl = current.baseUrl,
                        userName = if (discreet) "" else answer.name.ifEmpty { mutableState.value.userName },
                        method = pendingMethod,
                        discreet = discreet,
                    )
                val device = appSignInDevice?.takeIf { appSignIn }
                if (device != null && switchToAppSignIn(current, connection, device)) {
                    client = null
                    ticket = null
                    mutableState.update { it.copy(step = SignInStep.DONE, error = null) }
                    return
                }
                val error = sessions.establish(current, connection)
                if (error == null) {
                    client = null
                    ticket = null
                    mutableState.update { it.copy(step = SignInStep.DONE, error = null) }
                } else if (error.code == ApiErrorCode.UNAUTHORIZED) {
                    fail(SignInError(SignInErrorCode.COOKIE_LOST, error.message))
                } else {
                    fail(serverError(error))
                }
            }
            is ApiResult.Failed -> {
                val error = result.error
                val inTwoFactor = mutableState.value.step == SignInStep.TWO_FACTOR
                val code =
                    when {
                        error.code == ApiErrorCode.RATE_LIMITED -> SignInErrorCode.RATE_LIMITED
                        (error.code == ApiErrorCode.UNAUTHORIZED || error.code == ApiErrorCode.NOT_FOUND) &&
                            error.message.contains("ended") -> SignInErrorCode.SIGN_IN_ENDED
                        error.code == ApiErrorCode.CONFLICT && error.message.contains("owner") -> SignInErrorCode.OWNER_EXISTS
                        error.code == ApiErrorCode.CONFLICT && error.message.contains("taken") -> SignInErrorCode.NAME_TAKEN
                        error.code == ApiErrorCode.UNAUTHORIZED && inTwoFactor -> SignInErrorCode.WRONG_CODE
                        error.code == ApiErrorCode.UNAUTHORIZED -> SignInErrorCode.WRONG_CREDENTIALS
                        error.code == ApiErrorCode.FORBIDDEN && error.message.contains("host", ignoreCase = true) ->
                            SignInErrorCode.HOST_REFUSED
                        error.code == ApiErrorCode.FORBIDDEN -> SignInErrorCode.NOT_ALLOWED
                        error.code == ApiErrorCode.NOT_FOUND -> SignInErrorCode.WAY_OFF
                        else -> null
                    }
                if (code == SignInErrorCode.SIGN_IN_ENDED && mutableState.value.step == SignInStep.TWO_FACTOR) {
                    ticket = null
                    mutableState.update { it.copy(step = SignInStep.CREDENTIALS) }
                }
                if (error.certificate != null) promptedUrl = current.baseUrl
                fail(code?.let { SignInError(it, error.message, error.retryAfterSeconds) } ?: serverError(error), error.certificate)
            }
        }
    }

    private suspend fun switchToAppSignIn(
        cookieClient: ApiClient,
        connection: StoredConnection,
        device: String,
    ): Boolean {
        val made =
            when (val result = cookieClient.result(AccountEndpoints.makeAppToken, AppTokenMake(device))) {
                is ApiResult.Ok -> result.value.takeIf { it.token.isNotEmpty() } ?: return false
                is ApiResult.Failed -> return false
            }
        val keyed = sessions.newClient(connection.baseUrl, Credentials(apiKey = made.token))
        val stored = connection.copy(method = SignInMethod.API_KEY, apiKey = made.token, appSignIn = true)
        if (sessions.establish(keyed, stored) != null) {
            keyed.close()
            withContext(NonCancellable) { cookieClient.result(AccountEndpoints.removeAppToken, "tid" to made.id) }
            return false
        }
        withContext(NonCancellable) { cookieClient.result(AuthEndpoints.logout) }
        cookieClient.close()
        return true
    }

    private fun plexError(error: ApiError): SignInError =
        when {
            error.code == ApiErrorCode.NOT_FOUND -> SignInError(SignInErrorCode.WAY_OFF, error.message)
            error.code == ApiErrorCode.RATE_LIMITED -> SignInError(SignInErrorCode.RATE_LIMITED, error.message, error.retryAfterSeconds)
            else -> serverError(error)
        }

    private fun resetError(error: ApiError): SignInError =
        when (error.code) {
            ApiErrorCode.UNAUTHORIZED -> SignInError(SignInErrorCode.RESET_CODE_WRONG, error.message)
            else -> serverError(error)
        }

    private fun fail(
        error: SignInError,
        certificate: CertificateInfo? = null,
    ) {
        mutableState.update { it.copy(error = error, certificate = certificate) }
    }

    private fun replaceClient(next: ApiClient?) {
        val previous = client
        client = next
        if (next == null) sessions.trustForSignIn(null)
        if (previous != null && previous !== next) previous.close()
    }

    private fun better(
        current: ApiError?,
        next: ApiError,
    ): ApiError {
        if (current == null) return next

        fun rank(error: ApiError) =
            when {
                error.status > 0 -> 3
                error.code == ApiErrorCode.TLS -> 2
                error.code == ApiErrorCode.TIMEOUT -> 1
                else -> 0
            }
        return if (rank(next) > rank(current)) next else current
    }

    private fun serverError(error: ApiError?): SignInError {
        error ?: return SignInError(SignInErrorCode.UNREACHABLE)
        val code =
            when {
                error.code == ApiErrorCode.TLS -> SignInErrorCode.TLS
                error.code == ApiErrorCode.OFFLINE || error.code == ApiErrorCode.TIMEOUT -> SignInErrorCode.UNREACHABLE
                error.code == ApiErrorCode.FORBIDDEN && error.message.contains("host", ignoreCase = true) -> SignInErrorCode.HOST_REFUSED
                error.code == ApiErrorCode.FORBIDDEN -> SignInErrorCode.NOT_ALLOWED
                error.code == ApiErrorCode.RATE_LIMITED -> SignInErrorCode.RATE_LIMITED
                error.code == ApiErrorCode.NOT_FOUND ||
                    error.code == ApiErrorCode.INVALID_RESPONSE ||
                    error.code == ApiErrorCode.BAD_REQUEST ->
                    SignInErrorCode.NOT_HOLYARRS
                else -> SignInErrorCode.SERVER
            }
        return SignInError(code, error.message, error.retryAfterSeconds)
    }

    private companion object {
        const val PLEX_POLL_MILLIS = 2_000L
        const val PLEX_POLLS = 270
    }
}
