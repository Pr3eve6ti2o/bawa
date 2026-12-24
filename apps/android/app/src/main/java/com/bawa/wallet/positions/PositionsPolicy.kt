package com.bawa.wallet.positions

import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import kotlin.math.exp
import kotlin.math.ln

/**
 * G29: the pure presentation + valuation policy for DeFi
 * positions — the GPT-04 §3 honesty model as code. Everything
 * the screen renders that involves a judgement (a band, a
 * total, a partial flag, a withheld figure) is decided here,
 * where it is JVM-testable, never inside a composable.
 *
 * The rules, verbatim from the model:
 * - Count once: wrappers are valued in Positions; exclusion is
 *   by contract address, never by symbol.
 * - Debt is negative. A total with any missing leg is a
 *   "Partial estimate"; the headline total is WITHHELD when
 *   debt may be missing (the Aave read failed).
 * - A failed read is "Couldn't check … · Retry", never $0.
 * - Health factor is the on-chain number + words, never colour
 *   alone and never the word "Safe"; the displayed number is
 *   floored, so it can never round across a threshold the words
 *   are judged by.
 * - Uniswap v3 stored tokensOwed is not live fee income: it is
 *   labelled "Owed tokens" and excluded from position value.
 * - Unclaimed Aave incentives are excluded from every total;
 *   the screen states the exclusion next to the total.
 */
object PositionsPolicy {

    /**
     * The coverage disclosure (GPT-04 §3, adapted only to the
     * shipped allowlist, which is exactly the text's scope).
     * Shown above the list and repeated in the empty state.
     */
    const val COVERAGE_LINE =
        "Tracks Aave v3 Core lending, Lido stETH/wstETH, and Uniswap v3 liquidity NFTs " +
            "held by this address on Ethereum mainnet. Other markets, networks, protocols, " +
            "and vault-held positions aren't tracked."

    const val EMPTY_LINE = "No positions found on the supported protocols"

    const val INCENTIVES_EXCLUSION_LINE =
        "Unclaimed Aave incentives aren't included in this total."

    const val PARTIAL_LINE = "What's included" // REDO C7 badge deleted

    /**
     * P-2 (JOB5-WAVE2E): the claimable-reward row's amount when
     * the reward token's metadata missed in both the registry
     * and the on-chain read — the raw amount exists (and the
     * claim calldata carries it verbatim) but no honest
     * denomination does, so the amount is withheld in words
     * rather than rendered with fabricated decimals.
     */
    const val UNKNOWN_AMOUNT_LINE = "Amount couldn't be read"

    fun couldntCheckLine(protocolName: String): String = "Couldn't check $protocolName"

    /**
     * How Lido's two tokens accrue (VU7: moved here from the
     * Lido section's paragraph — the Coverage sheet carries it
     * verbatim; the section itself now shows only figures).
     */
    const val LIDO_EXPLAINER =
        "stETH grows in balance as staking rewards accrue; wstETH stays fixed in " +
            "count and grows in value per token instead."

    /**
     * The count-once notice (VU7: the sheet's verbatim text;
     * the surface carries a "Counted once" chip instead of
     * this paragraph). [names] are the wrapper display names,
     * resolved by the caller.
     */
    fun countOnceNotice(names: List<String>): String =
        names.joinToString(", ") +
            " also appear as tokens in this wallet and are counted in the Home " +
            "token total. Here they are shown as staking positions; the two views " +
            "are never added together."

    // ---------- VU7: the coverage chip ----------

    /** The surface state of the Coverage chip (the sheet holds the words). */
    enum class CoverageChip { COMPLETE, PARTIAL, INCOMPLETE }

    /**
     * A failed protocol read outranks a partial total: the
     * chip names the worse state, and the failed section
     * itself carries the "Couldn't check" chip + Retry.
     */
    fun coverageChip(anyFailed: Boolean, partial: Boolean): CoverageChip = when {
        anyFailed -> CoverageChip.INCOMPLETE
        partial -> CoverageChip.PARTIAL
        else -> CoverageChip.COMPLETE
    }

    /**
     * DU-7 (§5.7, glossary §4.4): the chip's surface word is
     * the plain-language "What's included" — the sheet it
     * opens carries the precise "Coverage" name and the
     * full text. The state suffixes are unchanged: a
     * partial or couldn't-check state still names itself
     * on the chip, never upgraded by the rename.
     */
    fun coverageChipLabel(chip: CoverageChip): String = when (chip) {
        // FIX-ALL BH-S04: the state is named in words, not
        // carried by amber colour alone (the yellow
        // "partial" signal removed 21 Dec survived here).
        CoverageChip.COMPLETE -> "What's included"
        CoverageChip.PARTIAL -> "What's included · some unpriced"
        CoverageChip.INCOMPLETE -> "What's included · couldn't check all"
    }

