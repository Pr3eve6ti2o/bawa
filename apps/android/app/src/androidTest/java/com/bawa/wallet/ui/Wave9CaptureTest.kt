package com.bawa.wallet.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.bawa.wallet.nonevm.CosmosDelegation
import com.bawa.wallet.positions.AaveAssetRow
import com.bawa.wallet.positions.AavePosition
import com.bawa.wallet.positions.LidoPosition
import com.bawa.wallet.positions.PositionsDeployments
import com.bawa.wallet.positions.PositionsSnapshot
import com.bawa.wallet.positions.ProtocolOutcome
import com.bawa.wallet.positions.UniPosition
import com.bawa.wallet.positions.UniPositions
import com.bawa.wallet.ui.screens.PositionExit
import com.bawa.wallet.ui.screens.PositionsContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import java.math.BigDecimal
import java.math.BigInteger
import org.junit.Rule
import org.junit.Test

/**
 * Wave9 visual captures (mega 18h): Positions full /
 * failed-partial-stale / cosmos / exit across
 * 320/360/Nord-412/600/landscape, font 1.0-2.0,
 * light/dark/night. Fixtures only, homepage untouched.
 */
class Wave9CaptureTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun snapshot(
        aaveFailed: Boolean = false,
        uniTruncated: Boolean = false,
        outOfRange: Boolean = false,
    ) = PositionsSnapshot(
        blockNumber = 21_000_000,
        readAtMillis = System.currentTimeMillis(),
        aave = if (aaveFailed) {
            ProtocolOutcome.Failed
        } else {
            ProtocolOutcome.Ok(
                AavePosition(
                    collateralUsd = BigDecimal("5000"),
                    debtUsd = BigDecimal("1000"),
                    healthFactorRaw =
                        BigInteger("1830000000000000000"),
                    hasDebt = true,
                    assets = listOf(
                        AaveAssetRow(
                            contract =
                                "0xA0b86991c6218b36c1d19D4a2e9" +
                                    "Eb0cE3606eB48",
                            symbol = "USDC",
                            name = "USD Coin",
                            decimals = 6,
                            suppliedRaw = BigInteger("5000000000"),
                            borrowedRaw = BigInteger.ZERO,
                            suppliedUsd = BigDecimal("5000"),
                            borrowedUsd = null,
                            supplyRateRay =
                                BigInteger("32100000000000000000000000"),
                            borrowRateRay =
                                BigInteger("50200000000000000000000000"),
                            collateral = true,
                        ),
                    ),
                    assetsKnown = false,
                    claimable = emptyList(),
                    claimAssets = emptyList(),
                ),
            )
        },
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
                        token0Contract =
                            "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2",
                        token1Contract =
                            "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48",
                        token0Symbol = "WETH",
                        token1Symbol = "USDC",
                        feeText = "0.3%",
                        hasLiquidity = true,
                        amount0Units = BigDecimal("0.05"),
                        amount1Units = BigDecimal("150"),
                        inRange = !outOfRange,
                        owed0Units = BigDecimal.ZERO,
                        owed1Units = BigDecimal.ZERO,
                        usdValue = BigDecimal("250"),
                        unpriced = false,
                    ),
                ),
                truncated = uniTruncated,
            ),
        ),
        trackedWrappers =
            listOf(PositionsDeployments.STETH.lowercase()),
    )

    private fun cosmos() = CosmosStakingUi(
        accountIndex = 0,
        loading = false,
        chains = listOf(
            CosmosStakingChainUi(
                kind = "ATOM", name = "Cosmos Hub",
                symbol = "ATOM", decimals = 6,
                delegations = listOf(
                    CosmosDelegation(
                        "cosmosvaloper1qphf0ferqcch0jca9hlqfm3x" +
                            "0eds3dpkcvpafp",
                        BigInteger("999908"),
                    ),
                ),
                rewardsRaw = BigDecimal("215316"),
                failed = false,
            ),
            CosmosStakingChainUi(
                kind = "OSMO", name = "Osmosis", symbol = "OSMO",
                decimals = 6, delegations = emptyList(),
                rewardsRaw = BigDecimal.ZERO, failed = true,
            ),
        ),
    )

    private fun phone(
        dark: Boolean = false,
        night: Boolean = false,
        width: Int = 412,
        height: Int = 1400,
        fontScale: Float = 1f,
        content: @Composable () -> Unit,
    ) {
        rule.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(2f, fontScale),
                LocalAnimatorScale provides 1f,
            ) {
                BawaWalletTheme(
                    darkTheme = dark,
                    nightTheme = night,
                ) {
                    Surface(
                        modifier = Modifier.size(width.dp, height.dp),
                    ) { content() }
                }
            }
        }
    }

    @Composable
    private fun positions(
        snap: PositionsSnapshot?,
        stale: Boolean = false,
        withCosmos: Boolean = false,
        withExit: Boolean = false,
    ) {
        PositionsContent(
            snapshot = snap,
            loading = false,
            stale = stale,
            cosmosStaking = if (withCosmos) cosmos() else null,
            hideBalances = false,
            fiatDisplay = FiatDisplay.USD_ONLY,
            onBack = {},
            onRetry = {},
            exits = if (withExit) {
                listOf(
                    PositionExit(
                        labelKey = "Withdraw all USDC from Aave",
                        target = PositionsDeployments.AAVE_V3_POOL,
                        calldataHex = "0x",
                    ),
                )
            } else {
                emptyList()
            },
            cosmosActionsEnabled = withCosmos,
        )
    }

    @Test
    fun fullNordLight() {
        phone { positions(snapshot()) }
        save("wave9-positions-nord-light.png")
    }

    @Test
    fun fullDark320Font13() {
        phone(dark = true, width = 320, height = 1600, fontScale = 1.3f) {
            positions(snapshot(outOfRange = true, uniTruncated = true))
        }
        save("wave9-positions-dark-320-font13.png")
    }

    @Test
    fun failedStale360Font20() {
        phone(width = 360, height = 1600, fontScale = 2f) {
            positions(snapshot(aaveFailed = true), stale = true)
        }
        save("wave9-positions-failed-stale-360-font20.png")
    }

    @Test
    fun cosmosNight600() {
        phone(dark = true, night = true, width = 600, height = 1400) {
            positions(snapshot(), withCosmos = true)
        }
        save("wave9-positions-cosmos-night-600.png")
    }

    @Test
    fun exitDark320() {
        phone(dark = true, width = 320, height = 1600) {
            positions(snapshot(), withExit = true)
        }
        save("wave9-positions-exit-dark-320.png")
    }

    @Test
    fun landscape800x360() {
        phone(width = 800, height = 360) { positions(snapshot()) }
        save("wave9-positions-landscape.png")
    }
}
