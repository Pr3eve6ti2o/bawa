package com.bawa.wallet.accounting

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * G30: the pure FIFO engine (design §5/§7.4) — FIFO ordering and
 * lot splitting, the swap pairing identity, the §2.6 fee model,
 * own-account carry-over (§5.2), and reconciliation as the
 * coverage arbiter (§5.1) in both directions.
 *
 * Amounts are whole units (decimals = 0) unless a test says
 * otherwise, so every expected figure is exact.
 */
class FifoEngineTest {

    private val acct = "0xabc"
    private val asset = "1:native"
    private val nativeFeeAsset = "1:native"

    private var nextId = 0L

    private fun ev(
        kind: EventKind,
        amount: Long,
        price: String? = null,
        tier: PriceTier = PriceTier.EXACT,
        ts: Long = 0L,
        leg: Int = 0,
        tx: String = "0xtx${nextId}",
        feeAsset: String? = null,
        feeAmount: Long? = null,
        feeUsd: String? = null,
        provenance: Provenance = Provenance.JOURNAL,
    ): ResolvedEvent {
        nextId++
        return ResolvedEvent(
            AccountingEvent(
                id = nextId,
                account = acct,
                family = Family.EVM,
                chainId = 1,
                txHash = tx,
                legIndex = leg,
                timestampMillis = ts,
                kind = kind,
                assetKey = asset,
                amountRaw = BigInteger.valueOf(amount),
                unitPriceUsd = price?.let { BigDecimal(it) },
                priceTier = if (price == null) PriceTier.UNKNOWN else tier,
                provenance = provenance,
                feeAssetKey = feeAsset,
                feeAmountRaw = feeAmount?.let { BigInteger.valueOf(it) },
                feeUsd = feeUsd?.let { BigDecimal(it) },
            )
        )
    }

    private fun rebuild(
        events: List<ResolvedEvent>,
        balance: Long,
        carriedIn: Map<String, List<CarriedLot>> = emptyMap(),
        currentPrice: String? = null,
        decimals: Int = 0,
    ): PoolOutput = FifoEngine.rebuildPool(
        events = events,
        carriedIn = carriedIn,
        balanceRaw = BigInteger.valueOf(balance),
        decimals = decimals,
        currentPriceUsd = currentPrice?.let { BigDecimal(it) },
        historyReadBackToMillis = null,
        account = acct,
        assetKey = asset,
    )

    private fun assertBd(expected: String, actual: BigDecimal?) {
        assertTrue("expected $expected but was $actual", actual != null && actual.compareTo(BigDecimal(expected)) == 0)
    }

    @Test
    fun fifoOrderingAndLotSplitting() {
        val out = rebuild(
            listOf(
                ev(EventKind.ACQUIRE, 10, price = "2", ts = 1),
                ev(EventKind.ACQUIRE, 10, price = "3", ts = 2),
                ev(EventKind.DISPOSE, 15, price = "4", ts = 3),
            ),
            balance = 5,
            currentPrice = "5",
        )
        // FIFO: the disposal eats lot 1 (10 @ 2 -> gain 20) then
        // splits lot 2 (5 @ 3 -> gain 5).
        assertBd("25", out.report.realisedGainUsd)
        assertEquals(1, out.lots.size)
        assertEquals(BigInteger.valueOf(5), out.lots[0].remainingRaw)
        assertBd("3", out.lots[0].unitCostUsd)
        assertBd("10", out.report.unrealisedGainUsd) // 5 x (5 - 3)
        assertEquals(CoverageState.FULL, out.report.unrealisedCoverage)
        assertEquals(CoverageState.FULL, out.report.realisedCoverage)
        assertEquals(2, out.matches.size)
    }

