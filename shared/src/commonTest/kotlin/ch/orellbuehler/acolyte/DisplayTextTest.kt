package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.tls.DisplayText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DisplayTextTest {
    @Test
    fun plainTextPasses() {
        assertEquals("CN=nas.local, O=Home Lab, C=CH", DisplayText.clean("CN=nas.local, O=Home Lab, C=CH"))
    }

    @Test
    fun newlinesTabsAndRepeatedSpacesCollapseToOneSpace() {
        assertEquals("a b c d", DisplayText.clean("a\nb\t\tc   \r\n d"))
        assertEquals("a b", DisplayText.clean("  a  b  "))
        assertEquals("a b", DisplayText.clean("a  b"))
        assertEquals("a b", DisplayText.clean("a b"))
    }

    @Test
    fun controlAndDirectionCharactersAreDropped() {
        assertEquals("abc", DisplayText.clean("a\u0000b\u0007c"))
        assertEquals("abc", DisplayText.clean("a\u202Eb\u202Cc"))
        assertEquals("abc", DisplayText.clean("a\u2066b\u2069c"))
        assertEquals("abc", DisplayText.clean("a\u200Bb\u200Fc"))
        assertEquals("abc", DisplayText.clean("ab\uFEFFc"))
    }

    @Test
    fun longTextIsCutWithAnEllipsis() {
        val cleaned = DisplayText.clean("x".repeat(500))
        assertEquals(DisplayText.LIMIT, cleaned.length)
        assertTrue(cleaned.endsWith("…"))
        assertEquals("abc", DisplayText.clean("abc", 3))
        assertEquals("ab…", DisplayText.clean("abcd", 3))
    }

    @Test
    fun aCutNeverSplitsASurrogatePair() {
        val cleaned = DisplayText.clean("a".repeat(118) + "💩" + "tail")
        assertTrue(cleaned.length <= DisplayText.LIMIT)
        assertTrue(cleaned.none { it.isSurrogate() })
        assertTrue(cleaned.endsWith("…"))
    }

    @Test
    fun hostileTextIsReducedToSomethingReadable() {
        val cleaned = DisplayText.clean("\u202E" + "A".repeat(80) + "\n\n\n" + "B".repeat(80) + "\u0000")
        assertTrue(cleaned.length <= DisplayText.LIMIT)
        assertTrue(cleaned.none { it == '\n' || it == '\u202E' || it == '\u0000' })
        assertTrue(cleaned.startsWith("AAAA"))
    }

    @Test
    fun emptyAndBlankTextBecomeEmpty() {
        assertEquals("", DisplayText.clean(""))
        assertEquals("", DisplayText.clean(" \n\t "))
    }

    @Test
    fun invisibleCharactersOutsideTheBasicPlaneAreDropped() {
        assertEquals("abc", DisplayText.clean("a\uDB40\uDC41b\uDB40\uDC7Fc"))
        assertEquals("ab", DisplayText.clean("a\uD82F\uDCA0b"))
        assertEquals("ab", DisplayText.clean("a\uD834\uDD73b"))
        assertEquals("ab", DisplayText.clean("a\uDB80\uDC00b"))
    }

    @Test
    fun loneSurrogatesAreDroppedAndRealPairsKept() {
        assertEquals("ab", DisplayText.clean("a\uD800b\uDC00"))
        assertEquals("a\uD83D\uDCA9b", DisplayText.clean("a\uD83D\uDCA9b"))
        assertEquals("a b", DisplayText.clean("a\uD83D \uDCA9b"))
    }
}
