package com.bawa.wallet.history

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.ui.AssetRow
import java.math.BigDecimal
import java.math.BigInteger
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * U11: the wallet-level activity feed's pure model. Everything
 * here is a function of (per-chain sections, price index, now,
 * zone) so merge order, day grouping, the partial-failure model
 * and the fiat rule are unit-testable without Android or the
 * network — the PortfolioSnapshotPolicy / ChangeCache pattern.
 */

/** How one chain's history load ended up, kept distinct in the feed. */
enum class ChainLoadStatus { LOADING, LOADED, UNAVAILABLE, FAILED }

/**
 * One chain's contribution to the feed. [items] rides LOADED
 * sections, and LOADING sections during a reload —
 * loadActivity carries the previous rows into the reloading
 * section so the feed keeps showing them (QA-005) instead of
 * blanking behind a skeleton until the refresh lands. A
 * chain whose refresh failed but which had cached items is
 * published LOADED with the cache — the token page's
 * behaviour; FAILED means nothing could be shown for the
 * chain.
 */
data class ChainFeedSection(
    val chain: Chain,
    val status: ChainLoadStatus,
    val items: List<HistoryItem> = emptyList(),
    // BUGFIX B4b (WB-16/CORE-293): plain bounds label when the
    // section came from the bounded RPC-log fallback — the
    // feed names the bound, never claims full history.
    val boundsLabel: String? = null,
)

/**
 * Key into the feed's price index: the chain plus "native" for
 * the chain's coin or the lowercase token contract. Matches how
 * [AssetRow] identifies an asset (contract == null is native).
 */
data class PriceKey(val chainId: Long, val contractKey: String) {
    companion object {
        const val NATIVE = "native"

        fun of(chainId: Long, contract: String?): PriceKey =
            PriceKey(chainId, contract?.lowercase() ?: NATIVE)
    }
}

/** One feed row: the item, its chain, and its fiat value if priced. */
data class FeedEntry(
    val item: HistoryItem,
    val chain: Chain,
    val fiatUsd: BigDecimal?,
)

data class FeedDayGroup(
    val label: String,
    val entries: List<FeedEntry>,
)

/**
 * QA-006: one render row of a day group — a single entry, or
 * a collapsed run of zero-value dust (see
 * [ActivityFeed.rowsFor]). The group carries its entries in
 * full: collapsing is presentation only, every item stays in
 * history and reachable (the group expands in place, and
 * each entry still opens its own detail).
 */
sealed interface FeedRow {
    data class Single(val entry: FeedEntry) : FeedRow

    data class DustGroup(
        /** Stable identity for keys/expansion state: the first entry's chain + hash. */
        val key: String,
        val entries: List<FeedEntry>,
    ) : FeedRow {
        val head: FeedEntry get() = entries.first()
        val count: Int get() = entries.size
    }
}

/** A chain the feed must name rather than silently omit. */
data class ChainNotice(
    val chain: Chain,
    val status: ChainLoadStatus,
)

data class ActivityFeedModel(
    /** Locally broadcast, not yet on-chain: shown first, never day-grouped. */
    val pending: List<FeedEntry>,
    val days: List<FeedDayGroup>,
    val notices: List<ChainNotice>,
    val anyLoading: Boolean,
    val anyLoaded: Boolean,
) {
    val isEmpty: Boolean get() = pending.isEmpty() && days.isEmpty()
}

object ActivityFeed {

    /**
     * AUD-050: the heading for items whose source gave no usable
     * timestamp. They keep their rows (G18/G19 completeness
     * forbids invisible rows) under this label, after every
     * dated group — an unknown date is not the oldest date, and
     * never renders as a fabricated "Jan 1, 1970".
     */
    const val UNKNOWN_DATE_LABEL = "Unknown date"

    /**
     * The prices the app already knows, indexed for the feed:
     * one entry per asset row that carries a USD price. Rows
     * without a price contribute nothing — an asset the app has
     * never priced cannot price a feed row either.
     */
    fun priceIndex(assets: List<AssetRow>): Map<PriceKey, BigDecimal> =
        assets.mapNotNull { row ->
            row.usdPrice?.let { PriceKey.of(row.chain.chainId, row.contract) to it }
        }.toMap()

