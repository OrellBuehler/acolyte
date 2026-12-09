package ch.orellbuehler.acolyte.feature.library

import ch.orellbuehler.acolyte.api.Api
import ch.orellbuehler.acolyte.api.ApiError
import ch.orellbuehler.acolyte.api.ApiResult
import ch.orellbuehler.acolyte.api.HealthEndpoints
import ch.orellbuehler.acolyte.api.LibraryEndpoints
import ch.orellbuehler.acolyte.api.model.FolderChange

internal suspend fun Api.setCopiesExpected(
    folder: Long,
    on: Boolean,
): ApiError? =
    when (val result = result(LibraryEndpoints.changeFolder, FolderChange(copiesExpected = on), "id" to folder)) {
        is ApiResult.Ok -> {
            result(HealthEndpoints.runChecks)
            null
        }
        is ApiResult.Failed -> result.error
    }
