package ch.orellbuehler.acolyte.ui.title

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ch.orellbuehler.acolyte.R
import ch.orellbuehler.acolyte.feature.library.ChangeMatchPresenter
import ch.orellbuehler.acolyte.feature.library.MatchOption
import ch.orellbuehler.acolyte.ui.components.NoticeBanner
import ch.orellbuehler.acolyte.ui.library.libraryErrorText
import ch.orellbuehler.acolyte.ui.theme.Spacing

@Composable
fun ChangeMatchContent(
    presenter: ChangeMatchPresenter,
    launch: (suspend () -> Unit) -> Unit,
    close: () -> Unit,
) {
    val state by presenter.state.collectAsStateWithLifecycle()
    LaunchedEffect(presenter) { presenter.look() }
    LaunchedEffect(state.done) { if (state.done) close() }
    SheetTitle(stringResource(R.string.match_title), state.current)
    Column(Modifier.padding(horizontal = Spacing.Screen), verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        Text(
            stringResource(
                when (state.kind) {
                    "show" -> R.string.match_note_show
                    "music" -> R.string.match_note_artist
                    else -> R.string.match_note_movie
                },
            ),
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedTextField(
            value = state.term,
            onValueChange = presenter::setTerm,
            label = { Text(stringResource(R.string.match_search)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { launch { presenter.look() } }),
            modifier = Modifier.fillMaxWidth(),
        )
        FilledTonalButton(onClick = { launch { presenter.look() } }, enabled = state.canLook && !state.looking) {
            Text(stringResource(R.string.library_import_lookup_button))
        }
        if (state.looking) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        if (state.unsupported) {
            NoticeBanner(stringResource(R.string.common_needs_server, "1.4.14"))
        } else {
            state.error?.let { NoticeBanner(libraryErrorText(it)) }
        }
        if (state.nothing) {
            Text(
                stringResource(R.string.library_import_lookup_nothing, state.idHint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        state.options.forEach { option ->
            MatchRow(option, state.using) { launch { presenter.use(option.key) } }
        }
    }
}

@Composable
private fun MatchRow(
    option: MatchOption,
    using: String,
    onUse: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.Medium),
    ) {
        SmallPoster(option.poster, option.name, 44.dp)
        Column(Modifier.weight(1f)) {
            Text(option.label, style = MaterialTheme.typography.titleSmall)
            val note =
                when {
                    option.now -> R.string.match_now
                    option.inLibrary -> R.string.library_import_status_in_library
                    else -> null
                }
            if (note != null) {
                Text(
                    stringResource(note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (using == option.key) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        } else if (option.canUse) {
            FilledTonalButton(onClick = onUse, enabled = using.isEmpty()) { Text(stringResource(R.string.library_import_lookup_use)) }
        }
    }
}
