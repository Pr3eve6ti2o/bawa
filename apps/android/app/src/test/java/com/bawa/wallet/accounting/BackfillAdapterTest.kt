package com.bawa.wallet.accounting

import com.bawa.wallet.data.HistoryEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/**
 * G30: the backfill adapter (design §7.3) over recorded history
 * shapes — including the §10 named fixtures: a poisoned history
 * (zero-value inbound creates no lot; a nonzero untracked inbound
 * creates an UNKNOWN lot) and the shapes behind §5.1's
 * reconciliation paths.
 */
class BackfillAdapterTest {

    private val acct = "0x1111111111111111111111111111111111111111"
    private val other = "0x2222222222222222222222222222222222222222"
    private val own2 = "0x3333333333333333333333333333333333333333"
    private val usdc = "0x833589fcd6edb6e08f4c7c32d4f71b54bda02913"
    private val weth = "0x4200000000000000000000000000000000000006"
    private val chainId = 8453L
    private val nativeKey = "8453:native"
    private val usdcKey = "8453:$usdc"
    private val wethKey = "8453:$weth"

    private fun tx(
        hash: String,
        from: String,
        to: String?,
        value: String = "0",
        fee: String? = null,
        status: String = "ok",
        ts: Long = 1_000L,
        method: String? = null,
    ) = HistoryEntity(
        chainId = chainId, account = acct, entryKey = hash.lowercase(), hash = hash,
        timestampMillis = ts, fromAddr = from, toAddr = to, valueRaw = value,
        feeWei = fee, status = status, method = method, kind = "TX",
        tokenContract = null, tokenSymbol = null, tokenDecimals = null,
    )

    private fun tt(
        hash: String,
        from: String,
        to: String?,
        contract: String,
        value: String,
        ts: Long = 1_000L,
        index: Int = 0,
    ) = HistoryEntity(
        chainId = chainId, account = acct,
        entryKey = "${hash.lowercase()}:tt:${contract.lowercase()}:$index", hash = hash,
        timestampMillis = ts, fromAddr = from, toAddr = to, valueRaw = value,
        feeWei = null, status = "ok", method = null, kind = "TOKEN_TRANSFER",
        tokenContract = contract, tokenSymbol = "TKN", tokenDecimals = 6,
    )

    private fun convert(rows: List<HistoryEntity>, own: Set<String> = setOf(acct)) =
        BackfillAdapter.eventsForAccount(rows, acct, chainId, own)

    @Test
    fun externalDepositIsAnUnknownBasisAcquire() {
        val events = convert(listOf(tt("0xa", other, acct, usdc, "5000000")))
        assertEquals(1, events.size)
        val e = events[0]
        assertEquals(EventKind.ACQUIRE, e.kind)
        assertEquals(usdcKey, e.assetKey)
        assertEquals(BigInteger("5000000"), e.amountRaw)
        assertNull(e.unitPriceUsd)
        assertEquals(PriceTier.UNKNOWN, e.priceTier)
        assertEquals(Provenance.BACKFILL, e.provenance)
    }

    @Test
    fun plainNativeSendIsADisposeCarryingTheActualFee() {
        val events = convert(
            listOf(tx("0xb", acct, other, value = "1000", fee = "21"))
        )
        assertEquals(1, events.size)
        val e = events[0]
        assertEquals(EventKind.DISPOSE, e.kind)
        assertEquals(nativeKey, e.assetKey)
        assertEquals(nativeKey, e.feeAssetKey)
        assertEquals(BigInteger("21"), e.feeAmountRaw)
    }

    @Test
    fun oneOutOneInIsAnInferredSwapPair() {
        val events = convert(
            listOf(
                tx("0xc", acct, other, value = "0", fee = "30", method = "swap"),
                tt("0xc", acct, other, usdc, "100000000"),
                tt("0xc", other, acct, weth, "500000000000000000", index = 1),
            )
        )
        assertEquals(2, events.size)
        val dispose = events.first { it.kind == EventKind.DISPOSE }
        val acquire = events.first { it.kind == EventKind.ACQUIRE }
        assertEquals(usdcKey, dispose.assetKey)
        assertEquals(wethKey, acquire.assetKey)
        assertEquals(Provenance.INFERRED, dispose.provenance)
        assertEquals(Provenance.INFERRED, acquire.provenance)
        assertNull(acquire.unitPriceUsd) // pairing identity prices it, not a candle
        assertEquals(BigInteger("30"), dispose.feeAmountRaw)
        assertNull(acquire.feeAmountRaw)
    }

