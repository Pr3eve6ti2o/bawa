package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.bawa.wallet.swap.ImpactLevel
import com.bawa.wallet.ui.screens.ImpactCeilingRow
import com.bawa.wallet.ui.screens.SwapQuoteContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * B18 evidence: the enriched quote card — route path from
 * includedSteps, LI.FI's own fee lines with the netting wording
 * (included vs paid on top), the policy-named known spender, and the
 * user-ceiling block — plus the Settings ceiling selector.
 */
class B18QuoteCardTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    @Test
    fun captureEnrichedQuoteCard() {
        rule.setContent {
            BawaWalletTheme {
                Column(
                    modifier = Modifier.padding(16.dp).verticalScroll(rememberScrollState()),
                ) {
                    SwapQuoteContent(
                        minReceivedText = "17.07 USDC",
                        receiveText = "You receive ≈ 17.11 USDC",
                        rateText = "1 ETH ≈ 1711.24 USDC",
                        toolText = "Route: Fly · Target: 0x1231DEB6f5… (policy-checked)",
                        routeText = "ETH ─[Integrator Fee]→ ETH ─[Fly]→ USDC",
                        feeLines = listOf(
                            "LIFI Fixed Fee (0.25%) · 0.000025 ETH · ≈ $0.04 · included in the quote",
                            "Bridge fee · 0.10 USDC · ≈ $0.10 · paid on top of the amount",
                        ),
                        netText = "Net after network fee ≈ $17.02 · fee ≈ $0.05",
                        impactText = "Price impact 34.0% — you'll lose ~$5.90 versus the market rate.",
                        impactLevel = ImpactLevel.SEVERE,
                        approvalText = "Approval: LI.FI Diamond — known spender · exact 0.01 ETH — never unlimited",
                        freshnessText = "Quote fresh for 0:24",
                        severeAck = false,
                        onSevereAck = {},
                        ceilingText = "Price impact 34.0% is above your ceiling of 30% — this swap is blocked. " +
                            "You can change the ceiling in Settings → Defense System.",
                        defenseText = "Defense System: calldata verification on",
                    )
                }
            }
        }
        save("b18-quote-card.png")
    }

    @Test
    fun captureImpactCeilingRow() {
        rule.setContent {
            BawaWalletTheme {
                Column(modifier = Modifier.padding(16.dp)) {
                    ImpactCeilingRow(selected = 30, onSelect = {})
                }
            }
        }
        save("b18-impact-ceiling.png")
    }
}
