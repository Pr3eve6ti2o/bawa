package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * G1/G2/G3: the home policies' pure decisions — the fee band's
 * thresholds and staleness, the hero's caption/total/freshness
 * honesty, the strip's cell conditionality and never-"safe"
 * wording, and the list finish (sort chains, search, small
 * balances, cached tag, hidden-balance sort fallback).
 */
class HomePolicyTest {

    private fun bi(v: Long) = BigInteger.valueOf(v)
    private fun bd(v: String) = BigDecimal(v)

    // ---------- FeeBandPolicy ----------

    @Test
    fun feeTotalsZipBaseAndPriority() {
        val totals = FeeBandPolicy.totals(
            listOf(bi(100), bi(110), bi(120), bi(999)),
            listOf(bi(10), bi(10), bi(10)),
        )
        // The extra trailing base fee (the next block's) is dropped.
        assertEquals(listOf(bi(110), bi(120), bi(130)), totals)
    }

    @Test
    fun feeBandThresholds() {
        val now = 1_000_000L
        // 19 preceding blocks at 100, latest at 70 → 0.70× → Low.
        assertEquals(
            FeeBand.LOW,
            FeeBandPolicy.band(List(19) { bi(100) } + bi(70), now, now),
        )
        // Latest at 75 → exactly 0.75× → still Low.
        assertEquals(
            FeeBand.LOW,
            FeeBandPolicy.band(List(19) { bi(100) } + bi(75), now, now),
        )
        // Latest at 100 → Typical.
        assertEquals(
            FeeBand.TYPICAL,
            FeeBandPolicy.band(List(19) { bi(100) } + bi(100), now, now),
        )
        // Latest at 125 → exactly 1.25× → High.
        assertEquals(
            FeeBand.HIGH,
            FeeBandPolicy.band(List(19) { bi(100) } + bi(125), now, now),
        )
        assertEquals(
            FeeBand.HIGH,
            FeeBandPolicy.band(List(19) { bi(100) } + bi(200), now, now),
        )
    }

    @Test
    fun feeBandUnavailableCases() {
        val now = 1_000_000L
        // Too few samples.
        assertEquals(FeeBand.UNAVAILABLE, FeeBandPolicy.band(listOf(bi(100)), now, now))
        assertEquals(FeeBand.UNAVAILABLE, FeeBandPolicy.band(emptyList(), now, now))
        // Stale: sampled over two minutes ago.
        assertEquals(
            FeeBand.UNAVAILABLE,
            FeeBandPolicy.band(List(19) { bi(100) } + bi(100), now - 120_001L, now),
        )
        // Exactly two minutes old is still a sample.
        assertEquals(
            FeeBand.TYPICAL,
            FeeBandPolicy.band(List(19) { bi(100) } + bi(100), now - 120_000L, now),
        )
        // A zero median cannot ground a ratio.
        assertEquals(
            FeeBand.UNAVAILABLE,
            FeeBandPolicy.band(List(19) { bi(0) } + bi(100), now, now),
        )
        assertNull(FeeBandPolicy.bandText(FeeBand.UNAVAILABLE))
        assertEquals("Low", FeeBandPolicy.bandText(FeeBand.LOW))
        assertEquals("Typical", FeeBandPolicy.bandText(FeeBand.TYPICAL))
        assertEquals("High", FeeBandPolicy.bandText(FeeBand.HIGH))
    }

    // ---------- HeroPolicy ----------

    @Test
    fun heroCaptionNamesWhatTheTotalIs() {
        // DU-1 (glossary): the surface caption is the plain
        // word "Total"; the subtotal variant keeps its honesty
        // wording — it is the distinction itself, not jargon.
        assertEquals(
            "Total · USD",
            HeroPolicy.caption(anyUnpricedNonzero = false, currency = FiatCurrency.USD),
        )
        assertEquals(
            "Priced subtotal · EUR",
            HeroPolicy.caption(anyUnpricedNonzero = true, currency = FiatCurrency.EUR),
        )
        // The precise claim the caption used to carry is the
        // Data details sheet's Total row, verbatim.
        assertEquals(
            "Tracked token value",
            HeroPolicy.captionDetail(anyUnpricedNonzero = false),
        )
        assertEquals(
            "Priced subtotal",
            HeroPolicy.captionDetail(anyUnpricedNonzero = true),
        )
    }

    @Test
    fun heroTotalStateHonesty() {
        // Masking wins over everything, including "not loaded".
        assertEquals(
            HeroPolicy.TotalState.MASKED,
            HeroPolicy.totalState(null, anyNonzeroHolding = false, anyPricedHolding = false, hideBalances = true),
        )
        assertEquals(
            HeroPolicy.TotalState.LOADING,
            HeroPolicy.totalState(null, anyNonzeroHolding = false, anyPricedHolding = false, hideBalances = false),
        )
        // Nonzero holdings with no price at all: never a fake $0.
        assertEquals(
            HeroPolicy.TotalState.UNAVAILABLE,
            HeroPolicy.totalState(bd("0"), anyNonzeroHolding = true, anyPricedHolding = false, hideBalances = false),
        )
        // Some priced: the total is a value (the caption carries
        // the subtotal disclosure).
        assertEquals(
            HeroPolicy.TotalState.VALUE,
            HeroPolicy.totalState(bd("12.50"), anyNonzeroHolding = true, anyPricedHolding = true, hideBalances = false),
        )
        // A checked zero is a value.
        assertEquals(
            HeroPolicy.TotalState.VALUE,
            HeroPolicy.totalState(bd("0"), anyNonzeroHolding = false, anyPricedHolding = false, hideBalances = false),
        )
    }