    /** FIX-ALL BH-511/217: the ONE verdict over the list. */
    enum class Verdict { NONE, COULDNT_CHECK, NO_POSITIONS }

    /**
     * "Couldn't check everything" over "No positions" was
     * a contradiction: allEmpty describes only the three
     * Ethereum protocols, while the failed count also
     * included Cosmos staking. One decision: any failed
     * leg => COULDNT_CHECK (and the empty card scopes
     * itself to Ethereum); no failures + all empty =>
     * NO_POSITIONS (the empty card is the verdict, no
     * headline repeats it); positions present with no
     * failures => NONE.
     */
    fun verdict(failedCount: Int, allEmpty: Boolean): Verdict = when {
        failedCount > 0 -> Verdict.COULDNT_CHECK
        allEmpty -> Verdict.NO_POSITIONS
        else -> Verdict.NONE
    }

    /** Empty-card heading, scoped when a leg failed. */
    fun emptyHeading(failedCount: Int): String =
        if (failedCount > 0) {
            "No Ethereum positions found"
        } else {
            "No positions"
        }

    // ---------- health factor ----------

    enum class HealthBand { NO_DEBT, BELOW, NEAR, ABOVE }

    private val HF_ONE = BigInteger.TEN.pow(18)
    private val HF_NEAR = BigInteger("1200000000000000000") // 1.2 × 10^18

    /**
     * The band is judged on the RAW on-chain value. [hasDebt]
     * decides NO_DEBT — with no debt the contract returns the
     * uint256 maximum, which must never be rendered as a number.
     */
    fun healthBand(healthFactorRaw: BigInteger, hasDebt: Boolean): HealthBand = when {
        !hasDebt -> HealthBand.NO_DEBT
        healthFactorRaw < HF_ONE -> HealthBand.BELOW
        healthFactorRaw < HF_NEAR -> HealthBand.NEAR
        else -> HealthBand.ABOVE
    }

    fun healthWords(band: HealthBand): String = when (band) {
        HealthBand.NO_DEBT -> "No debt"
        HealthBand.BELOW -> "Below liquidation threshold"
        HealthBand.NEAR -> "Near liquidation"
        // The spec names words for the three bands above; this
        // is the factual description of the remaining one
        // (the factor is at or above the wallet's 1.2 warning
        // band, which is above the liquidation threshold of 1).
        HealthBand.ABOVE -> "Above liquidation threshold"
    }

    /**
     * The displayed factor: two decimals, FLOORED — 0.999
     * renders "0.99", never "1.00", so the number can never
     * cross a threshold the words deny (GPT-04: "Never round
     * across a threshold"). Null for NO_DEBT (no number shown).
     */
    fun healthDisplay(healthFactorRaw: BigInteger, hasDebt: Boolean): String? {
        if (!hasDebt) return null
        val scaled = BigDecimal(healthFactorRaw).divide(BigDecimal(HF_ONE))
        return scaled.setScale(2, RoundingMode.FLOOR).toPlainString()
    }

    /** The full line the Aave section renders, e.g. "1.83 · Above liquidation threshold". */
    fun healthLine(healthFactorRaw: BigInteger, hasDebt: Boolean): String {
        val band = healthBand(healthFactorRaw, hasDebt)
        val number = healthDisplay(healthFactorRaw, hasDebt)
        return if (number != null) "$number · ${healthWords(band)}" else healthWords(band)
    }

    // ---------- PR-4: health-first ordering ----------

    /**
     * PR-4 (plan 5.2): the band that earns a health line
     * AHEAD of the Positions total, or null. The ordering
     * rule only — the band itself is [healthBand]'s, judged
     * on the same raw on-chain value, and the line the
     * surface renders is [healthLine]'s, verbatim: this
     * policy adds prominence, never a second health
     * calculation or a second wording. Only the two adverse
     * bands qualify: NO_DEBT has no health risk to promote,
     * and ABOVE is the routine state the total may lead.
     */
    fun healthAlertBand(healthFactorRaw: BigInteger, hasDebt: Boolean): HealthBand? {
        val band = healthBand(healthFactorRaw, hasDebt)
        return if (band == HealthBand.NEAR || band == HealthBand.BELOW) band else null
    }

    /** The alert line itself: [healthLine] when [healthAlertBand] fires, else null. */
    fun healthAlertLine(healthFactorRaw: BigInteger, hasDebt: Boolean): String? =
        if (healthAlertBand(healthFactorRaw, hasDebt) != null) {
            healthLine(healthFactorRaw, hasDebt)
        } else {
            null
        }

    // ---------- PR-4: claim action ----------

