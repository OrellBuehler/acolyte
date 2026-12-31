package ch.orellbuehler.acolyte.ui.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import ch.orellbuehler.acolyte.AcolyteSdk
import ch.orellbuehler.acolyte.R
import ch.orellbuehler.acolyte.api.model.AccountKey
import ch.orellbuehler.acolyte.feature.account.AccountKeyScope
import ch.orellbuehler.acolyte.feature.account.AccountKeysState
import ch.orellbuehler.acolyte.ui.LocalSdk
import ch.orellbuehler.acolyte.ui.components.ErrorBanner
import ch.orellbuehler.acolyte.ui.components.ReauthSheet
import ch.orellbuehler.acolyte.ui.components.ScreenScaffold
import ch.orellbuehler.acolyte.ui.components.StatusContent
import ch.orellbuehler.acolyte.ui.requests.ConfirmDialog
import ch.orellbuehler.acolyte.ui.requests.Hint
import ch.orellbuehler.acolyte.ui.requests.SettingsCard
import ch.orellbuehler.acolyte.ui.settings.keys.ApiKeyRow
import ch.orellbuehler.acolyte.ui.settings.keys.FreshKeyBox
import ch.orellbuehler.acolyte.ui.settings.keys.rememberKeysCopy
import ch.orellbuehler.acolyte.ui.settings.shareText
import ch.orellbuehler.acolyte.ui.settingsb.QualityDropdown
import ch.orellbuehler.acolyte.ui.settingsb.QualityItem
import ch.orellbuehler.acolyte.ui.theme.Spacing
import kotlinx.coroutines.launch

class MyKeysViewModel(
    sdk: AcolyteSdk,
) : ViewModel() {
    private val presenter = sdk.apiKeys()

    val state = presenter.state
    val reauth = presenter.reauth

    init {
        refresh()
    }

    fun refresh() = viewModelScope.launch { presenter.refresh() }

    fun make(
        label: String,
        scope: AccountKeyScope,
    ) = viewModelScope.launch { presenter.make(label, scope) }

    fun revoke(key: AccountKey) = viewModelScope.launch { presenter.revoke(key) }

    fun dismissMade() = presenter.dismissMade()

    fun consume() = presenter.consume()
}

@Composable
fun MyKeysScreen(onBack: () -> Unit) {
    val sdk = LocalSdk.current
    val vm = viewModel { MyKeysViewModel(sdk) }
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val revoked = state.revoked?.let { stringResource(R.string.myaccount_keys_revoked, it) }
    LaunchedEffect(revoked) {
        if (revoked != null) {
            snackbar.showSnackbar(revoked)
            vm.consume()
        }
    }
    ScreenScaffold(title = stringResource(R.string.myaccount_keys), onBack = onBack) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            StatusContent(status = state.status, isEmpty = false, onRefresh = { vm.refresh() }) {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
                    state.error?.let { error -> item(key = "error") { ErrorBanner(error) } }
                    item(key = "keys") { MyKeysCard(state, vm, snackbar) }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(Spacing.Small))
        }
    }
    ReauthSheet(vm.reauth)
}

@Composable
private fun MyKeysCard(
    state: AccountKeysState,
    vm: MyKeysViewModel,
    snackbar: SnackbarHostState,
) {
    val context = LocalContext.current
    val copy = rememberKeysCopy(snackbar)
    val copied = stringResource(R.string.settings_keys_copied_key)
    var label by rememberSaveable { mutableStateOf("") }
    var scope by rememberSaveable { mutableStateOf(AccountKeyScope.READ_WRITE) }
    var revoking by rememberSaveable { mutableLongStateOf(0L) }
    LaunchedEffect(state.made?.id) { if (state.made != null) label = "" }
    SettingsCard(stringResource(R.string.myaccount_keys), subtitle = stringResource(R.string.myaccount_keys_about)) {
        when {
            state.needsSignIn -> Hint(stringResource(R.string.myaccount_keys_sign_in))
            state.unavailable -> Hint(stringResource(R.string.myaccount_keys_unavailable))
            state.locked -> {
                Hint(stringResource(R.string.myaccount_keys_locked))
                Button(onClick = { vm.refresh() }) { Text(stringResource(R.string.myaccount_keys_unlock)) }
            }
            else -> {
                state.made?.let { made ->
                    FreshKeyBox(
                        title = made.label,
                        text = stringResource(R.string.settings_keys_api_fresh_text),
                        secret = made.key,
                        onCopy = { copy(made.key, copied) },
                        onShare = { shareText(context, made.key) },
                        onClose = vm::dismissMade,
                    )
                }
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it.take(state.labelMax) },
                    label = { Text(stringResource(R.string.settings_keys_key_name)) },
                    placeholder = { Text(stringResource(R.string.settings_keys_api_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                QualityDropdown(
                    label = stringResource(R.string.myaccount_keys_scope),
                    text = scopeText(scope),
                    items = AccountKeyScope.entries.map { QualityItem.Option(it.name, scopeText(it)) },
                    onSelect = { scope = AccountKeyScope.valueOf(it) },
                )
                Button(onClick = { vm.make(label, scope) }, enabled = label.isNotBlank() && !state.busy) {
                    Text(stringResource(R.string.settings_keys_api_make))
                }
                if (state.keys.isEmpty()) {
                    Hint(stringResource(R.string.settings_keys_api_none))
                } else {
                    Column {
                        state.keys.forEachIndexed { index, key ->
                            if (index > 0) HorizontalDivider()
                            ApiKeyRow(key, !state.busy) { revoking = key.id }
                        }
                    }
                }
            }
        }
    }
    state.keys.firstOrNull { it.id == revoking }?.let { key ->
        ConfirmDialog(
            title = stringResource(R.string.settings_keys_api_revoke_title, key.label),
            text = stringResource(R.string.settings_keys_api_revoke_text),
            confirm = stringResource(R.string.settings_keys_revoke),
            dismiss = stringResource(R.string.settings_keys_keep),
            onConfirm = {
                revoking = 0L
                vm.revoke(key)
            },
            onDismiss = { revoking = 0L },
            danger = true,
        )
    }
}

@Composable
private fun scopeText(scope: AccountKeyScope): String =
    stringResource(
        when (scope) {
            AccountKeyScope.READ_WRITE -> R.string.myaccount_keys_scope_read_write
            AccountKeyScope.READ -> R.string.myaccount_keys_scope_read
            AccountKeyScope.ALL -> R.string.myaccount_keys_scope_all
        },
    )