    @Test
    fun swapPairingIdentityOneFigureBothLegs() {
        // The service resolves an inferred pair to a single figure:
        // dispose 10 units whose total value is $30; the acquired
        // pool's lot must carry total cost EXACTLY $30 — proceeds
        // (disposal) ≡ cost (acquisition), never two prices.
        val disposeOut = rebuild(
            listOf(
                ev(EventKind.ACQUIRE, 10, price = "1", ts = 1),
                ev(EventKind.DISPOSE, 10, price = "3", ts = 2),
            ),
            balance = 0,
        )
        assertBd("20", disposeOut.report.realisedGainUsd) // 30 - 10
        val acquireOut = rebuild(
            listOf(
                // unit cost 30 / 5 units, as the pairing pass derives it
                ev(EventKind.ACQUIRE, 5, price = "6", ts = 2),
            ),
            balance = 5,
            currentPrice = "6",
        )
        val acquiredTotalCost = BigDecimal(acquireOut.lots[0].remainingRaw) * acquireOut.lots[0].unitCostUsd!!
        assertBd("30", acquiredTotalCost)
        assertBd("0", acquireOut.report.unrealisedGainUsd)
    }

    @Test
    fun feeOnlyEventConsumesLotsButNeverEntersTheHeadline() {
        val out = rebuild(
            listOf(
                ev(EventKind.ACQUIRE, 10, price = "100", ts = 1),
                ev(EventKind.FEE_ONLY, 1, ts = 2, feeAsset = nativeFeeAsset, feeAmount = 1, feeUsd = "100"),
            ),
            balance = 9,
        )
        assertEquals(BigInteger.valueOf(9), out.lots[0].remainingRaw)
        assertNull(out.report.realisedGainUsd) // no disposal headline exists
        assertTrue(out.matches.all { it.fee })
        assertEquals(CoverageState.FULL, out.report.unrealisedCoverage)
    }

    @Test
    fun feeInTheDisposedAssetExtendsTheDisposalQuantity() {
        // Send 10 @ cost 100, price 110, fee 1 unit of the same
        // asset: 11 units leave; proceeds are the 10 units' value;
        // the fee's cost rides inside the disposal match (§2.6).
        val out = rebuild(
            listOf(
                ev(EventKind.ACQUIRE, 11, price = "100", ts = 1),
                ev(
                    EventKind.DISPOSE, 10, price = "110", ts = 2,
                    feeAsset = nativeFeeAsset, feeAmount = 1, feeUsd = "110",
                ),
            ),
            balance = 0,
        )
        assertBd("0", out.report.realisedGainUsd) // 1100 - 11 x 100
        assertTrue(out.lots.isEmpty())
        assertTrue(out.matches.none { it.fee })
    }

    @Test
    fun feeInAnotherAssetReducesProceeds() {
        val out = rebuild(
            listOf(
                ev(EventKind.ACQUIRE, 10, price = "5", ts = 1),
                ev(
                    EventKind.DISPOSE, 10, price = "6", ts = 2,
                    feeAsset = "1:0xother", feeAmount = 1, feeUsd = "3",
                ),
            ),
            balance = 0,
        )
        assertBd("7", out.report.realisedGainUsd) // (60 - 3) - 50
    }

    @Test
    fun pairAllocatedFeeDoesNotAlsoReduceProceeds() {
        // A paired swap's fee went into the acquired lot's cost
        // (service pairing pass); reducing proceeds too would
        // count one fee twice.
        val dispose = ev(
            EventKind.DISPOSE, 10, price = "6", ts = 2,
            feeAsset = "1:0xother", feeAmount = 1, feeUsd = "3",
        ).copy(feeAllocatedToPair = true)
        val out = rebuild(
            listOf(ev(EventKind.ACQUIRE, 10, price = "5", ts = 1), dispose),
            balance = 0,
        )
        assertBd("10", out.report.realisedGainUsd) // 60 - 50
    }

