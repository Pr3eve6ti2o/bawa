package com.bawa.wallet.ui

/**
 * DS-7 (MAPPING S19) — the Accounts card stack's pure
 * decisions.
 *
 * Aceternity's Card Stack cycles cards through a fanned
 * stack on a timer (aceternity-CATALOGUE §B); the touch
 * translation mapped for the Accounts head is a swipeable
 * stack: the current account's card in front, the next
 * accounts fanned behind it, a horizontal swipe cycling
 * the stack. This policy decides everything about that
 * cycle — which account is in front, what order the stack
 * renders in, how many cards peek from behind, and which
 * account a swipe lands on — so the surface only draws
 * what it is told.
 *
 * The cycle is over the derived-account list in its own
 * order, wrapping at both ends (the source stack is a
 * cycle, not a pager). A swipe is a *selection*: the
 * target this policy returns is a BIP-44 index, and the
 * surface hands it to the same `WalletViewModel`
 * selection entry point the management list's rows use —
 * there is no second switch path, so the B21 switch
 * semantics (signer + balance-observer restart) are the
 * stack's by construction.
 *
 * The same file decides the Portfolio chip's mini stack
 * (Magic UI's Avatar Circles via the mapping): the discs
 * behind the chip's own are the accounts the cycle would
 * visit next, in cycle order, capped — plus the count of
 * the accounts no disc represents.
 */
object AccountStackPolicy {

    /** Cards fanned behind the front card at most. */
    const val MAX_PEEKS = 2

    /** Horizontal travel (dp) a swipe must cover to cycle. */
    const val SWIPE_THRESHOLD_DP = 56

    /** Mini discs the Portfolio chip shows behind its own. */
    const val CHIP_MAX_MINI_DISCS = 2

    /** Each peek card drops this far below the front card. */
    const val PEEK_DROP_DP = 8

    /** Each peek card insets this far on both sides. */
    const val PEEK_INSET_DP = 12

    /** Which way a swipe cycles the stack. */
    enum class Direction { NEXT, PREVIOUS }

    /**
     * The list position of the front card: the selected
     * account's position in the list's own order. A
     * selection the list doesn't hold (a stale index)
     * fronts the first account rather than nothing.
     */
    fun frontPosition(accounts: List<AccountUi>, selectedIndex: Int): Int {
        if (accounts.isEmpty()) return 0
        val position = accounts.indexOfFirst { it.index == selectedIndex }
        return if (position >= 0) position else 0
    }

    /**
     * The stack's render order: the front account first,
     * then the accounts the cycle visits after it, wrapping
     * around the list's end. Peeks are drawn from the head
     * of this list, behind the front card.
     */
    fun stackOrder(accounts: List<AccountUi>, selectedIndex: Int): List<AccountUi> {
        if (accounts.isEmpty()) return emptyList()
        val front = frontPosition(accounts, selectedIndex)
        return List(accounts.size) { offset -> accounts[(front + offset) % accounts.size] }
    }

    /** Cards fanned behind the front card for [accountCount] accounts. */
    fun peekCount(accountCount: Int): Int =
        minOf(MAX_PEEKS, (accountCount - 1).coerceAtLeast(0))

    /**
     * The BIP-44 index a cycle in [direction] selects, or
     * null when there is nothing to cycle to (fewer than
     * two accounts).
     */
    fun targetIndex(
        accounts: List<AccountUi>,
        selectedIndex: Int,
        direction: Direction,
    ): Int? {
        if (accounts.size < 2) return null
        val position = frontPosition(accounts, selectedIndex)
        val target = when (direction) {
            Direction.NEXT -> (position + 1) % accounts.size
            Direction.PREVIOUS -> (position - 1 + accounts.size) % accounts.size
        }
        return accounts[target].index
    }

    /**
     * The direction a completed drag of [dragPx] pixels
     * (negative = leftward) means, or null when the drag
     * never reached the threshold and the card settles
     * back. Leftward brings the next card forward — the
     * stack moves the way the finger pushed it.
     */
    fun directionFor(dragPx: Float, thresholdPx: Float): Direction? = when {
        dragPx <= -thresholdPx -> Direction.NEXT
        dragPx >= thresholdPx -> Direction.PREVIOUS
        else -> null
    }

    /** The index a completed drag selects, composing [directionFor] and [targetIndex]. */
    fun swipeTarget(
        accounts: List<AccountUi>,
        selectedIndex: Int,
        dragPx: Float,
        thresholdPx: Float,
    ): Int? = directionFor(dragPx, thresholdPx)?.let { targetIndex(accounts, selectedIndex, it) }

    /**
     * The chip's mini discs: the accounts behind the
     * current one in cycle order, capped at
     * [CHIP_MAX_MINI_DISCS]. Empty for a lone account —
     * the chip then renders exactly its shipped form.
     */
    fun miniStack(accounts: List<AccountUi>, selectedIndex: Int): List<AccountUi> =
        stackOrder(accounts, selectedIndex).drop(1).take(CHIP_MAX_MINI_DISCS)

    /**
     * The accounts no chip disc represents (the "+n" the
     * chip prints): every account beyond the current one
     * and its mini discs.
     */
    fun chipMoreCount(accounts: List<AccountUi>, selectedIndex: Int): Int =
        (accounts.size - 1 - miniStack(accounts, selectedIndex).size).coerceAtLeast(0)
}
