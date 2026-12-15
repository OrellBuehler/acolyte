package ch.orellbuehler.acolyte.tv.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ch.orellbuehler.acolyte.feature.library.LibraryItem
import ch.orellbuehler.acolyte.feature.library.LibraryKind
import ch.orellbuehler.acolyte.feature.library.LibrarySort
import ch.orellbuehler.acolyte.feature.library.LibraryState
import ch.orellbuehler.acolyte.session.Account
import ch.orellbuehler.acolyte.tv.R
import ch.orellbuehler.acolyte.tv.components.TV_POSTER_COLUMNS
import ch.orellbuehler.acolyte.tv.components.TvAmbientPage
import ch.orellbuehler.acolyte.tv.components.TvChip
import ch.orellbuehler.acolyte.tv.components.TvChipRow
import ch.orellbuehler.acolyte.tv.components.TvEmptyView
import ch.orellbuehler.acolyte.tv.components.TvNoticeBanner
import ch.orellbuehler.acolyte.tv.components.TvPosterCard
import ch.orellbuehler.acolyte.tv.components.TvStatusContent
import ch.orellbuehler.acolyte.tv.components.tvPageInset
import ch.orellbuehler.acolyte.tv.components.tvRowBounds
import ch.orellbuehler.acolyte.tv.nav.LocalTvNavigator
import ch.orellbuehler.acolyte.tv.theme.TvMetrics
import ch.orellbuehler.acolyte.ui.LocalSdk
import ch.orellbuehler.acolyte.ui.components.errorText

class TvLibraryActions(
    val refresh: () -> Unit,
    val setKind: (LibraryKind) -> Unit,
    val setSort: (LibrarySort) -> Unit,
)

@Composable
fun TvLibraryScreen(account: Account) {
    val sdk = LocalSdk.current
    val viewModel = viewModel { TvLibraryViewModel(sdk) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.watch() }
    }
    val actions = remember(viewModel) { TvLibraryActions(viewModel::refresh, viewModel::setKind, viewModel::setSort) }
    TvLibraryContent(state, actions)
}

@Composable
fun TvLibraryContent(
    state: LibraryState,
    actions: TvLibraryActions,
) {
    val navigator = LocalTvNavigator.current
    TvStatusContent(
        status = state.status,
        isEmpty = state.isEmpty,
        reload = actions.refresh,
        empty = {
            TvEmptyView(
                message = stringResource(R.string.tv_library_empty_message),
                icon = Icons.Rounded.VideoLibrary,
            )
        },
    ) {
        TvAmbientPage(topPadding = TvMetrics.marginY) { onFocusImage ->
            item(key = "header") {
                Column {
                    if (state.kinds.size > 1) {
                        TvChipRow {
                            items(state.kinds, key = { it.name }) { kind ->
                                TvChip(tvLibraryKindText(kind), kind == state.kind, { actions.setKind(kind) })
                            }
                        }
                    }
                    TvChipRow {
                        items(tvLibrarySorts.filter { it in state.sorts }, key = { it.name }) { sort ->
                            val selected = sort == state.sort
                            TvChip(tvLibrarySortText(sort, selected, state.descending), selected, { actions.setSort(sort) })
                        }
                    }
                    state.status.error?.let { TvNoticeBanner(errorText(it), Modifier.tvPageInset()) }
                }
            }
            items(
                state.items.filter { it.canOpen }.chunked(TV_POSTER_COLUMNS),
                key = { line -> "${state.kind.name}-${line.first().id}" },
            ) { line ->
                Row(
                    Modifier.tvRowBounds().padding(horizontal = TvMetrics.marginX),
                    horizontalArrangement = Arrangement.spacedBy(TvMetrics.gutter),
                ) {
                    line.forEach { item ->
                        TvPosterCard(
                            title = item.name,
                            image = item.poster,
                            subtitle = if (item.year > 0) item.year.toString() else null,
                            progress = tvLibraryProgress(item),
                            onClick = { navigator.openTitle(item.kind.wire, item.tmdb, item.id) },
                            onFocus = { onFocusImage(item.poster) },
                        )
                    }
                }
            }
        }
    }
}

private fun tvLibraryProgress(item: LibraryItem): Float? = if (item.kind != LibraryKind.MOVIE && item.total > 1) item.share else null
