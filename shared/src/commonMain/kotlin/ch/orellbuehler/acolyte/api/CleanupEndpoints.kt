package ch.orellbuehler.acolyte.api

import ch.orellbuehler.acolyte.api.model.CleanupPreview
import ch.orellbuehler.acolyte.api.model.CleanupRule
import ch.orellbuehler.acolyte.api.model.CleanupRuleBody
import ch.orellbuehler.acolyte.api.model.CleanupRuleList
import ch.orellbuehler.acolyte.api.model.LeavingList
import ch.orellbuehler.acolyte.api.model.RelinkBody
import ch.orellbuehler.acolyte.api.model.RelinkFolders
import ch.orellbuehler.acolyte.api.model.RelinkResult
import ch.orellbuehler.acolyte.api.model.TitleKeep
import ch.orellbuehler.acolyte.api.model.TitleKeepSet

internal data object CleanupEndpoints : EndpointGroup() {
    val rules = get("/api/v1/library/cleanup-rules", CleanupRuleList.serializer(), Need.USERS, Part.MEDIA)
    val add = post("/api/v1/library/cleanup-rules", CleanupRuleBody.serializer(), CleanupRule.serializer(), Need.USERS, Part.MEDIA)
    val change = put("/api/v1/library/cleanup-rules/{id}", CleanupRuleBody.serializer(), CleanupRule.serializer(), Need.USERS, Part.MEDIA)
    val remove = delete("/api/v1/library/cleanup-rules/{id}", NoContent, Need.USERS, Part.MEDIA)
    val previewNew =
        post("/api/v1/library/cleanup-rules/preview", CleanupRuleBody.serializer(), CleanupPreview.serializer(), Need.USERS, Part.MEDIA)
    val preview = get("/api/v1/library/cleanup-rules/{id}/preview", CleanupPreview.serializer(), Need.USERS, Part.MEDIA)
    val leavingSoon = get("/api/v1/library/leaving-soon", LeavingList.serializer(), Need.SIGNED_IN, Part.MEDIA)
    val keep = get("/api/v1/titles/{id}/keep", TitleKeep.serializer(), Need.SIGNED_IN, Part.TITLE)
    val setKeep = put("/api/v1/titles/{id}/keep", TitleKeepSet.serializer(), TitleKeep.serializer(), Need.USERS, Part.TITLE)

    val relinkFolders = get("/api/v1/titles/{id}/versions/{vid}/relink", RelinkFolders.serializer(), Need.MANAGE_LIBRARY, Part.TITLE)
    val relink =
        post(
            "/api/v1/titles/{id}/versions/{vid}/relink",
            RelinkBody.serializer(),
            RelinkResult.serializer(),
            Need.MANAGE_LIBRARY,
            Part.TITLE,
        )
}
