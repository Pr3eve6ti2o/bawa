package com.bawa.wallet.ui

/**
 * Fixture protocol (F5, DL-210): REAL-APP class. It assumes
 * the starting state its first wait/assert names (vault-less
 * Welcome for import/create drives, an existing vault for
 * unlock/watch drives). Run it after `pm clear` unless the
 * class KDoc records a paired-class protocol; running it
 * after a class that leaves a different vault state fails
 * at the first wait, by design — that failure is fixture
 * mismatch, not necessarily a product regression.
 */

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.google.zxing.BinaryBitmap
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.qrcode.QRCodeReader
import com.bawa.wallet.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * S3 evidence: the real app, test wallet imported — set an amount
 * on Receive and the QR on screen decodes (ZXing, the same reader
 * the unit test uses) to the exact EIP-681 payment request;
 * clear the amount and the QR is the bare address again.
 *
 * G15 adaptation (recorded in branches/G15-receive-scan-hardening.md):
 * the request QR now re-encodes only after 300 ms of stable
 * input, so each decode below first waits for the QR node; and a
 * too-precise amount no longer keeps the bare-address QR — in
 * request mode an invalid amount shows NO QR at all (never a
 * silent fall-back mid-edit), which the end of this test now
 * asserts instead.
 *
 * The token transfer form is covered at the pure-function level
 * (PaymentUriTest: builder + parse round-trip + selector) — the
 * real portfolio shows no token row for the test wallet (zero
 * balances are filtered), so no token-page receive path exists
 * to drive on-device here.
 */
@OptIn(ExperimentalTestApi::class)
class S3ReceiveTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"
    private val address = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"

    private fun save(name: String) = saveRootCapture(rule, name)

    /** Bottom-nav label — the lowest node with this text is the nav item. */
    private fun tapNav(label: String) = tapBottomNav(rule, label)

    /** Decodes the QR code currently on screen and returns its payload text. */
    private fun decodeQr(): String {
        val bitmap = rule.onNodeWithContentDescription("Receive QR code. Tap to enlarge.")
            .captureToImage().asAndroidBitmap()
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val source = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(width, height, pixels)))
        return QRCodeReader().decode(source).text
    }

    @Test
    fun amountRequestEncodesEip681AndClearingRestoresBareAddress() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        rule.onNodeWithText("Import recovery phrase").performClick()

        rule.waitUntilExactlyOneExists(hasSetTextAction(), 10_000)
        rule.onNode(hasSetTextAction()).performTextInput(mnemonic)
        rule.onNodeWithText("Continue").performClick()

        rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
        val fields = rule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("test-password-1")
        fields[1].performTextInput("test-password-1")
        rule.onNodeWithText("Create wallet").performClick()
        // PR-1 adaptation (recorded in
        // branches/PR-1-onboarding-completion.md): vault
        // creation now ends on the ready step — Skip
        // dismisses it into the app this drive expects.
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 10_000)
        rule.onNodeWithTag("ready-skip").performClick()

        rule.waitUntilExactlyOneExists(hasTestTag("hero-total"), 20_000)

        // Phone-verdict adaptation: Receive lives in More and
        // opens QR-first on Ethereum.
        rule.onNodeWithTag("nav-more").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("more-receive"), 10_000)
        rule.onNodeWithTag("more-receive").performClick()
        // DU-5 adaptation (recorded in branches/DU-5-receive.md):
        // the amount field folds behind "Set amount" now — open
        // the fold, then the field this test drives is there.
        rule.waitUntilExactlyOneExists(hasTestTag("receive-set-amount"), 10_000)
        rule.onNodeWithTag("receive-set-amount").performClick()
        rule.waitUntilExactlyOneExists(hasText("Amount in ETH (optional)"), 10_000)

        // No amount yet: the QR is the bare address payload.
        assertEquals("ethereum:$address@1", decodeQr())

        // 0.5 ETH → the full payment request. G15: the new QR is
        // encoded only after 300 ms of stable input, so wait for
        // the QR node to (re)appear before decoding.
        rule.onNodeWithTag("receive-amount").performTextInput("0.5")
        rule.waitUntilExactlyOneExists(hasContentDescription("Receive QR code. Tap to enlarge."), 10_000)
        assertEquals("ethereum:$address@1?value=500000000000000000", decodeQr())
        save("s3-receive-amount.png")

        // Clearing the amount returns the bare-address QR.
        rule.onNodeWithTag("receive-amount").performTextClearance()
        rule.waitUntilExactlyOneExists(hasContentDescription("Receive QR code. Tap to enlarge."), 10_000)
        assertEquals("ethereum:$address@1", decodeQr())

        // Dust beyond 18 decimals: plain error, and — G15 — NO QR
        // at all while the invalid request amount stands (the old
        // assertion here expected the bare-address QR to remain;
        // that fall-back is exactly what G15 removed).
        rule.onNodeWithTag("receive-amount").performTextInput("0.0000000000000000001")
        // DS-3 VM verification (recorded in branches/DS-3-form-fields.md):
        // the tag now sits on the HouseField supporting-slot Text, which
        // the field's merged semantics absorb — it exists in the
        // unmerged tree (the DS-6 finder-adaptation precedent).
        rule.onNodeWithTag("receive-amount-error", useUnmergedTree = true).assertExists()
        assertTrue(
            rule.onAllNodesWithText("at most 18 decimal places", substring = true)
                .fetchSemanticsNodes().isNotEmpty(),
        )
        rule.waitUntilExactlyOneExists(
            hasText("Enter a valid amount to show the request QR."),
            10_000,
        )
        assertEquals(
            0,
            rule.onAllNodesWithContentDescription("Receive QR code")
                .fetchSemanticsNodes().size,
        )
    }
}
