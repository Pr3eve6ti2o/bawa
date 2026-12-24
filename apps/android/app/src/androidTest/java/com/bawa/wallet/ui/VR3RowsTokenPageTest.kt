package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.market.ChartPoint
import com.bawa.wallet.market.ChartRange
import com.bawa.wallet.market.PairStats
import com.bawa.wallet.ui.screens.AssetDetailContent
import com.bawa.wallet.ui.screens.AssetRowContent
import com.bawa.wallet.ui.screens.TokenAvatar
import com.bawa.wallet.ui.screens.TokenIconWithBadge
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
 * VR-3 (visual redesign spec sections 3.2 and 3.3): rows and
 * the token page gain the colour layer. HARNESS — labelled as
 * such: the row and page pieces are the production composables
 * (AssetRowContent, TokenIconWithBadge, TokenAvatar,
 * AssetDetailContent) composed with fixture data, the V13 /
 * DU-2 pattern; the badge's presence is a semantics fact and
 * is asserted, the colour itself is capture-proven (the
 * VR-1 pins already prove the underlying variants clear the
 * contrast floor — this class proves the surfaces consume
 * them).
 */
class VR3RowsTokenPageTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun assetRow(
        chain: Chain,
        symbol: String,
        name: String,
        contract: String?,
        raw: String,
        decimals: Int,
        usd: String?,
    ) = AssetRow(
        chain = chain,
        token = null,
        symbol = symbol,
        name = name,
        contract = contract,
        rawBalance = BigInteger(raw),
        decimals = decimals,
        usdPrice = usd?.let { BigDecimal(it) },
        usdValue = usd?.let { BigDecimal(it) },
    )

    // ---- Rows: the badge dedup --------------------------------

    @Test
    fun nativeRowsOnLogoChainsCarryNoBadge() {
        rule.setContent {
            BawaWalletTheme {
                Surface {
                    Column(modifier = Modifier.padding(24.dp)) {
                        TokenIconWithBadge("ETH", 1L, null)
                        TokenIconWithBadge("AVAX", 43114L, null)
                        TokenIconWithBadge("BNB", 56L, null)
                    }
                }
            }
        }
        // The disc IS the chain mark on these rows; a second
        // copy at the corner would double-mark them.
        assertEquals(
            0,
            rule.onAllNodesWithTag("token-icon-badge").fetchSemanticsNodes().size,
        )
    }

    @Test
    fun tokenRowsAndLogolessNativesKeepTheirBadge() {
        rule.setContent {
            BawaWalletTheme {
                Surface {
                    Column(modifier = Modifier.padding(24.dp)) {
                        // An ERC-20: its own icon is not the
                        // network's mark, so the badge speaks.
                        TokenIconWithBadge(
                            "USDC", 8453L,
                            "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
                        )
                        // A native of a chain with no bundled
                        // logo (a custom network): the colour
                        // disc is the only mark available.
                        TokenIconWithBadge("ETH", 31337L, null)
                    }
                }
            }
        }
        assertEquals(
            2,
            rule.onAllNodesWithTag("token-icon-badge").fetchSemanticsNodes().size,
        )
    }

    // ---- Rows: multi-chain colour -----------------------------

    private fun rows(dark: Boolean) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.size(360.dp, 640.dp)) {
                    Column {
                        AssetRowContent(
                            asset = assetRow(
                                Chain.ETHEREUM, "ETH", "Ethereum", null,
                                "1200000000000000000", 18, "3600",
                            ),
                            hideBalances = false,
                            fiatDisplay = FiatDisplay.USD_ONLY,
                            onClick = {},
                        )
                        AssetRowContent(
                            asset = assetRow(
                                Chain.AVALANCHE, "AVAX", "Avalanche", null,
                                "25000000000000000000", 18, "875",
                            ),
                            hideBalances = false,
                            fiatDisplay = FiatDisplay.USD_ONLY,
                            onClick = {},
                        )
                        AssetRowContent(
                            asset = assetRow(
                                Chain.BASE, "USDC", "USD Coin",
                                "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
                                "1459500000", 6, "1459.50",
                            ),
                            hideBalances = false,
                            fiatDisplay = FiatDisplay.USD_ONLY,
                            onClick = {},
                        )
                        AssetRowContent(
                            asset = assetRow(
                                Chain.LINEA, "XYZ", "Custom Token",
                                "0x1111111111111111111111111111111111111111",
                                "5000000000000000000", 18, "25",
                            ),
                            hideBalances = false,
                            fiatDisplay = FiatDisplay.USD_ONLY,
                            onClick = {},
                        )
                    }
                }
            }
        }
    }

    @Test
    fun multiChainRowsLight() {
        rows(dark = false)
        // Title-only rows: symbol title, chain in the metadata
        // line ("Avalanche · $35.00"), never a bare chain name.
        rule.onNodeWithText("AVAX").assertIsDisplayed()
        rule.onNodeWithText("Avalanche", substring = true).assertIsDisplayed()
        rule.onNodeWithText("USDC").assertIsDisplayed()
        rule.onNodeWithText("XYZ").assertIsDisplayed()
        save("vr3-rows-multichain-light.png")
    }

    @Test
    fun multiChainRowsDark() {
        rows(dark = true)
        rule.onNodeWithText("AVAX").assertIsDisplayed()
        rule.onNodeWithText("Avalanche", substring = true).assertIsDisplayed()
        save("vr3-rows-multichain-dark.png")
    }

    // ---- Rows: light-accent fallback avatars ------------------

    private fun avatars(dark: Boolean) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.size(360.dp, 200.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(24.dp),
                    ) {
                        // BNB gold and Linea cyan are the light
                        // accents whose initials the raw-accent
                        // form rendered illegible; Scroll is
                        // fill-only and falls back to onSurface.
                        TokenAvatar("BNB", 56L)
                        Spacer(Modifier.width(16.dp))
                        TokenAvatar("WETH", 59144L)
                        Spacer(Modifier.width(16.dp))
                        TokenAvatar("SCR", 534352L)
                        Spacer(Modifier.width(16.dp))
                        TokenAvatar("ETH", 1L)
                    }
                }
            }
        }
    }

    @Test
    fun lightAccentAvatarsLight() {
        avatars(dark = false)
        // The monogram is artwork: 2 glyphs, semantics cleared
        // (never a second ticker label). Pin the four discs by
        // tag; the capture carries the colour proof.
        assertEquals(
            4,
            rule.onAllNodesWithTag("token-avatar").fetchSemanticsNodes().size,
        )
        rule.onAllNodesWithTag("token-avatar")[0].assertIsDisplayed()
        save("vr3-rows-avatars-light.png")
    }

    @Test
    fun lightAccentAvatarsDark() {
        avatars(dark = true)
        assertEquals(
            4,
            rule.onAllNodesWithTag("token-avatar").fetchSemanticsNodes().size,
        )
        save("vr3-rows-avatars-dark.png")
    }

    // ---- Token page -------------------------------------------

    private val t0 = 1_764_000_000L

    private val points = (0..13).map { i ->
        ChartPoint(t0 + i * 3600L, BigDecimal(100 + i))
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
        pairBaseSymbol = "USDC",
        pairQuoteSymbol = "WETH",
        tradesH24 = 1234,
        pairCreatedAtMillis = t0 * 1000,
    )

    private val usdc = AssetRow(
        chain = Chain.BASE,
        token = null,
        symbol = "USDC",
        name = "USD Coin",
        contract = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
        rawBalance = BigInteger("1459500000"),
        decimals = 6,
        usdPrice = BigDecimal("1.00"),
        usdValue = BigDecimal("1459.50"),
    )

    // Policy-built segments: Base 60 / Ethereum 40.
    private val segments = ChainAllocationPolicy.compute(
        holdings = listOf(
            ChainAllocationPolicy.Holding(8453L, "Base", BigDecimal("60")),
            ChainAllocationPolicy.Holding(1L, "Ethereum", BigDecimal("40")),
        ),
        hideBalances = false,
    ).segments

    private fun page(
        dark: Boolean = false,
        hideBalances: Boolean = false,
        pageSegments: List<ChainAllocationPolicy.Segment> = segments,
    ) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.size(360.dp, 1400.dp)) {
                    AssetDetailContent(
                        asset = usdc,
                        history = emptyList(),
                        hideBalances = hideBalances,
                        stats = stats,
                        points = points,
                        portfolioTotalUsd = BigDecimal("5850"),
                        range = ChartRange.H24,
                        loading = false,
                        onRange = {},
                        onBack = {},
                        onSend = {},
                        onReceive = {},
                        accountScope = "Account 1",
                        allocationSegments = pageSegments,
                    )
                }
            }
        }
    }

    @Test
    fun tokenPageUsdcLight() {
        page()
        // The header: symbol line, then the network in its
        // tint chip (the G9 line, decomposed by VR-3 — the
        // branch file records the adaptation).
        rule.onNodeWithText("USDC ·").assertIsDisplayed()
        // useUnmergedTree: the chip lives inside the header's
        // clickable identity row, whose merged semantics absorb
        // it — the tag exists only in the unmerged tree (probe-
        // proven on the build machine; the merged row node carries the
        // row's text, which is why the line above matches).
        rule.onNodeWithTag("token-network-chip", useUnmergedTree = true).assertIsDisplayed()
        // The chip carries the network's name (asserted as a
        // count so an unrelated Base elsewhere on the page
        // cannot make the match ambiguous).
        assertTrue(
            rule.onAllNodesWithText("Base").fetchSemanticsNodes().isNotEmpty(),
        )
        // The position card's allocation mini-bar, this
        // chain's segment among the segments.
        rule.onNodeWithTag("token-allocation-strip").performScrollTo().assertIsDisplayed()
        assertEquals(
            2,
            rule.onAllNodesWithTag("token-allocation-segment").fetchSemanticsNodes().size,
        )
        save("vr3-token-usdc-light.png")
    }

    @Test
    fun tokenPageUsdcDark() {
        page(dark = true)
        rule.onNodeWithTag("token-network-chip", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("token-allocation-strip").performScrollTo().assertIsDisplayed()
        save("vr3-token-usdc-dark.png")
    }

    @Test
    fun tokenPageMiniBarStaysAbsentWhileBalancesHidden() {
        // Segments are handed in non-empty on purpose: the
        // content-level S1 recheck is what is under test (the
        // screen's policy suppression is VR-2's pin).
        page(hideBalances = true)
        rule.onNodeWithTag("token-network-chip", useUnmergedTree = true).assertIsDisplayed()
        // Compose the position card before claiming absence —
        // an uncomposed LazyColumn item proves nothing.
        rule.onNodeWithText("Share of portfolio").performScrollTo()
        assertEquals(
            0,
            rule.onAllNodesWithTag("token-allocation-strip").fetchSemanticsNodes().size,
        )
    }

    @Test
    fun tokenPageMiniBarStaysAbsentForASingleChainAllocation() {
        val single = ChainAllocationPolicy.compute(
            holdings = listOf(
                ChainAllocationPolicy.Holding(8453L, "Base", BigDecimal("60")),
            ),
            hideBalances = false,
        ).segments
        page(pageSegments = single)
        rule.onNodeWithText("Share of portfolio").performScrollTo()
        assertEquals(
            0,
            rule.onAllNodesWithTag("token-allocation-strip").fetchSemanticsNodes().size,
        )
    }
}
