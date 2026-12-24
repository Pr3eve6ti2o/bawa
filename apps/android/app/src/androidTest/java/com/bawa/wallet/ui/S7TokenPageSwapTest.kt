package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.WalletApplication
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.market.ChartPoint
import com.bawa.wallet.market.ChartRange
import com.bawa.wallet.market.PairStats
import com.bawa.wallet.send.DefenseSettings
import com.bawa.wallet.ui.screens.AssetDetailContent
import com.bawa.wallet.ui.screens.SwapScreen
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.BigInteger

/**
 * S7 evidence, three layers:
 *  1. The token page (fixture, B20 style) shows Send / Swap /
 *     Receive, the Swap action is wired to its own callback, and
 *     the page is captured with the action visible.
 *  2. On a custom-network asset the Swap action is still present
 *     (branch spec: the button is not hidden — the swap tab's own
 *     fail-closed explanation is more useful than an absence).
 *  3. The real SwapScreen, composed with a preselected asset the
 *     way AppRoot passes it, opens with that asset as From —
 *     proven by the picker title and the balance subtitle; a
 *     control run without preselection shows neither.
 */
class S7TokenPageSwapTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun baseEthAsset() = AssetRow(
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

    @Test
    fun tokenPage_swapActionPresentWiredAndCaptured() {
        var sendClicks = 0
        var swapClicks = 0
        var receiveClicks = 0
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
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 780.dp)) {
                    AssetDetailContent(
                        asset = baseEthAsset(),
                        history = emptyList(),
                        stats = stats,
                        points = points,
                        range = ChartRange.H24,
                        loading = false,
                        onRange = {},
                        onBack = {},
                        onSend = { sendClicks++ },
                        onReceive = { receiveClicks++ },
                        onSwap = { swapClicks++ },
                    )
                }
            }
        }
        rule.onNodeWithText("Send").assertExists()
        rule.onNodeWithText("Receive").assertExists()
        rule.onNodeWithText("Swap").assertExists()
        rule.onNodeWithText("Swap").performScrollTo()
        save("s7-token-page-swap.png")
        rule.onNodeWithText("Swap").performClick()
        assertEquals(1, swapClicks)
        assertEquals(0, sendClicks)
        assertEquals(0, receiveClicks)
    }

    @Test
    fun tokenPage_customNetworkAsset_swapActionStillPresent() {
        var swapClicks = 0
        val custom = Chain(
            chainId = 31337,
            name = "Anvil Local",
            nativeSymbol = "ETH",
            rpcUrls = listOf("http://10.0.2.2:8545"),
            blockscoutBase = "",
            explorerBase = "",
        )
        val asset = AssetRow(
            chain = custom,
            token = null,
            symbol = "ETH",
            name = "Ethereum",
            contract = null,
            rawBalance = BigInteger("1000000000000000000"),
            decimals = 18,
            usdPrice = null,
            usdValue = null,
        )
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 780.dp)) {
                    AssetDetailContent(
                        asset = asset,
                        history = emptyList(),
                        stats = null,
                        points = emptyList(),
                        range = ChartRange.H24,
                        loading = false,
                        onRange = {},
                        onBack = {},
                        onSend = {},
                        onReceive = {},
                        onSwap = { swapClicks++ },
                    )
                }
            }
        }
        rule.onNodeWithText("Swap").assertExists()
        rule.onNodeWithText("Swap").performClick()
        assertEquals(1, swapClicks)
    }

    private fun swapViewModel(): WalletViewModel {
        val app = InstrumentationRegistry.getInstrumentation()
            .targetContext.applicationContext as WalletApplication
        // The B17 first-use gate would otherwise replace the form;
        // passing it is a persisted pref, set here directly.
        app.prefs.edit().putBoolean(DefenseSettings.KEY_GATE_SWAP, true).commit()
        return WalletViewModel(app)
    }

    @Test
    fun swapForm_preselectedAssetIsFrom() {
        val vm = swapViewModel()
        rule.setContent {
            BawaWalletTheme {
                Surface {
                    SwapScreen(vm = vm, onBack = {}, preselectedAsset = baseEthAsset())
                }
            }
        }
        // G16 deliberate change (recorded in branches/G16-swap-form-rebuild.md):
        // the form was rebuilt into pay/receive panels. The old
        // "Chain: Base · Routes by LI.FI" header is now the
        // standalone "Routes by LI.FI" caption, the From selector
        // carries "Ethereum · Base" (name · network), and the
        // balance moved to its own "Balance: …" line. The intent
        // of the original assertions is unchanged.
        // BF4 (adaptation, recorded in branches/BF4-swap.md):
        // the header caption and the panel name · chain
        // subtitles are gone (the name + chain live on the
        // picker rows); both now assert ABSENT.
        rule.onNodeWithText("Routes by LI.FI").assertDoesNotExist()
        rule.onNodeWithText("ETH").assertExists()
        rule.onNodeWithText("Ethereum · Base").assertDoesNotExist()
        rule.onNodeWithText("Balance: 1.245 ETH").assertExists()
        rule.onNodeWithText("Get quote").assertExists()
    }

    @Test
    fun swapForm_noPreselection_fixtureAssetAbsent() {
        val vm = swapViewModel()
        rule.setContent {
            BawaWalletTheme {
                Surface {
                    SwapScreen(vm = vm, onBack = {}, preselectedAsset = null)
                }
            }
        }
        // G16 deliberate change: the balance line's new wording
        // (see swapForm_preselectedAssetIsFrom).
        rule.onNodeWithText("Balance: 1.245 ETH").assertDoesNotExist()
    }
}
