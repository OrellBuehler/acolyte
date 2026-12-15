package ch.orellbuehler.acolyte.feature.title

import ch.orellbuehler.acolyte.api.Api
import ch.orellbuehler.acolyte.api.ApiError
import ch.orellbuehler.acolyte.api.ApiResult
import ch.orellbuehler.acolyte.api.LibraryEndpoints
import ch.orellbuehler.acolyte.api.model.HeldBetterCopy
import ch.orellbuehler.acolyte.api.model.RemovePlan
import ch.orellbuehler.acolyte.api.model.TitleRemove
import ch.orellbuehler.acolyte.api.model.TitleTrailer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class HeldFactKind {
    RESOLUTION,
    SOURCE,
    HDR,
    AUDIO,
    LANGUAGES,
    GROUP,
    SIZE,
    POINTS,
}

data class HeldFactRow(
    val kind: HeldFactKind,
    val was: String = "",
    val now: String = "",
    val wasBytes: Long = 0,
    val nowBytes: Long = 0,
)

enum class TrailerWord {
    SAVING,
    SAVED,
    SAVED_AT,
    PRESENT,
    NONE,
    FAILED,
    MISSING,
}

data class TrailerRow(
    val word: TrailerWord,
    val height: Int = 0,
    val canDownload: Boolean = false,
    val again: Boolean = false,
    val saving: Boolean = false,
)

object TitlePageExtras {
    private val audioWords =
        mapOf(
            "ac3" to "Dolby Digital",
            "eac3" to "Dolby Digital Plus",
            "truehd" to "TrueHD",
            "dts" to "DTS",
            "dts_hd_ma" to "DTS-HD MA",
            "dts_hd_hra" to "DTS-HD HRA",
            "dts_x" to "DTS:X",
            "dts_es" to "DTS-ES",
            "aac" to "AAC",
            "flac" to "FLAC",
            "opus" to "Opus",
            "mp3" to "MP3",
            "lpcm" to "LPCM",
        )

    private fun distinct(values: List<String>): String = values.filter { it.isNotEmpty() }.distinct().joinToString(", ")

    fun heldRows(copy: HeldBetterCopy): List<HeldFactRow> {
        val release = copy.candidate
        val now = release.read

        fun read(f: (ch.orellbuehler.acolyte.api.model.TitleReleaseRead) -> String) = copy.files.map { it.read?.let(f).orEmpty() }

        fun audio(r: ch.orellbuehler.acolyte.api.model.TitleReleaseRead): String =
            listOf(
                if (r.format.isNotEmpty()) audioWords[r.format] ?: r.format.uppercase() else "",
                r.channels,
                if (r.atmos) "Atmos" else "",
            ).filter { it.isNotEmpty() }.joinToString(" ")

        fun hdr(r: ch.orellbuehler.acolyte.api.model.TitleReleaseRead): String =
            TitleLogic
                .readTags(
                    release.copy(
                        read =
                            ch.orellbuehler.acolyte.api.model
                                .TitleReleaseRead(hdr = r.hdr),
                    ),
                ).joinToString(", ")

        fun source(r: ch.orellbuehler.acolyte.api.model.TitleReleaseRead): String =
            TitleLogic
                .readTags(
                    release.copy(
                        read =
                            ch.orellbuehler.acolyte.api.model
                                .TitleReleaseRead(source = r.source),
                    ),
                ).firstOrNull()
                .orEmpty()

        return listOf(
            HeldFactRow(
                HeldFactKind.RESOLUTION,
                distinct(read { if (it.resolution > 0) TitleLogic.resolutionWord(it.resolution) else "" }),
                now?.takeIf { it.resolution > 0 }?.let { TitleLogic.resolutionWord(it.resolution) }.orEmpty(),
            ),
            HeldFactRow(HeldFactKind.SOURCE, distinct(read(::source)), now?.let(::source).orEmpty()),
            HeldFactRow(HeldFactKind.HDR, distinct(read(::hdr)), now?.let(::hdr).orEmpty()),
            HeldFactRow(HeldFactKind.AUDIO, distinct(read(::audio)), now?.let(::audio).orEmpty()),
            HeldFactRow(
                HeldFactKind.LANGUAGES,
                distinct(read { it.languages.joinToString(", ") { l -> l.uppercase() } }),
                now?.languages.orEmpty().joinToString(", ") { it.uppercase() },
            ),
            HeldFactRow(HeldFactKind.GROUP, distinct(read { it.group }), now?.group.orEmpty()),
            HeldFactRow(HeldFactKind.SIZE, wasBytes = copy.files.sumOf { it.size }, nowBytes = release.size),
            HeldFactRow(HeldFactKind.POINTS, distinct(copy.files.map { it.points.toString() }), release.points.toString()),
        ).filter { it.kind == HeldFactKind.SIZE || it.was.isNotEmpty() || it.now.isNotEmpty() }
    }

