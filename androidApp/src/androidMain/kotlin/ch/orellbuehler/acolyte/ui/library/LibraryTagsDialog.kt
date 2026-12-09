package ch.orellbuehler.acolyte.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import ch.orellbuehler.acolyte.R
import ch.orellbuehler.acolyte.feature.library.LibraryPresenter
import ch.orellbuehler.acolyte.feature.library.LibraryState
import ch.orellbuehler.acolyte.feature.library.TagsMode
import ch.orellbuehler.acolyte.ui.theme.Spacing

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TagsDialog(
    mode: TagsMode,
    state: LibraryState,
    model: PresenterViewModel<LibraryPresenter>,
    onDismiss: () -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) { model.run { loadTagOptions() } }
    val picked = text.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    val count = state.selectedCount
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    when (mode) {
                        TagsMode.ADD -> R.string.library_action_tags_add
                        TagsMode.REMOVE -> R.string.library_action_tags_remove
                        TagsMode.REPLACE -> R.string.library_action_tags_replace
                    },
                ),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                MutedText(pluralStringResource(R.plurals.library_selected, count, count))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(512) },
                    label = { Text(stringResource(R.string.library_tags_field)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                MutedText(stringResource(if (mode == TagsMode.REPLACE) R.string.library_tags_replace_hint else R.string.library_tags_hint))
                if (state.tagOptions.isNotEmpty()) {
                    MutedText(stringResource(R.string.library_tags_yours))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                        state.tagOptions.forEach { tag ->
                            AssistChip(
                                onClick = { if (tag !in picked) text = (picked + tag).joinToString(", ") },
                                label = { Text(tag) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = picked.isNotEmpty() || mode == TagsMode.REPLACE,
                onClick = {
                    onDismiss()
                    model.run { retagSelected(mode, picked) }
                },
            ) {
                Text(
                    stringResource(
                        when (mode) {
                            TagsMode.ADD -> R.string.library_action_tags_add
                            TagsMode.REMOVE -> R.string.library_action_tags_remove
                            TagsMode.REPLACE -> R.string.library_action_tags_replace
                        },
                    ),
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.library_cancel)) } },
    )
}
