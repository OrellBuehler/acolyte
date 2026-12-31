package ch.orellbuehler.acolyte.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ch.orellbuehler.acolyte.R
import ch.orellbuehler.acolyte.feature.Phase
import ch.orellbuehler.acolyte.feature.library.DiskCheckState
import ch.orellbuehler.acolyte.feature.library.DiskNotice
import ch.orellbuehler.acolyte.feature.library.DiskNoticeKind
import ch.orellbuehler.acolyte.feature.library.DiskRow
import ch.orellbuehler.acolyte.feature.library.LibraryDiskCheckPresenter
import ch.orellbuehler.acolyte.ui.LocalSdk
import ch.orellbuehler.acolyte.ui.components.ErrorBanner
import ch.orellbuehler.acolyte.ui.theme.Spacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryDiskCheckSheet(
    folderId: Long,
    name: String,
    onDismiss: () -> Unit,
) {
    val sdk = LocalSdk.current
    val model: PresenterViewModel<LibraryDiskCheckPresenter> =
        viewModel(key = "disk-check-$folderId") { PresenterViewModel(sdk.libraryDiskCheck(folderId, name)) { load() } }
    val state by model.presenter.state.collectAsStateWithLifecycle()
    var confirmRemove by remember { mutableStateOf(false) }
    var confirmLook by remember { mutableStateOf(false) }
    val blocked = state.blocked
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(
            contentPadding =
                androidx.compose.foundation.layout
                    .PaddingValues(Spacing.Screen),
            verticalArrangement = Arrangement.spacedBy(Spacing.Small),
        ) {
            item {
                Text(stringResource(R.string.library_disk_title), style = MaterialTheme.typography.titleLarge)
                MutedText(name)
            }
            when {
                state.status.phase != Phase.READY && state.status.error == null ->
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                            CircularProgressIndicator(Modifier.padding(2.dp), strokeWidth = 2.dp)
                            MutedText(stringResource(R.string.library_disk_checking))
                        }
                    }
                state.status.error != null && !state.loaded -> item { ErrorBanner(state.status.error!!) }
                state.unreadable -> item { MutedText(stringResource(R.string.library_disk_unreadable)) }
                else ->
                    report(
                        state,
                        model,
                        blocked,
                        state.mountedConfirmed,
                        { model.presenter.confirmMounted(it) },
                        { confirmRemove = true },
                        { confirmLook = true },
                    )
            }
            item {
                OutlinedButton(onClick = { model.run { refresh() } }, enabled = !state.busy) {
                    Text(stringResource(R.string.library_disk_refresh))
                }
            }
            state.notice?.let { notice -> item { NoticeLine(notice) { model.presenter.dismissNotice(notice.seq) } } }
        }
    }
    if (confirmLook) {
        AlertDialog(
            onDismissRequest = { confirmLook = false },
            title = { Text(stringResource(R.string.library_disk_look_again)) },
            text = { Text(stringResource(R.string.library_disk_look_again_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmLook = false
                    model.run { lookAgain() }
                }) { Text(stringResource(R.string.library_disk_look_again)) }
            },
            dismissButton = { TextButton(onClick = { confirmLook = false }) { Text(stringResource(R.string.library_cancel)) } },
        )
    }
    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text(stringResource(R.string.library_disk_remove_title)) },
            text = { Text(stringResource(R.string.library_disk_remove_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    model.run { removePicked() }
                }) { Text(stringResource(R.string.library_disk_remove), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text(stringResource(R.string.library_cancel)) } },
        )
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.report(
    state: DiskCheckState,
    model: PresenterViewModel<LibraryDiskCheckPresenter>,
    blocked: Boolean,
    mounted: Boolean,
    onMounted: (Boolean) -> Unit,
    onRemove: () -> Unit,
    onLookAgain: () -> Unit,
) {
    item {
        MutedText(stringResource(R.string.library_disk_checked, state.checked))
        if (state.unread > 0) MutedText(stringResource(R.string.library_disk_unread, state.unread))
        if (state.noFiles > 0) MutedText(stringResource(R.string.library_disk_no_files, state.noFiles))
    }
    if (state.isClean) {
        item { Text(stringResource(R.string.library_disk_clean)) }
        return
    }
    if (state.asksMounted) {
        item {
            Text(
                stringResource(if (state.empty) R.string.library_disk_empty else R.string.library_disk_mostly_gone),
                color = MaterialTheme.colorScheme.error,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = mounted, onCheckedChange = onMounted)
                Text(stringResource(R.string.library_disk_mounted))
            }
        }
    }
    if (state.gone.isNotEmpty()) {
        item { Text(stringResource(R.string.library_disk_gone_head), style = MaterialTheme.typography.titleSmall) }
        items(state.gone, key = { "gone-${it.fileId}" }) { FileLine(it) }
        if (state.goneMore > 0) item { MutedText(stringResource(R.string.library_disk_more, state.goneMore)) }
        item {
            OutlinedButton(onClick = { model.run { markMissing() } }, enabled = !state.busy && !blocked) {
                Text(stringResource(R.string.library_disk_mark_missing))
            }
        }
    }
    if (state.back.isNotEmpty()) {
        item { Text(stringResource(R.string.library_disk_back_head), style = MaterialTheme.typography.titleSmall) }
        items(state.back, key = { "back-${it.fileId}" }) { FileLine(it) }
        if (state.backMore > 0) item { MutedText(stringResource(R.string.library_disk_more, state.backMore)) }
        item {
            OutlinedButton(onClick = { model.run { markFound() } }, enabled = !state.busy) {
                Text(stringResource(R.string.library_disk_mark_found))
            }
        }
    }
    if (state.stillMissing.isNotEmpty()) {
        item { Text(stringResource(R.string.library_disk_still_head), style = MaterialTheme.typography.titleSmall) }
        items(state.stillMissing, key = { "still-${it.fileId}" }) { FileLine(it) }
        if (state.stillMissingMore > 0) item { MutedText(stringResource(R.string.library_disk_more, state.stillMissingMore)) }
        item {
            OutlinedButton(onClick = onLookAgain, enabled = !state.busy && !state.stillBlocked) {
                Text(stringResource(R.string.library_disk_look_again))
            }
        }
    }
    if (state.stillLeft > 0) {
        item { MutedText(stringResource(R.string.library_disk_still_left, state.stillLeft)) }
    }
    if (state.titles.isNotEmpty()) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.library_disk_titles_head),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { model.presenter.pickAllTitles() }) { Text(stringResource(R.string.library_disk_pick_all)) }
            }
        }
        items(state.titles, key = { "title-${it.id}" }) { row ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = row.id in state.picked, onCheckedChange = { model.presenter.toggleTitle(row.id) })
                Column {
                    Text(row.name, style = MaterialTheme.typography.bodyMedium)
                    MutedText(pluralStringResource(R.plurals.library_stats_files_n, row.files, row.files))
                }
            }
        }
        if (state.titlesMore > 0) item { MutedText(stringResource(R.string.library_disk_more, state.titlesMore)) }
        item {
            OutlinedButton(onClick = onRemove, enabled = !state.busy && !state.stillBlocked && state.picked.isNotEmpty()) {
                Text(stringResource(R.string.library_disk_remove), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun FileLine(row: DiskRow) {
    Column(Modifier.fillMaxWidth()) {
        Text(row.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
        MutedText(row.path)
    }
}

@Composable
private fun NoticeLine(
    notice: DiskNotice,
    onDismiss: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        when (notice.kind) {
            DiskNoticeKind.MARKED_MISSING -> Text(pluralStringResource(R.plurals.library_disk_marked_missing, notice.count, notice.count))
            DiskNoticeKind.MARKED_FOUND -> Text(pluralStringResource(R.plurals.library_disk_marked_found, notice.count, notice.count))
            DiskNoticeKind.LOOKING_AGAIN -> Text(stringResource(R.string.library_disk_looking_again, notice.count))
            DiskNoticeKind.REMOVED -> Text(pluralStringResource(R.plurals.library_disk_removed, notice.count, notice.count))
            DiskNoticeKind.FAILED -> {
                Text(stringResource(R.string.library_disk_failed), color = MaterialTheme.colorScheme.error)
                notice.error?.let { MutedText(libraryErrorText(it)) }
            }
        }
        if (notice.skipped > 0) MutedText(stringResource(R.string.library_disk_skipped, notice.skipped))
        if (notice.notRemoved.isNotEmpty()) {
            MutedText(
                stringResource(R.string.library_disk_not_removed, notice.notRemoved.joinToString(", ")),
            )
        }
        TextButton(onClick = onDismiss) { Text(stringResource(R.string.library_close)) }
    }
}
