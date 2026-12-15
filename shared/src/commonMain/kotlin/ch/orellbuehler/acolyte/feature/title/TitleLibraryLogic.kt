package ch.orellbuehler.acolyte.feature.title

import ch.orellbuehler.acolyte.api.model.HeldBetterCopy
import ch.orellbuehler.acolyte.api.model.OwnedFile
import ch.orellbuehler.acolyte.api.model.OwnedSeason
import ch.orellbuehler.acolyte.api.model.OwnedShow
import ch.orellbuehler.acolyte.api.model.OwnedShowFile
import ch.orellbuehler.acolyte.api.model.OwnedTitle
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

enum class KeepLook {
    ON,
    PART,
    OFF,
}

internal object TitleLibraryLogic {
    private val videoWords =
        mapOf(
            "hevc" to "HEVC",
            "h264" to "H.264",
            "av1" to "AV1",
            "vp9" to "VP9",
            "mpeg2" to "MPEG-2",
            "vc1" to "VC-1",
            "xvid" to "XviD",
        )
    private val audioWords =
        mapOf(
            "truehd" to "TrueHD",
            "eac3" to "E-AC-3",
            "ac3" to "AC-3",
            "dts" to "DTS",
            "aac" to "AAC",
            "flac" to "FLAC",
            "opus" to "Opus",
            "vorbis" to "Vorbis",
            "mp3" to "MP3",
            "mp2" to "MP2",
            "pcm" to "PCM",
        )

    fun seasonLook(season: OwnedSeason): KeepLook {
        if (!season.keepUpToDate) return KeepLook.OFF
        if (season.episodes == 0) return KeepLook.ON
        return when {
            season.kept >= season.episodes -> KeepLook.ON
            season.kept > 0 -> KeepLook.PART
            else -> KeepLook.OFF
        }
    }

    private fun showLook(owned: OwnedTitle): KeepLook {
        if (!owned.keepUpToDate) return KeepLook.OFF
        val seasons =
            owned.show
                ?.seasons
                .orEmpty()
                .filter { !it.dropped }
        if (seasons.filter { it.number > 0 }.all { seasonLook(it) == KeepLook.ON }) return KeepLook.ON
        return if (seasons.any { seasonLook(it) != KeepLook.OFF } || owned.show?.newSeasons == "all") KeepLook.PART else KeepLook.OFF
    }

    fun keepLook(owned: OwnedTitle): KeepLook =
        if (owned.show !=
            null
        ) {
            showLook(owned)
        } else if (owned.keepUpToDate) {
            KeepLook.ON
        } else {
            KeepLook.OFF
        }

    fun nextShowKeep(owned: OwnedTitle): Boolean = keepLook(owned) != KeepLook.ON

    fun seasonKeepSteps(
        show: OwnedShow,
        keep: Boolean,
    ): List<Pair<Int, Boolean>> =
        show.seasons
            .filter { !it.dropped && !(keep && it.number == 0) }
            .filter { seasonLook(it) != (if (keep) KeepLook.ON else KeepLook.OFF) || it.keepUpToDate != keep }
            .map { it.number to keep }

    fun ownName(
        typed: String,
        owned: OwnedTitle,
    ): String {
        val name = typed.trim()
        return if (name == owned.providerName.ifEmpty { owned.name }) "" else name
    }

    fun bitrateWords(bps: Double): String =
        if (bps >= 1e6) {
            val tenths = (bps / 1e5).toLong()
            if (bps < 1e7) "${tenths / 10}.${tenths % 10} Mbps" else "${(bps / 1e6).toLong()} Mbps"
        } else {
            "${(bps / 1000).toLong()} kbps"
        }

    fun runtimeWords(seconds: Long): String {
        val minutes = (seconds + 30) / 60
        val h = minutes / 60
        val m = minutes % 60
        return if (h > 0) "${h}h ${m}m" else "${m}m"
    }

