package com.bawa.wallet.ui

/**
 * Makeover VI navigation policy (Bawa, 14 Dec 2026):
 * "Remove the NFTs button and add browser button there."
 *
 * The bottom bar keeps the filled-pill style and exactly five
 * destinations: Home, Send, Swap, Browser, More. Browser is the
 * DApps directory (Discover), link-only — no site connection;
 * dapps still open in the user's own browser — the wallet renders
 * no dapp content. NFTs and Positions live behind More (and the
 * Home Tokens/NFTs tabs + footer rows), never in the bar.
 */
enum class NavSlot { HOME, SEND, SWAP, BROWSER, MORE }

object NavPolicy {
    /**
     * Batch9 captures: NFTs entered from More reuse the Home
     * tab's Collectibles segment, so the destination looked
     * like a tab root and system Back EXITED the app instead
     * of returning to More. Back returns to More exactly
     * when the segment was entered from More; the Home
     * segment tapped directly keeps tab-root Back.
     */
    fun nftBackReturnsToMore(
        enteredFromMore: Boolean,
        collectiblesSegment: Boolean,
    ): Boolean = enteredFromMore && collectiblesSegment

    /**
     * Batch11: the Settings hub is entered from More (and
     * from search / backup / About focus routes) but hosted
     * as a tab destination, so system Back at the hub exited
     * the app — the batch9 NFT shape again. Settings is
     * never a bottom-bar slot (More stays highlighted), so
     * hub Back always returns to More, its parent. A
     * Settings sub-screen's own BackHandler composes later
     * and wins first, returning to the hub; the next Back
     * reaches this rule.
     */
    fun settingsHubBackReturnsToMore(tabIsSettings: Boolean): Boolean =
        tabIsSettings

    /**
     * C1: Back from a non-Home tab root (Browser confirmed
     * Phase B, Send/Swap/More same class) returns Home
     * instead of exiting the app. Home itself keeps
     * platform Back (exit). In-tab handlers (DApp browser,
     * Learn reader, Settings sub-screens) compose later
     * and win first.
     */
    fun tabBackReturnsHome(tabIsHome: Boolean): Boolean = !tabIsHome

    fun items(): List<NavSlot> = listOf(
        NavSlot.HOME,
        NavSlot.SEND,
        NavSlot.SWAP,
        NavSlot.BROWSER,
        NavSlot.MORE,
    )
}
