package com.bawa.wallet.send

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Hex
import com.bawa.wallet.chains.RpcClient
import com.bawa.wallet.qr.AddressValidation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigInteger

/** Thrown when a send is blocked before signing — the user sees the reason. */
class SendBlockedException(reason: String) : Exception(reason)

data class ReceiptInfo(
    val txHash: String,
    val statusOk: Boolean,
    val blockNumber: Long,
    val confirmations: Long,
)

/**
 * The send pipeline, in strict order (SPEC.md):
 *   prepare: validate -> screen hook -> simulate (estimateGas + eth_call)
 *            -> balance/fee sufficiency -> fees -> nonce -> TxIntent
 *   execute: sign -> POST-SIGN VERIFY (DA-012) -> broadcast -> hash check
 *   awaitConfirmation: poll receipt until mined, count confirmations.
 * Nothing is signed until prepare() succeeds; nothing is broadcast until
 * PostSignVerifier passes.
 */
class SendService(
    private val rpcFor: (Chain) -> RpcClient = { RpcClient(it) },
) {
    suspend fun prepare(
        chain: Chain,
        from: String,
        to: String,
        value: BigInteger,
        data: ByteArray = ByteArray(0),
        tier: FeeTier = FeeTier.NORMAL,
        gasLimitOverride: BigInteger? = null,
    ): TxIntent {
        if (!AddressValidation.isValidEvmAddress(to)) {
            throw SendBlockedException("Recipient address is invalid or has a corrupted checksum.")
        }
        // RETEST10H: a plain transfer to the zero address is
        // a burn — format-valid, so it sailed through every
        // gate and simulation (estimateGas succeeds) and
        // only the user's eye could catch it.
        // F-01: the token shape burned the same way — the
        // prepare target is the CONTRACT, so a zero RECIPIENT
        // inside transfer calldata was never checked (typed
        // or ENS-resolved alike; only scanned QRs refused
        // it). Tokens that allow transfer-to-zero burn
        // silently. Block every zero shape before any RPC:
        // the target itself (no code lives there — value and
        // calldata alike are lost), and the recipient word
        // of transfer / transferFrom / safeTransferFrom
        // calldata. Approvals are untouched: approve(zero, 0)
        // is a legitimate revoke.
        if (AddressValidation.isZeroAddress(to) ||
            calldataRecipientIsZero(data)
        ) {
            throw SendBlockedException(
                "The zero address can't receive funds — " +
                    "anything sent there is lost. Check the address.",
            )
        }
        if (!AddressValidation.isValidEvmAddress(from)) {
            throw SendBlockedException("Sender address is invalid.")
        }
        // DEEP-FIX (DL-177): a negative value used to flow into
        // estimateGas and the RLP encoder and was stopped only
        // by downstream accidents. Refuse it here, up front.
        if (value.signum() < 0) {
            throw SendBlockedException("Send amount cannot be negative.")
        }
        val rpc = rpcFor(chain)

        val feeQuote = FeeOracle.quote(rpc, tier)

        // Simulation gate: estimateGas executes the call against current state;
        // a reverting or unaffordable transaction fails here, before signing.
        // AUD-029: estimateGas ALWAYS runs — a caller-supplied
        // override (the swap path's LI.FI figure) no longer skips
        // it. The override is a floor composed by GasLimitPolicy,
        // never a replacement: a stale/under-estimated supplier
        // limit can no longer pass simulation and strand the swap
        // out-of-gas on-chain.
        val estimate = try {
            rpc.estimateGas(from, to, value, Hex.bytesToHex(data))
        } catch (e: CancellationException) {
            throw e // DEEP-FIX (DL-036): cancellation is not a failure — rethrow it.
        } catch (e: Exception) {
            throw SendBlockedException("Simulation failed (transaction would revert): ${e.message}")
        }
        // AUD-062: a contract call (non-empty calldata) gets
        // the buffered estimate as its base — state can drift
        // between simulation and execution; a plain transfer's
        // estimate stays exact.
        val gasLimit = GasLimitPolicy.effectiveLimit(
            estimate, gasLimitOverride, contractCall = data.isNotEmpty(),
        )
        // Extra simulation for contract interactions (token
        // sends, swaps). BUGFIX B4b (CORE-034/124):
        // eth_simulateV1 where the endpoint supports it; an
        // unsupported/unreadable answer falls back to the
        // shipped eth_call gate — same block on revert either
        // way, never a pass on an unreadable simulation.
        if (data.isNotEmpty()) {
            val dataHex = Hex.bytesToHex(data)
            val simulated = try {
                EthSimulate.parse(rpc.simulateV1(from, to, value, dataHex))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (EthSimulate.isUnsupportedError(e.message)) {
                    EthSimulate.Outcome.Unsupported
                } else {
                    // A non-unsupported simulate failure proves
                    // nothing either way; eth_call decides.
                    EthSimulate.Outcome.Unsupported
                }
            }
            when (simulated) {
                EthSimulate.Outcome.Ok -> Unit
                is EthSimulate.Outcome.Reverted -> throw SendBlockedException(
                    "Simulation failed (contract call reverts)" +
                        (simulated.reason?.let { ": $it" } ?: ""),
                )
                EthSimulate.Outcome.Unsupported -> {
                    try {
                        rpc.ethCall(to, dataHex, from = from, value = value)
                    } catch (e: CancellationException) {
                        throw e // DEEP-FIX (DL-036): cancellation is not a failure — rethrow it.
                    } catch (e: Exception) {
                        throw SendBlockedException(
                            "Simulation failed (contract call reverts): ${e.message}",
                        )
                    }
                }
            }
        }

        val balance = rpc.getBalance(from)
        val worstCaseFee = gasLimit * feeQuote.maxFeePerGas
        if (balance < value + worstCaseFee) {
            throw SendBlockedException(
                "Insufficient balance: need value $value + up to $worstCaseFee wei fees, have $balance wei.",
            )
        }

        val nonce = rpc.getTransactionCount(from)
        val baseIntent = TxIntent(
            chainId = chain.chainId,
            from = from,
            to = to,
            value = value,
            data = data,
            nonce = nonce,
            gasLimit = gasLimit,
            maxPriorityFeePerGas = feeQuote.maxPriorityFeePerGas,
            maxFeePerGas = feeQuote.maxFeePerGas,
        )
        // B17: on OP-stack chains the L1 data fee is a real second fee;
        // it joins the sufficiency check and rides on the intent so the
        // review can show the true total fee. AUD-063: the estimate is
        // nullable — a KNOWN fee joins the check; an UNKNOWN fee (null)
        // cannot be checked against, so the send proceeds on the gas
        // check and the intent carries the null to the review, which
        // labels the fee total as excluding it. An unknown fee is
        // never silently treated as zero anywhere on this path.
        val l1Fee = L1Fee.estimate(rpc, chain, baseIntent)
        if (l1Fee != null && l1Fee.signum() > 0 && balance < value + worstCaseFee + l1Fee) {
            throw SendBlockedException(
                "Insufficient balance: need value $value + up to $worstCaseFee wei fees + $l1Fee wei L1 fee, have $balance wei.",
            )
        }
        return baseIntent.copy(l1Fee = l1Fee)
    }

    /**
     * F-01: true when [data] is transfer-shaped calldata
     * whose recipient word is the zero address —
     * transfer(address,uint256) (recipient is word 1) or
     * transferFrom / safeTransferFrom (recipient is word 2,
     * ERC-20/721/1155 share the offset). Only the low 20
     * bytes are read: a non-canonical word with junk in the
     * high bytes and zero below still names no recipient.
     * Short or other calldata is not this gate's business —
     * simulation decides it.
     */
    private fun calldataRecipientIsZero(data: ByteArray): Boolean {
        if (data.size < 36) return false
        val selector = (0 until 4).joinToString("") {
            "%02x".format(data[it].toInt() and 0xff)
        }
        val recipientStart = when (selector) {
            // transfer(address,uint256)
            "a9059cbb" -> 16
            // transferFrom(address,address,uint256),
            // safeTransferFrom(address,address,uint256),
            // safeTransferFrom(address,address,uint256,uint256)
            "23b872dd", "42842e0e", "f242432a" -> 48
            else -> return false
        }
        if (data.size < recipientStart + 20) return false
        return (recipientStart until recipientStart + 20)
            .all { data[it].toInt() == 0 }
    }

    /**
     * Gas-aware maximum for a native send (B14, Rainbow pattern):
     * balance minus the worst-case fee at the selected tier, using the
     * plain-transfer gas limit of 21,000. Floored at zero. AUD-063: on
     * OP-stack chains an unpriceable L1 data fee throws instead —
     * no maximum is stated against an unknown fee.
     */
    suspend fun maxSendableNative(chain: Chain, from: String, tier: FeeTier): BigInteger {
        val rpc = rpcFor(chain)
        val feeQuote = FeeOracle.quote(rpc, tier)
        val balance = rpc.getBalance(from)
        val gasOnly = maxSendable(balance, BigInteger.valueOf(21_000), feeQuote.maxFeePerGas)
        if (!L1Fee.appliesTo(chain)) return gasOnly
        // B17: subtract the L1 data fee too, estimated over a canonical
        // plain-transfer envelope (recipient = sender; the oracle prices
        // bytes, and a transfer's envelope size is recipient-independent
        // to within a byte or two of RLP address encoding).
        val template = TxIntent(
            chainId = chain.chainId, from = from, to = from, value = BigInteger.ZERO,
            nonce = BigInteger.ZERO, gasLimit = BigInteger.valueOf(21_000),
            maxPriorityFeePerGas = feeQuote.maxPriorityFeePerGas,
            maxFeePerGas = feeQuote.maxFeePerGas,
        )
        val l1Fee = L1Fee.estimate(rpc, chain, template)
        // AUD-063: an unknown L1 fee refuses the maximum
        // outright. The alternatives are worse: sizing against
        // a fabricated zero overstates the spendable figure
        // (the pre-fix defect), and any invented reserve would
        // be a fabricated number. The send form surfaces this
        // as its MAX error; the user can still enter an amount
        // manually and send (prepare labels the exclusion on
        // the review instead of blocking).
        return maxSendableAfterL1(gasOnly, l1Fee)
            ?: throw SendBlockedException(
                "The maximum can't be calculated right now: the L1 data fee on ${chain.name} couldn't be priced. Enter an amount instead.",
            )
    }

    /**
     * W2C1: builds a same-nonce replacement for a pending
     * transaction, from the original's own record
     * (eth_getTransactionByHash) — never from remembered state.
     * Deliberately NOT prepare(): prepare reads its nonce from
     * "latest" and re-simulates against a state where the
     * original is still pending. The replacement passes through
     * [execute] unchanged once reviewed.
     */
    suspend fun prepareReplacement(
        chain: Chain,
        hash: String,
        kind: ReplacementKind,
        from: String,
    ): ReplacementPrep {
        val rpc = rpcFor(chain)
        // DL-036: runCatching would swallow cancellation and
        // fabricate a NotFound — read through the guard below.
        val obj = try {
            rpc.getTransactionByHash(hash)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        val record = ReplacementPolicy.parseRecord(hash, obj)
            ?: return ReplacementPrep.NotFound
        // The mined nonce count is part of eligibility; a read
        // that fails proves nothing, so it fails closed.
        val mined = try {
            rpc.getTransactionCount(from)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return ReplacementPrep.NotEligible
        when (ReplacementPolicy.eligibility(record, from, mined)) {
            ReplacementEligibility.ELIGIBLE -> Unit
            ReplacementEligibility.NOT_FOUND -> return ReplacementPrep.NotFound
            ReplacementEligibility.NONCE_CONSUMED -> return ReplacementPrep.NonceConsumed
            ReplacementEligibility.NOT_ELIGIBLE -> return ReplacementPrep.NotEligible
        }
        val fastQuote = FeeOracle.quote(rpc, FeeTier.FAST)
        val (maxFee, maxPriority) = ReplacementPolicy.targetFees(record, fastQuote)
        val baseIntent = ReplacementPolicy.buildIntent(chain.chainId, record, kind, maxFee, maxPriority)
        // The L1 data fee is estimated on the replacement intent
        // exactly as prepare does (OP-stack chains), and joins
        // the sufficiency check and the review's fee total.
        val l1Fee = L1Fee.estimate(rpc, chain, baseIntent)
        val intent = baseIntent.copy(l1Fee = l1Fee)
        // AUD-015: the original's own L1 fee, priced the same
        // way, so the review compares like with like.
        val originalL1Fee = L1Fee.estimate(
            rpc, chain, ReplacementPolicy.originalIntent(chain.chainId, record),
        )
        val balance = rpc.getBalance(from)
        return ReplacementPrep.Ready(
            original = record,
            intent = intent,
            sufficiencyError = ReplacementPolicy.sufficiencyError(kind, balance, intent, l1Fee),
            originalL1Fee = originalL1Fee,
        )
    }

    /**
     * Signs, verifies (DA-012), broadcasts. Returns the
     * transaction hash. RECHECK F3 (CORE-021): a signer that
     * holds key material ([AutoCloseable]) is wiped on every
     * path out — signers are single-use by construction
     * (currentSigner() per execution).
     */
    suspend fun execute(chain: Chain, intent: TxIntent, signer: Signer): String {
        try {
            val signature = signer.signHash(TxBuilder.signingHash(intent))
            val signed = TxBuilder.signedBytes(intent, signature)
            return broadcastVerified(chain, intent, signed)
        } finally {
            (signer as? AutoCloseable)?.close()
        }
    }

    private suspend fun broadcastVerified(chain: Chain, intent: TxIntent, signed: ByteArray): String {
        // DA-012 fix: verification is wired in, not optional.
        PostSignVerifier.verify(intent, signed)
        val rpc = rpcFor(chain)
        val broadcastHash = rpc.sendRawTransaction(Hex.bytesToHex(signed))
        val expectedHash = Hex.bytesToHex(TxBuilder.txHash(signed))
        if (!broadcastHash.equals(expectedHash, ignoreCase = true)) {
            throw IllegalStateException("node returned hash $broadcastHash, expected $expectedHash")
        }
        return broadcastHash
    }

    /**
     * One-shot receipt read (G4): the mined receipt as a
     * [ReceiptInfo], or null while the transaction is unmined.
     * The result screen polls this; [awaitConfirmation] loops
     * on it.
     */
    suspend fun readReceipt(chain: Chain, txHash: String): ReceiptInfo? {
        val rpc = rpcFor(chain)
        val receipt = rpc.getTransactionReceipt(txHash) ?: return null
        val status = receipt["status"]?.jsonPrimitive?.content
        val block = Hex.parseLong(receipt["blockNumber"]?.jsonPrimitive?.content ?: "0x0")
        val now = rpc.blockNumber()
        return ReceiptInfo(
            txHash = txHash,
            statusOk = status == "0x1",
            blockNumber = block,
            confirmations = maxOf(0, now - block + 1),
        )
    }

    /**
     * The typed confirmation wait (qr-send F2/F21): polls via
     * [ConfirmationWaiter] and reports the outcome as a
     * [ConfirmationOutcome] instead of signalling the window's
     * end with an exception whose MESSAGE callers had to
     * prefix-match. A transient receipt-read error is
     * tolerated inside the wait — it proves nothing about a
     * transaction that was already broadcast — and an
     * inconclusive window ends [ConfirmationOutcome.TimedOut],
     * which TxFinality's contract maps to UNCONFIRMED, never
     * FAILED (FAILED requires proof: a reverted receipt).
     */
    suspend fun awaitConfirmationOutcome(
        chain: Chain,
        txHash: String,
        timeoutMillis: Long = 120_000,
        pollMillis: Long = 2_000,
    ): ConfirmationOutcome = ConfirmationWaiter.awaitOutcome(
        readReceipt = { readReceipt(chain, txHash) },
        timeoutMillis = timeoutMillis,
        pollMillis = pollMillis,
    )

    /**
     * Polls for the receipt; returns once mined (status may
     * still be failed). Kept for the callers that only proceed
     * on a mined receipt (the swap path, the live tests): the
     * window's end still throws, with the exact wording it has
     * always carried — but that message is now presentation
     * for those callers only, never a classification signal
     * (the batch path consumes [awaitConfirmationOutcome]).
     */
    suspend fun awaitConfirmation(
        chain: Chain,
        txHash: String,
        timeoutMillis: Long = 120_000,
        pollMillis: Long = 2_000,
    ): ReceiptInfo = when (
        val outcome = awaitConfirmationOutcome(chain, txHash, timeoutMillis, pollMillis)
    ) {
        is ConfirmationOutcome.Mined -> outcome.receipt
        ConfirmationOutcome.TimedOut ->
            throw SendBlockedException("Timed out waiting for confirmation of $txHash")
    }

    companion object {
        /** Pure MAX math (unit-tested): balance − gasLimit × maxFeePerGas, floored at 0. */
        fun maxSendable(balance: BigInteger, gasLimit: BigInteger, maxFeePerGas: BigInteger): BigInteger {
            val spendable = balance - gasLimit * maxFeePerGas
            return if (spendable.signum() < 0) BigInteger.ZERO else spendable
        }

        /**
         * AUD-063: the gas-only maximum after the L1 data fee.
         * A KNOWN fee subtracts (floored at zero, like
         * [maxSendable]); a known zero leaves the maximum
         * untouched; an UNKNOWN fee (null) yields null — no
         * maximum can be stated truthfully, and the caller
         * refuses rather than sizing against a fabricated zero.
         */
        fun maxSendableAfterL1(gasOnlyMax: BigInteger, l1Fee: BigInteger?): BigInteger? {
            if (l1Fee == null) return null
            if (l1Fee.signum() == 0) return gasOnlyMax
            val after = gasOnlyMax - l1Fee
            return if (after.signum() < 0) BigInteger.ZERO else after
        }
    }
}

/**
 * The typed outcome of a confirmation wait (qr-send F21).
 * [Mined] carries the receipt — its status is the only proof
 * that can classify a broadcast leg FAILED (status not ok) or
 * SENT (status ok). [TimedOut] means the wait window ended
 * with no proof either way: per TxFinality, that is
 * uncertainty (UNCONFIRMED), never failure.
 */
sealed interface ConfirmationOutcome {
    data class Mined(val receipt: ReceiptInfo) : ConfirmationOutcome
    data object TimedOut : ConfirmationOutcome
}

/**
 * The confirmation polling loop, extracted so its tolerance
 * semantics are JVM-testable with a fake read (qr-send F2):
 * a read that THROWS is a transient transport failure, not
 * evidence — the wait keeps polling inside its window
 * instead of aborting on the first hiccup. Only a receipt
 * (proof) or the window's end concludes the wait.
 * Cancellation is never tolerated into an outcome (F1 seam):
 * it propagates.
 */
object ConfirmationWaiter {

    suspend fun awaitOutcome(
        readReceipt: suspend () -> ReceiptInfo?,
        timeoutMillis: Long = 120_000,
        pollMillis: Long = 2_000,
        nowMillis: () -> Long = { System.currentTimeMillis() },
        sleep: suspend (Long) -> Unit = { delay(it) },
    ): ConfirmationOutcome {
        val deadline = nowMillis() + timeoutMillis
        while (nowMillis() < deadline) {
            val receipt = try {
                readReceipt()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Tolerated: a failed read proves nothing
                // about the broadcast transaction. The window,
                // not the hiccup, bounds the wait.
                null
            }
            if (receipt != null) return ConfirmationOutcome.Mined(receipt)
            sleep(pollMillis)
        }
        return ConfirmationOutcome.TimedOut
    }
}

/** The outcome of [SendService.prepareReplacement] (W2C1 §5). */
sealed interface ReplacementPrep {
    /** The replacement intent is built; [sufficiencyError] is
     *  non-null when the balance cannot cover it — the review
     *  shows the error and the confirm control never arms. */
    data class Ready(
        val original: OriginalTxRecord,
        val intent: TxIntent,
        val sufficiencyError: String?,
        /** AUD-015: the original transaction's L1 data fee
         *  (OP-stack chains; a known zero elsewhere), for the
         *  review's current-attempt fee figure. AUD-063:
         *  nullable like every L1 estimate — null when the
         *  oracle could not price it. */
        val originalL1Fee: BigInteger? = BigInteger.ZERO,
    ) : ReplacementPrep

    /** §5.1: the node doesn't hold the original's record. */
    data object NotFound : ReplacementPrep

    /** §5.4: the nonce has already been used on this account. */
    data object NonceConsumed : ReplacementPrep

    /** §5.5: fail closed — the action is simply not offered. */
    data object NotEligible : ReplacementPrep
}
