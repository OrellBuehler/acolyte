package ch.orellbuehler.acolyte.contract

internal object GapsDownloads {
    private const val VERSION_ROUTING = "Go VersionInput and VersionChange (internal/library/versions.go) take downloader_id and category"
    private const val SETTINGS = "Go downloads.DownloaderSettings (routes_downloaders.go) has fields the spec lacks"

    val problems: Map<String, String> =
        mapOf(
            "PUT /api/v1/settings/downloaders body.downloads_auto_import: sent by the model but not in the spec" to SETTINGS,
            "PUT /api/v1/titles/{id}/versions/{vid} body.downloader_id: sent by the model but not in the spec" to VERSION_ROUTING,
            "PUT /api/v1/titles/{id}/versions/{vid} body.category: sent by the model but not in the spec" to VERSION_ROUTING,
            "POST /api/v1/titles/{id}/versions body.downloader_id: sent by the model but not in the spec" to VERSION_ROUTING,
            "POST /api/v1/titles/{id}/versions body.category: sent by the model but not in the spec" to VERSION_ROUTING,
            "POST /api/v1/titles/{id}/files/{fid}/keep-and-add body.downloader_id: sent by the model but not in the spec" to
                VERSION_ROUTING,
            "POST /api/v1/titles/{id}/files/{fid}/keep-and-add body.category: sent by the model but not in the spec" to
                VERSION_ROUTING,
            "POST /api/v1/titles body.more_versions[].downloader_id: sent by the model but not in the spec" to VERSION_ROUTING,
            "POST /api/v1/titles body.more_versions[].category: sent by the model but not in the spec" to VERSION_ROUTING,
            "POST /api/v1/shows body.more_versions[].downloader_id: sent by the model but not in the spec" to VERSION_ROUTING,
            "POST /api/v1/shows body.more_versions[].category: sent by the model but not in the spec" to VERSION_ROUTING,
        )
}
