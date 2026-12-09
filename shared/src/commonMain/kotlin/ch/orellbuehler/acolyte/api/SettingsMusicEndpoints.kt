package ch.orellbuehler.acolyte.api

import ch.orellbuehler.acolyte.api.model.MusicApplied
import ch.orellbuehler.acolyte.api.model.MusicApplyBody

internal data object SettingsMusicEndpoints : EndpointGroup() {
    val apply =
        post("/api/v1/settings/music/apply", MusicApplyBody.serializer(), MusicApplied.serializer(), Need.MANAGE_LIBRARY, Part.MUSIC)
}
