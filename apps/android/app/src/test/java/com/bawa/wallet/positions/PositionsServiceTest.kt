package com.bawa.wallet.positions

import com.bawa.wallet.tokens.TokenInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * G29: the service's pure shaping — Aave asset rows (protocol
 * decimals, price application), Uniswap v3 positions (unit
 * conversion, in-range state, the owed-tokens exclusion from
 * value), Lido derivations, and the base-currency conversion.
 */
class PositionsServiceTest {

    private val usdc = TokenInfo(1, "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48", "USDC", "USD Coin", 6)
    private val weth = TokenInfo(1, "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2", "WETH", "Wrapped Ether", 18)

    private fun reserveData(): PositionsCodec.ReserveData = PositionsCodec.ReserveData(
        configuration = BigInteger.valueOf(8000) or (BigInteger.valueOf(6) shl 48),
        liquidityRateRay = BigInteger("32100000000000000000000000"),
        variableBorrowRateRay = BigInteger("50200000000000000000000000"),
        reserveId = 0,
        aToken = "0x98C23E9d8f34FEFb1B7BD6a91B7FF122F4e16F5c",
        stableDebtToken = "0x00000000000000000000000000000000000000a1",
        variableDebtToken = "0x00000000000000000000000000000000000000a2",
    )

    @Test
    fun claimAssetsAreAllDecodedReservesATokensInReserveOrder() {
        // P-1 adaptation (recorded): this test used to pin the
        // PR-4 set — the aTokens of only the reserves the
        // account currently supplies. The deep-level audit
        // (P-1) rejected that set: incentives accrued on a
        // reserve the account has fully exited stay claimable,
        // and a set built from current nonzero balances never
        // queried them. The set is now ALL decoded reserves'
        // aTokens, in reserve order, so the claim payload is
        // the (widened) read's own set, verbatim — including
        // the exited reserve below, whose aToken the old set
        // dropped.
        val first = usdc.contract.lowercase() to reserveData()
        val second = weth.contract.lowercase() to reserveData().copy(
            aToken = "0x00000000000000000000000000000000000000a3",
        )
        val exited = "0x00000000000000000000000000000000000000ff" to reserveData().copy(
            aToken = "0x00000000000000000000000000000000000000a4",
        )
        val assets = PositionsService.claimAssetsFor(
            reserveData = listOf(first, second, exited),
        )
        assertEquals(
            listOf(first.second.aToken, second.second.aToken, exited.second.aToken),
            assets,
        )
        assertTrue(
            PositionsService.claimAssetsFor(reserveData = emptyList()).isEmpty(),
        )
    }

    @Test
    fun exitedReserveRewardsSurfaceOnAZeroBalanceAccount() {
        // P-1: collateral + debt both zero used to return
        // ProtocolOutcome.Empty BEFORE any rewards read, so
        // claimable incentives on fully-exited reserves were
        // never surfaced. The zero-balance outcome is now
        // decided AFTER the rewards read: claimable rewards
        // make it an Ok carrying exactly those rewards (zero
        // totals, no asset rows, the read-proved claim set
        // retained for the claim gates/calldata); no rewards
        // keeps the honest Empty.
        val reward = ClaimableReward(
            contract = usdc.contract,
            symbol = "USDC",
            decimals = 6,
            rawAmount = BigInteger("1234567"),
        )
        val account = PositionsCodec.UserAccountData(
            totalCollateralBase = BigInteger.ZERO,
            totalDebtBase = BigInteger.ZERO,
            availableBorrowsBase = BigInteger.ZERO,
            liquidationThresholdBps = BigInteger.ZERO,
            ltvBps = BigInteger.ZERO,
            healthFactorRaw = BigInteger("1000000000000000000"),
        )
        val claimAssets = listOf(reserveData().aToken)
        val outcome = PositionsService.zeroBalanceOutcome(
            account = account,
            assetsKnown = true,
            claimable = listOf(reward),
            claimAssets = claimAssets,
            receiptContracts = emptyList(),
        )
        val position = (outcome as ProtocolOutcome.Ok).value
        assertEquals(listOf(reward), position.claimable)
        assertEquals(claimAssets, position.claimAssets)
        assertTrue(position.assets.isEmpty())
        assertEquals(0, BigDecimal.ZERO.compareTo(position.collateralUsd))
        assertEquals(0, BigDecimal.ZERO.compareTo(position.debtUsd))
        assertFalse(position.hasDebt)
        // The claim gates are untouched and still judge this
        // reward on the retained set: offered to a signer,
        // never in watch mode, never over an empty set.
        assertTrue(PositionsPolicy.claimOffered(reward, position.claimAssets, watchOnly = false))
        assertFalse(PositionsPolicy.claimOffered(reward, position.claimAssets, watchOnly = true))
        assertFalse(PositionsPolicy.claimOffered(reward, emptyList(), watchOnly = false))

        assertTrue(
            PositionsService.zeroBalanceOutcome(
                account = account,
                assetsKnown = true,
                claimable = emptyList(),
                claimAssets = claimAssets,
                receiptContracts = emptyList(),
            ) is ProtocolOutcome.Empty,
        )
    }

