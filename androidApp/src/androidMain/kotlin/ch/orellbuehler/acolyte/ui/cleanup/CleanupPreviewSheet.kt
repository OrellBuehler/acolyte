package ch.orellbuehler.acolyte.ui.cleanup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import ch.orellbuehler.acolyte.R
import ch.orellbuehler.acolyte.api.model.CleanupMatch
import ch.orellbuehler.acolyte.feature.Tone
import ch.orellbuehler.acolyte.feature.cleanup.CleanupPreviewState
import ch.orellbuehler.acolyte.feature.cleanup.CleanupRuleRow
import ch.orellbuehler.acolyte.ui.components.NoticeBanner
import ch.orellbuehler.acolyte.ui.components.StatusChip
import ch.orellbuehler.acolyte.ui.library.LibraryFormat
import ch.orellbuehler.acolyte.ui.requests.FailText
import ch.orellbuehler.acolyte.ui.requests.Hint
import ch.orellbuehler.acolyte.ui.theme.Spacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CleanupPreviewSheet(
    preview: CleanupPreviewState,
    host: SnackbarHostState,
    turnOn: CleanupRuleRow?,
    onKeep: (Long) -> Unit,
    onTurnOn: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Box(Modifier.fillMaxWidth()) {
            LazyColumn(
                contentPadding = PaddingValues(bottom = Spacing.XLarge),
                verticalArrangement = Arrangement.spacedBy(Spacing.Small),
            ) {
                item(key = "title") {
                    Text(
                        stringResource(R.string.cleanup_preview_of, preview.name),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(horizontal = Spacing.Screen),
                    )
                }
                val error = preview.error
                when {
                    preview.loading ->
                        item(key = "loading") {
                            Box(Modifier.fillMaxWidth().padding(Spacing.XLarge), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        }
                    error != null ->
                        item(key = "error") {
                            FailText(
                                stringResource(R.string.cleanup_preview_failed) + "\n" + cleanupErrorText(error),
                                Modifier.padding(horizontal = Spacing.Screen),
                            )
                        }
                    else -> {
                        item(key = "summary") {
                            Text(
                                if (preview.matches.isEmpty()) {
                                    stringResource(R.string.cleanup_nothing)
                                } else {
                                    stringResource(
                                        R.string.cleanup_preview_line,
                                        preview.matches.size,
                                        preview.folderTitles,
                                        LibraryFormat.bytes(preview.bytes),
                                    )
                                },
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.padding(horizontal = Spacing.Screen),
                            )
                        }
                        if (preview.unread) item(key = "unread") { NoticeBanner(stringResource(R.string.cleanup_unread)) }
                        if (preview.tooWide) item(key = "wide") { NoticeBanner(stringResource(R.string.cleanup_too_wide)) }
                        if (turnOn != null) {
                            item(key = "turn-on") {
                                Button(onClick = { onTurnOn(turnOn.id) }, modifier = Modifier.padding(horizontal = Spacing.Screen)) {
                                    Text(stringResource(R.string.cleanup_turn_on))
                                }
                            }
                        }
                        items(preview.matches, key = { "match-${it.titleId}" }) { match -> MatchRow(match, onKeep) }
                        if (preview.skipped.isNotEmpty()) {
                            item(key = "divider") { HorizontalDivider(Modifier.padding(horizontal = Spacing.Screen)) }
                            item(key = "skipped") {
                                Text(
                                    stringResource(R.string.cleanup_skipped),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = Spacing.Screen),
                                )
                            }
                        }
                        items(preview.skipped, key = { "skip-${it.titleId}" }) { match -> SkippedRow(match) }
                    }
                }
            }
            CleanupSnackbarHost(host)
        }
    }
}

private fun titleLine(match: CleanupMatch): String = if (match.year > 0) "${match.name} (${match.year})" else match.name

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MatchRow(
    match: CleanupMatch,
    onKeep: (Long) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Spacing.Screen),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.Small),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.XSmall)) {
            Text(titleLine(match), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Hint(LibraryFormat.bytes(match.bytes))
            if (match.why.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.Small),
                    verticalArrangement = Arrangement.spacedBy(Spacing.XSmall),
                ) {
                    match.why.forEach { StatusChip(cleanupWhyText(it), Tone.IDLE) }
                }
            }
        }
        TextButton(onClick = { onKeep(match.titleId) }) { Text(stringResource(R.string.cleanup_keep)) }
    }
}

@Composable
private fun SkippedRow(match: CleanupMatch) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Spacing.Screen).alpha(0.7f),
        verticalArrangement = Arrangement.spacedBy(Spacing.XSmall),
    ) {
        Text(titleLine(match), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Hint(listOf(LibraryFormat.bytes(match.bytes), cleanupSkipText(match.skip)).filter { it.isNotBlank() }.joinToString(" · "))
    }
}
