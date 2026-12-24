package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.market.ChartPoint
import com.bawa.wallet.market.ChartRange
import com.bawa.wallet.market.PairStats
import com.bawa.wallet.ui.screens.AssetDetailContent
import com.bawa.wallet.ui.screens.TokenIdentitySheetContent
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
 * G9: token-page reorder + identity. The position card (with
 * the action row inside it) now sits above the chart; the
 * identity row states what the asset is and whether the
 * pinned registry backs it; an unverified same-symbol token
 * raises the one banner; a confirmed zero balance has its own
 * state and disables Send with the reason stated.
 *
 * DU-2 (4 Dec 2026) superseded two G9 decisions, recorded in
 * branches/DU-2-token-page.md: the identity row merged into
 * the header, and the order became price → chart → position
 * with the action row as four QuickActions below the card.
 * The affected tests below assert the new prescribed shapes.
 */
class G9TokenPageTest {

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

    private fun asset(
        contract: String?,
        symbol: String = "USDC",
        name: String = "USD Coin",
        rawBalance: BigInteger = BigInteger("1459500000"),
    ) = AssetRow(
        chain = Chain.BASE,
        token = null,
        symbol = symbol,
        name = name,
        contract = contract,
        rawBalance = rawBalance,
        decimals = 6,
        usdPrice = BigDecimal("1.00"),
        usdValue = BigDecimal("1459.50"),
    )

    private fun page(
        a: AssetRow,
        accountScope: String? = "Base · Account 1",
        someHoldingsUnpriced: Boolean = false,
    ) {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1400.dp)) {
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
                        accountScope = accountScope,
                        someHoldingsUnpriced = someHoldingsUnpriced,
                    )
                }
            }
        }
    }

    @Test
    fun verifiedTokenShowsAddressVerifiedAndPositionAboveChart() {
        page(asset(contract = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"))
        // DU-2 adaptation (recorded in branches/DU-2-token-page.md):
        // the identity line left the surface — the header now
        // carries "SYMBOL · Network" + the verified word, and
        // the contract line lives in the identity sheet.
        // VR-3 adaptation (recorded in branches/VR-3-rows-tokenpage.md):
        // the network half of that line now renders as the
        // tint chip, so the one text node is two — the symbol
        // stub and the chip. Both halves are still asserted
        // present and displayed; nothing the DU-2 form proved
        // is given up. The chip lookup uses the unmerged tree:
        // the header's clickable identity row merges its
        // descendants' semantics (the build machine verification).
        rule.onNodeWithText("USDC ·").assertIsDisplayed()
        rule.onNodeWithTag("token-network-chip", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("Address verified").assertIsDisplayed()
        assertEquals(
            0,
            rule.onAllNodesWithText("Base · Contract 0x8335…2913").fetchSemanticsNodes().size,
        )
        // No banner for the registry's own USDC.
        assertEquals(
            0,
            rule.onAllNodesWithText("Same symbol, different address").fetchSemanticsNodes().size,
        )
        // DU-2 supersedes G9's T1 order: the spec's §5.2
        // hierarchy is price → chart → position, so the range
        // control now sits ABOVE the position card. The pin
        // still asserts a strict order — the new prescribed one.
        val positionTop = rule.onNodeWithText("Your position", ignoreCase = true)
            .fetchSemanticsNode().boundsInWindow.top
        val rangeTop = rule.onNodeWithText("24H").fetchSemanticsNode().boundsInWindow.top
        assertTrue("range control ($rangeTop) must be above the position ($positionTop)", rangeTop < positionTop)
        rule.onNodeWithText("Base · Account 1").assertIsDisplayed()
        save("g9-token-verified.png")
    }

    @Test
    fun unverifiedSameSymbolRaisesTheBanner() {
        page(asset(contract = "0x2222222222222222222222222222222222222222"))
        rule.onNodeWithText("Not verified").assertIsDisplayed()
        rule.onNodeWithText("Same symbol, different address").assertIsDisplayed()
        rule.onNodeWithTag("token-banner-check").assertIsDisplayed()
        save("g9-token-lookalike.png")
    }

    @Test
    fun identitySheetShowsTheFullAddressAndTheCaution() {
        val identity = TokenIdentityPolicy.identity(
            "Base", "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913", registryMatch = true,
        )
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 800.dp)) {
                    TokenIdentitySheetContent(
                        asset = asset(contract = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"),
                        identity = identity,
                    )
                }
            }
        }
        // The full address, never the truncated row form.
        // B13-02: grouped mono grammar, exact grouped form.
        rule.onNodeWithText("0x8335 89fC D6eD b6E0 8f4c\n7C32 D4f7 1b54 bdA0 2913")
            .assertIsDisplayed()
        rule.onNodeWithText("8453").assertIsDisplayed()
        rule.onNodeWithText("An address match does not establish that a token is safe.")
            .assertIsDisplayed()
        rule.onNodeWithTag("token-identity-copy").assertIsDisplayed()
        save("g9-identity-sheet.png")
    }

    @Test
    fun nativeAssetIdentityMakesNoVerificationClaim() {
        page(asset(contract = null, symbol = "ETH", name = "Ethereum"))
        // DU-2 adaptation: "Native asset on Base" was the old
        // identity row's line; the header carries no status
        // word for a native asset, and the native fact now
        // lives in the identity sheet (opened via the header).
        // VR-3 adaptation: the header line's network half is
        // the tint chip now — see the adaptation note on the
        // verified-token test above.
        rule.onNodeWithText("ETH ·").assertIsDisplayed()
        rule.onNodeWithTag("token-network-chip", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(
            0,
            rule.onAllNodesWithText("Not verified").fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            rule.onAllNodesWithText("Address verified").fetchSemanticsNodes().size,
        )
        rule.onNodeWithTag("token-identity-row").performTouchInput { down(center); up() }
        rule.waitForIdle()
        rule.onNodeWithText("The chain's native asset — no contract").assertIsDisplayed()
    }

    @Test
    fun zeroBalanceHasItsOwnStateAndDisablesSendWithReason() {
        page(asset(contract = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913", rawBalance = BigInteger.ZERO))
        rule.onNodeWithText("You don't hold this token.").assertIsDisplayed()
        rule.onNodeWithText("Send").assertIsNotEnabled()
        rule.onNodeWithText("No balance to send").assertIsDisplayed()
        save("g9-token-zero-balance.png")
    }

    @Test
    fun pricedHoldingsLabelWhenSomeHoldingIsUnpriced() {
        page(
            asset(contract = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"),
            someHoldingsUnpriced = true,
        )
        rule.onNodeWithText("Share of priced holdings").assertIsDisplayed()
    }

    @Test
    fun identityRowTapOpensTheSheet() {
        page(asset(contract = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"))
        rule.onNodeWithTag("token-identity-row").performTouchInput { down(center); up() }
        rule.waitForIdle()
        rule.onNodeWithText("An address match does not establish that a token is safe.")
            .assertIsDisplayed()
    }
}