    @Test
    fun metadataMissWithholdsClaimableAmountButKeepsRawAmountForCalldata() {
        // P-2: a reward token whose metadata missed in both
        // the registry and the on-chain read is still
        // surfaced (its raw amount is the read's own figure)
        // but flagged decimalsKnown = false, so the display
        // withholds the amount instead of denominating it
        // with fabricated 18 decimals. A known token shapes
        // exactly as before, and a zero amount is not a
        // reward at all.
        val unknownContract = "0x00000000000000000000000000000000deadbeef"
        val raw = BigInteger("5000000") // e.g. 5 units at 6dp — NOT 5e-12 at 18dp
        val shaped = PositionsService.shapeClaimable(
            decoded = listOf(
                unknownContract to raw,
                usdc.contract to BigInteger("2500000"),
                weth.contract to BigInteger.ZERO,
            ),
            infos = mapOf(
                unknownContract to null,
                usdc.contract to usdc,
                weth.contract to weth,
            ),
        )
        assertEquals(2, shaped.size)
        val unknown = shaped.first { it.contract == unknownContract }
        assertFalse(unknown.decimalsKnown)
        assertEquals(raw, unknown.rawAmount)
        val known = shaped.first { it.contract == usdc.contract }
        assertTrue(known.decimalsKnown)
        assertEquals(6, known.decimals)
        assertEquals("USDC", known.symbol)

        // Claim-amount integrity: the claim calldata is built
        // from the RAW read amount and the read-proved asset
        // set — the metadata miss changes no byte of it. The
        // same calldata comes out whether the reward's
        // decimals are known or not.
        val assets = listOf(reserveData().aToken)
        val owner = "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045"
        val fromUnknown = PositionsCodec.claimRewardsCalldata(
            assets, unknown.rawAmount, owner, unknown.contract,
        )
        val fromKnown = PositionsCodec.claimRewardsCalldata(
            assets, known.rawAmount, owner, known.contract,
        )
        // The amount word in each payload is the raw amount
        // itself, 32-byte big-endian — no decimal scaling
        // anywhere in the calldata path.
        assertTrue(fromUnknown.contains("%064x".format(raw)))
        assertEquals(
            PositionsCodec.claimRewardsCalldata(assets, raw, owner, unknownContract),
            fromUnknown,
        )
        assertTrue(fromKnown.contains("%064x".format(BigInteger("2500000"))))
    }

