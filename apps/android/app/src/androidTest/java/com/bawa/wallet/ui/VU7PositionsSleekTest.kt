package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.bawa.wallet.positions.AaveAssetRow
import com.bawa.wallet.positions.AavePosition
import com.bawa.wallet.positions.LidoPosition
import com.bawa.wallet.positions.PositionsDeployments
import com.bawa.wallet.positions.PositionsPolicy
import com.bawa.wallet.positions.PositionsSnapshot
import com.bawa.wallet.positions.ProtocolOutcome
import com.bawa.wallet.positions.UniPosition
import com.bawa.wallet.positions.UniPositions
import com.bawa.wallet.ui.screens.PositionsContent
import com.bawa.wallet.ui.screens.PositionsCoverageSheetContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.BigInteger

/**
 * VU7a: the Positions declutter — the surface is figures and
 * chips (no disclosure paragraph renders on it), and every
 * paragraph the G29 screen carried is asserted verbatim in
 * the Coverage sheet, one tap from the chip. Light + dark
 * captures prove the decluttered surface.
 */
class VU7PositionsSleekTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) {
        // An open sheet adds a second root: capture the topmost
        // (the sheet itself) instead of failing onRoot()'s
        // exactly-one check (VM verification fix, recorded).
        val roots = rule.onAllNodes(isRoot()).fetchSemanticsNodes()
        val bitmap = if (roots.size > 1) {
            rule.onAllNodes(isRoot())[roots.size - 1].captureToImage().asAndroidBitmap()
        } else {
            rule.onRoot().captureToImage().asAndroidBitmap()
        }
        val dir = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        FileOutputStream(File(dir, name)).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun aavePosition() = AavePosition(
        collateralUsd = BigDecimal("5000"),
        debtUsd = BigDecimal("1000"),
        healthFactorRaw = BigInteger("1830000000000000000"),
        hasDebt = true,
        assets = listOf(
            AaveAssetRow(
                contract = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48",
                symbol = "USDC",
                name = "USD Coin",
                decimals = 6,
                suppliedRaw = BigInteger("5000000000"),
                borrowedRaw = BigInteger.ZERO,
                suppliedUsd = BigDecimal("5000"),
                borrowedUsd = null,
                supplyRateRay = BigInteger("32100000000000000000000000"),
                borrowRateRay = BigInteger("50200000000000000000000000"),
                collateral = true,
            ),
        ),
        assetsKnown = true,
        claimable = emptyList(),
    )

    private fun fullSnapshot() = PositionsSnapshot(
        blockNumber = 21_000_000,
        readAtMillis = System.currentTimeMillis(),
        aave = ProtocolOutcome.Ok(aavePosition()),
        lido = ProtocolOutcome.Ok(
            LidoPosition(
                stEthRaw = BigInteger("2500000000000000000"),
                wstEthRaw = BigInteger.ZERO,
                stEthPerWstEthRaw = null,
                stEthUsd = BigDecimal("7500"),
                wstEthUsd = null,
            ),
        ),
        uniswap = ProtocolOutcome.Ok(
            UniPositions(
                positions = listOf(
                    UniPosition(
                        tokenId = BigInteger.valueOf(42),
                        token0Contract = "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2",
                        token1Contract = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48",
                        token0Symbol = "WETH",
                        token1Symbol = "USDC",
                        feeText = "0.3%",
                        hasLiquidity = true,
                        amount0Units = BigDecimal("0.05"),
                        amount1Units = BigDecimal("150"),
                        inRange = true,
                        owed0Units = BigDecimal.ZERO,
                        owed1Units = BigDecimal.ZERO,
                        usdValue = BigDecimal("250"),
                        unpriced = false,
                    ),
                ),
                truncated = false,
            ),
        ),
        trackedWrappers = listOf(PositionsDeployments.STETH.lowercase()),
    )

