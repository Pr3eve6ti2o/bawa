package com.bawa.wallet.swap

import com.bawa.wallet.qr.AddressValidation
import java.math.BigDecimal
import java.math.BigInteger

/**
 * G16 (audit §1.4 W2; GPT-04 §1.3): the swap token picker's
 * identity model and its ordering / filtering rules — pure, so
 * the picker discipline is pinned by JVM tests and the sheet
 * itself only renders.
 *
 * A token's identity is (chain, contract); a null contract is
 * the chain's native asset. Two options with the same identity
 * are the same token — the same symbol on five chains is five
 * different options, never merged.
 */
data class SwapTokenKey(val chainId: Long, val contract: String?) {
    fun sameToken(other: SwapTokenKey): Boolean =
        chainId == other.chainId &&
            (contract?.equals(other.contract, ignoreCase = true) ?: (other.contract == null))
}

/** One row of the picker sheet. [verified] means bundled-registry
 *  membership (or the native asset); a held token the registry
 *  does not carry is unverified even though the user holds it. */
data class PickerOption(
    val key: SwapTokenKey,
    val symbol: String,
    val name: String,
    val decimals: Int,
    val verified: Boolean,
    val heldRaw: BigInteger? = null,
    val usdValue: BigDecimal? = null,
    // REDO C3: catalogue tier/source. verified = wallet registry/native only.
    val flagged: Boolean = false,
    val source: String = "local",
    val sourceVerified: Boolean = false,
)

object SwapPickerPolicy {

    /**
     * GPT-04 §1.3 ordering: verified first; then held, by fiat
     * value descending; unknown price last within a tier; then
     * symbol, chain, contract as stable tie-breaks.
     */
    fun order(options: List<PickerOption>): List<PickerOption> =
        options.sortedWith(
            compareByDescending<PickerOption> { it.verified }
                .thenByDescending { it.heldRaw != null }
                .thenBy { it.usdValue == null }
                .thenByDescending { it.usdValue ?: BigDecimal.ZERO }
                .thenBy { it.symbol.lowercase() }
                .thenBy { it.key.chainId }
                .thenBy { it.key.contract?.lowercase() ?: "" },
        )

    /** Local filter only: name / symbol / contract substring,
     *  plus the chain filter (null = all networks). */
    fun filter(options: List<PickerOption>, query: String, chainId: Long?): List<PickerOption> {
        val q = query.trim().lowercase()
        return options.filter { option ->
            (chainId == null || option.key.chainId == chainId) &&
                (q.isEmpty() ||
                    option.symbol.lowercase().contains(q) ||
                    option.name.lowercase().contains(q) ||
                    (option.key.contract?.lowercase()?.contains(q) == true))
        }
    }

    /** The query IS a full EVM address (an exact-address search),
     *  returned trimmed; null otherwise. */
    fun exactAddress(query: String): String? {
        val q = query.trim()
        return if (AddressValidation.isValidEvmAddress(q)) q else null
    }

    /** Row subtitle: name + chain, never duplicated. Native
     *  rows carry the chain as their name (Unichain native
     *  name = "Unichain"), so blindly appending the chain
     *  rendered "Unichain · Unichain" (batch 11 minor).
     *  Also covers a name already ending in the chain tag. */
    fun subtitle(name: String, chainName: String): String {
        val n = name.trim(); val c = chainName.trim()
        return when {
            c.isEmpty() -> n
            n.isEmpty() -> c
            n.equals(c, ignoreCase = true) -> n
            n.endsWith("· $c", ignoreCase = true) -> n
            else -> "$n · $c"
        }
    }

    /** C1: why a picker search is empty, so the sheet can
     *  say something true instead of a bare no-match that
     *  reads as "tokens are not displaying" (Phase B:
     *  SOL/PEPE searches showed no rows and no visible
     *  empty text under the chip wall). */
    enum class EmptyReason { NO_OPTIONS, NON_EVM_SYMBOL, NO_MATCH }

    /** Well-known non-EVM natives a user may search for in
     *  this EVM picker. They can never match an option —
     *  the sheet names that instead of implying a bug. */
    // BH-101: SOL/TON are pickable (Solana/TON scopes), so
    // they no longer belong in the dead-end set.
    val NON_EVM_SYMBOLS: Set<String> = setOf(
        "BTC", "XRP", "ADA", "DOGE", "LTC",
        "BCH", "XLM", "TRX", "DOT", "NEAR", "ATOM", "ALGO",
        "APT", "SUI", "HBAR", "FIL", "ICP",
    )

    fun emptyReason(
        options: List<PickerOption>,
        query: String,
        filteredEmpty: Boolean,
    ): EmptyReason? {
        if (!filteredEmpty) return null
        if (options.isEmpty()) return EmptyReason.NO_OPTIONS
        val q = query.trim().uppercase()
        // Exact symbol only: "SOLANA" as a name search or a
        // longer query containing SOL stays a plain no-match.
        return if (q in NON_EVM_SYMBOLS) {
            EmptyReason.NON_EVM_SYMBOL
        } else {
            EmptyReason.NO_MATCH
        }
    }

    /** Index of the currently selected token in [options],
     *  or -1 — the sheet scrolls it into view on open and
     *  marks it, so the current pick is never a mystery. */
    fun selectedIndex(
        options: List<PickerOption>,
        selected: SwapTokenKey?,
    ): Int = if (selected == null) {
        -1
    } else {
        options.indexOfFirst { it.key.sameToken(selected) }
    }

    /** The opposite side's token never appears as an option. */
    fun isExcluded(option: PickerOption, opposite: SwapTokenKey?): Boolean =
        opposite != null && option.key.sameToken(opposite)
}
