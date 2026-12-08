package ch.orellbuehler.acolyte.tls

internal object IpText {
    private const val V4_BYTES = 4
    private const val V6_BYTES = 16
    private const val V6_GROUPS = 8
    private const val V4_MAPPED_PREFIX = 10

    fun parse(host: String): ByteArray? {
        val text = host.trim('[', ']')
        return if (text.contains(':')) parseV6(text) else parseV4(text)
    }

    fun parseV4(text: String): ByteArray? {
        val parts = text.split('.')
        if (parts.size != V4_BYTES) return null
        val bytes = ByteArray(V4_BYTES)
        for ((i, part) in parts.withIndex()) {
            val value = part.takeIf { it.isNotEmpty() && it.length <= 3 && it.all { c -> c in '0'..'9' } }?.toInt() ?: return null
            if (value > 255) return null
            bytes[i] = value.toByte()
        }
        return bytes
    }

    fun parseV6(raw: String): ByteArray? {
        val text = raw.trim('[', ']').substringBefore('%')
        if (!text.contains(':')) return null
        val halves = text.split("::")
        if (halves.size > 2) return null
        val head = groups(halves[0], last = halves.size == 1) ?: return null
        val tail = if (halves.size == 2) (groups(halves[1], last = true) ?: return null) else emptyList()
        val missing = V6_GROUPS - head.size - tail.size
        if (halves.size == 1 && missing != 0) return null
        if (halves.size == 2 && missing < 1) return null
        val all = head + List(if (halves.size == 2) missing else 0) { 0 } + tail
        if (all.size != V6_GROUPS) return null
        val bytes = ByteArray(V6_BYTES)
        for ((i, group) in all.withIndex()) {
            bytes[i * 2] = (group shr 8).toByte()
            bytes[i * 2 + 1] = group.toByte()
        }
        return bytes
    }

    fun format(bytes: ByteArray): String {
        if (bytes.size == V4_BYTES) return dotted(bytes, 0)
        if (bytes.size != V6_BYTES) return bytes.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
        val mapped =
            (0 until V4_MAPPED_PREFIX).all { bytes[it].toInt() == 0 } &&
                bytes[V4_MAPPED_PREFIX].toInt() == -1 &&
                bytes[V4_MAPPED_PREFIX + 1].toInt() == -1
        if (mapped) return dotted(bytes, V6_BYTES - V4_BYTES)
        val groups = IntArray(V6_GROUPS) { ((bytes[it * 2].toInt() and 0xff) shl 8) or (bytes[it * 2 + 1].toInt() and 0xff) }
        var bestStart = -1
        var bestLength = 0
        var i = 0
        while (i < V6_GROUPS) {
            if (groups[i] != 0) {
                i++
                continue
            }
            val start = i
            while (i < V6_GROUPS && groups[i] == 0) i++
            if (i - start > bestLength) {
                bestStart = start
                bestLength = i - start
            }
        }
        if (bestLength < 2) return groups.joinToString(":") { it.toString(16) }
        val before = groups.take(bestStart).joinToString(":") { it.toString(16) }
        val after = groups.drop(bestStart + bestLength).joinToString(":") { it.toString(16) }
        return "$before::$after"
    }

    private fun dotted(
        bytes: ByteArray,
        from: Int,
    ): String = (from until from + V4_BYTES).joinToString(".") { (bytes[it].toInt() and 0xff).toString() }

    private fun groups(
        part: String,
        last: Boolean,
    ): List<Int>? {
        if (part.isEmpty()) return emptyList()
        val tokens = part.split(':')
        val out = mutableListOf<Int>()
        for ((i, token) in tokens.withIndex()) {
            if (token.contains('.')) {
                if (!last || i != tokens.lastIndex) return null
                val v4 = parseV4(token) ?: return null
                out += ((v4[0].toInt() and 0xff) shl 8) or (v4[1].toInt() and 0xff)
                out += ((v4[2].toInt() and 0xff) shl 8) or (v4[3].toInt() and 0xff)
            } else {
                if (token.isEmpty() || token.length > 4 || !token.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
                out += token.toInt(16)
            }
        }
        return out
    }
}
