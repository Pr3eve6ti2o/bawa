package com.bawa.wallet.send

import com.bawa.wallet.chains.Hex
import org.bouncycastle.jcajce.provider.digest.Keccak
import java.math.BigInteger

/**
 * An intended transfer, fully specified before anything is signed.
 * For an ERC-20 transfer, [to] is the token contract, [value] is 0 and
 * [data] is the transfer(address,uint256) calldata — build via [erc20Transfer].
 */
data class TxIntent(
    val chainId: Long,
    val from: String,
    val to: String,
    val value: BigInteger,
    val data: ByteArray = ByteArray(0),
    val nonce: BigInteger,
    val gasLimit: BigInteger,
    val maxPriorityFeePerGas: BigInteger,
    val maxFeePerGas: BigInteger,
    /** L1 data fee on OP-stack chains (B17); a known zero
     *  elsewhere. Metadata for fee display and sufficiency
     *  checks — not part of the tx. AUD-063: NULLABLE — null
     *  means the OP-stack oracle could not price the fee
     *  (unknown, NOT zero); surfaces that present a fee total
     *  built from this intent must label the exclusion (the
     *  Send review does). Intents built outside
     *  SendService.prepare keep the known-zero default, which
     *  is the truth on every path that builds them (non-OP
     *  chains and test chains price no L1 fee). */
    val l1Fee: BigInteger? = BigInteger.ZERO,
) {
    /** The L1 fee as a fee-total summand: an unknown fee
     *  contributes nothing to the figure. Never use this to
     *  claim the fee IS zero — pair it with the unknown
     *  label wherever the figure is presented. */
    val l1FeeOrZero: BigInteger
        get() = l1Fee ?: BigInteger.ZERO

    override fun equals(other: Any?): Boolean {
        if (other !is TxIntent) return false
        return chainId == other.chainId && from.equals(other.from, ignoreCase = true) &&
            to.equals(other.to, ignoreCase = true) && value == other.value &&
            data.contentEquals(other.data) && nonce == other.nonce && gasLimit == other.gasLimit &&
            maxPriorityFeePerGas == other.maxPriorityFeePerGas && maxFeePerGas == other.maxFeePerGas
    }

    // DEEP-FIX (DL-170): hashCode must honour the equals
    // contract — equals compares from/to case-insensitively,
    // so the hash is built from the lowercased addresses (and
    // from every other compared field, so distinct intents do
    // not all collide on from+nonce).
    override fun hashCode(): Int {
        var result = chainId.hashCode()
        result = 31 * result + from.lowercase().hashCode()
        result = 31 * result + to.lowercase().hashCode()
        result = 31 * result + value.hashCode()
        result = 31 * result + data.contentHashCode()
        result = 31 * result + nonce.hashCode()
        result = 31 * result + gasLimit.hashCode()
        result = 31 * result + maxPriorityFeePerGas.hashCode()
        result = 31 * result + maxFeePerGas.hashCode()
        return result
    }

    companion object {
        /** Builds the intent for an ERC-20 transfer of [amount] base units. */
        fun erc20Transfer(
            chainId: Long,
            from: String,
            tokenContract: String,
            recipient: String,
            amount: BigInteger,
            nonce: BigInteger,
            gasLimit: BigInteger,
            maxPriorityFeePerGas: BigInteger,
            maxFeePerGas: BigInteger,
        ): TxIntent {
            val data = Hex.hexToBytes(
                "0xa9059cbb" + Hex.addressWord(recipient) + Hex.uintWord(amount),
            )
            return TxIntent(
                chainId = chainId, from = from, to = tokenContract, value = BigInteger.ZERO,
                data = data, nonce = nonce, gasLimit = gasLimit,
                maxPriorityFeePerGas = maxPriorityFeePerGas, maxFeePerGas = maxFeePerGas,
            )
        }
    }
}

/**
 * EIP-1559 (type-2) transaction encoding:
 *   0x02 || rlp([chainId, nonce, maxPriorityFee, maxFee, gasLimit, to,
 *                 value, data, accessList, yParity, r, s])
 * The signing hash is keccak256 of the same bytes without the signature fields.
 */
object TxBuilder {
    private val TYPE_PREFIX = byteArrayOf(0x02)

    private fun unsignedFields(intent: TxIntent): List<Rlp.Item> = listOf(
        Rlp.uint(BigInteger.valueOf(intent.chainId)),
        Rlp.uint(intent.nonce),
        Rlp.uint(intent.maxPriorityFeePerGas),
        Rlp.uint(intent.maxFeePerGas),
        Rlp.uint(intent.gasLimit),
        Rlp.Item.Bytes(Hex.hexToBytes(intent.to)),
        Rlp.uint(intent.value),
        Rlp.Item.Bytes(intent.data),
        Rlp.Item.List(emptyList()), // access list: always empty in v1
    )

    fun unsignedBytes(intent: TxIntent): ByteArray =
        TYPE_PREFIX + Rlp.encode(Rlp.Item.List(unsignedFields(intent)))

    fun signingHash(intent: TxIntent): ByteArray =
        Keccak.Digest256().digest(unsignedBytes(intent))

    /**
     * Assembles the signed transaction. [signature] is the 65-byte RSV from
     * the signer; v may be 0/1 (yParity) or 27/28 (legacy) and is normalised.
     */
    fun signedBytes(intent: TxIntent, signature: ByteArray): ByteArray {
        require(signature.size == 65) { "signature must be 65 bytes (r||s||v)" }
        val r = BigInteger(1, signature.copyOfRange(0, 32))
        val s = BigInteger(1, signature.copyOfRange(32, 64))
        val vRaw = signature[64].toInt() and 0xff
        val yParity = when {
            vRaw == 0 || vRaw == 1 -> BigInteger.valueOf(vRaw.toLong())
            vRaw == 27 || vRaw == 28 -> BigInteger.valueOf((vRaw - 27).toLong())
            else -> throw IllegalArgumentException("unexpected signature v: $vRaw")
        }
        val fields = unsignedFields(intent) + listOf(Rlp.uint(yParity), Rlp.uint(r), Rlp.uint(s))
        return TYPE_PREFIX + Rlp.encode(Rlp.Item.List(fields))
    }

    fun txHash(signedBytes: ByteArray): ByteArray = Keccak.Digest256().digest(signedBytes)
}
