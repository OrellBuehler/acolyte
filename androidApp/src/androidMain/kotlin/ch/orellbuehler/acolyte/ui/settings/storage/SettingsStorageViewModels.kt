package ch.orellbuehler.acolyte.ui.settings.storage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ch.orellbuehler.acolyte.AcolyteSdk
import ch.orellbuehler.acolyte.feature.settings.storage.SettingsStorageGroupsState
import ch.orellbuehler.acolyte.feature.settings.storage.SettingsStorageLimit
import ch.orellbuehler.acolyte.feature.settings.storage.SettingsStoragePart
import ch.orellbuehler.acolyte.feature.settings.storage.SettingsStorageState
import ch.orellbuehler.acolyte.feature.settings.storage.SettingsStorageStrategy
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class SettingsStorageViewModel(
    sdk: AcolyteSdk,
) : ViewModel() {
    private val presenter = sdk.settingsStorage()

    val state: StateFlow<SettingsStorageState> = presenter.state

    init {
        viewModelScope.launch { presenter.load() }
    }

    fun refresh() {
        viewModelScope.launch { presenter.refresh() }
    }

    fun setRange(
        part: SettingsStoragePart,
        days: Int,
    ) = presenter.setRange(part, days)

    fun setLimit(
        limit: SettingsStorageLimit,
        value: Int,
    ) {
        viewModelScope.launch { presenter.setLimit(limit, value) }
    }

    fun clear(part: SettingsStoragePart) {
        viewModelScope.launch { presenter.clear(part) }
    }

    fun shrink() {
        viewModelScope.launch { presenter.shrink() }
    }

    fun dismissNotice() = presenter.dismissNotice()
}

class SettingsStorageGroupsViewModel(
    sdk: AcolyteSdk,
) : ViewModel() {
    private val presenter = sdk.settingsStorageGroups()

    val state: StateFlow<SettingsStorageGroupsState> = presenter.state

    init {
        viewModelScope.launch { presenter.load() }
    }

    fun refresh() {
        viewModelScope.launch { presenter.refresh() }
    }

    fun setOn(on: Boolean) {
        viewModelScope.launch { presenter.setOn(on) }
    }

    fun move(
        id: Long,
        by: Int,
    ) {
        viewModelScope.launch { presenter.move(id, by) }
    }

    fun setEnabled(
        id: Long,
        enabled: Boolean,
    ) {
        viewModelScope.launch { presenter.setEnabled(id, enabled) }
    }

    fun remove(id: Long) {
        viewModelScope.launch { presenter.remove(id) }
    }

    fun openNew() = presenter.openNew()

    fun openEdit(id: Long) = presenter.openEdit(id)

    fun closeEditor() = presenter.closeEditor()

    fun setName(text: String) = presenter.setName(text)

    fun setStrategy(strategy: SettingsStorageStrategy) = presenter.setStrategy(strategy)

    fun setMinFree(text: String) = presenter.setMinFree(text)

    fun setGroupEnabled(on: Boolean) = presenter.setGroupEnabled(on)

    fun toggleFolder(
        id: Long,
        on: Boolean,
    ) = presenter.toggleFolder(id, on)

    fun moveFolder(
        id: Long,
        by: Int,
    ) = presenter.moveFolder(id, by)

    fun save() {
        viewModelScope.launch { presenter.save() }
    }

    fun dismissError() = presenter.dismissError()
}