    @Test
    fun nativeInSwapPairsToo() {
        val events = convert(
            listOf(
                tx("0xd", acct, other, value = "1000000000000000000", fee = "30"),
                tt("0xd", other, acct, usdc, "3000000000"),
            )
        )
        assertEquals(2, events.size)
        assertTrue(events.any { it.kind == EventKind.DISPOSE && it.assetKey == nativeKey })
        assertTrue(events.any { it.kind == EventKind.ACQUIRE && it.assetKey == usdcKey })
        assertTrue(events.all { it.provenance == Provenance.INFERRED })
    }

    @Test
    fun multiAssetTxFallsBackToStandaloneLegs() {
        // §2.5: more than one asset on a side is not inferred —
        // each leg stands alone (priced by candle or UNKNOWN).
        val events = convert(
            listOf(
                tx("0xe", acct, other, value = "0", fee = "30"),
                tt("0xe", acct, other, usdc, "100"),
                tt("0xe", acct, other, weth, "200", index = 1),
                tt("0xe", other, acct, usdc, "50", index = 2),
            )
        )
        assertEquals(3, events.size)
        assertTrue(events.all { it.provenance == Provenance.BACKFILL })
        assertEquals(2, events.count { it.kind == EventKind.DISPOSE })
        assertEquals(1, events.count { it.kind == EventKind.ACQUIRE })
    }

    @Test
    fun failedTxIsFeeOnly() {
        val events = convert(
            listOf(tx("0xf", acct, other, value = "1000", fee = "21", status = "error"))
        )
        assertEquals(1, events.size)
        assertEquals(EventKind.FEE_ONLY, events[0].kind)
        assertEquals(BigInteger("21"), events[0].amountRaw)
    }

    @Test
    fun pendingTxKeepsItsValueLegs() {
        // JOB5-WAVE1A (F-01): a PENDING transaction has not
        // reverted — it has not mined yet. The pre-fix
        // `status != "ok"` predicate treated it as failed and
        // reduced it to FEE_ONLY, discarding its value flow
        // (and, in AccountingService, deleting its journal
        // legs). Its send converts as a normal DISPOSE.
        val events = convert(
            listOf(tx("0xp", acct, other, value = "1000", fee = "21", status = "pending"))
        )
        assertEquals(1, events.size)
        assertEquals(EventKind.DISPOSE, events[0].kind)
        assertEquals(BigInteger("1000"), events[0].amountRaw)
    }

    @Test
    fun blankAndDifferentlyCasedOkAreNotFailures() {
        // JOB5-WAVE1A (F-01): the house taxonomy reads a blank
        // status as "ok" (the parser's own default) and compares
        // "ok" case-insensitively — neither may trigger the
        // failed-transaction fee-only reduction.
        for (status in listOf("", "OK", "Ok")) {
            val events = convert(
                listOf(tx("0xq", acct, other, value = "1000", fee = "21", status = status))
            )
            assertEquals("status='$status'", 1, events.size)
            assertEquals("status='$status'", EventKind.DISPOSE, events[0].kind)
        }
    }

    @Test
    fun approvalAndNftStyleTxsAreFeeOnly() {
        val approval = convert(listOf(tx("0x10", acct, other, value = "0", fee = "9", method = "approve")))
        assertEquals(listOf(EventKind.FEE_ONLY), approval.map { it.kind })
        // An ERC-721 transfer looks exactly like this in the
        // ERC-20 corpus: a transaction row, no token transfers.
        val nft = convert(listOf(tx("0x11", acct, other, value = "0", fee = "12", method = "transferFrom")))
        assertEquals(listOf(EventKind.FEE_ONLY), nft.map { it.kind })
    }

