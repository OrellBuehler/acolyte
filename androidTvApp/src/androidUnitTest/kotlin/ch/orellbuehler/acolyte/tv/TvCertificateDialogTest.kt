package ch.orellbuehler.acolyte.tv

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import ch.orellbuehler.acolyte.tls.CertificateInfo
import ch.orellbuehler.acolyte.tv.components.TvCertificateDialog
import ch.orellbuehler.acolyte.tv.theme.TvTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi")
class TvCertificateDialogTest {
    @get:Rule
    val compose = createComposeRule()

    private val fingerprint =
        "88:35:27:BD:7A:40:96:1B:08:89:D3:77:9B:69:4F:3F:EE:0C:11:B9:B3:E6:2D:5E:DA:2C:9B:03:84:0D:7E:A6"

    private val first =
        CertificateInfo(
            host = "192.168.1.20",
            port = 8443,
            sha256 = fingerprint,
            subject = "CN=nas.local, O=Home Lab, C=CH",
            issuer = "CN=nas.local, O=Home Lab, C=CH",
            notBeforeMillis = 1796579899000,
            notAfterMillis = 4950179899000,
            selfSigned = true,
            nameMismatch = true,
        )

    private val changed =
        first.copy(
            sha256 = "B7:E7:10:C8:30:B4:9A:8E:8F:F0:C4:35:80:A3:15:4F:F6:35:4F:6C:F8:A6:9B:C5:B6:83:2B:5C:68:A0:EA:5A",
            changed = true,
            previousSha256 = fingerprint,
            expired = true,
        )

    private fun show(
        info: CertificateInfo,
        onTrust: () -> Unit = {},
        onDecline: () -> Unit = {},
        onForget: () -> Unit = {},
    ) {
        compose.setContent { TvTheme { TvCertificateDialog(info, onTrust, onDecline, onForget) } }
        compose.waitForIdle()
    }

    private fun shoot(name: String) {
        val bitmap = compose.onNode(isDialog()).captureToImage().asAndroidBitmap()
        val file = File("build/tv-screens/$name.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.length() > 0)
    }

    @Test
    fun firstTrustShowsTheFingerprintAndStartsOnTheSafeButton() {
        show(first)
        compose.onNodeWithText("Trust this server's certificate?").assertIsDisplayed()
        compose.onNodeWithText("88:35:27:BD:7A:40:96:1B", substring = true).assertIsDisplayed()
        compose.onAllNodesWithText("CN=nas.local, O=Home Lab, C=CH", substring = true).assertCountEquals(2)
        compose.onNodeWithText("Cancel").assertIsFocused()
        compose.onNodeWithText("Trust this certificate").assertIsDisplayed()
        shoot("certificate-new")
    }

    @Test
    fun theRemoteReachesBothButtonsAndSelectActsOnTheFocusedOne() {
        var trusted = 0
        var declined = 0
        show(first, onTrust = { trusted++ }, onDecline = { declined++ })
        compose.onNodeWithText("Cancel").performKeyInput { pressKey(Key.DirectionRight) }
        compose.waitForIdle()
        compose.onNodeWithText("Trust this certificate").assertIsFocused()
        compose.onNodeWithText("Trust this certificate").performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(1, trusted)
        assertEquals(0, declined)
    }

    @Test
    fun selectOnTheFirstFocusDeclines() {
        var trusted = 0
        var declined = 0
        show(first, onTrust = { trusted++ }, onDecline = { declined++ })
        compose.onNodeWithText("Cancel").performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(0, trusted)
        assertEquals(1, declined)
    }

    @Test
    fun aChangedCertificateSaysSoAndShowsBothFingerprints() {
        show(changed)
        compose.onNodeWithText("The server's certificate has changed").assertIsDisplayed()
        compose.onNodeWithText("Keep blocked").assertIsFocused()
        compose.onNodeWithText("Trust the new certificate").assertIsDisplayed()
        compose.onNodeWithText("B7:E7:10:C8:30:B4:9A:8E", substring = true).assertIsDisplayed()
        compose.onNodeWithText("88:35:27:BD:7A:40:96:1B", substring = true).assertIsDisplayed()
        shoot("certificate-changed")
    }

    @Test
    fun aServerThatWasValidBeforeCannotBeTrustedOnlyForgotten() {
        var trusted = 0
        var declined = 0
        var forgotten = 0
        show(
            first.copy(previouslyValid = true),
            onTrust = { trusted++ },
            onDecline = { declined++ },
            onForget = { forgotten++ },
        )
        compose.onNodeWithText("This connection may be intercepted").assertIsDisplayed()
        compose.onAllNodesWithText("Trust this certificate").assertCountEquals(0)
        compose.onAllNodesWithText("Cancel").assertCountEquals(0)
        compose.onNodeWithText("Close").assertIsFocused()
        compose.onNodeWithText("Forget this server").assertIsDisplayed()
        shoot("certificate-blocked")

        compose.onNodeWithText("Close").performKeyInput { pressKey(Key.DirectionRight) }
        compose.waitForIdle()
        compose.onNodeWithText("Forget this server").assertIsFocused()
        compose.onNodeWithText("Forget this server").performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        assertEquals(0, forgotten)
        compose.onNodeWithText("Forget this server?").assertIsDisplayed()
        compose.onNodeWithText("Cancel").assertIsFocused()
        shoot("certificate-forget-confirm")

        compose.onNodeWithText("Cancel").performKeyInput { pressKey(Key.DirectionRight) }
        compose.waitForIdle()
        compose.onNodeWithText("Forget").assertIsFocused()
        compose.onNodeWithText("Forget").performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(1, forgotten)
        assertEquals(0, trusted)
        assertEquals(0, declined)
    }

    @Test
    fun cancellingTheForgetConfirmationChangesNothing() {
        var forgotten = 0
        var declined = 0
        show(first.copy(previouslyValid = true), onDecline = { declined++ }, onForget = { forgotten++ })
        compose.onNodeWithText("Close").performKeyInput { pressKey(Key.DirectionRight) }
        compose.waitForIdle()
        compose.onNodeWithText("Forget this server").performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        compose.onNodeWithText("Cancel").performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        compose.onNodeWithText("This connection may be intercepted").assertIsDisplayed()
        assertEquals(0, forgotten)
        assertEquals(0, declined)
    }

    @Test
    fun theOrdinaryPromptsHaveNoForgetButton() {
        show(first)
        compose.onAllNodesWithText("Forget this server").assertCountEquals(0)
        compose.onNodeWithText("Cancel").assertIsFocused()
    }

    @Test
    fun veryLongCertificateTextScrollsAndTheButtonsStayReachable() {
        val long = "x".repeat(900)
        val info =
            first.copy(
                subject = "CN=$long",
                issuer = "CN=$long",
                names = List(8) { "$it.$long" },
                changed = true,
                previousSha256 = fingerprint,
                expired = true,
                notYetValid = true,
            )
        var trusted = 0
        var declined = 0
        show(info, onTrust = { trusted++ }, onDecline = { declined++ })
        compose.onNodeWithText("Keep blocked").assertIsDisplayed().assertIsFocused()
        compose.onNodeWithText("Trust the new certificate").assertIsDisplayed()
        compose.onNodeWithText("Keep blocked").performKeyInput { pressKey(Key.DirectionRight) }
        compose.waitForIdle()
        compose.onNodeWithText("Trust the new certificate").performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(1, trusted)
        assertEquals(0, declined)
        shoot("certificate-long")
    }
}
