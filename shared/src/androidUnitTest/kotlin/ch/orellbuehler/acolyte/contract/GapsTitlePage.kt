package ch.orellbuehler.acolyte.contract

internal object GapsTitlePage {
    val problems: Map<String, String> =
        mapOf(
            "PUT /api/v1/titles/{id} body.season_folders: sent by the model but not in the spec" to
                "Go TitleChange (discover/title_change.go) takes season_folders (on, off or empty for the naming default)",
            "POST /api/v1/titles/{id}/delete body.version_id: sent by the model but not in the spec" to
                "Go RemoveScope takes version_id to stop one copy of a title",
            "POST /api/v1/titles/{id}/delete body.file_id: sent by the model but not in the spec" to
                "Go RemoveScope takes file_id to delete one file",
            "POST /api/v1/titles/{id}/delete body.acknowledge_protection: sent by the model but not in the spec" to
                "Go RemoveScope takes acknowledge_protection to delete protected files",
            "DELETE /api/v1/titles/{id}/versions/{vid}: query parameter 'held' is not in the spec (it has [])" to
                "the handler answers 409 with a held count and takes held=drop to retry",
            "POST /api/v1/releases/{id}/choose body.slot_ids: sent by the model but not in the spec" to
                "Go choose body takes slot_ids for a held copy that covers several episodes",
        )
}
