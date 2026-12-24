package com.bawa.wallet.accounting

import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode

/**
 * The journal writers (design §7.2): pure builders for the events an in-app
 * execution records at execution time, with EXACT provenance — the app knows
 * what it did, what it paid, and the fiat figure its own quote carried.
 *
 * Fee fields are deliberately absent from sends and swaps here: at broadcast
 * time only the intent's worst-case fee exists, and journaling it would
 * corrupt the native pool by (worst case − actual) on every send. The actual
 * fee is filled later from the history corpus by the backfill pass (the one
 * sanctioned mutation, AccountingDao.fillEventFee). Non-EVM fees are the
 * exception — Solana's base fee is protocol-fixed per signature and
 * Bitcoin's fee is chosen by our own plan, so those writers record them.
 */
object JournalEvents {

    private fun units(raw: BigInteger, decimals: Int): BigDecimal =
        BigDecimal(raw).scaleByPowerOfTen(-decimals)

    private fun perUnit(totalUsd: BigDecimal, raw: BigInteger, decimals: Int): BigDecimal =
        totalUsd.divide(units(raw, decimals), 18, RoundingMode.HALF_UP)

    /** An in-app send: a DISPOSE, or an OWN_TRANSFER_OUT when the recipient
     *  is another account of this same wallet (design §5.2). */
    fun send(
        account: String,
        family: Family,
        chainId: Long,
        txHash: String,
        timestampMillis: Long,
        assetKey: String,
        amountRaw: BigInteger,
        unitPriceUsd: BigDecimal?,
        recipientIsOwnAccount: Boolean,
        feeAssetKey: String? = null,
        feeAmountRaw: BigInteger? = null,
        feeUsd: BigDecimal? = null,
    ): List<AccountingEvent> {
        val kind = if (recipientIsOwnAccount) EventKind.OWN_TRANSFER_OUT else EventKind.DISPOSE
        return AccountingEvents.assignLegIndexes(
            listOf(
                AccountingEvent(
                    account = account.lowercase(),
                    family = family,
                    chainId = chainId,
                    txHash = txHash,
                    legIndex = 0,
                    timestampMillis = timestampMillis,
                    kind = kind,
                    assetKey = assetKey,
                    amountRaw = amountRaw,
                    unitPriceUsd = unitPriceUsd,
                    priceTier = if (unitPriceUsd != null) PriceTier.EXACT else PriceTier.UNKNOWN,
                    provenance = Provenance.JOURNAL,
                    feeAssetKey = feeAssetKey,
                    feeAmountRaw = feeAmountRaw,
                    feeUsd = feeUsd,
                )
            )
        )
    }

    /**
     * An in-app swap (LI.FI same-chain, or Jupiter): a KNOWN pair (§2.5).
     * Both legs derive from the single figure [fromTotalUsd] — the disposed
     * asset's fiat value at execution — so proceeds(disposal) ≡ cost
     * (acquisition) by construction. When the quote carried no fiat figure,
     * both legs are written unpriced (UNKNOWN) rather than priced from two
     * independent reads.
     */
    fun swap(
        account: String,
        family: Family,
        chainId: Long,
        txHash: String,
        timestampMillis: Long,
        fromAssetKey: String,
        fromAmountRaw: BigInteger,
        fromDecimals: Int,
        toAssetKey: String,
        toAmountRaw: BigInteger,
        toDecimals: Int,
        fromTotalUsd: BigDecimal?,
    ): List<AccountingEvent> {
        // DEEP-FIX (DL-085): a zero-amount leg has no per-unit
        // price — dividing by its zero quantity threw
        // ArithmeticException and the caller's runCatching
        // silently dropped the whole journal entry. The leg
        // is written unpriced (UNKNOWN tier) instead; the
        // priced leg is untouched.
        val disposeUnit = fromTotalUsd
            ?.takeIf { fromAmountRaw.signum() != 0 }
            ?.let { perUnit(it, fromAmountRaw, fromDecimals) }
        val acquireUnit = fromTotalUsd
            ?.takeIf { toAmountRaw.signum() != 0 }
            ?.let { perUnit(it, toAmountRaw, toDecimals) }
        val disposeTier = if (disposeUnit != null) PriceTier.EXACT else PriceTier.UNKNOWN
        val acquireTier = if (acquireUnit != null) PriceTier.EXACT else PriceTier.UNKNOWN
        return AccountingEvents.assignLegIndexes(
            listOf(
                AccountingEvent(
                    account = account.lowercase(), family = family, chainId = chainId,
                    txHash = txHash, legIndex = 0, timestampMillis = timestampMillis,
                    kind = EventKind.DISPOSE, assetKey = fromAssetKey, amountRaw = fromAmountRaw,
                    unitPriceUsd = disposeUnit, priceTier = disposeTier, provenance = Provenance.JOURNAL,
                ),
                AccountingEvent(
                    account = account.lowercase(), family = family, chainId = chainId,
                    txHash = txHash, legIndex = 0, timestampMillis = timestampMillis,
                    kind = EventKind.ACQUIRE, assetKey = toAssetKey, amountRaw = toAmountRaw,
                    unitPriceUsd = acquireUnit, priceTier = acquireTier, provenance = Provenance.JOURNAL,
                ),
            )
        )
    }

    /** A fee-only journal event (design §2.6): stake mechanics and other
     *  actions whose only accounting effect is the network fee. */
    fun feeOnly(
        account: String,
        family: Family,
        chainId: Long,
        txHash: String,
        timestampMillis: Long,
        feeAssetKey: String,
        feeAmountRaw: BigInteger,
        feeUsd: BigDecimal?,
    ): List<AccountingEvent> = AccountingEvents.assignLegIndexes(
        listOf(
            AccountingEvent(
                account = account.lowercase(), family = family, chainId = chainId,
                txHash = txHash, legIndex = 0, timestampMillis = timestampMillis,
                kind = EventKind.FEE_ONLY, assetKey = feeAssetKey, amountRaw = feeAmountRaw,
                unitPriceUsd = null,
                // DEEP-FIX (DL-086): the tier is the provenance
                // of the event's UNIT price, and a FEE_ONLY
                // event has none — it is UNKNOWN, always. (The
                // old EXACT-when-feeUsd-present claimed an exact
                // price for a null price; the fee's own figure
                // lives in feeUsd, which is what fee matching
                // reads.)
                priceTier = PriceTier.UNKNOWN,
                provenance = Provenance.JOURNAL,
                feeAssetKey = feeAssetKey, feeAmountRaw = feeAmountRaw, feeUsd = feeUsd,
            )
        )
    )

    /** SOL staking rewards recognised at withdraw (design §2.7, decision Q9):
     *  a REWARD acquisition whose unit cost is the market value at
     *  recognition, so the gain is recognised from that point, not before. */
    fun reward(
        account: String,
        txHash: String,
        timestampMillis: Long,
        amountRaw: BigInteger,
        unitPriceUsd: BigDecimal?,
    ): List<AccountingEvent> = AccountingEvents.assignLegIndexes(
        listOf(
            AccountingEvent(
                account = account.lowercase(), family = Family.SOL,
                chainId = AssetKeys.SOL_CHAIN_ID,
                txHash = txHash, legIndex = 0, timestampMillis = timestampMillis,
                kind = EventKind.REWARD, assetKey = AssetKeys.SOL, amountRaw = amountRaw,
                unitPriceUsd = unitPriceUsd,
                priceTier = if (unitPriceUsd != null) PriceTier.EXACT else PriceTier.UNKNOWN,
                provenance = Provenance.JOURNAL,
            )
        )
    )
}
