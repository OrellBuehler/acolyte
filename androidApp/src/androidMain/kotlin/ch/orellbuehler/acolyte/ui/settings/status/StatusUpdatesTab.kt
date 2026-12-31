package ch.orellbuehler.acolyte.ui.settings.status

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import ch.orellbuehler.acolyte.R
import ch.orellbuehler.acolyte.feature.Tone
import ch.orellbuehler.acolyte.feature.health.HealthState
import ch.orellbuehler.acolyte.feature.settings.status.SettingsStatusInstallAsk
import ch.orellbuehler.acolyte.feature.settings.status.SettingsStatusInstallPrompt
import ch.orellbuehler.acolyte.feature.settings.status.SettingsStatusInstallView
import ch.orellbuehler.acolyte.feature.settings.status.SettingsStatusMode
import ch.orellbuehler.acolyte.feature.settings.status.SettingsStatusOutside
import ch.orellbuehler.acolyte.feature.settings.status.SettingsStatusOutsideState
import ch.orellbuehler.acolyte.feature.settings.status.SettingsStatusPhase
import ch.orellbuehler.acolyte.feature.settings.status.SettingsStatusSkipped
import ch.orellbuehler.acolyte.feature.settings.status.SettingsStatusStanding
import ch.orellbuehler.acolyte.ui.components.StatusChip
import ch.orellbuehler.acolyte.ui.components.relativeTime
import ch.orellbuehler.acolyte.ui.downloads.dateTimeText
import ch.orellbuehler.acolyte.ui.health.HealthViewModel
import ch.orellbuehler.acolyte.ui.requests.FailText
import ch.orellbuehler.acolyte.ui.requests.Hint
import ch.orellbuehler.acolyte.ui.requests.SettingsCard
import ch.orellbuehler.acolyte.ui.theme.Spacing
import ch.orellbuehler.acolyte.ui.theme.acolyte

fun LazyListScope.updatesTab(
    state: HealthState,
    viewModel: HealthViewModel,
) {
    if (state.updateFailed && state.standing == SettingsStatusStanding.LOADING) {
        item(key = "update-failed") {
            SettingsCard(stringResource(R.string.settings_status_group_app)) {
                FailText(stringResource(R.string.settings_status_update_failed))
                OutlinedButton(onClick = viewModel::refresh) { Text(stringResource(R.string.settings_status_try_again)) }
            }
        }
        return
    }
    item(key = "update-band") { VersionBand(state, viewModel) }
    if (state.updateNotes.isNotEmpty()) item(key = "update-notes") { NotesCard(state) }
    state.outside?.let { outside -> item(key = "update-outside") { OutsideCard(outside) } }
    val install = state.install
    if (state.canAct && install != null) item(key = "update-inapp") { InAppCard(state, install, viewModel) }
}

@Composable
private fun standingText(state: HealthState): String =
    when (state.standing) {
        SettingsStatusStanding.LOADING -> "…"
        SettingsStatusStanding.OFFLINE -> stringResource(R.string.settings_status_standing_offline)
        SettingsStatusStanding.OFF -> stringResource(R.string.settings_status_standing_off)
        SettingsStatusStanding.BEHIND -> stringResource(R.string.settings_status_standing_behind)
        SettingsStatusStanding.PROBLEM -> stringResource(R.string.settings_status_standing_problem)
        SettingsStatusStanding.NONE -> stringResource(R.string.settings_status_standing_none)
        SettingsStatusStanding.CURRENT -> stringResource(R.string.settings_status_standing_current)
        SettingsStatusStanding.UNCHECKED -> stringResource(R.string.settings_status_standing_unchecked)
    }

@Composable
private fun VersionBand(
    state: HealthState,
    viewModel: HealthViewModel,
) {
    val uri = LocalUriHandler.current
    SettingsCard(stringResource(R.string.settings_status_your_version)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Large), verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text(stringResource(R.string.settings_status_this_version), style = MaterialTheme.typography.labelMedium)
                Text(state.updateVersion.ifBlank { "…" }, style = MaterialTheme.typography.headlineSmall)
            }
            if (state.standing == SettingsStatusStanding.BEHIND && state.updateLatest.isNotBlank()) {
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Column {
                    Text(stringResource(R.string.settings_status_newest), style = MaterialTheme.typography.labelMedium)
                    Text(state.updateLatest, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.acolyte.waitText)
                }
            } else if (state.standing == SettingsStatusStanding.CURRENT) {
                StatusChip(stringResource(R.string.settings_status_up_to_date), Tone.OK)
            }
        }
        Text(standingText(state), style = MaterialTheme.typography.bodyMedium)
        if (state.standing == SettingsStatusStanding.PROBLEM && state.updateProblem.isNotBlank()) Hint(state.updateProblem)
        relativeTime(state.updateCheckedAt)?.let { Hint(stringResource(R.string.settings_status_update_checked, it)) }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
            if (state.updateLink.isNotBlank()) {
                OutlinedButton(onClick = { uri.openUri(state.updateLink) }) { Text(stringResource(R.string.settings_status_what_changed)) }
            }
            if (state.canAct && state.updateOn) {
                val again = state.updateCheckedAt.isNotBlank()
                val label = if (again) R.string.settings_status_check_again else R.string.settings_status_check_now
                ActionButton(stringResource(label), state.checkingUpdate, viewModel::checkUpdates)
            }
        }
    }
}

