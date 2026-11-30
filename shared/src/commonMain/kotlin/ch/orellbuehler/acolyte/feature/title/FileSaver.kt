package ch.orellbuehler.acolyte.feature.title

import ch.orellbuehler.acolyte.api.ApiClient
import ch.orellbuehler.acolyte.api.ApiError
import ch.orellbuehler.acolyte.api.ApiErrorCode
import ch.orellbuehler.acolyte.api.ApiResult
import ch.orellbuehler.acolyte.api.TitleEndpoints
import ch.orellbuehler.acolyte.image.Images

data class SaveRequest(
    val url: String,
    val headers: Map<String, String>,
    val fileName: String,
)

data class SavePreparation(
    val request: SaveRequest? = null,
    val error: ApiError? = null,
)

class FileSaver internal constructor(
    private val client: () -> ApiClient?,
    private val images: Images,
) {
    suspend fun prepare(
        titleId: Long,
        fileId: Long,
        fileName: String,
    ): SavePreparation {
        val current = client() ?: return SavePreparation(error = ApiError(ApiErrorCode.UNAUTHORIZED, 401))
        val params = arrayOf("id" to titleId, "fid" to fileId)
        return when (val probe = current.probe(TitleEndpoints.saveFile, *params)) {
            is ApiResult.Failed -> SavePreparation(error = probe.error)
            is ApiResult.Ok -> {
                val url = TitleEndpoints.saveFile.url(current.baseUrl, mapOf(*params))
                SavePreparation(request = SaveRequest(url, images.headers(url), saveName(fileName)))
            }
        }
    }

    suspend fun storeCookies(
        url: String,
        setCookieHeaders: List<String>,
    ) = images.storeCookies(url, setCookieHeaders)

    companion object {
        private const val MAX_NAME = 180
        private const val FALLBACK = "file"

        fun saveName(name: String): String {
            val last = name.substringAfterLast('/').substringAfterLast('\\')
            val cleaned =
                last
                    .filter { !it.isISOControl() && it !in "/\\:*?\"<>|" }
                    .trim()
                    .trim('.')
                    .trim()
            if (cleaned.isEmpty()) return FALLBACK
            if (cleaned.length <= MAX_NAME) return cleaned
            val dot = cleaned.lastIndexOf('.')
            val extension = if (dot > 0 && cleaned.length - dot <= 8) cleaned.substring(dot) else ""
            return cleaned.take(MAX_NAME - extension.length) + extension
        }
    }
}
