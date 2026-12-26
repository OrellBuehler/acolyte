package ch.orellbuehler.acolyte.ui.settings

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import ch.orellbuehler.acolyte.ui.nav.SettingsAiRoute
import ch.orellbuehler.acolyte.ui.nav.SettingsAlertsRoute
import ch.orellbuehler.acolyte.ui.nav.SettingsApiRoute
import ch.orellbuehler.acolyte.ui.nav.SettingsAppearanceRoute
import ch.orellbuehler.acolyte.ui.nav.SettingsBackupsRoute
import ch.orellbuehler.acolyte.ui.nav.SettingsDangerRoute
import ch.orellbuehler.acolyte.ui.nav.SettingsHealthRoute
import ch.orellbuehler.acolyte.ui.nav.SettingsLogsRoute
import ch.orellbuehler.acolyte.ui.nav.SettingsMediaServersRoute
import ch.orellbuehler.acolyte.ui.nav.SettingsMetadataRoute
import ch.orellbuehler.acolyte.ui.nav.SettingsPartsRoute
import ch.orellbuehler.acolyte.ui.nav.SettingsRemoteAccessRoute
import ch.orellbuehler.acolyte.ui.nav.SettingsSchedulesRoute
import ch.orellbuehler.acolyte.ui.nav.SettingsSignInRoute
import ch.orellbuehler.acolyte.ui.nav.SettingsStorageGroupsRoute
import ch.orellbuehler.acolyte.ui.nav.SettingsStorageRoute
import ch.orellbuehler.acolyte.ui.nav.SettingsThisAppRoute
import ch.orellbuehler.acolyte.ui.nav.SettingsTitleDefaultsRoute
import ch.orellbuehler.acolyte.ui.settings.storage.SettingsStorageGroupsScreen
import ch.orellbuehler.acolyte.ui.settings.storage.SettingsStorageScreen

fun NavGraphBuilder.settingsRoutes(nav: NavHostController) {
    val pop: () -> Unit = { nav.popBackStack() }
    val open: (Any) -> Unit = { nav.navigate(it) }
    composable<SettingsSignInRoute> { SettingsSignInScreen(pop, open) }
    composable<SettingsApiRoute> { SettingsApiScreen(pop, open) }
    composable<SettingsAiRoute> { SettingsAiScreen(pop, open) }
    composable<SettingsRemoteAccessRoute> { SettingsRemoteAccessScreen(pop, open) }
    composable<SettingsAppearanceRoute> { SettingsAppearanceScreen(pop, open) }
    composable<SettingsTitleDefaultsRoute> { SettingsTitleDefaultsScreen(pop, open) }
    composable<SettingsMetadataRoute> { SettingsMetadataScreen(pop, open) }
    composable<SettingsAlertsRoute> { SettingsAlertsScreen(pop, open) }
    composable<SettingsBackupsRoute> { SettingsBackupsScreen(pop, open) }
    composable<SettingsLogsRoute> { SettingsLogsScreen(pop, open) }
    composable<SettingsHealthRoute> { SettingsHealthScreen(pop, open) }
    composable<SettingsPartsRoute> { SettingsPartsScreen(pop, open) }
    composable<SettingsThisAppRoute> { SettingsThisAppScreen(pop, open) }
    composable<SettingsDangerRoute> { SettingsDangerScreen(pop, open) }
    composable<SettingsSchedulesRoute> { SettingsSchedulesScreen(pop, open) }
    composable<SettingsMediaServersRoute> { SettingsMediaServersScreen(pop, open) }
    composable<SettingsStorageRoute> { SettingsStorageScreen(pop) }
    composable<SettingsStorageGroupsRoute> { SettingsStorageGroupsScreen(pop) }
}
