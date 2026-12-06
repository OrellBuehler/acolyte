package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.tls.HostName
import ch.orellbuehler.acolyte.tls.IpText
import ch.orellbuehler.acolyte.tls.Punycode
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HostNameTest {
    @Test
    fun punycodeMatchesKnownLabels() {
        assertEquals("bcher-kva", Punycode.encode("bücher"))
        assertEquals("mnchen-3ya", Punycode.encode("münchen"))
        assertEquals("maana-pta", Punycode.encode("mañana"))
        assertEquals("80aswg", Punycode.encode("сайт"))
        assertEquals("80aafi6cg", Punycode.encode("правда"))
        assertEquals("fsqu00a", Punycode.encode("例子"))
        assertEquals("wgv71a119e", Punycode.encode("日本語"))
        assertEquals("a-b--3ra", Punycode.encode("a-b-ü"))
    }

    @Test
    fun punycodeHandlesLettersOutsideTheBasicPlane() {
        assertEquals("ls8h", Punycode.encode("💩"))
    }

    @Test
    fun namesBecomeLowerCaseAsciiWithoutDecoration() {
        assertEquals("nas.example", HostName.normalize(" NAS.Example. "))
        assertEquals("nas.example", HostName.normalize("nas.example"))
        assertEquals("192.168.1.20", HostName.normalize("192.168.1.20"))
    }

    @Test
    fun internationalNamesBecomeTheirAsciiForm() {
        assertEquals("xn--bcher-kva.example", HostName.normalize("bücher.example"))
        assertEquals("xn--bcher-kva.example", HostName.normalize("BÜCHER.Example."))
        assertEquals("xn--bcher-kva.example", HostName.normalize("xn--bcher-kva.example"))
        assertEquals("www.xn--fsqu00a.xn--80aswg", HostName.normalize("www.例子.сайт"))
        assertEquals("xn--ls8h.la", HostName.normalize("💩.la"))
    }

    @Test
    fun ipv6AddressesBecomeTheirCanonicalForm() {
        assertEquals("2001:db8::1", HostName.normalize("[2001:DB8:0:0:0:0:0:1]"))
        assertEquals("2001:db8::1", HostName.normalize("2001:db8::1"))
        assertEquals("::1", HostName.normalize("[0:0:0:0:0:0:0:1]"))
        assertEquals("::", HostName.normalize("0:0:0:0:0:0:0:0"))
        assertEquals("fe80::1", HostName.normalize("fe80::1%eth0"))
    }

    @Test
    fun anAddressThatIsNotValidIsKeptAsWritten() {
        assertEquals("1:2:3", HostName.normalize("1:2:3"))
        assertEquals("a:b::c::d", HostName.normalize("a:b::c::d"))
    }

    @Test
    fun anOverlongNameIsLeftAlone() {
        val long = "ü".repeat(300) + ".example"
        assertEquals(long, HostName.normalize(long))
    }

    @Test
    fun ipv6TextFollowsTheCompressionRules() {
        assertEquals("1:0:0:2::3", IpText.format(assertBytes("1:0:0:2:0:0:0:3")))
        assertEquals("1:0:2:0:3:0:4:0", IpText.format(assertBytes("1:0:2:0:3:0:4:0")))
        assertEquals("1::2:0:0:3:4", IpText.format(assertBytes("1:0:0:2:0:0:3:4")))
        assertEquals("::", IpText.format(assertBytes("::")))
        assertEquals("::1", IpText.format(assertBytes("::1")))
    }

    @Test
    fun anIpv4MappedAddressIsWrittenDotted() {
        assertEquals("192.0.2.1", IpText.format(assertBytes("::ffff:192.0.2.1")))
        assertEquals("192.0.2.1", IpText.format(assertBytes("0:0:0:0:0:ffff:c000:201")))
    }

    @Test
    fun ipTextRoundTripsAndRejectsGarbage() {
        assertContentEquals(byteArrayOf(10, 0, 0, 1), IpText.parse("10.0.0.1"))
        assertNull(IpText.parse("10.0.0"))
        assertNull(IpText.parse("10.0.0.256"))
        assertNull(IpText.parse("10.0.0.1.1"))
        assertNull(IpText.parse("nas.example"))
        assertNull(IpText.parse("1:2:3:4:5:6:7"))
        assertNull(IpText.parse("1:2:3:4:5:6:7:8:9"))
        assertNull(IpText.parse("12345::"))
        assertNull(IpText.parse("g::1"))
        assertNull(IpText.parse("::1.2.3"))
        assertNull(IpText.parse("1::2::3"))
        assertEquals("fe80::1", IpText.format(assertBytes("fe80::1%wlan0")))
    }

    private fun assertBytes(text: String): ByteArray = IpText.parseV6(text) ?: error("not an address: $text")
}
