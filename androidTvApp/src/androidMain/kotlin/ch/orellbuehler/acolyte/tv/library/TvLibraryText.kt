package ch.orellbuehler.acolyte.tv.library

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import ch.orellbuehler.acolyte.feature.library.LibraryKind
import ch.orellbuehler.acolyte.feature.library.LibrarySort
import ch.orellbuehler.acolyte.tv.R

val tvLibrarySorts: List<LibrarySort> = listOf(LibrarySort.ADDED, LibrarySort.TITLE, LibrarySort.YEAR, LibrarySort.SCORE)

@Composable
fun tvLibraryKindText(kind: LibraryKind): String =
    stringResource(if (kind == LibraryKind.SHOW) R.string.tv_discover_type_shows else R.string.tv_discover_type_movies)

@Composable
fun tvLibrarySortText(
    sort: LibrarySort,
    selected: Boolean,
    descending: Boolean,
): String {
    val name =
        stringResource(
            when (sort) {
                LibrarySort.TITLE -> R.string.tv_library_sort_name
                LibrarySort.YEAR -> R.string.tv_library_sort_year
                LibrarySort.SCORE -> R.string.tv_library_sort_score
                else -> R.string.tv_library_sort_added
            },
        )
    return if (selected) "$name ${if (descending) "↓" else "↑"}" else name
}
