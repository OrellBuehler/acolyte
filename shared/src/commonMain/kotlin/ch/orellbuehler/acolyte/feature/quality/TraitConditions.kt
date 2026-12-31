package ch.orellbuehler.acolyte.feature.quality

import ch.orellbuehler.acolyte.api.model.OwnTraitSpec

data class SettingsTraitCondition(
    val kind: String = "name",
    val value: String = "",
    val lo: String = "",
    val hi: String = "",
    val negate: Boolean = false,
    val required: Boolean = false,
) {
    val ranged: Boolean get() = kind == "size" || kind == "year"

    val choices: List<String>
        get() {
            val known = SettingsTraitConditions.choices(kind)
            return if (known.isEmpty() || value in known) known else known + value
        }
}

object SettingsTraitConditions {
    const val MAX = 20

    val kinds: List<String> =
        listOf("name", "group", "language", "source", "resolution", "size", "release_type", "edition", "year", "indexer_flag")

    val sources: List<String> =
        listOf("cam", "telesync", "telecine", "workprint", "dvd", "tv", "web_dl", "web_rip", "bluray", "remux", "disc_image")

    val resolutions: List<String> = listOf("2160", "1080", "720", "576", "540", "480", "360")

    val releaseTypes: List<String> = listOf("single", "multi", "season_pack")

    val indexerFlags: List<String> =
        listOf(
            "freeleech",
            "freeleech_75",
            "halfleech",
            "freeleech_25",
            "double_upload",
            "internal",
            "scene",
            "nuked",
            "subtitles",
            "golden",
            "approved",
        )

    val languages: List<String> = listOf("original", "es-es", "es-419") + SettingsPickRuleChoices.languages

    fun choices(kind: String): List<String> =
        when (kind) {
            "language" -> languages
            "source" -> sources
            "resolution" -> resolutions
            "release_type" -> releaseTypes
            "indexer_flag" -> indexerFlags
            else -> emptyList()
        }

    fun blank(kind: String): SettingsTraitCondition =
        SettingsTraitCondition(
            kind,
            when (kind) {
                "language" -> "original"
                "source" -> "web_dl"
                "resolution" -> "1080"
                "release_type" -> "season_pack"
                "indexer_flag" -> "freeleech"
                else -> ""
            },
        )

    internal fun of(spec: OwnTraitSpec): SettingsTraitCondition {
        val row =
            SettingsTraitCondition(
                kind = if (spec.kind == "modifier") "source" else spec.kind,
                value = spec.value,
                negate = spec.negate,
                required = spec.required,
            )
        if (!row.ranged) return row
        return row.copy(value = "", lo = end(spec.value.substringBefore('-')), hi = end(spec.value.substringAfter('-', "")))
    }

    internal fun toSpec(row: SettingsTraitCondition): OwnTraitSpec =
        OwnTraitSpec(
            kind = row.kind,
            value =
                when (row.kind) {
                    "size" -> sizeTerm(row.lo, row.hi)
                    "year" -> "${row.lo.trim()}-${row.hi.trim()}"
                    else -> row.value.trim()
                },
            negate = row.negate,
            required = row.required,
        )

    internal fun problem(rows: List<SettingsTraitCondition>): Pair<Int, String>? {
        if (rows.isEmpty() || rows.size > MAX) return -1 to "conditions"
        rows.forEachIndexed { index, row ->
            val code =
                when (row.kind) {
                    "size" -> if (sizeRangeWrong(row.lo, row.hi)) "size_range" else null
                    "year" -> if (yearsWrong(row.lo, row.hi)) "spec_years" else null
                    else -> if (row.value.isBlank()) "spec_value" else null
                }
            if (code != null) return index to code
        }
        return null
    }

    private fun yearsWrong(
        lo: String,
        hi: String,
    ): Boolean {
        val from = lo.trim().toIntOrNull() ?: return true
        val to = hi.trim().toIntOrNull() ?: return true
        return from <= 0 || to < from || to > 9999
    }

    private fun end(text: String): String = text.trim().takeIf { it != "0" }.orEmpty()
}

internal fun sizeRangeWrong(
    over: String,
    upTo: String,
): Boolean {
    val lo = if (over.isBlank()) 0.0 else gbOf(over)
    val hi = if (upTo.isBlank()) 0.0 else gbOf(upTo)
    return lo == null || hi == null || lo < 0 || hi < 0 || (lo == 0.0 && hi == 0.0) || (hi > 0 && hi <= lo)
}