    /**
     * The feed's fiat rule (the B23 pricing guard, restated for a
     * surface with no page asset): a row is priced only when the
     * app already holds a price for the row's OWN asset —
     * a native transfer at the chain's native price, a token
     * transfer at that token's price on that chain. Anything else
     * (token not tracked, price never fetched, decimals unknown)
     * stays unpriced rather than being valued at a wrong price.
     */
    fun fiatFor(
        item: HistoryItem,
        chain: Chain,
        prices: Map<PriceKey, BigDecimal>,
    ): BigDecimal? {
        val decimals: Int
        val price: BigDecimal?
        if (item.isTokenTransfer) {
            decimals = item.tokenDecimals?.takeIf { it in 0..36 } ?: return null
            val contract = item.tokenContract ?: return null
            price = prices[PriceKey(item.chainId, contract.lowercase())] ?: return null
        } else {
            decimals = chain.nativeDecimals
            price = prices[PriceKey(item.chainId, PriceKey.NATIVE)] ?: return null
        }
        // DEEP-FIX (DL-140): an unparseable amount is unpriced
        // (null), never priced at exactly $0 — the DL-028 rule
        // applied to figures: unreadable is not zero.
        val raw = runCatching { BigInteger(item.valueRaw) }.getOrNull() ?: return null
        return BigDecimal(raw).movePointLeft(decimals).multiply(price)
    }

    /** The B23 verb language, shared by the feed row and its detail. */
    fun verbFor(direction: Direction): String = when (direction) {
        Direction.IN -> "Received"
        Direction.OUT -> "Sent"
        Direction.SELF -> "Sent to self"
    }

    /**
     * QA2-013: the verb a single feed row (or its detail)
     * actually shows. A FAILED transfer that moved nothing —
     * the register's case: a zero-value inbound call whose
     * execution reverted — reads "Received" under [verbFor],
     * which states the opposite of what happened; its verb is
     * "Failed transfer". Everything else keeps the direction
     * verb: a failed transfer that DID move value (the value
     * leg landed, a later leg reverted) is still a receipt or
     * a send with a Failed status word beside it, and the
     * status word is rendered separately in both places this
     * verb is used. "Failed" follows the feed's status rule
     * (not pending, status not "ok"); an unparseable raw value
     * is not provably zero and keeps the direction verb.
     */
    fun rowVerb(item: HistoryItem): String {
        if (item.method == NonEvmActivity.UNKNOWN_AMOUNT_METHOD) {
            return "Transaction"
        }
        val failed = !item.pending && !item.status.equals("ok", ignoreCase = true)
        return if (failed && isZeroValue(item)) "Failed transfer" else verbFor(item.direction)
    }

    /** BH-502: token identity the app already knows (held
     *  assets + bundled registry), keyed "chainId:contract". */
    data class TokenMeta(val symbol: String, val decimals: Int)

    fun tokenMetaKey(chainId: Long, contract: String?): String =
        "$chainId:${contract?.lowercase() ?: ""}"

    /** Symbol with metadata fallback: an indexer row that
     *  omitted symbol/decimals ("Sent ERC-20", no amount)
     *  resolves from what the wallet already knows. */
    fun resolveSymbol(
        item: HistoryItem,
        chain: Chain,
        meta: Map<String, TokenMeta>,
    ): String {
        val own = symbolFor(item, chain)
        if (own != "ERC-20" && own.isNotBlank()) return own
        return meta[tokenMetaKey(item.chainId, item.tokenContract)]
            ?.symbol?.takeIf { it.isNotBlank() } ?: own
    }

    fun resolveDecimals(
        item: HistoryItem,
        chain: Chain,
        meta: Map<String, TokenMeta>,
    ): Int? = decimalsFor(item, chain)
        ?: meta[tokenMetaKey(item.chainId, item.tokenContract)]
            ?.decimals?.takeIf { it in 0..36 }

    /**
     * BH-510/710: one transaction, one row. The same hash
     * arriving as a native TX row AND a token-transfer row
     * (the zero-value native leg of an ERC-20 send) showed
     * twice — All buried one in dust, filtered views
     * revealed it, and the two disagreed. Exact duplicates
     * collapse; a zero-value native row with a token row
     * under the same hash drops. Order preserved.
     */
    fun dedupeEntries(entries: List<FeedEntry>): List<FeedEntry> {
        val tokenHashes = entries
            .filter { it.item.isTokenTransfer }
            .map { it.chain.chainId to it.item.hash.lowercase() }
            .toSet()
        val seen = mutableSetOf<String>()
        return entries.filter { entry ->
            val item = entry.item
            if (!item.isTokenTransfer && isZeroValue(item) &&
                (entry.chain.chainId to item.hash.lowercase()) in tokenHashes
            ) {
                return@filter false
            }
            val key = listOf(
                entry.chain.chainId.toString(), item.hash.lowercase(),
                item.direction.name, item.isTokenTransfer.toString(),
                item.tokenContract?.lowercase() ?: "",
                item.valueRaw, item.counterparty?.lowercase() ?: "",
            ).joinToString("|")
            seen.add(key)
        }
    }