    @Test
    fun metadataMissWithholdsUniAmountsUsdAndOwed() {
        // P-2: a Uniswap leg whose metadata missed in both
        // sources used to be denominated with a fabricated
        // 18-decimal TokenInfo — amounts, owed legs and USD
        // all rendered at 10^18. The position now withholds
        // every decimals-dependent figure: amounts null, USD
        // null, amountsKnown false (the display's owed gate),
        // and unpriced set so the total calls itself partial.
        // Existence, range and fee still read honestly.
        val position = PositionsService.shapeUniPosition(
            tokenId = BigInteger.valueOf(47),
            position = npmPosition(
                BigInteger("1000000000000000000"),
                owed0 = BigInteger("1000000000000000"),
                owed1 = BigInteger("2500000"),
            ),
            info0 = weth,
            info1 = null, // USDC leg: registry + on-chain double miss
            slot0 = slot0AtTick0(),
            price0 = BigDecimal("3000"),
            price1 = BigDecimal("1.00"),
        )
        assertFalse(position.amountsKnown)
        assertNull(position.amount0Units)
        assertNull(position.amount1Units)
        assertNull(position.usdValue)
        assertTrue(position.unpriced)
        assertTrue(position.hasLiquidity)
        assertEquals(true, position.inRange)
        assertEquals("WETH", position.token0Symbol)
        // The known-metadata control: the same position with
        // both infos present shapes fully, as before.
        val known = PositionsService.shapeUniPosition(
            tokenId = BigInteger.valueOf(47),
            position = npmPosition(BigInteger("1000000000000000000")),
            info0 = weth,
            info1 = usdc,
            slot0 = slot0AtTick0(),
            price0 = BigDecimal("3000"),
            price1 = BigDecimal("1.00"),
        )
        assertTrue(known.amountsKnown)
        assertTrue(known.amount0Units!!.signum() > 0)
        assertTrue(known.usdValue!!.signum() > 0)
    }

    @Test
    fun baseCurrencyConversion() {
        assertEquals(
            0,
            BigDecimal("5000.00").compareTo(
                PositionsService.baseToUsd(BigInteger("500000000000")),
            ),
        )
    }

    @Test
    fun shapesAaveAssetWithAndWithoutPrice() {
        val priced = PositionsService.shapeAaveAsset(
            info = usdc,
            suppliedRaw = BigInteger("1000000000"), // 1,000 USDC
            borrowedRaw = BigInteger("250000000"), // 250 USDC
            reserve = reserveData(),
            collateral = true,
            price = BigDecimal("1.00"),
        )
        assertEquals(0, BigDecimal("1000").compareTo(priced.suppliedUsd))
        assertEquals(0, BigDecimal("250").compareTo(priced.borrowedUsd))
        assertEquals(true, priced.collateral)

        val unpriced = PositionsService.shapeAaveAsset(
            info = usdc,
            suppliedRaw = BigInteger("1000000000"),
            borrowedRaw = BigInteger.ZERO,
            reserve = reserveData(),
            collateral = null,
            price = null,
        )
        assertNull(unpriced.suppliedUsd)
        assertNull(unpriced.collateral)
    }

    private fun npmPosition(
        liquidity: BigInteger,
        owed0: BigInteger = BigInteger.ZERO,
        owed1: BigInteger = BigInteger.ZERO,
    ) = PositionsCodec.NpmPosition(
        token0 = weth.contract,
        token1 = usdc.contract,
        fee = BigInteger.valueOf(3000),
        tickLower = -100,
        tickUpper = 100,
        liquidity = liquidity,
        tokensOwed0 = owed0,
        tokensOwed1 = owed1,
    )

    private fun slot0AtTick0() = PositionsCodec.Slot0(
        sqrtPriceX96 = BigInteger.ONE.shiftLeft(96),
        tick = 0,
    )

    @Test
    fun shapesInRangeUniPosition() {
        val position = PositionsService.shapeUniPosition(
            tokenId = BigInteger.valueOf(42),
            position = npmPosition(BigInteger("1000000000000000000")),
            info0 = weth,
            info1 = usdc,
            slot0 = slot0AtTick0(),
            price0 = BigDecimal("3000"),
            price1 = BigDecimal("1.00"),
        )
        assertTrue(position.hasLiquidity)
        assertEquals(true, position.inRange)
        assertTrue(position.amount0Units!!.signum() > 0)
        assertTrue(position.amount1Units!!.signum() > 0)
        assertTrue(position.usdValue!!.signum() > 0)
        assertFalse(position.unpriced)
        assertEquals("0.3%", position.feeText)
    }