    @Test
    fun ownAccountTransferIsNotADisposal() {
        val own = setOf(acct, own2)
        val outEvents = convert(listOf(tx("0x12", acct, own2, value = "500", fee = "7")), own)
        assertEquals(EventKind.OWN_TRANSFER_OUT, outEvents.first { it.kind != EventKind.FEE_ONLY }.kind)
        // §5.2: the fee is still a fee event in the sending account.
        assertTrue(outEvents.any { it.kind == EventKind.FEE_ONLY })

        val inEvents = BackfillAdapter.eventsForAccount(
            listOf(tx("0x12", acct, own2, value = "500", fee = "7")),
            own2, chainId, own,
        )
        // From account 2's corpus the same tx is an inbound own
        // transfer (its rows are keyed by ITS address in reality;
        // the adapter keys off the passed account).
        assertTrue(inEvents.any { it.kind == EventKind.OWN_TRANSFER_IN })
    }

    @Test
    fun poisonedZeroValueInboundCreatesNoLot() {
        // G18's CONFIDENT_ZERO_UNTRACKED shape (§5.4): a zero-value
        // inbound notification moves nothing and books nothing.
        val events = convert(listOf(tt("0x13", other, acct, usdc, "0")))
        assertTrue(events.isEmpty())
    }

    @Test
    fun nonzeroUntrackedInboundCreatesAnUnknownLot() {
        // §5.4's UNKNOWN_TOKEN shape: real quantity, no basis.
        val scam = "0x9999999999999999999999999999999999999999"
        val events = convert(listOf(tt("0x14", other, acct, scam, "1000000")))
        assertEquals(1, events.size)
        assertEquals(EventKind.ACQUIRE, events[0].kind)
        assertEquals(PriceTier.UNKNOWN, events[0].priceTier)
        assertNull(events[0].unitPriceUsd)
    }

    @Test
    fun inboundFeeBelongsToTheSenderNotUs() {
        // A receive whose transaction carries a fee: the sender
        // paid it. No fee fields may attach to our acquisition.
        val events = convert(
            listOf(
                tx("0x15", other, acct, value = "0", fee = "21"),
                tt("0x15", other, acct, usdc, "700"),
            )
        )
        val acquire = events.first { it.kind == EventKind.ACQUIRE }
        assertNull(acquire.feeAmountRaw)
        assertTrue(events.none { it.kind == EventKind.FEE_ONLY })
    }

    @Test
    fun selfTransferIsFeeOnly() {
        val events = convert(listOf(tx("0x16", acct, acct, value = "100", fee = "5")))
        assertEquals(listOf(EventKind.FEE_ONLY), events.map { it.kind })
    }

    @Test
    fun undatedTransactionContributesNoEvents() {
        // AUD-050: a transaction NO row dates is not journaled
        // at an invented instant — the old ?: 0L fallback would
        // have stamped this send at epoch 0, misdating its lot
        // and sorting it as the account's oldest activity.
        val events = convert(
            listOf(
                tx("0xu", acct, other, value = "1000", fee = "21")
                    .copy(timestampMillis = null),
            ),
        )
        assertTrue(events.isEmpty())
    }

    @Test
    fun undatedTxRowFallsBackToTheDatedTransferRow() {
        // The pre-existing fallback shape, over dated rows
        // only: the TX row is undated, its transfer row is
        // dated — the events carry the transfer's timestamp.
        val events = convert(
            listOf(
                tx("0xm", other, acct, value = "0").copy(timestampMillis = null),
                tt("0xm", other, acct, usdc, "5000000", ts = 2_000L),
            ),
        )
        assertEquals(1, events.size)
        assertEquals(EventKind.ACQUIRE, events[0].kind)
        assertEquals(2_000L, events[0].timestampMillis)
    }

    @Test
    fun legIdentityIsDeterministicAcrossRowOrderings() {
        val rows = listOf(
            tx("0x17", acct, other, value = "0", fee = "30"),
            tt("0x17", acct, other, usdc, "100"),
            tt("0x17", other, acct, weth, "200", index = 1),
        )
        val a = convert(rows).map { Triple(it.legIndex, it.kind, it.assetKey) }.toSet()
        val b = convert(rows.reversed()).map { Triple(it.legIndex, it.kind, it.assetKey) }.toSet()
        assertEquals(a, b)
    }
}
