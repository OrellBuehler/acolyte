package ch.orellbuehler.acolyte.feature.cleanup

import ch.orellbuehler.acolyte.api.Api
import ch.orellbuehler.acolyte.api.LibraryEndpoints
import ch.orellbuehler.acolyte.api.valueOrNull

internal suspend fun Api.deleteAtOnce(): Boolean = result(LibraryEndpoints.fileSettings).valueOrNull()?.deleteAtOnce == true
