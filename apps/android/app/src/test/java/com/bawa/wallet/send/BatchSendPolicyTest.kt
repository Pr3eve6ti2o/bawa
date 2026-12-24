package com.bawa.wallet.send

import com.bawa.wallet.en
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/**
 * G31 / W4-13: batch-send policy + execution semantics.
 * The runner tests use fakes for prepare/execute/confirm —
 * they pin the honest sequential contract: each leg is
 * prepared fresh (nonce order), the first failure stops
 * the batch, and un-attempted legs are NOT_SENT, never
 * silently dropped or marked sent.
 */
class BatchSendPolicyTest {

    private fun intent(nonce: Long) = TxIntent(
        chainId = 1, from = "0xfrom", to = "0xto",
        value = BigInteger.TEN, data = ByteArray(0),
        nonce = BigInteger.valueOf(nonce),
        gasLimit = BigInteger.valueOf(21_000),
        maxPriorityFeePerGas = BigInteger.ONE,
        maxFeePerGas = BigInteger.TWO, l1Fee = BigInteger.ZERO,
    )

    private fun okReceipt(hash: String) =
        ReceiptInfo(hash, statusOk = true, blockNumber = 1, confirmations = 1)

    // ---- totals / affordability ----

    @Test
    fun `totals sum amounts and fees`() {
        assertEquals(
            BigInteger("350"),
            BatchPolicy.totalRaw(listOf(BigInteger("100"), BigInteger("250"))),
        )
        assertEquals(
            BigInteger("12"),
            BatchPolicy.totalFeeRaw(listOf(BigInteger("5"), BigInteger("7"))),
        )
        assertEquals(BigInteger.ZERO, BatchPolicy.totalRaw(emptyList()))
    }

    @Test
    fun `cumulative affordability catches the leg that overflows`() {
        // Each leg's total debit (value + worst-case fee).
        val debits = listOf(BigInteger("70"), BigInteger("40"), BigInteger("15"))
        // 70 + 40 = 110 <= 115; adding leg 2 (15) = 125 > 115.
        assertEquals(2, BatchPolicy.firstUnaffordableLeg(debits, BigInteger("115")))
        assertEquals(-1, BatchPolicy.firstUnaffordableLeg(debits, BigInteger("125")))
        assertEquals(0, BatchPolicy.firstUnaffordableLeg(debits, BigInteger("50")))
        assertEquals(-1, BatchPolicy.firstUnaffordableLeg(emptyList(), BigInteger.ZERO))
    }

    @Test
    fun `duplicate recipients flag the later occurrences`() {
        assertEquals(
            setOf(2),
            BatchPolicy.duplicateLegs(listOf("0xAbC", "0xdef", "0xabc")),
        )
        assertTrue(BatchPolicy.duplicateLegs(listOf("0xAbC", "0xdef")).isEmpty())
        assertEquals(
            setOf(1, 2),
            BatchPolicy.duplicateLegs(listOf("0xAbC", "0xabc", "0xABC")),
        )
    }

    @Test
    fun `leg count bounds are enforced by the policy copy`() {
        assertTrue(BatchPolicy.countError(0) != null)
        assertTrue(BatchPolicy.countError(1) == null)
        assertTrue(BatchPolicy.countError(BatchPolicy.MAX_LEGS) == null)
        assertTrue(BatchPolicy.countError(BatchPolicy.MAX_LEGS + 1) != null)
    }

    // ---- UI2-5: the shared worst-case fee figure ----

    @Test
    fun `worst case fee is gas times max fee plus a known L1 fee`() {
        // intent(): gasLimit 21_000, maxFeePerGas 2, l1Fee ZERO.
        assertEquals(BigInteger("42000"), BatchPolicy.worstCaseFee(intent(0)))
        val withL1 = intent(0).copy(l1Fee = BigInteger("7"))
        assertEquals(BigInteger("42007"), BatchPolicy.worstCaseFee(withL1))
    }

    @Test
    fun `worst case fee gives an unknown L1 fee no figure contribution`() {
        // AUD-063: null means unknown, NOT zero — the figure
        // excludes it (l1FeeOrZero) and the intent keeps the
        // null for any surface that labels the exclusion.
        // This is the one definition both the review figure
        // (PreparedLeg.feeRaw) and a future drift comparison
        // read, so the two can never diverge.
        val unknown = intent(0).copy(l1Fee = null)
        assertEquals(BigInteger("42000"), BatchPolicy.worstCaseFee(unknown))
    }

    // ---- runner semantics ----

