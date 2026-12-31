package ch.orellbuehler.acolyte.ui.account

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ch.orellbuehler.acolyte.R
import ch.orellbuehler.acolyte.aiApprovalsAvailable
import ch.orellbuehler.acolyte.aiAppsAvailable
import ch.orellbuehler.acolyte.api.Need
import ch.orellbuehler.acolyte.feature.Tone
import ch.orellbuehler.acolyte.image.ImageSize
import ch.orellbuehler.acolyte.live.LiveStatus
import ch.orellbuehler.acolyte.session.Account
import ch.orellbuehler.acolyte.session.Role
import ch.orellbuehler.acolyte.session.SignInMethod
import ch.orellbuehler.acolyte.session.plainAccountPage
import ch.orellbuehler.acolyte.tls.CertificateInfo
import ch.orellbuehler.acolyte.ui.LocalSdk
import ch.orellbuehler.acolyte.ui.components.NoticeBanner
import ch.orellbuehler.acolyte.ui.components.ScreenScaffold
import ch.orellbuehler.acolyte.ui.components.ServerImage
import ch.orellbuehler.acolyte.ui.components.StatusChip
import ch.orellbuehler.acolyte.ui.components.fingerprintLines
import ch.orellbuehler.acolyte.ui.nav.AccountAlertsRoute
import ch.orellbuehler.acolyte.ui.nav.AccountDevicesRoute
import ch.orellbuehler.acolyte.ui.nav.AccountKeysRoute
import ch.orellbuehler.acolyte.ui.nav.AccountProfileRoute
import ch.orellbuehler.acolyte.ui.nav.AccountSecurityRoute
import ch.orellbuehler.acolyte.ui.nav.AiApprovalsRoute
import ch.orellbuehler.acolyte.ui.nav.AiConnectRoute
import ch.orellbuehler.acolyte.ui.theme.Spacing
import kotlinx.coroutines.launch
import ch.orellbuehler.acolyte.common.R as CommonR

@Composable
fun AccountScreen(
    account: Account,
    onSignOut: () -> Unit,
    onBack: (() -> Unit)?,
    onOpen: (Any) -> Unit,
) {
    val session = LocalSdk.current.session
    val live by session.liveStatus.collectAsStateWithLifecycle()
    val trusted by session.trustedCertificate.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    val privacyUrl = stringResource(R.string.privacy_policy_url)
    var confirm by rememberSaveable { mutableStateOf(false) }
    var confirmRemove by rememberSaveable { mutableStateOf(false) }
    var advanced by rememberSaveable { mutableStateOf(false) }

    ScreenScaffold(title = stringResource(R.string.section_account), onBack = onBack) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(Spacing.Screen),
            verticalArrangement = Arrangement.spacedBy(Spacing.Large),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.Large)) {
                ServerImage(
                    source = account.avatarPath,
                    contentDescription = null,
                    size = ImageSize.THUMB,
                    placeholderName = account.displayName,
                    modifier = Modifier.size(64.dp).clip(CircleShape),
                )
                Column {
                    Text(account.displayName, style = MaterialTheme.typography.headlineSmall)
                    Text(account.userName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (account.mustSetUpTwoFactor) NoticeBanner(stringResource(R.string.myaccount_tf_required))
            if (account.safeMode) NoticeBanner(stringResource(R.string.account_safe_mode))
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                NavRow(stringResource(R.string.myaccount_profile)) { onOpen(AccountProfileRoute) }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                NavRow(stringResource(R.string.myaccount_security)) { onOpen(AccountSecurityRoute) }
                if (account.plainAccountPage) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    AdvancedRow(advanced) { advanced = !advanced }
                }
                if (!account.plainAccountPage || advanced) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    NavRow(stringResource(R.string.myaccount_alerts)) { onOpen(AccountAlertsRoute) }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    NavRow(stringResource(R.string.myaccount_devices)) { onOpen(AccountDevicesRoute) }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    NavRow(stringResource(R.string.myaccount_keys)) { onOpen(AccountKeysRoute) }
                }
                if (account.aiAppsAvailable && account.can(Need.SETTINGS)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    NavRow(stringResource(R.string.aiconnect_title)) { onOpen(AiConnectRoute) }
                }
                if (account.aiApprovalsAvailable) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    NavRow(stringResource(R.string.approvals_title)) { onOpen(AiApprovalsRoute) }
                }
            }
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                InfoRow(stringResource(R.string.account_server), account.serverName)
                account.serverVersion?.let {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    InfoRow(stringResource(R.string.account_version), it)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                InfoRow(stringResource(R.string.account_role), stringResource(account.role.label()))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                InfoRow(stringResource(R.string.account_method), stringResource(account.method.label()))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.fillMaxWidth().padding(Spacing.Large), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.account_live), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    StatusChip(stringResource(live.label()), live.tone())
                }
                trusted?.let {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    TrustedCertificateRow(it) { confirmRemove = true }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                NavRow(stringResource(R.string.privacy_policy)) { runCatching { uri.openUri(privacyUrl) } }
            }
            OutlinedButton(onClick = { confirm = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.account_sign_out))
            }
        }
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.account_sign_out_title)) },
            text = { Text(stringResource(R.string.account_sign_out_message)) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    onSignOut()
                }) { Text(stringResource(R.string.account_sign_out)) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.common_cancel)) } },
        )
    }
    trusted?.takeIf { confirmRemove }?.let { pin ->
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text(stringResource(CommonR.string.cert_remove_title)) },
            text = { Text(stringResource(CommonR.string.cert_remove_message, pin.origin)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    scope.launch { session.removeCertificateTrust() }
                }) { Text(stringResource(CommonR.string.cert_remove_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text(stringResource(R.string.common_cancel)) } },
        )
    }
}

