package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.ui.screens.AssetRowContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.BigInteger

/**
 * S8 evidence: portfolio rows — the asset whose 24h change a
 * source returned shows the token page's change pill beside its
 * fiat value; the asset with no sourced change shows no pill
 * (never a fabricated 0.00%). Deterministic fixtures in the B20
 * Surface host.
 */
@OptIn(ExperimentalTestApi::class)
class S8PortfolioChangeTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    @Test
    fun rowShowsPillOnlyWhenChangeWasSourced() {
        val withChange = AssetRow(
            chain = Chain.BASE,
            token = null,
            symbol = "ETH",
            name = "Ethereum",
            contract = null,
            rawBalance = BigInteger("1245000000000000000"),
            decimals = 18,
            usdPrice = BigDecimal("1711.24"),
            usdValue = BigDecimal("2130.49"),
            changeH24 = BigDecimal("2.84"),
        )
        val withoutChange = AssetRow(
            chain = Chain.BASE,
            token = null,
            symbol = "USDC",
            name = "USD Coin",
            contract = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
            rawBalance = BigInteger("500000000"),
            decimals = 6,
            usdPrice = BigDecimal("1.00"),
            usdValue = BigDecimal("500.00"),
            changeH24 = null,
        )
        rule.setContent {
            BawaWalletTheme {
                Surface {
                    Column {
                        AssetRowContent(
                            asset = withChange,
                            hideBalances = false,
                            fiatDisplay = FiatDisplay.USD_ONLY,
                            onClick = {},
                        )
                        AssetRowContent(
                            asset = withoutChange,
                            hideBalances = false,
                            fiatDisplay = FiatDisplay.USD_ONLY,
                            onClick = {},
                        )
                    }
                }
            }
        }
        rule.onNodeWithText("▲ +2.84%").assertExists()
        // Exactly one "%" node on the page — the pill. The
        // unsourced row renders its fiat value and nothing else.
        assertEquals(
            1,
            rule.onAllNodes(hasText("%", substring = true)).fetchSemanticsNodes().size,
        )
        save("s8-portfolio-change.png")
    }
}