    @Test
    fun heroFreshnessWording() {
        val at = java.util.Calendar.getInstance().apply {
            set(2026, 0, 15, 10, 32, 0)
        }.timeInMillis
        assertNull(HeroPolicy.freshnessText(null, lastAttemptFailed = false, unpricedCount = 0))
        assertNull(HeroPolicy.freshnessText(null, lastAttemptFailed = true, unpricedCount = 0))
        assertEquals("Refresh failed", HeroPolicy.freshnessText(null, lastAttemptFailed = true, unpricedCount = 0, detailed = true))
        assertEquals(
            "Updated 10:32",
            HeroPolicy.freshnessText(at, lastAttemptFailed = false, unpricedCount = 0),
        )
        assertEquals(
            "as of 10:32",
            HeroPolicy.freshnessText(at, lastAttemptFailed = false, unpricedCount = 2),
        )
        assertEquals(
            "2 unpriced · as of 10:32",
            HeroPolicy.freshnessText(at, lastAttemptFailed = false, unpricedCount = 2, detailed = true),
        )
        assertEquals(
            "as of 10:32",
            HeroPolicy.freshnessText(at, lastAttemptFailed = true, unpricedCount = 2),
        )
        assertEquals(
            "Refresh failed · as of 10:32",
            HeroPolicy.freshnessText(at, lastAttemptFailed = true, unpricedCount = 2, detailed = true),
        )
        assertEquals("· Since 10:32", HeroPolicy.sinceText(at))
    }

    // ---------- HomeStripPolicy ----------

    private val now = 2_000_000L

    @Test
    fun stripConditionality() {
        // Nothing pending, no fee sample: only the permanent
        // approvals cell shows.
        val quiet = HomeStripPolicy.model(
            pendingCount = 0,
            feeBand = FeeBand.UNAVAILABLE,
            feeChainName = "Ethereum",
            approvals = ApprovalsCheck.NotChecked,
            nowMillis = now,
        )
        assertFalse(quiet.showTransactions)
        assertFalse(quiet.showFees)
        assertEquals("Not checked", quiet.approvalsText)
        assertFalse(quiet.approvalsAlert)

        val busy = HomeStripPolicy.model(
            pendingCount = 3,
            feeBand = FeeBand.HIGH,
            feeChainName = "Ethereum",
            approvals = ApprovalsCheck.Result(0, 0, 12, now, complete = true),
            nowMillis = now,
        )
        assertTrue(busy.showTransactions)
        assertEquals("3 pending", busy.transactionsText)
        assertTrue(busy.showFees)
        assertEquals("Fees · Ethereum", busy.feesLabel)
        assertEquals("High", busy.feesText)
        assertEquals("None in checked pairs", busy.approvalsText)
    }

    @Test
    fun compactStripValueBreaksOnlyAtTheJoints() {
        // QA-012: below 3 cells nothing changes.
        assertEquals(
            "Received 0.5 ETH · Failed",
            HomeStripPolicy.compactStripValue("Received 0.5 ETH · Failed", 2),
        )
        // At 3 cells the separator becomes the break…
        // (QA2-005 deliberately supersedes this one case: an
        // activity outcome now reduces to the outcome word —
        // see compactStripValueReducesActivityToItsOutcome.)
        assertEquals(
            "Failed",
            HomeStripPolicy.compactStripValue("Received 0.5 ETH · Failed", 3),
        )
        // …the long approvals phrase shortens to its head…
        assertEquals(
            "Incomplete",
            HomeStripPolicy.compactStripValue("Check incomplete", 3),
        )
        // …and the alert phrase breaks before its qualifier.
        assertEquals(
            "2\nunlimited detected",
            HomeStripPolicy.compactStripValue("2 unlimited detected", 3),
        )
        // Single words pass through at any width.
        assertEquals("Typical", HomeStripPolicy.compactStripValue("Typical", 3))
    }

