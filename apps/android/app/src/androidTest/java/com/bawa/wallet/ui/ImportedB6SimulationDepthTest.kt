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
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Hex
import com.bawa.wallet.send.ScreenLevel
import com.bawa.wallet.send.ScreenResult
import com.bawa.wallet.send.SimulationChanges
import com.bawa.wallet.ui.screens.SendReviewContent
import com.bawa.wallet.ui.screens.SimulationCard
import com.bawa.wallet.ui.screens.SimulationState
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigInteger

/**
 * IMPORTEDB6 (A3): the Send review states the expected balance
 * changes for the exact call being signed — decoded
 * on-device by SimulationChanges from the intent's own
 * fields, rendered inside the review below the gas-limit
 * row (Details expander for the Available state, the
 * SimulationCard itself for the full-card rendering).
 *
 * Fixture leg (BF1/PR-7 pattern): the review is composed
 * through the real policy + the real review content. A
 * real-app drive to this review cannot reach it — the
 * public test-mnemonic account holds 0 on every chain, so
 * prepare() refuses before any review exists (the Batch 5
 * Routes-drive block, same cause) — so no drive is faked;
 * the decoder itself is proven against live-shaped
 * calldata in the JVM suite.
 */
class ImportedB6SimulationDepthTest {

    @get:Rule
    val rule = createComposeRule()

    private val account = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
    private val baseUsdc = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"
    private val recipient = "0x1234567890abcdef1234567890abcdef12345678"

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun addressWord(address: String): String =
        "0".repeat(24) + address.removePrefix("0x").lowercase()

    private fun uintWord(amount: BigInteger): String =
        amount.toString(16).padStart(64, '0')

    private fun transferData(to: String, amount: BigInteger): ByteArray =
        Hex.hexToBytes("a9059cbb" + addressWord(to) + uintWord(amount))

    private fun review(
        amountText: String,
        amountUsdText: String?,
        chainName: String,
        chainId: Long,
        symbol: String,
        contract: String?,
        simulation: SimulationState,
    ) {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1400.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        SendReviewContent(
                            recipient = recipient,
                            amountText = amountText,
                            amountUsdText = amountUsdText,
                            chainName = chainName,
                            chainId = chainId,
                            feeText = "0.00042 ETH · ≈ $1.29",
                            totalText = null,
                            relationshipText = "First time sending to this address.",
                            relationshipLevel = ScreenLevel.CAUTION,
                            screen = ScreenResult(ScreenLevel.SAFE, emptyList()),
                            nonce = BigInteger.valueOf(7),
                            recipientScreen = ScreenResult(ScreenLevel.SAFE, emptyList()),
                            simulation = simulation,
                            symbol = symbol,
                            contract = contract,
                            accountAddress = account,
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun tokenTransferReviewShowsChangeLinesInDetails() {
        val data = transferData(recipient, BigInteger("250000000"))
        val changes = SimulationChanges.changes(
            Chain.BASE, account, baseUsdc, BigInteger.ZERO, data,
        )
        review(
            amountText = "250 USDC",
            amountUsdText = "$250.00",
            chainName = "Base",
            chainId = 8453,
            symbol = "USDC",
            contract = baseUsdc,
            simulation = SimulationState.Available(BigInteger("65000"), changes),
        )
        // Surface: the compact verdict row, unchanged.
        rule.onNodeWithTag("simulation-card").assertIsDisplayed()
        rule.onNodeWithText("— did not revert").assertIsDisplayed()
        // The change lines live with the card's detail, below
        // the gas-limit row — one tap on Details.
        rule.onNodeWithTag("send-review-details").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("simulation-changes").assertIsDisplayed()
        rule.onNodeWithText("Expected balance changes").assertIsDisplayed()
        rule.onNodeWithText("-250 USDC from your account").assertIsDisplayed()
        rule.onNodeWithText("+250 USDC to 0x12345678…12345678").assertIsDisplayed()
        rule.onNodeWithText("Gas limit").assertIsDisplayed()
        save("upstream-b6-send-review-changes.png")
    }

    @Test
    fun nativeSendReviewShowsNativeChangeLines() {
        val changes = SimulationChanges.changes(
            Chain.ETHEREUM, account, recipient,
            BigInteger("250000000000000000"), ByteArray(0),
        )
        review(
            amountText = "0.25 ETH",
            amountUsdText = "$771.16",
            chainName = "Ethereum",
            chainId = 1,
            symbol = "ETH",
            contract = null,
            simulation = SimulationState.Available(BigInteger("21000"), changes),
        )
        rule.onNodeWithTag("send-review-details").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("-0.25 ETH from your account").assertIsDisplayed()
        rule.onNodeWithText("+0.25 ETH to 0x12345678…12345678").assertIsDisplayed()
        save("upstream-b6-send-review-native.png")
    }

    @Test
    fun simulationCardRendersChangeLines() {
        val data = transferData(recipient, BigInteger("250000000"))
        val changes = SimulationChanges.changes(
            Chain.BASE, account, baseUsdc, BigInteger.ZERO, data,
        )
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 800.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        SimulationCard(
                            SimulationState.Available(BigInteger("65000"), changes),
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("simulation-card").assertIsDisplayed()
        rule.onNodeWithTag("simulation-changes").assertIsDisplayed()
        rule.onNodeWithText("-250 USDC from your account").assertIsDisplayed()
        rule.onNodeWithText("+250 USDC to 0x12345678…12345678").assertIsDisplayed()
        save("upstream-b6-simulation-card-changes.png")
    }
}
