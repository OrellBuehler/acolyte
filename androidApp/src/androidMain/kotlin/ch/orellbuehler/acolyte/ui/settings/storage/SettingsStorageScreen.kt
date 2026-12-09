package ch.orellbuehler.acolyte.ui.settings.storage

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ch.orellbuehler.acolyte.R
import ch.orellbuehler.acolyte.feature.settings.storage.SETTINGS_STORAGE_RANGES
import ch.orellbuehler.acolyte.feature.settings.storage.SettingsStoragePart
import ch.orellbuehler.acolyte.feature.settings.storage.SettingsStoragePartRow
import ch.orellbuehler.acolyte.feature.settings.storage.SettingsStorageState
import ch.orellbuehler.acolyte.ui.LocalSdk
import ch.orellbuehler.acolyte.ui.components.ScreenScaffold
import ch.orellbuehler.acolyte.ui.components.StatusContent
import ch.orellbuehler.acolyte.ui.library.LibraryFormat
import ch.orellbuehler.acolyte.ui.requests.ConfirmDialog
import ch.orellbuehler.acolyte.ui.requests.Hint
import ch.orellbuehler.acolyte.ui.requests.NotAllowed
import ch.orellbuehler.acolyte.ui.requests.PickerField
import ch.orellbuehler.acolyte.ui.requests.SettingsCard
import ch.orellbuehler.acolyte.ui.theme.Spacing
import kotlin.math.max

@Composable
fun SettingsStorageScreen(onBack: () -> Unit) {
    val sdk = LocalSdk.current
    val viewModel = viewModel { SettingsStorageViewModel(sdk) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var clearing by rememberSaveable { mutableStateOf<String?>(null) }
    val notice = state.notice
    val noticeText = notice?.let { storageNoticeText(it) }
    LaunchedEffect(notice?.id) {
        if (notice != null && noticeText != null) {
            snackbar.showSnackbar(noticeText)
            viewModel.dismissNotice()
        }
    }
    ScreenScaffold(title = stringResource(R.string.settings_page_storage), onBack = onBack) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (!state.allowed) {
                NotAllowed()
            } else {
                StatusContent(status = state.status, isEmpty = false, onRefresh = viewModel::refresh) {
                    StorageList(state, viewModel) { clearing = it.part.name }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
    }
    state.parts.firstOrNull { it.part.name == clearing }?.let { row ->
        val part = storagePartLabel(row)
        ConfirmDialog(
            title = stringResource(R.string.settings_storage_clear),
            text =
                if (row.rangeDays == 0) {
                    stringResource(R.string.settings_storage_confirm_all, part)
                } else {
                    stringResource(R.string.settings_storage_confirm_days, part, storageRangeText(row.rangeDays))
                },
            confirm = stringResource(R.string.settings_storage_clear),
            dismiss = stringResource(R.string.common_cancel),
            onConfirm = {
                clearing = null
                viewModel.clear(row.part)
            },
            onDismiss = { clearing = null },
            danger = true,
        )
    }
}

@Composable
private fun StorageList(
    state: SettingsStorageState,
    viewModel: SettingsStorageViewModel,
    onClear: (SettingsStoragePartRow) -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
    ) {
        if (state.busyNow) item(key = "busy") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        item(key = "use") { UsageCard(state) }
        items(state.parts, key = { it.wire }) { row -> PartCard(row, state, viewModel, onClear) }
        item(key = "shrink") { ShrinkCard(state, viewModel) }
    }
}

@Composable
private fun UsageCard(state: SettingsStorageState) {
    val total = LibraryFormat.bytes(state.total)
    SettingsCard(stringResource(R.string.settings_storage_using)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Large), verticalAlignment = Alignment.CenterVertically) {
            Donut(state, total)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                state.parts.forEach { row -> LegendRow(row) }
            }
        }
        if (state.diskFree >= 0) Hint(stringResource(R.string.settings_storage_disk_free, LibraryFormat.bytes(state.diskFree)))
    }
}

@Composable
private fun Donut(
    state: SettingsStorageState,
    total: String,
) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val colors = SettingsStoragePart.entries.associateWith { storagePartColor(it) }
    val label = stringResource(R.string.settings_storage_chart_label, total)
    Box(Modifier.size(132.dp).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = Stroke(width = 14.dp.toPx())
            val inset = stroke.width / 2
            val arc = Size(size.width - stroke.width, size.height - stroke.width)
            drawArc(track, 0f, FULL, false, Offset(inset, inset), arc, style = stroke)
            state.slices.forEach { slice ->
                drawArc(
                    colors.getValue(slice.part),
                    START + (slice.start * FULL).toFloat(),
                    max(slice.share * FULL - GAP, MIN_SWEEP).toFloat(),
                    false,
                    Offset(inset, inset),
                    arc,
                    style = stroke,
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(total, style = MaterialTheme.typography.titleSmall)
            Hint(stringResource(R.string.settings_storage_total))
        }
    }
}

@Composable
private fun LegendRow(row: SettingsStoragePartRow) {
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Small), verticalAlignment = Alignment.CenterVertically) {
        Dot(row.part)
        Text(storagePartLabel(row), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Hint(row.percent + "%")
        Text(LibraryFormat.bytes(row.bytes), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun Dot(part: SettingsStoragePart) {
    Box(Modifier.size(10.dp).background(storagePartColor(part), CircleShape))
}

@Composable
private fun PartCard(
    row: SettingsStoragePartRow,
    state: SettingsStorageState,
    viewModel: SettingsStorageViewModel,
    onClear: (SettingsStoragePartRow) -> Unit,
) {
    val about = storagePartAbout(row.part)
    SettingsCard(storagePartLabel(row), subtitle = about) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Small), verticalAlignment = Alignment.CenterVertically) {
            Dot(row.part)
            Text(LibraryFormat.bytes(row.bytes), style = MaterialTheme.typography.titleSmall)
            if (row.items > 0) {
                val count = row.items.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                Hint(pluralStringResource(R.plurals.settings_storage_items, count, row.items))
            }
        }
        val limit = row.limit
        if (limit != null) {
            PickerField(
                label = storageLimitLabel(limit),
                options = row.limitChoices.map { it to storageLimitText(limit, it) },
                selected = row.limitValue,
                onSelect = { viewModel.setLimit(limit, it) },
                enabled = !state.busyNow,
            )
        }
        if (row.clearable) {
            PickerField(
                label = stringResource(R.string.settings_storage_clear_what),
                options = SETTINGS_STORAGE_RANGES.map { it to storageRangeText(it) },
                selected = row.rangeDays,
                onSelect = { viewModel.setRange(row.part, it) },
                enabled = !state.busyNow,
            )
            OutlinedButton(onClick = { onClear(row) }, enabled = !state.busyNow && row.canClear) {
                if (state.isBusy(row.part)) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(R.string.settings_storage_clear))
                }
            }
        }
    }
}

@Composable
private fun ShrinkCard(
    state: SettingsStorageState,
    viewModel: SettingsStorageViewModel,
) {
    SettingsCard(stringResource(R.string.settings_storage_reclaim), subtitle = stringResource(R.string.settings_storage_reclaim_about)) {
        Text(LibraryFormat.bytes(state.reclaimable), style = MaterialTheme.typography.titleSmall)
        Button(onClick = viewModel::shrink, enabled = state.canShrink) {
            if (state.shrinking) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            } else {
                Text(stringResource(R.string.settings_storage_shrink))
            }
        }
    }
}

private const val FULL = 360f
private const val START = -90f
private const val GAP = 1.5
private const val MIN_SWEEP = 0.5
