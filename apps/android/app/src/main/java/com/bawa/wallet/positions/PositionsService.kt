package com.bawa.wallet.positions

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Hex
import com.bawa.wallet.chains.Multicall3
import com.bawa.wallet.chains.RpcClient
import com.bawa.wallet.tokens.TokenInfo
import com.bawa.wallet.tokens.TokenMetadata
import com.bawa.wallet.tokens.TokenRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.math.BigDecimal
import java.math.BigInteger

/**
 * One protocol's load outcome. Empty (the reads succeeded and
 * found nothing) and Failed (a read could not be completed) are
 * different states end to end — the GPT-04 §3 rule that a
 * failed read is never rendered as $0 or as "no positions".
 */
sealed interface ProtocolOutcome<out T> {
    data class Ok<T>(val value: T) : ProtocolOutcome<T>
    data object Empty : ProtocolOutcome<Nothing>
    data object Failed : ProtocolOutcome<Nothing>
}

/** One Aave reserve the account actually uses. Amounts are raw units. */
data class AaveAssetRow(
    val contract: String,
    val symbol: String,
    val name: String,
    val decimals: Int,
    val suppliedRaw: BigInteger,
    val borrowedRaw: BigInteger,
    val suppliedUsd: BigDecimal?,
    val borrowedUsd: BigDecimal?,
    val supplyRateRay: BigInteger,
    val borrowRateRay: BigInteger,
    /** Null when the user-configuration read failed — the tag is omitted, never guessed. */
    val collateral: Boolean?,
)

/** One claimable Aave incentive (shown only when its read succeeded; never in totals). */
data class ClaimableReward(
    val contract: String,
    val symbol: String,
    val decimals: Int,
    val rawAmount: BigInteger,
    /**
     * P-2 (deep-level nft/positions): false when the reward
     * token's metadata missed in BOTH the registry and the
     * on-chain read, so [decimals] is the placeholder fallback
     * and must NOT be used to denominate [rawAmount] on screen
     * — the display withholds the amount instead. [rawAmount]
     * itself is the raw read amount and is unaffected: the
     * claim calldata is built from it verbatim, exactly as
     * before.
     */
    val decimalsKnown: Boolean = true,
)

data class AavePosition(
    /** The Pool's own base-currency (USD, 8dp) accounting — the protocol's figures. */
    val collateralUsd: BigDecimal,
    val debtUsd: BigDecimal,
    val healthFactorRaw: BigInteger,
    val hasDebt: Boolean,
    val assets: List<AaveAssetRow>,
    /** False when the reserves list could not be read: totals are real, detail is not. */
    val assetsKnown: Boolean,
    val claimable: List<ClaimableReward>,
    /**
     * PR-4: the incentivised asset set (aToken addresses)
     * the claimable read covered — retained because the
     * claim call is built over exactly this set: a claim
     * prepared over any other asset list would not be the
     * claim the read proved. Empty when no reserve the
     * account supplies carries incentives.
     */
    val claimAssets: List<String> = emptyList(),
    /**
     * AUD-027: the Aave receipt/debt token contracts this load
     * discovered (aToken, variable- and stable-debt token of
     * every decoded reserve, lowercase). They are discovered at
     * read time, so the static POSITION_CONTRACTS set can never
     * name them; the snapshot's count-once computation
     * intersects this list with the tracked tokens so the
     * notice covers Aave legs too.
     */
    val receiptContracts: List<String> = emptyList(),
) {
    val netUsd: BigDecimal get() = collateralUsd - debtUsd
}

data class LidoPosition(
    val stEthRaw: BigInteger,
    val wstEthRaw: BigInteger,
    /** stETH per 1 wstETH, raw (10^18 scale); null when that read failed. */
    val stEthPerWstEthRaw: BigInteger?,
    val stEthUsd: BigDecimal?,
    val wstEthUsd: BigDecimal?,
) {
    val valueUsd: BigDecimal?
        get() = if (stEthUsd == null && wstEthUsd == null) null else
            (stEthUsd ?: BigDecimal.ZERO) + (wstEthUsd ?: BigDecimal.ZERO)

    /** A held leg with no price — the total must call itself partial. */
    val unpriced: Boolean
        get() = (stEthRaw.signum() > 0 && stEthUsd == null) ||
            (wstEthRaw.signum() > 0 && wstEthUsd == null)
}

