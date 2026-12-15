package ch.orellbuehler.acolyte.tv.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ch.orellbuehler.acolyte.AcolyteSdk
import ch.orellbuehler.acolyte.feature.library.LibraryKind
import ch.orellbuehler.acolyte.feature.library.LibrarySort
import ch.orellbuehler.acolyte.feature.library.LibraryState
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class TvLibraryViewModel(
    sdk: AcolyteSdk,
) : ViewModel() {
    private val presenter = sdk.library(null)

    val state: StateFlow<LibraryState> = presenter.state

    init {
        viewModelScope.launch { presenter.load() }
    }

    fun refresh() {
        viewModelScope.launch { presenter.refresh() }
    }

    fun setKind(kind: LibraryKind) = presenter.setKind(kind)

    fun setSort(sort: LibrarySort) = presenter.setSort(sort)

    suspend fun watch() = presenter.watch()
}