    @Test
    fun compactStripValueReducesActivityToItsOutcome() {
        // QA2-005: at the full 3-cell width, a pending or
        // failed activity summary is the outcome word alone —
        // the cell's news is the outcome, and the full wording
        // lives in the feed one tap away.
        assertEquals(
            "Pending",
            HomeStripPolicy.compactStripValue("Sent 1.0 ETH · Pending", 3),
        )
        assertEquals(
            "Failed",
            HomeStripPolicy.compactStripValue("Received 200 USDC · Failed", 3),
        )
        // A confirmed activity carries no outcome suffix and
        // passes through whole.
        assertEquals(
            "Received 0.5 ETH",
            HomeStripPolicy.compactStripValue("Received 0.5 ETH", 3),
        )
        // Below 3 cells the outcome reduction does not apply.
        assertEquals(
            "Sent 1.0 ETH · Pending",
            HomeStripPolicy.compactStripValue("Sent 1.0 ETH · Pending", 2),
        )
    }

    @Test
    fun stripReservesActivityCellWhileLoading() {
        // QA2-005: while the feed is still loading and nothing
        // has landed, the Activity cell exists in its
        // in-progress wording — the strip's cell count is
        // stable from the first frame instead of reflowing
        // 2 → 3 when the first activity arrives.
        val loading = HomeStripPolicy.model(
            pendingCount = 0,
            feeBand = FeeBand.UNAVAILABLE,
            feeChainName = "Ethereum",
            approvals = ApprovalsCheck.NotChecked,
            nowMillis = now,
            activityLoading = true,
        )
        assertTrue(loading.showActivity)
        assertEquals("Loading…", loading.activityText)
        // Not loading and nothing landed: no cell (the
        // pre-QA2-005 behaviour, kept for a settled feed).
        val settled = HomeStripPolicy.model(
            pendingCount = 0,
            feeBand = FeeBand.UNAVAILABLE,
            feeChainName = "Ethereum",
            approvals = ApprovalsCheck.NotChecked,
            nowMillis = now,
            activityLoading = false,
        )
        assertFalse(settled.showActivity)
        assertNull(settled.activityText)
        // The reservation spends its slot in the same order:
        // Transactions (actionable) first, then the reserved
        // Activity — the Fees cell is what gives way.
        val busy = HomeStripPolicy.model(
            pendingCount = 2,
            feeBand = FeeBand.HIGH,
            feeChainName = "Ethereum",
            approvals = ApprovalsCheck.NotChecked,
            nowMillis = now,
            activityLoading = true,
        )
        assertTrue(busy.showTransactions)
        assertTrue(busy.showActivity)
        assertFalse(busy.showFees)
        // A landed activity always replaces the reservation.
        val landed = HomeStripPolicy.model(
            pendingCount = 0,
            feeBand = FeeBand.UNAVAILABLE,
            feeChainName = "Ethereum",
            approvals = ApprovalsCheck.NotChecked,
            nowMillis = now,
            latestActivity = latest(),
            activityLoading = true,
        )
        assertTrue(landed.showActivity)
        assertEquals("Received 200 USDC", landed.activityText)
    }

    @Test
    fun approvalsCheckDeadlineIsBounded() {
        // QA2-005: the home approvals check's deadline exists
        // and is a deadline — positive and under a minute, so
        // "Checking…" always resolves to a definite state.
        assertTrue(HomeStripPolicy.APPROVALS_CHECK_TIMEOUT_MILLIS > 0)
        assertTrue(HomeStripPolicy.APPROVALS_CHECK_TIMEOUT_MILLIS <= 60_000L)
    }

    @Test
    fun stripApprovalsWordingNeverSaysSafe() {
        fun text(check: ApprovalsCheck, at: Long = now) =
            HomeStripPolicy.approvalsText(check, at)
        assertEquals("Checking…", text(ApprovalsCheck.Checking))
        assertEquals(
            "2 unlimited detected",
            text(ApprovalsCheck.Result(2, 3, 12, now, complete = true)),
        )
        // Unlimited outranks incompleteness: the risk is the news.
        assertEquals(
            "1 unlimited detected",
            text(ApprovalsCheck.Result(1, 1, 12, now, complete = false)),
        )
        assertEquals(
            "Check incomplete",
            text(ApprovalsCheck.Result(0, 0, 12, now, complete = false)),
        )
        // Over 15 minutes old: last-seen, not a current claim.
        val old = ApprovalsCheck.Result(0, 0, 12, now - 16 * 60_000L, complete = true)
        assertTrue(text(old).startsWith("Last seen: "))
        // Exactly 15 minutes is still current.
        val edge = ApprovalsCheck.Result(0, 0, 12, now - 15 * 60_000L, complete = true)
        assertEquals("None in checked pairs", text(edge))
        // The alert flag follows the unlimited count only.
        val model = HomeStripPolicy.model(0, FeeBand.UNAVAILABLE, "Ethereum", old, now)
        assertFalse(model.approvalsAlert)
    }

    // ---------- PR-5: HomeStripPolicy own-life cells ----------

    private fun latest(
        verb: String = "Received",
        amount: String? = "200 USDC",
        pending: Boolean = false,
        failed: Boolean = false,
    ) = HomeStripPolicy.LatestActivity(verb, amount, pending, failed)

