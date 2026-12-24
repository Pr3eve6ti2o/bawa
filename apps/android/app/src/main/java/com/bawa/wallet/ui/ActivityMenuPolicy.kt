package com.bawa.wallet.ui

/**
 * DS-7 (MAPPING S13) — the Activity row's long-press menu:
 * which items it carries, in which order.
 *
 * The menu is COSS's Menu / Context Menu translated
 * (coss-CATALOGUE §B): a long-press consolidates the
 * actions a row already owns. It invents nothing — every
 * item is an action the transaction detail one tap away
 * already offers (copy the hash, open in the explorer) or
 * the row itself already carries inline (the pending
 * row's speed-up / attempt-cancel, W2C1). The inline
 * actions stay exactly as shipped; the menu is a second
 * door to the same rooms.
 *
 * The explorer item follows the detail's own discipline:
 * the detail withholds its explorer button from a suspect
 * entry (G18 — an entry carrying any safety flag), so the
 * menu withholds it on the same fact. Copying a hash is
 * offered for every entry, as the detail offers it for
 * every entry: a hash is a public identifier, and the
 * copy is how a user checks it elsewhere.
 */
object ActivityMenuPolicy {

    /** The menu's items, in render order. */
    enum class Item { COPY_HASH, VIEW_ON_EXPLORER, SPEED_UP, ATTEMPT_CANCEL }

    /**
     * The items for one row. [hasSpeedUp] / [hasAttemptCancel]
     * are the row's own inline-action presences (the host
     * passes a callback only for a pending intent it can
     * replace); the replacement items additionally require
     * the row to be pending, so a settled row can never be
     * offered a replacement it cannot perform.
     */
    fun items(
        pending: Boolean,
        suspect: Boolean,
        hasExplorer: Boolean,
        hasSpeedUp: Boolean,
        hasAttemptCancel: Boolean,
    ): List<Item> = buildList {
        add(Item.COPY_HASH)
        if (hasExplorer && !suspect) add(Item.VIEW_ON_EXPLORER)
        if (pending && hasSpeedUp) add(Item.SPEED_UP)
        if (pending && hasAttemptCancel) add(Item.ATTEMPT_CANCEL)
    }
}
