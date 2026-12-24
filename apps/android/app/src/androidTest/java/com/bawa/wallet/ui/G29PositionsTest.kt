package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onRoot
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
 * G29: the Positions screen's states — the full snapshot
 * (net total, health-factor words), the withheld total when
 * Aave couldn't be checked, the all-empty state (empty is not
 * failed), a near-liquidation factor, and S1 masking.
 *
 * VU7 adaptations (recorded in branches/VU7a-positions-sleek.md):
 * the coverage line and the count-once paragraph no longer
 * render on the surface — the tests now assert the chips stand
 * for them and the paragraphs are absent here; the verbatim
 * texts are asserted in the Coverage sheet by
 * VU7PositionsSleekTest.
 */
class G29PositionsTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun aavePosition(
        healthFactor: BigInteger = BigInteger("1830000000000000000"),
        claimable: List<com.bawa.wallet.positions.ClaimableReward> = emptyList(),
        claimAssets: List<String> = emptyList(),
    ) =
        AavePosition(
            collateralUsd = BigDecimal("5000"),
            debtUsd = BigDecimal("1000"),
            healthFactorRaw = healthFactor,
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
            claimable = claimable,
            claimAssets = claimAssets,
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

    private fun content(
        snapshot: PositionsSnapshot?,
        hideBalances: Boolean = false,
        watchOnly: Boolean = false,
        darkTheme: Boolean = false,
        confirmingReward: com.bawa.wallet.positions.ClaimableReward? = null,
        claimFeeText: String? = null,
        claimPrepareError: String? = null,
    ) {
        rule.setContent {
            BawaWalletTheme(darkTheme = darkTheme) {
                Surface(modifier = Modifier.size(360.dp, 1600.dp)) {
                    PositionsContent(
                        snapshot = snapshot,
                        loading = false,
                        hideBalances = hideBalances,
                        fiatDisplay = FiatDisplay.USD_ONLY,
                        onBack = {},
                        onRetry = {},
                        watchOnly = watchOnly,
                        confirmingReward = confirmingReward,
                        claimFeeText = claimFeeText,
                        claimPrepareError = claimPrepareError,
                    )
                }
            }
        }
    }

    @Test
    fun fullSnapshotRendersTotalHealthAndCountOnce() {
        content(fullSnapshot())
        // VU7: the coverage paragraph moved into the Coverage
        // sheet; the chip stands for it on the surface.
        assertEquals(
            0,
            rule.onAllNodesWithText(PositionsPolicy.COVERAGE_LINE)
                .fetchSemanticsNodes().size,
        )
        // 4,000 Aave net + 7,500 Lido + 250 Uniswap.
        rule.onNodeWithTag("positions-total").assertIsDisplayed()
        rule.onNodeWithText("$11,750.00").assertIsDisplayed()
        // C3: health number + verdict words split (Step 3
        // anatomy); the combined line is the alert's form.
        rule.onNodeWithText("Above liquidation threshold", substring = true)
            .performScrollTo().assertIsDisplayed()
        // VU7: the count-once paragraph likewise moved to
        // the sheet. DU-7: its chip is deleted as a surface
        // element — the notice is the sheet's own section,
        // and the single "What's included" chip opens it.
        rule.onNodeWithTag("positions-countonce-chip").assertDoesNotExist()
        assertEquals(
            0,
            rule.onAllNodesWithText(
                "stETH also appear as tokens in this wallet",
                substring = true,
            ).fetchSemanticsNodes().size,
        )
        rule.onNodeWithText("In range", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Claimable incentives", substring = true)
            .assertDoesNotExist()
        rule.onNodeWithTag("positions-coverage-chip")
            .performScrollTo().assertIsDisplayed()
        save("g29-positions.png")
    }

    @Test
    fun aaveFailureWithholdsTheTotal() {
        val snapshot = fullSnapshot().copy(
            aave = ProtocolOutcome.Failed,
            trackedWrappers = emptyList(),
        )
        content(snapshot)
        rule.onNodeWithText("Total unavailable", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Couldn't check Aave v3").assertIsDisplayed()
        rule.onNodeWithTag("positions-retry-aave").assertIsDisplayed()
        // No net figure is printed anywhere while debt may be missing.
        assertEquals(
            0,
            rule.onAllNodesWithText("$11750.00").fetchSemanticsNodes().size,
        )
        save("g29-positions-aave-failed.png")
    }

    @Test
    fun allEmptyIsNotAFailure() {
        val snapshot = PositionsSnapshot(
            blockNumber = 21_000_000,
            readAtMillis = System.currentTimeMillis(),
            aave = ProtocolOutcome.Empty,
            lido = ProtocolOutcome.Empty,
            uniswap = ProtocolOutcome.Empty,
            trackedWrappers = emptyList(),
        )
        content(snapshot)
        rule.onNodeWithText(PositionsPolicy.EMPTY_LINE).assertIsDisplayed()
        // VU7: the coverage line used to appear twice on this
        // surface (above the list and in the empty state); it
        // now lives only in the Coverage sheet, behind the chip.
        rule.onNodeWithTag("positions-coverage-chip").assertIsDisplayed()
        assertEquals(
            0,
            rule.onAllNodesWithText(PositionsPolicy.COVERAGE_LINE).fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            rule.onAllNodesWithText("Couldn't check", substring = true)
                .fetchSemanticsNodes().size,
        )
        save("g29-positions-empty.png")
    }

    @Test
    fun nearLiquidationWords() {
        val snapshot = fullSnapshot().copy(
            aave = ProtocolOutcome.Ok(aavePosition(BigInteger("1050000000000000000"))),
        )
        content(snapshot)
        // PR-4 adaptation (recorded in branches/PR-4-positions-
        // collectibles.md): the NEAR health line now renders
        // TWICE by design — the health-first alert ahead of
        // the total (tag positions-health-alert) and the Aave
        // section's own Health factor row — so the single-node
        // lookup is replaced by the tag assertion plus the
        // exact two-node count. The wording assertion itself
        // is unchanged and now covers both renderings.
        rule.onNodeWithTag("positions-health-alert").assertIsDisplayed()
        // Alert carries the combined line; the Aave row
        // carries number + words split.
        assertEquals(
            1,
            rule.onAllNodesWithText("1.05 · Near liquidation", substring = true)
                .fetchSemanticsNodes().size,
        )
        assertEquals(
            2,
            rule.onAllNodesWithText("Near liquidation", substring = true)
                .fetchSemanticsNodes().size,
        )
        save("pr4-health-alert-near-light.png")
    }

    @Test
    fun healthAlertNearRendersInDark() {
        // PR-4 capture leg: the same NEAR fixture in dark —
        // the alert stands ahead of the total in both themes.
        val snapshot = fullSnapshot().copy(
            aave = ProtocolOutcome.Ok(aavePosition(BigInteger("1050000000000000000"))),
        )
        content(snapshot, darkTheme = true)
        rule.onNodeWithTag("positions-health-alert").assertIsDisplayed()
        save("pr4-health-alert-near-dark.png")
    }

    @Test
    fun claimConfirmingStateShowsFeeAndEnablesConfirm() {
        // PR-4 claim drive, fixture level (the branch file's
        // honest drive): the confirming state with a prepared
        // fee renders the fee row and Confirm ENABLES — the
        // claimConfirmEnabled matrix at the surface.
        content(
            claimSnapshot(withAssets = true),
            confirmingReward = claimReward,
            claimFeeText = "0.0042 ETH",
        )
        rule.onNodeWithText("Network fee (up to)").assertExists()
        rule.onNodeWithText("0.0042 ETH").assertExists()
        rule.onNodeWithTag("positions-claim-confirm").assertIsEnabled()
        save("pr4-claim-confirming.png")
    }

    @Test
    fun claimPrepareErrorKeepsConfirmDisabled() {
        // The failed-prepare state: the reason stands in the
        // row, Try again is offered, and Confirm can never
        // sign blind (claimConfirmEnabled false without a fee).
        content(
            claimSnapshot(withAssets = true),
            confirmingReward = claimReward,
            claimPrepareError = "Simulation failed (contract call reverts): execution reverted",
        )
        rule.onNodeWithText("Simulation failed", substring = true).assertExists()
        rule.onNodeWithTag("positions-claim-confirm").assertIsNotEnabled()
        rule.onNodeWithTag("positions-claim-retry").assertExists()
        save("pr4-claim-prepare-error.png")
    }

    @Test
    fun healthAlertAbsentWhenAboveBand() {
        // PR-4: at the shipped fixture's 1.83 (ABOVE) the
        // health line renders ONCE — the Aave section's own
        // row — and no alert stands ahead of the total.
        content(fullSnapshot())
        assertEquals(
            0,
            rule.onAllNodesWithText("1.83 · Above liquidation threshold", substring = true)
                .fetchSemanticsNodes().size,
        )
        rule.onNodeWithText("Above liquidation threshold", substring = true)
            .performScrollTo().assertIsDisplayed()
    }

    // PR-4 claim legs. VM-verification repair (recorded in
    // branches/PR-4-positions-collectibles.md): the batch
    // file's own flagged risk landed — one @Test cannot call
    // setContent three times ("Cannot call setContent twice
    // per test"), so the three compositions of the original
    // single test stand as three tests. Assertions are the
    // original ones, unchanged, one composition each.
    private val claimReward = com.bawa.wallet.positions.ClaimableReward(
        contract = "0x00000000000000000000000000000000000000aa",
        symbol = "AAVE",
        decimals = 18,
        rawAmount = BigInteger("1000000000000000000"),
    )

    private fun claimSnapshot(withAssets: Boolean) = fullSnapshot().copy(
        aave = ProtocolOutcome.Ok(
            aavePosition(
                claimable = listOf(claimReward),
                claimAssets = if (withAssets) {
                    listOf("0x00000000000000000000000000000000000000bb")
                } else {
                    emptyList()
                },
            ),
        ),
    )

    @Test
    fun claimButtonOfferedWithAssetsAndSignableAccount() {
        // PR-4: the claim action renders only when the read
        // retained its asset set AND the account can sign.
        content(claimSnapshot(withAssets = true))
        rule.onNodeWithTag("positions-claim-AAVE").assertIsDisplayed()
        save("pr4-claim-offered.png")
    }

    @Test
    fun claimButtonWithheldWithoutRetainedAssets() {
        // No retained asset set: the row stands, the action
        // does not — there is no honest payload to prepare.
        content(claimSnapshot(withAssets = false))
        assertEquals(
            0,
            rule.onAllNodesWithText("Claim").fetchSemanticsNodes().size,
        )
    }

    @Test
    fun claimButtonWithheldInWatchMode() {
        // Watch mode: readable, never offered.
        content(claimSnapshot(withAssets = true), watchOnly = true)
        assertEquals(
            0,
            rule.onAllNodesWithText("Claim").fetchSemanticsNodes().size,
        )
    }

    @Test
    fun maskedSnapshotHidesFigures() {
        content(fullSnapshot(), hideBalances = true)
        assertEquals(
            0,
            rule.onAllNodesWithText("$11750.00").fetchSemanticsNodes().size,
        )
        assertTrue(
            rule.onAllNodesWithText("••••").fetchSemanticsNodes().isNotEmpty(),
        )
        save("g29-positions-masked.png")
    }
}
