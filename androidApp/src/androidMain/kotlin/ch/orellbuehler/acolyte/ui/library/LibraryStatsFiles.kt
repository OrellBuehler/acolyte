package ch.orellbuehler.acolyte.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ch.orellbuehler.acolyte.R
import ch.orellbuehler.acolyte.feature.library.LibraryStatsPresenter
import ch.orellbuehler.acolyte.feature.library.StatsCheckResult
import ch.orellbuehler.acolyte.feature.library.StatsFileRow
import ch.orellbuehler.acolyte.feature.library.StatsFilesState
import ch.orellbuehler.acolyte.ui.components.ErrorBanner
import ch.orellbuehler.acolyte.ui.nav.Routes
import ch.orellbuehler.acolyte.ui.theme.Spacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StatsFilesSheet(
    files: StatsFilesState,
    model: PresenterViewModel<LibraryStatsPresenter>,
    open: (Any) -> Unit,
) {
    fun openTitle(row: StatsFileRow) {
        model.presenter.closeFiles()
        open(if (files.kind == "music") Routes.musicLibraryArtist(row.titleId) else Routes.libraryTitle(row.titleId))
    }
    ModalBottomSheet(
        onDismissRequest = { model.presenter.closeFiles() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        LazyColumn(
            Modifier.fillMaxWidth().navigationBarsPadding(),
            contentPadding = PaddingValues(start = Spacing.Screen, end = Spacing.Screen, bottom = Spacing.XLarge),
            verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
        ) {
            item(key = "head") {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.XSmall)) {
                    Text(filesTitle(files), style = MaterialTheme.typography.titleMedium)
                    MutedText(pluralStringResource(R.plurals.library_stats_files_n, files.total, files.total))
                }
            }
            if (files.rows.isNotEmpty()) {
                item(key = "check") {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
                        OutlinedButton(onClick = { model.run { checkFiles() } }, enabled = files.canCheck) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.padding(end = Spacing.Small))
                            Text(stringResource(if (files.checking) R.string.library_stats_checking else R.string.library_stats_check_now))
                        }
                        if (files.checking || files.checked.isNotEmpty()) {
                            MutedText(pluralStringResource(R.plurals.library_stats_files_n, files.checked.size, files.checked.size))
                        }
                    }
                }
            }
            files.error?.let { error -> item(key = "error") { ErrorBanner(error) } }
            if (files.checked.isNotEmpty()) {
                files.groups.forEach { group ->
                    item(key = "group-${group.result}") {
                        Text(
                            stringResource(R.string.library_stats_files_head, checkGroupName(group.result), group.files.size.toString()),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(top = Spacing.Small),
                        )
                    }
                    items(group.files, key = { "checked-${it.id}" }) { row ->
                        FileLine(row.title, row.path, row.details, null, null)
                    }
                }
            } else {
                items(files.rows, key = { "file-${it.id}" }) { row ->
                    FileLine(row.title, row.path, "", LibraryFormat.bytes(row.size)) { openTitle(row) }
                }
                if (files.loading) {
                    item(key = "loading") { Centered { CircularProgressIndicator(Modifier.padding(4.dp)) } }
                } else if (files.hasMore) {
                    item(key = "more") {
                        TextButton(onClick = { model.run { loadMoreFiles() } }) { Text(stringResource(R.string.library_stats_show_more)) }
                    }
                } else if (files.rows.isEmpty() && files.error == null) {
                    item(key = "none") { MutedText(stringResource(R.string.library_stats_files_none)) }
                }
            }
        }
    }
}

@Composable
private fun FileLine(
    title: String,
    path: String,
    details: String,
    size: String?,
    onClick: (() -> Unit)?,
) {
    Column(
        Modifier.fillMaxWidth().let { if (onClick != null) it.clickable(onClick = onClick) else it }.padding(vertical = Spacing.XSmall),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                color = if (onClick != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (size != null) MutedText(size)
        }
        if (details.isNotEmpty()) MutedText(details)
        MutedText(path)
    }
}

@Composable
private fun filesTitle(files: StatsFilesState): String =
    if (files.bucket == "unchecked") {
        bucketName(files.fact, files.bucket)
    } else {
        stringResource(R.string.library_stats_files_head, factName(files.fact), bucketName(files.fact, files.bucket))
    }

@Composable
private fun checkGroupName(result: StatsCheckResult): String =
    stringResource(
        when (result) {
            StatsCheckResult.FAILED -> R.string.library_stats_value_unknown
            StatsCheckResult.MISSING -> R.string.library_stats_group_missing
            StatsCheckResult.UNSUPPORTED -> R.string.library_stats_value_unsupported
            StatsCheckResult.READ -> R.string.library_stats_group_read
        },
    )
