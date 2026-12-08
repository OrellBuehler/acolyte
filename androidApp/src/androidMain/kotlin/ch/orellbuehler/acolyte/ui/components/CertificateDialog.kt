package ch.orellbuehler.acolyte.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import ch.orellbuehler.acolyte.tls.CertificateInfo
import ch.orellbuehler.acolyte.ui.theme.Spacing
import ch.orellbuehler.acolyte.ui.theme.acolyte

@Composable
fun CertificateDialog(
    info: CertificateInfo,
    onTrust: () -> Unit,
    onDecline: () -> Unit,
    onForget: () -> Unit,
) {
    val text = certificateText(info)
    val forget = text.forget
    val trust = text.trust
    val prompt = text.confirmForget
    var confirming by rememberSaveable(info.sha256) { mutableStateOf(false) }
    val other: Pair<String, () -> Unit>? =
        when {
            forget != null -> forget to { if (prompt != null) confirming = true else onForget() }
            trust != null -> trust to onTrust
            else -> null
        }
    if (confirming && prompt != null) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(prompt.title) },
            text = { Text(prompt.message, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirming = false
                        onForget()
                    },
                ) { Text(prompt.confirm, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text(prompt.cancel) } },
        )
    }
    AlertDialog(
        onDismissRequest = onDecline,
        title = { Text(text.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
                Text(text.message, style = MaterialTheme.typography.bodyMedium)
                text.warnings.forEach {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.acolyte.failText)
                }
                text.rows.forEach { row ->
                    Column {
                        Text(row.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            row.value,
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = if (row.monospace) FontFamily.Monospace else null,
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (text.declineFirst) {
                TextButton(onClick = onDecline) { Text(text.decline) }
            } else {
                other?.let { (label, action) -> TextButton(onClick = action) { Text(label) } }
            }
        },
        dismissButton = {
            if (text.declineFirst) {
                other?.let { (label, action) -> TextButton(onClick = action) { Text(label) } }
            } else {
                TextButton(onClick = onDecline) { Text(text.decline) }
            }
        },
    )
}
