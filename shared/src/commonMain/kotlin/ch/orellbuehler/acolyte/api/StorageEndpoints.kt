package ch.orellbuehler.acolyte.api

import ch.orellbuehler.acolyte.api.model.StorageClearBody
import ch.orellbuehler.acolyte.api.model.StorageCleared
import ch.orellbuehler.acolyte.api.model.StorageCompacted
import ch.orellbuehler.acolyte.api.model.StorageGroup
import ch.orellbuehler.acolyte.api.model.StorageGroupInput
import ch.orellbuehler.acolyte.api.model.StorageGroupList
import ch.orellbuehler.acolyte.api.model.StorageGroupsChange
import ch.orellbuehler.acolyte.api.model.StorageLimitsChange
import ch.orellbuehler.acolyte.api.model.StoragePlace
import ch.orellbuehler.acolyte.api.model.StorageReport

internal data object StorageEndpoints : EndpointGroup() {
    val report = get("/api/v1/storage", StorageReport.serializer(), Need.OWNER)
    val setLimits = put("/api/v1/storage/limits", StorageLimitsChange.serializer(), StorageReport.serializer(), Need.OWNER)
    val clear = post("/api/v1/storage/clear", StorageClearBody.serializer(), StorageCleared.serializer(), Need.OWNER)
    val compact = post("/api/v1/storage/compact", StorageCompacted.serializer(), Need.OWNER)
}

internal data object StorageGroupsEndpoints : EndpointGroup() {
    val list = get("/api/v1/storage-groups", StorageGroupList.serializer(), Need.MANAGE_LIBRARY)
    val change = put("/api/v1/storage-groups", StorageGroupsChange.serializer(), StorageGroupList.serializer(), Need.SETTINGS)
    val add = post("/api/v1/storage-groups", StorageGroupInput.serializer(), StorageGroup.serializer(), Need.SETTINGS)
    val edit = put("/api/v1/storage-groups/{id}", StorageGroupInput.serializer(), StorageGroup.serializer(), Need.SETTINGS)
    val remove = delete("/api/v1/storage-groups/{id}", NoContent, Need.SETTINGS)
    val place = get("/api/v1/storage-groups/place", StoragePlace.serializer(), Need.MANAGE_LIBRARY, query = listOf("kind"))
}
