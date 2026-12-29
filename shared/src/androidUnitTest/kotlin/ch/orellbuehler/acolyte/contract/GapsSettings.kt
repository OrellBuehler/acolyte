package ch.orellbuehler.acolyte.contract

internal object GapsSettings {
    private const val DOWNLOADER_REPLACE = "Go downloads.Input (downloader_settings.go) takes category_after_replace; the spec lags"

    val problems: Map<String, String> =
        mapOf(
            "POST /api/v1/downloaders body.category_after_replace: sent by the model but not in the spec" to DOWNLOADER_REPLACE,
            "PUT /api/v1/downloaders/{id} body.category_after_replace: sent by the model but not in the spec" to DOWNLOADER_REPLACE,
            "GET /api/v1/app/update/install: query parameter 'page' is not in the spec (it has [])" to
                "Go updates/install_routes.go: without page=1 a page from before 1.4.16 is told the restart still goes on",
            "POST /api/v1/app/update/install: sends a body but the spec takes none" to
                "Go updates/install_routes.go reads an optional {one_way}",
            "PUT /api/v1/settings/search body.name_shows_audio: sent by the model but not in the spec" to
                "Go sources/routes_settings.go takes name_shows_audio (1.4.9); the spec lags",
            "PUT /api/v1/settings/ui body.log_level: sent by the model but not in the spec" to
                "health.UISettings (routes_ui_settings.go) takes log_level (owner only); the spec lags",
        )
}