data class UniPosition(
    val tokenId: BigInteger,
    val token0Contract: String,
    val token1Contract: String,
    val token0Symbol: String,
    val token1Symbol: String,
    val feeText: String,
    val hasLiquidity: Boolean,
    /** Null when the pool state could not be read — existence is proven, amounts are not. */
    val amount0Units: BigDecimal?,
    val amount1Units: BigDecimal?,
    val inRange: Boolean?,
    /** Stored owed amounts, labelled "Owed tokens" and excluded from [usdValue]. */
    val owed0Units: BigDecimal,
    val owed1Units: BigDecimal,
    val usdValue: BigDecimal?,
    val unpriced: Boolean,
    /**
     * P-2 (deep-level nft/positions): false when either leg's
     * token metadata missed in BOTH the registry and the
     * on-chain read. The amounts/USD above are then withheld
     * (null) rather than denominated with fabricated decimals,
     * the owed legs are withheld by the display on this flag,
     * and [unpriced] marks the total partial — the module's
     * totals-withholding discipline, applied per position.
     */
    val amountsKnown: Boolean = true,
    /** BUGFIX B4b (WB-15): raw liquidity, for the exit call.
     *  Zero default keeps fixtures honest (no exit offered). */
    val liquidityRaw: BigInteger = BigInteger.ZERO,
)

data class UniPositions(
    val positions: List<UniPosition>,
    /** True when the account holds more NFTs than the read cap — the screen says so. */
    val truncated: Boolean,
)

/**
 * One positions load: every protocol read at (as nearly as the
 * client can pin) one Ethereum block — the block number is
 * fetched first and passed as the block tag of every call.
 */
data class PositionsSnapshot(
    val blockNumber: Long,
    val readAtMillis: Long,
    val aave: ProtocolOutcome<AavePosition>,
    val lido: ProtocolOutcome<LidoPosition>,
    val uniswap: ProtocolOutcome<UniPositions>,
    /** Tracked token contracts (lowercase) that are position wrappers — count-once notice. */
    val trackedWrappers: List<String>,
) {
    val anyPosition: Boolean
        get() = aave is ProtocolOutcome.Ok || lido is ProtocolOutcome.Ok ||
            uniswap is ProtocolOutcome.Ok

    val allEmpty: Boolean
        get() = aave is ProtocolOutcome.Empty && lido is ProtocolOutcome.Empty &&
            uniswap is ProtocolOutcome.Empty
}

/**
 * G29: the scoped DeFi positions reader (gap audit F4, W4-7).
 * Read-only, keyless, allowlisted deployments only (see
 * [PositionsDeployments]), Ethereum mainnet only. Each protocol
 * loads independently: one protocol's failure never fails or
 * zeroes another's section. Prices come through the app's
 * existing keyless route (PriceService over DexScreener),
 * injected as [priceFor] so the reader stays JVM-testable in
 * its shaping parts; token metadata comes from the registry,
 * falling back to the shipped on-chain reader.
 *
 * Entering or exiting positions is out of scope by design —
 * that is per-protocol transaction work for the dapps
 * themselves. PR-4 adds the one transaction this
 * layer does prepare: claiming the Aave incentives the read
 * proved (the asset set is retained on [AavePosition] and the
 * calldata is [PositionsCodec.claimRewardsCalldata]'s); the
 * screen prepares and executes it through the ordinary send
 * pipeline, like any other send.
 */
