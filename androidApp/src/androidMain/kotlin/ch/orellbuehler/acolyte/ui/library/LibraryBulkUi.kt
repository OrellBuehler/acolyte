package ch.orellbuehler.acolyte.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ch.orellbuehler.acolyte.R
import ch.orellbuehler.acolyte.feature.library.LibraryGroup
import ch.orellbuehler.acolyte.feature.library.LibraryPresenter
import ch.orellbuehler.acolyte.feature.library.LibraryState
import ch.orellbuehler.acolyte.feature.library.MissingMode
import ch.orellbuehler.acolyte.feature.library.RelinkReview
import ch.orellbuehler.acolyte.feature.library.RelinkRow
import ch.orellbuehler.acolyte.feature.library.RemoveReview
import ch.orellbuehler.acolyte.feature.title.AddTitlePresenter
import ch.orellbuehler.acolyte.ui.components.ErrorBanner
import ch.orellbuehler.acolyte.ui.theme.Spacing
import kotlinx.coroutines.launch

@Composable
internal fun FolderRow(
    state: LibraryState,
    model: PresenterViewModel<LibraryPresenter>,
) {
    if (state.folderOptions.isEmpty()) return
    LazyRow(
        contentPadding =
            androidx.compose.foundation.layout
                .PaddingValues(horizontal = Spacing.Screen),
        horizontalArrangement = Arrangement.spacedBy(Spacing.Small),
        modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.XSmall),
    ) {
        item(key = "any") {
            FilterChip(
                selected = state.filter.folder == 0L,
                onClick = { if (state.filter.folder != 0L) model.presenter.setFolder(state.filter.folder) },
                label = { Text(stringResource(R.string.library_filter_any_folder), maxLines = 1) },
            )
        }
        items(state.folderOptions, key = { it.id }) { option ->
            FilterChip(
                selected = option.selected,
                onClick = { model.presenter.setFolder(option.id.toLongOrNull() ?: 0) },
                label = { Text(if (option.count >= 0) "${option.label}  ${option.count}" else option.label, maxLines = 1) },
            )
        }
    }
}

