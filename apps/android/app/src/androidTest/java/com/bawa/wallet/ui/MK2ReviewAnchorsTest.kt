package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.bawa.wallet.send.ScreenLevel
import com.bawa.wallet.send.TxFinalityState
import com.bawa.wallet.ui.screens.EmptyScene
import com.bawa.wallet.ui.screens.EmptyStateArt
import com.bawa.wallet.ui.screens.SendReviewContent
import com.bawa.wallet.ui.screens.SimulationState
import com.bawa.wallet.ui.screens.SwapQuoteContent
import com.bawa.wallet.ui.screens.TxResultContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigInteger

/**
 * MK-2 (harness captures — labelled as such; the real-app
 * surfaces are covered by MK1HomeReceiveTest and the suite's
 * flow classes): the review screens' visual anchors (move 7),
 * the CONFIRMED moment's animated owl (move 6), and the five
 * bespoke empty-state scenes (move 5).
 *
 * The assertions are the attestation's other half: every
 * frozen string these surfaces carry is asserted PRESENT,
 * verbatim — the anchors added around them changed none.
 */
class MK2ReviewAnchorsTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun host(dark: Boolean = false, content: @Composable () -> Unit) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.size(360.dp, 780.dp)) { content() }
            }
        }
    }

    // Split at verification into per-theme tests: the
    // original LightAndDark methods called setContent twice
    // (createComposeRule forbids it — the suite's recorded
    // trap, cf. W2C2/DU0 adaptations).
    @Composable
    private fun SendReviewFixture() {
            SendReviewContent(
                recipient = "0x8Ba1f109551bD432803012645Ac136ddd64DBA72",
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
                simulation = SimulationState.Available(BigInteger("21000")),
                // MK-2: the anchors under test.
                symbol = "ETH",
                contract = null,
                accountAddress = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb",
            )
        }
    @Test
    fun sendReviewAnchorsLight() {
        host { SendReviewFixture() }
        // Frozen strings, verbatim (the attestation's claim).
        rule.onNodeWithText("You send 0.5000 ETH").assertExists()
        rule.onNodeWithText("First time sending to this address.").assertExists()
        rule.onNodeWithText("Network fee (max)").assertExists()
        save("mk2-send-review-light.png")
    }

    @Test
    fun sendReviewAnchorsDark() {
        host(dark = true) { SendReviewFixture() }
        rule.onNodeWithText("You send 0.5000 ETH").assertExists()
        save("mk2-send-review-dark.png")
    }

    @Test
    fun swapQuoteAnchorsLight() {
        host {
            SwapQuoteContent(
                minReceivedText = "3,083.12 USDC",
                receiveText = "You receive ≈ 3,084.66 USDC",
                rateText = "1 ETH ≈ 3,084.66 USDC",
                toolText = "Route: LI.FI · Target: 0x1231DEB6f5… (policy-checked)",
                netText = null,
                impactText = null,
                impactLevel = com.bawa.wallet.swap.ImpactLevel.NONE,
                approvalText = null,
                freshnessText = "Quoted just now · valid for 30 seconds",
                severeAck = false,
                onSevereAck = {},
            )
        }
        rule.onNodeWithText("You receive ≈ 3,084.66 USDC").assertExists()
        rule.onNodeWithText("Minimum received").assertExists()
        rule.onNodeWithText("3,083.12 USDC").assertExists()
        save("mk2-swap-quote-light.png")
    }

    @Test
    fun confirmedResultMomentLight() {
        host {
            TxResultContent(
                state = TxFinalityState.CONFIRMED,
                confirmations = 3,
                amountLabel = "Payment amount",
                amountText = "0.5000 ETH",
                recipientLabel = "To",
                recipientText = "0x8Ba1f109551bD432803012645Ac136ddd64DBA72",
                networkText = "Base",
                feeText = "0.00042 ETH",
                txHash = "0x2b7b402bafb039937848a81f0e9df59dcdfeae0127964c9d08e1539f8ddbf260",
                explorerUrl = null,
                startedText = "14:02",
                onDone = {},
            )
        }
        // Makeover IV B5: the amount is the hero figure AND
        // the facts card's Payment amount row — two nodes by
        // design, so pin the hero by tag and count both.
        rule.onNodeWithTag("tx-result-amount-hero").assertIsDisplayed()
        assertEquals(
            2,
            rule.onAllNodesWithText("0.5000 ETH").fetchSemanticsNodes().size,
        )
        save("mk2-result-confirmed-light.png")
    }

    @Composable
    private fun EmptyScenesFixture() {
        Column {
            EmptyScene.entries.forEach { scene ->
                Text(scene.name)
                EmptyStateArt(scene, 96.dp)
            }
        }
    }

    @Test
    fun emptyStateScenesLight() {
        host { EmptyScenesFixture() }
        rule.onNodeWithText("ACTIVITY").assertExists()
        save("mk2-empty-scenes-light.png")
    }

    @Test
    fun emptyStateScenesDark() {
        host(dark = true) { EmptyScenesFixture() }
        rule.onNodeWithText("ACTIVITY").assertExists()
        save("mk2-empty-scenes-dark.png")
    }
}
