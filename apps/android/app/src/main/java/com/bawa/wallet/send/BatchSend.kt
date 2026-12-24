package com.bawa.wallet.send

import com.bawa.wallet.LocalizedLine
import java.math.BigInteger
import kotlinx.coroutines.CancellationException

/**
 * G31 / W4-13 — batch send: the same asset to several
 * recipients, as a queue of ordinary single sends.
 *
 * The honesty contract (wave-4 §W4-13): this is NOT one
 * combined transaction and never pretends to be. Each leg is
 * prepared by the exact per-recipient pipeline a single send
 * uses (ENS resolution → poisoning classification → Defense
 * screening → [SendService.prepare] → recipient probe), then
 * signed, broadcast and awaited before the next leg is
 * prepared — the nonce only advances once the previous leg is
 * mined (eth_getTransactionCount reads "latest"), so preparing
 * every leg up front would hand them all the same nonce.
 * Execution stops at the first failure; legs after it are
 * never attempted and are reported as not sent.
 *
 * This file is the pure core: leg bookkeeping, totals, the
 * cumulative sufficiency rule and the sequential runner. The
 * runner takes its per-leg operations as lambdas so the
 * sequencing (stop-on-failure, never prepare a later leg after
 * a failure) is unit-tested with fakes.
 */
object BatchPolicy {
    /** A batch is a review aid, not a bulk-mail tool: the cap
     *  keeps every leg individually reviewable on one screen. */
    const val MAX_LEGS = 25

    fun countError(count: Int): String? = when {
        count <= 0 -> "Add at least one recipient."
        count > MAX_LEGS -> "A batch is limited to $MAX_LEGS recipients."
        else -> null
    }

    /** Sum of leg amounts in base units. */
    fun totalRaw(amounts: List<BigInteger>): BigInteger =
        amounts.fold(BigInteger.ZERO) { acc, v -> acc + v }

    /** Sum of worst-case fees (gas limit × max fee + L1 fee,
     *  the review's own fee figure) across prepared legs. */
    fun totalFeeRaw(fees: List<BigInteger>): BigInteger =
        fees.fold(BigInteger.ZERO) { acc, v -> acc + v }

    /**
     * One intent's worst-case fee — the figure the review
     * shows for a leg: gas limit × max fee per gas + the L1
     * data fee. An unknown L1 fee (UI2-3: the intent carries
     * null) contributes nothing to the FIGURE via
     * [TxIntent.l1FeeOrZero], without claiming the fee IS
     * zero. This is the single definition of the figure:
     * the review reads it (PreparedLeg.feeRaw), and the
     * AUD-094 abort-on-drift variant — comparing a leg's
     * freshly re-prepared fee against its reviewed figure —
     * would read both sides through this same function.
     */
    fun worstCaseFee(intent: TxIntent): BigInteger =
        intent.gasLimit * intent.maxFeePerGas + intent.l1FeeOrZero

    /**
     * The cumulative sufficiency rule [SendService.prepare]
     * cannot express: it judges one leg against the balance,
     * but a batch spends the SAME balance across legs. Given
     * each leg's total debit (value + worst-case fee, in the
     * balance's own units) in order, returns the index of the
     * first leg whose cumulative debit exceeds [balance], or
     * -1 when the whole queue is affordable.
     */
    fun firstUnaffordableLeg(debitsInOrder: List<BigInteger>, balance: BigInteger): Int {
        var spent = BigInteger.ZERO
        debitsInOrder.forEachIndexed { index, debit ->
            spent += debit
            if (spent > balance) return index
        }
        return -1
    }

    /**
     * Indices of legs whose recipient repeats an earlier leg's
     * recipient (case-insensitive). A repeat is flagged in the
     * review — sending twice to the same address is sometimes
     * intended (payroll splits), so it is surfaced, never
     * silently merged or blocked.
     */
    fun duplicateLegs(recipients: List<String>): Set<Int> {
        val seen = mutableSetOf<String>()
        val duplicates = mutableSetOf<Int>()
        recipients.forEachIndexed { index, recipient ->
            if (!seen.add(recipient.lowercase())) duplicates += index
        }
        return duplicates
    }
}

