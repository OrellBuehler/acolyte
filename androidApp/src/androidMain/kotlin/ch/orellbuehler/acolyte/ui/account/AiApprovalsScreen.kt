package ch.orellbuehler.acolyte.ui.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ch.orellbuehler.acolyte.R
import ch.orellbuehler.acolyte.feature.account.AiApprovalKind
import ch.orellbuehler.acolyte.feature.account.AiApprovalRow
import ch.orellbuehler.acolyte.ui.LocalSdk
import ch.orellbuehler.acolyte.ui.components.EmptyView
import ch.orellbuehler.acolyte.ui.components.ErrorBanner
import ch.orellbuehler.acolyte.ui.components.NoticeBanner
import ch.orellbuehler.acolyte.ui.components.ScreenScaffold
import ch.orellbuehler.acolyte.ui.components.StatusContent
import ch.orellbuehler.acolyte.ui.theme.Spacing

@Composable
fun AiApprovalsScreen(onBack: () -> Unit) {
    val sdk = LocalSdk.current
    val vm = viewModel { AiApprovalsViewModel(sdk) }
    val state by vm.state.collectAsStateWithLifecycle()
    ScreenScaffold(title = stringResource(R.string.approvals_title), onBack = onBack) { padding ->
        StatusContent(
            state.status,
            isEmpty = state.isEmpty,
            onRefresh = { vm.refresh() },
            modifier = Modifier.padding(padding),
            empty = {
                EmptyView(
                    title = stringResource(R.string.approvals_none),
                    message = stringResource(if (state.enabled) R.string.approvals_none_body else R.string.approvals_off),
                )
            },
        ) {
            FormColumn(PaddingValuesZero) {
                if (!state.enabled) NoticeBanner(stringResource(R.string.approvals_off))
                state.actionError?.let { ErrorBanner(it) }
                Text(
                    stringResource(R.string.approvals_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                state.rows.forEach { row ->
                    ApprovalCard(row, enabled = state.canDecide, onDecide = { allow -> vm.decide(row.token, allow) })
                }
            }
        }
    }
}

@Composable
private fun ApprovalCard(
    row: AiApprovalRow,
    enabled: Boolean,
    onDecide: (Boolean) -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(Spacing.Large), verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
            Text(
                when (row.kind) {
                    AiApprovalKind.PLUGIN_TOOL -> stringResource(R.string.approvals_plugin_tool, row.subject)
                    AiApprovalKind.ASK_SHOW -> stringResource(R.string.approvals_ask_show, row.subject)
                    AiApprovalKind.ASK_MOVIE -> stringResource(R.string.approvals_ask_movie, row.subject)
                },
                style = MaterialTheme.typography.titleMedium,
            )
            row.shownArgs?.let {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = RoundedCornerShape(Spacing.Small)) {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(Spacing.Small),
                    )
                }
            }
            val from = stringResource(R.string.approvals_via, row.client.ifEmpty { stringResource(R.string.approvals_an_app) })
            Text(
                from + " · " + stringResource(R.string.approvals_waits, row.minutes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            when {
                row.approved -> Text(stringResource(R.string.approvals_approved), style = MaterialTheme.typography.bodyMedium)
                row.denied -> Text(stringResource(R.string.approvals_denied), style = MaterialTheme.typography.bodyMedium)
                else ->
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                        Button(enabled = enabled, onClick = { onDecide(true) }) { Text(stringResource(R.string.approvals_approve)) }
                        OutlinedButton(enabled = enabled, onClick = { onDecide(false) }) { Text(stringResource(R.string.approvals_deny)) }
                    }
            }
        }
    }
}