class PositionsService(
    private val rpcFor: (Chain) -> RpcClient = { RpcClient(it) },
    private val priceFor: suspend (Set<Pair<Long, String>>) -> Map<Pair<Long, String>, BigDecimal> =
        { emptyMap() },
    private val metadataFor: suspend (Chain, String) -> TokenInfo? = { chain, contract ->
        runCatching { TokenMetadata.fetch(rpcFor(chain), chain, contract) }
            .onFailure { if (it is CancellationException) throw it }.getOrNull()
    },
) {
    companion object {
        const val MAX_RESERVES = 64
        const val MAX_UNI_POSITIONS = 20

        /** Batch 6: parallel token-metadata fan-out cap. */
        const val METADATA_CONCURRENCY = 6

        /** Aave v3 Core's base currency is USD with 8 decimals. */
        const val AAVE_BASE_DECIMALS = 8

        fun baseToUsd(raw: BigInteger): BigDecimal =
            BigDecimal(raw).movePointLeft(AAVE_BASE_DECIMALS)

        fun units(raw: BigInteger, decimals: Int): BigDecimal =
            BigDecimal(raw).movePointLeft(decimals)

        /** Pure shaping for one Aave asset row (JVM-pinned). */
        fun shapeAaveAsset(
            info: TokenInfo,
            suppliedRaw: BigInteger,
            borrowedRaw: BigInteger,
            reserve: PositionsCodec.ReserveData,
            collateral: Boolean?,
            price: BigDecimal?,
        ): AaveAssetRow = AaveAssetRow(
            contract = info.contract,
            symbol = info.symbol,
            name = info.name,
            decimals = info.decimals,
            suppliedRaw = suppliedRaw,
            borrowedRaw = borrowedRaw,
            suppliedUsd = price?.let { units(suppliedRaw, info.decimals) * it },
            borrowedUsd = price?.let { units(borrowedRaw, info.decimals) * it },
            supplyRateRay = reserve.liquidityRateRay,
            borrowRateRay = reserve.variableBorrowRateRay,
            collateral = collateral,
        )

        /** The symbol shown when a token's metadata is unknown:
         *  the truncated contract — the old metadata fallback's
         *  symbol, never a fabricated name. */
        fun fallbackSymbol(contract: String): String = contract.take(8) + "…"

        /**
         * PR-4, widened by P-1 (deep-level nft/positions): the
         * incentivised asset set for the rewards read and the
         * claim — the aTokens of ALL decoded reserves, in
         * reserve order (pure shaping, JVM-pinned like the two
         * shapers below). The PR-4 set covered only reserves
         * the account currently supplies, so incentives accrued
         * on a fully-exited reserve were never even queried:
         * Aave rewards stay claimable on the RewardsController
         * after a full withdrawal. The read now covers every
         * decoded reserve; the controller answers zero for
         * reserves with nothing accrued, and the zero filter in
         * [shapeClaimable] drops those. The claim call remains
         * built over exactly this set — the set the read proved
         * — so widening the read widens the claim's asset list
         * by the same, read-proved, amount and no more.
         */
        fun claimAssetsFor(
            reserveData: List<Pair<String, PositionsCodec.ReserveData>>,
        ): List<String> = reserveData.map { it.second.aToken }

        /**
         * P-1: the Aave outcome when the Pool reports zero
         * collateral and zero debt. That alone used to return
         * Empty BEFORE any rewards read, hiding claimable
         * incentives on fully-exited reserves. Now the rewards
         * read runs first (over [claimAssetsFor]'s widened
         * set): with nothing claimable the account is honestly
         * Empty; with claimable rewards it is an Ok position
         * whose only content is those rewards — zero totals,
         * no asset rows, the claim set retained so the claim
         * gates and calldata work exactly as in the main path.
         */
        fun zeroBalanceOutcome(
            account: PositionsCodec.UserAccountData,
            assetsKnown: Boolean,
            claimable: List<ClaimableReward>,
            claimAssets: List<String>,
            receiptContracts: List<String>,
        ): ProtocolOutcome<AavePosition> =
            if (claimable.isEmpty()) {
                ProtocolOutcome.Empty
            } else {
                ProtocolOutcome.Ok(
                    AavePosition(
                        collateralUsd = baseToUsd(account.totalCollateralBase),
                        debtUsd = baseToUsd(account.totalDebtBase),
                        healthFactorRaw = account.healthFactorRaw,
                        hasDebt = account.totalDebtBase.signum() > 0,
                        assets = emptyList(),
                        assetsKnown = assetsKnown,
                        claimable = claimable,
                        claimAssets = claimAssets,
                        receiptContracts = receiptContracts,
                    ),
                )
            }

        /**
         * Pure shaping for the claimable-rewards read (P-1/P-2):
         * zero amounts are dropped (nothing accrued — not a
         * reward); a reward whose token metadata is unknown
         * ([infos] has no entry, the registry + on-chain double
         * miss) is still surfaced with its RAW amount intact —
         * the claim calldata is built from that raw amount —
         * but flagged [ClaimableReward.decimalsKnown] = false
         * so the display withholds the denominated amount
         * instead of rendering it with fabricated decimals.
         */
        fun shapeClaimable(
            decoded: List<Pair<String, BigInteger>>,
            infos: Map<String, TokenInfo?>,
        ): List<ClaimableReward> = decoded.mapNotNull { (contract, amount) ->
            if (amount.signum() == 0) return@mapNotNull null
            val info = infos[contract]
            if (info != null) {
                ClaimableReward(contract, info.symbol, info.decimals, amount)
            } else {
                ClaimableReward(
                    contract = contract,
                    symbol = fallbackSymbol(contract),
                    decimals = 18,
                    rawAmount = amount,
                    decimalsKnown = false,
                )
            }
        }

        /**
         * Pure shaping for one Uniswap v3 position (JVM-pinned).
         * P-2: [info0]/[info1] are nullable — null is the
         * registry + on-chain metadata DOUBLE MISS. The old code
         * substituted a fabricated 18-decimal TokenInfo and
         * denominated the position's amounts, owed legs and USD
         * value at 10^18 regardless of the tokens' real
         * decimals. A missed leg now withholds every figure
         * that would need its decimals (amounts null, USD null,
         * owed withheld via [UniPosition.amountsKnown],
         * [UniPosition.unpriced] set so the total calls itself
         * partial) while existence, range and fee — none of
         * which depend on decimals — still read honestly.
         */
        fun shapeUniPosition(
            tokenId: BigInteger,
            position: PositionsCodec.NpmPosition,
            info0: TokenInfo?,
            info1: TokenInfo?,
            slot0: PositionsCodec.Slot0?,
            price0: BigDecimal?,
            price1: BigDecimal?,
        ): UniPosition {
            val hasLiquidity = position.liquidity.signum() > 0
            if (info0 == null || info1 == null) {
                return UniPosition(
                    tokenId = tokenId,
                    token0Contract = info0?.contract ?: position.token0,
                    token1Contract = info1?.contract ?: position.token1,
                    token0Symbol = info0?.symbol ?: fallbackSymbol(position.token0),
                    token1Symbol = info1?.symbol ?: fallbackSymbol(position.token1),
                    feeText = PositionsPolicy.UniV3Math.feeTierText(position.fee),
                    hasLiquidity = hasLiquidity,
                    amount0Units = null,
                    amount1Units = null,
                    inRange = if (hasLiquidity && slot0 != null) {
                        PositionsPolicy.UniV3Math.inRange(
                            slot0.tick, position.tickLower, position.tickUpper,
                        )
                    } else {
                        null
                    },
                    // Withheld, not zero-by-fabrication: the
                    // display gates the owed row on amountsKnown,
                    // so these placeholders are never rendered.
                    owed0Units = BigDecimal.ZERO,
                    owed1Units = BigDecimal.ZERO,
                    usdValue = null,
                    unpriced = hasLiquidity,
                    amountsKnown = false,
                    liquidityRaw = position.liquidity,
                )
            }
            val amounts = if (hasLiquidity && slot0 != null) {
                PositionsPolicy.UniV3Math.amounts(
                    position.liquidity, slot0.sqrtPriceX96,
                    position.tickLower, position.tickUpper,
                )
            } else {
                null
            }
            val amount0 = amounts?.let { units(it.first.toBigInteger(), info0.decimals) }
            val amount1 = amounts?.let { units(it.second.toBigInteger(), info1.decimals) }
            // A leg needs a price only when it actually holds
            // something; a zero leg contributes zero regardless.
            fun legUsd(amount: BigDecimal?, price: BigDecimal?): BigDecimal? = when {
                amount == null -> null
                amount.signum() == 0 -> BigDecimal.ZERO
                price == null -> null
                else -> amount * price
            }
            val usd0 = legUsd(amount0, price0)
            val usd1 = legUsd(amount1, price1)
            val value = if (usd0 != null && usd1 != null) usd0 + usd1 else null
            return UniPosition(
                tokenId = tokenId,
                token0Contract = info0.contract,
                token1Contract = info1.contract,
                token0Symbol = info0.symbol,
                token1Symbol = info1.symbol,
                feeText = PositionsPolicy.UniV3Math.feeTierText(position.fee),
                hasLiquidity = hasLiquidity,
                amount0Units = amount0,
                amount1Units = amount1,
                inRange = if (hasLiquidity && slot0 != null) {
                    PositionsPolicy.UniV3Math.inRange(slot0.tick, position.tickLower, position.tickUpper)
                } else {
                    null
                },
                owed0Units = units(position.tokensOwed0, info0.decimals),
                owed1Units = units(position.tokensOwed1, info1.decimals),
                usdValue = value,
                // AUD-010: a failed slot0 read (slot0 == null)
                // leaves the amounts unknown too — the position
                // is unpriced either way, so the total must call
                // itself partial. The old `slot0 != null` clause
                // let exactly that case pass as fully priced.
                unpriced = hasLiquidity && value == null,
                liquidityRaw = position.liquidity,
            )
        }
    }

    suspend fun load(owner: String, trackedContracts: Collection<String>): PositionsSnapshot {
        val chain = Chain.ETHEREUM
        val rpc = rpcFor(chain)
        val block = runCatching { rpc.blockNumber() }
            .onFailure { if (it is CancellationException) throw it }.getOrDefault(0L)
        // AUD-076: the one-pinned-block contract above is
        // the point of this load. When the block number
        // itself cannot be read, the old code silently
        // substituted blockTag "latest" — the three
        // protocols could then be read at different blocks
        // while the snapshot claimed one pinned block. A
        // failed block read is now a failed load, stated
        // as such for all three protocols.
        if (block <= 0) {
            return PositionsSnapshot(
                blockNumber = 0,
                readAtMillis = System.currentTimeMillis(),
                aave = ProtocolOutcome.Failed,
                lido = ProtocolOutcome.Failed,
                uniswap = ProtocolOutcome.Failed,
                trackedWrappers = PositionsPolicy.trackedWrappers(trackedContracts),
            )
        }
        val blockTag = Hex.toQuantity(BigInteger.valueOf(block))
        return coroutineScope {
            val aave = async { runCatching { loadAave(rpc, chain, owner, blockTag) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrElse { ProtocolOutcome.Failed } }
            val lido = async { runCatching { loadLido(rpc, chain, owner, blockTag) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrElse { ProtocolOutcome.Failed } }
            val uni = async { runCatching { loadUniswap(rpc, chain, owner, blockTag) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrElse { ProtocolOutcome.Failed } }
            val aaveOutcome = aave.await()
            PositionsSnapshot(
                blockNumber = block,
                readAtMillis = System.currentTimeMillis(),
                aave = aaveOutcome,
                lido = lido.await(),
                uniswap = uni.await(),
                // AUD-027: the count-once set is the static
                // wrappers PLUS any Aave receipt/debt contracts
                // this load discovered that the wallet also
                // tracks as tokens — otherwise an aToken listed
                // as a balance could be double-counted against
                // the Aave collateral with no notice at all.
                trackedWrappers = PositionsPolicy.trackedWrappers(
                    trackedContracts,
                    discoveredContracts = (aaveOutcome as? ProtocolOutcome.Ok)
                        ?.value?.receiptContracts.orEmpty(),
                ),
            )
        }
    }

    private suspend fun multicall(
        rpc: RpcClient,
        blockTag: String,
        calls: List<Multicall3.Call3>,
    ): List<Multicall3.Result> {
        if (calls.isEmpty()) return emptyList()
        val hex = rpc.ethCall(Multicall3.ADDRESS, Multicall3.encodeAggregate3(calls), block = blockTag)
        val results = Multicall3.decodeAggregate3Result(hex)
        require(results.size == calls.size) { "multicall result count mismatch" }
        return results
    }

    /**
     * P-2: token metadata with the double miss VISIBLE — null
     * when neither the registry nor the on-chain read knows the
     * token. Consumers that denominate amounts from decimals
     * (the Uniswap shaper, the claimable shaper) take this one
     * and withhold on null.
     */
    private suspend fun metadataOrNull(chain: Chain, contract: String): TokenInfo? =
        TokenRegistry.find(chain.chainId, contract)
            ?: metadataFor(chain, contract)

    // The Aave rows are the one consumer that never
    // denominates from a metadata miss: their decimals are
    // overridden from the reserve configuration word before
    // shaping, so the fallback row's 18 can never reach a
    // figure (the old metadata() fallback form, inlined at
    // its only call site by batch 6).

    /**
     * Batch 6 (Positions slow settle): token metadata was
     * read strictly one contract at a time — name/symbol/
     * decimals is three RPC calls, so a watch account with
     * 20 Uniswap positions paid up to 120 sequential calls
     * before the screen could settle inside its 15s
     * deadline. Distinct contracts now resolve in parallel
     * (bounded fan-out, registry hits cost nothing); the
     * double-miss stays visible as a null entry, exactly
     * as the sequential reads shaped it.
     */
    private suspend fun metadataMap(
        chain: Chain,
        contracts: Collection<String>,
    ): Map<String, TokenInfo?> {
        val distinct = contracts.distinct()
        if (distinct.isEmpty()) return emptyMap()
        val gate = Semaphore(METADATA_CONCURRENCY)
        return coroutineScope {
            distinct.map { contract ->
                async {
                    contract to gate.withPermit { metadataOrNull(chain, contract) }
                }
            }.map { it.await() }.toMap()
        }
    }


    // ---------- Aave v3 ----------

    /** Round 2 of the Aave read: reserve data for the capped
     *  reserve list, decoded, in reserve order. Shared by the
     *  main path and the P-1 zero-balance rewards path. */
    private suspend fun decodeReserveData(
        rpc: RpcClient,
        pool: String,
        blockTag: String,
        capped: List<String>,
    ): List<Pair<String, PositionsCodec.ReserveData>> {
        val round2 = multicall(
            rpc, blockTag,
            capped.map { PositionsCodec.reserveDataCall(pool, it) },
        )
        return capped.mapIndexedNotNull { i, reserve ->
            PositionsCodec.decodeReserveData(round2[i])?.let { reserve.lowercase() to it }
        }
    }

    /** AUD-027: every decoded reserve's receipt/debt contracts, lowercase. */
    private fun receiptContractsFor(
        reserveData: List<Pair<String, PositionsCodec.ReserveData>>,
    ): List<String> = reserveData.flatMap { (_, data) ->
        listOf(data.aToken, data.variableDebtToken, data.stableDebtToken)
    }.map { it.lowercase() }.distinct()

    private suspend fun loadAave(
        rpc: RpcClient,
        chain: Chain,
        owner: String,
        blockTag: String,
    ): ProtocolOutcome<AavePosition> {
        val pool = PositionsDeployments.AAVE_V3_POOL
        val round1 = multicall(
            rpc, blockTag,
            listOf(
                PositionsCodec.userAccountDataCall(pool, owner),
                PositionsCodec.reservesListCall(pool),
                PositionsCodec.userConfigurationCall(pool, owner),
            ),
        )
        val account = PositionsCodec.decodeUserAccountData(round1[0])
            ?: return ProtocolOutcome.Failed
        val reserves = PositionsCodec.decodeAddressArray(round1[1])
        if (account.totalCollateralBase.signum() == 0 && account.totalDebtBase.signum() == 0) {
            // P-1: zero collateral + zero debt is NOT yet Empty —
            // incentives accrued on fully-exited reserves stay
            // claimable, so the rewards read runs over every
            // decoded reserve's aToken before the outcome is
            // decided (zeroBalanceOutcome). Only when the
            // reserves list itself could not be read is there
            // no asset set to query, and Empty stands as before.
            if (reserves == null) return ProtocolOutcome.Empty
            val cappedZero = reserves.take(MAX_RESERVES)
            val reserveDataZero = decodeReserveData(rpc, pool, blockTag, cappedZero)
            val claimAssetsZero = claimAssetsFor(reserveDataZero)
            val claimableZero = loadClaimable(rpc, chain, owner, blockTag, claimAssetsZero)
            return zeroBalanceOutcome(
                account = account,
                // DL-152: reserves beyond the cap are unread —
                // the asset set is not fully known then.
                assetsKnown = cappedZero.size == reserves.size &&
                    reserveDataZero.size == cappedZero.size,
                claimable = claimableZero,
                claimAssets = claimAssetsZero,
                receiptContracts = receiptContractsFor(reserveDataZero),
            )
        }
        val bitmap = PositionsCodec.decodeUserConfiguration(round1[2])
        if (reserves == null) {
            return ProtocolOutcome.Ok(
                AavePosition(
                    collateralUsd = baseToUsd(account.totalCollateralBase),
                    debtUsd = baseToUsd(account.totalDebtBase),
                    healthFactorRaw = account.healthFactorRaw,
                    hasDebt = account.totalDebtBase.signum() > 0,
                    assets = emptyList(),
                    assetsKnown = false,
                    claimable = emptyList(),
                ),
            )
        }
        val capped = reserves.take(MAX_RESERVES)
        val reserveData = decodeReserveData(rpc, pool, blockTag, capped)
        val round3Calls = mutableListOf<Multicall3.Call3>()
        reserveData.forEach { (_, data) ->
            round3Calls.add(PositionsCodec.balanceOfCall(data.aToken, owner))
            round3Calls.add(PositionsCodec.balanceOfCall(data.variableDebtToken, owner))
            round3Calls.add(PositionsCodec.balanceOfCall(data.stableDebtToken, owner))
        }
        val round3 = multicall(rpc, blockTag, round3Calls)
        // AUD-011: a failed round-3 balance read decodes to
        // null below and was coalesced to ZERO, dropping a held
        // reserve from the rows as if the user held nothing.
        // The failure is now tracked: any failed balance read
        // marks the asset detail partial (assetsKnown = false)
        // instead of fabricating a zero.
        val round3AnyFailed = round3.any { !it.success }
        data class RawRow(
            val contract: String,
            val data: PositionsCodec.ReserveData,
            val supplied: BigInteger,
            val borrowed: BigInteger,
        )
        val rawRows = reserveData.mapIndexedNotNull { i, (contract, data) ->
            val supplied = PositionsCodec.uint256(round3[i * 3]) ?: BigInteger.ZERO
            val variable = PositionsCodec.uint256(round3[i * 3 + 1]) ?: BigInteger.ZERO
            val stable = PositionsCodec.uint256(round3[i * 3 + 2]) ?: BigInteger.ZERO
            val borrowed = variable + stable
            if (supplied.signum() == 0 && borrowed.signum() == 0) null
            else RawRow(contract, data, supplied, borrowed)
        }
        val prices = if (rawRows.isEmpty()) emptyMap() else runCatching {
            priceFor(rawRows.map { chain.chainId to it.contract }.toSet())
        }.onFailure { if (it is CancellationException) throw it }.getOrDefault(emptyMap())
        val rowInfos = metadataMap(chain, rawRows.map { it.contract })
        val rows = rawRows.map { raw ->
            // Decimals come from the reserve's own configuration
            // word — the protocol's record — so a metadata miss
            // can never re-denominate an amount.
            val info = (rowInfos[raw.contract]
                ?: TokenInfo(chain.chainId, raw.contract, fallbackSymbol(raw.contract), raw.contract, 18))
                .copy(decimals = raw.data.decimals)
            shapeAaveAsset(
                info = info,
                suppliedRaw = raw.supplied,
                borrowedRaw = raw.borrowed,
                reserve = raw.data,
                collateral = bitmap?.let {
                    PositionsCodec.usesAsCollateral(it, raw.data.reserveId)
                },
                price = prices[chain.chainId to raw.contract],
            )
        }
        // P-1: the rewards read covers ALL decoded reserves,
        // not only the nonzero rows — a fully-exited reserve's
        // accrued incentives are claimable and must be queried.
        val claimAssets = claimAssetsFor(reserveData)
        val claimable = loadClaimable(rpc, chain, owner, blockTag, claimAssets)
        return ProtocolOutcome.Ok(
            AavePosition(
                collateralUsd = baseToUsd(account.totalCollateralBase),
                debtUsd = baseToUsd(account.totalDebtBase),
                healthFactorRaw = account.healthFactorRaw,
                hasDebt = account.totalDebtBase.signum() > 0,
                assets = rows,
                // AUD-012: known only when EVERY reserve in the
                // capped list decoded — the old isNotEmpty() test
                // called a partially-decoded list fully known.
                // AUD-011: a failed round-3 balance read also
                // makes the detail partial.
                assetsKnown = capped.size == reserves.size &&
                    reserveData.size == capped.size && !round3AnyFailed,
                claimable = claimable,
                claimAssets = claimAssets,
                // AUD-027: every decoded reserve's receipt/debt
                // contracts, for the snapshot's count-once set.
                receiptContracts = receiptContractsFor(reserveData),
            ),
        )
    }

    /**
     * Claimable incentives: an allow-failure read in spirit —
     * any failure (including the call not existing on the
     * deployed controller) omits the line entirely, exactly as
     * the model prescribes ("Claimable incentives" appears only
     * when that read succeeds).
     */
    private suspend fun loadClaimable(
        rpc: RpcClient,
        chain: Chain,
        owner: String,
        blockTag: String,
        aTokens: List<String>,
    ): List<ClaimableReward> {
        if (aTokens.isEmpty()) return emptyList()
        val hex = runCatching {
            rpc.ethCall(
                PositionsDeployments.AAVE_REWARDS_CONTROLLER,
                PositionsCodec.allUserRewardsCalldata(aTokens, owner),
                block = blockTag,
            )
        }.onFailure { if (it is CancellationException) throw it }.getOrNull() ?: return emptyList()
        val decoded = PositionsCodec.decodeAllUserRewards(hex) ?: return emptyList()
        // P-2: metadata resolved through the nullable form — a
        // double miss reaches shapeClaimable as a missing entry
        // and the reward is surfaced with its amount withheld,
        // never denominated with fabricated decimals.
        val infos = metadataMap(
            chain,
            decoded.filter { it.second.signum() > 0 }.map { it.first },
        )
        return shapeClaimable(decoded, infos)
    }

    // ---------- Lido ----------

    private suspend fun loadLido(
        rpc: RpcClient,
        chain: Chain,
        owner: String,
        blockTag: String,
    ): ProtocolOutcome<LidoPosition> {
        val results = multicall(
            rpc, blockTag,
            listOf(
                PositionsCodec.balanceOfCall(PositionsDeployments.STETH, owner),
                PositionsCodec.balanceOfCall(PositionsDeployments.WSTETH, owner),
                PositionsCodec.stEthPerTokenCall(PositionsDeployments.WSTETH),
            ),
        )
        val stEth = PositionsCodec.uint256(results[0]) ?: return ProtocolOutcome.Failed
        val wstEth = PositionsCodec.uint256(results[1]) ?: return ProtocolOutcome.Failed
        if (stEth.signum() == 0 && wstEth.signum() == 0) return ProtocolOutcome.Empty
        val perToken = PositionsCodec.uint256(results[2])
        val wanted = mutableSetOf<Pair<Long, String>>()
        if (stEth.signum() > 0) wanted.add(chain.chainId to PositionsDeployments.STETH.lowercase())
        if (wstEth.signum() > 0) wanted.add(chain.chainId to PositionsDeployments.WSTETH.lowercase())
        val prices = runCatching { priceFor(wanted) }
            .onFailure { if (it is CancellationException) throw it }.getOrDefault(emptyMap())
        return ProtocolOutcome.Ok(
            LidoPosition(
                stEthRaw = stEth,
                wstEthRaw = wstEth,
                stEthPerWstEthRaw = perToken,
                stEthUsd = prices[chain.chainId to PositionsDeployments.STETH.lowercase()]
                    ?.let { units(stEth, 18) * it },
                wstEthUsd = prices[chain.chainId to PositionsDeployments.WSTETH.lowercase()]
                    ?.let { units(wstEth, 18) * it },
            ),
        )
    }

    // ---------- Uniswap v3 ----------

    private suspend fun loadUniswap(
        rpc: RpcClient,
        chain: Chain,
        owner: String,
        blockTag: String,
    ): ProtocolOutcome<UniPositions> {
        val npm = PositionsDeployments.UNISWAP_V3_NPM
        val countHex = rpc.ethCall(
            npm,
            "0x" + PositionsCodec.SELECTOR_BALANCE_OF + Hex.addressWord(owner),
            block = blockTag,
        )
        val count = PositionsCodec.word(Hex.hexToBytes(countHex), 0)
            ?: return ProtocolOutcome.Failed
        if (count.signum() == 0) return ProtocolOutcome.Empty
        // DEEP-FIX (DL-149): the old count.toInt() wrapped a
        // hostile count above Int.MAX_VALUE — a wrapped
        // negative then read as a complete EMPTY result. The
        // AUD-077 discipline applies: out-of-range is Failed.
        if (count > BigInteger.valueOf(Int.MAX_VALUE.toLong())) {
            return ProtocolOutcome.Failed
        }
        val total = count.toInt()
        val n = minOf(total, MAX_UNI_POSITIONS)
        val idResults = multicall(
            rpc, blockTag,
            (0 until n).map { PositionsCodec.tokenOfOwnerByIndexCall(npm, owner, it) },
        )
        val ids = idResults.map { PositionsCodec.uint256(it) ?: return ProtocolOutcome.Failed }
        val posResults = multicall(
            rpc, blockTag,
            ids.map { PositionsCodec.npmPositionCall(npm, it) },
        )
        val decoded = posResults.map {
            PositionsCodec.decodeNpmPosition(it) ?: return ProtocolOutcome.Failed
        }
        // Pool state per distinct (token0, token1, fee).
        val poolKeys = decoded.map { Triple(it.token0, it.token1, it.fee) }.distinct()
        val poolResults = multicall(
            rpc, blockTag,
            poolKeys.map {
                PositionsCodec.getPoolCall(PositionsDeployments.UNISWAP_V3_FACTORY, it.first, it.second, it.third)
            },
        )
        val poolAddresses = poolKeys.mapIndexedNotNull { i, key ->
            val address = PositionsCodec.decodeAddressResult(poolResults[i])
            if (address == null || address == "0x0000000000000000000000000000000000000000") null
            else key to address
        }.toMap()
        val slotResults = if (poolAddresses.isEmpty()) emptyList() else multicall(
            rpc, blockTag,
            poolAddresses.values.map { PositionsCodec.slot0Call(it) },
        )
        val slotByKey = poolAddresses.keys.mapIndexed { i, key ->
            key to slotResults.getOrNull(i)?.let { PositionsCodec.decodeSlot0(it) }
        }.toMap()
        val contracts = decoded.flatMap { listOf(it.token0, it.token1) }.distinct()
        val prices = runCatching {
            priceFor(contracts.map { chain.chainId to it }.toSet())
        }.onFailure { if (it is CancellationException) throw it }.getOrDefault(emptyMap())
        val uniInfos = metadataMap(chain, contracts)
        val positions = decoded.mapIndexed { i, position ->
            // P-2: the nullable metadata form — a double miss
            // reaches the shaper as null and the position's
            // amounts/USD/owed are withheld, not denominated
            // with fabricated decimals.
            val info0 = uniInfos[position.token0]
            val info1 = uniInfos[position.token1]
            shapeUniPosition(
                tokenId = ids[i],
                position = position,
                info0 = info0,
                info1 = info1,
                slot0 = slotByKey[Triple(position.token0, position.token1, position.fee)],
                price0 = prices[chain.chainId to position.token0],
                price1 = prices[chain.chainId to position.token1],
            )
        }
        return ProtocolOutcome.Ok(
            UniPositions(positions = positions, truncated = total > MAX_UNI_POSITIONS),
        )
    }
}