/** Where one leg stands, from first preparation to final outcome. */
enum class BatchLegStatus {
    /** In the editor / not yet prepared. */
    PENDING,

    /** Preparation (the full per-recipient pipeline) in flight. */
    PREPARING,

    /** Prepared and gated: cleared to be executed. */
    READY,

    /** Preparation failed: the leg is visibly blocked with its
     *  reason; the batch cannot start until it is fixed or
     *  removed — it is never silently dropped. */
    BLOCKED,

    /** A both-ends poisoning match awaits its acknowledgement;
     *  the rest of this leg's preparation has not run yet (the
     *  single-send order: the warning precedes screening). */
    AWAITING_POISON_ACK,

    /** Fresh prepare + signing + broadcast in flight. */
    SENDING,

    /** Broadcast; waiting for the receipt (the nonce gate for
     *  the next leg). */
    CONFIRMING,

    /** Mined with a successful receipt. */
    SENT,

    /**
     * Broadcast, but no receipt arrived before the wait gave
     * up (AUD-002). This is NOT a failure: the G4 finality
     * contract is explicit that a timeout is never proof — the
     * transaction may still mine, so the leg stays unresolved
     * and must never be re-sent on the strength of this state.
     * The queue stops here exactly as it does on a failure
     * (the nonce state is unknown), but the leg is reported
     * UNCONFIRMED, not FAILED.
     */
    UNCONFIRMED,

    /** Attempted and proven failed (prepare or broadcast
     *  error, or a receipt proving on-chain failure). */
    FAILED,

    /** Never attempted because an earlier leg failed. */
    NOT_SENT,
}

/**
 * AUD-006: one screening presentation item for a batch leg —
 * the batch review's rendering of a [ScreenResult], mirroring
 * the single-send review's ladder presentation (Send.kt):
 * a warning-rung verdict is a callout, a transient failure is
 * a muted note, a permanently failed check is a DANGER callout
 * (its acknowledgement gate is separate — see
 * [BatchScreenPresentation]).
 */
sealed interface BatchScreenItem {
    data class Warning(val text: String, val level: ScreenLevel) : BatchScreenItem
    data class Note(val text: String) : BatchScreenItem
}

/**
 * AUD-006: what the batch review renders for one leg's two
 * screening verdicts. Before the fix, batch prepare computed
 * both the token screen and the native-recipient screen, but
 * only the token screen's PERMANENT failure ever surfaced
 * (as its ack gate); the recipient screen was never rendered
 * anywhere, and WARNING-level token verdicts were invisible —
 * a batch signed with less warning surface than the equivalent
 * single sends.
 *
 * The mapping mirrors Send's review exactly:
 *  - token screen PERMANENT failure → the UNSCREENED callout
 *    (Send's own words); its ack gate is the pre-existing
 *    needsScreenAck, unchanged.
 *  - recipient screen PERMANENT failure → the UNSCREENED
 *    callout in Send's recipient wording, PLUS an ack gate
 *    ([needsRecipientScreenAck]) — the register's sketch:
 *    acksComplete requires the ack, as it already does for
 *    the token screen's permanent failure.
 *  - either screen TRANSIENT failure → Send's "unavailable
 *    (connection problem)" note for that screen.
 *  - either screen at the WARNING rung → Send's label callout
 *    ("Token safety (GoPlus): LEVEL — flags" / "Recipient
 *    check (GoPlus): …") at the verdict's own level.
 *  - a clean pass renders nothing (absence, as in Send —
 *    a clean pass is never dressed up as a safety claim).
 */
object BatchScreenPresentation {

