package com.bawa.wallet.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Phone-verdict batch (15 Dec 2026), real app after pm clear:
 * More is a clean menu with no extras, and Receive Copy puts
 * the FULL address on the clipboard (read back on device) for
 * EVM and BTC. Captures: phone-home/more/receive-eth/btc.
 */
@OptIn(ExperimentalTestApi::class)
class PhoneVerdictTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"
    private val address = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"

    private fun clipboardText(): String? {
        val ctx = androidx.test.platform.app.InstrumentationRegistry
            .getInstrumentation().targetContext
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        return cm.primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)?.coerceToText(ctx)?.toString()
    }

    @Test
    fun moreCleanAndReceiveCopyFullAddress() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        rule.onNodeWithText("Import recovery phrase").performClick()
        rule.waitUntilExactlyOneExists(hasSetTextAction(), 10_000)
        rule.onAllNodes(hasSetTextAction())[0].performTextInput(mnemonic)
        rule.onNodeWithText("Continue").performClick()
        rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
        val fields = rule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("test-password-1")
        fields[1].performTextInput("test-password-1")
        rule.onNodeWithText("Create wallet").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 15_000)
        rule.onNodeWithTag("ready-skip").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("hero-total"), 30_000)
        saveRootCapture(rule, "phone-home.png")

        // More: clean normal menu. C2: Additional features is
        // present (Mini features only); old extras stay gone.
        rule.onNodeWithTag("nav-more").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("more-screen"), 10_000)
        for (gone in listOf(
            "Price alerts", "Watchlist widget",
            "Sign offline (QR)", "Gas tracker", "Token safety",
            "Converter", "Paper wallet sweep",
        )) {
            assertEquals(
                "$gone must be gone",
                0,
                rule.onAllNodesWithText(gone).fetchSemanticsNodes().size,
            )
        }
        rule.onNodeWithTag("more-password-unlock").performScrollTo()
        saveRootCapture(rule, "phone-more.png")

        // Receive (EVM): full grouped address shown, Copy copies it whole.
        rule.onNodeWithTag("more-receive").performScrollTo().performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("receive-copy"), 15_000)
        saveRootCapture(rule, "phone-receive-eth.png")
        rule.onNodeWithTag("receive-copy").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(address, clipboardText())

        // Receive (BTC via selector): copy is a full bc1 address.
        rule.onNodeWithTag("receive-asset-selector-row").performScrollTo().performClick()
        rule.waitUntilExactlyOneExists(hasText("Bitcoin"), 10_000)
        rule.onNodeWithText("Bitcoin").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("receive-copy"), 15_000)
        saveRootCapture(rule, "phone-receive-btc.png")
        rule.onNodeWithTag("receive-copy").performScrollTo().performClick()
        rule.waitForIdle()
        val btc = clipboardText().orEmpty()
        assertTrue("BTC copy must be a full bc1 address, was: $btc", btc.startsWith("bc1") && btc.length > 30)
    }
}
