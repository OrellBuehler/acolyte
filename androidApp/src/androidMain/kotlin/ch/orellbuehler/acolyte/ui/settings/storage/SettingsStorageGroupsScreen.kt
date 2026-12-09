package ch.orellbuehler.acolyte.ui.settings.storage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ch.orellbuehler.acolyte.R
import ch.orellbuehler.acolyte.feature.Tone
import ch.orellbuehler.acolyte.feature.settings.storage.SettingsStorageGroupEditor
import ch.orellbuehler.acolyte.feature.settings.storage.SettingsStorageGroupRow
import ch.orellbuehler.acolyte.feature.settings.storage.SettingsStorageGroupsState
import ch.orellbuehler.acolyte.feature.settings.storage.SettingsStorageStrategy
import ch.orellbuehler.acolyte.ui.LocalSdk
import ch.orellbuehler.acolyte.ui.components.ScreenScaffold
import ch.orellbuehler.acolyte.ui.components.StatusChip
import ch.orellbuehler.acolyte.ui.components.StatusContent
import ch.orellbuehler.acolyte.ui.library.LibraryFormat
import ch.orellbuehler.acolyte.ui.requests.ConfirmDialog
import ch.orellbuehler.acolyte.ui.requests.FailText
import ch.orellbuehler.acolyte.ui.requests.Hint
import ch.orellbuehler.acolyte.ui.requests.NotAllowed
import ch.orellbuehler.acolyte.ui.requests.PickerField
import ch.orellbuehler.acolyte.ui.requests.SettingsCard
import ch.orellbuehler.acolyte.ui.requests.SwitchRow
import ch.orellbuehler.acolyte.ui.settings.server.noticeWithError
import ch.orellbuehler.acolyte.ui.settings.server.serverErrorLine
import ch.orellbuehler.acolyte.ui.theme.Spacing