    fun items(screen: ScreenResult?, recipientScreen: ScreenResult?): List<BatchScreenItem> {
        val out = mutableListOf<BatchScreenItem>()
        screen?.let { scr ->
            when {
                scr.failure == FailureKind.PERMANENT -> out += BatchScreenItem.Warning(
                    "The token safety check could not be completed, so this token is UNSCREENED. " +
                        "A check that does not finish is treated as a failed check, not a passed one.",
                    ScreenLevel.DANGER,
                )
                scr.failure == FailureKind.TRANSIENT -> out += BatchScreenItem.Note(
                    "Token safety check unavailable (connection problem) — this token was not screened.",
                )
                RiskLadder.forScreen(scr) == RiskLevel.WARNING -> out += BatchScreenItem.Warning(
                    label("Token safety (GoPlus)", scr), scr.level,
                )
                else -> Unit
            }
        }
        recipientScreen?.let { scr ->
            when {
                scr.failure == FailureKind.PERMANENT -> out += BatchScreenItem.Warning(
                    "Recipient check could not be completed, so this address is UNSCREENED. " +
                        "A check that does not finish is treated as a failed check, not a passed one.",
                    ScreenLevel.DANGER,
                )
                scr.failure == FailureKind.TRANSIENT -> out += BatchScreenItem.Note(
                    "Recipient check unavailable (connection problem) — this address was not screened.",
                )
                RiskLadder.forScreen(scr) == RiskLevel.WARNING -> out += BatchScreenItem.Warning(
                    label("Recipient check (GoPlus)", scr), scr.level,
                )
                else -> Unit
            }
        }
        return out
    }

    /** The batch ack gate for a permanently failed RECIPIENT
     *  screen (the token screen's equivalent gate pre-dates
     *  this fix and lives in the review's needsScreenAck). */
    fun needsRecipientScreenAck(recipientScreen: ScreenResult?): Boolean =
        recipientScreen?.failure == FailureKind.PERMANENT

    /** Send's verdict label shape, verbatim. */
    private fun label(prefix: String, scr: ScreenResult): String =
        "$prefix: ${scr.level}" +
            if (scr.flags.isEmpty()) "" else " — " + scr.flags.joinToString(", ")
}

/**
 * Per-leg ENS containment (ui-screens-AK F-01, High).
 *
 * [EnsResolver.resolve] performs live RPC with no containment
 * of its own, and in the batch screen it ran BEFORE the leg
 * pipeline's only try/catch (in completeBatchLeg) — so one
 * unreachable ENS name threw out of prepareAll and crashed
 * the whole batch flow on a value-movement path, instead of
 * blocking that one leg.
 *
 * This seam contains the failure AT the leg, in the
 * pipeline's existing error semantics (AUD-009 family): the
 * leg is BLOCKED with the classified plain-language line
 * [SendErrorPresentation.prepareLine] already gives every
 * other preparation failure — no new wording, no new error
 * kind. A name with no address record keeps its existing
 * blocked wording verbatim. Cancellation is not a leg
 * failure and is never contained (qr-send F1 seam).
 *
 * Extracted here, with the resolver injectable, so the
 * containment is JVM-testable without Compose or live RPC.
 */
object BatchEnsResolution {

    sealed interface Outcome {
        data class Resolved(val address: String) : Outcome
        data class Blocked(val reason: String) : Outcome
    }

    suspend fun resolve(
        name: String,
        nativeSymbol: String,
        // SA-01 batch 13: the classified line is a resource;
        // the caller renders it in the current locale.
        resolveLine: (LocalizedLine) -> String,
        resolver: suspend (String) -> String? = { EnsResolver.resolve(it) },
    ): Outcome {
        val address = try {
            resolver(name)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return Outcome.Blocked(
                resolveLine(
                    SendErrorPresentation.prepareLine(e.message, nativeSymbol),
                ),
            )
        }
        return if (address == null) {
            Outcome.Blocked("ENS name has no address record.")
        } else {
            Outcome.Resolved(address)
        }
    }
}

/** The outcome of one executed leg. */
data class BatchLegOutcome(
    val index: Int,
    val status: BatchLegStatus,
    val txHash: String? = null,
    val error: String? = null,
)

