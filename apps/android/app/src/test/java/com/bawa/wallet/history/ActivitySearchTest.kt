package com.bawa.wallet.history

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.data.TxNoteEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * G19: facet semantics (AND across, OR within), the local text
 * query's fields, hidden-match counting, and the three distinct
 * empty-state decisions (GPT-05 §2.5).
 */
class ActivitySearchTest {

    private val zone: ZoneId = ZoneId.of("UTC")
    private val account = "0xf278cf59f82edcf871d630f28ecc8056f25c1cdb"
    private val usdcBase = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"

    private fun ts(day: Int, hour: Int): Long =
        LocalDateTime.of(2026, 12, day, hour, 0).atZone(zone).toInstant().toEpochMilli()

    private fun item(
        chainId: Long,
        hash: String,
        tsMillis: Long,
        direction: Direction,
        counterparty: String? = "0x1234567890abcdef1234567890abcdef12345678",
        status: String = "ok",
        tokenContract: String? = null,
        tokenSymbol: String? = null,
        tokenDecimals: Int? = null,
        pending: Boolean = false,
    ) = historyItemFixture(
        chainId = chainId,
        hash = hash,
        timestampMillis = tsMillis,
        direction = direction,
        counterparty = counterparty,
        valueRaw = "1000",
        status = status,
        isTokenTransfer = tokenContract != null,
        tokenContract = tokenContract,
        tokenSymbol = tokenSymbol,
        tokenDecimals = tokenDecimals,
        pending = pending,
    )

    private fun entry(item: HistoryItem, chain: Chain) = FeedEntry(item, chain, null)

    private val usdcIn = entry(
        item(8453, "0xhashusdc", ts(3, 10), Direction.IN, tokenContract = usdcBase, tokenSymbol = "USDC", tokenDecimals = 6),
        Chain.BASE,
    )
    private val ethOut = entry(item(8453, "0xhashout", ts(3, 9), Direction.OUT), Chain.BASE)
    private val ethInFailed = entry(
        item(1, "0xhashfailed", ts(2, 12), Direction.IN, status = "error"),
        Chain.ETHEREUM,
    )
    private val selfSend = entry(item(1, "0xhashself", ts(2, 11), Direction.SELF), Chain.ETHEREUM)
    private val pendingOut = entry(
        item(8453, "0xhashpending", Long.MAX_VALUE, Direction.OUT, status = "pending", pending = true),
        Chain.BASE,
    )
    private val hiddenUsdc = entry(
        item(8453, "0xhashhidden", ts(3, 8), Direction.IN, tokenContract = usdcBase, tokenSymbol = "USDC", tokenDecimals = 6),
        Chain.BASE,
    )

    private val pending = listOf(pendingOut)
    private val days = listOf(
        FeedDayGroup("Today", listOf(usdcIn, ethOut)),
        FeedDayGroup("Yesterday", listOf(ethInFailed, selfSend)),
    )
    private val hidden = listOf(hiddenUsdc)

    private val notes = mapOf(
        TxNotes.key(8453, "0xhashusdc") to
            TxNoteEntity(account, 8453, "0xhashusdc", "Rent money", "Income", 1),
    )

    private fun filter(
        query: String = "",
        facets: ActivityFacets = ActivityFacets.EMPTY,
    ) = ActivitySearch.filter(pending, days, hidden, query, facets, notes)

    // ---------- facet semantics ----------

    @Test
    fun activeGroupCountCountsGroupsNotValues() {
        // DU-3: the FilterButton badge counts facet groups with
        // a selection — two values in one group still count once.
        assertEquals(0, ActivityFacets.EMPTY.activeGroupCount)
        assertEquals(
            1,
            ActivityFacets(types = setOf(ActivityType.RECEIVED, ActivityType.SENT))
                .activeGroupCount,
        )
        assertEquals(
            3,
            ActivityFacets(
                networks = setOf(1L),
                assets = setOf("ETH"),
                statuses = setOf(ActivityStatus.PENDING),
            ).activeGroupCount,
        )
        assertEquals(
            4,
            ActivityFacets(
                networks = setOf(1L),
                types = setOf(ActivityType.SENT),
                assets = setOf("ETH"),
                statuses = setOf(ActivityStatus.CONFIRMED),
            ).activeGroupCount,
        )
    }

    @Test
    fun orWithinAFacet() {
        // Type = {Received, Sent}: the self-send drops out, the
        // other three dated entries and the pending stay.
        val result = filter(
            facets = ActivityFacets(types = setOf(ActivityType.RECEIVED, ActivityType.SENT)),
        )
        assertEquals(listOf("0xhashpending"), result.pending.map { it.item.hash })
        assertEquals(
            listOf("0xhashusdc", "0xhashout", "0xhashfailed"),
            result.days.flatMap { it.entries }.map { it.item.hash },
        )
    }

