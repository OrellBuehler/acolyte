package ch.orellbuehler.acolyte.contract

internal object GapsDiscover {
    val problems: Map<String, String> =
        mapOf(
            "POST /api/v1/shows body.season_numbers: sent by the model but not in the spec" to
                "shows.AddHandlers.addShow reads season_numbers (routes_add.go, 1.3.12); the spec's body does not list it",
        )
}
