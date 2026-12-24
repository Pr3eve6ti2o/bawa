package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.history.Direction
import com.bawa.wallet.history.HistoryItem
import com.bawa.wallet.market.ChartPoint
import com.bawa.wallet.market.ChartRange
import com.bawa.wallet.market.PairStats
import com.bawa.wallet.ui.screens.AssetDetailContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.BigInteger

/**
 * B20 evidence: the token page — icon header, live price + 24h change,
 * chart with timeframe chips, market stats card, balance card — with
 * deterministic fixture market data in the B19 Surface host.
 */
class B20TokenPageTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    @Test
    fun captureTokenPage() {
        val asset = AssetRow(
            chain = Chain.BASE,
            token = null,
            symbol = "ETH",
            name = "Ethereum",
            contract = null,
            rawBalance = BigInteger("1245000000000000000"),
            decimals = 18,
            usdPrice = BigDecimal("1711.24"),
            usdValue = BigDecimal("2130.49"),
        )
        val closes = listOf(
            "1652.10", "1661.44", "1658.02", "1670.55", "1666.31", "1679.90",
            "1675.12", "1684.66", "1690.03", "1681.47", "1693.58", "1688.20",
            "1696.74", "1701.19", "1695.62", "1704.88", "1699.31", "1708.45",
            "1703.97", "1712.60", "1706.83", "1714.29", "1709.54", "1711.24",
        )
        val points = closes.mapIndexed { i, close ->
            ChartPoint(epochSeconds = 1_764_000_000L + i * 3600L, close = BigDecimal(close))
        }
        val stats = PairStats(
            pairAddress = "0x0000000000000000000000000000000000000000",
            chartPairAddress = "0x0000000000000000000000000000000000000000",
            dexId = "uniswap",
            priceUsd = BigDecimal("1711.24"),
            changeH24 = BigDecimal("2.84"),
            changeH6 = BigDecimal("0.92"),
            changeH1 = BigDecimal("0.11"),
            volumeH24 = BigDecimal("482139044"),
            liquidityUsd = BigDecimal("91244510"),
            marketCap = BigDecimal("205811000000"),
            fdv = BigDecimal("205811000000"),
        )
        val history = listOf(
            HistoryItem(
                chainId = 8453,
                hash = "0x1234567890abcdef1234567890abcdef1234567890abcdef1234567890abcdef",
                timestampMillis = 1_764_000_000_000L,
                direction = Direction.IN,
                counterparty = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
                valueRaw = "1245000000000000000",
                feeWei = "21000000000000",
                status = "ok",
                method = null,
                isTokenTransfer = false,
                tokenContract = null,
                tokenSymbol = null,
                tokenDecimals = null,
                pending = false,
            ),
        )
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 780.dp)) {
                    AssetDetailContent(
                        asset = asset,
                        history = history,
                        stats = stats,
                        points = points,
                        range = ChartRange.H24,
                        loading = false,
                        onRange = {},
                        onBack = {},
                        onSend = {},
                        onReceive = {},
                    )
                }
            }
        }
        save("b20-token-page.png")
    }
}
