package ch.orellbuehler.acolyte.ui.title

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ch.orellbuehler.acolyte.R
import ch.orellbuehler.acolyte.api.model.HeldBetterCopy
import ch.orellbuehler.acolyte.feature.title.HeldAsk
import ch.orellbuehler.acolyte.feature.title.HeldFactKind
import ch.orellbuehler.acolyte.feature.title.TitlePageExtras
import ch.orellbuehler.acolyte.feature.title.TitleState
import ch.orellbuehler.acolyte.feature.title.TrailerRow
import ch.orellbuehler.acolyte.feature.title.TrailerWord
import ch.orellbuehler.acolyte.feature.title.VersionStopPresenter
import ch.orellbuehler.acolyte.ui.components.ErrorBanner
import ch.orellbuehler.acolyte.ui.theme.Spacing
import ch.orellbuehler.acolyte.ui.theme.acolyte

@Composable
fun CustomNameForm(
    state: TitleState,
    viewModel: TitleViewModel,
) {
    var name by rememberSaveable { mutableStateOf(state.name) }
    SheetTitle(stringResource(R.string.titlepage_custom_name), stringResource(R.string.titlepage_custom_name_hint))
    Column(Modifier.padding(horizontal = Spacing.Screen), verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(200) },
            label = { Text(stringResource(R.string.titlepage_custom_name)) },
            supportingText = { Text(stringResource(R.string.titlepage_custom_name_original, state.providerName)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            stringResource(R.string.titlepage_custom_name_rename_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
            TextButton(onClick = viewModel::close) { Text(stringResource(R.string.common_cancel)) }
            if (state.customName) {
                TextButton(onClick = {
                    viewModel.launch { viewModel.presenter.setCustomName(state.providerName) }
                    viewModel.close()
                }) { Text(stringResource(R.string.titlepage_custom_name_use_original)) }
            }
            Button(
                onClick = {
                    viewModel.launch { viewModel.presenter.setCustomName(name) }
                    viewModel.close()
                },
                enabled = name.isNotBlank(),
            ) { Text(stringResource(R.string.title_save)) }
        }
    }
}

@Composable
fun HeldBetterContent(
    state: TitleState,
    viewModel: TitleViewModel,
) {
    SheetTitle(stringResource(R.string.titlepage_better_title), state.name)
    FeedbackEffect(state.feedback)
    Column(Modifier.padding(horizontal = Spacing.Screen), verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        state.heldBetter.forEach { copy -> HeldBetterCopyView(copy, state, viewModel) }
    }
}

@Composable
private fun HeldBetterCopyView(
    copy: HeldBetterCopy,
    state: TitleState,
    viewModel: TitleViewModel,
) {
    val loc = locale()
    var confirm by rememberSaveable(copy.candidate.id) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.XSmall)) {
        Text(copy.candidate.name, style = MaterialTheme.typography.titleSmall)
        val target = listOf(copy.version, copy.episode).filter { it.isNotBlank() }.joinToString(" · ")
        if (target.isNotBlank()) {
            Text(
                stringResource(R.string.titlepage_better_for, target),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row {
            Text("", Modifier.weight(1.2f))
            Text(stringResource(R.string.titlepage_better_current), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
            Text(stringResource(R.string.titlepage_better_waiting), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
        }
        TitlePageExtras.heldRows(copy).forEach { row ->
            val label =
                when (row.kind) {
                    HeldFactKind.RESOLUTION -> R.string.titlepage_better_fact_resolution
                    HeldFactKind.SOURCE -> R.string.titlepage_better_fact_source
                    HeldFactKind.HDR -> R.string.titlepage_better_fact_hdr
                    HeldFactKind.AUDIO -> R.string.titlepage_better_fact_audio
                    HeldFactKind.LANGUAGES -> R.string.titlepage_better_fact_languages
                    HeldFactKind.GROUP -> R.string.titlepage_better_fact_group
                    HeldFactKind.SIZE -> R.string.titlepage_better_fact_size
                    HeldFactKind.POINTS -> R.string.titlepage_better_fact_points
                }
            val was = if (row.kind == HeldFactKind.SIZE) formatBytes(row.wasBytes, loc) else row.was
            val now = if (row.kind == HeldFactKind.SIZE) formatBytes(row.nowBytes, loc) else row.now
            Row {
                Text(stringResource(label), Modifier.weight(1.2f), style = MaterialTheme.typography.bodySmall)
                Text(was.ifBlank { "—" }, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                Text(now.ifBlank { "—" }, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (confirm) Text(stringResource(R.string.titlepage_better_warn), color = MaterialTheme.acolyte.failText)
        Button(
            onClick = {
                viewModel.launch {
                    val sent = viewModel.presenter.replaceWithHeld(copy, force = confirm || copy.candidate.needsForce)
                    if (!sent) confirm = true else viewModel.close()
                }
            },
            enabled = state.busy != "held-${copy.candidate.id}",
        ) { Text(stringResource(if (confirm) R.string.titlepage_better_anyway else R.string.titlepage_better_replace)) }
        HorizontalDivider(Modifier.padding(top = Spacing.Small))
    }
}

@Composable
fun trailerWords(row: TrailerRow): String =
    when (row.word) {
        TrailerWord.SAVING -> stringResource(R.string.titlepage_trailer_saving)
        TrailerWord.SAVED -> stringResource(R.string.titlepage_trailer_saved)
        TrailerWord.SAVED_AT -> stringResource(R.string.titlepage_trailer_saved_at, "${row.height}p")
        TrailerWord.PRESENT -> stringResource(R.string.titlepage_trailer_present)
        TrailerWord.NONE -> stringResource(R.string.titlepage_trailer_none)
        TrailerWord.FAILED -> stringResource(R.string.titlepage_trailer_failed)
        TrailerWord.MISSING -> stringResource(R.string.titlepage_trailer_missing)
    }

@Composable
fun SavedTrailerRow(
    state: TitleState,
    viewModel: TitleViewModel,
) {
    val row = state.trailerRow ?: return
    LaunchedEffect(row.saving) { if (row.saving) viewModel.presenter.pollTrailer() }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.titlepage_trailer), style = MaterialTheme.typography.titleSmall)
            Text(trailerWords(row), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (row.canDownload) {
            OutlinedButton(
                onClick = { viewModel.launch { viewModel.presenter.saveTrailer() } },
                enabled = !state.trailerAsking && !row.saving,
            ) { Text(stringResource(if (row.again) R.string.titlepage_trailer_again else R.string.titlepage_trailer_download)) }
        }
    }
}

@Composable
fun StopVersionContent(
    presenter: VersionStopPresenter,
    viewModel: TitleViewModel,
) {
    val state by presenter.state.collectAsStateWithLifecycle()
    LaunchedEffect(presenter) { presenter.load() }
    LaunchedEffect(state.done) { if (state.done) viewModel.close() }
    FeedbackEffect(state.feedback)
    SheetTitle(
        stringResource(if (state.deleteFiles) R.string.titlepage_version_stop_delete else R.string.titlepage_version_stop, state.label),
    )
    Column(Modifier.padding(horizontal = Spacing.Screen), verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        state.planError?.let { ErrorBanner(it) }
        if (state.deleteFiles && state.plan == null && state.planError == null) CircularProgressIndicator()
        if (state.needsAcknowledge) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = false, onCheckedChange = { viewModel.launch { presenter.acknowledge() } })
                Text(stringResource(R.string.titlepage_version_understand), style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (state.blockedWhy.isNotEmpty()) Text(state.blockedWhy, color = MaterialTheme.acolyte.failText)
        if (state.deleteFiles && state.plan != null && !state.needsAcknowledge && state.blockedWhy.isEmpty()) {
            val body =
                when {
                    state.stopOnly -> stringResource(R.string.titlepage_version_stop_confirm, state.label)
                    state.forGood -> stringResource(R.string.titlepage_version_for_good_confirm, state.label, state.files)
                    else -> stringResource(R.string.titlepage_version_delete_confirm, state.label, state.files)
                }
            Text(body, style = MaterialTheme.typography.bodyMedium)
            if (state.staying > 0 && !state.stopOnly) Text(stringResource(R.string.titlepage_version_files_stay, state.staying))
        } else if (!state.deleteFiles) {
            Text(stringResource(R.string.titlepage_version_stop_confirm, state.label), style = MaterialTheme.typography.bodyMedium)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
            TextButton(onClick = viewModel::close) { Text(stringResource(R.string.common_cancel)) }
            Button(onClick = { viewModel.launch { presenter.apply() } }, enabled = state.ready) {
                Text(
                    stringResource(
                        if (state.deleteFiles &&
                            !state.stopOnly
                        ) {
                            R.string.titlepage_version_delete_yes
                        } else {
                            R.string.titlepage_version_stop_yes
                        },
                    ),
                )
            }
        }
    }
}

@Composable
fun HeldAskDialog(
    ask: HeldAsk,
    viewModel: TitleViewModel,
) {
    AlertDialog(
        onDismissRequest = { viewModel.presenter.dismissHeldAsk() },
        title = { Text(stringResource(R.string.title_remove_version, ask.label)) },
        text = { Text(stringResource(R.string.titlepage_version_remove_held, ask.label, ask.files)) },
        confirmButton = {
            TextButton(onClick = { viewModel.launch { viewModel.presenter.removeVersion(ask.versionId, dropHeld = true) } }) {
                Text(stringResource(R.string.title_remove), color = MaterialTheme.acolyte.failText)
            }
        },
        dismissButton = { TextButton(onClick = { viewModel.presenter.dismissHeldAsk() }) { Text(stringResource(R.string.common_cancel)) } },
    )
}

@Composable
fun betterWaitingText(count: Int): String = pluralStringResource(R.plurals.titlepage_better_count, count, count)
