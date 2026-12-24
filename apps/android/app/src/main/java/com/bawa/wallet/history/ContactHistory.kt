package com.bawa.wallet.history

import java.math.BigDecimal

/**
 * G28 (wave-4 W4-12, gap-audit F6): a contact's activity — the
 * pure join between a contact's addresses and the U11 feed
 * corpus ([ChainFeedSection]s the app has loaded for the
 * CURRENT account).
 *
 * The scope is stated, never implied: only LOADED sections
 * contribute (a chain whose history failed or is unavailable
 * contributes nothing, and the page's scope line names the
 * corpus as "history this app has loaded"), and an interaction
 * counts only when the item's counterparty IS one of the
 * contact's addresses — an exact, case-insensitive match. A
 * lookalike counterparty is not the contact (that distinction
 * is the G14/G18 defence; this join must never blur it by
 * matching on prefixes or shortened forms).
 *
 * Fiat per entry reuses [ActivityFeed.fiatFor] — the feed's
 * own pricing guard — so a contact row is priced exactly when
 * the feed would price it, from the same price index.
 */
object ContactHistory {

    /** Sent / received / self counts + the newest interaction. */
    data class Totals(
        val sentCount: Int,
        val receivedCount: Int,
        val selfCount: Int,
        val lastInteractionMillis: Long?,
    )

    /**
     * Every loaded-corpus entry whose counterparty is one of
     * [addresses], newest first (the feed's own ordering:
     * timestamp desc with unknown timestamps last — AUD-050 —
     * then chain, then hash — one deterministic order across
     * surfaces).
     */
    fun entriesFor(
        addresses: Collection<String>,
        sections: List<ChainFeedSection>,
        prices: Map<PriceKey, BigDecimal>,
    ): List<FeedEntry> {
        val wanted = addresses.map { it.lowercase() }.toSet()
        if (wanted.isEmpty()) return emptyList()
        // The feed's own ordering (ActivityFeed.build), applied
        // to the filtered set.
        val order = compareByDescending<FeedEntry> { it.item.timestampMillis != null }
            .thenByDescending { it.item.timestampMillis ?: Long.MIN_VALUE }
            .thenBy { it.item.chainId }
            .thenBy { it.item.hash.lowercase() }
        return sections
            .filter { it.status == ChainLoadStatus.LOADED }
            .flatMap { section ->
                section.items
                    .filter { item ->
                        item.counterparty?.lowercase() in wanted
                    }
                    .map { item -> FeedEntry(item, section.chain, ActivityFeed.fiatFor(item, section.chain, prices)) }
            }
            .sortedWith(order)
    }

    /** Direction counts over [entriesFor]'s output. */
    fun totals(entries: List<FeedEntry>): Totals {
        var sent = 0
        var received = 0
        var self = 0
        for (entry in entries) {
            when (entry.item.direction) {
                Direction.OUT -> sent += 1
                Direction.IN -> received += 1
                Direction.SELF -> self += 1
            }
        }
        return Totals(
            sentCount = sent,
            receivedCount = received,
            selfCount = self,
            // AUD-050: the last interaction is the newest KNOWN
            // timestamp; undated entries never pose as it (and
            // never as epoch 0).
            lastInteractionMillis = entries.mapNotNull { it.item.timestampMillis }.maxOrNull(),
        )
    }
}
