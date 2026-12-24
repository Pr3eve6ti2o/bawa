package com.bawa.wallet.ui

import com.bawa.wallet.engine.SeedMaterial

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.WalletApplication
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.engine.KeyEngine
import com.bawa.wallet.qr.ScanRoute
import com.bawa.wallet.ui.screens.NonEvmScreen
import com.bawa.wallet.ui.screens.ReceiveContent
import com.bawa.wallet.ui.screens.ScanScreen
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.BigInteger

/**
 * G15: Receive hardening (banner, grouped address, request-QR
 * edit invalidation) and Scan routing states, harness-level —
 * ReceiveContent / ScanScreen / NonEvmScreen rendered directly,
 * no camera involved (the paste path is the same classifier the
 * camera feeds). Assumes the test device has NOT pre-granted
 * the camera permission, so ScanScreen shows its permission
 * state and the manual paste field below it.
 */
@OptIn(ExperimentalTestApi::class)
class G15ReceiveScanTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private val address = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    // The QR's content description is "Receive QR code. Tap
    // to enlarge." — every lookup below is a substring match.
    private fun receive() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1200.dp)) {
                    var chain by remember { mutableStateOf(Chain.ETHEREUM) }
                    ReceiveContent(
                        address = address,
                        chain = chain,
                        onChainChange = { chain = it },
                        symbol = chain.nativeSymbol,
                        decimals = 18,
                        tokenContract = null,
                        preselected = false,
                        onBack = {},
                    )
                }
            }
        }
    }

    @Test
    fun receiveShowsBannerGroupedAddressAndQr() {
        receive()
        rule.onNodeWithTag("receive-network-warning").assertIsDisplayed()
        rule.onNodeWithText("same address on every supported EVM network", substring = true)
            .assertIsDisplayed()
        rule.onNodeWithText(AddressFormat.grouped(address)).assertIsDisplayed()
        rule.onNodeWithContentDescription("Receive QR code", substring = true).assertIsDisplayed()
        rule.onNodeWithTag("receive-copy").assertIsDisplayed()
        save("g15-receive.png")
    }

    @Test
    fun invalidRequestAmountRemovesQrAndDisablesShare() {
        receive()
        rule.onNodeWithContentDescription("Receive QR code", substring = true).assertIsDisplayed()
        // DU-5 adaptation (recorded in branches/DU-5-receive.md):
        // the amount field folds behind "Set amount" now.
        rule.onNodeWithTag("receive-set-amount").performClick()
        rule.onNodeWithTag("receive-amount").performTextInput("0.0000000000000000001")
        // No QR at all in request mode with an invalid amount —
        // never a fall-back to the bare-address QR mid-edit.
        assertEquals(
            0,
            rule.onAllNodesWithContentDescription("Receive QR code", substring = true).fetchSemanticsNodes().size,
        )
        rule.onNodeWithText("Enter a valid amount to show the request QR.").assertIsDisplayed()
        rule.onNodeWithTag("receive-share").assertIsNotEnabled()
        save("g15-receive-invalid-request.png")
    }

    @Test
    fun validRequestAmountBringsQrBackAfterDebounce() {
        receive()
        // DU-5: open the "Set amount" fold first (see above).
        rule.onNodeWithTag("receive-set-amount").performClick()
        rule.onNodeWithTag("receive-amount").performTextInput("0.0000000000000000001")
        assertEquals(
            0,
            rule.onAllNodesWithContentDescription("Receive QR code", substring = true).fetchSemanticsNodes().size,
        )
        rule.onNodeWithTag("receive-amount").performTextClearance()
        rule.onNodeWithTag("receive-amount").performTextInput("0.5")
        // The QR returns only after the 300 ms stable-input debounce.
        rule.waitUntilExactlyOneExists(hasContentDescription("Receive QR code", substring = true), 10_000)
        rule.onNodeWithContentDescription("Receive QR code", substring = true).assertIsDisplayed()
        rule.onNodeWithTag("receive-share").assertExists()
    }

    // ---------- Scan paste routing (the camera's classifier) ----------

    @Test
    fun pastedWebLinkIsRefusedByName() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 900.dp)) {
                    ScanScreen(onScanned = {}, onBack = {})
                }
            }
        }
        rule.onNodeWithTag("scan-manual").performTextInput("https://example.com/pay")
        rule.onNodeWithText("Use pasted value").performClick()
        rule.onNodeWithText("Web link not supported").assertIsDisplayed()
    }

    @Test
    fun pastedBitcoinRequestRoutesWithExactSats() {
        var captured: ScanRoute? = null
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 900.dp)) {
                    ScanScreen(
                        onScanned = {}, onBack = {},
                        onNonEvmRequest = { captured = it },
                    )
                }
            }
        }
        rule.onNodeWithTag("scan-manual")
            .performTextInput("bitcoin:bc1qxy2kgdygjrsqtzq2n0yrf2493p83kkfjhx0wlh?amount=0.25")
        rule.onNodeWithText("Use pasted value").performClick()
        val bitcoin = captured as ScanRoute.Bitcoin
        assertEquals(25_000_000L, bitcoin.amountSats)
        assertTrue(bitcoin.recipientLocked)
        assertTrue(bitcoin.amountLocked)
    }

    @Test
    fun pastedPairingUriRefusesByName() {
        var scanned = false
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 900.dp)) {
                    ScanScreen(
                        onScanned = { scanned = true }, onBack = {},
                    )
                }
            }
        }
        val uri = "wc:abc123@2?relay-protocol=irn&symKey=deadbeef"
        rule.onNodeWithTag("scan-manual").performTextInput(uri)
        rule.onNodeWithText("Use pasted value").performClick()
        // Honest refusal in the scan error banner; nothing
        // routes onward and no success latch fires.
        rule.onNodeWithTag("scan-error").assertExists()
        rule.onNodeWithText(
            "WalletConnect codes aren't supported in this wallet.",
        ).assertExists()
        assertEquals(false, scanned)
    }

    // ---------- NonEvm banners + locked import ----------

    private fun vm(): WalletViewModel = WalletViewModel(
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
            as WalletApplication,
    )

    private fun nonEvmItem(kind: String): WalletViewModel.NonEvmUi {
        val isBtc = kind == "BTC"
        return WalletViewModel.NonEvmUi(
            kind = kind,
            name = if (isBtc) "Bitcoin" else "Solana",
            symbol = kind,
            address = if (isBtc) {
                KeyEngine.btcAddress(SeedMaterial(mnemonic), 0)
            } else {
                KeyEngine.solAddress(SeedMaterial(mnemonic), 0)
            },
            balanceRaw = BigInteger("250000000"),
            decimals = if (isBtc) 8 else 9,
            usdPrice = BigDecimal("100.00"),
            usdValue = BigDecimal("250.00"),
        )
    }

    @Test
    fun bitcoinDetailShowsMainnetNotLightningBanner() {
        val item = nonEvmItem("BTC")
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1200.dp)) {
                    NonEvmScreen(vm(), item, onBack = {})
                }
            }
        }
        rule.onNodeWithText(
            "Send BTC on Bitcoin Mainnet only. This is an on-chain address, not a Lightning invoice.",
        ).assertIsDisplayed()
        save("g15-nonevm-btc.png")
    }

    @Test
    fun solanaDetailShowsMainnetBanner() {
        val item = nonEvmItem("SOL")
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1200.dp)) {
                    NonEvmScreen(vm(), item, onBack = {})
                }
            }
        }
        rule.onNodeWithText("Send SOL on Solana Mainnet only.").assertIsDisplayed()
    }

    @Test
    fun scannedSolanaImportLocksFieldsUntilManualSend() {
        val item = nonEvmItem("SOL")
        val recipient = KeyEngine.solAddress(SeedMaterial(mnemonic), 1)
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1200.dp)) {
                    NonEvmScreen(
                        vm(), item, onBack = {},
                        initialRecipient = recipient,
                        initialAmountText = "1.5",
                        importedLocked = true,
                    )
                }
            }
        }
        // The import opens the send form directly, fields filled.
        rule.onNodeWithText(recipient, substring = true).assertExists()
        rule.onNodeWithText("Start manual send").assertIsDisplayed()
        // Discarding the import clears the imported values.
        rule.onNodeWithText("Start manual send").performClick()
        assertEquals(
            0,
            rule.onAllNodesWithText(recipient).fetchSemanticsNodes().size,
        )
        save("g15-nonevm-import.png")
    }
}
