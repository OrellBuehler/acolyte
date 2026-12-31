package ch.orellbuehler.acolyte.ui.cleanup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ch.orellbuehler.acolyte.R
import ch.orellbuehler.acolyte.feature.cleanup.CleanupEditor
import ch.orellbuehler.acolyte.feature.cleanup.CleanupRulesState
import ch.orellbuehler.acolyte.ui.requests.FailText
import ch.orellbuehler.acolyte.ui.requests.Hint
import ch.orellbuehler.acolyte.ui.requests.PickerField
import ch.orellbuehler.acolyte.ui.requests.SwitchRow
import ch.orellbuehler.acolyte.ui.theme.Spacing

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CleanupEditorForm(
    state: CleanupRulesState,
    editor: CleanupEditor,
    viewModel: CleanupRulesViewModel,
) {
    val draft = editor.draft
    val folders =
        listOf(0L to stringResource(R.string.cleanup_all_folders)) + state.editorFolders.map { it.id to it.label }
    Column(Modifier.fillMaxSize().imePadding()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Spacing.Screen),
            verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
        ) {
            OutlinedTextField(
                value = draft.name,
                onValueChange = viewModel::setName,
                label = { Text(stringResource(R.string.cleanup_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(stringResource(R.string.cleanup_kind), style = MaterialTheme.typography.labelLarge)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = draft.kind == "movie",
                    onClick = { viewModel.setKind("movie") },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                ) { Text(stringResource(R.string.cleanup_movies), maxLines = 1) }
                SegmentedButton(
                    selected = draft.kind == "show",
                    onClick = { viewModel.setKind("show") },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                ) { Text(stringResource(R.string.cleanup_shows), maxLines = 1) }
            }
            PickerField(
                label = stringResource(R.string.cleanup_folder),
                options = folders,
                selected = draft.folder,
                onSelect = viewModel::setFolder,
            )
            Text(stringResource(R.string.cleanup_when), style = MaterialTheme.typography.titleMedium)
            SwitchRow(
                title = stringResource(R.string.cleanup_finished),
                checked = draft.finished,
                onChange = viewModel::setFinished,
                enabled = state.watchHistory || draft.finished,
                hint = if (state.watchHistory) null else stringResource(R.string.cleanup_watch_off),
            )
            if (draft.finished) {
                DaysField(
                    initial = draft.finishedDays?.toString().orEmpty(),
                    label = stringResource(R.string.cleanup_days),
                    suffix = stringResource(R.string.cleanup_days_ago),
                    maxDigits = 4,
                    onChange = viewModel::setFinishedDays,
                )
                if (state.people.isNotEmpty()) {
                    Hint(stringResource(R.string.cleanup_who))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                        state.people.forEach { person ->
                            val selected = person.key in draft.people
                            FilterChip(
                                selected = selected,
                                onClick = { viewModel.togglePerson(person.key) },
                                label = { Text(person.name.ifBlank { person.key }, maxLines = 1) },
                                leadingIcon = selectedIcon(selected),
                            )
                        }
                    }
                }
            }
            DaysField(
                initial = draft.lastWatched?.toString().orEmpty(),
                label = stringResource(R.string.cleanup_last_watched),
                suffix = stringResource(R.string.cleanup_days_ago),
                maxDigits = 4,
                onChange = viewModel::setLastWatched,
            )
            DaysField(
                initial = draft.addedUnwatched?.toString().orEmpty(),
                label = stringResource(R.string.cleanup_added_unwatched),
                suffix = stringResource(R.string.cleanup_days_ago),
                maxDigits = 4,
                onChange = viewModel::setAddedUnwatched,
            )
            if (state.users.isNotEmpty()) {
                Text(stringResource(R.string.cleanup_asked_by), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                    state.users.forEach { user ->
                        val selected = user.id in draft.askedBy
                        FilterChip(
                            selected = selected,
                            onClick = { viewModel.toggleAsker(user.id) },
                            label = { Text(user.label, maxLines = 1) },
                            leadingIcon = selectedIcon(selected),
                        )
                    }
                }
            }
            OutlinedTextField(
                value = draft.collection,
                onValueChange = viewModel::setCollection,
                label = { Text(stringResource(R.string.cleanup_in_collection)) },
                placeholder = { Text(stringResource(R.string.cleanup_collection_example)) },
                supportingText = { Text(stringResource(R.string.cleanup_collection_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Hint(stringResource(R.string.cleanup_all_must))
            DaysField(
                initial = draft.grace?.toString().orEmpty(),
                label = stringResource(R.string.cleanup_grace),
                suffix = stringResource(R.string.cleanup_days),
                maxDigits = 3,
                onChange = viewModel::setGrace,
            )
            SwitchRow(stringResource(R.string.cleanup_never_add), draft.neverAdd, viewModel::setNeverAdd)
            SwitchRow(stringResource(R.string.cleanup_plex_label), draft.plexLabel, viewModel::setPlexLabel)
            Hint(stringResource(R.string.cleanup_safety))
            editor.error?.let { FailText(cleanupErrorText(it)) }
        }
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
            Row(
                Modifier.padding(Spacing.Medium).navigationBarsPadding().fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = viewModel::previewDraft, enabled = draft.ready && !editor.saving) {
                    Text(stringResource(R.string.cleanup_preview))
                }
                Button(onClick = viewModel::save, enabled = editor.canSave) {
                    if (editor.saving) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text(stringResource(R.string.cleanup_save))
                    }
                }
            }
        }
    }
}

private fun selectedIcon(selected: Boolean): (@Composable () -> Unit)? =
    if (selected) ({ Icon(Icons.Rounded.Done, contentDescription = null, Modifier.size(18.dp)) }) else null

@Composable
private fun DaysField(
    initial: String,
    label: String,
    suffix: String,
    maxDigits: Int,
    onChange: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    OutlinedTextField(
        value = text,
        onValueChange = { next ->
            text = next.filter { it.isDigit() }.take(maxDigits)
            onChange(text)
        },
        label = { Text(label) },
        suffix = { Text(suffix) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
    )
}
