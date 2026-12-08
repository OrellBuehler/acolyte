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

    @Test
    fun aServerTheDeviceValidatedIsRememberedPerOriginOnlyAfterTheNameWasChecked() {
        assertFalse(trust.isValidated("nas.example", 443))
        assertTrue(trust.evaluate("nas.example", 443, other, deviceTrusted = true, nameChecked = false))
        assertFalse(trust.isValidated("nas.example", 443))
        assertTrue(trust.evaluate("nas.example", 443, other, deviceTrusted = true))
        assertTrue(trust.isValidated("NAS.example.", 443))
        assertFalse(trust.isValidated("nas.example", 8443))
        assertFalse(trust.isValidated("other.example", 443))
    }

    @Test
    fun aRejectionOnAValidatedOriginIsMarkedPreviouslyValid() {
        trust.evaluate("nas.example", 443, other, deviceTrusted = true)
        val mark = trust.mark()
        assertFalse(trust.evaluate("nas.example", 443, cert, deviceTrusted = false))
        val info = assertNotNull(trust.rejectionSince(mark, "nas.example", 443))
        assertTrue(info.previouslyValid)
        assertFalse(info.canTrust)

        val fresh = trust.mark()
        assertFalse(trust.evaluate("new.example", 443, cert, deviceTrusted = false))
        val unknown = assertNotNull(trust.rejectionSince(fresh, "new.example", 443))
        assertFalse(unknown.previouslyValid)
        assertTrue(unknown.canTrust)
    }

    @Test
    fun aPinnedOriginIsNeverPreviouslyValid() {
        trust.evaluate("nas.example", 443, other, deviceTrusted = true)
        trust.setServerPin(pinFor("nas.example"))
        val mark = trust.mark()
        assertFalse(trust.evaluate("nas.example", 443, other, deviceTrusted = true))
        val info = assertNotNull(trust.rejectionSince(mark, "nas.example", 443))
        assertTrue(info.changed)
        assertFalse(info.previouslyValid)
        assertTrue(info.canTrust)
    }

    @Test
    fun forgettingAnOriginDropsItsPinAndItsValidation() {
        trust.evaluate("nas.example", 443, other, deviceTrusted = true)
        trust.setServerPin(pinFor("nas.example"))
        trust.setPendingPin(pinFor("nas.example", 8443))
        trust.forget("nas.example", 443)
        assertFalse(trust.isValidated("nas.example", 443))
        assertNull(trust.pinFor("nas.example", 443))
        assertNotNull(trust.pinFor("nas.example", 8443))
    }

    @Test
    fun theValidatedOriginsAreBounded() {
        repeat(40) { trust.evaluate("host$it.example", 443, other, deviceTrusted = true) }
        assertFalse(trust.isValidated("host0.example", 443))
        assertTrue(trust.isValidated("host39.example", 443))
    }

    @Test
    fun theStoredFlagIsApplied() {
        val origin = TlsTrust.originOf("https://nas.example/holyarrs")
        trust.rememberValidated(origin)
        assertTrue(trust.isValidatedUrl("https://nas.example/holyarrs"))
        trust.rememberValidated(null)
    }

    @Test
    fun theStoredServersFlagSurvivesAnyNumberOfOtherValidatedOrigins() {
        val origin = TlsTrust.originOf("https://nas.example/holyarrs")
        trust.setAnchor(origin)
        trust.rememberValidated(origin)
        repeat(100) { trust.evaluate("host$it.example", 443, other, deviceTrusted = true) }
        assertTrue(trust.isValidatedUrl("https://nas.example/holyarrs"))
        assertFalse(trust.isValidated("host0.example", 443))
        assertTrue(trust.isValidated("host99.example", 443))

        val mark = trust.mark()
        assertFalse(trust.evaluate("nas.example", 443, cert, deviceTrusted = false))
        assertTrue(assertNotNull(trust.rejectionSince(mark, "nas.example", 443)).previouslyValid)
    }

    @Test
    fun anOriginUsedAgainIsRefreshedSoOnlyTheOldestOnesAreDropped() {
        trust.evaluate("first.example", 443, other, deviceTrusted = true)
        repeat(15) { trust.evaluate("host$it.example", 443, other, deviceTrusted = true) }
        trust.evaluate("first.example", 443, other, deviceTrusted = true)
        trust.evaluate("late.example", 443, other, deviceTrusted = true)
        assertTrue(trust.isValidated("first.example", 443))
        assertFalse(trust.isValidated("host0.example", 443))
        assertTrue(trust.isValidated("host1.example", 443))
        assertTrue(trust.isValidated("late.example", 443))
    }

    @Test
    fun goingFromOneServerToAnotherAndBackKeepsTheFirstOneWhileItIsRecent() {
        val first = TlsTrust.originOf("https://first.example")
        val second = TlsTrust.originOf("https://second.example")
        trust.setAnchor(first)
        trust.rememberValidated(first)
        trust.setAnchor(second)
        trust.rememberValidated(second)
        repeat(10) { trust.evaluate("host$it.example", 443, other, deviceTrusted = true) }
        assertTrue(trust.isValidated("first.example", 443))
        trust.setAnchor(first)
        trust.rememberValidated(first)
        repeat(40) { trust.evaluate("later$it.example", 443, other, deviceTrusted = true) }
        assertTrue(trust.isValidated("first.example", 443))
        assertFalse(trust.isValidated("second.example", 443))
    }

    @Test
    fun aRejectionIsDescribedAgainWhenItIsAskedFor() {
        val mark = trust.mark()
        assertFalse(trust.evaluate("nas.example", 443, cert, deviceTrusted = false))
        assertFalse(assertNotNull(trust.rejectionSince(mark, "nas.example", 443)).previouslyValid)

        trust.evaluate("nas.example", 443, other, deviceTrusted = true)
        val validated = assertNotNull(trust.rejectionSince(mark, "nas.example", 443))
        assertTrue(validated.previouslyValid)
        assertFalse(validated.canTrust)

        trust.forget("nas.example", 443)
        val forgotten = assertNotNull(trust.rejectionSince(mark, "nas.example", 443))
        assertFalse(forgotten.previouslyValid)
        assertTrue(forgotten.canTrust)
    }

    @Test
    fun aRejectionTurnsIntoAChangeWhenAPinWasSetMeanwhile() {
        val mark = trust.mark()
        assertFalse(trust.evaluate("nas.example", 443, cert, deviceTrusted = false))
        trust.setServerPin(pinFor("nas.example", sha256 = TestCertificates.CA_LEAF_SHA256))
        val info = assertNotNull(trust.rejectionSince(mark, "nas.example", 443))
        assertTrue(info.changed)
        assertEquals(TestCertificates.CA_LEAF_SHA256, info.previousSha256)
        assertFalse(info.previouslyValid)
    }

    @Test
    fun aRejectionOfACertificateTrustedMeanwhileIsNotOfferedAgain() {
        val mark = trust.mark()
        assertFalse(trust.evaluate("nas.example", 443, cert, deviceTrusted = false))
        trust.setServerPin(pinFor("nas.example"))
        assertNull(trust.rejectionSince(mark, "nas.example", 443))
    }

    @Test
    fun aReleasedAnchorIsEvictedLikeAnyOtherOrigin() {
        val origin = TlsTrust.originOf("https://nas.example")
        trust.setAnchor(origin)
        trust.rememberValidated(origin)
        trust.setAnchor(null)
        repeat(40) { trust.evaluate("host$it.example", 443, other, deviceTrusted = true) }
        assertFalse(trust.isValidated("nas.example", 443))
    }

    @Test
    fun theDescriptionOfAHostileCertificateCarriesOnlyCleanedText() {
        val mark = trust.mark()
        assertFalse(trust.evaluate("nas.local", 443, HostileCertificate.der(), deviceTrusted = false))
        val info = assertNotNull(trust.rejectionSince(mark, "nas.local", 443))
        assertTrue(info.subject.startsWith("CN=AAAA"), info.subject)
        assertTrue(info.names.isNotEmpty())
        assertTrue(info.subject.length <= 120)
        assertTrue(info.names.size <= 8)
        (info.names + info.subject + info.issuer).forEach { text ->
            assertTrue(text.length <= 120, text)
            assertTrue(text.none { it.isISOControl() || it == '\u202E' || it.isSurrogate() }, text)
        }
    }

    @Test
    fun theEpochMovesOnlyWhenWhatIsTrustedChanges() {
        val start = trust.epoch()
        trust.setServerPin(pinFor("nas.example"))
        val pinned = trust.epoch()
        assertTrue(pinned > start)
        trust.setPendingPin(pinFor("nas.example", 8443))
        val pending = trust.epoch()
        assertTrue(pending > pinned)
        trust.setPendingPin(pinFor("nas.example", 8443))
        assertEquals(pending, trust.epoch())
        trust.clearPin("nas.example", 443)
        assertTrue(trust.epoch() > pending)
    }

    @Test
    fun theSamePinForTheSameOriginIsFoundUnderEveryWritingOfTheHost() {
        trust.setServerPin(pinFor("bücher.example"))
        assertTrue(trust.evaluate("xn--bcher-kva.example", 443, cert, deviceTrusted = false))
        assertTrue(trust.evaluate("BÜCHER.example.", 443, cert, deviceTrusted = false))
        assertFalse(trust.evaluate("bucher.example", 443, cert, deviceTrusted = false))

        trust.setServerPin(pinFor("[2001:DB8:0:0:0:0:0:1]"))
        assertTrue(trust.evaluate("2001:db8::1", 443, cert, deviceTrusted = false))
        assertTrue(trust.evaluate("[2001:0db8::0001]", 443, cert, deviceTrusted = false))
        assertFalse(trust.evaluate("2001:db8::2", 443, cert, deviceTrusted = false))
    }

    @Test
    fun anOriginOfUnreadableTextNeverThrowsAndOthersAreNormalised() {
        listOf("https://[::1", "https://[zz]/x", "", "http://", "https://:80", "ht!tp://x", "https://a b", "https://[", "%%%").forEach {
            TlsTrust.originOf(it)
        }
        assertEquals("xn--bcher-kva.example" to 443, TlsTrust.originOf("https://bücher.example/holyarrs"))
        assertEquals("2001:db8::1" to 8443, TlsTrust.originOf("https://[2001:DB8::1]:8443"))
    }

    @Test
    fun theDescriptionCarriesOnlyCleanedText() {
        val mark = trust.mark()
        assertFalse(trust.evaluate("nas.local", 443, cert, deviceTrusted = false))
        val info = assertNotNull(trust.rejectionSince(mark, "nas.local", 443))
        assertTrue(info.subject.length <= 120)
        assertTrue(info.names.size <= 8)
        assertTrue(info.names.all { it.length <= 120 && it.none { c -> c.isISOControl() } })
    }
}