@Composable
private fun NotesCard(state: HealthState) {
    SettingsCard(stringResource(R.string.settings_status_new_since)) {
        state.updateNotes.forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                Text("•", style = MaterialTheme.typography.bodyMedium)
                Text(line, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun OutsideCard(outside: SettingsStatusOutside) {
    SettingsCard(stringResource(R.string.settings_status_outside_title)) {
        KeyValueText(stringResource(R.string.settings_status_outside_metadata), outsideText(outside.metadata))
        KeyValueText(stringResource(R.string.settings_status_outside_addons), outsideText(outside.addons))
        KeyValueText(stringResource(R.string.settings_status_outside_app), outsideText(outside.app))
    }
}

@Composable
private fun outsideText(state: SettingsStatusOutsideState): String =
    stringResource(
        when (state) {
            SettingsStatusOutsideState.ON -> R.string.settings_status_outside_on
            SettingsStatusOutsideState.OFF -> R.string.settings_status_outside_off
            SettingsStatusOutsideState.OFFLINE -> R.string.settings_status_outside_offline
        },
    )

@Composable
private fun InAppCard(
    state: HealthState,
    install: SettingsStatusInstallView,
    viewModel: HealthViewModel,
) {
    val manage = state.canManageUpdates
    SettingsCard(stringResource(R.string.settings_status_inapp_title)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.settings_status_inapp_check_on),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = install.checkOn,
                onCheckedChange = viewModel::setCheckOn,
                enabled = manage && !state.installBusy && !install.offline,
            )
        }
        if (install.offline) Hint(stringResource(R.string.settings_status_standing_offline))
        if (!manage) Hint(stringResource(R.string.settings_status_inapp_users_only))
        if (state.updateAvailable && !state.installMoving) {
            if (!install.available) {
                Hint(stringResource(R.string.settings_status_inapp_pull_image))
            } else if (!manage) {
                Hint(stringResource(R.string.settings_status_inapp_ask_admin))
            }
        }
        if (install.available) {
            ModeRow(state, install, viewModel)
            if (install.modeLocked) Hint(stringResource(R.string.settings_status_inapp_locked))
            if (!install.checkOn) Hint(stringResource(R.string.settings_status_inapp_check_off_hint))
            if (install.checkOn || install.mode != SettingsStatusMode.OFF) {
                Hint(
                    stringResource(
                        when (install.mode) {
                            SettingsStatusMode.AUTO -> R.string.settings_status_inapp_auto_hint
                            SettingsStatusMode.ASK -> R.string.settings_status_inapp_ask_hint
                            SettingsStatusMode.OFF -> R.string.settings_status_inapp_off_hint
                        },
                    ),
                )
            }
            Hint(
                stringResource(
                    if (install.fromUpdate) R.string.settings_status_inapp_from_update else R.string.settings_status_inapp_from_image,
                ),
            )
            InstallNotes(install)
            InstallProgress(install)
            if (state.installReady) {
                Text(stringResource(R.string.settings_status_inapp_ready, install.ready), style = MaterialTheme.typography.bodyMedium)
                if (install.oneWay) Text(stringResource(R.string.settings_status_inapp_one_way), color = MaterialTheme.acolyte.waitText)
            }
            if (state.installOffer.isNotEmpty() && manage) {
                Button(
                    onClick = viewModel::askInstall,
                    enabled = !state.installBusy,
                ) { Text(stringResource(R.string.settings_status_inapp_update_to, state.installOffer)) }
            }
            if (state.installCanGoBack && manage) {
                TextButton(onClick = viewModel::goBack, enabled = !state.installBusy) {
                    Text(stringResource(R.string.settings_status_inapp_go_back, install.previous))
                }
            }
        }
    }
}

