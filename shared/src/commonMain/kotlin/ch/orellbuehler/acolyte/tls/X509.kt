package ch.orellbuehler.acolyte.tls

internal class X509Summary(
    val subject: String,
    val issuer: String,
    val notBeforeMillis: Long,
    val notAfterMillis: Long,
    val dnsNames: List<String>,
    val ipAddresses: List<ByteArray>,
    val selfSigned: Boolean,
) {
    val names: List<String> get() = dnsNames + ipAddresses.map { X509.ipText(it) }
}

internal object X509 {
    fun parse(der: ByteArray): X509Summary? =
        try {
            read(der)
        } catch (e: IllegalArgumentException) {
            null
        } catch (e: IndexOutOfBoundsException) {
            null
        } catch (e: NoSuchElementException) {
            null
        }

    fun matchesHost(
        host: String,
        summary: X509Summary,
    ): Boolean {
        val ip = parseIp(host)
        if (ip != null) return summary.ipAddresses.any { it.contentEquals(ip) }
        val name = host.lowercase().trimEnd('.')
        return summary.dnsNames.any { dnsMatches(it.lowercase().trimEnd('.'), name) }
    }

    fun ipText(bytes: ByteArray): String =
        if (bytes.size == IPV4) {
            bytes.joinToString(".") { (it.toInt() and 0xff).toString() }
        } else {
            (0 until bytes.size / 2).joinToString(":") { i ->
                (((bytes[i * 2].toInt() and 0xff) shl 8) or (bytes[i * 2 + 1].toInt() and 0xff)).toString(16)
            }
        }

    private fun dnsMatches(
        pattern: String,
        host: String,
    ): Boolean {
        if (!pattern.contains('*')) return pattern == host
        if (!pattern.startsWith("*.")) return false
        val rest = pattern.substring(2)
        if (rest.isEmpty() || !rest.contains('.') || rest.contains('*')) return false
        val dot = host.indexOf('.')
        return dot > 0 && host.substring(dot + 1) == rest
    }

    private fun parseIp(host: String): ByteArray? {
        val text = host.trim('[', ']')
        if (text.contains(':')) return parseIpv6(text)
        val parts = text.split('.')
        if (parts.size != IPV4) return null
        val bytes = ByteArray(IPV4)
        for ((i, part) in parts.withIndex()) {
            val value = part.takeIf { it.isNotEmpty() && it.length <= 3 && it.all { c -> c in '0'..'9' } }?.toInt() ?: return null
            if (value > 255) return null
            bytes[i] = value.toByte()
        }
        return bytes
    }

    private fun parseIpv6(text: String): ByteArray? {
        val halves = text.split("::")
        if (halves.size > 2) return null

        fun groups(part: String): List<Int>? {
            if (part.isEmpty()) return emptyList()
            return part.split(':').map { group ->
                if (group.isEmpty() || group.length > 4) return null
                group.toIntOrNull(16) ?: return null
            }
        }
        val head = groups(halves[0]) ?: return null
        val tail = if (halves.size == 2) (groups(halves[1]) ?: return null) else emptyList()
        val missing = IPV6_GROUPS - head.size - tail.size
        if (halves.size == 1 && missing != 0) return null
        if (halves.size == 2 && missing < 1) return null
        val all = head + List(if (halves.size == 2) missing else 0) { 0 } + tail
        if (all.size != IPV6_GROUPS) return null
        val bytes = ByteArray(IPV6_GROUPS * 2)
        for ((i, group) in all.withIndex()) {
            bytes[i * 2] = (group shr 8).toByte()
            bytes[i * 2 + 1] = group.toByte()
        }
        return bytes
    }

    private class Tlv(
        val tag: Int,
        val start: Int,
        val end: Int,
    )

    private fun tlv(
        der: ByteArray,
        at: Int,
        limit: Int,
    ): Tlv {
        require(at + 2 <= limit) { "truncated" }
        val tag = der[at].toInt() and 0xff
        require(tag and 0x1f != 0x1f) { "long tags are not used in certificates" }
        var pos = at + 1
        var length = der[pos++].toInt() and 0xff
        if (length and 0x80 != 0) {
            val count = length and 0x7f
            require(count in 1..4 && pos + count <= limit) { "bad length" }
            length = 0
            repeat(count) { length = (length shl 8) or (der[pos++].toInt() and 0xff) }
        }
        require(length >= 0 && pos + length <= limit) { "length past end" }
        return Tlv(tag, pos, pos + length)
    }

    private fun children(
        der: ByteArray,
        parent: Tlv,
    ): List<Tlv> {
        val out = mutableListOf<Tlv>()
        var at = parent.start
        while (at < parent.end) {
            val child = tlv(der, at, parent.end)
            out += child
            at = child.end
        }
        return out
    }

