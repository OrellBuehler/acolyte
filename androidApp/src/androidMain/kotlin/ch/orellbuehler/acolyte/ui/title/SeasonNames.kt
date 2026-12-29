package ch.orellbuehler.acolyte.ui.title

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ch.orellbuehler.acolyte.R
import ch.orellbuehler.acolyte.api.model.SeasonSearchName
import ch.orellbuehler.acolyte.feature.title.SeasonNamesProblem
import ch.orellbuehler.acolyte.feature.title.ShowSeasonsPresenter
import ch.orellbuehler.acolyte.feature.title.ShowSeasonsState
import ch.orellbuehler.acolyte.ui.components.ErrorBanner
import ch.orellbuehler.acolyte.ui.components.NoticeBanner
import ch.orellbuehler.acolyte.ui.theme.Spacing

private const val NAMES = 3

@Composable
fun SeasonNames(
    season: Int,
    names: List<SeasonSearchName>,
    state: ShowSeasonsState,
    presenter: ShowSeasonsPresenter,
    viewModel: TitleViewModel,
) {
    var editing by remember(season) { mutableStateOf(false) }
    val rows = remember(season) { mutableStateListOf<Pair<String, String>>() }
    LibraryCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.season_names_label), style = MaterialTheme.typography.titleSmall)
                if (names.isNotEmpty() && !editing) {
                    val shown = names.map { n -> n.first?.let { stringResource(R.string.season_names_from, n.name, it) } ?: n.name }
                    Text(
                        shown.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!editing) {
                TextButton(onClick = {
                    rows.clear()
                    rows += List(NAMES) { i -> names.getOrNull(i).let { it?.name.orEmpty() to it?.first?.toString().orEmpty() } }
                    presenter.clearNamesProblem()
                    editing = true
                }) { Text(stringResource(R.string.season_names_change)) }
            }
        }
        if (editing) {
            rows.forEachIndexed { i, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                    OutlinedTextField(
                        value = row.first,
                        onValueChange = { rows[i] = it.take(120) to row.second },
                        label = { Text(stringResource(R.string.season_names_name, i + 1)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = row.second,
                        onValueChange = { text -> rows[i] = row.first to text.filter { it.isDigit() }.take(3) },
                        label = { Text(stringResource(R.string.season_names_first)) },
                        placeholder = { Text("1") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.width(112.dp),
                    )
                }
            }
            Text(
                stringResource(R.string.season_names_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            when (state.namesProblem) {
                SeasonNamesProblem.BAD -> NoticeBanner(stringResource(R.string.season_names_bad))
                SeasonNamesProblem.UNSUPPORTED -> NoticeBanner(stringResource(R.string.common_needs_server, "1.4.20"))
                SeasonNamesProblem.FAILED -> state.namesError?.let { ErrorBanner(it) }
                null -> Unit
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                TextButton(onClick = { editing = false }, enabled = !state.namesBusy) { Text(stringResource(R.string.common_cancel)) }
                Button(
                    onClick = {
                        viewModel.launch {
                            if (presenter.saveNames(season, rows.map { SeasonSearchName(it.first, it.second.toIntOrNull()) })) {
                                editing =
                                    false
                            }
                        }
                    },
                    enabled = !state.namesBusy,
                ) { Text(stringResource(R.string.title_save)) }
            }
        }
    }
}
