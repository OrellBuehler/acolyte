package ch.orellbuehler.acolyte.ui.title

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import ch.orellbuehler.acolyte.R
import ch.orellbuehler.acolyte.feature.title.VersionChoices

@Composable
internal fun versionNewEpisodesText(choice: String): String =
    stringResource(
        when (choice) {
            VersionChoices.WANT -> R.string.titles_version_new_episodes_want
            VersionChoices.SKIP -> R.string.titles_version_new_episodes_skip
            else -> R.string.titles_version_new_episodes_follow
        },
    )
