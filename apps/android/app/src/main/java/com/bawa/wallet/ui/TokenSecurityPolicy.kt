package com.bawa.wallet.ui

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

/**
 * PR-2 (pipeline plan 2.6 ADAPT): the token page Security
 * section's pure decision layer — raw chain reads in, worded
 * signals out. The honesty rules are the section's whole
 * point, and they live here so they are JVM-pinned:
 *
 *  - A signal is CHECKED only when a real read settles it.
 *    Everything else is COULDNT_CHECK and renders as the VU7
 *    "Couldn't check" chip — never a guessed value, never a
 *    green tick for an unchecked signal, never a zero dressed
 *    as a fact.
 *  - EVM holder data exists where a keyless holder source
 *    covers the chain: its Blockscout instance, or (batch 6)
 *    GeckoTerminal token-info, probed keyless 19 Dec 2026
 *    (holders.count + distribution top_10 on BSC/Ethereum/
 *    Solana). On an uncovered chain the holder signals are
 *    chips even if a fact somehow arrived — coverage is
 *    decided here, not trusted from the caller. The
 *    [EvmFacts.blockscoutCovered] field carries that combined
 *    coverage (name kept for construction compatibility).
 *  - EVM "New supply" is ALWAYS a chip: no outside read
 *    settles ERC-20 mintability in general (mint may be
 *    role-gated, permissionless, or behind a proxy), so the
 *    section shows the row and declines to guess — the
 *    plan's rule applied literally. On Solana the mint
 *    account itself settles it exactly, so there the signal
 *    is checked.
 *  - The contract-owner signal is checked only where an
 *    `owner()` read returned a full address word: zero =
 *    renounced, non-zero = held. A revert, an empty return
 *    or a transport failure is UNREADABLE — a chip, not a
 *    verdict.
 */
object TokenSecurityPolicy {

    enum class State { CHECKED, COULDNT_CHECK }

    /** One section row: [value] is set exactly when CHECKED. */
    data class Signal(
        val key: String,
        val label: String,
        val state: State,
        val value: String?,
    )

    /** The three honest outcomes of an `owner()` read. */
    enum class OwnerRead { RENOUNCED, HELD, UNREADABLE }

    /** Raw EVM facts (TokenSecurityService's reads, each
     *  nullable where its own leg can fail independently). */
    data class EvmFacts(
        val blockscoutCovered: Boolean,
        val holdersCount: Long?,
        val top10SharePct: BigDecimal?,
        val owner: OwnerRead,
        // SIMP (token-detail enrichment): two raw facts the
        // reads already produce but the signals discard —
        // the token's total supply (parseTokenInfo reads it
        // for the top-10 denominator) and, when the owner is
        // HELD, the owner address itself (the owner() word
        // carries it; parseOwnerResult keeps only the
        // verdict). Defaulted so every existing construction
        // compiles unchanged; the section renders them as
        // plain fact rows under the signals, never as
        // signals — neither carries a verdict.
        val totalSupplyRaw: java.math.BigInteger? = null,
        val ownerAddress: String? = null,
    )

    /** Raw Solana facts: [mintRead] false means the mint
     *  account could not be read or parsed, in which case the
     *  authority fields carry no meaning. When [mintRead] is
     *  true a null authority is an exact fact (none exists). */
    data class SolFacts(
        val mintRead: Boolean,
        val mintAuthority: String?,
        val freezeAuthority: String?,
        // Batch 3: SPL total supply (getTokenSupply).
        val totalSupplyRaw: java.math.BigInteger? = null,
        val supplyDecimals: Int? = null,
        // Batch 6: GT token-info holders (keyless).
        val holdersCount: Long? = null,
        val top10SharePct: BigDecimal? = null,
    )

    /** The VU7 word for an unsettled signal (Widgets.kt's
     *  StatusChip carries it verbatim). */
    const val COULDNT_CHECK = "Couldn't check"

    private fun checked(key: String, label: String, value: String): Signal =
        Signal(key, label, State.CHECKED, value)

    private fun chip(key: String, label: String): Signal =
        Signal(key, label, State.COULDNT_CHECK, null)

    /** "12,483" — the holders count as a grouped integer. */
    fun formatHolders(count: Long): String =
        NumberFormat.getIntegerInstance(Locale.US).format(count)

    /** "38.2% of supply" — one decimal, half-up. */
    fun formatTopShare(pct: BigDecimal): String =
        pct.setScale(1, RoundingMode.HALF_UP).toPlainString() + "% of supply"

    /**
     * SIMP: a raw total supply as whole tokens — the exact
     * count, grouped, with any fractional remainder kept to
     * at most 4 places (a supply is a count, not a price;
     * dust beyond 4 places is not information). Null when
     * the raw value is not positive: an unreadable supply
     * renders no row, never a zero.
     */
    fun formatSupply(raw: java.math.BigInteger, decimals: Int): String? {
        if (raw.signum() <= 0) return null
        val whole = BigDecimal(raw).movePointLeft(decimals)
        val scaled = whole.setScale(4, RoundingMode.DOWN).stripTrailingZeros()
        val parts = scaled.toPlainString().split('.')
        val grouped = NumberFormat.getIntegerInstance(Locale.US)
            .format(parts[0].toLongOrNull() ?: return null)
        return if (parts.size == 2) "$grouped.${parts[1]}" else grouped
    }

    fun evmSignals(facts: EvmFacts): List<Signal> {
        val holdersCount = facts.holdersCount
        val topShare = facts.top10SharePct
        return listOf(
        if (facts.blockscoutCovered && holdersCount != null) {
            checked("holders", "Holders", formatHolders(holdersCount))
        } else {
            chip("holders", "Holders")
        },
        if (facts.blockscoutCovered && topShare != null) {
            checked("top10", "Top 10 holders", formatTopShare(topShare))
        } else {
            chip("top10", "Top 10 holders")
        },
        when (facts.owner) {
            OwnerRead.RENOUNCED -> checked("owner", "Contract owner", "Renounced")
            OwnerRead.HELD -> checked("owner", "Contract owner", "Not renounced")
            OwnerRead.UNREADABLE -> chip("owner", "Contract owner")
        },
        // No outside read settles ERC-20 mintability in
        // general — the row exists, the value declines.
        chip("supply", "New supply"),
        )
    }

    fun solSignals(facts: SolFacts): List<Signal> = listOf(
        // Batch 6: GT token-info is the Solana holder source;
        // absent facts stay chips, never a guessed figure.
        if (facts.holdersCount != null) {
            checked("holders", "Holders", formatHolders(facts.holdersCount))
        } else {
            chip("holders", "Holders")
        },
        if (facts.top10SharePct != null) {
            checked("top10", "Top 10 holders", formatTopShare(facts.top10SharePct))
        } else {
            chip("top10", "Top 10 holders")
        },
        if (!facts.mintRead) {
            chip("supply", "New supply")
        } else if (facts.mintAuthority == null) {
            checked("supply", "New supply", "Fixed — no mint authority")
        } else {
            checked("supply", "New supply", "Possible — mint authority active")
        },
        if (!facts.mintRead) {
            chip("freeze", "Freeze authority")
        } else if (facts.freezeAuthority == null) {
            checked("freeze", "Freeze authority", "None — balances can't be frozen")
        } else {
            checked("freeze", "Freeze authority", "Active — balances can be frozen")
        },
    )
}
