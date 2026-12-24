package com.bawa.wallet.ui

import com.bawa.wallet.prices.PriceService
import com.bawa.wallet.prices.ValuationEntry
import java.math.BigDecimal
import java.math.BigInteger

/**
 * G28 (wave-4 W4-11, gap-audit H9): combined net worth across
 * accounts — the pure aggregation behind the Accounts sheet's
 * "All accounts" figure.
 *
 * The honesty rules are the G1/G3 ones, restated for a sum:
 * - Valuation is [PriceService.totalUsd] itself over the same
 *   price map the current account's hero was computed from
 *   (the Room price cache [PriceService.fetchPrices] maintains)
 *   — there is no second pricing path that could disagree with
 *   the per-account portfolio.
 * - A holding with no price contributes nothing and is COUNTED,
 *   so the sheet can state the exclusion instead of presenting
 *   a partial sum as a whole.
 * - An account the app holds no balance rows for (never opened
 *   since the wallet was created) has NO figure — null, not
 *   zero. It is excluded from the combined sum and the sheet
 *   says why; a fabricated $0 would understate the total while
 *   looking exact.
 * - The combined figure is its own number on its own surface.
 *   Nothing here touches the per-account hero total.
 */
object NetWorthPolicy {

    /** One balance row as the caller knows it (BalanceEntity's
     *  shape, minus storage concerns). [contract] null = native. */
    data class Holding(
        val chainId: Long,
        val contract: String?,
        val rawBalance: BigInteger,
        val decimals: Int,
    )

    /** One account's EVM worth, before any non-EVM fold. */
    data class AccountWorth(
        val index: Int,
        val address: String,
        /** False = the app holds no balance rows for this
         *  account; [evmUsd] is then null (no figure, not $0). */
        val hasData: Boolean,
        val evmUsd: BigDecimal?,
        /** Nonzero holdings with no price in [prices]. */
        val unpricedCount: Int,
    )

    /** One breakdown row as the sheet renders it. */
    data class Row(
        val index: Int,
        val name: String,
        val address: String,
        val isCurrent: Boolean,
        val hasData: Boolean,
        /** EVM total, plus the current account's BTC/SOL value
         *  when this row is the current account. Null = no data. */
        val totalUsd: BigDecimal?,
        val unpricedCount: Int,
        /** QA-008: the account's most recent portfolio snapshot
         *  total, carried only when the row has no live figure
         *  ([totalUsd] null) — the sheet renders it explicitly
         *  AS last-known, and it never enters the combined sum.
         *  Null when the account has never been valued. */
        val lastKnownUsd: BigDecimal? = null,
    )

    data class Combined(
        val rows: List<Row>,
        /** Sum of the rows that have a figure. */
        val combinedUsd: BigDecimal,
        /** Accounts contributing a figure (hasData). */
        val includedAccounts: Int,
        val totalAccounts: Int,
        /** Unpriced nonzero holdings across included accounts. */
        val unpricedHoldings: Int,
        /** Whether the current account's BTC/SOL value is in
         *  the sum (the sheet's scope line reads this). */
        val includesCurrentNonEvm: Boolean,
        /** AUD-021: true when a watch-only account is the one
         *  on screen — it is not among [rows] and contributes
         *  nothing to the sum, and the sheet must say so rather
         *  than presenting the combined figure as the whole
         *  picture. */
        val watchExcluded: Boolean = false,
        /** FIX-ALL BH-202: how many accounts' non-EVM value
         *  is actually in the sum. Partial only when this
         *  is below [totalAccounts] — a cached figure for
         *  every account is a complete fold. */
        val nonEvmAccountsCovered: Int = -1,
    )

    /**
     * Values one account's EVM holdings. [prices] must be the
     * hero's own map shape — (chainId, contract-or-"native")
     * keys with natives already remapped onto their wrapped
     * contracts, exactly as WalletViewModel.updatePricesAndTotal
     * builds it for [PriceService.totalUsd].
     */
    fun valueAccount(
        index: Int,
        address: String,
        holdings: List<Holding>,
        prices: Map<Pair<Long, String>, BigDecimal>,
    ): AccountWorth {
        if (holdings.isEmpty()) {
            return AccountWorth(index, address, hasData = false, evmUsd = null, unpricedCount = 0)
        }
        val entries = holdings.map {
            ValuationEntry(it.chainId, it.contract, it.rawBalance, it.decimals)
        }
        val unpriced = holdings.count { holding ->
            if (holding.rawBalance.signum() <= 0) return@count false
            // Mirror totalUsd's own lookup: a holding is priced
            // exactly when totalUsd finds a price for it.
            val key = holding.contract?.lowercase()
                ?: PriceService.wrappedNative(holding.chainId)?.lowercase()
                ?: return@count true
            (holding.chainId to key) !in prices
        }
        return AccountWorth(
            index = index,
            address = address,
            hasData = true,
            evmUsd = PriceService.totalUsd(entries, prices),
            unpricedCount = unpriced,
        )
    }

