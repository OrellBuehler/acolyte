package ch.orellbuehler.acolyte.ui.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ch.orellbuehler.acolyte.AcolyteSdk
import ch.orellbuehler.acolyte.aiApprovals
import ch.orellbuehler.acolyte.feature.account.AiApprovalsPresenter
import kotlinx.coroutines.launch

class AiApprovalsViewModel(
    sdk: AcolyteSdk,
) : ViewModel() {
    private val presenter: AiApprovalsPresenter = sdk.aiApprovals()
    val state = presenter.state

    init {
        viewModelScope.launch { presenter.load() }
    }

    fun refresh() = viewModelScope.launch { presenter.refresh() }

    fun decide(
        token: String,
        allow: Boolean,
    ) = viewModelScope.launch { presenter.decide(token, allow) }
}