    @Test
    fun ownTransferCarriesLotsWithBasisIntact() {
        val sender = rebuild(
            listOf(
                ev(EventKind.ACQUIRE, 10, price = "2", ts = 1),
                ev(EventKind.OWN_TRANSFER_OUT, 4, ts = 2, tx = "0xmove"),
            ),
            balance = 6,
        )
        val carried = sender.carriedOut[AccountingEvents.carriedKey("0xmove", asset)]
        assertEquals(1, carried!!.size)
        assertEquals(BigInteger.valueOf(4), carried[0].amountRaw)
        assertBd("2", carried[0].unitCostUsd)
        assertNull(sender.report.realisedGainUsd) // moving is not selling

        val receiver = rebuild(
            listOf(ev(EventKind.OWN_TRANSFER_IN, 4, ts = 2, tx = "0xmove")),
            balance = 4,
            carriedIn = sender.carriedOut,
            currentPrice = "3",
        )
        assertEquals(BigInteger.valueOf(4), receiver.report.knownQtyRaw)
        assertBd("4", receiver.report.unrealisedGainUsd) // 4 x (3 - 2)
        assertEquals(CoverageState.FULL, receiver.report.unrealisedCoverage)
    }

    @Test
    fun ownTransferInWithoutTheSendingSideFallsBackToUnknown() {
        val out = rebuild(
            listOf(ev(EventKind.OWN_TRANSFER_IN, 4, ts = 2, tx = "0xmove")),
            balance = 4,
            currentPrice = "3",
        )
        assertEquals(BigInteger.valueOf(4), out.report.unknownQtyRaw)
        assertEquals(BigInteger.ZERO, out.report.knownQtyRaw)
        assertEquals(CoverageState.NONE, out.report.unrealisedCoverage)
        assertBd("0", out.report.unrealisedGainUsd) // known side only: nothing
    }

    @Test
    fun reconciliationShortfallIsUnexplainedBalance() {
        // The scrolled-window shape (§5.1): the balance holds more
        // than the corpus ever saw arrive.
        val out = rebuild(
            listOf(ev(EventKind.ACQUIRE, 5, price = "2", ts = 1)),
            balance = 8,
            currentPrice = "2",
        )
        assertEquals(BigInteger.valueOf(3), out.report.unexplainedRaw)
        assertEquals(CoverageState.PARTIAL, out.report.unrealisedCoverage)
    }

    @Test
    fun reconciliationExcessBecomesUnrecordedDisposals() {
        val out = rebuild(
            listOf(ev(EventKind.ACQUIRE, 10, price = "2", ts = 1)),
            balance = 4,
            currentPrice = "2",
        )
        assertEquals(BigInteger.valueOf(4), out.report.knownQtyRaw)
        assertEquals(1, out.report.unrecordedDisposals)
        assertEquals(CoverageState.PARTIAL, out.report.realisedCoverage)
        // The remaining holding itself is fully explained.
        assertEquals(CoverageState.FULL, out.report.unrealisedCoverage)
        assertTrue(out.matches.any { it.unrecorded && it.realisedGainUsd == null })
    }

    @Test
    fun disposalBeyondTheCorpusHasUncomputableGain() {
        // The scrolled window's other half: a disposal whose lots
        // scrolled out before the corpus begins.
        val out = rebuild(
            listOf(ev(EventKind.DISPOSE, 5, price = "10", ts = 1)),
            balance = 0,
        )
        assertNull(out.report.realisedGainUsd)
        assertEquals(CoverageState.PARTIAL, out.report.realisedCoverage)
        assertTrue(out.matches.any { it.lotEventId == -1L && it.realisedGainUsd == null })
    }

    @Test
    fun estimatedLotsDemoteFullToFullEstimated() {
        val out = rebuild(
            listOf(ev(EventKind.ACQUIRE, 5, price = "2", tier = PriceTier.ESTIMATED, ts = 1)),
            balance = 5,
            currentPrice = "4",
        )
        assertEquals(CoverageState.FULL_ESTIMATED, out.report.unrealisedCoverage)
        assertBd("10", out.report.unrealisedGainUsd)
    }

    @Test
    fun unknownLotsMakePartialAndContributeNothing() {
        val out = rebuild(
            listOf(
                ev(EventKind.ACQUIRE, 5, price = "2", ts = 1),
                ev(EventKind.ACQUIRE, 5, price = null, ts = 2),
            ),
            balance = 10,
            currentPrice = "4",
        )
        assertEquals(CoverageState.PARTIAL, out.report.unrealisedCoverage)
        assertEquals(BigInteger.valueOf(5), out.report.knownQtyRaw)
        assertEquals(BigInteger.valueOf(5), out.report.unknownQtyRaw)
        assertBd("10", out.report.unrealisedGainUsd) // only the known 5 count
    }

