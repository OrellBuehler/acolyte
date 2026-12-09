package ch.orellbuehler.acolyte.ui.people

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import ch.orellbuehler.acolyte.R
import ch.orellbuehler.acolyte.feature.account.PeopleFolderPick
import ch.orellbuehler.acolyte.ui.account.FormCard
import ch.orellbuehler.acolyte.ui.theme.Spacing

@Composable
fun PeopleFoldersCard(
    picks: List<PeopleFolderPick>,
    enabled: Boolean,
    onPick: (String, Long) -> Unit,
) {
    FormCard(stringResource(R.string.people_folders)) {
        Text(
            stringResource(R.string.people_folders_about),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        picks.forEach { pick -> FolderRow(pick, enabled) { onPick(pick.kind, it) } }
    }
}

@Composable
private fun FolderRow(
    pick: PeopleFolderPick,
    enabled: Boolean,
    onPick: (Long) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val same = stringResource(R.string.people_folder_same)
    Box(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().clickable(enabled = enabled) { open = true }.padding(vertical = Spacing.Small),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.Medium),
        ) {
            Text(folderKindLabel(pick.kind), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Column(Modifier.weight(1.2f)) {
                Text(
                    pick.chosenName ?: same,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(same) }, onClick = {
                open = false
                if (pick.chosen != 0L) onPick(0)
            })
            pick.options.forEach { folder ->
                DropdownMenuItem(text = { Text(folder.shown) }, onClick = {
                    open = false
                    if (pick.chosen != folder.id) onPick(folder.id)
                })
            }
        }
    }
}

@Composable
private fun folderKindLabel(kind: String): String =
    stringResource(
        when (kind) {
            "movie" -> R.string.people_folder_movie
            "show" -> R.string.people_folder_show
            else -> R.string.people_folder_music
        },
    )
