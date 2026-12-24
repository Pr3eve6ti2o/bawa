package com.bawa.wallet.ui

import java.math.BigDecimal

/**
 * Manage wallet (16 Dec 2026 reference anatomy): the pure
 * decisions behind the Accounts screen — default names,
 * live search matching, dust formatting and the
 * Total-assets honesty state. The screen only draws what
 * this policy decides, so every rule is unit-testable
 * without a device.
 *
 * Honesty rules, restated for this surface:
 * - A default name is exactly the name the ViewModel
 *   generates ("Account ${index + 1}") and displays exactly
 *   so everywhere (FINAL-TOUR-1 defect 7: Accounts showed
 *   "Account 01" while Home/Settings showed "Account 1").
 *   A custom name — including one
 *   that merely looks like another account's default — is
 *   shown exactly as the user wrote it.
 * - The combined figure comes from [NetWorthPolicy] alone.
 *   When some derived accounts contributed no figure, or
 *   priced holdings were excluded, or non-EVM value covers
 *   only the current account of several, the total is
 *   PARTIAL and is never dressed as an exact whole. Watch
 *   accounts are never in the sum (NetWorthPolicy rows are
 *   derived accounts only) and never make it partial —
 *   they are named as excluded instead.
 * - No figure at all (nothing loaded) is null, never $0.
 */
object ManageWalletPolicy {

    private val defaultName = Regex("""Account (\d+)""")

    /** Display name: "Account 1" for a default name (the
     *  same words Home and Settings show), the custom name
     *  verbatim otherwise. A stored "Account 01" that is
     *  this account's own default normalises to "Account 1". */
    fun displayName(account: AccountUi): String {
        val name = account.name.trim()
        if (name.isEmpty()) return "Account ${account.index + 1}"
        val match = defaultName.matchEntire(name) ?: return account.name
        val number = match.groupValues[1].toIntOrNull() ?: return account.name
        // Only THIS account's generated default normalises; a
        // custom "Account 5" on account index 0 is the user's
        // own label and stays as written.
        return if (number == account.index + 1) "Account $number" else account.name
    }

    /** Live search: name (display + stored) or address,
     *  case-insensitive substring. Blank matches everything. */
    fun matchesAccount(query: String, account: AccountUi): Boolean {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return true
        // RETEST10H: an exact "account N" query names one
        // account; substring matching made "account 1" also
        // match "Account 10".
        val accountQuery = Regex("""account (\d+)""").matchEntire(q)
        if (accountQuery != null) {
            val wanted = accountQuery.groupValues[1].toIntOrNull()
            return wanted == account.index + 1 ||
                account.name.trim().lowercase() == q ||
                displayName(account).lowercase() == q
        }
        val candidates = listOf(
            displayName(account),
            account.name,
            account.address,
        )
        return candidates.any { it.lowercase().contains(q) }
    }

    /** Watch rows search by name, address or ENS name. */
    fun matchesWatch(query: String, watch: WatchAccountUi): Boolean {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return true
        val candidates = listOfNotNull(watch.name, watch.address, watch.ensName)
        return candidates.any { it.lowercase().contains(q) }
    }

    fun filterAccounts(query: String, accounts: List<AccountUi>): List<AccountUi> =
        accounts.filter { matchesAccount(query, it) }

    fun filterWatch(query: String, watch: List<WatchAccountUi>): List<WatchAccountUi> =
        watch.filter { matchesWatch(query, it) }

    /**
     * One account's balance figure, display-currency aware.
     * Dust — a nonzero value under one minor unit of the
     * DISPLAY currency — reads "<$0.01" (or "<€0.01" etc.),
     * never "$0.00" and never rounded up to a whole cent it
     * has not reached. An actual zero stays "$0.00".
     */
    fun formatBalance(usdValue: BigDecimal, fiat: FiatDisplay): String {
        val converted = FiatMoney.convert(usdValue, fiat.rate)
        if (converted.signum() != 0 && converted.abs() < BigDecimal("0.01")) {
            return (if (converted.signum() < 0) "-" else "") +
                "<" + fiat.currency.symbol + "0.01"
        }
        return FiatMoney.formatGrouped(usdValue, fiat.currency, fiat.rate)
    }

