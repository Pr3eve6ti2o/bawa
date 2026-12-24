package com.bawa.wallet.ui

/**
 * R3 rebuild (Portfolio / Activity / Collectibles /
 * Positions / Approvals / Search): the presentation
 * decisions with honesty weight, kept pure so JVM tests
 * pin them instead of each composable re-deriving them.
 *
 * Rules: a failed read never reads as empty; a figure
 * never repeats a name the row already carries; position
 * framing states only data the wallet actually read
 * (no floor price, no held-since — the indexer states
 * neither, so neither is invented).
 */
object SectionStatesPolicy {

    // ---- Activity ----

    /** Which terminal state an empty feed is in. A chain
     *  that failed to read makes the feed partial, never
     *  "no transactions" (gap #4). */
    enum class ActivityEmpty { LOADING, EMPTY, PARTIAL }

    fun activityEmpty(
        anyLoaded: Boolean,
        hasFailureNotice: Boolean,
    ): ActivityEmpty = when {
        hasFailureNotice && anyLoaded -> ActivityEmpty.PARTIAL
        anyLoaded -> ActivityEmpty.EMPTY
        else -> ActivityEmpty.LOADING
    }

    /** Settlement word for a row: pending is settling,
     *  failed is failed, confirmed needs no word (the
     *  title-only norm). Stuck keeps its own word at the
     *  call site (PendingStuckPolicy). */
    fun settlementWord(pending: Boolean, statusOk: Boolean): String? = when {
        pending -> "Settling"
        !statusOk -> "Failed"
        else -> null
    }

    /** Signed amount for a feed row. An unknown token's
     *  name already stands in the title ("Received
     *  Unknown token"); repeating it after the figure
     *  truncated both sides of the row (R3 capture). */
    fun activityAmount(sign: String, amount: String, symbol: String): String =
        if (symbol == "Unknown token") "$sign$amount" else "$sign$amount $symbol"

    // ---- Collectibles ----

    /** Position framing from read data only: how many
     *  items, in how many collections. No value, no
     *  held-since — neither is read from any source. */
    fun collectiblesSummary(itemCount: Int, collectionCount: Int): String {
        val items = if (itemCount == 1) "1 collectible" else "$itemCount collectibles"
        val cols = if (collectionCount == 1) {
            "1 collection"
        } else {
            "$collectionCount collections"
        }
        return "$items · $cols"
    }

    /** Copies line for an ERC-1155 item, only when the
     *  indexer stated an amount above one. */
    fun copiesLine(amount: String?): String? {
        val n = amount?.toLongOrNull() ?: return null
        return if (n > 1) "$n copies" else null
    }

    // ---- Approvals ----

    /** The consequence gloss under an approval: who can
     *  move what, in plain words. Unlimited and
     *  all-collectibles say "all … any time" — the
     *  prominence the figure alone does not carry. */
    fun approvalGloss(
        unlimited: Boolean,
        allCollectibles: Boolean,
        tokenSymbol: String,
        collectionName: String,
    ): String = when {
        allCollectibles -> "Can move all your $collectionName, any time"
        unlimited -> "Can move all your $tokenSymbol, any time"
        else -> "Can move your $tokenSymbol"
    }

    fun approvalIsUnbounded(unlimited: Boolean, allCollectibles: Boolean): Boolean =
        unlimited || allCollectibles

    // ---- Search ----

    /** The scopes the idle landing names, in result
     *  order. Every scope here is a real result group
     *  the typed search renders; nothing is advertised
     *  that search cannot find. */
    val SEARCH_SCOPES = listOf(
        "Tokens", "Activity", "Contacts", "Collectibles", "Browser",
    )

    fun searchScopeLine(): String = SEARCH_SCOPES.joinToString(" · ")

    /** Idle landing kind: content, or the honest empty
     *  when nothing local exists and trending did not
     *  answer. A failed trending fetch is offline, a
     *  finished-but-empty one is simply empty. */
    enum class SearchIdle { CONTENT, OFFLINE, EMPTY }

    fun searchIdle(
        hasLocalContent: Boolean,
        trendingFailed: Boolean,
        trendingFetched: Boolean,
    ): SearchIdle = when {
        hasLocalContent -> SearchIdle.CONTENT
        trendingFailed -> SearchIdle.OFFLINE
        trendingFetched -> SearchIdle.EMPTY
        else -> SearchIdle.CONTENT
    }
}