    fun trailerRow(trailer: TitleTrailer?): TrailerRow? {
        if (trailer == null || !trailer.can) return null
        val word =
            when (trailer.state) {
                "saving" -> TrailerWord.SAVING
                "saved" -> if (trailer.height > 0) TrailerWord.SAVED_AT else TrailerWord.SAVED
                "present" -> TrailerWord.PRESENT
                "none" -> TrailerWord.NONE
                "failed" -> TrailerWord.FAILED
                else -> TrailerWord.MISSING
            }
        return TrailerRow(
            word = word,
            height = trailer.height,
            canDownload = trailer.state != "present",
            again = trailer.state == "saved",
            saving = trailer.state == "saving",
        )
    }
}

data class VersionStopState(
    val label: String,
    val deleteFiles: Boolean,
    val plan: RemovePlan? = null,
    val planError: ApiError? = null,
    val acknowledged: Boolean = false,
    val running: Boolean = false,
    val done: Boolean = false,
    val feedback: Feedback? = null,
) {
    private val kept: List<ch.orellbuehler.acolyte.api.model.RemoveFile> get() = plan?.kept.orEmpty()

    val files: Int get() = plan?.held?.size ?: 0

    val staying: Int get() = kept.size

    val needsAcknowledge: Boolean
        get() = deleteFiles && plan != null && files == 0 && !acknowledged && kept.any { it.reason == "protected" }

    val stopOnly: Boolean get() = !deleteFiles || (plan != null && files == 0 && kept.isEmpty())

    val blockedWhy: String get() =
        if (deleteFiles &&
            plan != null &&
            files == 0 &&
            kept.isNotEmpty() &&
            !needsAcknowledge
        ) {
            kept.first().why
        } else {
            ""
        }

    val forGood: Boolean get() = plan?.deleteAtOnce == true

    val ready: Boolean get() = !running && planError == null && (!deleteFiles || plan != null) && !needsAcknowledge && blockedWhy.isEmpty()
}

class VersionStopPresenter internal constructor(
    private val api: Api,
    private val titleId: Long,
    private val versionId: Long,
    label: String,
    deleteFiles: Boolean,
    private val onDone: suspend () -> Unit,
) {
    private val mutableState = MutableStateFlow(VersionStopState(label, deleteFiles))
    private val feedback = FeedbackCounter()

    val state: StateFlow<VersionStopState> = mutableState.asStateFlow()

    private fun body(apply: Boolean): TitleRemove {
        val s = mutableState.value
        return TitleRemove(
            deleteFiles = s.deleteFiles && !s.stopOnly,
            neverAdd = null,
            apply = apply,
            versionId = versionId,
            acknowledgeProtection = if (s.deleteFiles) s.acknowledged else null,
        )
    }

    suspend fun load() {
        if (!mutableState.value.deleteFiles) return
        mutableState.update { it.copy(plan = null, planError = null) }
        val plan =
            TitleRemove(
                deleteFiles = true,
                neverAdd = null,
                apply = false,
                versionId = versionId,
                acknowledgeProtection = mutableState.value.acknowledged,
            )
        when (val result = api.result(LibraryEndpoints.remove, plan, "id" to titleId)) {
            is ApiResult.Ok -> mutableState.update { it.copy(plan = result.value) }
            is ApiResult.Failed -> mutableState.update { it.copy(planError = result.error) }
        }
    }

    suspend fun acknowledge() {
        mutableState.update { it.copy(acknowledged = true) }
        load()
    }

    suspend fun apply() {
        if (!mutableState.value.ready) return
        mutableState.update { it.copy(running = true) }
        when (val result = api.result(LibraryEndpoints.remove, body(apply = true), "id" to titleId)) {
            is ApiResult.Ok ->
                mutableState.update {
                    it.copy(
                        running = false,
                        done = true,
                        feedback = feedback.next(FeedbackKind.VERSION_STOPPED, it.label, count = it.files),
                    )
                }
            is ApiResult.Failed -> mutableState.update { it.copy(running = false, feedback = feedback.failed(result.error)) }
        }
        if (mutableState.value.done) onDone()
    }
}
