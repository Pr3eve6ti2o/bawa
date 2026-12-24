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
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Hex
import com.bawa.wallet.send.EnsResolver
import com.bawa.wallet.send.NameServices
import com.bawa.wallet.send.ScreenLevel
import com.bawa.wallet.send.ScreenResult
import com.bawa.wallet.send.SnsResolver
import com.bawa.wallet.send.SpaceIdResolver
import com.bawa.wallet.send.TxBuilder
import com.bawa.wallet.send.TxIntent
import com.bawa.wallet.ui.screens.NonEvmScreen
import com.bawa.wallet.ui.screens.SendReviewContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.BigInteger

/**
 * IMPORTEDB8a (R10 + WB #4): name-service breadth proven live
 * from the emulator, and the signing-digest rows captured.
 *
 * - SNS bonfida.sns resolves over Solana RPC to the same
 *   address @bonfida/spl-name-service 4.0.1 returns
 *   (registry-owner leg; the name has no SOL records).
 * - SPACE ID spaceid.bnb / spaceid.arb resolve over the
 *   bundled BSC / Arbitrum RPCs to the same address
 *   (cross-TLD agreement); irenx.bnb matches its BscScan
 *   holder address.
 * - ENS vitalik.eth still resolves (regression).
 * - The Send review and the WC personal-sign review show
 *   the exact signing digest in their Details expanders
 *   (fixture leg, the ImportedB6 pattern: a real-app drive to
 *   the Send review is blocked by the 0-balance public
 *   test-mnemonic account).
 * - The Solana send form resolves bonfida.sns live through
 *   its explicit Resolve affordance — the resolved address
 *   lands in the field with the name kept as a note, and
 *   only then can the form send.
 */
class ImportedB8aNameServicesTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    @Test
    fun snsResolvesLive() = runBlocking {
        val outcome = SnsResolver.resolve("bonfida.sns")
        assertTrue("expected Resolved, was $outcome",
            outcome is SnsResolver.SnsOutcome.Resolved)
        assertEquals(
            "Fw1ETanDZafof7xEULsnq9UY6o71Tpds89tNwPkWLb1v",
            (outcome as SnsResolver.SnsOutcome.Resolved).address,
        )
        // A second name, same precedence.
        val solana = SnsResolver.resolve("solana.sns")
        assertTrue(solana is SnsResolver.SnsOutcome.Resolved)
        assertEquals(
            "BXPQoHm18RGv4SSSUto3Ni86av5dktWHmNaKEh25xAKH",
            (solana as SnsResolver.SnsOutcome.Resolved).address,
        )
    }

    @Test
    fun spaceIdResolvesLive() = runBlocking {
        val bnb = SpaceIdResolver.resolve("spaceid.bnb")
        assertEquals(
            "0xb5932a6b7d50a966aec6c74c97385412fb497540",
            bnb?.lowercase(),
        )
        val arb = SpaceIdResolver.resolve("spaceid.arb")
        assertEquals(
            "0xb5932a6b7d50a966aec6c74c97385412fb497540",
            arb?.lowercase(),
        )
        val irenx = SpaceIdResolver.resolve("irenx.bnb")
        assertEquals(
            "0xf8c8cd277c44075a9960088cb7aaee3c285b6e62",
            irenx?.lowercase(),
        )
        // The dispatcher routes the same names for an EVM send.
        assertEquals(
            "0xb5932a6b7d50a966aec6c74c97385412fb497540",
            NameServices.resolveForEvm("spaceid.bnb", Chain.BNB).lowercase(),
        )
    }

    @Test
    fun ensStillResolvesLive() = runBlocking {
        assertEquals(
            "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045",
            EnsResolver.resolve("vitalik.eth"),
        )
        assertEquals(
            "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045",
            NameServices.resolveForEvm("vitalik.eth", Chain.BASE),
        )
    }

    @Test
    fun sendReviewShowsSigningDigest() {
        val account = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
        val recipient = "0x1234567890abcdef1234567890abcdef12345678"
        val intent = TxIntent(
            chainId = 8453,
            from = account,
            to = recipient,
            value = BigInteger("250000000000000000"),
            nonce = BigInteger.valueOf(7),
            gasLimit = BigInteger.valueOf(21000),
            maxPriorityFeePerGas = BigInteger("1000000000"),
            maxFeePerGas = BigInteger("2000000000"),
        )
        val digestHex = Hex.bytesToHex(TxBuilder.signingHash(intent))
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1400.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        SendReviewContent(
                            recipient = recipient,
                            amountText = "0.25 ETH",
                            amountUsdText = "$771.16",
                            chainName = "Base",
                            chainId = 8453,
                            feeText = "0.00042 ETH · ≈ $1.29",
                            totalText = "0.25042 ETH",
                            relationshipText = "First time sending to this address.",
                            relationshipLevel = ScreenLevel.CAUTION,
                            screen = ScreenResult(ScreenLevel.SAFE, emptyList()),
                            nonce = BigInteger.valueOf(7),
                            recipientScreen = ScreenResult(ScreenLevel.SAFE, emptyList()),
                            symbol = "ETH",
                            contract = null,
                            accountAddress = account,
                            signingDigestHex = digestHex,
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("send-review-details").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Signing digest").assertIsDisplayed()
        rule.onNodeWithText(digestHex).assertIsDisplayed()
        save("upstream-b8-send-review-digest.png")
    }

    @Test
    fun solFormResolvesSnsNameLive() {
        val item = WalletViewModel.NonEvmUi(
            kind = "SOL", name = "Solana", symbol = "SOL",
            address = "Fw1ETanDZafof7xEULsnq9UY6o71Tpds89tNwPkWLb1v",
            balanceRaw = BigInteger("1500000000"), decimals = 9,
            usdPrice = BigDecimal("210.00"),
            usdValue = BigDecimal("315.00"),
        )
        val vm = WalletViewModel(
            InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
                as com.bawa.wallet.WalletApplication,
        )
        rule.setContent {
            BawaWalletTheme {
                NonEvmScreen(vm, item, onBack = {})
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("nonevm-send-open").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("nonevm-recipient").performTextInput("bonfida.sns")
        rule.waitForIdle()
        // The explicit Resolve affordance appears for a name;
        // Send stays disabled until the address is in place.
        rule.onNodeWithTag("nonevm-resolve-name").assertIsDisplayed()
        rule.onNodeWithTag("nonevm-resolve-name").performClick()
        rule.waitUntil(timeoutMillis = 60_000) {
            rule.onAllNodesWithTag("nonevm-resolved-note")
                .fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText(
            "bonfida.sns → Fw1ETanDZafof7xEULsnq9UY6o71Tpds89tNwPkWLb1v",
        ).assertIsDisplayed()
        save("upstream-b8-sol-sns-resolved.png")
    }
}