    @Test
    fun disposalConsumingUnknownLotsHasUncomputableGain() {
        val out = rebuild(
            listOf(
                ev(EventKind.ACQUIRE, 5, price = null, ts = 1),
                ev(EventKind.DISPOSE, 5, price = "10", ts = 2),
            ),
            balance = 0,
        )
        assertNull(out.report.realisedGainUsd)
        assertEquals(CoverageState.PARTIAL, out.report.realisedCoverage)
    }

    @Test
    fun rewardLotCarriesMarketValueAtRecognition() {
        val out = rebuild(
            listOf(
                ev(EventKind.ACQUIRE, 10, price = "100", ts = 1),
                ev(EventKind.REWARD, 2, price = "150", ts = 2),
            ),
            balance = 12,
            currentPrice = "150",
        )
        assertEquals(CoverageState.FULL, out.report.unrealisedCoverage)
        // 10 x (150-100) + 2 x (150-150): the reward's gain is
        // recognised from withdraw, not before (§2.7).
        assertBd("500", out.report.unrealisedGainUsd)
    }

    @Test
    fun dustToleranceReconcilesTinyDifferences() {
        // decimals 18: dust is 10^12 raw (one 1e-6 display unit,
        // §5.1's stated tolerance) — an excess within dust is
        // silently reconciled, not an unrecorded disposal.
        val dust = BigInteger.TEN.pow(12)
        val direct = FifoEngine.rebuildPool(
            events = listOf(
                ResolvedEvent(
                    AccountingEvent(
                        id = 1, account = acct, family = Family.EVM, chainId = 1,
                        txHash = "0xd", legIndex = 0, timestampMillis = 1,
                        kind = EventKind.ACQUIRE, assetKey = asset,
                        amountRaw = BigInteger.TEN.pow(18) + dust,
                        unitPriceUsd = BigDecimal("2"), priceTier = PriceTier.EXACT,
                        provenance = Provenance.JOURNAL,
                    )
                ),
            ),
            carriedIn = emptyMap(),
            balanceRaw = BigInteger.TEN.pow(18),
            decimals = 18,
            currentPriceUsd = BigDecimal("2"),
            historyReadBackToMillis = null,
            account = acct,
            assetKey = asset,
        )
        assertEquals(BigInteger.ZERO, direct.report.unexplainedRaw)
        assertEquals(CoverageState.FULL, direct.report.unrealisedCoverage)
        assertEquals(0, direct.report.unrecordedDisposals)
    }

    @Test
    fun reconciliationExcessCountsEveryUnrecordedLot() {
        // AUD-081: the excess spans BOTH lots (5 + 1 of the
        // second) — the count is the matches actually added,
        // not the constant 1 the single-lot case produced.
        val out = rebuild(
            listOf(
                ev(EventKind.ACQUIRE, 5, price = "2", ts = 1),
                ev(EventKind.ACQUIRE, 5, price = "2", ts = 2),
            ),
            balance = 4,
            currentPrice = "2",
        )
        assertEquals(2, out.report.unrecordedDisposals)
        assertEquals(2, out.matches.count { it.unrecorded })
    }

    @Test
    fun engineLotKeepsItsOriginalSizeAfterPartialConsumption() {
        // AUD-081: EngineLot.amountRaw is the acquisition
        // size; remainingRaw is what is left. The mapping
        // used to pass the remainder for both.
        val out = rebuild(
            listOf(
                ev(EventKind.ACQUIRE, 10, price = "2", ts = 1),
                ev(EventKind.DISPOSE, 4, price = "3", ts = 2),
            ),
            balance = 6,
            currentPrice = "2",
        )
        assertEquals(1, out.lots.size)
        assertEquals(BigInteger.valueOf(10), out.lots[0].amountRaw)
        assertEquals(BigInteger.valueOf(6), out.lots[0].remainingRaw)
    }
}
