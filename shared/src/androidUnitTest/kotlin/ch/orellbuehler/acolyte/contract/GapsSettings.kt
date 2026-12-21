package ch.orellbuehler.acolyte.contract

internal object GapsSettings {
    private const val DOWNLOADER_REPLACE = "Go downloads.Input (downloader_settings.go) takes category_after_replace; the spec lags"

    val problems: Map<String, String> =
        mapOf(
            "POST /api/v1/downloaders body.category_after_replace: sent by the model but not in the spec" to DOWNLOADER_REPLACE,
            "PUT /api/v1/downloaders/{id} body.category_after_replace: sent by the model but not in the spec" to DOWNLOADER_REPLACE,
            "PUT /api/v1/settings/search body.name_shows_audio: sent by the model but not in the spec" to
                "Go sources/routes_settings.go takes name_shows_audio (1.4.9); the spec lags",
            "PUT /api/v1/settings/ui body.log_level: sent by the model but not in the spec" to
                "health.UISettings (routes_ui_settings.go) takes log_level (owner only); the spec lags",
        )
}
