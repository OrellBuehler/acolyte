package ch.orellbuehler.acolyte.ui.cleanup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ch.orellbuehler.acolyte.R
import ch.orellbuehler.acolyte.feature.Tone
import ch.orellbuehler.acolyte.feature.cleanup.TitleKeepState
import ch.orellbuehler.acolyte.ui.LocalSdk
import ch.orellbuehler.acolyte.ui.components.StatusChip
import ch.orellbuehler.acolyte.ui.library.LibraryFormat
import ch.orellbuehler.acolyte.ui.requests.Hint
import ch.orellbuehler.acolyte.ui.requests.SwitchRow
import ch.orellbuehler.acolyte.ui.theme.Spacing
import ch.orellbuehler.acolyte.ui.title.LocalTitleSnackbar

@Composable
fun TitleKeepRow(libraryId: Long) {
    val sdk = LocalSdk.current
    val viewModel = viewModel(key = "title-keep-$libraryId") { TitleKeepViewModel(sdk, libraryId) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    LocalTitleSnackbar.current?.let { CleanupNoticeEffect(state.notice, it, viewModel::dismissNotice) }
    if (!state.visible) return
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.Screen, vertical = Spacing.Small),
    ) {
        Column(Modifier.padding(Spacing.Large), verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
            if (state.canKeep) {
                SwitchRow(
                    title = stringResource(R.string.cleanup_keep_label),
                    checked = state.keep,
                    onChange = viewModel::setKeep,
                    enabled = !state.busy,
                    hint = if (state.leaving) leavingLine(state) else null,
                )
            } else {
                StatusChip(stringResource(R.string.cleanup_leaving_soon), Tone.WAIT)
                Text(leavingLine(state), style = MaterialTheme.typography.bodyMedium)
                Hint(stringResource(R.string.cleanup_watch_before))
            }
        }
    }
}

@Composable
private fun leavingLine(state: TitleKeepState): String {
    val day = LibraryFormat.day(state.leavesAt)
    return listOfNotNull(
        day.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.cleanup_leaves_on, it) },
        stringResource(R.string.cleanup_days_left, state.daysLeft),
    ).joinToString(" · ")
}