    /**
     * PR-4 (plan 5.4): whether the Claim action is OFFERED
     * for one claimable reward. Three facts, all required:
     * the read proved a positive amount (a zero or unread
     * reward is not listed at all — this is the belt on top
     * of that filter); the load retained the incentivised
     * asset set the claim call is built over (without it
     * there is no honest payload to prepare); and the
     * account can sign — in watch mode the list stays
     * readable but no claim is offered (the G31 rule the
     * Approvals screen states for revoke; the funnel would
     * refuse regardless).
     */
    fun claimOffered(reward: ClaimableReward, claimAssets: List<String>, watchOnly: Boolean): Boolean =
        !watchOnly && claimAssets.isNotEmpty() && reward.rawAmount.signum() > 0

    /**
     * Whether Confirm claim may fire: only with a prepared
     * intent behind it — the fee figure the user is looking
     * at IS the prepared intent's fee (the AUD-100 property,
     * held the same way as ApprovalsPolicy.revokeConfirmEnabled).
     * A failed preparation leaves nothing confirmable; the
     * row offers Try again instead.
     */
    fun claimConfirmEnabled(
        preparing: Boolean,
        feeText: String?,
        prepareError: String?,
        busy: Boolean,
    ): Boolean = !busy && !preparing && prepareError == null && feeText != null

    // ---------- rates ----------

    /** Aave rates are ray-scaled (10^27) APR fractions; render as a 2dp percent. */
    fun ratePercent(ray: BigInteger): String {
        val pct = BigDecimal(ray).divide(BigDecimal.TEN.pow(25), 2, RoundingMode.HALF_UP)
        return pct.toPlainString() + "%"
    }

    // ---------- BUGFIX B4b (RSRCH-308): blended APY ----------

    /**
     * One Aave leg's APY from its ray APR: Aave compounds per
     * second, APY = (1 + apr/31_536_000)^31_536_000 - 1,
     * computed as expm1(apr) to display precision (the
     * per-second form differs far below 0.01%).
     */
    fun apyFromRay(ray: BigInteger): BigDecimal {
        val apr = BigDecimal(ray).divide(BigDecimal.TEN.pow(27))
        return BigDecimal.valueOf(kotlin.math.expm1(apr.toDouble()))
    }

    data class BlendedApy(
        /** Percent, 2dp, signed. */
        val percentText: String,
        /** True when some held leg has no rate in the blend. */
        val partial: Boolean,
    )

    const val BLENDED_APY_LABEL: String =
        "Blended APY (Aave supply minus borrow rates, on net supplied)"

    const val BLENDED_APY_PARTIAL_LABEL: String =
        "Blended APY (Aave only — other positions have no rate here)"

    /**
     * Value-weighted blend over the Aave legs the read priced:
     * sum(suppliedUsd*supplyApy - borrowedUsd*borrowApy) /
     * net supplied USD. Withheld (null) when net supplied is
     * not positive or any held leg is unpriced — a blend over
     * a missing leg would fabricate the denominator. [partial]
     * when non-Aave positions are also held (their yield is
     * not in this figure and the label says so).
     */
    fun blendedApy(
        assets: List<AaveAssetRow>,
        otherPositionsHeld: Boolean,
    ): BlendedApy? {
        var net = BigDecimal.ZERO
        var weighted = BigDecimal.ZERO
        for (asset in assets) {
            val supplied = asset.suppliedUsd
            val borrowed = asset.borrowedUsd
            if (asset.suppliedRaw.signum() > 0 && supplied == null) return null
            if (asset.borrowedRaw.signum() > 0 && borrowed == null) return null
            val s = supplied ?: BigDecimal.ZERO
            val b = borrowed ?: BigDecimal.ZERO
            net += s - b
            weighted += s * apyFromRay(asset.supplyRateRay) -
                b * apyFromRay(asset.borrowRateRay)
        }
        if (net.signum() <= 0) return null
        val pct = weighted.divide(net, 6, RoundingMode.HALF_UP)
            .multiply(BigDecimal(100))
            .setScale(2, RoundingMode.HALF_UP)
        return BlendedApy(
            percentText = (if (pct.signum() >= 0) "+" else "") +
                pct.toPlainString() + "%",
            partial = otherPositionsHeld,
        )
    }

    // ---------- BUGFIX B4b (WB-15): emergency exit ----------

    const val EXIT_SECTION_LABEL: String = "Emergency exit"
    const val EXIT_LINE: String =
        "Withdraw a known position back to this wallet. " +
            "Each exit is simulated before you sign."
    const val EXIT_ACK_LABEL: String =
        "Funds return to this wallet at current pool amounts"

    /** An exit is offered only to a signing account with a
     *  positive, read-proven position leg. */
    fun exitOffered(watchOnly: Boolean, stale: Boolean, hasLeg: Boolean): Boolean =
        !watchOnly && !stale && hasLeg

    // ---------- count once ----------

