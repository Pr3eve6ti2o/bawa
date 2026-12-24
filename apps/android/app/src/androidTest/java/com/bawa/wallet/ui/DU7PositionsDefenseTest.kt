package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.test.performScrollTo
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
import com.bawa.wallet.ui.screens.DefenseDetailSheetContent
import com.bawa.wallet.ui.screens.DefenseReportContent
import com.bawa.wallet.ui.screens.PositionsContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.BigInteger

/**
 * DU-7: Positions + Defense, the plain-language pass.
 * Positions: the single "What's included" chip (the
 * count-once chip is gone — its notice is the sheet's own
 * section), the unified protocol headers, and the read
 * line split (block number only in the sheet). Defense:
 * the two groups, the glossary titles, "Checked live",
 * and the sheet's technical-name line — with every detail
 * text asserted verbatim (the rename never touches them).
 *
 * VM-verification fix (recorded): the positions fixtures
 * and the sheet/detail assertions were written against
 * invented model types and paraphrased strings; they are
 * rewritten here against the shipped positions model (the
 * VU7a fixture set) and the policy's own verbatim texts.
 */
class DU7PositionsDefenseTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) {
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

    // ---- Positions fixtures (the VU7a set, real model) ----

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

    private fun positions(dark: Boolean = false) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.size(360.dp, 1600.dp)) {
                    PositionsContent(
                        snapshot = fullSnapshot(),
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

    @Test
    fun positionsSurfaceIsOneChipAndUnifiedHeadersLight() {
        positions()
        rule.onNodeWithText("TOTAL", ignoreCase = true).assertIsDisplayed()
        // Step 3: hero figure grouped ($11,750.00).
        rule.onNodeWithText("$11,750.00").assertIsDisplayed()
        rule.onNodeWithTag("positions-countonce-chip").assertDoesNotExist()
        rule.onNodeWithText("Aave v3").assertIsDisplayed()
        save("du7-positions-light.png")
        // Below the fold at phone height: scroll each into
        // view before asserting it displayed.
        rule.onNodeWithText("Lido").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Uniswap v3").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("What's included").performScrollTo().assertIsDisplayed()
        // The surface read line carries no block number;
        // that fact lives in the sheet.
        assertEquals(
            0,
            rule.onAllNodesWithText("Ethereum block", substring = true)
                .fetchSemanticsNodes().size,
        )
    }

    @Test
    fun positionsSheetKeepsCoverageVerbatimAndTheBlock() {
        positions()
        rule.onNodeWithTag("positions-coverage-chip").performClick()
        // "What's included" now matches twice (chip + sheet
        // title), so the wait keys on a sheet-only line: the
        // coverage line itself, verbatim from the policy.
        rule.waitUntil(timeoutMillis = 5_000) {
            try {
                rule.onNodeWithText(PositionsPolicy.COVERAGE_LINE).assertIsDisplayed()
                true
            } catch (e: AssertionError) {
                false
            }
        }
        rule.onNodeWithText(PositionsPolicy.COVERAGE_LINE).assertIsDisplayed()
        rule.onNodeWithText(
            PositionsPolicy.countOnceNotice(listOf("stETH")),
        ).assertIsDisplayed()
        // The read line (with the block number) sits at the
        // foot of the sheet's column: scroll the sheet with
        // the user's own gesture, then wait for the settle
        // (the VU7 pattern).
        rule.onNodeWithTag("positions-coverage-sheet")
            .performTouchInput {
                down(center)
                moveBy(androidx.compose.ui.geometry.Offset(0f, -500f))
                up()
            }
        rule.waitUntil(timeoutMillis = 5_000) {
            try {
                rule.onNodeWithText("Ethereum block 21000000", substring = true)
                    .assertIsDisplayed()
                true
            } catch (e: AssertionError) {
                false
            }
        }
        rule.onNodeWithText("Ethereum block 21000000", substring = true)
            .assertIsDisplayed()
        save("du7-positions-sheet-light.png")
    }

    @Test
    fun positionsDark() {
        positions(dark = true)
        rule.onNodeWithText("$11,750.00").assertIsDisplayed()
        save("du7-positions-dark.png")
        rule.onNodeWithText("What's included").performScrollTo().assertIsDisplayed()
    }

    // ---- Defense ----

    private fun defenseRows() = DefensePolicy.rows(
        screeningOn = true,
        calldataOn = true,
        relationshipOn = true,
        ceilingPct = 30,
        gateSend = false,
        gateSwap = false,
        gateReveal = false,
        lastScreen = null,
    )

    private fun defense(dark: Boolean = false) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.size(360.dp, 1400.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        DefenseReportContent(rows = defenseRows())
                    }
                }
            }
        }
    }

    @Test
    fun defenseGroupsPlainTitlesAndRenderOrderLight() {
        var clicked: DefensePolicy.Row? = null
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1400.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        DefenseReportContent(
                            rows = defenseRows(),
                            onRowClick = { clicked = it },
                        )
                    }
                }
            }
        }
        rule.onNodeWithText("Before you sign", ignoreCase = true).assertIsDisplayed()
        rule.onNodeWithText("Records", ignoreCase = true).assertIsDisplayed()
        rule.onNodeWithText("Address & token checks").assertIsDisplayed()
        rule.onNodeWithText("Swap instruction check").assertIsDisplayed()
        rule.onNodeWithText("Sent before").assertIsDisplayed()
        rule.onNodeWithText("Price limit").assertIsDisplayed()
        rule.onNodeWithText("First-time warnings").assertIsDisplayed()
        rule.onNodeWithText("Permissions for tokens").assertIsDisplayed()
        rule.onNodeWithText("Address allowlist").assertIsDisplayed()
        rule.onNodeWithText("Checked live").assertIsDisplayed()
        save("du7-defense-light.png")
        // Render order: the allowlist row is the fifth row
        // (it groups with the before-you-sign checks).
        rule.onNodeWithTag("defense-row-4").performClick()
        assertEquals("Address allowlist", clicked?.title)
        rule.onNodeWithTag("defense-row-5").performClick()
        assertEquals("First-time warnings", clicked?.title)
    }

    @Test
    fun defenseSheetNamesTheTechnicalTermVerbatimDetail() {
        val row = defenseRows().first { it.title == "Address & token checks" }
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 900.dp)) {
                    DefenseDetailSheetContent(row = row)
                }
            }
        }
        rule.onNodeWithText("Address & token checks").assertIsDisplayed()
        rule.onNodeWithText("Token & recipient screening").assertIsDisplayed()
        // The detail text is G5's, byte-identical — here the
        // no-screen-run wording, asserted whole.
        rule.onNodeWithText(
            "Last result: no screen has run yet. A screen runs when you prepare a send.",
        ).assertIsDisplayed()
        save("du7-defense-sheet-light.png")
    }

    @Test
    fun defenseDark() {
        defense(dark = true)
        rule.onNodeWithText("Address & token checks").assertIsDisplayed()
        rule.onNodeWithText("Checked live").assertIsDisplayed()
        save("du7-defense-dark.png")
    }
}
