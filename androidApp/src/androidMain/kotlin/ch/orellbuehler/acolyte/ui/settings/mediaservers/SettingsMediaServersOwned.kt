package ch.orellbuehler.acolyte.ui.settings.mediaservers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import ch.orellbuehler.acolyte.R
import ch.orellbuehler.acolyte.feature.settings.mediaservers.SettingsMediaServersOwned
import ch.orellbuehler.acolyte.ui.components.errorText
import ch.orellbuehler.acolyte.ui.components.relativeTime
import ch.orellbuehler.acolyte.ui.requests.FailText
import ch.orellbuehler.acolyte.ui.requests.Hint
import ch.orellbuehler.acolyte.ui.requests.SheetFooter
import ch.orellbuehler.acolyte.ui.theme.Spacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OwnedLibrariesSheet(
    owned: SettingsMediaServersOwned,
    viewModel: SettingsMediaServersViewModel,
) {
    ModalBottomSheet(onDismissRequest = viewModel::closeOwned, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.padding(horizontal = Spacing.Screen).padding(bottom = Spacing.Medium),
            verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
        ) {
            Text(stringResource(R.string.settings_mediaservers_owned_title), style = MaterialTheme.typography.titleLarge)
            Hint(stringResource(R.string.settings_mediaservers_owned_hint))
            Column(
                Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.Small),
            ) {
                val error = owned.error
                when {
                    owned.loading -> CircularProgressIndicator()
                    error != null -> {
                        FailText(errorText(error))
                        if (owned.detail.isNotEmpty()) FailText(owned.detail)
                    }
                    !owned.hasLibraries -> Hint(stringResource(R.string.settings_mediaservers_owned_none))
                    else -> {
                        owned.libraries.forEach { library ->
                            MediaServerCheckRow(library.on, { viewModel.setOwnedLibrary(library.key, it) }, library.title)
                        }
                        Hint(ownedSummaryText(owned))
                    }
                }
            }
            owned.saveError?.let { saveError ->
                FailText(errorText(saveError))
                if (owned.detail.isNotEmpty()) FailText(owned.detail)
            }
            SheetFooter(
                primary = stringResource(R.string.settings_mediaservers_save),
                enabled = owned.canSave,
                busy = owned.saving,
                onCancel = viewModel::closeOwned,
                onPrimary = viewModel::saveOwned,
            )
        }
    }
}

@Composable
private fun ownedSummaryText(owned: SettingsMediaServersOwned): String {
    if (!owned.wasRead) return stringResource(R.string.settings_mediaservers_owned_not_read)
    val movies = pluralStringResource(R.plurals.settings_mediaservers_owned_movies, owned.movies, owned.movies)
    val shows = pluralStringResource(R.plurals.settings_mediaservers_owned_shows, owned.shows, owned.shows)
    val ago = relativeTime(owned.readAt)
    return if (ago == null) "$movies, $shows" else "$movies, $shows · $ago"
}
