package com.bawa.wallet.ui

/**
 * DEEP-LEVEL F-05 (ui-core audit): AppRoot's Send-entry
 * preselection rules — the one decision every Send entry
 * point shares, stated once so the entry points cannot drift
 * apart again.
 *
 * Send has two entry shapes:
 * - PLAIN entry — the bottom Send tab itself, the Portfolio /
 *   Activity / search / contacts / scan routes that start a
 *   manual send with no asset in hand. The preselection is
 *   ALWAYS cleared: the user starts from the asset picker,
 *   never from whatever a token page selected earlier.
 * - TOKEN-PAGE entry — the token page's Send action for one
 *   specific asset. The preselection is exactly that asset.
 *
 * The audit found the bottom-tab click was the one plain
 * entry that did NOT clear: its hand-maintained mega-reset
 * cleared `selectedAsset`, `receiveAsset` and `swapAsset`
 * but missed `sendAsset`, so a token-page preselection
 * survived into a later plain tab entry while every other
 * plain route cleared it. The tab click now routes through
 * [sendAssetOnPlainTabEntry] like the rule it was missing.
 */
object TabEntryPolicy {

    /** The Send preselection after a PLAIN entry: none,
     *  whatever was preselected before. */
    fun sendAssetOnPlainTabEntry(current: AssetRow?): AssetRow? = null

    /** The Send preselection after a TOKEN-PAGE entry: the
     *  page's own asset, unchanged. */
    fun sendAssetOnTokenPageEntry(asset: AssetRow): AssetRow? = asset
}
