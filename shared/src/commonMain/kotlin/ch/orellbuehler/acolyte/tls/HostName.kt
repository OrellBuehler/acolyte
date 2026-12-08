package ch.orellbuehler.acolyte.tls

internal object HostName {
    private const val MAX_LENGTH = 253

    fun normalize(host: String): String {
        val text =
            host
                .trim()
                .trim('[', ']')
                .trimEnd('.')
                .lowercase()
        if (text.contains(':')) return IpText.parseV6(text)?.let { IpText.format(it) } ?: text
        if (text.length > MAX_LENGTH || text.all { it.code < ASCII_LIMIT }) return text
        return text.split('.').joinToString(".") { label ->
            if (label.all { it.code < ASCII_LIMIT }) label else "xn--" + Punycode.encode(label)
        }
    }

    private const val ASCII_LIMIT = 0x80
}

internal object Punycode {
    private const val BASE = 36
    private const val T_MIN = 1
    private const val T_MAX = 26
    private const val SKEW = 38
    private const val DAMP = 700
    private const val INITIAL_BIAS = 72
    private const val INITIAL_N = 128
    private const val BASIC_LIMIT = 128
    private const val SUPPLEMENTARY = 0x10000
    private const val LETTERS = 26

    fun encode(input: String): String {
        val points = codePoints(input)
        val out = StringBuilder()
        for (point in points) if (point < BASIC_LIMIT) out.append(point.toChar())
        val basic = out.length
        var handled = basic
        if (basic > 0) out.append('-')
        var n = INITIAL_N
        var delta = 0
        var bias = INITIAL_BIAS
        while (handled < points.size) {
            var next = Int.MAX_VALUE
            for (point in points) if (point >= n && point < next) next = point
            delta += (next - n) * (handled + 1)
            n = next
            for (point in points) {
                if (point < n) delta++
                if (point != n) continue
                var q = delta
                var k = BASE
                while (true) {
                    val t =
                        when {
                            k <= bias -> T_MIN
                            k >= bias + T_MAX -> T_MAX
                            else -> k - bias
                        }
                    if (q < t) break
                    out.append(digit(t + (q - t) % (BASE - t)))
                    q = (q - t) / (BASE - t)
                    k += BASE
                }
                out.append(digit(q))
                bias = adapt(delta, handled + 1, handled == basic)
                delta = 0
                handled++
            }
            delta++
            n++
        }
        return out.toString()
    }

    private fun adapt(
        initial: Int,
        points: Int,
        first: Boolean,
    ): Int {
        var delta = if (first) initial / DAMP else initial / 2
        delta += delta / points
        var k = 0
        while (delta > ((BASE - T_MIN) * T_MAX) / 2) {
            delta /= BASE - T_MIN
            k += BASE
        }
        return k + (BASE - T_MIN + 1) * delta / (delta + SKEW)
    }

    private fun digit(value: Int): Char = if (value < LETTERS) 'a' + value else '0' + (value - LETTERS)

    private fun codePoints(text: String): List<Int> {
        val out = mutableListOf<Int>()
        var i = 0
        while (i < text.length) {
            val high = text[i]
            if (high.isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate()) {
                out += SUPPLEMENTARY + ((high.code - 0xD800) shl 10) + (text[i + 1].code - 0xDC00)
                i += 2
            } else {
                out += high.code
                i++
            }
        }
        return out
    }
}