    private fun words(value: Any?): String =
        when (value) {
            is JsonPrimitive -> value.contentOrNull.orEmpty()
            is List<*> -> value.joinToString(" ") { words(it) }
            else -> ""
        }.lowercase()

    fun fileDetails(
        info: JsonObject,
        hdrList: List<String>,
        audioQuality: String,
    ): List<String> {
        fun text(key: String) = words(info[key])
        val video = text("video_codec")
        val hdr = "${text("hdr")} ${hdrList.joinToString(" ").lowercase()}"
        val profile = (info["dv_profile"] as? JsonPrimitive)?.doubleOrNull?.toInt() ?: 0
        val range =
            listOf(
                if (Regex(
                        "\\bdv\\b|dovi|dolby ?vision",
                    ).containsMatchIn(hdr)
                ) {
                    "Dolby Vision${if (profile > 0) " P$profile" else ""}"
                } else {
                    ""
                },
                when {
                    Regex("hdr10plus|hdr10\\+").containsMatchIn(hdr) -> "HDR10+"
                    Regex("hdr10(?!plus|\\+)").containsMatchIn(hdr) -> "HDR10"
                    else -> ""
                },
                if (Regex("\\bhlg\\b").containsMatchIn(hdr)) "HLG" else "",
            )
        val codec = text("audio_codec")
        val extra = audioQuality.lowercase()
        val audio =
            listOf(
                if ("dts:x" in extra) "DTS:X" else audioWords[codec] ?: codec.uppercase(),
                if ("atmos" in extra) "Atmos" else "",
                text("audio_channels"),
            )
        val bitrate = (info["bitrate"] as? JsonPrimitive)?.doubleOrNull ?: 0.0
        val runtime = (info["runtime_seconds"] as? JsonPrimitive)?.doubleOrNull?.toLong() ?: 0L
        return listOf(
            videoWords[video] ?: video.uppercase(),
            if (bitrate > 0) bitrateWords(bitrate) else "",
            range.filter { it.isNotEmpty() }.joinToString(" + "),
            audio.filter { it.isNotEmpty() }.joinToString(" "),
            if (runtime > 0) runtimeWords(runtime) else "",
        ).filter { it.isNotEmpty() }
    }

    fun fileDetails(file: OwnedFile): List<String> = fileDetails(file.mediaInfo, file.quality.hdr, file.quality.audio)

    fun showBadges(files: List<OwnedShowFile>): List<String> {
        val out = mutableSetOf<String>()
        for (f in files) {
            val res = f.quality.resolution
            if (res >= 2160) {
                out += "4K"
            } else if (res >= 1080) {
                out += "HD"
            }
            val hdr =
                (
                    f.quality.hdr +
                        listOf(
                            words(f.mediaInfo["hdr"]),
                            words(f.mediaInfo["video_dynamic_range"]),
                        )
                ).joinToString(" ").lowercase()
            if (Regex("dolby ?vision|\\bdv\\b|dovi").containsMatchIn(hdr)) out += "Dolby Vision"
            if (Regex("hdr|hlg|pq").containsMatchIn(hdr.replace(Regex("dolby ?vision|dovi"), ""))) out += "HDR"
            val audio = listOf(f.quality.audio, words(f.mediaInfo["audio_codec"])).joinToString(" ").lowercase()
            if ("atmos" in audio) out += "Atmos"
        }
        val list = listOf("4K", "HD", "Dolby Vision", "HDR", "Atmos").filter { it in out }
        return if ("4K" in list) list - "HD" else list
    }

    fun heldCount(body: String): Int? =
        runCatching { (Json.parseToJsonElement(body) as? JsonObject)?.get("held") as? JsonPrimitive }
            .getOrNull()
            ?.doubleOrNull
            ?.toInt()

    fun heldTarget(copy: HeldBetterCopy): List<Long> = copy.slotIds.ifEmpty { listOfNotNull(copy.slotId.takeIf { it > 0 }) }
}
