package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.tls.Sha256
import kotlin.test.Test
import kotlin.test.assertEquals

class Sha256Test {
    private fun hex(text: String): String =
        Sha256.digest(text.encodeToByteArray()).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    @Test
    fun emptyInput() {
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", hex(""))
    }

    @Test
    fun shortInput() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", hex("abc"))
    }

    @Test
    fun inputThatNeedsASecondPaddingBlock() {
        assertEquals(
            "248d6a61d20638b8e5c026930c3e6039a33ce45964ff2167f6ecedd419db06c1",
            hex("abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq"),
        )
    }

    @Test
    fun inputAtTheBlockBoundaries() {
        assertEquals("9f4390f8d30c2dd92ec9f095b65e2b9ae9b0a925a5258e241c9f1e910f734318", hex("a".repeat(55)))
        assertEquals("b35439a4ac6f0948b6d6f9e3c6af0f5f590ce20f1bde7090ef7970686ec6738a", hex("a".repeat(56)))
        assertEquals("7d3e74a05d7db15bce4ad9ec0658ea98e3f06eeecf16b4c6fff2da457ddc2f34", hex("a".repeat(63)))
        assertEquals("ffe054fe7ae0cb6dc65c3af9b61d5209f439851db43d0ba5997337df154668eb", hex("a".repeat(64)))
        assertEquals("31eba51c313a5c08226adf18d4a359cfdfd8d2e816b13f4af952f7ea6584dcfb", hex("a".repeat(119)))
        assertEquals("2f3d335432c70b580af0e8e1b3674a7c020d683aa5f73aaaedfdc55af904c21c", hex("a".repeat(120)))
        assertEquals("6836cf13bac400e9105071cd6af47084dfacad4e5e302c94bfed24e013afb73e", hex("a".repeat(128)))
    }

    @Test
    fun millionBytes() {
        assertEquals("cdc76e5c9914fb9281a1c7e284d73e67f1809a48a497200e046d39ccc7112cd0", hex("a".repeat(1_000_000)))
    }

    @Test
    fun fingerprintIsUpperCaseHexWithColons() {
        assertEquals(
            "BA:78:16:BF:8F:01:CF:EA:41:41:40:DE:5D:AE:22:23:B0:03:61:A3:96:17:7A:9C:B4:10:FF:61:F2:00:15:AD",
            Sha256.fingerprint("abc".encodeToByteArray()),
        )
    }

    @Test
    fun fingerprintOfACertificateMatchesOpenSsl() {
        assertEquals(TestCertificates.SELF_SIGNED_SHA256, Sha256.fingerprint(TestCertificates.selfSigned))
        assertEquals(TestCertificates.CA_LEAF_SHA256, Sha256.fingerprint(TestCertificates.caLeaf))
    }
}