    @Test
    fun `runner sends every leg in order when all succeed`() = runBlocking {
        val preparedOrder = mutableListOf<Int>()
        val outcomes = BatchRunner.run(
            resolveLine = { it.en() },
            legCount = 3,
            prepare = { i -> preparedOrder += i; intent(i.toLong()) },
            execute = { "0xhash${it.nonce}" },
            awaitOutcome = { ConfirmationOutcome.Mined(okReceipt(it)) },
        )
        assertEquals(listOf(0, 1, 2), preparedOrder)
        assertEquals(3, outcomes.size)
        assertTrue(outcomes.all { it.status == BatchLegStatus.SENT })
        assertEquals("0xhash0", outcomes[0].txHash)
        assertEquals("0xhash2", outcomes[2].txHash)
    }

    @Test
    fun `runner stops at the first failure and never prepares later legs`() = runBlocking {
        val preparedOrder = mutableListOf<Int>()
        val outcomes = BatchRunner.run(
            resolveLine = { it.en() },
            legCount = 3,
            prepare = { i ->
                preparedOrder += i
                if (i == 1) throw IllegalStateException("nonce too low")
                intent(i.toLong())
            },
            execute = { "0xhash" },
            awaitOutcome = { ConfirmationOutcome.Mined(okReceipt(it)) },
        )
        assertEquals(listOf(0, 1), preparedOrder)
        assertEquals(BatchLegStatus.SENT, outcomes[0].status)
        assertEquals(BatchLegStatus.FAILED, outcomes[1].status)
        assertEquals("It may have been sent — check Activity before retrying.", outcomes[1].error)
        assertEquals(BatchLegStatus.NOT_SENT, outcomes[2].status)
    }

    @Test
    fun `a reverted leg fails the batch and stops it`() = runBlocking {
        val outcomes = BatchRunner.run(
            resolveLine = { it.en() },
            legCount = 2,
            prepare = { intent(it.toLong()) },
            execute = { "0xhash" },
            awaitOutcome = {
                ConfirmationOutcome.Mined(
                    ReceiptInfo(it, statusOk = false, blockNumber = 1, confirmations = 1),
                )
            },
        )
        assertEquals(BatchLegStatus.FAILED, outcomes[0].status)
        assertEquals(BatchLegStatus.NOT_SENT, outcomes[1].status)
    }

    // AUD-002 ADAPTATION: this test previously pinned the
    // timeout outcome as FAILED ("an unconfirmed leg is a
    // failure, not a send"). That mapping is exactly the defect
    // AUD-002 identifies — it contradicts the G4 finality
    // contract (a timeout is never proof) and invites a
    // double-paying re-send. The register governs; the test now
    // pins the corrected semantics.
    @Test
    fun `a timed-out leg is unconfirmed, not failed and not sent`() = runBlocking {
        val outcomes = BatchRunner.run(
            resolveLine = { it.en() },
            legCount = 2,
            prepare = { intent(it.toLong()) },
            execute = { "0xhash" },
            awaitOutcome = { ConfirmationOutcome.TimedOut },
        )
        assertEquals(BatchLegStatus.UNCONFIRMED, outcomes[0].status)
        assertEquals("0xhash", outcomes[0].txHash)
        assertTrue(outcomes[0].error!!.contains("may still go through"))
        assertTrue(outcomes[0].error!!.contains("before sending to this recipient again"))
        assertEquals(BatchLegStatus.NOT_SENT, outcomes[1].status)
    }

    // F21 (Wave 1C): the timeout arrives as the TYPED
    // ConfirmationOutcome.TimedOut — there is no message text
    // left to match, so a future rewording of any timeout
    // wording cannot reclassify the leg. This replaces the
    // pre-fix test that threw SendService's timeout MESSAGE
    // and relied on the runner's string-prefix match.
    @Test
    fun `a typed timeout outcome is unconfirmed`() = runBlocking {
        val outcomes = BatchRunner.run(
            resolveLine = { it.en() },
            legCount = 2,
            prepare = { intent(it.toLong()) },
            execute = { "0xhash" },
            awaitOutcome = { ConfirmationOutcome.TimedOut },
        )
        assertEquals(BatchLegStatus.UNCONFIRMED, outcomes[0].status)
        assertEquals(BatchLegStatus.NOT_SENT, outcomes[1].status)
    }

