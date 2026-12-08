package ch.orellbuehler.acolyte.api

import ch.orellbuehler.acolyte.tls.CertificateInfo
import ch.orellbuehler.acolyte.tls.TlsTrust
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.UserAgent
import io.ktor.client.plugins.cookies.HttpCookies
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.accept
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpReceivePipeline
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.content.ByteArrayContent
import io.ktor.http.content.OutgoingContent
import io.ktor.http.content.TextContent
import io.ktor.util.AttributeKey
import io.ktor.util.pipeline.PipelinePhase
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.readAvailable
import io.ktor.utils.io.readLine
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlin.concurrent.Volatile

internal class Credentials(
    val apiKey: String? = null,
    val cookies: SessionCookies = SessionCookies(),
    csrf: String? = null,
) {
    @Volatile
    var csrf: String? = csrf
        set(value) {
            if (field == value) return
            field = value
            onChange()
        }

    @Volatile
    var onChange: () -> Unit = {}

    init {
        cookies.onChange = { onChange() }
    }

    val isSignedIn: Boolean get() = apiKey != null || cookies.hasSession()
}

internal class ApiClient(
    val baseUrl: String,
    val credentials: Credentials,
    private val engine: HttpClientEngine,
    appVersion: String = "dev",
    private val json: Json = ApiJson.lenient,
    private val language: () -> String = ::deviceLanguage,
    private val trust: TlsTrust? = null,
) {
    @Volatile
    var onUnauthorized: () -> Unit = {}

    @Volatile
    var onCertificate: (CertificateInfo) -> Unit = {}

    private val origin: Pair<String, Int>? = TlsTrust.originOf(baseUrl)

    private val http =
        HttpClient(engine) {
            expectSuccess = false
            install(HttpTimeout) {
                connectTimeoutMillis = 10_000
                requestTimeoutMillis = 30_000
                socketTimeoutMillis = 20_000
            }
            install(HttpCookies) {
                storage = credentials.cookies
            }
            install(UserAgent) {
                agent = "Acolyte/$appVersion ($platformName)"
            }
        }

    init {
        http.receivePipeline.insertPhaseBefore(HttpReceivePipeline.Before, HEADERS_RECEIVED)
        http.receivePipeline.intercept(HEADERS_RECEIVED) { response ->
            response.call.request.attributes
                .getOrNull(ATTEMPT)
                ?.connected = true
        }
    }

    suspend fun <R> call(
        endpoint: Endpoint<Unit, R>,
        vararg params: Pair<String, Any?>,
    ): R = execute(endpoint, null, params.toMap(), retried = false)

    suspend fun <B, R> call(
        endpoint: Endpoint<B, R>,
        body: B,
        vararg params: Pair<String, Any?>,
    ): R = execute(endpoint, body, params.toMap(), retried = false)

    suspend fun <R> result(
        endpoint: Endpoint<Unit, R>,
        vararg params: Pair<String, Any?>,
    ): ApiResult<R> = capture { execute(endpoint, null, params.toMap(), retried = false) }

    suspend fun <B, R> result(
        endpoint: Endpoint<B, R>,
        body: B,
        vararg params: Pair<String, Any?>,
    ): ApiResult<R> = capture { execute(endpoint, body, params.toMap(), retried = false) }

    suspend fun download(
        endpoint: Endpoint<Unit, Unit>,
        fallbackName: String,
        vararg params: Pair<String, Any?>,
    ): ApiResult<TransferredFile> = capture { transfer(endpoint, fallbackName, params.toMap()) }

    suspend fun probe(
        endpoint: Endpoint<Unit, Unit>,
        vararg params: Pair<String, Any?>,
    ): ApiResult<Unit> =
        capture {
            val url = endpoint.url(baseUrl, params.toMap())
            val attempt = newAttempt()
            try {
                http
                    .prepareRequest(url) {
                        attributes.put(ATTEMPT, attempt)
                        method = endpoint.method
                        accept(ContentType.Any)
                        header(HttpHeaders.Range, "bytes=1-1")
                        authenticate(false)
                    }.execute { response ->
                        val status = response.status.value
                        if (status !in 200..299 &&
                            status != RANGE_NOT_SATISFIABLE
                        ) {
                            throw failure(response, response.bodyAsText(), endpoint.path)
                        }
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                throw e
            } catch (e: Throwable) {
                throw transportFailure(e, attempt)
            }
        }

    suspend fun <R> upload(
        endpoint: Endpoint<Unit, R>,
        path: String,
        vararg params: Pair<String, Any?>,
    ): ApiResult<R> = capture { send(endpoint, path, params.toMap()) }

    suspend fun text(
        endpoint: Endpoint<Unit, *>,
        vararg params: Pair<String, Any?>,
    ): ApiResult<String> =
        capture {
            val url = endpoint.url(baseUrl, params.toMap())
            val response: HttpResponse
            val text: String
            val attempt = newAttempt()
            try {
                response =
                    http.request(url) {
                        attributes.put(ATTEMPT, attempt)
                        method = endpoint.method
                        accept(ContentType.Any)
                        authenticate(false)
                    }
                text = response.bodyAsText()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                throw transportFailure(e, attempt)
            }
            if (response.status.value !in 200..299) throw failure(response, text, endpoint.path)
            text
        }

    fun imageHeaders(): Map<String, String> {
        credentials.apiKey?.let { return mapOf(API_KEY_HEADER to it) }
        return credentials.cookies.headerValue()?.let { mapOf(HttpHeaders.Cookie to it) } ?: emptyMap()
    }

    suspend fun live(
        lastEventId: String?,
        onOpen: () -> Unit,
        onLine: suspend (String) -> Unit,
    ) {
        val attempt = newAttempt()
        try {
            http
                .prepareGet(baseUrl.trimEnd('/') + LIVE_PATH) {
                    attributes.put(ATTEMPT, attempt)
                    timeout {
                        requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
                        socketTimeoutMillis = LIVE_IDLE_MILLIS
                    }
                    accept(ContentType.Text.EventStream)
                    authenticate(unsafe = false)
                    lastEventId?.let { header(LAST_EVENT_ID_HEADER, it) }
                }.execute { response ->
                    if (response.status.value !in 200..299) throw failure(response, response.bodyAsText(), LIVE_PATH)
                    onOpen()
                    val channel = response.bodyAsChannel()
                    while (true) {
                        val line = channel.readLine() ?: break
                        onLine(line)
                    }
                }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            throw e
        } catch (e: Throwable) {
            throw transportFailure(e, attempt)
        }
    }

    fun close() {
        http.close()
        engine.close()
    }

    private class Attempt(
        val mark: Long,
    ) {
        @Volatile
        var connected = false
    }

    private fun newAttempt() = Attempt(trust?.mark() ?: 0L)

    private fun transportFailure(
        e: Throwable,
        attempt: Attempt,
    ): ApiException {
        val error = errorForThrowable(e)
        val rejected =
            if (attempt.connected) null else origin?.let { (host, port) -> trust?.rejectionSince(attempt.mark, host, port) }
        if (rejected == null) return ApiException(error, e)
        onCertificate(rejected)
        return ApiException(error.copy(code = ApiErrorCode.TLS, certificate = rejected), e)
    }

    private suspend fun <T> capture(block: suspend () -> T): ApiResult<T> =
        try {
            ApiResult.Ok(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            ApiResult.Failed(e.error)
        }

    private suspend fun <B, R> execute(
        endpoint: Endpoint<B, R>,
        body: B?,
        params: Map<String, Any?>,
        retried: Boolean,
    ): R {
        val url = endpoint.url(baseUrl, params)
        val bodySerializer = endpoint.body
        val response: HttpResponse
        val text: String
        val attempt = newAttempt()
        try {
            response =
                http.request(url) {
                    attributes.put(ATTEMPT, attempt)
                    method = endpoint.method
                    accept(ContentType.Application.Json)
                    authenticate(endpoint.isUnsafe)
                    LONG_CALLS[endpoint.path]?.let { ms ->
                        timeout {
                            requestTimeoutMillis = ms
                            socketTimeoutMillis = ms
                        }
                    }
                    val form = body as? FormBody
                    val raw = body as? RawBody
                    if (raw != null) {
                        setBody(ByteArrayContent(raw.rawBytes, ContentType.parse(raw.rawType)))
                    } else if (form != null && form.formFiles.isNotEmpty()) {
                        setBody(multipart(form))
                    } else if (bodySerializer != null && body != null) {
                        setBody(TextContent(json.encodeToString(bodySerializer, body), ContentType.Application.Json))
                    }
                }
            text = response.bodyAsText()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            throw transportFailure(e, attempt)
        }
        val status = response.status.value
        if (status in 200..299) return decode(endpoint, text, status)
        val error = failure(response, text, endpoint.path)
        val usesSession = endpoint.isUnsafe && credentials.apiKey == null
        if (status == 403 && !retried && usesSession && error.error.message.contains("csrf", ignoreCase = true)) {
            refreshCsrf()
            return execute(endpoint, body, params, retried = true)
        }
        throw error
    }

    private suspend fun transfer(
        endpoint: Endpoint<Unit, Unit>,
        fallbackName: String,
        params: Map<String, Any?>,
        retried: Boolean = false,
    ): TransferredFile {
        val url = endpoint.url(baseUrl, params)
        val attempt = newAttempt()
        try {
            return http
                .prepareRequest(url) {
                    attributes.put(ATTEMPT, attempt)
                    method = endpoint.method
                    accept(ContentType.Any)
                    authenticate(endpoint.isUnsafe)
                    timeout { requestTimeoutMillis = TRANSFER_MILLIS }
                }.execute { response ->
                    val status = response.status.value
                    if (status !in 200..299) throw failure(response, response.bodyAsText(), endpoint.path)
                    val path = transferPath(response.attachmentName(fallbackName))
                    val channel = response.bodyAsChannel()
                    val buffer = ByteArray(COPY_BUFFER)
                    var total = 0L
                    openSink(path).use { sink ->
                        while (true) {
                            val read = channel.readAvailable(buffer, 0, buffer.size)
                            if (read < 0) break
                            sink.write(buffer, 0, read)
                            total += read
                        }
                    }
                    TransferredFile(path, path.substringAfterLast('/'), total)
                }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            val usesSession = endpoint.isUnsafe && credentials.apiKey == null
            if (e.error.status == 403 && !retried && usesSession && e.error.message.contains("csrf", ignoreCase = true)) {
                refreshCsrf()
                return transfer(endpoint, fallbackName, params, retried = true)
            }
            throw e
        } catch (e: Throwable) {
            throw transportFailure(e, attempt)
        }
    }

    private suspend fun <R> send(
        endpoint: Endpoint<Unit, R>,
        path: String,
        params: Map<String, Any?>,
    ): R {
        val url = endpoint.url(baseUrl, params)
        val size = fileSize(path)
        val response: HttpResponse
        val text: String
        val attempt = newAttempt()
        try {
            response =
                http.request(url) {
                    attributes.put(ATTEMPT, attempt)
                    method = endpoint.method
                    accept(ContentType.Application.Json)
                    authenticate(endpoint.isUnsafe)
                    timeout {
                        requestTimeoutMillis = TRANSFER_MILLIS
                        socketTimeoutMillis = UPLOAD_IDLE_MILLIS
                    }
                    setBody(
                        object : OutgoingContent.WriteChannelContent() {
                            override val contentType: ContentType = ContentType.Application.OctetStream
                            override val contentLength: Long = size

                            override suspend fun writeTo(channel: ByteWriteChannel) {
                                val buffer = ByteArray(COPY_BUFFER)
                                openSource(path).use { source ->
                                    while (true) {
                                        val read = source.readAtMostTo(buffer)
                                        if (read < 0) break
                                        channel.writeFully(buffer, 0, read)
                                    }
                                }
                            }
                        },
                    )
                }
            text = response.bodyAsText()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            throw transportFailure(e, attempt)
        }
        val status = response.status.value
        if (status in 200..299) return decode(endpoint, text, status)
        throw failure(response, text, endpoint.path)
    }

    private fun multipart(form: FormBody): MultiPartFormDataContent =
        MultiPartFormDataContent(
            formData {
                form.formFields.forEach { (name, value) -> append(name, value) }
                form.formFiles.forEach { file ->
                    append(
                        file.field,
                        file.bytes,
                        Headers.build {
                            append(HttpHeaders.ContentType, file.type)
                            append(HttpHeaders.ContentDisposition, "filename=\"${file.name.replace("\"", "")}\"")
                        },
                    )
                }
            },
        )

    private suspend fun refreshCsrf() {
        val me = execute(AuthEndpoints.me, null, emptyMap(), retried = true)
        if (me.csrf.isNotEmpty()) credentials.csrf = me.csrf
    }

    private fun HttpRequestBuilder.authenticate(unsafe: Boolean) {
        header(LANGUAGE_HEADER, language())
        val key = credentials.apiKey
        if (key != null) {
            header(API_KEY_HEADER, key)
        } else if (unsafe) {
            credentials.csrf?.takeIf { it.isNotEmpty() }?.let { header(CSRF_HEADER, it) }
        }
    }

    private fun failure(
        response: HttpResponse,
        text: String,
        path: String,
    ): ApiException {
        val status = response.status.value
        val body =
            try {
                json.parseToJsonElement(text) as? JsonObject
            } catch (e: IllegalArgumentException) {
                null
            }

        fun field(name: String): String = (body?.get(name) as? JsonPrimitive)?.contentOrNull.orEmpty()
        val message = field("error").ifEmpty { text.take(200) }
        if (status == 401 && credentials.isSignedIn && !isQuiet401(path)) onUnauthorized()
        val retryAfter = response.headers[HttpHeaders.RetryAfter]?.trim()?.toIntOrNull()
        return ApiException(
            errorForStatus(
                status,
                message,
                retryAfter,
                field("code"),
                field("part"),
                field("text"),
                text.take(BODY_LIMIT),
                field("server"),
            ),
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun <R> decode(
        endpoint: Endpoint<*, R>,
        text: String,
        status: Int,
    ): R {
        if (endpoint.response === NoContent) return Unit as R
        return try {
            json.decodeFromString(endpoint.response, text.ifBlank { "{}" })
        } catch (e: IllegalArgumentException) {
            throw ApiException(ApiError(ApiErrorCode.INVALID_RESPONSE, status, e.message.orEmpty()), e)
        }
    }

    companion object {
        const val API_KEY_HEADER = "X-Api-Key"
        const val CSRF_HEADER = "X-CSRF-Token"
        const val LANGUAGE_HEADER = "X-HolyArrs-Language"
        const val LAST_EVENT_ID_HEADER = "Last-Event-ID"
        const val LIVE_PATH = "/live"
        const val LIVE_IDLE_MILLIS = 45_000L
        const val TRANSFER_MILLIS = 6L * 60 * 60 * 1000
        const val UPLOAD_IDLE_MILLIS = 60_000L
        const val RANGE_NOT_SATISFIABLE = 416
        const val COPY_BUFFER = 64 * 1024
        private const val BODY_LIMIT = 4_000

        private val ATTEMPT = AttributeKey<Attempt>("acolyte.attempt")
        private val HEADERS_RECEIVED = PipelinePhase("AcolyteHeadersReceived")

        private val LONG_CALLS =
            mapOf(
                "/api/v1/migrate/read" to 330_000L,
                "/api/v1/migrate/linked" to 330_000L,
                "/api/v1/migrate/probe" to 90_000L,
                "/api/v1/migrate/find" to 60_000L,
            )

        private val QUIET_401 =
            listOf(
                "login",
                "state",
                "setup",
                "media-server",
                "plex",
                "invites",
                "two-factor",
                "password",
                "oidc",
                "forward",
                "reauth",
                "import",
            ).map { "/api/v1/auth/$it" }

        fun isQuiet401(path: String): Boolean = QUIET_401.any { path.startsWith(it) }
    }
}