@Composable
private fun TrustedCertificateRow(
    pin: CertificateInfo,
    onRemove: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(Spacing.Large), verticalArrangement = Arrangement.spacedBy(Spacing.XSmall)) {
        Text(stringResource(CommonR.string.cert_settings_title), style = MaterialTheme.typography.bodyLarge)
        Text(
            stringResource(CommonR.string.cert_settings_summary, pin.origin),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            fingerprintLines(pin.sha256),
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = onRemove) { Text(stringResource(CommonR.string.cert_remove)) }
    }
}

@Composable
private fun AdvancedRow(
    open: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(Spacing.Large),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.myaccount_advanced), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Icon(
            if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun NavRow(
    label: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(Spacing.Large),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun InfoRow(
    label: String,
    value: String,
) {
    Row(Modifier.fillMaxWidth().padding(Spacing.Large), horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun Role.label(): Int =
    when (this) {
        Role.OWNER -> R.string.role_owner
        Role.ADMIN -> R.string.role_admin
        Role.MEMBER -> R.string.role_member
        Role.UNKNOWN -> R.string.role_unknown
    }

private fun SignInMethod.label(): Int =
    when (this) {
        SignInMethod.PASSWORD -> R.string.method_password
        SignInMethod.MEDIA_SERVER -> R.string.method_media_server
        SignInMethod.API_KEY -> R.string.method_api_key
    }

private fun LiveStatus.label(): Int =
    when (this) {
        LiveStatus.OFF -> R.string.live_off
        LiveStatus.CONNECTING -> R.string.live_connecting
        LiveStatus.LIVE -> R.string.live_live
        LiveStatus.RECONNECTING -> R.string.live_reconnecting
    }

private fun LiveStatus.tone(): Tone =
    when (this) {
        LiveStatus.OFF -> Tone.IDLE
        LiveStatus.CONNECTING, LiveStatus.RECONNECTING -> Tone.WAIT
        LiveStatus.LIVE -> Tone.OK
    }
