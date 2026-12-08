package ch.orellbuehler.acolyte

internal object HostileCertificate {
    private const val TAG_CHARACTER = "\uDB40\uDC41"
    private const val BIDI_OVERRIDE = "\u202E"

    val subjectText = "$BIDI_OVERRIDE${"A".repeat(300)}\n$TAG_CHARACTER${"B".repeat(300)}\u0007\uD800"
    val names = (0 until 60).map { "host$it.$TAG_CHARACTER$BIDI_OVERRIDE${"x".repeat(200)}\u0000.example" }

    fun der(): ByteArray {
        val name = sequence(set(sequence(oid(0x55, 0x04, 0x03) + tlv(0x0c, subjectText.encodeToByteArray()))))
        val extensions =
            tlv(
                0xa3,
                sequence(
                    sequence(
                        oid(0x55, 0x1d, 0x11) +
                            tlv(0x04, sequence(names.fold(byteArrayOf()) { all, name -> all + tlv(0x82, name.encodeToByteArray()) })),
                    ),
                ),
            )
        val validity = sequence(tlv(0x17, "261206175819Z".encodeToByteArray()) + tlv(0x17, "361206175819Z".encodeToByteArray()))
        val algorithm = sequence(oid(0x2a, 0x86, 0x48, 0xce, 0x3d, 0x04, 0x03, 0x02))
        val key = sequence(algorithm + tlv(0x03, ByteArray(65) { 1 }))
        val tbs =
            sequence(
                tlv(0xa0, tlv(0x02, byteArrayOf(2))) + tlv(0x02, byteArrayOf(1)) + algorithm + name + validity + name + key + extensions,
            )
        return sequence(tbs + algorithm + tlv(0x03, ByteArray(9) { 1 }))
    }

    private fun sequence(content: ByteArray) = tlv(0x30, content)

    private fun set(content: ByteArray) = tlv(0x31, content)

    private fun oid(vararg bytes: Int) = tlv(0x06, ByteArray(bytes.size) { bytes[it].toByte() })

    private fun tlv(
        tag: Int,
        content: ByteArray,
    ): ByteArray {
        val length =
            when {
                content.size < 0x80 -> byteArrayOf(content.size.toByte())
                else -> byteArrayOf(0x82.toByte(), (content.size shr 8).toByte(), content.size.toByte())
            }
        return byteArrayOf(tag.toByte()) + length + content
    }
}
