package ch.orellbuehler.acolyte.ui.cleanup

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ch.orellbuehler.acolyte.R
import ch.orellbuehler.acolyte.feature.Phase
import ch.orellbuehler.acolyte.feature.Tone
import ch.orellbuehler.acolyte.feature.cleanup.CleanupRuleRow
import ch.orellbuehler.acolyte.feature.cleanup.CleanupRuleState
import ch.orellbuehler.acolyte.ui.LocalSdk
import ch.orellbuehler.acolyte.ui.components.NoticeBanner
import ch.orellbuehler.acolyte.ui.components.ScreenScaffold
import ch.orellbuehler.acolyte.ui.components.StatusChip
import ch.orellbuehler.acolyte.ui.components.StatusContent
import ch.orellbuehler.acolyte.ui.requests.ConfirmDialog
import ch.orellbuehler.acolyte.ui.requests.Hint
import ch.orellbuehler.acolyte.ui.requests.NotAllowed
import ch.orellbuehler.acolyte.ui.theme.Spacing
import kotlinx.coroutines.launch

@Composable
fun CleanupRulesScreen(onBack: () -> Unit) {
    val sdk = LocalSdk.current
    val viewModel = viewModel { CleanupRulesViewModel(sdk) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var previewId by rememberSaveable { mutableLongStateOf(0L) }
    var removeId by rememberSaveable { mutableLongStateOf(0L) }
    val needsPreview = stringResource(R.string.cleanup_needs_preview)
    val editor = state.editor
    CleanupNoticeEffect(state.notice, host, viewModel::dismissNotice)
    BackHandler(enabled = editor != null) { viewModel.closeEditor() }
    ScreenScaffold(
        title =
            stringResource(
                when {
                    editor == null -> R.string.cleanup_title
                    editor.isNew -> R.string.cleanup_add
                    else -> R.string.cleanup_edit
                },
            ),
        onBack = if (editor != null) viewModel::closeEditor else onBack,
        actions = {
            if (editor == null && state.allowed && state.status.phase == Phase.READY && !state.isEmpty) {
                TextButton(onClick = viewModel::openNew) { Text(stringResource(R.string.cleanup_add)) }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                !state.allowed -> NotAllowed()
                editor != null -> CleanupEditorForm(state, editor, viewModel)
                else ->
                    StatusContent(status = state.status, isEmpty = false, onRefresh = viewModel::refresh) {
                        LazyColumn(
                            contentPadding = PaddingValues(bottom = 48.dp),
                            verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
                        ) {
                            item(key = "about") {
                                Hint(stringResource(R.string.cleanup_about), Modifier.padding(horizontal = Spacing.Screen))
                            }
                            if (!state.watchHistory) item(key = "watch-off") { NoticeBanner(stringResource(R.string.cleanup_watch_off)) }
                            if (state.isEmpty) {
                                item(key = "none") {
                                    Column(
                                        Modifier.fillMaxWidth().padding(horizontal = Spacing.Screen, vertical = Spacing.XLarge),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
                                    ) {
                                        Text(stringResource(R.string.cleanup_none), style = MaterialTheme.typography.titleMedium)
                                        Button(onClick = viewModel::openNew) { Text(stringResource(R.string.cleanup_add)) }
                                    }
                                }
                            }
                            items(state.rows, key = { it.id }) { row ->
                                RuleCard(
                                    row,
                                    onPreview = {
                                        previewId = row.id
                                        viewModel.previewRule(row.id)
                                    },
                                    onTurnOn = {
                                        if (row.canTurnOn) viewModel.turnOn(row.id) else scope.launch { host.showSnackbar(needsPreview) }
                                    },
                                    onTurnOff = { viewModel.turnOff(row.id) },
                                    onEdit = { viewModel.openEdit(row.id) },
                                    onRemove = { removeId = row.id },
                                )
                            }
                        }
                    }
            }
            CleanupSnackbarHost(host)
        }
    }
    val preview = state.preview
    if (preview != null) {
        val rule =
            state.rows.firstOrNull {
                it.id == previewId && editor == null && it.state != CleanupRuleState.ON && it.canTurnOn && !it.busy
            }
        CleanupPreviewSheet(
            preview = preview,
            host = host,
            turnOn = rule?.takeIf { !preview.loading && preview.error == null },
            onKeep = viewModel::keep,
            onTurnOn = {
                viewModel.turnOn(it)
                viewModel.closePreview()
                previewId = 0L
            },
            onDismiss = {
                viewModel.closePreview()
                previewId = 0L
            },
        )
    }
    state.rows.firstOrNull { it.id == removeId }?.let { row ->
        ConfirmDialog(
            title = stringResource(R.string.cleanup_remove),
            text = stringResource(R.string.cleanup_remove_ask, row.name),
            confirm = stringResource(R.string.cleanup_remove),
            dismiss = stringResource(R.string.common_cancel),
            danger = true,
            onConfirm = {
                removeId = 0L
                viewModel.remove(row.id)
            },
            onDismiss = { removeId = 0L },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleCard(
    row: CleanupRuleRow,
    onPreview: () -> Unit,
    onTurnOn: () -> Unit,
    onTurnOff: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val on = row.state == CleanupRuleState.ON
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.Screen),
    ) {
        Column(Modifier.padding(Spacing.Large), verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    row.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (row.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Box {
                    IconButton(onClick = { menu = true }, enabled = !row.busy) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.library_more))
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.cleanup_edit)) }, onClick = {
                            menu = false
                            onEdit()
                        })
                        DropdownMenuItem(text = { Text(stringResource(R.string.cleanup_remove)) }, onClick = {
                            menu = false
                            onRemove()
                        })
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                StatusChip(stringResource(if (row.kind == "show") R.string.cleanup_shows else R.string.cleanup_movies), Tone.IDLE)
                StatusChip(stringResource(cleanupStateRes(row.state)), cleanupStateTone(row.state))
            }
            Hint(cleanupLineText(row.line))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                OutlinedButton(onClick = onPreview, enabled = !row.busy) { Text(stringResource(R.string.cleanup_preview)) }
                if (on) {
                    FilledTonalButton(onClick = onTurnOff, enabled = !row.busy) { Text(stringResource(R.string.cleanup_turn_off)) }
                } else {
                    FilledTonalButton(
                        onClick = onTurnOn,
                        enabled = !row.busy,
                        modifier = Modifier.alpha(if (row.canTurnOn) 1f else 0.5f),
                    ) { Text(stringResource(R.string.cleanup_turn_on)) }
                }
            }
        }
    }
}
