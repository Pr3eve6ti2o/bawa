package com.bawa.wallet.ui

import java.math.BigDecimal
import java.math.BigInteger

/**
 * AUD-001 + AUD-016 (2026-12 re-audit): the publish-boundary
 * rules for the BTC/SOL refresh (`WalletViewModel.refreshNonEvm`).
 *
 * AUD-001 (High): the refresh launched for one account used to
 * publish its rows — and then feed the snapshot/P&L write —
 * with no owner check, so an account switch mid-refresh landed
 * the PREVIOUS account's BTC/SOL balances under the new
 * account and corrupted its stored P&L baseline. The EVM-side
 * loads in the same file (loadActivity, loadPositions,
 * homeApprovals) already guard their publishes on the captured
 * owner; [mayPublish] is that same rule, named once: a refresh
 * may publish (rows AND the snapshot call that follows them)
 * only while the account it launched for is still the account
 * on screen.
 *
 * AUD-016: a failed BTC/SOL balance read used to publish a
 * ZERO balance (`btcBal ?: BigInteger.ZERO`) — a fabricated
 * "0 BTC / 0 SOL" indistinguishable from holding nothing. The
 * SPL leg of the same refresh already held the opposite rule
 * ("a failed read is not a zero balance"); [nativeEntry]
 * applies it to the native entries: a failed read keeps the
 * previous entry for the same address when one exists, and
 * otherwise publishes an entry whose balance is explicitly
 * UNKNOWN ([WalletViewModel.NonEvmUi.balanceKnown] = false,
 * rendered as unavailable — never as a zero).
 */
object NonEvmRefreshPolicy {

    /**
     * The publish guard: the refresh launched for
     * ([launchedAddress], [launchedIndex]) may publish only
     * while both still name the current account.
     */
    fun mayPublish(
        launchedAddress: String?,
        launchedIndex: Int,
        currentAddress: String?,
        currentIndex: Int,
    ): Boolean = launchedAddress == currentAddress && launchedIndex == currentIndex

    /**
     * Builds one native (BTC/SOL) entry from a refresh read.
     * [balanceRaw] null means the read FAILED: keep [previous]
     * when it is this address's own entry, else an entry with
     * an unknown balance (zero placeholder figure, never
     * presented — the UI renders the unknown state and the
     * send path stays closed because the figure is not real).
     */
    fun nativeEntry(
        previous: WalletViewModel.NonEvmUi?,
        kind: String,
        name: String,
        symbol: String,
        address: String,
        balanceRaw: BigInteger?,
        decimals: Int,
        usdPrice: BigDecimal?,
        usdValue: BigDecimal?,
        changeH24: BigDecimal?,
    ): WalletViewModel.NonEvmUi {
        if (balanceRaw != null) {
            // FIX-ALL BH-307 (W5e trace 4): balance landed
            // but the spot price failed — the known value
            // must not be discarded. Revalue the fresh
            // balance at the previous entry's price (same
            // kind+address only) instead of publishing
            // usdValue=null, which zeroed the leg in the
            // hero fold. No previous price: honestly
            // unpriced, counted by HomeTotalPolicy.
            val prevPrice = previous
                ?.takeIf { it.kind == kind && it.address == address }
                ?.usdPrice
            val price = usdPrice ?: prevPrice
            val value = usdValue ?: price?.let {
                BigDecimal(balanceRaw).movePointLeft(decimals) * it
            }
            return WalletViewModel.NonEvmUi(
                kind, name, symbol, address, balanceRaw, decimals,
                price, value, changeH24, balanceKnown = true,
            )
        }
        if (previous != null && previous.kind == kind && previous.address == address) {
            return previous
        }
        return WalletViewModel.NonEvmUi(
            kind, name, symbol, address, BigInteger.ZERO, decimals,
            usdPrice, usdValue = null, changeH24 = changeH24, balanceKnown = false,
        )
    }
}