@Composable
private fun ModeRow(
    state: HealthState,
    install: SettingsStatusInstallView,
    viewModel: HealthViewModel,
) {
    val modes = SettingsStatusMode.entries
    val enabled = state.canManageUpdates && !install.modeLocked && !state.installBusy
    Text(stringResource(R.string.settings_status_inapp_mode), style = MaterialTheme.typography.labelMedium)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        modes.forEachIndexed { index, mode ->
            SegmentedButton(
                selected = install.mode == mode,
                onClick = { viewModel.setMode(mode) },
                shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                enabled = enabled && (mode == SettingsStatusMode.OFF || install.checkOn),
            ) {
                Text(
                    stringResource(
                        when (mode) {
                            SettingsStatusMode.OFF -> R.string.settings_status_inapp_off
                            SettingsStatusMode.ASK -> R.string.settings_status_inapp_ask
                            SettingsStatusMode.AUTO -> R.string.settings_status_inapp_auto
                        },
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun InstallNotes(install: SettingsStatusInstallView) {
    if (install.wentBack) {
        Hint(stringResource(R.string.settings_status_inapp_went_back, install.wentBackTo, install.wentBackLeft))
    } else if (install.rollback.isNotBlank()) {
        Text(stringResource(R.string.settings_status_inapp_rolled_back, install.rollback), color = MaterialTheme.acolyte.waitText)
    }
    if (install.execError.isNotBlank()) {
        Text(stringResource(R.string.settings_status_inapp_exec_error, install.execError), color = MaterialTheme.acolyte.waitText)
    }
}

@Composable
fun InstallPromptDialog(
    prompt: SettingsStatusInstallPrompt,
    onAccept: () -> Unit,
    onClose: () -> Unit,
) {
    val back = prompt.ask == SettingsStatusInstallAsk.GO_BACK
    val lines =
        when (prompt.ask) {
            SettingsStatusInstallAsk.UPDATE -> {
                listOfNotNull(
                    stringResource(R.string.settings_status_inapp_ask_update, prompt.version),
                    when (prompt.skipped) {
                        SettingsStatusSkipped.NONE -> null
                        SettingsStatusSkipped.CHOSEN -> stringResource(R.string.settings_status_inapp_ask_left, prompt.version)
                        SettingsStatusSkipped.FAILED -> stringResource(R.string.settings_status_inapp_ask_failed, prompt.version)
                    },
                    if (prompt.oneWay) stringResource(R.string.settings_status_inapp_one_way) else null,
                )
            }
            SettingsStatusInstallAsk.ONE_WAY -> listOf(stringResource(R.string.settings_status_inapp_one_way))
            SettingsStatusInstallAsk.GO_BACK ->
                listOf(
                    stringResource(
                        R.string.settings_status_inapp_ask_back,
                        prompt.version,
                        dateTimeText(prompt.dataFrom) ?: prompt.dataFrom,
                    ),
                )
        }
    AlertDialog(
        onDismissRequest = onClose,
        title = {
            Text(
                stringResource(
                    if (back) R.string.settings_status_inapp_go_back else R.string.settings_status_inapp_update_to,
                    prompt.version,
                ),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) { lines.forEach { Text(it) } }
        },
        confirmButton = {
            TextButton(onClick = onAccept) {
                Text(
                    stringResource(if (back) R.string.settings_status_inapp_back_button else R.string.settings_status_inapp_update_now),
                    color = if (back) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.common_cancel)) } },
    )
}

@Composable
private fun InstallProgress(install: SettingsStatusInstallView) {
    val line =
        when (install.phase) {
            SettingsStatusPhase.DOWNLOADING -> stringResource(R.string.settings_status_inapp_downloading, install.progressVersion)
            SettingsStatusPhase.CHECKING -> stringResource(R.string.settings_status_inapp_checking, install.progressVersion)
            SettingsStatusPhase.WAITING -> stringResource(R.string.settings_status_inapp_waiting, install.progressMessage)
            SettingsStatusPhase.COPYING ->
                stringResource(if (install.back) R.string.settings_status_inapp_going_back else R.string.settings_status_inapp_copying)
            SettingsStatusPhase.RESTARTING -> stringResource(R.string.settings_status_inapp_restarting_long)
            SettingsStatusPhase.FAILED ->
                stringResource(
                    if (install.back) R.string.settings_status_inapp_back_failed else R.string.settings_status_inapp_failed,
                    install.progressMessage,
                )
            SettingsStatusPhase.IDLE, SettingsStatusPhase.READY -> ""
        }
    if (line.isNotEmpty()) {
        Text(
            line,
            style = MaterialTheme.typography.bodyMedium,
            color =
                if (install.phase ==
                    SettingsStatusPhase.FAILED
                ) {
                    MaterialTheme.acolyte.waitText
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
        )
        when {
            install.phase == SettingsStatusPhase.DOWNLOADING && install.progressPercent >= 0 ->
                LinearProgressIndicator(progress = { install.progressPercent / 100f }, modifier = Modifier.fillMaxWidth())
            install.phase != SettingsStatusPhase.FAILED -> LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}
