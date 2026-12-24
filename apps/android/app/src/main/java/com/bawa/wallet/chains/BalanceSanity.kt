package com.bawa.wallet.chains

import java.math.BigInteger

/**
 * RECHECK F2: native-balance sanity guard.
 *
 * Tempo's RPC (both bundled hosts) answers `eth_getBalance`
 * with a hash-like 32-byte value (`0x9612084f…26c9b2`,
 * ~2^255 — probed live from the VM 10 Dec 2026, zero
 * address included). Tempo has no native asset, so the
 * endpoint invents a figure; read naively, the portfolio
 * would show an absurd holding and a send's sufficiency
 * check would pass against money that does not exist.
 *
 * The guard: a native balance above 2^128 base units is
 * not a balance — it exceeds every native asset's total
 * supply by orders of magnitude (ETH's whole supply is
 * ~2^87 wei; a 100-billion-supply 18-decimal native is
 * ~2^97). Such a read THROWS, so every caller takes its
 * existing unknown-balance / failed-send path
 * (AUD-016) — fail closed, never a fabricated figure and
 * never a sufficiency pass. The bound is deliberately
 * far above any real holding so no legitimate balance
 * can trip it.
 */
object BalanceSanity {

    /** 2^128 base units — see the file header. */
    val MAX_PLAUSIBLE: BigInteger = BigInteger.ONE.shiftLeft(128)

    fun isPlausible(balance: BigInteger): Boolean =
        balance.signum() >= 0 && balance <= MAX_PLAUSIBLE

    /** Returns [balance] when plausible; throws otherwise. */
    fun requirePlausible(balance: BigInteger, chainName: String): BigInteger {
        if (!isPlausible(balance)) {
            throw RpcException(
                "Implausible native balance from $chainName RPC " +
                    "(${balance.bitLength()} bits) — treating the read as failed.",
            )
        }
        return balance
    }
}