@Composable
internal fun GroupMissing(
    group: LibraryGroup,
    state: LibraryState,
    model: PresenterViewModel<LibraryPresenter>,
    onAdd: (Long) -> Unit,
) {
    if (state.missingMode == MissingMode.OFF || group.id == 0L) return
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Spacing.Screen),
        verticalArrangement = Arrangement.spacedBy(Spacing.XSmall),
    ) {
        when {
            !group.lookedUp -> MutedText(stringResource(R.string.library_missing_loading))
            group.unread -> MutedText(stringResource(R.string.library_missing_unread))
            group.missing.isEmpty() -> if (group.coming == 0) MutedText(stringResource(R.string.library_missing_none))
            else ->
                MutedText(
                    pluralStringResource(R.plurals.library_missing_count, group.missing.size, group.missing.size),
                )
        }
        if (group.coming > 0) MutedText(pluralStringResource(R.plurals.library_missing_coming, group.coming, group.coming))
        group.missing.forEach { movie ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                PosterThumb(movie.poster, movie.name, width = 32.dp)
                Column(Modifier.weight(1f)) {
                    Text(movie.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                    if (movie.year > 0) MutedText(movie.year.toString())
                }
                if (movie.added) MutedText(stringResource(R.string.library_missing_added))
            }
        }
        if (group.canKeep) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.library_missing_keep), style = MaterialTheme.typography.bodyMedium)
                    MutedText(stringResource(R.string.library_missing_keep_hint))
                }
                Switch(checked = group.keepComplete, onCheckedChange = { on -> model.run { setKeepComplete(group.id, on) } })
            }
        }
        if (group.addable > 0) {
            OutlinedButton(onClick = { onAdd(group.id) }) { Text(stringResource(R.string.library_missing_add_all)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddMissingSheet(
    presenter: AddTitlePresenter,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = onClose) {
        Column(Modifier.padding(horizontal = Spacing.Screen).padding(bottom = Spacing.XLarge)) {
            ch.orellbuehler.acolyte.ui.title.AddTitleBody(
                presenter,
                onClose = onClose,
                onOpenPick = {},
                launch = { block -> scope.launch { block() } },
            )
        }
    }
}

@Composable
internal fun RemoveReviewDialog(
    review: RemoveReview,
    model: PresenterViewModel<LibraryPresenter>,
) {
    val presenter = model.presenter
    AlertDialog(
        onDismissRequest = { if (!review.running) presenter.cancelRemove() },
        title = { Text(pluralStringResource(R.plurals.library_remove_title, review.titles, review.titles)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                if (!review.handsOff) {
                    ToggleLine(
                        stringResource(R.string.library_remove_delete_files),
                        stringResource(R.string.library_remove_delete_files_hint),
                        review.deleteFiles,
                        !review.running,
                    ) { on -> model.run { setRemoveFiles(on) } }
                }
                ToggleLine(
                    stringResource(R.string.library_remove_never_add),
                    stringResource(R.string.library_remove_never_add_hint),
                    review.neverAdd,
                    !review.running,
                ) { on -> presenter.setRemoveNeverAdd(on) }
                if (review.checking) {
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                        CircularProgressIndicator(Modifier.padding(2.dp), strokeWidth = 2.dp)
                        MutedText(stringResource(R.string.library_remove_checking))
                    }
                } else {
                    RemoveSummary(review)
                }
                review.error?.let { ErrorBanner(it) }
            }
        },
        confirmButton = {
            TextButton(onClick = { model.run { applyRemove() } }, enabled = review.canConfirm) {
                Text(stringResource(R.string.library_action_remove), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = { presenter.cancelRemove() }, enabled = !review.running) { Text(stringResource(R.string.library_cancel)) }
        },
    )
}

@Composable
private fun RemoveSummary(review: RemoveReview) {
    Text(pluralStringResource(R.plurals.library_remove_leave, review.toGo, review.toGo))
    if (review.filesShown) {
        if (review.files > 0) {
            MutedText(pluralStringResource(R.plurals.library_remove_files, review.files, review.files, LibraryFormat.bytes(review.bytes)))
        }
        if (review.subtitles > 0) MutedText(pluralStringResource(R.plurals.library_remove_subtitles, review.subtitles, review.subtitles))
        MutedText(
            if (review.deleteAtOnce) {
                stringResource(R.string.library_remove_at_once)
            } else {
                stringResource(R.string.library_remove_hold, review.holdingDays)
            },
        )
    } else {
        MutedText(stringResource(R.string.library_remove_files_stay))
    }
    if (review.activeDownloads > 0) {
        MutedText(pluralStringResource(R.plurals.library_remove_active, review.activeDownloads, review.activeDownloads))
    }
    if (review.filesShown && review.kept.isNotEmpty()) {
        Text(stringResource(R.string.library_remove_kept_head), style = MaterialTheme.typography.titleSmall)
        review.kept.forEach { kept ->
            MutedText(
                stringResource(
                    when (kept.reason) {
                        "found" -> R.string.library_remove_kept_found
                        "look_only" -> R.string.library_remove_kept_look_only
                        "missing" -> R.string.library_remove_kept_missing
                        "error" -> R.string.library_remove_kept_error
                        else -> R.string.library_remove_kept_protected
                    },
                    kept.count,
                ),
            )
        }
    }
    if (review.protectedNames.isNotEmpty()) {
        MutedText(stringResource(R.string.library_remove_protected, review.protectedNames.joinToString(", ")))
    }
    if (review.failedNames.isNotEmpty()) {
        MutedText(stringResource(R.string.library_remove_failed, review.failedNames.joinToString(", ")))
    }
}

@Composable
private fun ToggleLine(
    title: String,
    hint: String,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            MutedText(hint)
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
internal fun RelinkReviewDialog(
    review: RelinkReview,
    model: PresenterViewModel<LibraryPresenter>,
) {
    val presenter = model.presenter
    AlertDialog(
        onDismissRequest = { if (!review.running) presenter.cancelRelink() },
        title = { Text(stringResource(R.string.library_relink_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                when {
                    review.checking -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                            CircularProgressIndicator(Modifier.padding(2.dp), strokeWidth = 2.dp)
                            MutedText(stringResource(R.string.library_relink_checking))
                        }
                    }
                    review.isEmpty -> MutedText(stringResource(R.string.library_relink_none))
                    else -> {
                        MutedText(stringResource(R.string.library_relink_text))
                        review.rows.forEach { row -> RelinkRowLine(row, review.running, presenter) }
                        if (review.fine > 0) MutedText(pluralStringResource(R.plurals.library_relink_fine, review.fine, review.fine))
                    }
                }
                review.error?.let { ErrorBanner(it) }
            }
        },
        confirmButton = {
            if (!review.isEmpty) {
                TextButton(onClick = { model.run { applyRelink() } }, enabled = review.canConfirm) {
                    Text(pluralStringResource(R.plurals.library_relink_apply, review.linkCount, review.linkCount))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { presenter.cancelRelink() }, enabled = !review.running) {
                Text(stringResource(if (review.isEmpty) R.string.library_close else R.string.library_cancel))
            }
        },
    )
}

@Composable
private fun RelinkRowLine(
    row: RelinkRow,
    running: Boolean,
    presenter: LibraryPresenter,
) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Checkbox(
                checked = row.ticked,
                onCheckedChange = { presenter.toggleRelink(row.key) },
                enabled =
                    !running && row.chosen.isNotEmpty(),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    if (row.label.isEmpty()) row.name else stringResource(R.string.library_relink_row, row.name, row.label),
                    style = MaterialTheme.typography.titleSmall,
                )
                MutedText(stringResource(R.string.library_relink_missing, row.missing, row.folder))
            }
        }
        if (row.options.isEmpty()) {
            MutedText(stringResource(R.string.library_relink_no_folder), Modifier.padding(start = 48.dp))
        } else {
            Row(Modifier.padding(start = 48.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                OutlinedButton(onClick = { open = true }, enabled = !running) {
                    Text(row.chosen.ifEmpty { stringResource(R.string.library_relink_several) }, maxLines = 1)
                    Icon(Icons.Rounded.ExpandMore, contentDescription = null, modifier = Modifier.padding(start = 4.dp))
                }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    row.options.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.library_relink_found, option.folder, option.found)) },
                            onClick = {
                                open = false
                                presenter.chooseRelink(row.key, option.folder)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun LibraryBulkDialogs(
    state: LibraryState,
    model: PresenterViewModel<LibraryPresenter>,
) {
    state.removeReview?.let { RemoveReviewDialog(it, model) }
    state.relinkReview?.let { RelinkReviewDialog(it, model) }
}
