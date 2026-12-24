package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.send.AllowlistPolicy
import com.bawa.wallet.send.ScreenLevel
import com.bawa.wallet.ui.screens.AllowlistGateBlock
import com.bawa.wallet.ui.screens.SendReviewContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigInteger

/**
 * W2C2 harness coverage: the gate block's verbatim wording
 * (standard, ENS and read-failure variants), its ack and
 * add-to-contacts actions, and its composition into the send
 * review — present when the mode fires, absent (byte-for-byte
 * the old review) when it does not. The real-app drive is
 * W2C2AllowlistAnvilTest.
 */
class W2C2AllowlistTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = ctx.getExternalFilesDir(null) ?: ctx.filesDir
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(File(dir, name)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun gateBlockWordingIsVerbatimAndActionsFire() {
        var acked: Boolean? = null
        var addTapped = false
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.width(360.dp).height(780.dp)) {
                    AllowlistGateBlock(
                        verdict = AllowlistPolicy.Verdict.UNTRUSTED,
                        chainName = "Ethereum",
                        enteredName = null,
                        ack = false,
                        onAck = { acked = it },
                        onAddToContacts = { addTapped = true },
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("First payment to this address").assertIsDisplayed()
        rule.onNodeWithText(
            "This address is not in your contacts, isn't one of your accounts, " +
                "and you haven't confirmed a payment to it on Ethereum before.",
        ).assertIsDisplayed()
        rule.onNodeWithText("I checked that this is the address I mean to pay.")
            .assertIsDisplayed()
        rule.onNodeWithTag("allowlist-ack").performClick()
        assertTrue(acked == true)
        rule.onNodeWithTag("allowlist-add-contact").performClick()
        assertTrue(addTapped)
        save("w2c2-gate-block.png")
    }

    @Test
    fun gateBlockEnsAndReadFailureVariants() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.width(360.dp).height(780.dp)) {
                    AllowlistGateBlock(
                        verdict = AllowlistPolicy.Verdict.UNCHECKED,
                        chainName = "Base",
                        enteredName = "friend.eth",
                        ack = false,
                        onAck = {},
                        onAddToContacts = {},
                    )
                }
            }
        }
        rule.waitForIdle()
        // §5.3: the failed read asserts nothing specific.
        rule.onNodeWithText(
            "Your contacts and past payments couldn't be read, so this address " +
                "couldn't be checked against them.",
        ).assertIsDisplayed()
        // The ENS variant names the entered name and states the
        // trust basis — the resolved address, never the name.
        rule.onNodeWithText(
            "You entered friend.eth. Trust is checked against the address it " +
                "resolves to, not the name.",
        ).assertIsDisplayed()
        save("w2c2-gate-block-variants.png")
    }

    // (VM verification fix, 4 Dec: the original test called
    // setContent twice — once for the firing case, once for
    // the silent case — which createComposeRule forbids. The
    // two cases are separate tests now, assertions unchanged.)
    @Test
    fun sendReviewShowsTheGateWhenItFires() {
        // Fires: the block joins the review's gate stack.
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.width(360.dp).height(780.dp)) {
                    SendReviewContent(
                        recipient = "0x3fC91A3afd70395Cd496C647d5a6CC9D4B2b7FAD",
                        amountText = "0.5000 ETH",
                        amountUsdText = "$1,542.33",
                        chainName = "Base",
                        chainId = 8453,
                        feeText = "0.00042 ETH · ≈ $1.29",
                        totalText = "0.50042 ETH · ≈ $1,543.62",
                        relationshipText = "First time sending to this address.",
                        relationshipLevel = ScreenLevel.CAUTION,
                        screen = null,
                        nonce = BigInteger.valueOf(7),
                        allowlistVerdict = AllowlistPolicy.Verdict.UNTRUSTED,
                        allowlistChainName = "Base",
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("First payment to this address").assertIsDisplayed()
        save("w2c2-send-review-gated.png")
    }

    @Test
    fun sendReviewOmitsTheGateWhenSilent() {
        // Silent: no verdict — the block is absent entirely.
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.width(360.dp).height(780.dp)) {
                    SendReviewContent(
                        recipient = "0x3fC91A3afd70395Cd496C647d5a6CC9D4B2b7FAD",
                        amountText = "0.5000 ETH",
                        amountUsdText = "$1,542.33",
                        chainName = "Base",
                        chainId = 8453,
                        feeText = "0.00042 ETH · ≈ $1.29",
                        totalText = "0.50042 ETH · ≈ $1,543.62",
                        relationshipText = "You've sent to this address 2 times before.",
                        relationshipLevel = ScreenLevel.SAFE,
                        screen = null,
                        nonce = BigInteger.valueOf(8),
                    )
                }
            }
        }
        rule.waitForIdle()
        assertTrue(
            rule.onAllNodesWithText("First payment to this address")
                .fetchSemanticsNodes().isEmpty(),
        )
    }
}
