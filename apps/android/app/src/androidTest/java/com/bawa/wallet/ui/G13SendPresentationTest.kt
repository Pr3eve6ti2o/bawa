package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.bawa.wallet.send.ScreenLevel
import com.bawa.wallet.ui.screens.AmountEntryArea
import com.bawa.wallet.ui.screens.SendReviewContent
import com.bawa.wallet.ui.screens.SimulationState
import com.bawa.wallet.ui.screens.amountDisplayTexts
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.BigInteger

/**
 * G13: the send presentation pack — the review's grouped
 * AddressBlock, the fee-adjacent fee-share callout, the
 * labelled SimulationCard, the keypad + denomination toggle
 * (toggle restores the exact entry), and the WC review's
 * verb+amount CTA.
 *
 * BF1: the fee-share callout renders inside the review's
 * Details expander now (see the adaptation in
 * reviewShowsAddressBlockFeeCalloutAndSimulation).
 */
class G13SendPresentationTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private val recipient = "0x3fC91A3afd70395Cd496C647d5a6CC9D4B2b7FAD"

    @Test
    fun reviewShowsAddressBlockFeeCalloutAndSimulation() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1200.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        SendReviewContent(
                            recipient = recipient,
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
                            feeShareText = "High network fees: the fee is 5.6% of the amount you are sending.",
                            simulation = SimulationState.Available(BigInteger("21000")),
                        )
                    }
                }
            }
        }
        rule.onNodeWithTag("address-block").assertIsDisplayed()
        rule.onNodeWithText(AddressFormat.grouped(recipient)).assertIsDisplayed()
        rule.onNodeWithText("First time sending to this address.").assertIsDisplayed()
        // BF1 (adaptation, recorded in branches/BF1-send-review.md):
        // the fee-share callout folded into the review's
        // Details expander — absent from the surface now,
        // asserted verbatim inside the expander below.
        org.junit.Assert.assertEquals(
            0,
            rule.onAllNodesWithText(
                "High network fees: the fee is 5.6% of the amount you are sending.",
            ).fetchSemanticsNodes().size,
        )
        // DU-6 (§5.3): the surface carries the verdict row
        // (the card's tag + header word + its concluding
        // fragment); the card's body is folded.
        rule.onNodeWithTag("simulation-card").assertIsDisplayed()
        rule.onNodeWithText("— did not revert").assertIsDisplayed()
        org.junit.Assert.assertEquals(
            0,
            rule.onAllNodesWithText("A simulation is not a guarantee.")
                .fetchSemanticsNodes().size,
        )
        // One tap on Details: every sentence of the card is
        // there, verbatim — the attestation's claim, driven.
        rule.onNodeWithTag("send-review-details").performClick()
        rule.waitForIdle()
        rule.onNodeWithText(
            "This exact call was executed locally (eth_call and a gas estimate) " +
                "against the current chain state before this review, and it did not revert.",
        ).assertIsDisplayed()
        rule.onNodeWithText("21000").assertIsDisplayed()
        rule.onNodeWithText("A simulation is not a guarantee.").assertIsDisplayed()
        // BF1: the folded fee-share callout, verbatim, one
        // tap from the surface.
        rule.onNodeWithText(
            "High network fees: the fee is 5.6% of the amount you are sending.",
        ).assertIsDisplayed()
        save("g13-send-review.png")
    }

    @Test
    fun simulationStatesDoNotMasquerade() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 900.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        com.bawa.wallet.ui.screens.SimulationCard(
                            SimulationState.Unavailable,
                        )
                        com.bawa.wallet.ui.screens.SimulationCard(
                            SimulationState.PredictedFailure("execution reverted: insufficient allowance"),
                        )
                    }
                }
            }
        }
        rule.onNodeWithText("We couldn't estimate the result of this transaction.")
            .assertIsDisplayed()
        rule.onNodeWithText(
            "This transaction is likely to fail: execution reverted: insufficient allowance",
        ).assertIsDisplayed()
        save("g13-simulation-states.png")
    }

    @Test
    fun keypadEntryAndDenominationToggleRestoreExactEntry() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 900.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        var state by remember { mutableStateOf(AmountEntryState()) }
                        val (display, secondary) = amountDisplayTexts(
                            state = state,
                            decimals = 18,
                            usdPrice = BigDecimal("2000"),
                            fxRate = BigDecimal.ONE,
                            symbol = "ETH",
                            fiatFormat = { "$" + it.setScale(2).toPlainString() },
                            fiatExactFormat = { "$" + it.setScale(2).toPlainString() },
                        )
                        AmountEntryArea(
                            state = state,
                            symbol = "ETH",
                            fiatCurrencyCode = "USD",
                            displayText = display,
                            secondaryText = secondary,
                            fiatAvailable = true,
                            locked = false,
                            onDigit = { state = AmountEntryPolicy.pressDigit(state, it) },
                            onDot = { state = AmountEntryPolicy.pressDot(state) },
                            onBackspace = { state = AmountEntryPolicy.backspace(state) },
                            onToggle = { state = AmountEntryPolicy.toggle(state, it) },
                        )
                    }
                }
            }
        }
        rule.onNodeWithTag("amount-denom-toggle").assertIsDisplayed()
        rule.onNodeWithTag("keypad-1").performClick()
        rule.onNodeWithTag("keypad-dot").performClick()
        rule.onNodeWithTag("keypad-5").performClick()
        rule.onNodeWithText("1.5").assertIsDisplayed()
        // Toggle to fiat: the hero becomes the derived estimate;
        // toggle back: the exact token entry is restored.
        rule.onNodeWithText("USD").performClick()
        rule.onNodeWithText("3000.00").assertIsDisplayed()
        rule.onNodeWithText("ETH").performClick()
        rule.onNodeWithText("1.5").assertIsDisplayed()
        // Backspace edits the authoritative buffer.
        rule.onNodeWithTag("keypad-back").performClick()
        rule.onNodeWithText("1.").assertIsDisplayed()
        save("g13-keypad.png")
    }

}
