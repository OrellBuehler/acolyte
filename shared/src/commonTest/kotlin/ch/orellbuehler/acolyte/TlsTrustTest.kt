package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.tls.CertificateInfo
import ch.orellbuehler.acolyte.tls.Sha256
import ch.orellbuehler.acolyte.tls.TlsTrust
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TlsTrustTest {
    private val now = (TestCertificates.SELF_SIGNED_NOT_BEFORE + TestCertificates.CA_LEAF_NOT_AFTER) / 2
    private val trust = TlsTrust { now }
    private val cert = TestCertificates.selfSigned
    private val other = TestCertificates.caLeaf

    private fun pinFor(
        host: String,
        port: Int = 443,
        sha256: String = TestCertificates.SELF_SIGNED_SHA256,
    ) = CertificateInfo(host, port, sha256)

    @Test
    fun anUnknownCertificateIsRefusedAndDescribed() {
        val mark = trust.mark()
        assertFalse(trust.evaluate("192.168.1.20", 443, cert, deviceTrusted = false))
        val info = assertNotNull(trust.rejectionSince(mark, "192.168.1.20", 443))
        assertEquals("192.168.1.20", info.host)
        assertEquals(443, info.port)
        assertEquals(TestCertificates.SELF_SIGNED_SHA256, info.sha256)
        assertEquals("CN=nas.local, O=Home Lab, C=CH", info.subject)
        assertEquals(info.subject, info.issuer)
        assertTrue(info.selfSigned)
        assertFalse(info.expired)
        assertFalse(info.notYetValid)
        assertFalse(info.nameMismatch)
        assertFalse(info.changed)
        assertFalse(info.deviceTrusted)
        assertEquals("", info.previousSha256)
        assertEquals(listOf("nas.local", "*.lab.example", "192.168.1.20"), info.names)
    }

    @Test
    fun aCertificateTheDeviceTrustsPassesWithoutAPinAndLeavesNoTrace() {
        val mark = trust.mark()
        assertTrue(trust.evaluate("media.example.org", 443, other, deviceTrusted = true))
        assertEquals(mark, trust.mark())
    }

    @Test
    fun theDescriptionFlagsNameExpiryAndValidityProblems() {
        val late = TlsTrust { TestCertificates.CA_LEAF_NOT_AFTER + 1 }
        val early = TlsTrust { TestCertificates.CA_LEAF_NOT_BEFORE - 1 }
        val lateMark = late.mark()
        val earlyMark = early.mark()
        late.evaluate("nas.example", 8443, other, deviceTrusted = false)
        early.evaluate("nas.example", 8443, other, deviceTrusted = false)
        val expired = assertNotNull(late.rejectionSince(lateMark, "nas.example", 8443))
        val notYet = assertNotNull(early.rejectionSince(earlyMark, "nas.example", 8443))
        assertTrue(expired.expired)
        assertFalse(expired.notYetValid)
        assertTrue(expired.nameMismatch)
        assertFalse(expired.selfSigned)
        assertEquals("nas.example:8443", expired.origin)
        assertTrue(notYet.notYetValid)
        assertFalse(notYet.expired)
    }

    @Test
    fun anUnparsableCertificateIsStillIdentifiedByItsFingerprint() {
        val mark = trust.mark()
        assertFalse(trust.evaluate("nas.local", 443, "not der".encodeToByteArray(), deviceTrusted = false))
        val info = assertNotNull(trust.rejectionSince(mark, "nas.local", 443))
        assertEquals("", info.subject)
        assertTrue(info.nameMismatch)
        assertEquals(Sha256.fingerprint("not der".encodeToByteArray()), info.sha256)
    }

    @Test
    fun aPinnedCertificateIsAcceptedEvenWhenTheDeviceDoesNotTrustItOrTheNameDiffers() {
        trust.setServerPin(pinFor("nas.example"))
        assertTrue(trust.evaluate("nas.example", 443, cert, deviceTrusted = false))
        assertTrue(trust.evaluate("NAS.example.", 443, cert, deviceTrusted = false))
    }

    @Test
    fun aPinnedHostRefusesAnyOtherCertificateAndReportsTheChange() {
        trust.setServerPin(pinFor("nas.example"))
        val mark = trust.mark()
        assertFalse(trust.evaluate("nas.example", 443, other, deviceTrusted = false))
        val info = assertNotNull(trust.rejectionSince(mark, "nas.example", 443))
        assertTrue(info.changed)
        assertEquals(TestCertificates.SELF_SIGNED_SHA256, info.previousSha256)
        assertEquals(TestCertificates.CA_LEAF_SHA256, info.sha256)
        assertFalse(info.deviceTrusted)
    }

    @Test
    fun aPinnedHostRefusesAChangedCertificateEvenWhenTheDeviceTrustsIt() {
        trust.setServerPin(pinFor("nas.example"))
        val mark = trust.mark()
        assertFalse(trust.evaluate("nas.example", 443, other, deviceTrusted = true))
        val info = assertNotNull(trust.rejectionSince(mark, "nas.example", 443))
        assertTrue(info.changed)
        assertTrue(info.deviceTrusted)
    }

    @Test
    fun aPinDoesNotReachOtherHostsOrPorts() {
        trust.setServerPin(pinFor("nas.example"))
        assertFalse(trust.evaluate("other.example", 443, cert, deviceTrusted = false))
        assertFalse(trust.evaluate("nas.example", 8443, cert, deviceTrusted = false))
        assertFalse(trust.evaluate("sub.nas.example", 443, cert, deviceTrusted = false))
        assertNull(trust.pinFor("other.example", 443))
        assertTrue(trust.evaluate("other.example", 443, other, deviceTrusted = true))
    }

    @Test
    fun anUnknownHostNameNeverAcceptsAnUntrustedCertificate() {
        trust.setServerPin(pinFor("nas.example"))
        assertFalse(trust.evaluate(null, 443, cert, deviceTrusted = false))
        assertFalse(trust.evaluate("", 443, cert, deviceTrusted = false))
        assertTrue(trust.evaluate(null, 443, cert, deviceTrusted = true))
    }

    @Test
    fun removingTheTrustAsksAgain() {
        trust.setServerPin(pinFor("nas.example"))
        assertTrue(trust.evaluate("nas.example", 443, cert, deviceTrusted = false))
        trust.setServerPin(null)
        assertFalse(trust.evaluate("nas.example", 443, cert, deviceTrusted = false))
    }

    @Test
    fun aPendingPinWorksUntilItIsDropped() {
        trust.setPendingPin(pinFor("nas.example"))
        assertTrue(trust.evaluate("nas.example", 443, cert, deviceTrusted = false))
        assertNull(trust.serverPin())
        trust.setPendingPin(null)
        assertFalse(trust.evaluate("nas.example", 443, cert, deviceTrusted = false))
    }

    @Test
    fun thePinKeepsOnlyWhatIdentifiesTheCertificate() {
        trust.setServerPin(pinFor("nas.example").copy(changed = true, expired = true, deviceTrusted = true, previousSha256 = "x"))
        val pin = assertNotNull(trust.serverPin())
        assertFalse(pin.changed)
        assertFalse(pin.expired)
        assertFalse(pin.deviceTrusted)
        assertEquals("", pin.previousSha256)
        assertEquals(TestCertificates.SELF_SIGNED_SHA256, pin.sha256)
    }

    @Test
    fun rejectionsAreMatchedToTheHostAndTheMoment() {
        assertFalse(trust.evaluate("one.example", 443, cert, deviceTrusted = false))
        val mark = trust.mark()
        assertNull(trust.rejectionSince(mark, "one.example", 443))
        assertFalse(trust.evaluate("two.example", 443, other, deviceTrusted = false))
        assertNull(trust.rejectionSince(mark, "one.example", 443))
        assertEquals(TestCertificates.CA_LEAF_SHA256, trust.rejectionSince(mark, "two.example", 443)?.sha256)
        assertNull(trust.rejectionSince(mark, "two.example", 8443))
        assertEquals(TestCertificates.SELF_SIGNED_SHA256, trust.rejectionSince(0, "one.example", 443)?.sha256)
    }

    @Test
    fun onlyTheLatestRejectionsAreKept() {
        repeat(20) { assertFalse(trust.evaluate("host$it.example", 443, cert, deviceTrusted = false)) }
        assertNull(trust.rejectionSince(0, "host0.example", 443))
        assertNotNull(trust.rejectionSince(0, "host19.example", 443))
    }

    @Test
    fun hostsAreNormalised() {
        assertEquals("nas.example", TlsTrust.normalizeHost(" NAS.Example. "))
        assertEquals("::1", TlsTrust.normalizeHost("[::1]"))
        assertEquals("media.example.com" to 443, TlsTrust.originOf("https://media.example.com/holyarrs"))
        assertEquals("192.168.1.20" to 8443, TlsTrust.originOf("https://192.168.1.20:8443"))
    }
}