@Composable
fun SettingsStorageGroupsScreen(onBack: () -> Unit) {
    val sdk = LocalSdk.current
    val viewModel = viewModel { SettingsStorageGroupsViewModel(sdk) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var removing by rememberSaveable { mutableLongStateOf(0L) }
    val failed = state.error?.let { noticeWithError(stringResource(R.string.settings_storage_groups_save_failed), it) }
    LaunchedEffect(state.error) {
        if (failed != null) {
            snackbar.showSnackbar(failed)
            viewModel.dismissError()
        }
    }
    val saved = stringResource(R.string.settings_storage_groups_saved)
    LaunchedEffect(state.savedCount) {
        if (state.savedCount > 0) snackbar.showSnackbar(saved)
    }
    ScreenScaffold(title = stringResource(R.string.settings_storage_groups_title), onBack = onBack) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (!state.allowed) {
                NotAllowed()
            } else {
                StatusContent(status = state.status, isEmpty = false, onRefresh = viewModel::refresh) {
                    GroupsList(state, viewModel) { removing = it }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
    }
    state.groups.firstOrNull { it.id == removing }?.let { row ->
        ConfirmDialog(
            title = stringResource(R.string.settings_storage_groups_remove),
            text = stringResource(R.string.settings_storage_groups_remove_ask, row.name),
            confirm = stringResource(R.string.settings_storage_groups_remove),
            dismiss = stringResource(R.string.common_cancel),
            onConfirm = {
                removing = 0L
                viewModel.remove(row.id)
            },
            onDismiss = { removing = 0L },
            danger = true,
        )
    }
    state.editor?.let { editor -> GroupSheet(editor, viewModel) }
}

@Composable
private fun GroupsList(
    state: SettingsStorageGroupsState,
    viewModel: SettingsStorageGroupsViewModel,
    onRemove: (Long) -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
    ) {
        if (state.busy) item(key = "busy") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        item(key = "use") {
            SettingsCard(
                stringResource(R.string.settings_storage_groups_use),
                subtitle = stringResource(R.string.settings_storage_groups_desc),
            ) {
                SwitchRow(
                    title = stringResource(R.string.settings_storage_groups_use_label),
                    checked = state.on,
                    onChange = viewModel::setOn,
                    hint = stringResource(R.string.settings_storage_groups_use_hint),
                    enabled = state.canEdit && !state.busy,
                )
            }
        }
        if (state.on) {
            if (state.groups.isEmpty()) {
                item(key = "none") {
                    Hint(stringResource(R.string.settings_storage_groups_none), Modifier.padding(horizontal = Spacing.Screen))
                }
            }
            items(state.groups, key = { it.id }) { row -> GroupCard(row, state, viewModel, onRemove) }
            if (state.places.isNotEmpty()) item(key = "places") { PlacesCard(state) }
            if (state.canEdit) {
                item(key = "add") {
                    Button(onClick = viewModel::openNew, modifier = Modifier.padding(horizontal = Spacing.Screen)) {
                        Text(stringResource(R.string.settings_storage_groups_add))
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupCard(
    row: SettingsStorageGroupRow,
    state: SettingsStorageGroupsState,
    viewModel: SettingsStorageGroupsViewModel,
    onRemove: (Long) -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.Screen),
    ) {
        Column(Modifier.padding(Spacing.Large), verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.XSmall)) {
                Text(row.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (state.canEdit && state.groups.size > 1) {
                    IconButton(onClick = { viewModel.move(row.id, -1) }, enabled = row.canUp && !state.busy) {
                        Icon(Icons.Rounded.ExpandLess, contentDescription = stringResource(R.string.settings_storage_groups_up))
                    }
                    IconButton(onClick = { viewModel.move(row.id, 1) }, enabled = row.canDown && !state.busy) {
                        Icon(Icons.Rounded.ExpandMore, contentDescription = stringResource(R.string.settings_storage_groups_down))
                    }
                }
                if (row.enabled) {
                    StatusChip(stringResource(R.string.settings_storage_groups_priority, row.position), Tone.INFO)
                } else {
                    StatusChip(stringResource(R.string.settings_storage_groups_off), Tone.IDLE)
                }
            }
            val keeps =
                if (row.minFreeSpace > 0) {
                    " · " + stringResource(R.string.settings_storage_groups_keeps, LibraryFormat.bytes(row.minFreeSpace))
                } else {
                    ""
                }
            Hint(storageStrategyText(row.strategy) + keeps)
            if (row.folders.isEmpty()) {
                Hint(stringResource(R.string.settings_storage_groups_no_folders))
            } else {
                row.folders.forEach { folder ->
                    Text(folder.label, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            if (state.canEdit) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                    TextButton(onClick = { viewModel.openEdit(row.id) }, enabled = !state.busy) {
                        Text(stringResource(R.string.settings_storage_groups_edit))
                    }
                    TextButton(onClick = { viewModel.setEnabled(row.id, !row.enabled) }, enabled = !state.busy) {
                        val label = if (row.enabled) R.string.settings_storage_groups_turn_off else R.string.settings_storage_groups_turn_on
                        Text(stringResource(label))
                    }
                    TextButton(onClick = { onRemove(row.id) }, enabled = !state.busy) {
                        Text(stringResource(R.string.settings_storage_groups_remove), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
private fun PlacesCard(state: SettingsStorageGroupsState) {
    SettingsCard(stringResource(R.string.settings_storage_groups_place_title)) {
        state.places.forEach { line ->
            Text(storageKindText(line.kind) + ": " + storagePlaceText(line), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupSheet(
    editor: SettingsStorageGroupEditor,
    viewModel: SettingsStorageGroupsViewModel,
) {
    ModalBottomSheet(
        onDismissRequest = viewModel::closeEditor,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = Spacing.Screen)
                .padding(bottom = Spacing.XLarge),
            verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
        ) {
            Text(
                stringResource(if (editor.isNew) R.string.settings_storage_groups_add else R.string.settings_storage_groups_edit),
                style = MaterialTheme.typography.titleLarge,
            )
            OutlinedTextField(
                value = editor.name,
                onValueChange = viewModel::setName,
                label = { Text(stringResource(R.string.settings_storage_groups_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            PickerField(
                label = stringResource(R.string.settings_storage_groups_strategy),
                options = SettingsStorageStrategy.entries.map { it to storageStrategyText(it) },
                selected = editor.strategy,
                onSelect = viewModel::setStrategy,
                hint = storageStrategyHint(editor.strategy),
            )
            OutlinedTextField(
                value = editor.minFreeGb,
                onValueChange = viewModel::setMinFree,
                label = { Text(stringResource(R.string.settings_storage_groups_min_free)) },
                supportingText = { Text(stringResource(R.string.settings_storage_groups_min_free_hint)) },
                isError = !editor.minFreeValid,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
            SwitchRow(
                title = stringResource(R.string.settings_storage_groups_enabled),
                checked = editor.enabled,
                onChange = viewModel::setGroupEnabled,
            )
            Text(stringResource(R.string.settings_storage_groups_folders), style = MaterialTheme.typography.titleSmall)
            editor.choices.forEach { choice ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = choice.picked,
                        onCheckedChange = { viewModel.toggleFolder(choice.id, it) },
                        enabled = !choice.locked,
                    )
                    Column(Modifier.weight(1f)) {
                        Text(choice.label, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val other =
                            if (choice.locked) " · " + stringResource(R.string.settings_storage_groups_in_other, choice.otherGroup) else ""
                        Hint(storageKindText(choice.kind) + other)
                    }
                }
            }
            if (editor.order.size > 1) {
                Text(stringResource(R.string.settings_storage_groups_order), style = MaterialTheme.typography.titleSmall)
                Hint(stringResource(R.string.settings_storage_groups_order_hint))
                editor.order.forEachIndexed { index, choice ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(choice.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        IconButton(onClick = { viewModel.moveFolder(choice.id, -1) }, enabled = index > 0) {
                            Icon(Icons.Rounded.ExpandLess, contentDescription = stringResource(R.string.settings_storage_groups_up))
                        }
                        IconButton(onClick = { viewModel.moveFolder(choice.id, 1) }, enabled = index < editor.order.size - 1) {
                            Icon(Icons.Rounded.ExpandMore, contentDescription = stringResource(R.string.settings_storage_groups_down))
                        }
                    }
                }
            }
            editor.error?.let { FailText(serverErrorLine(it)) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = viewModel::closeEditor) { Text(stringResource(R.string.common_cancel)) }
                Button(
                    onClick = viewModel::save,
                    enabled = editor.canSave,
                    modifier = Modifier.padding(start = Spacing.Small),
                ) { Text(stringResource(R.string.settings_storage_groups_save)) }
            }
        }
    }
}
