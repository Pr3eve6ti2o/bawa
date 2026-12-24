package com.bawa.wallet.nonevm

/**
 * DSGN-224 (decision-free parts): BTC fee-bumping (RBF/CPFP)
 * and SOL priority-fee bumping.
 *
 * BTC: new spends signal BIP-125 replaceability
 * ([RBF_SEQUENCE]) on BTC/LTC — without the signal a stuck
 * transaction can only be CPFP'd. A replacement must obey
 * BIP-125: it spends at least one input of the original,
 * pays a strictly higher absolute fee, and pays for its own
 * bandwidth at the incremental relay rate. [validateRbf]
 * is that rule, pure and total. CPFP: a child spending the
 * parent's change output lifts the package rate;
 * [cpfpChildFeeSats] computes the child fee that reaches a
 * target package rate, refusing when the change output
 * cannot carry it.
 *
 * SOL: there is no replacement — a stuck transaction is
 * re-sent with a fresh blockhash and a priority fee
 * (micro-lamports per compute unit). [solPriorityFee]
 * converts a lamport budget to the per-CU price with a hard
 * cap, so a bump can never silently cost more than shown.
 */
object TxReplacement {

    /** BIP-125 opt-in signalling sequence (0xfffffffd). */
    const val RBF_SEQUENCE: Long = 0xfffffffdL
    const val FINAL_SEQUENCE: Long = 0xffffffffL

    /** Chains where BIP-125 signalling is meaningful here. */
    fun signalsRbf(kind: String): Boolean = kind == "BTC" || kind == "LTC"

    fun sequenceFor(kind: String): Long =
        if (signalsRbf(kind)) RBF_SEQUENCE else FINAL_SEQUENCE

    sealed interface Verdict {
        data object Ok : Verdict
        data class Fail(val reason: String) : Verdict
    }

    /**
     * BIP-125 replacement validation. [originalInputs] and
     * [replacementInputs] are "txid:vout" outpoints.
     */
    fun validateRbf(
        originalInputs: Set<String>,
        replacementInputs: Set<String>,
        originalFeeSats: Long,
        replacementFeeSats: Long,
        replacementVsize: Long,
        incrementalRelaySatPerVb: Long = 1,
    ): Verdict {
        if (originalInputs.isEmpty() || replacementInputs.isEmpty()) {
            return Verdict.Fail("A replacement needs the original transaction's inputs.")
        }
        if (replacementInputs.intersect(originalInputs).isEmpty()) {
            return Verdict.Fail("A replacement must spend at least one input of the original.")
        }
        if (replacementFeeSats <= originalFeeSats) {
            return Verdict.Fail("A replacement must pay a higher fee than the original.")
        }
        val bandwidthCost = replacementVsize * incrementalRelaySatPerVb
        if (replacementFeeSats - originalFeeSats < bandwidthCost) {
            return Verdict.Fail(
                "The fee increase must also pay for the replacement's own size " +
                    "($bandwidthCost sats at $incrementalRelaySatPerVb sat/vB).",
            )
        }
        return Verdict.Ok
    }

    /**
     * Child fee (sats) so (parent+child) reaches
     * [targetSatPerVb] over the package vsize. Null when the
     * change output cannot carry the fee and leave a
     * non-dust output.
     */
    fun cpfpChildFeeSats(
        parentFeeSats: Long,
        parentVsize: Long,
        childVsize: Long,
        targetSatPerVb: Long,
        changeSats: Long,
        dustSats: Long = 546,
    ): Long? {
        if (parentVsize <= 0 || childVsize <= 0 || targetSatPerVb <= 0) return null
        val needed = targetSatPerVb * (parentVsize + childVsize) - parentFeeSats
        val childFee = maxOf(needed, childVsize) // at least 1 sat/vB for the child itself
        return if (changeSats - childFee > dustSats) childFee else null
    }

    // ---------- SOL priority fee ----------

    /** Default compute-unit limit for a plain SOL transfer. */
    const val SOL_TRANSFER_CU: Long = 200_000

    /** Hard cap: a bump never prices above this per CU. */
    const val MAX_MICRO_LAMPORTS_PER_CU: Long = 1_000_000

    data class SolPriority(val microLamportsPerCu: Long, val computeUnits: Long, val maxFeeLamports: Long)

    /**
     * Converts a total priority-fee budget (lamports, as
     * shown in review) to the per-CU price. The resulting
     * maximum fee never exceeds the budget.
     */
    fun solPriorityFee(budgetLamports: Long, computeUnits: Long = SOL_TRANSFER_CU): SolPriority? {
        if (budgetLamports <= 0 || computeUnits <= 0) return null
        // Overflow-safe: a budget at/over the cap's cost prices at the cap.
        val capCost = (MAX_MICRO_LAMPORTS_PER_CU * computeUnits) / 1_000_000
        if (budgetLamports >= capCost) {
            return SolPriority(MAX_MICRO_LAMPORTS_PER_CU, computeUnits, capCost)
        }
        val perCu = (budgetLamports * 1_000_000) / computeUnits
        if (perCu <= 0) return null
        val capped = minOf(perCu, MAX_MICRO_LAMPORTS_PER_CU)
        val maxFee = (capped * computeUnits) / 1_000_000
        return SolPriority(capped, computeUnits, maxFee)
    }
}