    @Test
    fun owedTokensAreLabelledAndExcludedFromValue() {
        val withOwed = PositionsService.shapeUniPosition(
            tokenId = BigInteger.valueOf(43),
            position = npmPosition(
                BigInteger("1000000000000000000"),
                owed0 = BigInteger("1000000000000000"), // 0.001 WETH owed
                owed1 = BigInteger("2500000"), // 2.5 USDC owed
            ),
            info0 = weth,
            info1 = usdc,
            slot0 = slot0AtTick0(),
            price0 = BigDecimal("3000"),
            price1 = BigDecimal("1.00"),
        )
        val withoutOwed = PositionsService.shapeUniPosition(
            tokenId = BigInteger.valueOf(43),
            position = npmPosition(BigInteger("1000000000000000000")),
            info0 = weth,
            info1 = usdc,
            slot0 = slot0AtTick0(),
            price0 = BigDecimal("3000"),
            price1 = BigDecimal("1.00"),
        )
        assertEquals(0, BigDecimal("0.001").compareTo(withOwed.owed0Units))
        assertEquals(0, BigDecimal("2.5").compareTo(withOwed.owed1Units))
        // The owed amounts change nothing about the position's value.
        assertEquals(0, withOwed.usdValue!!.compareTo(withoutOwed.usdValue))
    }

    @Test
    fun unpricedLegMakesValueNullAndFlagsUnpriced() {
        val position = PositionsService.shapeUniPosition(
            tokenId = BigInteger.valueOf(44),
            position = npmPosition(BigInteger("1000000000000000000")),
            info0 = weth,
            info1 = usdc,
            slot0 = slot0AtTick0(),
            price0 = BigDecimal("3000"),
            price1 = null,
        )
        assertNull(position.usdValue)
        assertTrue(position.unpriced)
    }

    @Test
    fun zeroLiquidityAndMissingPoolState() {
        val empty = PositionsService.shapeUniPosition(
            tokenId = BigInteger.valueOf(45),
            position = npmPosition(BigInteger.ZERO),
            info0 = weth,
            info1 = usdc,
            slot0 = slot0AtTick0(),
            price0 = BigDecimal("3000"),
            price1 = BigDecimal("1.00"),
        )
        assertFalse(empty.hasLiquidity)

        val noPool = PositionsService.shapeUniPosition(
            tokenId = BigInteger.valueOf(46),
            position = npmPosition(BigInteger("1000000000000000000")),
            info0 = weth,
            info1 = usdc,
            slot0 = null,
            price0 = BigDecimal("3000"),
            price1 = BigDecimal("1.00"),
        )
        assertNull(noPool.amount0Units)
        assertNull(noPool.inRange)
        assertNull(noPool.usdValue)
        // AUD-010 adaptation (recorded): this assertion used to
        // pin the opposite — "unknown, not unpriced". The 2026-12
        // re-audit rejected that distinction: a position with
        // liquidity whose pool state couldn't be read contributes
        // nothing to the total, so the total must mark itself
        // partial through this flag; leaving it false presented
        // the total as complete while omitting a real position.
        assertTrue(noPool.unpriced)
    }

    @Test
    fun lidoDerivations() {
        val both = LidoPosition(
            stEthRaw = BigInteger("2500000000000000000"),
            wstEthRaw = BigInteger.ZERO,
            stEthPerWstEthRaw = null,
            stEthUsd = BigDecimal("7500"),
            wstEthUsd = null,
        )
        assertEquals(0, BigDecimal("7500").compareTo(both.valueUsd))
        assertFalse(both.unpriced) // the zero leg needs no price

        val unpriced = both.copy(stEthUsd = null)
        assertNull(unpriced.valueUsd)
        assertTrue(unpriced.unpriced)
    }
}
