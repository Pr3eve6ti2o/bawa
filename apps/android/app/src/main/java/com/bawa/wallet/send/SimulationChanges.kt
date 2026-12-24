package com.bawa.wallet.send

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Hex
import com.bawa.wallet.engine.XpubDerivation
import com.bawa.wallet.tokens.TokenRegistry
import java.math.BigDecimal
import java.math.BigInteger

/**
 * IMPORTEDB6 (A3): the local simulation-depth decoder for the Send
 * review. Given the exact intent being signed — (chain, from,
 * to, value, data) — it states the expected balance changes
 * computed on-device from the transaction's own fields: the
 * calldata is decoded locally (native transfer; ERC-20
 * transfer / transferFrom / approve) and the amounts are
 * formatted registry-aware. No network call, no backend, no
 * keyed provider: the decode runs over data already in the
 * intent. The wording discipline is the review's own:
 * decoded actions are rendered from the intent's fields,
 * never from a second, divergent decode.
 *
 * A change line is stated only when the decode is exact:
 * the selector must be one of the three known ERC-20 calls
 * and every argument word must be present in full. A partial
 * decode (truncated calldata), an unknown selector, or a
 * data blob shorter than a selector renders NO lines — the
 * review keeps today's exact behaviour and nothing is
 * fabricated. The trailing-bytes tolerance is inherited from
 * the reference decoder: words are read at their fixed
 * offsets and extra bytes after the last argument are ignored.
 *
 * Backend-style state-change simulation (arbitrary contract
 * writes) has no keyless local equivalent and stays BLOCKED
 * (IMPORTEDB6 record): this decoder states what the call's own
 * fields mean, never a server-computed state preview.
 */
object SimulationChanges {

    private const val SELECTOR_APPROVE = "095ea7b3"
    private const val SELECTOR_TRANSFER = "a9059cbb"
    private const val SELECTOR_TRANSFER_FROM = "23b872dd"
    private val UINT256_MAX = BigInteger.ONE.shiftLeft(256) - BigInteger.ONE

    /**
     * Expected balance-change lines for the intent, or empty
     * when the call cannot be decoded exactly. The order
     * is: the token movement first, then
     * any native value riding on the call.
     */
    fun changes(
        chain: Chain,
        from: String,
        to: String,
        value: BigInteger,
        data: ByteArray,
    ): List<String> {
        // Wave3: Seaport fulfill (OpenSea buy) decodes to
        // NFT-in / payment-out lines instead of unknown
        // calldata. Native value is inside the order total,
        // so it is not added again below.
        val seaportLines = com.bawa.wallet.dapp.Seaport.changeLines(
            data, chain.nativeSymbol, chain.nativeDecimals,
        ) { raw -> formatAmount(raw, chain.nativeDecimals, chain.nativeSymbol) }
        if (seaportLines.isNotEmpty()) return seaportLines
        val lines = mutableListOf<String>()
        val decoded = decode(data)
        when (decoded) {
            is DecodedCall.Transfer -> {
                val amount = tokenAmount(decoded.amount, chain.chainId, to)
                lines += "-$amount from your account"
                lines += "+$amount to ${short(decoded.to)}"
            }
            is DecodedCall.TransferFrom -> {
                val amount = tokenAmount(decoded.amount, chain.chainId, to)
                lines += if (decoded.from.equals(from, ignoreCase = true)) {
                    "-$amount from your account"
                } else {
                    "-$amount from ${short(decoded.from)}"
                }
                lines += if (decoded.to.equals(from, ignoreCase = true)) {
                    "+$amount to your account"
                } else {
                    "+$amount to ${short(decoded.to)}"
                }
            }
            is DecodedCall.Approve -> {
                lines += if (decoded.unlimited) {
                    val symbol = TokenRegistry.find(chain.chainId, to)?.symbol ?: "the token"
                    "No balance changes — this grants ${short(decoded.spender)} " +
                        "an unlimited allowance of $symbol"
                } else {
                    "No balance changes — this grants ${short(decoded.spender)} " +
                        "an allowance of ${tokenAmount(decoded.amount, chain.chainId, to)}"
                }
            }
            DecodedCall.None -> {
                if (value.signum() > 0) {
                    val amount = formatAmount(value, chain.nativeDecimals, chain.nativeSymbol)
                    lines += "-$amount from your account"
                    lines += "+$amount to ${short(to)}"
                } else {
                    lines += "No balance changes expected."
                }
            }
            DecodedCall.Unknown -> return emptyList()
        }
        // Native value riding on a contract call is a balance
        // change of its own, on top of the decoded action.
        if (decoded !is DecodedCall.None && value.signum() > 0) {
            lines += "-${formatAmount(value, chain.nativeDecimals, chain.nativeSymbol)} from your account"
        }
        return lines
    }