/**
 * The sequential batch runner. For each leg, in order:
 * fresh-prepare (a new nonce/fees read), execute, await the
 * receipt; a receipt whose status is not successful, or any
 * thrown failure, ends the run — every later leg is reported
 * [BatchLegStatus.NOT_SENT] and its operations are never
 * invoked. Status changes are reported through [onStatus] as
 * they happen so the UI can show the queue moving.
 *
 * AUD-002: a confirmation TIMEOUT is not a failure. The G4
 * finality contract (TxFinality) is explicit — a timeout is
 * CHECKING_SUBMISSION, never proof — so a leg whose receipt
 * never arrived ends the run as [BatchLegStatus.UNCONFIRMED]:
 * unresolved, quite possibly still to mine, and never to be
 * re-sent on the strength of this state. FAILED is reserved
 * for proven failures.
 *
 * qr-send F21/F2: the wait's outcome arrives TYPED, as a
 * [ConfirmationOutcome] from SendService.awaitConfirmation —
 * the UNCONFIRMED-vs-FAILED distinction no longer rests on
 * prefix-matching the await's timeout message text (the
 * pre-fix TIMEOUT_PREFIX seam, removed). And anything the
 * wait itself throws AFTER broadcast is inconclusive by
 * construction — the leg was broadcast, so no proof of
 * failure exists — and also lands UNCONFIRMED, never FAILED.
 * SendService's own wait tolerates transient read errors
 * inside its window, so a throw here is the wait giving up,
 * not evidence about the transaction.
 */
object BatchRunner {

    /** The copy an UNCONFIRMED leg carries: what happened,
     *  and the one thing the user must do before re-sending. */
    const val UNCONFIRMED_ERROR: String =
        "Timed out waiting for confirmation — this transaction may still " +
            "go through. Check it in Activity before sending to this recipient again."

    suspend fun run(
        legCount: Int,
        prepare: suspend (Int) -> TxIntent,
        execute: suspend (TxIntent) -> String,
        awaitOutcome: suspend (String) -> ConfirmationOutcome,
        onStatus: (Int, BatchLegStatus) -> Unit = { _, _ -> },
        // SA-01 batch 13: renders the classified broadcast
        // line in the caller's locale (see BatchEnsResolution).
        resolveLine: (LocalizedLine) -> String,
    ): List<BatchLegOutcome> {
        val outcomes = mutableListOf<BatchLegOutcome>()
        var stopped = false
        for (index in 0 until legCount) {
            if (stopped) {
                outcomes += BatchLegOutcome(index, BatchLegStatus.NOT_SENT)
                continue
            }
            try {
                onStatus(index, BatchLegStatus.SENDING)
                val intent = prepare(index)
                val hash = execute(intent)
                onStatus(index, BatchLegStatus.CONFIRMING)
                val outcome = try {
                    awaitOutcome(hash)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // After broadcast, an inconclusive wait is
                    // uncertainty (TxFinality: FAILED requires
                    // proof) — never a proven failure.
                    ConfirmationOutcome.TimedOut
                }
                when (outcome) {
                    ConfirmationOutcome.TimedOut -> {
                        outcomes += BatchLegOutcome(
                            index, BatchLegStatus.UNCONFIRMED, txHash = hash,
                            error = UNCONFIRMED_ERROR,
                        )
                        stopped = true
                    }
                    is ConfirmationOutcome.Mined -> {
                        val receipt = outcome.receipt
                        if (!receipt.statusOk) {
                            outcomes += BatchLegOutcome(
                                index, BatchLegStatus.FAILED, txHash = hash,
                                error = "The transaction was mined but failed on-chain.",
                            )
                            stopped = true
                        } else {
                            outcomes += BatchLegOutcome(index, BatchLegStatus.SENT, txHash = hash)
                        }
                    }
                }
            } catch (e: CancellationException) {
                // F1 seam: cancellation is not a leg failure —
                // it aborts the run, it is not recorded FAILED.
                throw e
            } catch (e: Exception) {
                outcomes += BatchLegOutcome(
                    index, BatchLegStatus.FAILED,
                    error = resolveLine(
                        SendErrorPresentation.broadcastLine(e.message, "ETH"),
                    ),
                )
                stopped = true
            }
        }
        return outcomes
    }
}
