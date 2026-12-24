package com.bawa.wallet.history

import com.bawa.wallet.data.TxNoteEntity

/**
 * G19 (GPT-05 §2.5): local search + composable facets over the
 * activity the app has already loaded. Everything is computed
 * on-device over the loaded records — the query, the notes and
 * the categories never leave the device.
 *
 * Facet semantics: AND across facets, OR within one facet's
 * selected values. The text query matches the full hash, the
 * counterparty address, the asset symbol, the chain name, and
 * the user's own note text / category.
 */
enum class ActivityType { RECEIVED, SENT, SENT_TO_SELF }

enum class ActivityStatus { CONFIRMED, FAILED, PENDING }

data class ActivityFacets(
    val networks: Set<Long> = emptySet(),
    val types: Set<ActivityType> = emptySet(),
    /** Asset symbols, as rendered (ActivityFeed.symbolFor). */
    val assets: Set<String> = emptySet(),
    val statuses: Set<ActivityStatus> = emptySet(),
) {
    val isActive: Boolean
        get() = networks.isNotEmpty() || types.isNotEmpty() ||
            assets.isNotEmpty() || statuses.isNotEmpty()

    /**
     * DU-3: the number of facet GROUPS carrying at least one
     * selection — the FilterButton badge count (the button's
     * contract counts active facets, not individual values).
     */
    val activeGroupCount: Int
        get() = listOf(networks, types, assets, statuses).count { it.isNotEmpty() }

    companion object {
        val EMPTY = ActivityFacets()
    }
}

data class ActivitySearchResult(
    val pending: List<FeedEntry>,
    /** Day groups with non-matching entries removed; emptied groups dropped. */
    val days: List<FeedDayGroup>,
    /** Matches that sit in the hidden set (auto- or user-hidden). */
    val hiddenMatchCount: Int,
) {
    val visibleMatchCount: Int
        get() = pending.size + days.sumOf { it.entries.size }
}

object ActivitySearch {

    fun typeOf(item: HistoryItem): ActivityType = when (item.direction) {
        Direction.IN -> ActivityType.RECEIVED
        Direction.OUT -> ActivityType.SENT
        Direction.SELF -> ActivityType.SENT_TO_SELF
    }

    fun statusOf(item: HistoryItem): ActivityStatus = when {
        item.pending -> ActivityStatus.PENDING
        item.status.equals("ok", ignoreCase = true) -> ActivityStatus.CONFIRMED
        else -> ActivityStatus.FAILED
    }

    fun matches(
        entry: FeedEntry,
        query: String,
        facets: ActivityFacets,
        notes: Map<TxNoteKey, TxNoteEntity>,
    ): Boolean {
        val item = entry.item
        if (facets.networks.isNotEmpty() && item.chainId !in facets.networks) return false
        if (facets.types.isNotEmpty() && typeOf(item) !in facets.types) return false
        if (facets.assets.isNotEmpty() &&
            ActivityFeed.symbolFor(item, entry.chain) !in facets.assets
        ) {
            return false
        }
        if (facets.statuses.isNotEmpty() && statusOf(item) !in facets.statuses) return false

        val q = query.trim().lowercase()
        if (q.isEmpty()) return true
        val note = notes[TxNotes.key(item.chainId, item.hash)]
        val fields = listOfNotNull(
            item.hash.lowercase(),
            item.counterparty?.lowercase(),
            ActivityFeed.symbolFor(item, entry.chain).lowercase(),
            entry.chain.name.lowercase(),
            entry.chain.nativeSymbol.lowercase(),
            item.tokenContract?.lowercase(),
            item.method?.lowercase(),
            note?.note?.lowercase(),
            note?.category?.lowercase(),
        )
        return fields.any { it.contains(q) }
    }

    /**
     * Filters the visible lists and counts how many matches sit
     * in [hidden] — the count that drives the "Matches in hidden
     * activity (N)" empty state.
     */
    fun filter(
        pending: List<FeedEntry>,
        days: List<FeedDayGroup>,
        hidden: List<FeedEntry>,
        query: String,
        facets: ActivityFacets,
        notes: Map<TxNoteKey, TxNoteEntity>,
    ): ActivitySearchResult {
        val filteredPending = pending.filter { matches(it, query, facets, notes) }
        val filteredDays = days.mapNotNull { group ->
            val kept = group.entries.filter { matches(it, query, facets, notes) }
            if (kept.isEmpty()) null else FeedDayGroup(group.label, kept)
        }
        val hiddenMatches = hidden.count { matches(it, query, facets, notes) }
        return ActivitySearchResult(filteredPending, filteredDays, hiddenMatches)
    }

    /** GPT-05 §2.5's three distinct empty states, plus NONE. */
    enum class EmptyState {
        NONE,
        NO_MATCHES_IN_LOADED,
        NO_MATCHES_FOR_FILTERS,
        MATCHES_IN_HIDDEN,
    }

    /**
     * Decides the empty state when a search is running. Hidden
     * matches outrank the other two: they are the actionable
     * finding. With facets selected the miss is a filter miss;
     * a bare text query's miss is a loaded-activity miss.
     */
    fun emptyState(
        result: ActivitySearchResult,
        query: String,
        facets: ActivityFacets,
    ): EmptyState {
        val searching = query.isNotBlank() || facets.isActive
        if (!searching || result.visibleMatchCount > 0) return EmptyState.NONE
        if (result.hiddenMatchCount > 0) return EmptyState.MATCHES_IN_HIDDEN
        return if (facets.isActive) {
            EmptyState.NO_MATCHES_FOR_FILTERS
        } else {
            EmptyState.NO_MATCHES_IN_LOADED
        }
    }
}