    @Test
    fun stripOwnLifeDefaultsUnchanged() {
        // No own-life inputs: the allocation is the pre-PR-5
        // strip in both the quiet and the busy state, and no
        // fallback figure exists.
        val busy = HomeStripPolicy.model(
            pendingCount = 3,
            feeBand = FeeBand.HIGH,
            feeChainName = "Ethereum",
            approvals = ApprovalsCheck.Result(0, 0, 12, now, complete = true),
            nowMillis = now,
        )
        assertTrue(busy.showTransactions)
        assertTrue(busy.showFees)
        assertFalse(busy.showActivity)
        assertNull(busy.activityText)
        assertFalse(busy.showStaked)
        assertNull(busy.stakedText)
        assertNull(busy.stakedFooterText)
    }

    @Test
    fun stripOwnLifeAllocation() {
        val clean = ApprovalsCheck.Result(0, 0, 12, now, complete = true)
        // Activity alone: activity + approvals (2 cells).
        val activityOnly = HomeStripPolicy.model(
            0, FeeBand.UNAVAILABLE, "Ethereum", clean, now,
            latestActivity = latest(),
        )
        assertTrue(activityOnly.showActivity)
        assertEquals("Received 200 USDC", activityOnly.activityText)
        assertFalse(activityOnly.showStaked)
        // Activity + staked, nothing else: all three slots used,
        // the figure is in the strip and nowhere else.
        val both = HomeStripPolicy.model(
            0, FeeBand.UNAVAILABLE, "Ethereum", clean, now,
            latestActivity = latest(),
            stakedFiatText = "$1,234.56",
        )
        assertTrue(both.showActivity)
        assertTrue(both.showStaked)
        assertEquals("$1,234.56", both.stakedText)
        assertNull(both.stakedFooterText)
        // Staked + fees, no pending/activity: staked claims
        // before fees (own life outranks context) and both fit.
        val stakedAndFees = HomeStripPolicy.model(
            0, FeeBand.TYPICAL, "Ethereum", clean, now,
            stakedFiatText = "$10.00",
        )
        assertTrue(stakedAndFees.showStaked)
        assertTrue(stakedAndFees.showFees)
    }

    @Test
    fun stripStakedFallbackWhenStripFull() {
        val clean = ApprovalsCheck.Result(0, 0, 12, now, complete = true)
        // Every candidate present: Transactions and Activity
        // claim the two free slots; the Fees CELL yields (its
        // fact survives in feesText for the Data details sheet)
        // and the staked figure falls back to the footer form.
        val full = HomeStripPolicy.model(
            pendingCount = 2,
            feeBand = FeeBand.HIGH,
            feeChainName = "Ethereum",
            approvals = clean,
            nowMillis = now,
            latestActivity = latest(),
            stakedFiatText = "$1,234.56",
        )
        assertTrue(full.showTransactions)
        assertTrue(full.showActivity)
        assertFalse(full.showFees)
        assertEquals("High", full.feesText)
        assertFalse(full.showStaked)
        assertNull(full.stakedText)
        assertEquals("$1,234.56", full.stakedFooterText)
        // Pending + staked (no activity): staked takes the
        // second slot, fees yields, no fallback figure.
        val pendingStaked = HomeStripPolicy.model(
            pendingCount = 1,
            feeBand = FeeBand.HIGH,
            feeChainName = "Ethereum",
            approvals = clean,
            nowMillis = now,
            stakedFiatText = "$10.00",
        )
        assertTrue(pendingStaked.showTransactions)
        assertTrue(pendingStaked.showStaked)
        assertFalse(pendingStaked.showFees)
        assertNull(pendingStaked.stakedFooterText)
    }

    @Test
    fun positionsFooterLineIsNullWithoutAFigure() {
        // TITLE-ONLY: no staked figure in the fallback state
        // means no second line at all — the Positions row is
        // title-only, never a static protocol list.
        assertNull(HomeStripPolicy.positionsFooterLine(null))
    }

    @Test
    fun positionsFooterLineIsTheFigureAlone() {
        assertEquals(
            "Staked $1,234.56",
            HomeStripPolicy.positionsFooterLine("$1,234.56"),
        )
    }

    @Test
    fun positionsFooterLineCarriesTheFigureVerbatim() {
        // The figure arrives already formatted for the
        // display currency; the line adds the label and
        // nothing else — no re-formatting, no suffix.
        assertEquals(
            "Staked €12.00",
            HomeStripPolicy.positionsFooterLine("€12.00"),
        )
    }

    @Test
    fun stripLatestActivityTextWording() {
        assertEquals(
            "Received 200 USDC",
            HomeStripPolicy.latestActivityText(latest(), hideBalances = false),
        )
        assertEquals(
            "Sent 0.5 ETH · Pending",
            HomeStripPolicy.latestActivityText(
                latest(verb = "Sent", amount = "0.5 ETH", pending = true),
                hideBalances = false,
            ),
        )
        assertEquals(
            "Sent 0.5 ETH · Failed",
            HomeStripPolicy.latestActivityText(
                latest(verb = "Sent", amount = "0.5 ETH", failed = true),
                hideBalances = false,
            ),
        )
        // No stateable amount: the verb alone is the summary.
        assertEquals(
            "Sent",
            HomeStripPolicy.latestActivityText(
                latest(verb = "Sent", amount = null),
                hideBalances = false,
            ),
        )
        assertNull(HomeStripPolicy.latestActivityText(null, hideBalances = false))
    }

