package ch.orellbuehler.acolyte.ui.cleanup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ch.orellbuehler.acolyte.AcolyteSdk
import ch.orellbuehler.acolyte.feature.Phase
import ch.orellbuehler.acolyte.feature.cleanup.CleanupRulesState
import ch.orellbuehler.acolyte.feature.cleanup.LeavingSoonState
import ch.orellbuehler.acolyte.feature.cleanup.TitleKeepState
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class CleanupRulesViewModel(
    sdk: AcolyteSdk,
) : ViewModel() {
    private val presenter = sdk.cleanupRules()

    val state: StateFlow<CleanupRulesState> = presenter.state

    init {
        viewModelScope.launch { presenter.load() }
    }

    fun refresh() {
        viewModelScope.launch { presenter.refresh() }
    }

    fun openNew() = presenter.openNew()

    fun openEdit(id: Long) = presenter.openEdit(id)

    fun closeEditor() = presenter.closeEditor()

    fun setName(name: String) = presenter.setName(name)

    fun setKind(kind: String) = presenter.setKind(kind)

    fun setFolder(id: Long) = presenter.setFolder(id)

    fun setFinished(on: Boolean) = presenter.setFinished(on)

    fun setFinishedDays(text: String) = presenter.setFinishedDays(text)

    fun togglePerson(key: String) = presenter.togglePerson(key)

    fun setLastWatched(text: String) = presenter.setLastWatched(text)

    fun setCollection(name: String) = presenter.setCollection(name)

    fun setAddedUnwatched(text: String) = presenter.setAddedUnwatched(text)

    fun toggleAsker(id: Long) = presenter.toggleAsker(id)

    fun setGrace(text: String) = presenter.setGrace(text)

    fun setNeverAdd(on: Boolean) = presenter.setNeverAdd(on)

    fun setPlexLabel(on: Boolean) = presenter.setPlexLabel(on)

    fun save() {
        viewModelScope.launch { presenter.save() }
    }

    fun turnOn(id: Long) {
        viewModelScope.launch { presenter.turnOn(id) }
    }

    fun turnOff(id: Long) {
        viewModelScope.launch { presenter.turnOff(id) }
    }

    fun remove(id: Long) {
        viewModelScope.launch { presenter.remove(id) }
    }

    fun previewRule(id: Long) {
        viewModelScope.launch { presenter.previewRule(id) }
    }

    fun previewDraft() {
        viewModelScope.launch { presenter.previewDraft() }
    }

    fun closePreview() = presenter.closePreview()

    fun keep(titleId: Long) {
        viewModelScope.launch { presenter.keep(titleId) }
    }

    fun dismissNotice(seq: Int) = presenter.dismissNotice(seq)
}

class LeavingSoonViewModel(
    sdk: AcolyteSdk,
) : ViewModel() {
    private val presenter = sdk.leavingSoon()

    val state: StateFlow<LeavingSoonState> = presenter.state

    init {
        viewModelScope.launch { presenter.load() }
    }

    fun refresh() {
        viewModelScope.launch { presenter.refresh() }
    }

    fun resume() {
        if (state.value.status.phase == Phase.READY) refresh()
    }

    fun keep(id: Long) {
        viewModelScope.launch { presenter.keep(id) }
    }

    fun dismissNotice(seq: Int) = presenter.dismissNotice(seq)
}

class TitleKeepViewModel(
    sdk: AcolyteSdk,
    titleId: Long,
) : ViewModel() {
    private val presenter = sdk.titleKeep(titleId)

    val state: StateFlow<TitleKeepState> = presenter.state

    init {
        viewModelScope.launch { presenter.load() }
    }

    fun setKeep(on: Boolean) {
        viewModelScope.launch { presenter.setKeep(on) }
    }

    fun dismissNotice(seq: Int) = presenter.dismissNotice(seq)
}
