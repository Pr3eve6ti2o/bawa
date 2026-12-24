package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.send.ScreenLevel
import com.bawa.wallet.swap.ImpactLevel
import com.bawa.wallet.ui.screens.NonEvmReceiveContent
import com.bawa.wallet.ui.screens.ReceiveContent
import com.bawa.wallet.ui.screens.ScamGateContent
import com.bawa.wallet.ui.screens.SendReviewContent
import com.bawa.wallet.ui.screens.SwapQuoteContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.BigInteger

/**
 * FINAL (15 Dec 2026): Play phone screenshots recaptured from
 * the final build's real composables at 360x720dp (=1080x2160
 * at the emulator's density 3.0), replacing the stale set.
 * Public test address only; no seed, no real funds.
 */
@RunWith(AndroidJUnit4::class)
class FinalPlayShotsTest {
    @get:Rule val rule = createComposeRule()
    private val address = "0x9858EfFD232B4033E47d90003D41EC34EcaEda94"

    private fun save(name: String) {
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        val dir = InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        FileOutputStream(File(dir, name)).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private var screen by androidx.compose.runtime.mutableStateOf(1)

    private fun phone() {
        rule.setContent {
            // Density 3.0 so 360x720dp captures exactly
            // 1080x2160 (Play phone size) on any emulator.
            CompositionLocalProvider(LocalDensity provides Density(3f)) {
                BawaWalletTheme(
                    darkTheme = screen == 2 || screen == 6,
                    nightTheme = screen == 2,
                ) {
                    Surface(
                        modifier = Modifier.size(360.dp, 720.dp),
                        color = MaterialTheme.colorScheme.background,
                    ) { shotContent(screen) }
                }
            }
        }
        rule.waitForIdle()
    }

    @Composable
    private fun shotContent(which: Int) {
        when (which) {
            1 -> ReceiveContent(
                address = address, chain = Chain.ETHEREUM,
                onChainChange = {}, symbol = "ETH", decimals = 18,
                tokenContract = null, preselected = true, onBack = {},
                accountLabel = "Account 1",
            )
            2 -> NonEvmReceiveContent(
                nonEvm("BTC", "Bitcoin", "BTC",
                    "bc1qzmtrqsfuaf6l6kkcsseumq26ukaphfj9skkug6"),
                onBack = {}, accountLabel = "Account 1",
            )
            3 -> Column(
                modifier = Modifier.fillMaxSize().padding(Spacing.lg)
                    .verticalScroll(rememberScrollState()),
            ) {
                SendReviewContent(
                    recipient = address,
                    amountText = "25.00 USDC",
                    amountUsdText = "$25.00",
                    chainName = "Base",
                    chainId = 8453,
                    feeText = "0.00042 ETH · ≈ $1.40",
                    totalText = null,
                    relationshipText = "You have sent to this address before.",
                    relationshipLevel = ScreenLevel.SAFE,
                    screen = null,
                    nonce = BigInteger.valueOf(7),
                    defenseText = "Defense System: screening on · recipient history on",
                )
            }
            4 -> Column(
                modifier = Modifier.fillMaxSize().padding(Spacing.lg)
                    .verticalScroll(rememberScrollState()),
            ) {
                SwapQuoteContent(
                    minReceivedText = "1,396.20 USDC",
                    receiveText = "You receive ≈ 1,403.17 USDC",
                    rateText = "1 ETH ≈ 1,403.17 USDC",
                    toolText = "Route checked before signing",
                    routeText = "ETH → USDC",
                    netText = "Net after network fee ≈ $1,397.36",
                    impactText = null,
                    impactLevel = ImpactLevel.NONE,
                    approvalText = "Approval: exact amount — never unlimited",
                    freshnessText = "Quote fresh for 0:24",
                    severeAck = false,
                    onSevereAck = {},
                    defenseText = "Defense System: calldata verification on",
                )
            }
            5 -> Column(
                modifier = Modifier.fillMaxSize().padding(Spacing.lg)
                    .verticalScroll(rememberScrollState()),
            ) {
                ScamGateContent(surface = "send", onConfirm = {})
            }
            else -> NonEvmReceiveContent(
                nonEvm("SOL", "Solana", "SOL",
                    "3Cy3YNTFywCmxoxt8n7UH6hg6dLo5uACowX3CFceaSnx"),
                onBack = {}, accountLabel = "Account 1",
            )
        }
    }

    private fun nonEvm(kind: String, name: String, symbol: String, addr: String) =
        WalletViewModel.NonEvmUi(
            kind = kind, name = name, symbol = symbol, address = addr,
            balanceRaw = BigInteger.ZERO, decimals = 8,
            usdPrice = BigDecimal.ONE, usdValue = BigDecimal.ZERO,
        )

    @Test
    fun playShots() {
        phone()
        val names = listOf(
            "play-1-receive-eth-light.png",
            "play-2-receive-btc-night.png",
            "play-3-send-review.png",
            "play-4-swap-quote.png",
            "play-5-scam-gate.png",
            "play-6-receive-sol-dark.png",
        )
        for ((i, name) in names.withIndex()) {
            rule.runOnIdle { screen = i + 1 }
            rule.waitForIdle()
            save(name)
        }
    }
}