    /** The decoded form of the intent's calldata, or Unknown / None. */
    sealed interface DecodedCall {
        data class Approve(val spender: String, val amount: BigInteger, val unlimited: Boolean) : DecodedCall
        data class Transfer(val to: String, val amount: BigInteger) : DecodedCall
        data class TransferFrom(val from: String, val to: String, val amount: BigInteger) : DecodedCall
        data object Unknown : DecodedCall
        data object None : DecodedCall
    }

    /**
     * Decodes the well-known ERC-20 calls; anything else is
     * its selector (Unknown), and fewer than 4 bytes is no
     * call at all (None). An argument word that is not fully
     * present makes the whole decode Unknown — a partial
     * decode never produces a line.
     */
    fun decode(data: ByteArray): DecodedCall {
        if (data.size < 4) return DecodedCall.None
        val selector = Hex.bytesToHex(data.copyOfRange(0, 4)).removePrefix("0x").lowercase()
        fun wordAddress(index: Int): String? {
            val start = 4 + index * 32
            if (data.size < start + 32) return null
            return XpubDerivation.toChecksumAddress(data.copyOfRange(start + 12, start + 32))
        }
        fun wordUint(index: Int): BigInteger? {
            val start = 4 + index * 32
            if (data.size < start + 32) return null
            return BigInteger(1, data.copyOfRange(start, start + 32))
        }
        return when (selector) {
            SELECTOR_APPROVE -> {
                val spender = wordAddress(0)
                val amount = wordUint(1)
                if (spender == null || amount == null) DecodedCall.Unknown
                else DecodedCall.Approve(spender, amount, unlimited = amount == UINT256_MAX)
            }
            SELECTOR_TRANSFER -> {
                val to = wordAddress(0)
                val amount = wordUint(1)
                if (to == null || amount == null) DecodedCall.Unknown
                else DecodedCall.Transfer(to, amount)
            }
            SELECTOR_TRANSFER_FROM -> {
                val from = wordAddress(0)
                val to = wordAddress(1)
                val amount = wordUint(2)
                if (from == null || to == null || amount == null) DecodedCall.Unknown
                else DecodedCall.TransferFrom(from, to, amount)
            }
            else -> DecodedCall.Unknown
        }
    }

    /** The review's own shortened-address shape (take 10 … last 8). */
    private fun short(address: String): String = "${address.take(10)}…${address.takeLast(8)}"

    /** Registry-aware token amount — the review's formatTokenAmount rule. */
    private fun tokenAmount(raw: BigInteger, chainId: Long, contract: String): String {
        val info = TokenRegistry.find(chainId, contract)
        return if (info != null) {
            formatAmount(raw, info.decimals, info.symbol)
        } else {
            "$raw (smallest units of the token at ${contract.take(10)}…)"
        }
    }

    /**
     * Decimal amount formatting, identical in output to the
     * UI's formatTokenAmount (divide by 10^decimals, 6 places
     * DOWN, trailing zeros stripped). Kept local so this
     * pure policy does not depend on the ui package.
     */
    fun formatAmount(raw: BigInteger, decimals: Int, symbol: String): String {
        val divisor = BigDecimal.TEN.pow(decimals)
        val value = BigDecimal(raw).divide(divisor)
        val scaled = value.setScale(6, java.math.RoundingMode.DOWN).stripTrailingZeros()
        // B5: non-zero below the 6-place floor never renders "0".
        if (raw.signum() != 0 && scaled.signum() == 0) {
            return if (raw.signum() > 0) "<0.000001 $symbol" else ">-0.000001 $symbol"
        }
        // Round 3: group like formatTokenAmount so the
        // simulation line and review figure read alike.
        val plain = scaled.toPlainString()
        val dot = plain.indexOf('.')
        val intPart = if (dot >= 0) plain.substring(0, dot) else plain
        val fracPart = if (dot >= 0) plain.substring(dot) else ""
        val sign = if (intPart.startsWith("-")) "-" else ""
        val grouped = intPart.removePrefix("-").reversed()
            .chunked(3).joinToString(",").reversed()
        return "$sign$grouped$fracPart $symbol"
    }
}