    /**
     * Assembles the sheet's rows + combined figure. The current
     * account's row — and only that row — folds in
     * [currentNonEvmUsd]: BTC/SOL values exist only for the
     * account the app has live-fetched, and folding them into
     * another account's row would attribute one account's money
     * to another. Keying is by account index AND address, so a
     * worth computed for a stale account list can never land on
     * the wrong row: a worth whose (index, address) pair matches
     * no account is dropped, and an account with no worth reads
     * as no-data.
     */
    fun combine(
        accounts: List<AccountUi>,
        worths: List<AccountWorth>,
        currentIndex: Int,
        currentNonEvmUsd: BigDecimal,
        // AUD-021: set by the caller when a watch account is
        // selected — recorded on the result so the sheet's
        // scope wording can name the exclusion.
        watchExcluded: Boolean = false,
        // FIX-ALL BH-202: last-known non-EVM USD per account
        // index (the VM caches each account's leg when it
        // lands). Folding only the CURRENT account made the
        // funded account read <$0.01 the moment it stopped
        // being current. A cached leg is that account's own
        // money, keyed by its index — never another's.
        nonEvmByIndex: Map<Int, BigDecimal> = emptyMap(),
        // False when the current leg has not landed (or a
        // watch account cleared it): the zero fold then
        // must not count as coverage.
        currentNonEvmKnown: Boolean = true,
        // QA-008: each account's last-known portfolio total
        // (its newest snapshot), by account index. A row with
        // no live figure carries it as [Row.lastKnownUsd] —
        // displayed as last-known, never summed.
        lastKnownByIndex: Map<Int, BigDecimal> = emptyMap(),
    ): Combined {
        val byKey = worths.associateBy { it.index to it.address.lowercase() }
        var combined = BigDecimal.ZERO
        var included = 0
        var unpricedTotal = 0
        var currentFoldIncluded = false
        var nonEvmCovered = 0
        val rows = accounts.map { account ->
            val worth = byKey[account.index to account.address.lowercase()]
            val isCurrent = account.index == currentIndex
            // FIX-ALL BH-202: this account's own non-EVM leg
            // — live for the current account, last-known
            // cached for the rest. Null = never read.
            val ownNonEvm = nonEvmByIndex[account.index]
                ?: if (isCurrent && currentNonEvmKnown) {
                    currentNonEvmUsd
                } else {
                    null
                }
            if (ownNonEvm != null) nonEvmCovered += 1
            val total = worth?.evmUsd?.let { evm ->
                evm + (ownNonEvm ?: BigDecimal.ZERO)
            } ?: if (ownNonEvm != null && ownNonEvm.signum() > 0) {
                // AUD-082: no EVM figure for the current
                // account, but its BTC/SOL is real money —
                // the fold used to require an EVM total to
                // ride on, so a BTC/SOL-only current account
                // contributed nothing and its row read as
                // "no figure" while the hero showed the money.
                ownNonEvm
            } else {
                null
            }
            if (worth?.hasData == true && total != null) {
                combined += total
                included += 1
                unpricedTotal += worth.unpricedCount
                if (ownNonEvm != null) currentFoldIncluded = true
            } else if (total != null) {
                // AUD-082: the fold-only row — it contributes
                // to the combined figure and counts as
                // included, though hasData stays false (that
                // flag describes the EVM leg only).
                combined += total
                included += 1
                if (ownNonEvm != null) currentFoldIncluded = true
            }
            Row(
                index = account.index,
                name = account.name,
                address = account.address,
                isCurrent = isCurrent,
                hasData = worth?.hasData == true,
                totalUsd = total,
                unpricedCount = worth?.unpricedCount ?: 0,
                // QA-008: last-known fills only the no-figure
                // gap — a live figure always supersedes it.
                lastKnownUsd = if (total == null) lastKnownByIndex[account.index] else null,
            )
        }
        return Combined(
            rows = rows,
            combinedUsd = combined,
            includedAccounts = included,
            totalAccounts = accounts.size,
            unpricedHoldings = unpricedTotal,
            includesCurrentNonEvm = currentFoldIncluded,
            watchExcluded = watchExcluded,
            nonEvmAccountsCovered = nonEvmCovered,
        )
    }
}
