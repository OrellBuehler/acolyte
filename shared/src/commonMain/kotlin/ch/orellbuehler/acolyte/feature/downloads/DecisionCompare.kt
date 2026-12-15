package ch.orellbuehler.acolyte.feature.downloads

import ch.orellbuehler.acolyte.api.model.Decision
import ch.orellbuehler.acolyte.api.model.DecisionCopy
import ch.orellbuehler.acolyte.api.model.ReleaseRead
import ch.orellbuehler.acolyte.feature.library.ReleaseText
import kotlin.math.round

enum class CompareSide {
    ON_DISK,
    DOWNLOADED,
}

data class CompareLine(
    val side: CompareSide,
    val facts: String,
    val name: String,
)

object DecisionCompare {
    fun lines(d: Decision): List<CompareLine> =
        listOfNotNull(
            d.copy?.let { CompareLine(CompareSide.ON_DISK, facts(it), it.name) },
            d.incoming?.let { CompareLine(CompareSide.DOWNLOADED, facts(it), it.name) },
        )

    fun facts(c: DecisionCopy): String {
        val read = c.read
        val tags =
            ReleaseText.tags(
                read?.let {
                    ReleaseRead(
                        it.resolution,
                        it.source,
                        it.codec,
                        it.hdr,
                        it.channels,
                        it.atmos,
                        it.languages,
                        it.proper,
                        it.format,
                        it.bitrate,
                        it.bitDepth,
                    )
                },
            )
        return (
            listOf(if (c.size > 0) bytes(c.size) else "") +
                tags +
                (read?.edition ?: emptyList()) +
                listOf(if (c.runtime > 0) "${c.runtime}m" else "", if (read != null && read.group.isNotEmpty()) "-${read.group}" else "")
        ).filter { it.isNotEmpty() }.joinToString(" · ")
    }

    internal fun bytes(n: Long): String {
        val units = listOf("B", "KB", "MB", "GB", "TB")
        var v = n.toDouble()
        var i = 0
        while (v >= 1024 && i < units.size - 1) {
            v /= 1024
            i++
        }
        val tenths = round(v * 10) / 10.0
        val text = if (i == 0 || v >= 10) round(v).toLong().toString() else tenths.toString()
        return "$text ${units[i]}"
    }
}
