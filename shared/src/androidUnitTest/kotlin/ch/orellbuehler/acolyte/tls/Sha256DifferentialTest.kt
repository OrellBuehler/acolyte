package ch.orellbuehler.acolyte.tls

import java.security.MessageDigest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class Sha256DifferentialTest {
    @Test
    fun everyLengthAroundTheBlockBoundariesMatchesThePlatformDigest() {
        val random = Random(7)
        for (length in 0..300) {
            val input = random.nextBytes(length)
            assertContentEquals(MessageDigest.getInstance("SHA-256").digest(input), Sha256.digest(input), "length $length")
        }
    }

    @Test
    fun aLargeInputMatchesThePlatformDigest() {
        val input = Random(11).nextBytes(100_003)
        assertContentEquals(MessageDigest.getInstance("SHA-256").digest(input), Sha256.digest(input))
    }

    @Test
    fun theFingerprintIsTheDigestInUpperCaseHexWithColons() {
        val input = Random(13).nextBytes(77)
        val expected =
            MessageDigest
                .getInstance("SHA-256")
                .digest(input)
                .joinToString(":") { (it.toInt() and 0xff).toString(16).padStart(2, '0').uppercase() }
        assertEquals(expected, Sha256.fingerprint(input))
    }
}