    private fun content(snapshot: PositionsSnapshot, dark: Boolean = false) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.size(360.dp, 1600.dp)) {
                    PositionsContent(
                        snapshot = snapshot,
                        loading = false,
                        hideBalances = false,
                        fiatDisplay = FiatDisplay.USD_ONLY,
                        onBack = {},
                        onRetry = {},
                    )
                }
            }
        }
    }

    private fun paragraphCount(text: String, substring: Boolean = false): Int =
        rule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().size

    @Test
    fun sleekSurfaceLight() {
        content(fullSnapshot())
        // The figures lead; the disclosures are chips, not paragraphs.
        rule.onNodeWithTag("positions-total").assertIsDisplayed()
        rule.onNodeWithText("$11750.00").assertIsDisplayed()
        rule.onNodeWithTag("positions-coverage-chip").assertIsDisplayed()
        // DU-7: the chip's surface word is "What's included",
        // and the count-once chip is gone (its notice is the
        // sheet's own section now).
        rule.onNodeWithText("What's included").assertIsDisplayed()
        rule.onNodeWithTag("positions-countonce-chip").assertDoesNotExist()
        // None of the four moved paragraphs renders on the surface.
        assertEquals(0, paragraphCount(PositionsPolicy.COVERAGE_LINE))
        assertEquals(0, paragraphCount(PositionsPolicy.INCENTIVES_EXCLUSION_LINE))
        assertEquals(0, paragraphCount(PositionsPolicy.LIDO_EXPLAINER))
        assertEquals(
            0,
            paragraphCount("also appear as tokens in this wallet", substring = true),
        )
        save("vu7-positions-light.png")
    }

    @Test
    fun sleekSurfaceDark() {
        content(fullSnapshot(), dark = true)
        rule.onNodeWithTag("positions-total").assertIsDisplayed()
        rule.onNodeWithTag("positions-coverage-chip").assertIsDisplayed()
        assertEquals(0, paragraphCount(PositionsPolicy.COVERAGE_LINE))
        save("vu7-positions-dark.png")
    }

    @Test
    fun coverageSheetCarriesEveryFactVerbatim() {
        content(fullSnapshot())
        rule.onNodeWithTag("positions-coverage-chip").performClick()
        // The sheet's enter animation must settle before the
        // in-sheet texts count as displayed (VM verification
        // diagnosis: bounds are fully on-screen once settled;
        // asserting mid-animation fails on the popup window).
        rule.waitUntil(timeoutMillis = 5_000) {
            try {
                rule.onNodeWithText(PositionsPolicy.COVERAGE_LINE).assertIsDisplayed()
                true
            } catch (e: AssertionError) {
                false
            }
        }
        rule.onNodeWithTag("positions-coverage-sheet").assertExists()
        rule.onNodeWithText(PositionsPolicy.COVERAGE_LINE).assertIsDisplayed()
        rule.onNodeWithText(PositionsPolicy.INCENTIVES_EXCLUSION_LINE).assertIsDisplayed()
        rule.onNodeWithText(
            PositionsPolicy.countOnceNotice(listOf("stETH")),
        ).assertIsDisplayed()
        // The sheet's column is taller than the sheet window: the
        // Lido section sits below the fold. Expand/scroll the sheet
        // with the user's own gesture, then wait for the settle.
        rule.onNodeWithTag("positions-coverage-sheet")
            .performTouchInput {
                down(center)
                moveBy(androidx.compose.ui.geometry.Offset(0f, -500f))
                up()
            }
        rule.waitUntil(timeoutMillis = 5_000) {
            try {
                rule.onNodeWithText(PositionsPolicy.LIDO_EXPLAINER).assertIsDisplayed()
                true
            } catch (e: AssertionError) {
                false
            }
        }
        rule.onNodeWithText(PositionsPolicy.LIDO_EXPLAINER).assertIsDisplayed()
        save("vu7-positions-coverage-sheet.png")
    }

    @Test
    fun coverageSheetContentHostsDirectly() {
        // The G3 pattern: the sheet's content pinned on its own,
        // independent of the sheet window's capture behaviour.
        val snapshot = fullSnapshot()
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1200.dp)) {
                    PositionsCoverageSheetContent(
                        snapshot = snapshot,
                        countOnceNames = listOf("stETH"),
                    )
                }
            }
        }
        rule.onNodeWithText(PositionsPolicy.COVERAGE_LINE).assertIsDisplayed()
        rule.onNodeWithText(PositionsPolicy.INCENTIVES_EXCLUSION_LINE).assertIsDisplayed()
        rule.onNodeWithText(PositionsPolicy.LIDO_EXPLAINER).assertIsDisplayed()
        // All three protocols read OK in the fixture: three
        // "Position" state rows in the sheet's table.
        assertEquals(
            3,
            rule.onAllNodesWithText("Position").fetchSemanticsNodes().size,
        )
        rule.onNodeWithText(PositionsPolicy.countOnceNotice(listOf("stETH")))
            .assertIsDisplayed()
    }

    @Test
    fun failedStateStaysExplicitButCompact() {
        val snapshot = fullSnapshot().copy(
            aave = ProtocolOutcome.Failed,
            trackedWrappers = emptyList(),
        )
        content(snapshot)
        rule.onNodeWithText("What's included · Couldn't check").assertIsDisplayed()
        rule.onNodeWithText("Couldn't check Aave v3").assertIsDisplayed()
        rule.onNodeWithText("Total unavailable", substring = true).assertIsDisplayed()
        rule.onNodeWithTag("positions-retry-aave").assertIsDisplayed()
        save("vu7-positions-failed-light.png")
    }

    @Test
    fun partialTotalIsAChipNotAParagraph() {
        // A held Lido leg with no price: partial, nothing failed.
        val snapshot = fullSnapshot().copy(
            lido = ProtocolOutcome.Ok(
                LidoPosition(
                    stEthRaw = BigInteger("2500000000000000000"),
                    wstEthRaw = BigInteger.ZERO,
                    stEthPerWstEthRaw = null,
                    stEthUsd = null,
                    wstEthUsd = null,
                ),
            ),
        )
        content(snapshot)
        rule.onNodeWithTag("positions-partial-chip").assertIsDisplayed()
        rule.onNodeWithText(PositionsPolicy.PARTIAL_LINE).assertIsDisplayed()
        rule.onNodeWithText("What's included · Partial estimate").assertIsDisplayed()
        save("vu7-positions-partial-light.png")
    }
}
