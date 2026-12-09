package ch.orellbuehler.acolyte.contract

internal object GapsLibrary {
    val problems: Map<String, String> =
        mapOf(
            "PUT /api/v1/albums/{id} body.keep_edition: sent by the model but not in the spec" to
                "internal/music/routes_library.go albumHelp reads keep_edition, the id of another Pressing, to keep that edition as its own album",
        )
}
