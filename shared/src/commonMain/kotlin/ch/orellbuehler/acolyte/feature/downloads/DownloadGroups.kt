package ch.orellbuehler.acolyte.feature.downloads

import ch.orellbuehler.acolyte.api.model.DownloadRow

data class DownloadCopy(
    val key: String,
    val name: String,
    val tracker: String,
    val downloader: String,
    val word: StatusWord,
)

enum class LabelKind(
    val wire: String,
) {
    WHO("who"),
    CATEGORY("category"),
    TAG("tag"),
}

enum class LabelFixed {
    AUTOMATIC,
    MISSING,
}

data class LabelOption(
    val key: String,
    val fixed: LabelFixed?,
    val label: String,
    val count: Int,
    val gone: Boolean = false,
)

data class LabelOptions(
    val who: List<LabelOption> = emptyList(),
    val category: List<LabelOption> = emptyList(),
    val tag: List<LabelOption> = emptyList(),
) {
    fun of(kind: LabelKind): List<LabelOption> =
        when (kind) {
            LabelKind.WHO -> who
            LabelKind.CATEGORY -> category
            LabelKind.TAG -> tag
        }

    val any: Boolean get() = who.isNotEmpty() || category.isNotEmpty() || tag.isNotEmpty()
}

data class LabelPick(
    val who: String = "",
    val category: String = "",
    val tag: String = "",
) {
    val count: Int get() = listOf(who, category, tag).count { it.isNotEmpty() }

    fun of(kind: LabelKind): String =
        when (kind) {
            LabelKind.WHO -> who
            LabelKind.CATEGORY -> category
            LabelKind.TAG -> tag
        }

    fun with(
        kind: LabelKind,
        key: String,
    ): LabelPick =
        when (kind) {
            LabelKind.WHO -> copy(who = key)
            LabelKind.CATEGORY -> copy(category = key)
            LabelKind.TAG -> copy(tag = key)
        }
}

internal object DownloadGroups {
    const val AUTOMATIC = "auto"
    const val NONE = "-"
    private const val GONE_MARK = '\u2063'
    private val RANK = mapOf("failed" to 3, "stalled" to 2, "paused" to 1)

    private fun rank(r: DownloadRow): Int = RANK[r.phase] ?: RANK[r.state] ?: 0

    private fun groupKey(r: DownloadRow): String =
        if (r.group.isNotEmpty() && r.protocol == "torrent" && r.downloaderId > 0) "${r.downloaderId}|${r.group}" else ""

    fun lead(members: List<DownloadRow>): DownloadRow =
        members.firstOrNull { !it.outside && !it.clientItem }
            ?: members.firstOrNull { it.titleId > 0 || it.linked }
            ?: members.minByOrNull { it.startedAt }
            ?: members.first()

    fun group(rows: List<DownloadRow>): List<DownloadRow> {
        if (rows.none { groupKey(it).isNotEmpty() }) return rows
        val by = LinkedHashMap<String, MutableList<DownloadRow>>()
        for (r in rows) {
            val k = groupKey(r)
            if (k.isNotEmpty()) by.getOrPut(k) { mutableListOf() }.add(r)
        }
        val out = ArrayList<DownloadRow>(rows.size)
        val done = HashSet<String>()
        for (r in rows) {
            val k = groupKey(r)
            val members = if (k.isEmpty()) null else by[k]
            if (members == null || members.size < 2) {
                out += r
            } else if (done.add(k)) {
                out += joined(members)
            }
        }
        return out
    }

    private fun joined(members: List<DownloadRow>): DownloadRow {
        val lead = lead(members)
        val worst = members.fold(lead) { w, m -> if (rank(m) > rank(w)) m else w }
        val uploaded = members.sumOf { (it.ratio ?: 0.0) * (if (it.size > 0) it.size else lead.size) }
        val known = members.any { it.ratio != null }
        return lead.copy(
            phase = worst.phase,
            state = worst.state,
            label = worst.label,
            text = worst.text,
            clientHint = worst.clientHint,
            seeds = members.sumOf { it.seeds },
            peers = members.sumOf { it.peers },
            upSpeed = members.sumOf { it.upSpeed },
            ratio = if (known && lead.size > 0) uploaded / lead.size else lead.ratio,
            members = members,
        )
    }

    fun expand(rows: List<DownloadRow>): List<DownloadRow> = rows.flatMap { it.members.ifEmpty { listOf(it) } }

    fun membersByLead(rows: List<DownloadRow>): Map<String, List<DownloadRow>> =
        group(rows).filter { it.members.isNotEmpty() }.associate { DownloadRules.keyOf(it) to it.members }

    fun trackerLine(r: DownloadRow): String {
        val first =
            r.tracker.ifEmpty {
                r.members
                    .firstOrNull { it.tracker.isNotEmpty() }
                    ?.tracker
                    .orEmpty()
            }
        val more = r.members.size - 1
        return if (more > 0 && first.isNotEmpty()) "$first +$more" else first
    }

    fun copies(r: DownloadRow): List<DownloadCopy> =
        r.members.map {
            DownloadCopy(DownloadRules.keyOf(it), it.name, it.tracker, it.downloader, DownloadRules.statusWord(it))
        }

    private fun keys(
        r: DownloadRow,
        kind: LabelKind,
    ): List<String> =
        when (kind) {
            LabelKind.WHO -> listOfNotNull(AUTOMATIC.takeIf { r.automatic }, "=${r.requestedBy}".takeIf { r.requestedBy.isNotEmpty() })
            LabelKind.CATEGORY -> listOf(if (r.category.isNotEmpty()) "=${r.category}" else NONE)
            LabelKind.TAG -> if (r.tags.isEmpty()) listOf(NONE) else r.tags.map { "=$it" }
        }

    fun person(name: String): Pair<String, Boolean> {
        val mark = name.indexOf(GONE_MARK)
        return if (mark >= 0) name.substring(0, mark).trim() to true else name to false
    }

    fun options(
        rows: List<DownloadRow>,
        kind: LabelKind,
    ): List<LabelOption> {
        val seen = LinkedHashMap<String, Int>()
        for (r in rows) for (k in keys(r, kind)) seen[k] = (seen[k] ?: 0) + 1
        if (seen.keys.none { it.startsWith("=") }) return emptyList()
        return seen
            .map { (key, count) ->
                val fixed =
                    when (key) {
                        AUTOMATIC -> LabelFixed.AUTOMATIC
                        NONE -> LabelFixed.MISSING
                        else -> null
                    }
                val (name, gone) =
                    if (fixed == null &&
                        kind == LabelKind.WHO
                    ) {
                        person(key.removePrefix("="))
                    } else {
                        key.removePrefix("=") to false
                    }
                LabelOption(key, fixed, if (fixed == null) name else "", count, gone)
            }.sortedWith(compareBy<LabelOption> { it.fixed == null }.thenBy { it.label.lowercase() })
    }

    fun allOptions(rows: List<DownloadRow>): LabelOptions =
        LabelOptions(options(rows, LabelKind.WHO), options(rows, LabelKind.CATEGORY), options(rows, LabelKind.TAG))

    fun live(
        pick: LabelPick,
        options: LabelOptions,
    ): LabelPick =
        LabelPick(
            if (options.who.any { it.key == pick.who }) pick.who else "",
            if (options.category.any { it.key == pick.category }) pick.category else "",
            if (options.tag.any { it.key == pick.tag }) pick.tag else "",
        )

    fun byLabels(
        r: DownloadRow,
        pick: LabelPick,
    ): Boolean = LabelKind.entries.all { kind -> pick.of(kind).isEmpty() || pick.of(kind) in keys(r, kind) }
}