    @Test
    fun stripLatestActivityTextHiddenMask() {
        // Hidden balances: the amount — the only figure in the
        // text — is masked; verb and status are not figures.
        assertEquals(
            "Sent ${BalancePrivacy.MASK} · Pending",
            HomeStripPolicy.latestActivityText(
                latest(verb = "Sent", amount = "0.5 ETH", pending = true),
                hideBalances = true,
            ),
        )
        assertEquals(
            "Received ${BalancePrivacy.MASK}",
            HomeStripPolicy.latestActivityText(latest(), hideBalances = true),
        )
        // The staked figure vanishes entirely under hidden
        // balances — neither the cell nor the footer form.
        val hidden = HomeStripPolicy.model(
            0, FeeBand.UNAVAILABLE, "Ethereum",
            ApprovalsCheck.Result(0, 0, 12, now, complete = true), now,
            stakedFiatText = "$1,234.56",
            hideBalances = true,
        )
        assertFalse(hidden.showStaked)
        assertNull(hidden.stakedText)
        assertNull(hidden.stakedFooterText)
    }

    private fun item(
        chainId: Long = 1L,
        hash: String = "0xaaa",
        ts: Long? = 1_000L,
        direction: com.bawa.wallet.history.Direction =
            com.bawa.wallet.history.Direction.IN,
        valueRaw: String = "0",
        status: String = "ok",
        isTokenTransfer: Boolean = false,
        tokenSymbol: String? = null,
        tokenDecimals: Int? = null,
        pending: Boolean = false,
    ) = com.bawa.wallet.history.HistoryItem(
        chainId = chainId,
        hash = hash,
        timestampMillis = ts,
        direction = direction,
        counterparty = null,
        valueRaw = valueRaw,
        feeWei = null,
        status = status,
        method = null,
        isTokenTransfer = isTokenTransfer,
        tokenContract = if (isTokenTransfer) "0xtoken" else null,
        tokenSymbol = tokenSymbol,
        tokenDecimals = tokenDecimals,
        pending = pending,
    )

    private fun section(
        chain: com.bawa.wallet.chains.Chain,
        status: com.bawa.wallet.history.ChainLoadStatus =
            com.bawa.wallet.history.ChainLoadStatus.LOADED,
        items: List<com.bawa.wallet.history.HistoryItem> = emptyList(),
    ) = com.bawa.wallet.history.ChainFeedSection(chain, status, items)

    @Test
    fun latestActivitySelectionOrder() {
        val eth = com.bawa.wallet.chains.Chain.ETHEREUM
        val base = com.bawa.wallet.chains.Chain.BASE
        // Newest dated wins across chains, in the feed's order.
        val picked = HomeStripPolicy.latestActivityOf(
            listOf(
                section(
                    eth,
                    items = listOf(
                        item(ts = 500L, valueRaw = "1000000000000000000"),
                    ),
                ),
                section(
                    base,
                    items = listOf(
                        item(
                            chainId = 8453L, hash = "0xbbb", ts = 900L,
                            direction = com.bawa.wallet.history.Direction.OUT,
                            valueRaw = "500000000000000000",
                        ),
                    ),
                ),
            ),
        )
        assertEquals("Sent", picked?.verb)
        assertEquals("0.5 ETH", picked?.amountText)
        assertFalse(picked!!.pending)
        assertFalse(picked.failed)
        // A token transfer states its amount at its own
        // decimals and symbol.
        val token = HomeStripPolicy.latestActivityOf(
            listOf(
                section(
                    eth,
                    items = listOf(
                        item(
                            ts = 700L, valueRaw = "200000000",
                            isTokenTransfer = true,
                            tokenSymbol = "USDC", tokenDecimals = 6,
                        ),
                    ),
                ),
            ),
        )
        assertEquals("Received", token?.verb)
        assertEquals("200 USDC", token?.amountText)
        // A failed item carries the failed flag.
        val failed = HomeStripPolicy.latestActivityOf(
            listOf(section(eth, items = listOf(item(ts = 700L, status = "error")))),
        )
        assertTrue(failed!!.failed)
        assertFalse(failed.pending)
    }

