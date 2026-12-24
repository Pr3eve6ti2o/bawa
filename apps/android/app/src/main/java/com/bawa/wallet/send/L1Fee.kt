package com.bawa.wallet.send

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Erc20
import com.bawa.wallet.chains.Hex
import com.bawa.wallet.chains.RpcClient
import java.math.BigInteger

/**
 * L1 data fee for OP-stack chains (B17). On Base and Optimism, a
 * transaction pays an additional L1 fee for posting its data to
 * Ethereum; eth_estimateGas does NOT include it, so B14's gas-only
 * MAX math understated the true cost on L2s. The fee is read from
 * the chain's GasPriceOracle predeploy (0x4200…000F) via
 * getL1Fee(bytes) over the signed-form transaction bytes.
 *
 * Accounting placement follows Noone's verified pattern: the L1 fee
 * is added to the fee total everywhere the fee is shown or checked —
 * the review's fee line, the balance sufficiency check, and MAX.
 * (Noone never estimates it in public code; the estimator is ours.)
 *
 * Arbitrum is deliberately not in the OP set: its node's
 * eth_estimateGas already prices the L1 component into the gas
 * estimate, so adding an oracle fee would double-count.
 *
 * AUD-063: the estimate is NULLABLE. The pre-fix fallback —
 * "estimation failure returns zero" — made an unpriced L1 fee
 * indistinguishable from a genuinely free one: the review's
 * total silently excluded it and MAX sized against the
 * understated fee, exactly when the network was unhealthy.
 * Now a failed oracle read returns null (unknown — NOT zero),
 * a successful read returns its value (a priced zero is a
 * known zero), and chains outside the OP set return a known
 * zero without any call. The send is still not blocked on an
 * unknown L1 fee — the L2 gas fee check applies and the review
 * labels the exclusion — but MAX refuses to size against the
 * unknown (see SendService.maxSendableNative).
 */
object L1Fee {
    // UPSTREAM-DATA Batch 2 (A2): the OP-stack chains among
    // the nineteen new built-ins, added on live evidence —
    // the GasPriceOracle predeploy (0x4200…000F) answered
    // getL1Fee from the VM on 9 Dec 2026 for Celo (0, for
    // empty and 110-byte payloads — Celo genuinely prices
    // no L1 fee), World, Unichain, Ink and opBNB. The
    // other new chains are not OP-stack (Abstract is
    // ZK-stack, Robinhood/Arc/Stable are Arbitrum Orbit,
    // the rest run their own stacks) and stay out, as
    // Arbitrum One already does.
    // RECHECK F2: Mantle (5000) joins the set — its
    // GasPriceOracle predeploy answered getL1Fee with a
    // non-zero value from the VM on 10 Dec 2026
    // (0x…23123b353a for a 110-byte payload, Base control
    // 0x…1350d6063), closing the recorded Mantle L1-fee
    // gap: the fee was real and unpriced in review/MAX.
    val OP_STACK_CHAIN_IDS = setOf(8453L, 10L, 42220L, 480L, 130L, 57073L, 204L, 5000L) // Base, Optimism, Celo, World, Unichain, Ink, opBNB, Mantle
    const val GAS_PRICE_ORACLE = "0x420000000000000000000000000000000000000F"

    /** getL1Fee(bytes) selector — keccak-verified in SafetyGatesB17Test
     *  and against the live Base oracle (a wrong value here reverts). */
    const val GET_L1_FEE_SELECTOR = "49948e0e"

    fun appliesTo(chain: Chain): Boolean = chain.chainId in OP_STACK_CHAIN_IDS

    /** ABI-encodes the getL1Fee(bytes) call for [txBytes]. */
    fun callData(txBytes: ByteArray): String {
        val padded = ByteArray(((txBytes.size + 31) / 32) * 32)
        txBytes.copyInto(padded)
        return "0x" + GET_L1_FEE_SELECTOR +
            Hex.uintWord(BigInteger.valueOf(32)) +
            Hex.uintWord(BigInteger.valueOf(txBytes.size.toLong())) +
            Hex.bytesToHex(padded).removePrefix("0x")
    }

    /** Signed-form bytes with a dummy signature, for fee estimation
     *  before the real signature exists (the oracle prices the whole
     *  envelope; a same-length dummy keeps the estimate honest). */
    fun estimationBytes(intent: TxIntent): ByteArray {
        val dummy = ByteArray(65) { 0x2a }
        dummy[64] = 1 // yParity
        return TxBuilder.signedBytes(intent, dummy)
    }

    /**
     * The L1 data fee for [intent] on [chain], or null when the
     * chain is an OP-stack chain and the oracle read failed
     * (AUD-063: unknown is not zero). Non-OP chains return a
     * known zero — no L1 fee exists there.
     */
    suspend fun estimate(rpc: RpcClient, chain: Chain, intent: TxIntent): BigInteger? {
        if (!appliesTo(chain)) return BigInteger.ZERO
        return try {
            val result = rpc.ethCall(GAS_PRICE_ORACLE, callData(estimationBytes(intent)))
            Erc20.decodeUint256(result)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e // DEEP-FIX (DL-036): cancellation is not a failure — rethrow it.
        } catch (e: Exception) {
            null
        }
    }
}
