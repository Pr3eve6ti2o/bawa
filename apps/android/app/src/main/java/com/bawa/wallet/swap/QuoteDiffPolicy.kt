package com.bawa.wallet.swap

import java.math.BigDecimal

/** One changed review field in a worse-re-quote diff (G17). */
data class QuoteFieldDiff(val field: String, val oldText: String, val newText: String)

/**
 * G17 (audit §1.4 W4; GPT-04 §1.4): a worse re-quote is a new
 * decision. When a re-quote for unchanged inputs comes back
 * worse than the quote on screen — lower expected or minimum
 * output, a higher comparable fee, or a worse price-impact
 * band — it must not silently replace the held quote: the
 * user sees the old → new diff and accepts it explicitly.
 * Equal or better replacements apply silently.
 *
 * Pure comparison over the parsed quote; display strings are
 * injected so the policy stays UI-free.
 */
object QuoteDiffPolicy {

    /**
     * The fee figure two quotes can be compared on: LI.FI's
     * gas cost in USD plus the fees paid on top of the amount
     * (SwapQuote.feesOnTopUsd — included fees are already
     * netted in the output and are never added). Null when the
     * quote carries no gas figure: the fee is then not
     * comparable and takes no part in the verdict.
     */
    fun comparableFeeUsd(quote: SwapQuote): BigDecimal? =
        quote.gasCostUsd?.add(quote.feesOnTopUsd())

    fun isWorse(old: SwapQuote, new: SwapQuote): Boolean {
        if (new.toAmountMin < old.toAmountMin) return true
        if (new.toAmount < old.toAmount) return true
        val oldFee = comparableFeeUsd(old)
        val newFee = comparableFeeUsd(new)
        if (oldFee != null && newFee != null && newFee > oldFee) return true
        val oldImpact = SwapService.priceImpactPercent(old.fromAmountUsd, old.toAmountUsd, old.extraReceivedUsd)
        val newImpact = SwapService.priceImpactPercent(new.fromAmountUsd, new.toAmountUsd, new.extraReceivedUsd)
        // JOB5-2F (swap F2): a KNOWN impact becoming UNKNOWN
        // is a change requiring the diff prompt. impactLevel
        // maps null to NONE as the band-of-record, so a held
        // quote with a measured NONE-band impact compared
        // NONE vs NONE against an unmeasurable re-quote and
        // was silently replaced — yet diffs() below already
        // treats a null↔non-null impact transition as a
        // change worth showing, and AUD-003's principle is
        // that absence of a measurement is not a measurement
        // of zero. The confirm path's fail-closed behaviour
        // (ImpactPolicy) is untouched; this only decides
        // whether the user is shown the replacement.
        if (oldImpact != null && newImpact == null) return true
        val oldLevel = SwapService.impactLevel(oldImpact)
        val newLevel = SwapService.impactLevel(newImpact)
        return newLevel.ordinal > oldLevel.ordinal
    }

    /**
     * The changed review fields, in review order. Only fields
     * that actually changed appear; amounts are formatted by
     * the caller (they depend on the receive token's decimals).
     */
    fun diffs(
        old: SwapQuote,
        new: SwapQuote,
        formatAmount: (java.math.BigInteger) -> String,
        formatFee: (BigDecimal) -> String,
        formatImpact: (BigDecimal?) -> String,
    ): List<QuoteFieldDiff> {
        val out = mutableListOf<QuoteFieldDiff>()
        if (new.toAmount != old.toAmount) {
            out += QuoteFieldDiff(
                "You receive",
                formatAmount(old.toAmount),
                formatAmount(new.toAmount),
            )
        }
        if (new.toAmountMin != old.toAmountMin) {
            out += QuoteFieldDiff(
                "Minimum received",
                formatAmount(old.toAmountMin),
                formatAmount(new.toAmountMin),
            )
        }
        val oldFee = comparableFeeUsd(old)
        val newFee = comparableFeeUsd(new)
        if (oldFee != null && newFee != null && newFee.compareTo(oldFee) != 0) {
            out += QuoteFieldDiff("Fees", formatFee(oldFee), formatFee(newFee))
        }
        val oldImpact = SwapService.priceImpactPercent(old.fromAmountUsd, old.toAmountUsd, old.extraReceivedUsd)
        val newImpact = SwapService.priceImpactPercent(new.fromAmountUsd, new.toAmountUsd, new.extraReceivedUsd)
        val impactChanged = when {
            oldImpact == null && newImpact == null -> false
            oldImpact == null || newImpact == null -> true
            else -> newImpact.compareTo(oldImpact) != 0
        }
        if (impactChanged) {
            out += QuoteFieldDiff(
                "Price impact",
                formatImpact(oldImpact),
                formatImpact(newImpact),
            )
        }
        return out
    }
}
