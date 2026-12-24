package com.bawa.wallet.send

/**
 * G14 (GPT-03 §5; wave-4 W4-5): address-poisoning defence —
 * the pure lookalike classifier. An entered address is compared
 * against the local corpus (address book + confirmed outgoing
 * counterparties from this wallet — never inbound transfers,
 * which are the poisoning vector) keyed by canonical form:
 *
 *  - EVM: lowercase; the compared body is the hex without `0x`.
 *  - Bitcoin: bech32 (`bc1…`/`tb1…`) lowercased; base58 forms as-is
 *    (base58 is case-significant).
 *  - Solana: base58 as-is.
 *
 * The ends are the first 4 and last 4 characters of the
 * canonical body. Matching BOTH ends of the same reference
 * while the full address differs is a both-ends lookalike (the
 * takeover case); matching one end only is the inline-banner
 * case. An exact canonical match is the reference itself and
 * is never a lookalike. When several references hit, a
 * both-ends match beats a one-end match.
 *
 * The classifier never substitutes: it reports, the user
 * decides. Corpus reads are on-device and degrade to empty —
 * see the G14 branch file for the CHECK_FAILED adaptation.
 */
object Poisoning {

    enum class Family { EVM, BITCOIN, SOLANA }

    data class Match(
        /** The corpus address the entry resembles, as stored. */
        val reference: String,
        /** The address as entered (resolved), for display. */
        val entered: String,
        val bothEnds: Boolean,
        /** Which single end matched when [bothEnds] is false. */
        val matchedStart: Boolean = false,
    )

    const val END_LENGTH = 4

    fun canonical(address: String, family: Family): String {
        val a = address.trim()
        return when (family) {
            Family.EVM -> a.lowercase()
            // DEEP-FIX (DL-169): testnet bech32 (tb1…) is just
            // as case-insensitive as mainnet bc1… — canonicalise
            // both, or a case-variant tb1 lookalike slipped the
            // first-4/last-4 comparison.
            Family.BITCOIN -> if (
                a.lowercase().startsWith("bc1") || a.lowercase().startsWith("tb1")
            ) a.lowercase() else a
            Family.SOLANA -> a
        }
    }

    /** The string the ends are taken from: EVM hex without the
     *  `0x` prefix; the canonical address itself otherwise. */
    fun body(address: String, family: Family): String {
        val c = canonical(address, family)
        return if (family == Family.EVM) c.removePrefix("0x") else c
    }

    private fun ends(body: String): Pair<String, String>? {
        // Both ends must be real, non-overlapping slices.
        if (body.length <= END_LENGTH * 2) return null
        return body.take(END_LENGTH) to body.takeLast(END_LENGTH)
    }

    /**
     * Null when the entry is clear — including when it IS one
     * of the references (exact canonical match). Otherwise the
     * strongest match: both-ends beats one-end.
     */
    fun classify(
        entered: String,
        references: Collection<String>,
        family: Family,
    ): Match? {
        val enteredBody = body(entered, family)
        val enteredEnds = ends(enteredBody) ?: return null
        var exact = false
        var bothEnds: Match? = null
        var oneEnd: Match? = null
        for (reference in references) {
            val refBody = body(reference, family)
            if (refBody == enteredBody) {
                exact = true // the address itself — never a lookalike
                continue
            }
            val refEnds = ends(refBody) ?: continue
            val start = enteredEnds.first == refEnds.first
            val end = enteredEnds.second == refEnds.second
            when {
                start && end && bothEnds == null -> bothEnds = Match(
                    reference = reference, entered = entered, bothEnds = true,
                )
                (start || end) && oneEnd == null -> oneEnd = Match(
                    reference = reference, entered = entered,
                    bothEnds = false, matchedStart = start,
                )
            }
        }
        if (exact) return null
        return bothEnds ?: oneEnd
    }
}
