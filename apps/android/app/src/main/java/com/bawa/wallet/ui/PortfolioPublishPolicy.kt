package com.bawa.wallet.ui

/**
 * DEEP-LEVEL F-01 / F-02 (ui-core audit): the publish-boundary
 * rules for the EVM portfolio refresh
 * (`WalletViewModel.rebuildAssets` / `updatePricesAndTotal` /
 * `refreshAll`).
 *
 * F-01 (High): the AUD-017 guard in `rebuildAssets` tested the
 * account owner ONCE at entry, then `updatePricesAndTotal`
 * suspended through the price fetches and afterwards
 * republished `_assets` / `_totalUsd` and ran the snapshot/P&L
 * write unconditionally — an account switch mid-fetch could
 * snapshot the previous account's total under the new account
 * and land its rows/total on the new account's home. This is
 * the publish-time rule the sibling paths already apply
 * (`NonEvmRefreshPolicy.mayPublish`, `loadNetWorth`'s QA-008
 * guard): a refresh may publish — rows, total AND the snapshot
 * call that follows them — only while the account it launched
 * for is still the account on screen. The check is re-run
 * immediately before EACH publish leg (the unpriced rows, the
 * cache seed, the fresh figures + snapshot), never just once.
 *
 * F-02 (Medium): `refreshAll`'s failure leg publishes through
 * the same boundary — a stale account's failed refresh must
 * not mark the NEW account's hero as failed. [mayPublish] is
 * that rule too (the success leg above it was already guarded;
 * the catch was not).
 *
 * The comparison mirrors the AUD-017 entry guard it extends —
 * case-insensitive address equality, and a null current
 * address never matches (nothing is on screen to publish for).
 * The entry guard itself is unchanged and NOT replaced by
 * this: entry and publish are two separate checks.
 */
object PortfolioPublishPolicy {

    /**
     * The publish guard: work launched for [owner] may publish
     * only while [currentAddress] still names that account.
     */
    fun mayPublish(owner: String, currentAddress: String?): Boolean =
        currentAddress?.equals(owner, ignoreCase = true) == true

    /**
     * MAKEOVER IV step 4 round 2 (airplane-mode proof):
     * BalanceService.refresh never throws for a dead
     * network — every chain reports false in its result
     * map. refreshAll ignored that map and published
     * success + "Updated now" over a $0.00 total with no
     * failure banner. All-chains-failed is a failed
     * refresh; any chain landing is a landed refresh
     * (failed chains keep cached/dash rows).
     */
    fun refreshFailed(chainResults: Map<Long, Boolean>): Boolean =
        chainResults.isNotEmpty() && chainResults.values.none { it }
}