    /** The asset a row moved: the token's own symbol, else the chain's coin. */
    fun symbolFor(item: HistoryItem, chain: Chain): String =
        if (item.isTokenTransfer) {
            // BH-510: a blank symbol rendered a title-less
            // row ("Sent · Ethereum"); blank is unknown.
            item.tokenSymbol?.takeIf { it.isNotBlank() } ?: "ERC-20"
        } else {
            chain.nativeSymbol
        }

    /**
     * Makeover round 2: spam tokens carry URL-like symbols
     * ("www.…") that would print twice per row. Rows show a
     * plain name instead; the detail keeps the raw symbol.
     */
    fun displaySymbol(item: HistoryItem, chain: Chain): String {
        val s = symbolFor(item, chain)
        val spammy = s.length > 10 || s.any { it == '.' || it == '/' || it == ' ' }
        return if (spammy) "Unknown token" else s
    }

    /** Decimals for scaling [HistoryItem.valueRaw]; null when a token transfer doesn't say. */
    fun decimalsFor(item: HistoryItem, chain: Chain): Int? =
        // B7 audit: a legacy/corrupt row outside 0..36 reads
        // as unknown decimals, not a crash in TEN.pow.
        if (item.isTokenTransfer) {
            item.tokenDecimals?.takeIf { it in 0..36 }
        } else {
            chain.nativeDecimals
        }

    /**
     * Merges every LOADED section into one newest-first feed,
     * splits pending items out, groups the rest by local day and
     * collects the chains that must be named (UNAVAILABLE /
     * FAILED, in section order). A LOADING section that carries
     * rows (a reload in flight, QA-005) contributes them — the
     * feed shows the last-known history while it refreshes; a
     * first load's LOADING sections carry nothing.
     * Items with no known timestamp (AUD-050) sort after every
     * dated item and group under [UNKNOWN_DATE_LABEL], last.
     */
    fun build(
        sections: List<ChainFeedSection>,
        prices: Map<PriceKey, BigDecimal>,
        nowMillis: Long,
        zone: ZoneId,
    ): ActivityFeedModel {
        // AUD-050: dated items newest-first; undated items after
        // ALL of them (an unknown date is not the oldest date).
        // For all-dated data this is the previous ordering exactly.
        val order = compareByDescending<FeedEntry> { it.item.timestampMillis != null }
            .thenByDescending { it.item.timestampMillis ?: Long.MIN_VALUE }
            .thenBy { it.chain.chainId }
            .thenBy { it.item.hash.lowercase() }
        val entries = sections
            .filter {
                it.status == ChainLoadStatus.LOADED ||
                    (it.status == ChainLoadStatus.LOADING && it.items.isNotEmpty())
            }
            .flatMap { section ->
                // REDO MF2-11: zero-value inbound spam rows are not receipts
                section.items.filterNot { it.direction == Direction.IN && !it.pending && isZeroValue(it) }
                .map { item ->
                    FeedEntry(item, section.chain, fiatFor(item, section.chain, prices))
                }
            }
            .sortedWith(order)
        val deduped = dedupeEntries(entries)
        val pending = deduped.filter { it.item.pending }
        val dated = deduped.filter { !it.item.pending }

        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val byDay = LinkedHashMap<LocalDate, MutableList<FeedEntry>>()
        val unknownDate = mutableListOf<FeedEntry>()
        for (entry in dated) {
            val ts = entry.item.timestampMillis
            if (ts == null) {
                unknownDate.add(entry)
            } else {
                val date = Instant.ofEpochMilli(ts).atZone(zone).toLocalDate()
                byDay.getOrPut(date) { mutableListOf() }.add(entry)
            }
        }
        // BH-710: day groups newest-first explicitly —
        // never insertion order from a pagination merge.
        val days = byDay.entries
            .sortedByDescending { it.key }
            .map { (date, dayEntries) ->
                FeedDayGroup(
                    dayLabel(date, today),
                    dayEntries.sortedWith(order),
                )
            } + listOfNotNull(
            // AUD-050: the undated group goes last, under its own
            // label — never merged into a real day, never dropped.
            if (unknownDate.isNotEmpty()) {
                FeedDayGroup(UNKNOWN_DATE_LABEL, unknownDate)
            } else {
                null
            },
        )
        val notices = sections
            .filter { it.status == ChainLoadStatus.UNAVAILABLE || it.status == ChainLoadStatus.FAILED }
            .map { ChainNotice(it.chain, it.status) }
        return ActivityFeedModel(
            pending = pending,
            days = days,
            notices = notices,
            anyLoading = sections.any { it.status == ChainLoadStatus.LOADING },
            anyLoaded = sections.any { it.status == ChainLoadStatus.LOADED },
        )
    }

