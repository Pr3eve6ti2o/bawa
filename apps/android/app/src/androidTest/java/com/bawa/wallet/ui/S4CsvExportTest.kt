package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.history.CsvExport
import com.bawa.wallet.history.CsvExportShare
import com.bawa.wallet.history.Direction
import com.bawa.wallet.history.HistoryCsvContext
import com.bawa.wallet.history.HistoryItem
import com.bawa.wallet.ui.screens.AssetDetailContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.BigInteger

/**
 * S4 evidence: the token page's Activity section offers Export CSV
 * for the loaded history, and the production builder + cache-file
 * path round-trips the same fixture rows.
 *
 * The Android chooser itself is not driven here: this fixture is
 * hosted by the compose test activity, not by MainActivity in the
 * app process, so its context does not carry the app's FileProvider
 * authority. The test therefore captures/asserts the action in the
 * real content composable and exercises [CsvExportShare]'s exact
 * cache write/read path against the target app context. The pure
 * format is covered exhaustively by CsvExportTest.
 */
@OptIn(ExperimentalTestApi::class)
class S4CsvExportTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    @Test
    fun exportActionIsVisibleAndCacheFileRoundTrips() {
        val usdc = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"
        val asset = AssetRow(
            chain = Chain.BASE,
            token = null,
            symbol = "USDC",
            name = "USD Coin",
            contract = usdc,
            rawBalance = BigInteger("1459500000"),
            decimals = 6,
            usdPrice = BigDecimal("1.00"),
            usdValue = BigDecimal("1459.50"),
        )
        fun item(
            direction: Direction,
            raw: String,
            tokenTransfer: Boolean,
            pending: Boolean,
            counterparty: String,
            ts: Long,
            hash: String,
        ) = HistoryItem(
            chainId = 8453,
            hash = hash,
            timestampMillis = ts,
            direction = direction,
            counterparty = counterparty,
            valueRaw = raw,
            feeWei = "21000000000000",
            status = "ok",
            method = null,
            isTokenTransfer = tokenTransfer,
            tokenContract = if (tokenTransfer) usdc else null,
            tokenSymbol = if (tokenTransfer) "USDC" else null,
            tokenDecimals = if (tokenTransfer) 6 else null,
            pending = pending,
        )
        val history = listOf(
            item(
                Direction.IN, "250000000", true, false,
                "0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE",
                1_700_000_000_000L, "0xaaa",
            ),
            item(
                Direction.OUT, "40500000", true, false,
                "0x8Ba1f109551bD432803012645Ac136ddd64DBA72",
                1_700_000_060_000L, "0xbbb",
            ),
            item(
                Direction.OUT, "12000000000000000", false, true,
                usdc, 1_700_000_120_000L, "0xccc",
            ),
        )

        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 780.dp)) {
                    AssetDetailContent(
                        asset = asset,
                        history = history,
                        stats = null,
                        points = emptyList(),
                        range = com.bawa.wallet.market.ChartRange.H24,
                        loading = false,
                        onRange = {},
                        onBack = {},
                        onSend = {},
                        onReceive = {},
                    )
                }
            }
        }

        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Export CSV"))
        rule.onNodeWithTag("history-export-csv").assertExists()
        rule.onNodeWithText("Exports the transactions currently loaded.").assertExists()
        save("s4-history-export.png")

        val targetContext = androidx.test.platform.app.InstrumentationRegistry
            .getInstrumentation().targetContext
        val exportContext = HistoryCsvContext(
            chain = asset.chain,
            assetContract = asset.contract,
            assetSymbol = asset.symbol,
            assetDecimals = asset.decimals,
            assetUsdPrice = asset.usdPrice,
        )
        val file = CsvExportShare.writeToCache(
            targetContext,
            CsvExport.build(history, exportContext),
        )
        val csv = file.readText(Charsets.UTF_8)
        assertTrue(csv.startsWith(CsvExport.HEADER + "\r\n"))
        assertTrue(
            csv.contains(
                "2023-11-14T22:13:20Z,Base,in," +
                    "0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE," +
                    "250,USDC,$250.00,Confirmed,0xaaa,https://basescan.org/tx/0xaaa",
            ),
        )
        assertTrue(csv.contains(",40.5,USDC,$40.50,Confirmed,0xbbb,"))
        assertTrue(csv.contains(",0.012,ETH,,Pending,0xccc,"))
    }
}
