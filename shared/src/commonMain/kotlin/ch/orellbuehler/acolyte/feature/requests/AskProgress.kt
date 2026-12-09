package ch.orellbuehler.acolyte.feature.requests

import ch.orellbuehler.acolyte.api.model.Ask
import ch.orellbuehler.acolyte.feature.downloads.DownloadFormat

enum class AskDownloadPhase {
    WAITING,
    DOWNLOADING,
    STALLED,
    PAUSED,
    WAITING_TO_IMPORT,
    IMPORTING,
    NEEDS_DECISION,
    IMPORT_REFUSED,
}

data class AskProgress(
    val phase: AskDownloadPhase,
    val percent: Int,
    val size: Long,
    val done: Long,
    val etaSeconds: Long,
    val downloads: Int,
) {
    val showsPercent: Boolean get() = phase in MOVING_PHASES
    val showsSize: Boolean get() = size > 0
    val showsDone: Boolean get() = showsPercent && size > 0
    val showsEta: Boolean get() = phase == AskDownloadPhase.DOWNLOADING && etaSeconds > 0
    val showsPhase: Boolean get() = phase != AskDownloadPhase.DOWNLOADING
}

internal fun askDownloadPhase(wire: String): AskDownloadPhase? =
    when (wire) {
        "waiting" -> AskDownloadPhase.WAITING
        "downloading" -> AskDownloadPhase.DOWNLOADING
        "stalled" -> AskDownloadPhase.STALLED
        "paused" -> AskDownloadPhase.PAUSED
        "waiting_to_import" -> AskDownloadPhase.WAITING_TO_IMPORT
        "importing" -> AskDownloadPhase.IMPORTING
        "needs_a_decision" -> AskDownloadPhase.NEEDS_DECISION
        "import_refused" -> AskDownloadPhase.IMPORT_REFUSED
        else -> null
    }

val Ask.downloadProgress: AskProgress?
    get() {
        val d = download ?: return null
        if (state != APPROVED || isFailed) return null
        val phase = askDownloadPhase(d.phase) ?: return null
        val known = d.sizeDone != null && d.size > 0
        return AskProgress(
            phase = phase,
            percent = DownloadFormat.percent(d.progress),
            size = if (known) d.size else 0,
            done = if (known) d.sizeDone ?: 0 else 0,
            etaSeconds = d.eta?.takeIf { it > 0 } ?: 0,
            downloads = d.downloads,
        )
    }

internal val Ask.downloadShare: Float
    get() {
        val d = download ?: return START_SHARE
        if (askDownloadPhase(d.phase) !in MOVING_PHASES || !d.progress.isFinite()) return START_SHARE
        return START_SHARE + SPAN_SHARE * d.progress.coerceIn(0.0, 1.0).toFloat()
    }

private const val START_SHARE = 0.15f
private const val SPAN_SHARE = 0.75f
private val MOVING_PHASES: Set<AskDownloadPhase> =
    setOf(AskDownloadPhase.WAITING, AskDownloadPhase.DOWNLOADING, AskDownloadPhase.STALLED, AskDownloadPhase.PAUSED)
