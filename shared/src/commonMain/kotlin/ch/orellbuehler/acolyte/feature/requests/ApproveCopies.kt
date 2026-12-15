package ch.orellbuehler.acolyte.feature.requests

import ch.orellbuehler.acolyte.api.model.AlsoCopy
import ch.orellbuehler.acolyte.api.model.ApproveBody
import ch.orellbuehler.acolyte.api.model.Ask
import ch.orellbuehler.acolyte.api.model.LibraryFolder

const val MAIN_COPY: String = "main"

data class CopyTick(
    val key: String,
    val line: String,
    val name: String,
    val ticked: Boolean,
    val asked: Boolean,
)

internal data class ReviewDecision(
    val askId: Long,
    val approve: Boolean,
    val body: ApproveBody = ApproveBody(),
    val name: String = "",
)

internal fun copyKey(
    pills: List<QualityPill>,
    ask: Ask,
): String {
    val line = ask.askedLine
    return if (pills.any { it.key == line && it.extra }) line else MAIN_COPY
}

internal fun siblingsOf(
    ask: Ask,
    asks: List<Ask>,
): List<Ask> {
    if (ask.isArtist) return emptyList()

    fun same(other: Ask): Boolean =
        if (ask.tmdbId.isNotEmpty()) other.tmdbId == ask.tmdbId else ask.ref.isNotEmpty() && other.ref == ask.ref
    return asks.filter { it.id != ask.id && it.state == ASKED && it.kind == ask.kind && same(it) }
}

internal fun copyKeys(
    pills: List<QualityPill>,
    asks: List<Ask>,
): List<String> = asks.map { copyKey(pills, it) }.distinct()

internal fun copyTicks(
    pills: List<QualityPill>,
    ticked: List<String>,
    asked: List<String>,
): List<CopyTick> {
    val extras = pills.filter { it.extra }
    if (extras.isEmpty()) return emptyList()
    val main = pills.firstOrNull { !it.extra }
    val first = CopyTick(MAIN_COPY, main?.line ?: STANDARD_LINE, "", MAIN_COPY in ticked, MAIN_COPY in asked)
    return listOf(first) + extras.map { CopyTick(it.key, it.line, it.name, it.key in ticked, it.key in asked) }
}

internal fun sameParts(
    a: Ask,
    b: Ask,
): Boolean = a.futureOnly == b.futureOnly && a.seasons == b.seasons && a.episodes == b.episodes

internal fun planApprove(
    ask: Ask,
    others: List<Ask>,
    pills: List<QualityPill>,
    ticked: List<String>,
    main: QualityPill?,
    folderId: Long,
    base: ApproveBody,
): List<ReviewDecision> {
    val asks = listOf(ask) + others
    val mainLine = main?.line ?: pills.firstOrNull { !it.extra }?.line ?: STANDARD_LINE
    val order = ticked.sortedBy { if (it == MAIN_COPY) 0 else 1 }

    fun line(key: String): String = if (key == MAIN_COPY) mainLine else key

    fun rules(key: String): Long = if (key == MAIN_COPY) main?.rulesId ?: 0 else 0

    fun approval(
        target: Ask,
        key: String,
        folder: Long,
    ): ReviewDecision {
        val parts = if (target.id == ask.id || sameParts(ask, target)) base else ApproveBody()
        val body =
            parts.copy(
                quality = line(key).takeIf { it != target.askedLine },
                pickRulesId = rules(key),
                libraryFolderId = folder,
            )
        return ReviewDecision(target.id, true, body, target.name)
    }

    val out = mutableListOf<ReviewDecision>()
    val unasked = mutableListOf<String>()
    for (key in order) {
        val target = asks.firstOrNull { copyKey(pills, it) == key }
        if (target == null) {
            unasked += key
            continue
        }
        out += approval(target, key, if (key == order.first()) folderId else 0)
    }
    if (out.isEmpty() && unasked.isNotEmpty()) {
        out += approval(ask, unasked.removeAt(0), folderId)
    }
    if (out.isEmpty()) return emptyList()
    if (unasked.isNotEmpty()) {
        val also =
            unasked.map { key ->
                AlsoCopy(
                    quality = line(key),
                    pickRulesId = rules(key),
                    libraryFolderId = if (key == MAIN_COPY) folderId else 0,
                )
            }
        out[0] = out[0].copy(body = out[0].body.copy(alsoCopies = also))
    }
    val used = out.map { it.askId }.toSet()
    for (target in asks) {
        if (target.id !in used && copyKey(pills, target) !in ticked) {
            out += ReviewDecision(target.id, false, name = target.name)
        }
    }
    return out
}

internal fun folderChoices(
    folders: List<LibraryFolder>,
    ask: Ask,
): List<LibraryFolder> {
    val kind =
        when (ask.kind) {
            "show" -> "show"
            "artist" -> "music"
            else -> "movie"
        }
    return folders.filter { it.kind == kind && !it.lookOnly }
}
