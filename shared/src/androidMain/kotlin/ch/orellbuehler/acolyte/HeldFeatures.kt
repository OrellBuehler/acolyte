package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.api.Need
import ch.orellbuehler.acolyte.feature.account.AiApprovalsPresenter
import ch.orellbuehler.acolyte.feature.account.AiConnectPresenter
import ch.orellbuehler.acolyte.feature.discover.ExploreTitleStatsPresenter
import ch.orellbuehler.acolyte.feature.settings.keys.SettingsAiPresenter
import ch.orellbuehler.acolyte.session.Account

fun AcolyteSdk.settingsAi(): SettingsAiPresenter = SettingsAiPresenter(session.api, { session.account }, reauthGate())

fun AcolyteSdk.aiConnect(link: String): AiConnectPresenter = AiConnectPresenter(session.api, { session.account }, reauthGate(), link)

fun AcolyteSdk.aiApprovals(): AiApprovalsPresenter = AiApprovalsPresenter(session.api)

fun AcolyteSdk.exploreTitleStats(): ExploreTitleStatsPresenter = ExploreTitleStatsPresenter(session.api) { session.account }

val Account.aiAppsAvailable: Boolean get() = !isHeld("ai_apps")

val Account.aiApprovalsAvailable: Boolean get() = aiAppsAvailable && can(Need.SETTINGS) && usesCookies