    /** The Total-assets state the screen renders. */
    data class TotalState(
        /** Null = no account has a figure yet; never $0. */
        val figureUsd: BigDecimal?,
        /** True when the figure is a floor, not the whole. */
        val partial: Boolean,
        val includedAccounts: Int,
        val totalAccounts: Int,
        val unpricedHoldings: Int,
        val includesCurrentNonEvm: Boolean,
        val watchExcluded: Boolean,
        /** FIX-ALL BH-202: accounts whose non-EVM leg is in
         *  the sum; the "current account only" line and the
         *  partial flag read this, not mere inclusion. */
        val nonEvmAccountsCovered: Int = 0,
    ) {
        /** True when some account's non-EVM leg is missing. */
        val nonEvmIncomplete: Boolean
            get() = totalAccounts > 1 &&
                nonEvmAccountsCovered < totalAccounts
    }

    fun totalState(netWorth: NetWorthPolicy.Combined?, accountCount: Int): TotalState {
        if (netWorth == null) {
            return TotalState(
                figureUsd = null,
                partial = false,
                includedAccounts = 0,
                totalAccounts = accountCount,
                unpricedHoldings = 0,
                includesCurrentNonEvm = false,
                watchExcluded = false,
            )
        }
        // FIX-ALL BH-202: partial only while some
        // account's non-EVM leg has never been read; once
        // every account's leg is cached the fold is
        // complete and ≥ would be a false floor. -1 =
        // legacy construction: current-only fold if the
        // fold is included, complete otherwise.
        val covered = when {
            netWorth.nonEvmAccountsCovered >= 0 ->
                netWorth.nonEvmAccountsCovered
            netWorth.includesCurrentNonEvm -> 1
            else -> netWorth.totalAccounts
        }
        val partial = netWorth.includedAccounts < netWorth.totalAccounts ||
            netWorth.unpricedHoldings > 0 ||
            (netWorth.totalAccounts > 1 && covered < netWorth.totalAccounts)
        return TotalState(
            figureUsd = if (netWorth.includedAccounts > 0) netWorth.combinedUsd else null,
            partial = partial,
            includedAccounts = netWorth.includedAccounts,
            totalAccounts = netWorth.totalAccounts,
            unpricedHoldings = netWorth.unpricedHoldings,
            includesCurrentNonEvm = netWorth.includesCurrentNonEvm,
            watchExcluded = netWorth.watchExcluded,
            nonEvmAccountsCovered = covered,
        )
    }

    /**
     * The rendered total: masked when balances are hidden,
     * "—" when nothing is loaded, and prefixed the floor marker when the
     * sum is partial so it cannot read as an exact whole
     * (a dust total keeps its "<$0.01" shape; the Partial
     * pill and honesty lines carry the qualification there).
     */
    fun formatTotal(state: TotalState, fiat: FiatDisplay, hideBalances: Boolean): String {
        val figure = state.figureUsd ?: return "—"
        if (hideBalances) return BalancePrivacy.MASK
        return formatFigure(figure, fiat, state.partial)
    }