    @Test
    fun latestActivitySelectionEdgeStates() {
        val eth = com.bawa.wallet.chains.Chain.ETHEREUM
        // Nothing loaded: no cell.
        assertNull(HomeStripPolicy.latestActivityOf(emptyList()))
        assertNull(
            HomeStripPolicy.latestActivityOf(
                listOf(
                    section(
                        eth,
                        status = com.bawa.wallet.history.ChainLoadStatus.LOADING,
                        items = listOf(item()),
                    ),
                ),
            ),
        )
        // Undated items only: recency is unprovable — no cell.
        assertNull(
            HomeStripPolicy.latestActivityOf(
                listOf(section(eth, items = listOf(item(ts = null)))),
            ),
        )
        // A synthetic pending item (MAX_VALUE, zero raw, no
        // decimals story) wins over dated items; its unknown
        // amount is omitted, never stated as zero.
        val pending = HomeStripPolicy.latestActivityOf(
            listOf(
                section(
                    eth,
                    items = listOf(
                        item(ts = 900L, valueRaw = "1000000000000000000"),
                        item(
                            hash = "0xccc", ts = Long.MAX_VALUE,
                            direction = com.bawa.wallet.history.Direction.OUT,
                            valueRaw = "0", status = "pending", pending = true,
                        ),
                    ),
                ),
            ),
        )
        assertTrue(pending!!.pending)
        assertEquals("Sent", pending.verb)
        assertNull(pending.amountText)
        // A token transfer without decimals states no amount.
        val noDecimals = HomeStripPolicy.latestActivityOf(
            listOf(
                section(
                    eth,
                    items = listOf(
                        item(
                            ts = 700L, valueRaw = "200000000",
                            isTokenTransfer = true,
                            tokenSymbol = "USDC", tokenDecimals = null,
                        ),
                    ),
                ),
            ),
        )
        assertEquals("Received", noDecimals?.verb)
        assertNull(noDecimals?.amountText)
    }

    @Test
    fun stakedFigureMatrix() {
        val price = bd("150")
        // Lido leg only.
        assertEquals(
            bd("100"),
            HomeStripPolicy.stakedFigureUsd(bd("100"), lidoFailed = false, 0L, null),
        )
        // Solana leg only: 2 SOL at $150.
        assertEquals(
            0,
            bd("300").compareTo(
                HomeStripPolicy.stakedFigureUsd(null, lidoFailed = false, 2_000_000_000L, price),
            ),
        )
        // Both legs sum.
        assertEquals(
            0,
            bd("400").compareTo(
                HomeStripPolicy.stakedFigureUsd(bd("100"), lidoFailed = false, 2_000_000_000L, price),
            ),
        )
        // A failed/unpriced Lido leg suppresses the whole
        // figure, however good the SOL leg is.
        assertNull(
            HomeStripPolicy.stakedFigureUsd(bd("100"), lidoFailed = true, 2_000_000_000L, price),
        )
        // Staked SOL without a price suppresses too.
        assertNull(
            HomeStripPolicy.stakedFigureUsd(null, lidoFailed = false, 2_000_000_000L, null),
        )
        // Nothing staked, or a zero total, states nothing.
        assertNull(HomeStripPolicy.stakedFigureUsd(null, lidoFailed = false, 0L, price))
        assertNull(HomeStripPolicy.stakedFigureUsd(bd("0"), lidoFailed = false, 0L, price))
    }

    // ---------- HomeListPolicy ----------

    private fun row(
        id: String,
        name: String,
        symbol: String = name,
        network: String = "Ethereum",
        fiat: String? = null,
        change: String? = null,
    ) = HomeRowData(id, name, symbol, network, fiat?.let { bd(it) }, change?.let { bd(it) })

    @Test
    fun sortValueChain() {
        val rows = listOf(
            row("a", "Beta", fiat = "10", change = "5"),
            row("b", "Alpha", fiat = "10", change = "9"),
            row("c", "Gamma", fiat = null, change = "99"),
            row("d", "Delta", fiat = "50", change = "-1"),
            row("e", "Alpha", network = "Base", fiat = "10", change = "9"),
        )
        // Value desc; ties by name; same-name ties by change
        // (equal here) then network (Base before Ethereum).
        assertEquals(
            listOf("d", "e", "b", "a", "c"),
            HomeListPolicy.sorted(rows, HomeSort.VALUE).map { it.id },
        )
    }

    @Test
    fun sortValueTiesAtDisplayPrecision() {
        // QA2-004: dust rows that all DISPLAY as $0.00 must
        // order by the tiebreak chain (name first), not by
        // their sub-cent full-precision values — otherwise
        // the visible order reshuffles on every price tick.
        val dust = listOf(
            row("a", "Charlie", fiat = "0.004"),
            row("b", "Alpha", fiat = "0.002"),
            row("c", "Bravo", fiat = "0.003"),
        )
        val canonical = listOf("b", "c", "a")
        assertEquals(
            canonical,
            HomeListPolicy.sorted(dust, HomeSort.VALUE).map { it.id },
        )
        // The same rows in a different input order — as a
        // refresh would deliver them — give the SAME order.
        assertEquals(
            canonical,
            HomeListPolicy.sorted(dust.reversed(), HomeSort.VALUE).map { it.id },
        )
        assertEquals(
            canonical,
            HomeListPolicy.sorted(
                listOf(dust[1], dust[2], dust[0]), HomeSort.VALUE,
            ).map { it.id },
        )
    }

