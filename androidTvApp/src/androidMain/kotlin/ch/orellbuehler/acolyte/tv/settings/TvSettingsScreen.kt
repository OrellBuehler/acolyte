package ch.orellbuehler.acolyte.tv.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import ch.orellbuehler.acolyte.session.Account
import ch.orellbuehler.acolyte.tv.R
import ch.orellbuehler.acolyte.tv.components.TvActionButton
import ch.orellbuehler.acolyte.tv.components.TvConfirmDialog
import ch.orellbuehler.acolyte.tv.nav.LocalTvSignOut
import ch.orellbuehler.acolyte.tv.nav.TvSections
import ch.orellbuehler.acolyte.tv.nav.titleRes
import ch.orellbuehler.acolyte.tv.theme.TvColors
import ch.orellbuehler.acolyte.tv.theme.TvMetrics
import ch.orellbuehler.acolyte.tv.theme.TvType
import ch.orellbuehler.acolyte.ui.LocalSdk
import ch.orellbuehler.acolyte.ui.components.fingerprintLines
import kotlinx.coroutines.launch
import ch.orellbuehler.acolyte.common.R as CommonR

@Composable
fun TvSettingsScreen(account: Account) {
    val signOut = LocalTvSignOut.current
    val session = LocalSdk.current.session
    val trusted by session.trustedCertificate.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().padding(horizontal = TvMetrics.marginX, vertical = TvMetrics.sectionGap),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column(Modifier.widthIn(max = TvMetrics.readableWidth), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SettingsRow(stringResource(R.string.tv_settings_server), account.serverName.ifEmpty { account.serverUrl })
            SettingsRow(stringResource(R.string.tv_settings_account), account.displayName.ifEmpty { account.userName })
            val off = TvSections.off(account).map { stringResource(it.titleRes) }
            if (off.isNotEmpty()) SettingsRow(stringResource(R.string.tv_settings_off), off.joinToString())
        }
        trusted?.let { pin ->
            Column(Modifier.widthIn(max = TvMetrics.readableWidth), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(CommonR.string.cert_settings_title), style = TvType.callout, color = TvColors.textMuted)
                Text(stringResource(CommonR.string.cert_settings_summary, pin.origin), style = TvType.footnote, color = TvColors.text)
                Text(
                    fingerprintLines(pin.sha256),
                    style = TvType.caption,
                    color = TvColors.textMuted,
                    fontFamily = FontFamily.Monospace,
                )
                TvActionButton(stringResource(CommonR.string.cert_remove), onClick = { confirmRemove = true })
            }
        }
        TvActionButton(stringResource(R.string.tv_settings_sign_out), onClick = { confirm = true })
        Text(stringResource(R.string.tv_settings_privacy), style = TvType.footnote, color = TvColors.textMuted)
    }
    trusted?.takeIf { confirmRemove }?.let { pin ->
        TvConfirmDialog(
            title = stringResource(CommonR.string.cert_remove_title),
            message = stringResource(CommonR.string.cert_remove_message, pin.origin),
            confirm = stringResource(CommonR.string.cert_remove_confirm),
            cancel = stringResource(R.string.tv_common_cancel),
            onConfirm = {
                confirmRemove = false
                scope.launch { session.removeCertificateTrust() }
            },
            onDismiss = { confirmRemove = false },
        )
    }
    if (confirm) {
        TvConfirmDialog(
            title = stringResource(R.string.tv_account_sign_out_title),
            message = stringResource(R.string.tv_account_sign_out_message),
            confirm = stringResource(R.string.tv_account_sign_out),
            cancel = stringResource(R.string.tv_common_cancel),
            onConfirm = {
                confirm = false
                signOut()
            },
            onDismiss = { confirm = false },
        )
    }
}

@Composable
private fun SettingsRow(
    label: String,
    value: String,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = TvType.callout, color = TvColors.textMuted)
        Text(value, style = TvType.callout, color = TvColors.text)
    }
}