    /**
     * Which of the account's tracked token contracts are
     * position wrappers (the Lido pair) — matched by contract
     * address only. The Positions screen uses this for its
     * count-once notice: those holdings are listed as tokens
     * on Home AND shown as positions here; no figure anywhere
     * in the app adds the two views together.
     */
    fun trackedWrappers(trackedContracts: Collection<String>): List<String> =
        trackedContracts.map { it.lowercase() }
            .filter { it in PositionsDeployments.POSITION_CONTRACTS }
            .distinct()

    /**
     * AUD-027: the count-once set extended at load time with
     * position contracts discovered by the read itself — Aave
     * aToken/debt-token contracts are minted per reserve and
     * can never be in the static set. A discovered contract
     * joins the notice only when the wallet also tracks it as
     * a token (the only case where a double count is possible).
     */
    fun trackedWrappers(
        trackedContracts: Collection<String>,
        discoveredContracts: Collection<String>,
    ): List<String> {
        val tracked = trackedContracts.map { it.lowercase() }.toSet()
        val discovered = discoveredContracts.map { it.lowercase() }
            .filter { it in tracked }
        return (trackedWrappers(trackedContracts) + discovered).distinct()
    }

    fun isPositionContract(contract: String): Boolean =
        contract.lowercase() in PositionsDeployments.POSITION_CONTRACTS

    // ---------- totals ----------

    /**
     * The positions total. [aaveFailed] withholds the headline
     * entirely (debt may be missing — a net figure printed
     * without the debt leg would overstate). Any other missing
     * or unpriced leg marks the total partial; the priced legs
     * still sum, because each is a real read.
     */
    data class Totals(
        val netUsd: BigDecimal?,
        val partial: Boolean,
        val withheld: Boolean,
    )

    fun totals(
        aaveFailed: Boolean,
        aaveNetUsd: BigDecimal?,
        lidoUsd: BigDecimal?,
        lidoUnpriced: Boolean,
        uniswapUsd: BigDecimal?,
        uniswapUnpriced: Boolean,
        anyProtocolFailed: Boolean,
    ): Totals {
        if (aaveFailed) return Totals(netUsd = null, partial = true, withheld = true)
        val net = (aaveNetUsd ?: BigDecimal.ZERO) +
            (lidoUsd ?: BigDecimal.ZERO) +
            (uniswapUsd ?: BigDecimal.ZERO)
        return Totals(
            netUsd = net,
            partial = anyProtocolFailed || lidoUnpriced || uniswapUnpriced,
            withheld = false,
        )
    }

    // ---------- Uniswap v3 amounts ----------

    /**
     * Underlying amounts for a v3 position, from liquidity and
     * pool state. The tick→sqrt-price conversion runs in Double
     * (display-precision math: relative error far below the
     * figures' displayed precision); the zero legs below/above
     * range are EXACT zeros by construction, and zero liquidity
     * is exactly zero — the tests pin those, plus the in-range
     * symmetry of a centred position, rather than a fabricated
     * exact value.
     */
    object UniV3Math {
        private val Q96 = BigDecimal(BigInteger.ONE.shiftLeft(96))
        private val LN_1_0001 = ln(1.0001)

        fun sqrtRatioAtTick(tick: Int): Double = exp(tick * LN_1_0001 / 2.0)

        fun inRange(tick: Int, tickLower: Int, tickUpper: Int): Boolean =
            tick >= tickLower && tick < tickUpper

        /** Returns (amount0, amount1) in RAW token units. */
        fun amounts(
            liquidity: BigInteger,
            sqrtPriceX96: BigInteger,
            tickLower: Int,
            tickUpper: Int,
        ): Pair<BigDecimal, BigDecimal> {
            if (liquidity.signum() == 0 || sqrtPriceX96.signum() == 0) {
                return BigDecimal.ZERO to BigDecimal.ZERO
            }
            val l = liquidity.toDouble()
            val sp = BigDecimal(sqrtPriceX96).divide(Q96).toDouble()
            val sa = sqrtRatioAtTick(tickLower)
            val sb = sqrtRatioAtTick(tickUpper)
            return when {
                sp <= sa -> BigDecimal.valueOf(l * (sb - sa) / (sa * sb)) to BigDecimal.ZERO
                sp >= sb -> BigDecimal.ZERO to BigDecimal.valueOf(l * (sb - sa))
                else -> BigDecimal.valueOf(l * (sb - sp) / (sp * sb)) to
                    BigDecimal.valueOf(l * (sp - sa))
            }
        }

        /** Fee tier word → display percent (3000 → "0.3%"). */
        fun feeTierText(fee: BigInteger): String {
            val pct = BigDecimal(fee).divide(BigDecimal(1_000_000), 4, RoundingMode.HALF_UP)
                .multiply(BigDecimal(100)).stripTrailingZeros()
            return pct.toPlainString() + "%"
        }
    }
}