    @Test
    fun andAcrossFacets() {
        // Network = Ethereum AND Type = Received: only the
        // failed Ethereum receive survives both.
        val result = filter(
            facets = ActivityFacets(
                networks = setOf(1L),
                types = setOf(ActivityType.RECEIVED),
            ),
        )
        assertTrue(result.pending.isEmpty())
        assertEquals(
            listOf("0xhashfailed"),
            result.days.flatMap { it.entries }.map { it.item.hash },
        )
    }

    @Test
    fun assetFacetMatchesSymbol() {
        val result = filter(facets = ActivityFacets(assets = setOf("USDC")))
        assertEquals(
            listOf("0xhashusdc"),
            result.days.flatMap { it.entries }.map { it.item.hash },
        )
        // The hidden USDC entry matches too — counted, not shown.
        assertEquals(1, result.hiddenMatchCount)
    }

    @Test
    fun statusFacetDistinguishesPendingFailedConfirmed() {
        val pendingOnly = filter(facets = ActivityFacets(statuses = setOf(ActivityStatus.PENDING)))
        assertEquals(listOf("0xhashpending"), pendingOnly.pending.map { it.item.hash })
        assertTrue(pendingOnly.days.isEmpty())

        val failedOnly = filter(facets = ActivityFacets(statuses = setOf(ActivityStatus.FAILED)))
        assertEquals(
            listOf("0xhashfailed"),
            failedOnly.days.flatMap { it.entries }.map { it.item.hash },
        )
    }

    @Test
    fun emptiedDayGroupsAreDropped() {
        val result = filter(facets = ActivityFacets(networks = setOf(8453L)))
        // Yesterday's group held only Ethereum entries.
        assertEquals(listOf("Today"), result.days.map { it.label })
    }

    // ---------- text query ----------

    @Test
    fun queryMatchesHashAddressSymbolChainNoteAndCategory() {
        assertEquals(1, filter(query = "hashusdc").visibleMatchCount)
        assertEquals(5, filter(query = "0x1234567890abcdef").visibleMatchCount)
        assertEquals(1, filter(query = "usdc").visibleMatchCount)
        assertEquals(2, filter(query = "ethereum").visibleMatchCount)
        assertEquals(1, filter(query = "rent").visibleMatchCount)
        assertEquals(1, filter(query = "income").visibleMatchCount)
    }

    @Test
    fun queryIsCaseInsensitiveAndTrimmed() {
        assertEquals(1, filter(query = "  USDC ").visibleMatchCount)
    }

    @Test
    fun queryAndFacetsCombine() {
        // "eth" matches the two Ethereum-chain entries by chain
        // name; the Type facet then keeps only the self-send.
        val result = filter(
            query = "ethereum",
            facets = ActivityFacets(types = setOf(ActivityType.SENT_TO_SELF)),
        )
        assertEquals(
            listOf("0xhashself"),
            result.days.flatMap { it.entries }.map { it.item.hash },
        )
    }

    // ---------- hidden-match counting + empty states ----------

    @Test
    fun hiddenMatchesAreCountedNotShown() {
        val result = filter(query = "hashhidden")
        assertEquals(0, result.visibleMatchCount)
        assertEquals(1, result.hiddenMatchCount)
    }

    @Test
    fun emptyStateHiddenMatchesWin() {
        val result = filter(query = "hashhidden")
        assertEquals(
            ActivitySearch.EmptyState.MATCHES_IN_HIDDEN,
            ActivitySearch.emptyState(result, "hashhidden", ActivityFacets.EMPTY),
        )
    }

    @Test
    fun emptyStateFilterMiss() {
        val facets = ActivityFacets(assets = setOf("USDC"), networks = setOf(1L))
        val result = filter(facets = facets)
        assertEquals(0, result.visibleMatchCount)
        assertEquals(0, result.hiddenMatchCount)
        assertEquals(
            ActivitySearch.EmptyState.NO_MATCHES_FOR_FILTERS,
            ActivitySearch.emptyState(result, "", facets),
        )
    }

    @Test
    fun emptyStateLoadedMissForBareQuery() {
        val result = filter(query = "no-such-thing")
        assertEquals(
            ActivitySearch.EmptyState.NO_MATCHES_IN_LOADED,
            ActivitySearch.emptyState(result, "no-such-thing", ActivityFacets.EMPTY),
        )
    }

    @Test
    fun emptyStateNoneWhenNotSearchingOrMatchesExist() {
        assertEquals(
            ActivitySearch.EmptyState.NONE,
            ActivitySearch.emptyState(filter(), "", ActivityFacets.EMPTY),
        )
        val facets = ActivityFacets(assets = setOf("USDC"))
        assertEquals(
            ActivitySearch.EmptyState.NONE,
            ActivitySearch.emptyState(filter(facets = facets), "", facets),
        )
    }
}
