package com.bawa.wallet.history

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.ui.AssetRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * U11: the wallet-level feed's pure model — cross-chain merge
 * order, day grouping, the partial-failure model (loaded /
 * unavailable / failed stay distinct) and the fiat rule (a row is
 * priced only at its own asset's known price).
 */
class ActivityFeedTest {

    private val zone: ZoneId = ZoneId.of("UTC")
    private val now: Long = ts(12, 3, 15, 0)

    private fun ts(month: Int, day: Int, hour: Int, minute: Int): Long =
        LocalDateTime.of(2026, month, day, hour, minute)
            .atZone(zone).toInstant().toEpochMilli()

    private fun item(
        chainId: Long,
        hash: String,
        tsMillis: Long,
        direction: Direction = Direction.IN,
        valueRaw: String = "1000000000000000000",
        tokenTransfer: Boolean = false,
        tokenContract: String? = null,
        tokenSymbol: String? = null,
        tokenDecimals: Int? = null,
        pending: Boolean = false,
    ) = historyItemFixture(
        chainId = chainId,
        hash = hash,
        timestampMillis = tsMillis,
        direction = direction,
        valueRaw = valueRaw,
        isTokenTransfer = tokenTransfer,
        tokenContract = tokenContract,
        tokenSymbol = tokenSymbol,
        tokenDecimals = tokenDecimals,
        pending = pending,
    )

    private fun loaded(chain: Chain, items: List<HistoryItem>) =
        ChainFeedSection(chain, ChainLoadStatus.LOADED, items)

    @Test
    fun reloadingSectionKeepsItsCarriedRowsVisible() {
        // QA-005: a reload in flight carries the previous rows
        // in a LOADING section — the feed shows them (the model
        // still reports the load as running) instead of
        // collapsing to the skeleton the Home strip never shows.
        val carried = item(8453, "0xc1", ts(12, 3, 9, 0))
        val model = ActivityFeed.build(
            listOf(
                ChainFeedSection(Chain.BASE, ChainLoadStatus.LOADING, listOf(carried)),
                ChainFeedSection(Chain.ETHEREUM, ChainLoadStatus.LOADING),
            ),
            emptyMap(),
            ts(12, 3, 15, 0),
            zone,
        )
        assertTrue(model.anyLoading)
        assertEquals(1, model.days.sumOf { it.entries.size })
        assertEquals("0xc1", model.days.single().entries.single().item.hash)
    }

    @Test
    fun mergeOrdersNewestFirstAcrossChains() {
        val model = ActivityFeed.build(
            listOf(
                loaded(Chain.BASE, listOf(item(8453, "0xb1", ts(12, 3, 9, 0)), item(8453, "0xb2", ts(12, 3, 12, 0)))),
                loaded(Chain.ETHEREUM, listOf(item(1, "0xe1", ts(12, 3, 10, 0)))),
            ),
            emptyMap(), now, zone,
        )
        assertEquals(1, model.days.size)
        assertEquals("Today", model.days[0].label)
        assertEquals(
            listOf("0xb2", "0xe1", "0xb1"),
            model.days[0].entries.map { it.item.hash },
        )
        // Each entry keeps its own chain.
        assertEquals(Chain.ETHEREUM, model.days[0].entries[1].chain)
    }

    @Test
    fun mergeTieBreakIsDeterministic() {
        val sameTs = ts(12, 3, 10, 0)
        val model = ActivityFeed.build(
            listOf(
                loaded(Chain.BASE, listOf(item(8453, "0xbb", sameTs))),
                loaded(Chain.ETHEREUM, listOf(item(1, "0xaa", sameTs))),
            ),
            emptyMap(), now, zone,
        )
        // Same timestamp: lower chainId first, so the order never
        // depends on section iteration order.
        assertEquals(listOf("0xaa", "0xbb"), model.days[0].entries.map { it.item.hash })
    }

    @Test
    fun dayGroupingLabelsTodayYesterdayAndDate() {
        val model = ActivityFeed.build(
            listOf(
                loaded(
                    Chain.BASE,
                    listOf(
                        item(8453, "0xtoday", ts(12, 3, 8, 0)),
                        item(8453, "0xyesterday", ts(12, 2, 23, 30)),
                        item(8453, "0xold", ts(11, 28, 12, 0)),
                    ),
                ),
            ),
            emptyMap(), now, zone,
        )
        assertEquals(
            listOf("Today", "Yesterday", "Nov 28, 2026"),
            model.days.map { it.label },
        )
    }

    @Test
    fun unknownDateItemsGroupLastUnderTheirOwnHeading() {
        // AUD-050: undated items keep their rows under an
        // "Unknown date" heading placed after every dated
        // group — never dropped, never merged into a real day.
        assertEquals("Unknown date", ActivityFeed.UNKNOWN_DATE_LABEL)
        val undatedBase = item(8453, "0xu2", ts(12, 3, 9, 0)).copy(timestampMillis = null)
        val undatedEth = item(1, "0xu1", ts(12, 3, 9, 0)).copy(timestampMillis = null)
        val model = ActivityFeed.build(
            listOf(
                loaded(Chain.BASE, listOf(item(8453, "0xtoday", ts(12, 3, 9, 0)), undatedBase)),
                loaded(Chain.ETHEREUM, listOf(item(1, "0xold", ts(11, 28, 12, 0)), undatedEth)),
            ),
            emptyMap(), now, zone,
        )
        assertEquals(
            listOf("Today", "Nov 28, 2026", "Unknown date"),
            model.days.map { it.label },
        )
        // Within the group, the feed's deterministic order
        // (chain, then hash) — the items carry no time order.
        assertEquals(
            listOf("0xu1", "0xu2"),
            model.days[2].entries.map { it.item.hash },
        )
        // Nothing was dropped: every loaded item is in a group.
        assertEquals(4, model.days.sumOf { it.entries.size })
    }

    @Test
    fun unknownDateIsNotEpochAndAKnownEpochStillGroupsByItsDate() {
        // The AUD-050 distinction in one fixture: a KNOWN
        // timestamp of 1 ms is a real (if theoretical) date and
        // groups under it; an UNKNOWN timestamp must not borrow
        // that date — it groups under "Unknown date", after it.
        val epochItem = item(8453, "0xepoch", 1L)
        val undated = item(8453, "0xundated", ts(12, 3, 9, 0)).copy(timestampMillis = null)
        val model = ActivityFeed.build(
            listOf(loaded(Chain.BASE, listOf(epochItem, undated))),
            emptyMap(), now, zone,
        )
        assertEquals(listOf("Jan 1, 1970", "Unknown date"), model.days.map { it.label })
        assertEquals(listOf("0xepoch"), model.days[0].entries.map { it.item.hash })
        assertEquals(listOf("0xundated"), model.days[1].entries.map { it.item.hash })
    }

    @Test
    fun unknownOnlyFeedHasOneGroupAndIsNotEmpty() {
        val undated = item(8453, "0xu", ts(12, 3, 9, 0)).copy(timestampMillis = null)
        val model = ActivityFeed.build(
            listOf(loaded(Chain.BASE, listOf(undated))),
            emptyMap(), now, zone,
        )
        assertEquals(listOf("Unknown date"), model.days.map { it.label })
        assertTrue(model.pending.isEmpty())
        assertTrue(!model.isEmpty)
    }

    @Test
    fun pendingItemsAreSplitOutOfDayGroups() {
        // HistoryService marks locally broadcast items pending
        // with a MAX_VALUE timestamp — they must not land in a
        // day group (their "date" is meaningless).
        val pendingItem = item(8453, "0xpending", Long.MAX_VALUE, pending = true)
        val model = ActivityFeed.build(
            listOf(loaded(Chain.BASE, listOf(pendingItem, item(8453, "0xreal", ts(12, 3, 9, 0))))),
            emptyMap(), now, zone,
        )
        assertEquals(listOf("0xpending"), model.pending.map { it.item.hash })
        assertEquals(listOf("0xreal"), model.days[0].entries.map { it.item.hash })
    }

    @Test
    fun partialFailureModelKeepsStatesDistinct() {
        val model = ActivityFeed.build(
            listOf(
                loaded(Chain.BASE, listOf(item(8453, "0xb1", ts(12, 3, 9, 0)))),
                ChainFeedSection(Chain.AVALANCHE, ChainLoadStatus.UNAVAILABLE),
                // A FAILED section contributes no items even if it
                // (incorrectly) carries some.
                ChainFeedSection(
                    Chain.MANTLE, ChainLoadStatus.FAILED,
                    listOf(item(5000, "0xghost", ts(12, 3, 10, 0))),
                ),
                ChainFeedSection(Chain.ETHEREUM, ChainLoadStatus.LOADING),
            ),
            emptyMap(), now, zone,
        )
        assertEquals(listOf("0xb1"), model.days[0].entries.map { it.item.hash })
        assertEquals(
            listOf(Chain.AVALANCHE, Chain.MANTLE),
            model.notices.map { it.chain },
        )
        assertEquals(
            listOf(ChainLoadStatus.UNAVAILABLE, ChainLoadStatus.FAILED),
            model.notices.map { it.status },
        )
        assertTrue(model.anyLoading)
        assertTrue(model.anyLoaded)
    }

    @Test
    fun loadedEmptyChainIsNotANotice() {
        val model = ActivityFeed.build(
            listOf(loaded(Chain.BASE, emptyList())),
            emptyMap(), now, zone,
        )
        assertTrue(model.isEmpty)
        assertTrue(model.notices.isEmpty())
        assertTrue(model.anyLoaded)
    }

    // ---------- fiat rule ----------

    private val usdcBase = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"

    private val prices = mapOf(
        PriceKey(8453, PriceKey.NATIVE) to BigDecimal("3000"),
        PriceKey(8453, usdcBase.lowercase()) to BigDecimal("1.00"),
    )

    @Test
    fun nativeItemPricedAtChainNativePrice() {
        val fiat = ActivityFeed.fiatFor(
            item(8453, "0xn", ts(12, 3, 9, 0), valueRaw = "500000000000000000"),
            Chain.BASE, prices,
        )
        assertEquals(0, BigDecimal("1500").compareTo(fiat))
    }

    @Test
    fun tokenItemPricedAtItsOwnPriceCaseInsensitive() {
        val fiat = ActivityFeed.fiatFor(
            item(
                8453, "0xt", ts(12, 3, 9, 0),
                valueRaw = "250000000",
                tokenTransfer = true,
                tokenContract = usdcBase, // checksummed, index is lowercase
                tokenSymbol = "USDC",
                tokenDecimals = 6,
            ),
            Chain.BASE, prices,
        )
        assertEquals(0, BigDecimal("250").compareTo(fiat))
    }

    @Test
    fun tokenItemWithoutKnownDecimalsIsUnpriced() {
        val fiat = ActivityFeed.fiatFor(
            item(
                8453, "0xt", ts(12, 3, 9, 0),
                tokenTransfer = true,
                tokenContract = usdcBase,
                tokenSymbol = "USDC",
                tokenDecimals = null,
            ),
            Chain.BASE, prices,
        )
        assertNull(fiat)
    }

    @Test
    fun tokenItemOutsideThePriceIndexIsUnpriced() {
        val fiat = ActivityFeed.fiatFor(
            item(
                8453, "0xt", ts(12, 3, 9, 0),
                tokenTransfer = true,
                tokenContract = "0x0000000000000000000000000000000000000abc",
                tokenSymbol = "XYZ",
                tokenDecimals = 18,
            ),
            Chain.BASE, prices,
        )
        assertNull(fiat)
    }

    // DEEP-FIX (DL-140): an unparseable amount is unpriced,
    // never priced at exactly $0.
    @Test
    fun unparseableAmountIsUnpricedNotZero() {
        val fiat = ActivityFeed.fiatFor(
            item(8453, "0xu", ts(12, 3, 9, 0), valueRaw = "not-a-number"),
            Chain.BASE, prices,
        )
        assertNull(fiat)
    }

    @Test
    fun nativeItemWithoutNativePriceIsUnpriced() {
        val fiat = ActivityFeed.fiatFor(
            item(137, "0xp", ts(12, 3, 9, 0)),
            Chain.POLYGON, prices, // index has no Polygon native entry
        )
        assertNull(fiat)
    }

    @Test
    fun priceIndexSkipsUnpricedRowsAndKeysNative() {
        fun row(contract: String?, price: String?) = AssetRow(
            chain = Chain.BASE,
            token = null,
            symbol = "X",
            name = "X",
            contract = contract,
            rawBalance = BigInteger.ZERO,
            decimals = 18,
            usdPrice = price?.let { BigDecimal(it) },
            usdValue = null,
        )
        val index = ActivityFeed.priceIndex(
            listOf(
                row(null, "3000"), // native
                row(usdcBase, "1.00"), // token, checksummed input
                row("0x0000000000000000000000000000000000000abc", null), // unpriced
            ),
        )
        assertEquals(2, index.size)
        assertEquals(BigDecimal("3000"), index[PriceKey(8453, PriceKey.NATIVE)])
        assertEquals(BigDecimal("1.00"), index[PriceKey(8453, usdcBase.lowercase())])
    }

    // ---------- VU7: the notices chip + sheet lines ----------

    @Test
    fun noticeLinesKeepTheVerbatimWording() {
        // The exact paragraphs the feed used to print per chain —
        // now the Coverage sheet's lines, word for word.
        assertEquals(
            "Avalanche — history isn't available on this network yet.",
            ActivityFeed.noticeLine(
                ChainNotice(Chain.AVALANCHE, ChainLoadStatus.UNAVAILABLE),
            ),
        )
        assertEquals(
            "Mantle — couldn't load history. Check your connection and " +
                "reopen this screen.",
            ActivityFeed.noticeLine(
                ChainNotice(Chain.MANTLE, ChainLoadStatus.FAILED),
            ),
        )
    }

    @Test
    fun noticesSummaryCountsAndKinds() {
        val unavailable = ChainNotice(Chain.AVALANCHE, ChainLoadStatus.UNAVAILABLE)
        val failed = ChainNotice(Chain.MANTLE, ChainLoadStatus.FAILED)
        assertEquals(
            "1 network not covered",
            ActivityFeed.noticesSummary(listOf(unavailable)),
        )
        assertEquals(
            "1 network couldn't load",
            ActivityFeed.noticesSummary(listOf(failed)),
        )
        assertEquals(
            "2 networks not fully loaded",
            ActivityFeed.noticesSummary(listOf(unavailable, failed)),
        )
        assertEquals(
            "2 networks couldn't load",
            ActivityFeed.noticesSummary(
                listOf(failed, ChainNotice(Chain.BASE, ChainLoadStatus.FAILED)),
            ),
        )
        assertTrue(ActivityFeed.noticesHasFailure(listOf(unavailable, failed)))
        assertTrue(!ActivityFeed.noticesHasFailure(listOf(unavailable)))
    }

    // ---------- QA-006: zero-value dust collapsing ----------

    private fun dustEntry(
        hash: String,
        chain: Chain = Chain.OPTIMISM,
        counterparty: String? = "0x9999999999999999999999999999999999999999",
        valueRaw: String = "0",
        status: String = "ok",
        direction: Direction = Direction.IN,
    ): FeedEntry {
        val item = HistoryItem(
            chainId = chain.chainId,
            hash = hash,
            timestampMillis = ts(9, 6, 8, 43),
            direction = direction,
            counterparty = counterparty,
            valueRaw = valueRaw,
            feeWei = null,
            status = status,
            method = null,
            isTokenTransfer = false,
            tokenContract = null,
            tokenSymbol = null,
            tokenDecimals = null,
            pending = false,
        )
        return FeedEntry(item, chain, BigDecimal.ZERO)
    }

    @Test
    fun dustWallCollapsesIntoOneGroup() {
        // The register's shape: eight zero-value Optimism
        // receives from one counterparty, Failed and Confirmed
        // mixed — one grouped row, all eight entries carried.
        val entries = (1..8).map { i ->
            dustEntry("0xd$i", status = if (i % 2 == 0) "error" else "ok")
        }
        val rows = ActivityFeed.rowsFor(entries)
        assertEquals(1, rows.size)
        val group = rows[0] as FeedRow.DustGroup
        assertEquals(8, group.count)
        assertEquals(entries, group.entries)
        assertEquals("8 transfers", ActivityFeed.dustGroupLabel(group.count))
    }

    @Test
    fun allZeroEntriesCollapseBehindOneRow() {
        val dust1 = dustEntry("0xd1")
        val real = dustEntry("0xr1", valueRaw = "1000")
        val dust2 = dustEntry("0xd2")
        val dust3 = dustEntry("0xd3")
        // B4: every zero entry collapses behind one row,
        // seated at the first zero; the real entry stays.
        val rows = ActivityFeed.rowsFor(listOf(dust1, real, dust2, dust3))
        assertEquals(2, rows.size)
        val group = rows[0] as FeedRow.DustGroup
        assertEquals(listOf(dust1, dust2, dust3), group.entries)
        assertTrue(rows[1] is FeedRow.Single)
    }

    @Test
    fun zeroEntriesGroupAcrossSendersAndChains() {
        val a = dustEntry("0xd1")
        val otherSender = dustEntry("0xd2", counterparty = "0x8888888888888888888888888888888888888888")
        val outgoing = dustEntry("0xd3", direction = Direction.OUT)
        val otherChain = dustEntry("0xd4", chain = Chain.BASE)
        val noCounterparty = dustEntry("0xd5", counterparty = null)
        // B4: identity no longer gates the collapse — one
        // zero/failed row per day, whatever the senders.
        val rows = ActivityFeed.rowsFor(listOf(a, otherSender, outgoing, otherChain, noCounterparty))
        assertEquals(1, rows.size)
        assertEquals(5, (rows[0] as FeedRow.DustGroup).count)
    }

    @Test
    fun unparseableValueIsNotZeroValue() {
        val garbage = dustEntry("0xd1", valueRaw = "")
        val zero = dustEntry("0xd2")
        assertTrue(!ActivityFeed.isZeroValue(garbage.item))
        assertTrue(ActivityFeed.isZeroValue(zero.item))
        // B4: the zero collapses; the unparseable row (not
        // provably zero) stays single and visible.
        val rows = ActivityFeed.rowsFor(listOf(zero, garbage))
        assertEquals(2, rows.size)
        assertTrue(rows[0] is FeedRow.DustGroup)
        assertTrue(rows[1] is FeedRow.Single)
    }

    // ---------- QA2-013: the row verb ----------

    @Test
    fun rowVerbNamesAFailedZeroValueTransfer() {
        // The register's case: a zero-value inbound call that
        // reverted must not read "Received".
        val failedZeroIn = item(1, "0xf1", ts(12, 1, 10, 0), valueRaw = "0")
            .copy(status = "error")
        assertEquals("Failed transfer", ActivityFeed.rowVerb(failedZeroIn))
        // The same shape outbound and to self.
        val failedZeroOut = item(
            1, "0xf2", ts(12, 1, 10, 0),
            direction = Direction.OUT, valueRaw = "0",
        ).copy(status = "error")
        assertEquals("Failed transfer", ActivityFeed.rowVerb(failedZeroOut))
    }

    @Test
    fun rowVerbKeepsTheDirectionVerbOtherwise() {
        // A failed transfer that DID move value keeps its
        // direction verb (its Failed status word sits beside
        // it, rendered separately).
        val failedNonZero = item(1, "0xf3", ts(12, 1, 10, 0)).copy(status = "error")
        assertEquals("Received", ActivityFeed.rowVerb(failedNonZero))
        // A confirmed zero-value transfer is a receipt of a
        // call, stated as before.
        val confirmedZero = item(1, "0xf4", ts(12, 1, 10, 0), valueRaw = "0")
        assertEquals("Received", ActivityFeed.rowVerb(confirmedZero))
        // Pending is not failed, whatever its value.
        val pendingZero = item(1, "0xf5", ts(12, 1, 10, 0), valueRaw = "0", pending = true)
            .copy(status = "error")
        assertEquals("Received", ActivityFeed.rowVerb(pendingZero))
        // An unparseable value is not provably zero.
        val failedGarbage = item(1, "0xf6", ts(12, 1, 10, 0), valueRaw = "")
            .copy(status = "error")
        assertEquals("Received", ActivityFeed.rowVerb(failedGarbage))
    }

    @Test
    fun displaySymbolHidesSpamSymbolsOnRows() {
        // Makeover round 2: URL-like spam symbols never print
        // on a row; ordinary symbols pass through.
        val spam = item(
            1, "0xs1", ts(12, 1, 10, 0),
            tokenTransfer = true, tokenSymbol = "www.lamp.example",
        )
        assertEquals("Unknown token", ActivityFeed.displaySymbol(spam, Chain.ETHEREUM))
        val normal = item(
            1, "0xs2", ts(12, 1, 10, 0),
            tokenTransfer = true, tokenSymbol = "USDC",
        )
        assertEquals("USDC", ActivityFeed.displaySymbol(normal, Chain.ETHEREUM))
        val native = item(1, "0xs3", ts(12, 1, 10, 0))
        assertEquals("ETH", ActivityFeed.displaySymbol(native, Chain.ETHEREUM))
    }
}
