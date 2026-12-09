package ch.orellbuehler.acolyte.contract

internal object GapsTitles {
    val problems: Map<String, String> =
        mapOf(
            "POST /api/v1/library-folders/{id}/adopt body.folders[].seasons: sent by the model but not in the spec" to
                "library.AdoptChoice (adopt.go, 1.3.x) takes seasons, the season choice a show folder is added with; the spec body lags",
        )
}
