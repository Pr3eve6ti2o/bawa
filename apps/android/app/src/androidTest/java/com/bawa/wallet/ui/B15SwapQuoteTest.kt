package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.bawa.wallet.swap.ImpactLevel
import com.bawa.wallet.swap.SwapService
import com.bawa.wallet.ui.screens.SwapQuoteContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * B15 evidence: captures the real SwapQuoteContent composition —
 * minimum-received headline, rate, net-of-gas line, approval terms,
 * freshness countdown, and a WARN price-impact banner.
 */
class B15SwapQuoteTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun captureSwapQuote() {
        rule.setContent {
            BawaWalletTheme {
                var ack by remember { mutableStateOf(false) }
                Column(modifier = Modifier.padding(16.dp)) {
                    SwapQuoteContent(
                        minReceivedText = "3,050.25 USDC",
                        receiveText = "You receive ≈ 3,081.00 USDC",
                        rateText = "1 ETH ≈ 3,081.00 USDC",
                        toolText = "Route: uniswap · Target: 0x1231DEB6f5… (allowlist-checked)",
                        netText = "Net after network fee ≈ $3,079.71 · fee ≈ $1.29",
                        impactText = "Price impact 6.2% — you'll lose ~$191.00 versus the market rate.",
                        impactLevel = ImpactLevel.WARN,
                        approvalText = "Approval: LI.FI Diamond · exact 1.0000 ETH — never unlimited",
                        freshnessText = "Quote fresh for 0:24",
                        severeAck = ack,
                        onSevereAck = { ack = it },
                    )
                }
            }
        }
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        val dir = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        FileOutputStream(File(dir, "b15-swap-quote.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
