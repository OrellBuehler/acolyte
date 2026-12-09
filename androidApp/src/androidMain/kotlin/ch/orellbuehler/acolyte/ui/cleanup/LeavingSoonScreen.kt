package ch.orellbuehler.acolyte.ui.cleanup

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ch.orellbuehler.acolyte.R
import ch.orellbuehler.acolyte.feature.cleanup.LeavingRow
import ch.orellbuehler.acolyte.ui.LocalSdk
import ch.orellbuehler.acolyte.ui.components.EmptyView
import ch.orellbuehler.acolyte.ui.components.ScreenScaffold
import ch.orellbuehler.acolyte.ui.components.StatusContent
import ch.orellbuehler.acolyte.ui.library.LibraryFormat
import ch.orellbuehler.acolyte.ui.library.PosterThumb
import ch.orellbuehler.acolyte.ui.requests.Hint
import ch.orellbuehler.acolyte.ui.theme.Spacing

@Composable
fun LeavingSoonScreen(
    onBack: () -> Unit,
    onOpenTitle: (Long) -> Unit,
) {
    val sdk = LocalSdk.current
    val viewModel = viewModel { LeavingSoonViewModel(sdk) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.resume() }
    CleanupNoticeEffect(state.notice, host, viewModel::dismissNotice)
    ScreenScaffold(title = stringResource(R.string.cleanup_leaving_soon), onBack = onBack) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            StatusContent(
                status = state.status,
                isEmpty = state.isEmpty,
                onRefresh = viewModel::refresh,
                empty = { EmptyView(title = stringResource(R.string.cleanup_leaving_none)) },
            ) {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = Spacing.XLarge * 2),
                    verticalArrangement = Arrangement.spacedBy(Spacing.Small),
                ) {
                    item(key = "note") {
                        Hint(
                            stringResource(if (state.canKeep) R.string.cleanup_leaving_note_staff else R.string.cleanup_leaving_note),
                            Modifier.padding(horizontal = Spacing.Screen, vertical = Spacing.Small),
                        )
                    }
                    items(state.rows, key = { it.title.id }) { row ->
                        LeavingItem(row, state.canKeep, onOpen = { onOpenTitle(row.title.id) }, onKeep = { viewModel.keep(row.title.id) })
                    }
                }
            }
            CleanupSnackbarHost(host)
        }
    }
}

@Composable
private fun LeavingItem(
    row: LeavingRow,
    canKeep: Boolean,
    onOpen: () -> Unit,
    onKeep: () -> Unit,
) {
    val title = row.title
    val day = LibraryFormat.day(title.leavesAt)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = Spacing.Screen, vertical = Spacing.Small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.Medium),
    ) {
        PosterThumb(row.poster, title.name, width = 56.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.XSmall)) {
            Text(
                if (title.year > 0) "${title.name} (${title.year})" else title.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Hint(
                listOfNotNull(
                    day.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.cleanup_leaves_on, it) },
                    stringResource(R.string.cleanup_days_left, row.daysLeft),
                ).joinToString(" · "),
            )
            if (title.bytes > 0) Hint(LibraryFormat.bytes(title.bytes))
        }
        if (canKeep) {
            OutlinedButton(onClick = onKeep, enabled = !row.busy) { Text(stringResource(R.string.cleanup_keep)) }
        }
    }
}
