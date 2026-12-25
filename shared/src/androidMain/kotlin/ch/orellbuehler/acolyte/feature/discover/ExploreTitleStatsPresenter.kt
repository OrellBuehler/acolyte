package ch.orellbuehler.acolyte.feature.discover

import ch.orellbuehler.acolyte.api.Api
import ch.orellbuehler.acolyte.api.DiscoverEndpoints
import ch.orellbuehler.acolyte.api.valueOrNull
import ch.orellbuehler.acolyte.session.Account
import ch.orellbuehler.acolyte.session.Role
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LayerStatLine(
    val layer: String,
    val shown: Int,
    val opens: Int,
    val asks: Int,
) {
    val rate: Double get() = if (shown > 0) (opens + asks).toDouble() / shown else -1.0
}

class ExploreTitleStatsPresenter internal constructor(
    private val api: Api,
    private val account: () -> Account?,
) {
    private val mutableLayers = MutableStateFlow<List<LayerStatLine>>(emptyList())

    val layers: StateFlow<List<LayerStatLine>> = mutableLayers.asStateFlow()

    suspend fun refresh() {
        val me = account()
        mutableLayers.value =
            if (me?.role == Role.OWNER && !me.isHeld(ROW_TITLE_STATS)) {
                api
                    .result(DiscoverEndpoints.titleStats)
                    .valueOrNull()
                    ?.layers
                    .orEmpty()
                    .map { LayerStatLine(it.layer, it.shown, it.opens, it.asks) }
            } else {
                emptyList()
            }
    }

    private companion object {
        const val ROW_TITLE_STATS = "row_title_stats"
    }
}
