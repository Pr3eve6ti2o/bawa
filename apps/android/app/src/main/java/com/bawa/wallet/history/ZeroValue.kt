package com.bawa.wallet.history

import java.math.BigInteger

/**
 * DEEP-FIX (DL-028): the ONE definition of "zero value" for the
 * history/feed surfaces, shared by [ActivityFeed] and
 * [ActivitySafety].
 *
 * A value is zero only when it PARSES to exactly zero. An
 * unparseable value is NOT zero: a row the app cannot read is
 * unreadable evidence, and unreadable evidence must never sweep
 * a transfer into a dust group (the feed's rule) nor auto-hide
 * it as a confident zero-value poisoning attempt (the safety
 * rule). Before this unification the two modules disagreed —
 * ActivitySafety treated unparseable as zero and could
 * auto-hide a transfer on evidence the feed itself called
 * unreadable. The owner's decision (8 Dec 2026): the feed's
 * fail-safe definition is canonical.
 */
object ZeroValue {

    fun isZeroValue(item: HistoryItem): Boolean =
        runCatching { BigInteger(item.valueRaw) }.getOrNull()?.signum() == 0
}
