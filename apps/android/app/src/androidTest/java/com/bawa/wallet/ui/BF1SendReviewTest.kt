package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import com.bawa.wallet.send.FailureKind
import com.bawa.wallet.send.ScreenLevel
import com.bawa.wallet.send.ScreenResult
import com.bawa.wallet.ui.screens.SendReviewContent
import com.bawa.wallet.ui.screens.SimulationState
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigInteger

/**
 * BF1: the send review compresses to its essentials — amount
 * hero, recipient block with its relationship banner, the
 * fee + total group, the simulation verdict row. The network
 * row, the fee-share callout, the screens' clean-pass labels
 * and the Defense line render verbatim inside the
 * send-review-details expander; warning presentations
 * (transient failure, WARNING rung) never fold. (Step 3
 * moved Total onto the surface with the fee.)
 */
class BF1SendReviewTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private val recipient = "0x3fC91A3afd70395Cd496C647d5a6CC9D4B2b7FAD"
    private val feeShare =
        "High network fees: the fee is 5.6% of the amount you are sending."

    private fun review(
        dark: Boolean = false,
        screen: ScreenResult? = ScreenResult(ScreenLevel.SAFE, emptyList()),
        recipientScreen: ScreenResult? = ScreenResult(ScreenLevel.SAFE, emptyList()),
    ) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.size(360.dp, 1400.dp)) {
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
                            screen = screen,
                            nonce = BigInteger.valueOf(7),
                            feeShareText = feeShare,
                            defenseText = "Defense System: screening on · recipient history on",
                            onDefense = {},
                            recipientScreen = recipientScreen,
                            simulation = SimulationState.Available(BigInteger("21000")),
                        )
                    }
                }
            }
        }
    }

    private fun absent(text: String) {
        assertEquals(
            0,
            rule.onAllNodesWithText(text).fetchSemanticsNodes().size,
        )
    }

    @Test
    fun surfaceIsEssentialsOnlyLight() {
        review()
        // The essentials, on the surface.
        rule.onNodeWithText("You send 0.5000 ETH").assertIsDisplayed()
        rule.onNodeWithTag("address-block").assertIsDisplayed()
        rule.onNodeWithText("First time sending to this address.").assertIsDisplayed()
        rule.onNodeWithText("Network fee (max)").assertIsDisplayed()
        rule.onNodeWithText("0.00042 ETH · ≈ $1.29").assertIsDisplayed()
        // Step 3: Total stands on the surface with the fee.
        rule.onNodeWithText("Total").assertIsDisplayed()
        rule.onNodeWithText("0.50042 ETH · ≈ $1,543.62").assertIsDisplayed()
        rule.onNodeWithTag("simulation-card").assertIsDisplayed()
        rule.onNodeWithText("— did not revert").assertIsDisplayed()
        // Everything else folded — absent from the surface.
        absent("Network")
        absent(feeShare)
        absent("Token safety (GoPlus): SAFE")
        absent("Recipient check (GoPlus): SAFE")
        absent("Defense System: screening on · recipient history on")
        absent("Defense report")
        save("bf1-send-review-light.png")
        // One tap: every folded item, verbatim.
        rule.onNodeWithTag("send-review-details").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Network").assertIsDisplayed()
        rule.onNodeWithText("Base").assertIsDisplayed()
        rule.onNodeWithText("Total").assertIsDisplayed()
        rule.onNodeWithText("0.50042 ETH · ≈ $1,543.62").assertIsDisplayed()
        rule.onNodeWithText(feeShare).assertIsDisplayed()
        rule.onNodeWithText("Token safety (GoPlus): SAFE").assertIsDisplayed()
        rule.onNodeWithText("Recipient check (GoPlus): SAFE").assertIsDisplayed()
        rule.onNodeWithText(
            "Defense System: screening on · recipient history on",
        ).assertIsDisplayed()
        rule.onNodeWithText("Defense report").assertIsDisplayed()
        save("bf1-send-review-details-light.png")
    }

    @Test
    fun surfaceIsEssentialsOnlyDark() {
        review(dark = true)
        rule.onNodeWithText("You send 0.5000 ETH").assertIsDisplayed()
        rule.onNodeWithText("Network fee (max)").assertIsDisplayed()
        rule.onNodeWithText("Total").assertIsDisplayed()
        absent(feeShare)
        save("bf1-send-review-dark.png")
    }

    @Test
    fun warningsNeverFold() {
        review(
            screen = ScreenResult(
                ScreenLevel.UNAVAILABLE,
                emptyList(),
                FailureKind.TRANSIENT,
            ),
            recipientScreen = ScreenResult(
                ScreenLevel.DANGER,
                listOf("sanctioned address"),
            ),
        )
        // The transient-failure note and the WARNING-rung
        // callout are on the surface without any tap.
        rule.onNodeWithText(
            "Token safety check unavailable (connection problem) — this token was not screened.",
        ).assertIsDisplayed()
        rule.onNodeWithText(
            "Recipient check (GoPlus): DANGER — sanctioned address",
        ).assertIsDisplayed()
        save("bf1-send-review-warning.png")
    }
}