    // F2 ADAPTATION (Wave 1C): this test previously pinned a
    // non-timeout await error as FAILED ("receipt read
    // exploded"). That mapping is exactly the F2 defect — the
    // leg was already BROADCAST, so a failed read is not proof
    // of failure under TxFinality (FAILED requires proof;
    // uncertainty is UNCONFIRMED), and presenting it as failed
    // invites a double-paying re-send. The register governs;
    // the test now pins the corrected semantics: an await that
    // throws after broadcast ends the leg UNCONFIRMED with the
    // unconfirmed copy and its hash retained.
    @Test
    fun `an await error after broadcast is unconfirmed, never a proven failure`() = runBlocking {
        val outcomes = BatchRunner.run(
            resolveLine = { it.en() },
            legCount = 1,
            prepare = { intent(it.toLong()) },
            execute = { "0xhash" },
            awaitOutcome = { throw IllegalStateException("receipt read exploded") },
        )
        assertEquals(BatchLegStatus.UNCONFIRMED, outcomes[0].status)
        assertEquals("0xhash", outcomes[0].txHash)
        assertEquals(BatchRunner.UNCONFIRMED_ERROR, outcomes[0].error)
    }

    // ---- AUD-006: screening verdict presentation ----

    @Test
    fun `recipient screen permanent failure renders and gates`() {
        val recipient = ScreenResult(
            ScreenLevel.UNAVAILABLE, listOf("screen failed"), FailureKind.PERMANENT,
        )
        val items = BatchScreenPresentation.items(screen = null, recipientScreen = recipient)
        assertEquals(1, items.size)
        val warning = items[0] as BatchScreenItem.Warning
        assertTrue(warning.text.contains("Recipient check could not be completed"))
        assertTrue(warning.text.contains("UNSCREENED"))
        assertEquals(ScreenLevel.DANGER, warning.level)
        assertTrue(BatchScreenPresentation.needsRecipientScreenAck(recipient))
    }

    @Test
    fun `warning-rung verdicts render as callouts with the send label shape`() {
        val token = ScreenResult(ScreenLevel.CAUTION, listOf("mintable supply"), null)
        val items = BatchScreenPresentation.items(screen = token, recipientScreen = null)
        assertEquals(1, items.size)
        val warning = items[0] as BatchScreenItem.Warning
        assertEquals("Token safety (GoPlus): CAUTION — mintable supply", warning.text)
        assertEquals(ScreenLevel.CAUTION, warning.level)

        val danger = ScreenResult(ScreenLevel.DANGER, listOf("honeypot"), null)
        val dangerItems = BatchScreenPresentation.items(screen = null, recipientScreen = danger)
        assertEquals(
            "Recipient check (GoPlus): DANGER — honeypot",
            (dangerItems[0] as BatchScreenItem.Warning).text,
        )
    }

    @Test
    fun `transient failures render as notes, clean passes as nothing`() {
        val transient = ScreenResult(
            ScreenLevel.UNAVAILABLE, listOf("screen failed"), FailureKind.TRANSIENT,
        )
        val items = BatchScreenPresentation.items(screen = transient, recipientScreen = transient)
        assertEquals(2, items.size)
        assertTrue(items.all { it is BatchScreenItem.Note })
        assertTrue(
            (items[0] as BatchScreenItem.Note).text.contains("this token was not screened"),
        )
        assertTrue(
            (items[1] as BatchScreenItem.Note).text.contains("this address was not screened"),
        )

        val clean = ScreenResult(ScreenLevel.SAFE, emptyList(), null)
        assertTrue(BatchScreenPresentation.items(clean, clean).isEmpty())
        assertTrue(BatchScreenPresentation.items(null, null).isEmpty())
        assertFalse(BatchScreenPresentation.needsRecipientScreenAck(clean))
        assertFalse(BatchScreenPresentation.needsRecipientScreenAck(null))
    }

    @Test
    fun `token screen permanent failure keeps its unscreened callout`() {
        val token = ScreenResult(
            ScreenLevel.UNAVAILABLE, listOf("screen HTTP 500"), FailureKind.PERMANENT,
        )
        val items = BatchScreenPresentation.items(screen = token, recipientScreen = null)
        assertEquals(1, items.size)
        val warning = items[0] as BatchScreenItem.Warning
        assertTrue(warning.text.contains("this token is UNSCREENED"))
        assertEquals(ScreenLevel.DANGER, warning.level)
    }

    @Test
    fun `status callbacks follow the queue`() = runBlocking {
        val seen = mutableListOf<Pair<Int, BatchLegStatus>>()
        BatchRunner.run(
            resolveLine = { it.en() },
            legCount = 2,
            prepare = { intent(it.toLong()) },
            execute = { "0xhash" },
            awaitOutcome = { ConfirmationOutcome.Mined(okReceipt(it)) },
            onStatus = { i, s -> seen += i to s },
        )
        assertEquals(
            listOf(
                0 to BatchLegStatus.SENDING, 0 to BatchLegStatus.CONFIRMING,
                1 to BatchLegStatus.SENDING, 1 to BatchLegStatus.CONFIRMING,
            ),
            seen,
        )
    }
}
