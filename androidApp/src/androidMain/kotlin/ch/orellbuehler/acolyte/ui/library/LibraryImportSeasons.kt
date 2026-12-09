package ch.orellbuehler.acolyte.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import ch.orellbuehler.acolyte.R
import ch.orellbuehler.acolyte.feature.library.LibraryImportState
import ch.orellbuehler.acolyte.ui.theme.Spacing

@Composable
fun importSeasonLabel(choice: String): String =
    stringResource(
        when (choice) {
            "all" -> R.string.title_add_seasons_all
            "latest" -> R.string.title_add_seasons_latest
            "have" -> R.string.titles_import_seasons_have
            "pilot" -> R.string.titles_add_seasons_pilot
            "none" -> R.string.title_add_seasons_none
            else -> R.string.title_add_seasons_future
        },
    )

@Composable
private fun importSeasonHint(choice: String): String =
    stringResource(
        when (choice) {
            "all" -> R.string.title_add_seasons_all_hint
            "latest" -> R.string.title_add_seasons_latest_hint
            "have" -> R.string.titles_import_seasons_have_hint
            "pilot" -> R.string.titles_add_seasons_pilot_hint
            "none" -> R.string.title_add_seasons_none_hint
            else -> R.string.title_add_seasons_future_hint
        },
    )

@Composable
fun ImportSeasons(
    state: LibraryImportState,
    onPick: (String) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.XSmall)) {
        Text(stringResource(R.string.title_add_seasons), style = MaterialTheme.typography.labelLarge)
        Box {
            OutlinedButton(onClick = { menu = true }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                Text(importSeasonLabel(state.seasons), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Icon(Icons.Rounded.ExpandMore, contentDescription = stringResource(R.string.title_add_seasons))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                state.seasonChoices.forEach { choice ->
                    DropdownMenuItem(text = { Text(importSeasonLabel(choice)) }, onClick = {
                        menu = false
                        onPick(choice)
                    })
                }
            }
        }
        Text(
            importSeasonHint(state.seasons),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
