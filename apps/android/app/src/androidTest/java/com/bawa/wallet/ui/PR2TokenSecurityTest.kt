package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import com.bawa.wallet.WalletApplication
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.market.ChartPoint
import com.bawa.wallet.market.ChartRange
import com.bawa.wallet.market.PairStats
import com.bawa.wallet.ui.screens.AssetDetailContent
import com.bawa.wallet.ui.screens.TokenSecuritySection
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.BigInteger


// F5 (DL-209): split from PR2TokenSecurityTest.kt — one class per file,
// so `-e class <Name>` selects exactly what it names.

/**
 * PR-2 verification harness (branches/PR-2-token-page-data.md).
 * Three classes: content fixtures built through the real
 * TokenSecurityPolicy (checked vs "Couldn't check" rendering,
 * the native/no-state absence rules), a live SPL mint read
 * through the real ViewModel + SolService (mainnet USDC mint —
 * the authority signals settle exactly, no validator needed),
 * and real-app live drives (covered EVM via search, uncovered
 * EVM via contract paste, native absence, the volume-delta row).
 */
class PR2TokenSecurityTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private val points = (0 until 24).map { i ->
        ChartPoint(1_764_000_000L + i * 3600L, BigDecimal("1.00"))
    }

    private val stats = PairStats(
        pairAddress = "0x0000000000000000000000000000000000000000",
        chartPairAddress = "0x0000000000000000000000000000000000000000",
        dexId = "uniswap",
        priceUsd = BigDecimal("1.00"),
        changeH24 = BigDecimal("0.50"),
        changeH6 = null, changeH1 = null,
        volumeH24 = BigDecimal("1000000"),
        liquidityUsd = BigDecimal("5000000"),
        marketCap = BigDecimal("1000000000"),
        fdv = BigDecimal("1000000000"),
    )

    private fun page(
        contract: String?,
        security: TokenSecurityUi?,
        symbol: String = "USDC",
        name: String = "USD Coin",
    ) {
        val a = AssetRow(
            chain = Chain.BASE,
            token = null,
            symbol = symbol,
            name = name,
            contract = contract,
            rawBalance = BigInteger("1459500000"),
            decimals = 6,
            usdPrice = BigDecimal("1.00"),
            usdValue = BigDecimal("1459.50"),
        )
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 2600.dp)) {
                    AssetDetailContent(
                        asset = a,
                        history = emptyList(),
                        hideBalances = false,
                        stats = stats,
                        points = points,
                        portfolioTotalUsd = BigDecimal("5850"),
                        range = ChartRange.H24,
                        loading = false,
                        onRange = {},
                        onBack = {},
                        onSend = {},
                        onReceive = {},
                        accountScope = "Base · Account 1",
                        tokenSecurity = security,
                    )
                }
            }
        }
    }

    private fun ui(signals: List<TokenSecurityPolicy.Signal>?) = TokenSecurityUi(
        assetKey = "8453:0x833589fcd6edb6e08f4c7c32d4f71b54bda02913",
        loading = signals == null,
        signals = signals,
    )

    @Test
    fun coveredSignalsRenderChecked() {
        page(
            contract = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
            security = ui(
                TokenSecurityPolicy.evmSignals(
                    TokenSecurityPolicy.EvmFacts(
                        blockscoutCovered = true,
                        holdersCount = 12_483,
                        top10SharePct = BigDecimal("38.24"),
                        owner = TokenSecurityPolicy.OwnerRead.RENOUNCED,
                    ),
                ),
            ),
        )
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("token-security"))
        rule.onNodeWithTag("token-security-holders").assertIsDisplayed()
        rule.onNodeWithText("12,483").assertIsDisplayed()
        rule.onNodeWithText("38.2% of supply").assertIsDisplayed()
        rule.onNodeWithText("Renounced").assertIsDisplayed()
        // New supply is the one designed chip on a covered chain.
        assertEquals(
            1,
            rule.onAllNodesWithText("Couldn't check").fetchSemanticsNodes().size,
        )
        save("pr2-security-covered.png")
    }

    @Test
    fun uncoveredSignalsChipHoldersOwnerStillChecked() {
        page(
            contract = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
            security = ui(
                TokenSecurityPolicy.evmSignals(
                    TokenSecurityPolicy.EvmFacts(
                        blockscoutCovered = false,
                        holdersCount = null,
                        top10SharePct = null,
                        owner = TokenSecurityPolicy.OwnerRead.HELD,
                    ),
                ),
            ),
        )
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("token-security"))
        rule.onNodeWithText("Not renounced").assertIsDisplayed()
        assertEquals(
            "holders + top10 + supply chip on an uncovered chain",
            3,
            rule.onAllNodesWithText("Couldn't check").fetchSemanticsNodes().size,
        )
        save("pr2-security-uncovered.png")
    }

    @Test
    fun loadingStateShowsChecking() {
        page(
            contract = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
            security = ui(null),
        )
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("token-security"))
        rule.onNodeWithTag("token-security-loading").assertIsDisplayed()
        rule.onNodeWithText("Checking…").assertIsDisplayed()
    }

    @Test
    fun nativeAssetRendersNoSection() {
        // A native asset has no contract to read: even with a
        // state object in hand the section stays off the page.
        page(contract = null, security = ui(emptyList()), symbol = "ETH", name = "Ethereum")
        assertEquals(
            0,
            rule.onAllNodes(hasTestTag("token-security")).fetchSemanticsNodes().size,
        )
    }

    @Test
    fun missingStateRendersNoSection() {
        // A contract asset with no state yet (the G30 null
        // rule): no section, no stuck "Checking…".
        page(contract = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913", security = null)
        assertEquals(
            0,
            rule.onAllNodes(hasTestTag("token-security")).fetchSemanticsNodes().size,
        )
    }

    @Test
    fun splSectionRendersAuthoritySignals() {
        val signals = TokenSecurityPolicy.solSignals(
            TokenSecurityPolicy.SolFacts(
                mintRead = true, mintAuthority = null, freezeAuthority = null,
            ),
        )
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 700.dp)) {
                    Column {
                        TokenSecuritySection(
                            security = TokenSecurityUi("mint", false, signals),
                            label = "Token checks",
                            sectionTag = "spl-security",
                        )
                    }
                }
            }
        }
        rule.onNodeWithTag("spl-security-supply").assertIsDisplayed()
        rule.onNodeWithText("Fixed — no mint authority").assertIsDisplayed()
        rule.onNodeWithText("None — balances can't be frozen").assertIsDisplayed()
        assertEquals(
            "holders + top10 are the designed SPL chips",
            2,
            rule.onAllNodesWithText("Couldn't check").fetchSemanticsNodes().size,
        )
        save("pr2-spl-security-fixture.png")
    }
}