    private fun read(der: ByteArray): X509Summary {
        val certificate = tlv(der, 0, der.size)
        require(certificate.tag == SEQUENCE) { "not a certificate" }
        val tbs = tlv(der, certificate.start, certificate.end)
        require(tbs.tag == SEQUENCE) { "no tbsCertificate" }
        val fields = children(der, tbs).toMutableList()
        if (fields.firstOrNull()?.tag == CONTEXT_0) fields.removeAt(0)
        require(fields.size >= TBS_FIXED_FIELDS) { "short tbsCertificate" }
        val issuer = fields[2]
        val validity = children(der, fields[3])
        require(validity.size == 2) { "bad validity" }
        val subject = fields[4]
        var dns = emptyList<String>()
        var ips = emptyList<ByteArray>()
        for (field in fields.drop(TBS_FIXED_FIELDS)) {
            if (field.tag != CONTEXT_3) continue
            val extensions = children(der, tlv(der, field.start, field.end))
            for (extension in extensions) {
                val parts = children(der, extension)
                if (parts.isEmpty() || oid(der, parts[0]) != OID_SAN) continue
                val value = parts.last()
                require(value.tag == OCTET_STRING) { "bad extension" }
                val names = children(der, tlv(der, value.start, value.end))
                dns = names.filter { it.tag == SAN_DNS }.map { der.decodeToString(it.start, it.end) }
                ips = names.filter { it.tag == SAN_IP }.map { der.copyOfRange(it.start, it.end) }
            }
        }
        return X509Summary(
            subject = name(der, subject),
            issuer = name(der, issuer),
            notBeforeMillis = time(der, validity[0]),
            notAfterMillis = time(der, validity[1]),
            dnsNames = dns,
            ipAddresses = ips,
            selfSigned =
                der.copyOfRange(subject.start, subject.end).contentEquals(der.copyOfRange(issuer.start, issuer.end)),
        )
    }

    private fun name(
        der: ByteArray,
        name: Tlv,
    ): String {
        val parts = mutableListOf<String>()
        for (rdn in children(der, name)) {
            for (attribute in children(der, rdn)) {
                val pair = children(der, attribute)
                if (pair.size < 2) continue
                val key = oid(der, pair[0])
                parts += "${OID_NAMES[key] ?: key}=${text(der, pair[1])}"
            }
        }
        return parts.joinToString(", ")
    }

    private fun oid(
        der: ByteArray,
        value: Tlv,
    ): String {
        if (value.tag != OBJECT_IDENTIFIER || value.end <= value.start) return ""
        val first = der[value.start].toInt() and 0xff
        val out = StringBuilder().append(first / 40).append('.').append(first % 40)
        var arc = 0L
        for (i in value.start + 1 until value.end) {
            val byte = der[i].toInt() and 0xff
            arc = (arc shl 7) or (byte and 0x7f).toLong()
            if (byte and 0x80 == 0) {
                out.append('.').append(arc)
                arc = 0
            }
        }
        return out.toString()
    }

    private fun text(
        der: ByteArray,
        value: Tlv,
    ): String =
        if (value.tag == BMP_STRING) {
            buildString {
                var i = value.start
                while (i + 1 < value.end) {
                    append((((der[i].toInt() and 0xff) shl 8) or (der[i + 1].toInt() and 0xff)).toChar())
                    i += 2
                }
            }
        } else {
            der.decodeToString(value.start, value.end)
        }

    private fun time(
        der: ByteArray,
        value: Tlv,
    ): Long {
        val text = der.decodeToString(value.start, value.end)
        require(text.endsWith("Z")) { "time is not UTC" }
        val digits = text.dropLast(1)
        require(digits.all { it in '0'..'9' }) { "bad time" }
        val (year, rest) =
            when (value.tag) {
                UTC_TIME -> {
                    require(digits.length == 10 || digits.length == 12) { "bad UTCTime" }
                    val yy = digits.substring(0, 2).toInt()
                    (if (yy >= 50) 1900 + yy else 2000 + yy) to digits.substring(2)
                }
                GENERALIZED_TIME -> {
                    require(digits.length == 12 || digits.length == 14) { "bad GeneralizedTime" }
                    digits.substring(0, 4).toInt() to digits.substring(4)
                }
                else -> throw IllegalArgumentException("not a time")
            }
        val month = rest.substring(0, 2).toInt()
        val day = rest.substring(2, 4).toInt()
        val hour = rest.substring(4, 6).toInt()
        val minute = rest.substring(6, 8).toInt()
        val second = if (rest.length >= 10) rest.substring(8, 10).toInt() else 0
        require(month in 1..12 && day in 1..31 && hour < 24 && minute < 60 && second < 61) { "time out of range" }
        return (daysFromCivil(year, month, day) * SECONDS_PER_DAY + hour * 3600 + minute * 60 + second) * 1000
    }

    private fun daysFromCivil(
        year: Int,
        month: Int,
        day: Int,
    ): Long {
        val y = if (month <= 2) year - 1 else year
        val era = (if (y >= 0) y else y - 399) / 400
        val yearOfEra = y - era * 400
        val dayOfYear = (153 * (month + (if (month > 2) -3 else 9)) + 2) / 5 + day - 1
        val dayOfEra = yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear
        return era.toLong() * 146_097 + dayOfEra - 719_468
    }

    private const val SEQUENCE = 0x30
    private const val OCTET_STRING = 0x04
    private const val OBJECT_IDENTIFIER = 0x06
    private const val BMP_STRING = 0x1e
    private const val UTC_TIME = 0x17
    private const val GENERALIZED_TIME = 0x18
    private const val CONTEXT_0 = 0xa0
    private const val CONTEXT_3 = 0xa3
    private const val SAN_DNS = 0x82
    private const val SAN_IP = 0x87
    private const val OID_SAN = "2.5.29.17"
    private const val TBS_FIXED_FIELDS = 6
    private const val SECONDS_PER_DAY = 86_400L
    private const val IPV4 = 4
    private const val IPV6_GROUPS = 8

    private val OID_NAMES =
        mapOf(
            "2.5.4.3" to "CN",
            "2.5.4.6" to "C",
            "2.5.4.7" to "L",
            "2.5.4.8" to "ST",
            "2.5.4.10" to "O",
            "2.5.4.11" to "OU",
            "2.5.4.5" to "serialNumber",
            "1.2.840.113549.1.9.1" to "emailAddress",
            "0.9.2342.19200300.100.1.25" to "DC",
        )
}
