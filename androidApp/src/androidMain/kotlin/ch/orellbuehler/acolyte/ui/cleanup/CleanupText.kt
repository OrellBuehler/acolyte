package ch.orellbuehler.acolyte.ui.cleanup

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import ch.orellbuehler.acolyte.R
import ch.orellbuehler.acolyte.api.ApiError
import ch.orellbuehler.acolyte.api.ApiErrorCode
import ch.orellbuehler.acolyte.feature.Tone
import ch.orellbuehler.acolyte.feature.cleanup.CleanupLineKind
import ch.orellbuehler.acolyte.feature.cleanup.CleanupLinePart
import ch.orellbuehler.acolyte.feature.cleanup.CleanupNotice
import ch.orellbuehler.acolyte.feature.cleanup.CleanupNoticeKind
import ch.orellbuehler.acolyte.feature.cleanup.CleanupRuleState
import ch.orellbuehler.acolyte.ui.components.errorText
import ch.orellbuehler.acolyte.ui.theme.Spacing

@StringRes
fun cleanupWhyRes(key: String): Int? =
    when (key) {
        "finished_by" -> R.string.cleanup_why_finished_by
        "last_watched" -> R.string.cleanup_why_last_watched
        "added_unwatched" -> R.string.cleanup_why_added_unwatched
        "asked_by" -> R.string.cleanup_why_asked_by
        "in_collection" -> R.string.cleanup_why_in_collection
        "keep_newest" -> R.string.cleanup_why_keep_newest
        else -> null
    }

@StringRes
fun cleanupSkipRes(key: String): Int? =
    when (key) {
        "keep" -> R.string.cleanup_skip_keep
        "protected" -> R.string.cleanup_skip_protected
        "downloading" -> R.string.cleanup_skip_downloading
        "asked_not_available" -> R.string.cleanup_skip_asked_not_available
        "added_today" -> R.string.cleanup_skip_added_today
        "hands_off" -> R.string.cleanup_skip_hands_off
        "file_kept" -> R.string.cleanup_skip_file_kept
        "shared_file" -> R.string.cleanup_skip_shared_file
        "other_folder" -> R.string.cleanup_skip_other_folder
        else -> null
    }

@StringRes
fun cleanupLineRes(kind: CleanupLineKind): Int =
    when (kind) {
        CleanupLineKind.FINISHED -> R.string.cleanup_line_finished
        CleanupLineKind.LAST_WATCHED -> R.string.cleanup_line_last_watched
        CleanupLineKind.ADDED_UNWATCHED -> R.string.cleanup_line_added_unwatched
        CleanupLineKind.ASKED_BY -> R.string.cleanup_line_asked_by
        CleanupLineKind.IN_COLLECTION -> R.string.cleanup_line_in_collection
        CleanupLineKind.KEEP_NEWEST -> R.string.cleanup_line_keep_newest
        CleanupLineKind.GRACE -> R.string.cleanup_line_grace
    }

@StringRes
fun cleanupStateRes(state: CleanupRuleState): Int =
    when (state) {
        CleanupRuleState.PREVIEW -> R.string.cleanup_state_preview
        CleanupRuleState.ON -> R.string.cleanup_state_on
        CleanupRuleState.OFF -> R.string.cleanup_state_off
    }

fun cleanupStateTone(state: CleanupRuleState): Tone =
    when (state) {
        CleanupRuleState.PREVIEW -> Tone.INFO
        CleanupRuleState.ON -> Tone.OK
        CleanupRuleState.OFF -> Tone.IDLE
    }

@Composable
fun cleanupWhyText(key: String): String = cleanupWhyRes(key)?.let { stringResource(it) } ?: key

@Composable
fun cleanupSkipText(key: String): String = cleanupSkipRes(key)?.let { stringResource(it) } ?: key

@Composable
fun cleanupLineText(parts: List<CleanupLinePart>): String =
    parts.map { stringResource(cleanupLineRes(it.kind), it.name.ifEmpty { it.count }) }.joinToString(" · ")

@Composable
fun cleanupErrorText(error: ApiError): String {
    val base = errorText(error)
    return if ((error.code == ApiErrorCode.BAD_REQUEST || error.code == ApiErrorCode.CONFLICT) && error.message.isNotBlank()) {
        base + "\n" + stringResource(R.string.library_server_says, error.message)
    } else {
        base
    }
}

@Composable
fun cleanupNoticeText(notice: CleanupNotice): String =
    when (notice.kind) {
        CleanupNoticeKind.SAVED -> stringResource(R.string.cleanup_saved)
        CleanupNoticeKind.TURNED_ON -> stringResource(R.string.cleanup_turned_on, notice.name)
        CleanupNoticeKind.TURNED_OFF -> stringResource(R.string.cleanup_turned_off, notice.name)
        CleanupNoticeKind.REMOVED -> stringResource(R.string.cleanup_removed)
        CleanupNoticeKind.KEPT -> stringResource(R.string.cleanup_kept)
        CleanupNoticeKind.UNKEPT -> stringResource(R.string.cleanup_unkept)
        CleanupNoticeKind.NEEDS_PREVIEW -> stringResource(R.string.cleanup_needs_preview)
        CleanupNoticeKind.FAILED -> {
            val base = stringResource(R.string.cleanup_failed)
            notice.error?.let { base + "\n" + cleanupErrorText(it) } ?: base
        }
    }

@Composable
fun CleanupNoticeEffect(
    notice: CleanupNotice?,
    host: SnackbarHostState,
    onDismiss: (Int) -> Unit,
) {
    val text = notice?.let { cleanupNoticeText(it) }
    LaunchedEffect(notice?.seq) {
        if (notice != null && text != null) {
            host.showSnackbar(text, withDismissAction = true, duration = SnackbarDuration.Long)
            onDismiss(notice.seq)
        }
    }
}

@Composable
fun BoxScope.CleanupSnackbarHost(host: SnackbarHostState) {
    SnackbarHost(host, Modifier.align(Alignment.BottomCenter).padding(Spacing.Small))
}