    // ---------- QA-006: zero-value dust collapsing ----------

    /**
     * A zero-value item: its raw value parses to exactly
     * zero. An unparseable value is NOT zero-value — a row
     * the feed cannot read never gets swept into a group.
     */
    fun isZeroValue(item: HistoryItem): Boolean = ZeroValue.isZeroValue(item)

    /**
     * The dust identity of an entry, or null when the entry
     * can never join a group: chain + direction + counterparty
     * + the asset moved. Status is deliberately NOT part of
     * the identity — the observed wall mixes Failed and
     * Confirmed rows, and the group row claims no single
     * status. A missing counterparty never groups (there is
     * no "same sender" fact to group by).
     */
    fun dustKey(entry: FeedEntry): String? {
        val item = entry.item
        if (!isZeroValue(item)) return null
        val counterparty = item.counterparty?.lowercase()?.takeIf { it.isNotBlank() }
            ?: return null
        val asset = if (item.isTokenTransfer) {
            item.tokenContract?.lowercase() ?: return null
        } else {
            PriceKey.NATIVE
        }
        return "${entry.chain.chainId}|${item.direction}|$counterparty|$asset"
    }

    /**
     * Collapses CONSECUTIVE same-identity zero-value entries
     * into [FeedRow.DustGroup]s. A run needs at least two
     * entries to collapse; a lone dust entry renders as the
     * single row it is. Order is preserved exactly — grouping
     * never re-sorts, and a non-dust entry breaks a run.
     */
    fun rowsFor(entries: List<FeedEntry>): List<FeedRow> {
        // B4: ALL zero-value entries (failed-zero included)
        // collapse behind ONE row per day list, seated where
        // the first zero entry stood; real entries keep order.
        val zeros = entries.filter { isZeroValue(it.item) }
        if (zeros.isEmpty()) return entries.map { FeedRow.Single(it) }
        val rows = mutableListOf<FeedRow>()
        var placed = false
        for (entry in entries) {
            if (isZeroValue(entry.item)) {
                if (!placed) {
                    rows += FeedRow.DustGroup(
                        key = "dust:${zeros.first().chain.chainId}:${zeros.first().item.hash.lowercase()}",
                        entries = zeros,
                    )
                    placed = true
                }
            } else {
                rows += FeedRow.Single(entry)
            }
        }
        return rows
    }

    /** The grouped row's count line: "8 transfers" / "1 transfer"
     *  (batch 6: the singular read "1 transfers" on the phone). */
    fun dustGroupLabel(count: Int): String =
        if (count == 1) "1 transfer" else "$count transfers"

    private val DAY_FORMAT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

    // ---------- VU7: the notices' chip + sheet texts ----------

    /**
     * The verbatim per-chain notice line. VU7 moved this string
     * out of the feed composable: the surface no longer prints
     * it per chain — the Coverage sheet does, word for word.
     */
    fun noticeLine(notice: ChainNotice): String = when (notice.status) {
        ChainLoadStatus.UNAVAILABLE ->
            "${notice.chain.name} — history isn't available on this network yet."
        else ->
            "${notice.chain.name} — couldn't load history. " +
                "Check your connection and reopen this screen."
    }

    /** The one-line summary the feed's notices chip carries. */
    fun noticesSummary(notices: List<ChainNotice>): String {
        val n = notices.size
        val failed = notices.count { it.status == ChainLoadStatus.FAILED }
        val noun = if (n == 1) "network" else "networks"
        return when {
            failed == n -> "$n $noun couldn't load"
            failed == 0 -> "$n $noun not covered"
            else -> "$n $noun not fully loaded"
        }
    }

    /** Any failed read among the notices (the chip's warning tone). */
    fun noticesHasFailure(notices: List<ChainNotice>): Boolean =
        notices.any { it.status == ChainLoadStatus.FAILED }

    /** "Today" / "Yesterday" / the date itself (Edge's grouping labels). */
    fun dayLabel(date: LocalDate, today: LocalDate): String = when (date) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> DAY_FORMAT.format(date)
    }
}