    @Test
    fun sortValueDisplayCentStillOutranksZeroDisplay() {
        // QA2-004: quantising is to the DISPLAYED cent, not
        // to whole dollars — a row worth a real cent ($0.006
        // displays $0.01) still outranks the $0.00 rows.
        val rows = listOf(
            row("a", "Alpha", fiat = "0.004"),
            row("b", "Zulu", fiat = "0.006"),
        )
        assertEquals(
            listOf("b", "a"),
            HomeListPolicy.sorted(rows, HomeSort.VALUE).map { it.id },
        )
    }

    @Test
    fun homeRowFiatKnownZeroIsZero() {
        // QA2-008: a known zero balance prices at exactly
        // $0.00 even when the priced value never arrived;
        // anything else unknown keeps the dash (null).
        assertEquals(
            0, BigDecimal.ZERO.compareTo(
                HomeListPolicy.homeRowFiat(null, isZeroBalance = true),
            ),
        )
        assertNull(HomeListPolicy.homeRowFiat(null, isZeroBalance = false))
        val priced = bd("12.34")
        assertEquals(priced, HomeListPolicy.homeRowFiat(priced, isZeroBalance = true))
        assertEquals(priced, HomeListPolicy.homeRowFiat(priced, isZeroBalance = false))
    }

    @Test
    fun rowPriceTextNullIsAbsence() {
        // POLISH-1 / P-C2: an unfetched price renders as
        // nothing in the row's price slot — never a stale or
        // fabricated figure.
        assertNull(
            HomeListPolicy.rowPriceText(null, FiatCurrency.USD, BigDecimal.ONE),
        )
    }

    @Test
    fun rowPriceTextGroupedTwoDp() {
        // The one price shape (FiatMoney.formatPrice):
        // grouped, 2dp at a cent and above.
        assertEquals(
            "$1,452.04",
            HomeListPolicy.rowPriceText(bd("1452.04"), FiatCurrency.USD, BigDecimal.ONE),
        )
    }

    @Test
    fun rowPriceTextSubCentPrecision() {
        // QA-021 precision, inherited: 4dp below a cent, and
        // the 6dp floor — a real price never prints $0.00.
        assertEquals(
            "$0.001405",
            HomeListPolicy.rowPriceText(bd("0.001405"), FiatCurrency.USD, BigDecimal.ONE),
        )
        assertEquals(
            "$0.0₄123",
            HomeListPolicy.rowPriceText(bd("0.0000123"), FiatCurrency.USD, BigDecimal.ONE),
        )
    }

    @Test
    fun rowPriceTextZeroIsZero() {
        // A feed-reported zero is a fact and prints as one.
        assertEquals(
            "$0.00",
            HomeListPolicy.rowPriceText(BigDecimal.ZERO, FiatCurrency.USD, BigDecimal.ONE),
        )
    }

    @Test
    fun rowPriceTextConvertsCurrency() {
        // The display currency's rate applies, like every
        // other figure on the row.
        assertEquals(
            "€92.00",
            HomeListPolicy.rowPriceText(
                bd("100"), FiatCurrency.EUR, bd("0.92"),
            ),
        )
    }

    @Test
    fun searchOverlayDismissal() {
        // POLISH-1 / P-C1: at rest at the opened position,
        // the overlay stays.
        assertFalse(HomeSearchOverlayPolicy.shouldDismiss(0, 0, 0, 0, scrollStarted = false))
        assertFalse(HomeSearchOverlayPolicy.shouldDismiss(3, 40, 3, 40, scrollStarted = false))
        // Any movement of the list dismisses — either
        // direction, index or offset.
        assertTrue(HomeSearchOverlayPolicy.shouldDismiss(0, 0, 0, 12, scrollStarted = false))
        assertTrue(HomeSearchOverlayPolicy.shouldDismiss(0, 0, 1, 0, scrollStarted = false))
        assertTrue(HomeSearchOverlayPolicy.shouldDismiss(3, 40, 3, 4, scrollStarted = false))
        // A fresh scroll gesture dismisses even where the
        // offset cannot move (the top edge, either way).
        assertTrue(HomeSearchOverlayPolicy.shouldDismiss(0, 0, 0, 0, scrollStarted = true))
    }