    /**
     * FIX-ALL BH-203: what the incomplete total means, in
     * plain words for the Details dialog the honesty lines
     * now open. One line per actual exclusion; empty when
     * the total is complete (no dialog offered then).
     */
    fun totalExplanation(state: TotalState, hiddenAccounts: Int): List<String> =
        buildList {
            if (state.partial) {
                add("Some holdings aren't counted yet.")
            }
            if (state.includedAccounts < state.totalAccounts) {
                add(
                    "${state.includedAccounts} of ${state.totalAccounts} accounts " +
                        "have loaded. Open an account to load it.",
                )
            }
            if (state.unpricedHoldings > 0) {
                add(
                    if (state.unpricedHoldings == 1) {
                        "1 holding has no price yet, so it isn't counted."
                    } else {
                        "${state.unpricedHoldings} holdings have no price yet, " +
                            "so they aren't counted."
                    },
                )
            }
            if (state.nonEvmIncomplete) {
                add(
                    "Bitcoin, Solana and other non-Ethereum balances " +
                        "count only for accounts you've opened.",
                )
            }
            if (hiddenAccounts > 0) {
                add("Removed accounts aren't counted. Add account brings one back.")
            }
            if (state.watchExcluded) {
                add("The watch-only account you're viewing isn't counted.")
            }
        }

    /** One row's figure with the same partial-floor rule:
     *  a row excluding unpriced holdings reads "≥$x". */
    fun formatRowBalance(usdValue: BigDecimal, fiat: FiatDisplay, partial: Boolean): String =
        formatFigure(usdValue, fiat, partial)

    private fun formatFigure(figure: BigDecimal, fiat: FiatDisplay, partial: Boolean): String {
        // Spec 23 Dec: no ≥ on price numbers; honesty lines
        // + Details carry incompleteness.
        return formatBalance(figure, fiat)
    }

    /**
     * Group collapse vs search: a live search always shows
     * its matches, even when the group was collapsed before
     * searching; clearing the search restores the stored
     * collapse state untouched.
     */
    fun groupRowsVisible(expanded: Boolean, searching: Boolean): Boolean =
        searching || expanded

    /**
     * ANATOMYFIX VH-621: double-tapping Accounts in More
     * landed the second tap on the wallet-group header
     * (same screen position), collapsing the group — Manage
     * wallet with zero account rows and no explanation.
     * Group/watch collapse toggles ignore taps in the first
     * [ENTRY_TAP_GUARD_MS] after the screen composes: a
     * deliberate collapse is never that fast, a navigation
     * double-tap always is.
     */
    const val ENTRY_TAP_GUARD_MS: Long = 600L

    fun collapseToggleAllowed(elapsedSinceEntryMs: Long): Boolean =
        elapsedSinceEntryMs >= ENTRY_TAP_GUARD_MS

    // ---- C3 item 10: Remove wallet = hide/restore ----
    // Accounts are contiguous BIP-44 indices of one phrase;
    // an account cannot be deleted, only hidden from this
    // wallet. The visible set is persisted; absent = all.

    /** Visible indices from the stored set, bounded to
     *  [0, count) and never empty (a corrupt/empty set falls
     *  back to every account — the wallet must always show
     *  at least one of its own accounts). */
    fun visibleIndices(stored: Set<String>?, count: Int): List<Int> {
        if (count <= 0) return emptyList()
        if (stored == null) return (0 until count).toList()
        val parsed = stored.mapNotNull { it.toIntOrNull() }
            .filter { it in 0 until count }.distinct().sorted()
        return parsed.ifEmpty { (0 until count).toList() }
    }

    /** Hidden indices inside [0, count), lowest first. */
    fun hiddenIndices(visible: List<Int>, count: Int): List<Int> =
        (0 until count).filter { it !in visible }

    /** The last visible account can never be removed. */
    fun canRemove(visible: List<Int>, index: Int): Boolean =
        visible.size > 1 && index in visible

    /** Selection after removing [removed]: unchanged unless
     *  the removed account was selected (and no watch
     *  account is active), then the first remaining visible. */
    fun selectionAfterRemove(
        visibleAfter: List<Int>,
        removed: Int,
        selected: Int,
        watching: Boolean,
    ): Int = if (!watching && removed == selected) {
        visibleAfter.firstOrNull() ?: selected
    } else {
        selected
    }

    /** Add wallet restores the lowest hidden index first;
     *  only with none hidden does it derive the next index. */
    fun restoreCandidate(visible: List<Int>, count: Int): Int? =
        hiddenIndices(visible, count).firstOrNull()
}
