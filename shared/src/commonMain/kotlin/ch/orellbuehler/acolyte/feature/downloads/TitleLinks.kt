package ch.orellbuehler.acolyte.feature.downloads

import ch.orellbuehler.acolyte.api.Api
import ch.orellbuehler.acolyte.api.LibraryEndpoints
import ch.orellbuehler.acolyte.api.model.GridTitle
import ch.orellbuehler.acolyte.api.valueOrNull
import ch.orellbuehler.acolyte.feature.library.trustedTmdb

internal class TitleLinks(
    private val api: Api,
) {
    private val known = mutableMapOf<Long, DownloadTitleLink>()

    suspend fun resolve(titleId: Long): DownloadTitleLink? {
        if (titleId <= 0) return null
        known[titleId]?.let { return it }
        val title = api.result(LibraryEndpoints.titleVersions, "id" to titleId).valueOrNull() ?: return null
        val kind = title.kind.takeIf { it == "movie" || it == "show" } ?: return null
        return DownloadTitleLink(kind, trustedTmdb(kind, title.ids), titleId).also { known[titleId] = it }
    }

    suspend fun briefs(): Map<Long, GridTitle>? =
        api
            .result(LibraryEndpoints.titles, "brief" to 1)
            .valueOrNull()
            ?.titles
            ?.associateBy { it.id }
}
