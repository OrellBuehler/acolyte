package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.tls.X509
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class X509Test {
    private val selfSigned = assertNotNull(X509.parse(TestCertificates.selfSigned))
    private val caLeaf = assertNotNull(X509.parse(TestCertificates.caLeaf))

    @Test
    fun readsNamesDatesAndAlternativeNames() {
        assertEquals("CN=nas.local, O=Home Lab, C=CH", selfSigned.subject)
        assertEquals(selfSigned.subject, selfSigned.issuer)
        assertTrue(selfSigned.selfSigned)
        assertEquals(TestCertificates.SELF_SIGNED_NOT_BEFORE, selfSigned.notBeforeMillis)
        assertEquals(TestCertificates.SELF_SIGNED_NOT_AFTER, selfSigned.notAfterMillis)
        assertEquals(listOf("nas.local", "*.lab.example"), selfSigned.dnsNames)
        assertEquals(listOf("nas.local", "*.lab.example", "192.168.1.20"), selfSigned.names)
    }

    @Test
    fun readsAVersionOneCertificateIssuedByAnotherName() {
        assertEquals("CN=media.example.org, O=Example", caLeaf.subject)
        assertEquals("CN=Test CA, O=Acolyte Tests", caLeaf.issuer)
        assertFalse(caLeaf.selfSigned)
        assertEquals(TestCertificates.CA_LEAF_NOT_BEFORE, caLeaf.notBeforeMillis)
        assertEquals(TestCertificates.CA_LEAF_NOT_AFTER, caLeaf.notAfterMillis)
        assertEquals(emptyList(), caLeaf.names)
    }

    @Test
    fun matchesDnsNamesAndWildcards() {
        assertTrue(X509.matchesHost("nas.local", selfSigned))
        assertTrue(X509.matchesHost("NAS.local.", selfSigned))
        assertTrue(X509.matchesHost("tv.lab.example", selfSigned))
        assertFalse(X509.matchesHost("a.b.lab.example", selfSigned))
        assertFalse(X509.matchesHost("lab.example", selfSigned))
        assertFalse(X509.matchesHost("evil.example", selfSigned))
        assertFalse(X509.matchesHost("nas.local.evil.example", selfSigned))
    }

    @Test
    fun matchesIpAddressesOnlyAgainstIpNames() {
        assertTrue(X509.matchesHost("192.168.1.20", selfSigned))
        assertFalse(X509.matchesHost("192.168.1.21", selfSigned))
        assertFalse(X509.matchesHost("[::1]", selfSigned))
        assertFalse(X509.matchesHost("192.168.1.20", caLeaf))
    }

    @Test
    fun aCertificateWithoutAlternativeNamesMatchesNoHost() {
        assertFalse(X509.matchesHost("media.example.org", caLeaf))
    }

    @Test
    fun rejectsMalformedInput() {
        assertNull(X509.parse(ByteArray(0)))
        assertNull(X509.parse(byteArrayOf(0x30, 0x05, 0x01)))
        assertNull(X509.parse(TestCertificates.selfSigned.copyOf(120)))
        assertNull(X509.parse("not a certificate".encodeToByteArray()))
    }

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    @Test
    fun rejectsLengthsThatDoNotFit() {
        assertNull(X509.parse(bytes(0x30, 0x84, 0xff, 0xff, 0xff, 0xff)))
        assertNull(X509.parse(bytes(0x30, 0x84, 0x7f, 0xff, 0xff, 0xff, 0x30, 0x00)))
        assertNull(X509.parse(bytes(0x30, 0x84, 0x80, 0x00, 0x00, 0x00)))
        assertNull(X509.parse(bytes(0x30, 0x84, 0x00, 0x00, 0x00)))
        assertNull(X509.parse(bytes(0x30, 0x85, 0x01, 0x00, 0x00, 0x00, 0x00)))
        assertNull(X509.parse(bytes(0x30, 0x80, 0x00, 0x00)))
        assertNull(X509.parse(bytes(0x30, 0x81)))
        assertNull(X509.parse(bytes(0x30, 0x81, 0x05, 0x01)))
        assertNull(X509.parse(bytes(0x30, 0x02, 0x30, 0x7f)))
    }

    @Test
    fun rejectsTagsAndStructuresACertificateDoesNotUse() {
        assertNull(X509.parse(bytes(0x1f, 0x81, 0x01, 0x00)))
        assertNull(X509.parse(bytes(0x31, 0x00)))
        assertNull(X509.parse(bytes(0x30, 0x03, 0x31, 0x01, 0x00)))
        assertNull(X509.parse(bytes(0x30, 0x02, 0x30, 0x00)))
    }

    @Test
    fun aCertificateCutAtAnyLengthNeverThrows() {
        for (length in TestCertificates.selfSigned.indices) {
            assertNull(X509.parse(TestCertificates.selfSigned.copyOf(length)), "length $length")
        }
        for (length in TestCertificates.caLeaf.indices) {
            assertNull(X509.parse(TestCertificates.caLeaf.copyOf(length)), "length $length")
        }
    }

    @Test
    fun aCertificateWithAnyOneByteChangedNeverThrows() {
        for (source in listOf(TestCertificates.selfSigned, TestCertificates.caLeaf)) {
            for (at in source.indices) {
                for (value in listOf(0x00, 0x7f, 0x80, 0x81, 0x84, 0xff)) {
                    val mutated = source.copyOf()
                    mutated[at] = value.toByte()
                    X509.parse(mutated)
                }
            }
        }
    }
}