    @Test
    fun searchOverlayGraceWindow() {
        // DEEP POLISH: the post-open grace - inside the
        // window, position drift alone (the price stream
        // settling the list) does NOT dismiss the panel the
        // user just opened.
        assertEquals(600L, HomeSearchOverlayPolicy.GRACE_MS)
        assertFalse(
            HomeSearchOverlayPolicy.shouldDismiss(
                0, 0, 0, 12, scrollStarted = false, elapsedSinceOpenMs = 0L,
            ),
        )
        assertFalse(
            HomeSearchOverlayPolicy.shouldDismiss(
                0, 0, 1, 0, scrollStarted = false, elapsedSinceOpenMs = 599L,
            ),
        )
        // A clock edge (negative elapsed) counts as inside.
        assertFalse(
            HomeSearchOverlayPolicy.shouldDismiss(
                0, 0, 0, 12, scrollStarted = false, elapsedSinceOpenMs = -1L,
            ),
        )
        // A genuine scroll gesture dismisses immediately,
        // window or not.
        assertTrue(
            HomeSearchOverlayPolicy.shouldDismiss(
                0, 0, 0, 0, scrollStarted = true, elapsedSinceOpenMs = 0L,
            ),
        )
        // At the window's end the shipped policy resumes:
        // drift dismisses again.
        assertTrue(
            HomeSearchOverlayPolicy.shouldDismiss(
                0, 0, 0, 12, scrollStarted = false, elapsedSinceOpenMs = 600L,
            ),
        )
        // No movement never dismisses, in or out of the window.
        assertFalse(
            HomeSearchOverlayPolicy.shouldDismiss(
                3, 40, 3, 40, scrollStarted = false, elapsedSinceOpenMs = 10_000L,
            ),
        )
    }

    @Test
    fun sortNameAndChange() {
        val rows = listOf(
            row("a", "Beta", change = "5"),
            row("b", "alpha", change = null),
            row("c", "Gamma", change = "12"),
        )
        assertEquals(
            listOf("b", "a", "c"),
            HomeListPolicy.sorted(rows, HomeSort.NAME).map { it.id },
        )
        // Change desc, unknown change last.
        assertEquals(
            listOf("c", "a", "b"),
            HomeListPolicy.sorted(rows, HomeSort.CHANGE).map { it.id },
        )
    }

    @Test
    fun sortFallsBackToNameWhileHidden() {
        assertEquals(HomeSort.NAME, HomeListPolicy.effectiveSort(HomeSort.VALUE, hideBalances = true))
        assertEquals(HomeSort.NAME, HomeListPolicy.effectiveSort(HomeSort.CHANGE, hideBalances = true))
        assertEquals(HomeSort.NAME, HomeListPolicy.effectiveSort(HomeSort.NAME, hideBalances = true))
        assertEquals(HomeSort.VALUE, HomeListPolicy.effectiveSort(HomeSort.VALUE, hideBalances = false))
        assertEquals(HomeSort.CHANGE, HomeListPolicy.effectiveSort(HomeSort.CHANGE, hideBalances = false))
    }

    @Test
    fun searchMatchesNameSymbolNetwork() {
        val usdc = row("a", "USD Coin", symbol = "USDC", network = "Base")
        assertTrue(HomeListPolicy.matches(usdc, "usd"))
        assertTrue(HomeListPolicy.matches(usdc, "USDC"))
        assertTrue(HomeListPolicy.matches(usdc, "base"))
        assertTrue(HomeListPolicy.matches(usdc, "  coin "))
        assertTrue(HomeListPolicy.matches(usdc, ""))
        assertFalse(HomeListPolicy.matches(usdc, "solana"))
    }

    @Test
    fun smallBalancePartition() {
        val rows = listOf(
            row("big", "Big", fiat = "250"),
            row("dust", "Dust", fiat = "0.42"),
            row("zero", "Zero", fiat = "0"),
            row("unpriced", "Mystery", fiat = null),
            row("edge", "Edge", fiat = "1.00"),
        )
        assertTrue(HomeListPolicy.isSmallBalance(rows[1]))
        assertFalse(HomeListPolicy.isSmallBalance(rows[0]))
        assertFalse(HomeListPolicy.isSmallBalance(rows[2]))
        assertFalse(HomeListPolicy.isSmallBalance(rows[3]))
        // Exactly $1 is not a small balance.
        assertFalse(HomeListPolicy.isSmallBalance(rows[4]))

        val (visible, small) = HomeListPolicy.partitionSmall(rows, hideBalances = false, expanded = false)
        assertEquals(listOf("big", "zero", "unpriced", "edge"), visible.map { it.id })
        assertEquals(listOf("dust"), small.map { it.id })

        // Expanded or hidden: no collapse at all.
        val (allE, smallE) = HomeListPolicy.partitionSmall(rows, hideBalances = false, expanded = true)
        assertEquals(rows.map { it.id }, allE.map { it.id })
        assertTrue(smallE.isEmpty())
        val (allH, smallH) = HomeListPolicy.partitionSmall(rows, hideBalances = true, expanded = false)
        assertEquals(rows.map { it.id }, allH.map { it.id })
        assertTrue(smallH.isEmpty())
    }

    @Test
    fun cachedTagRule() {
        assertFalse(HomeListPolicy.showCachedTag(hasRows = false, lastSuccessAtMillis = null, lastAttemptFailed = true))
        assertTrue(HomeListPolicy.showCachedTag(hasRows = true, lastSuccessAtMillis = null, lastAttemptFailed = false))
        assertTrue(HomeListPolicy.showCachedTag(hasRows = true, lastSuccessAtMillis = 5L, lastAttemptFailed = true))
        assertFalse(HomeListPolicy.showCachedTag(hasRows = true, lastSuccessAtMillis = 5L, lastAttemptFailed = false))
    }
}
