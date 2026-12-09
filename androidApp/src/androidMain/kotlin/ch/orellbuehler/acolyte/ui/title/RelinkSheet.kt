package ch.orellbuehler.acolyte.ui.title

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ch.orellbuehler.acolyte.R
import ch.orellbuehler.acolyte.feature.title.RelinkPresenter
import ch.orellbuehler.acolyte.ui.library.libraryErrorText
import ch.orellbuehler.acolyte.ui.theme.Spacing

@Composable
fun RelinkContent(
    presenter: RelinkPresenter,
    viewModel: TitleViewModel,
) {
    val state by presenter.state.collectAsStateWithLifecycle()
    LaunchedEffect(presenter) { presenter.load() }
    LaunchedEffect(state.done) { if (state.done) viewModel.close() }
    SheetTitle(stringResource(R.string.cleanup_relink), state.label.takeIf { it.isNotBlank() })
    Column(Modifier.padding(horizontal = Spacing.Screen), verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        if (state.folderName.isNotBlank()) {
            Text(stringResource(R.string.cleanup_relink_note, state.folderName), style = MaterialTheme.typography.bodyMedium)
        }
        OutlinedTextField(
            value = state.folder,
            onValueChange = presenter::setFolder,
            label = { Text(stringResource(R.string.cleanup_relink_folder)) },
            isError = state.error != null,
            supportingText = { state.error?.let { Text(libraryErrorText(it)) } },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
        if (state.found.isNotEmpty()) {
            Text(stringResource(R.string.cleanup_relink_found), style = MaterialTheme.typography.titleSmall)
            state.found.forEach { found ->
                Card(
                    onClick = { presenter.setFolder(found.folder) },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        Modifier.padding(Spacing.Medium),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.Small),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.XSmall)) {
                            Text(found.folder, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (found.found > 0) {
                                Text(
                                    pluralStringResource(R.plurals.library_codecs_files, found.found, found.found),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (state.folder == found.folder) Icon(Icons.Rounded.Check, contentDescription = null)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
            TextButton(onClick = viewModel::close) { Text(stringResource(R.string.common_cancel)) }
            Button(onClick = { viewModel.launch { presenter.save() } }, enabled = state.canSave) {
                Text(stringResource(R.string.cleanup_relink_go))
            }
        }
    }
}
