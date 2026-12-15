package ch.orellbuehler.acolyte.contract

internal object GapsRequests {
    val problems: Map<String, String> =
        mapOf(
            "PUT /api/v1/settings/asks body.owner_auto_approve_shows: sent by the model but not in the spec" to
                "Go requests.Settings (settings.go) has owner_auto_approve_shows; the spec's AskSettings lags",
            "PUT /api/v1/settings/asks body.media_favourites: sent by the model but not in the spec" to
                "Go requests.Settings (settings.go) has media_favourites; the spec's AskSettings lags",
            "POST /api/v1/asks/{id}/approve body.also_copies: sent by the model but not in the spec" to
                "Go requests.ApproveOptions (approve.go) takes also_copies; the spec body lags",
        )
}
