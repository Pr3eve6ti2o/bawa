package com.bawa.wallet.chains

import java.math.BigInteger

/**
 * Hand-rolled ABI codec for Multicall3 aggregate3. Kept deliberately
 * small and unit-tested (AbiTest pins the encoding against a
 * hand-computed fixture). DL-095: no longer a B05-only helper —
 * BalanceService's portfolio refresh and the positions read path
 * (PositionsService/PositionsCodec) are built on it too, so changes
 * here have that wider blast radius.
 *
 * Multicall3: 0xcA11bde05977b3631167028862bE2a173976CA11 (same address on
 * every v1 chain). aggregate3((address,bool,bytes)[]) -> (bool,bytes)[],
 * selector 0x82ad56cb. getEthBalance(address) selector 0x4d2301cc.
 * ERC-20 balanceOf(address) selector 0x70a08231.
 */
object Multicall3 {
    const val ADDRESS = "0xcA11bde05977b3631167028862bE2a173976CA11"
    private const val AGGREGATE3_SELECTOR = "82ad56cb"
    private const val GET_ETH_BALANCE_SELECTOR = "4d2301cc"
    // DL-093: single source — Erc20 owns the balanceOf selector.
    private const val BALANCE_OF_SELECTOR = Erc20.BALANCE_OF_SELECTOR

    data class Call3(val target: String, val allowFailure: Boolean, val callData: ByteArray) {
        override fun equals(other: Any?): Boolean =
            other is Call3 && target == other.target && allowFailure == other.allowFailure &&
                callData.contentEquals(other.callData)
        // DL-094: hashCode covers every field equals() compares
        // (allowFailure was omitted), following Result's shape.
        override fun hashCode(): Int =
            (target.hashCode() * 31 + allowFailure.hashCode()) * 31 + callData.contentHashCode()
    }

    data class Result(val success: Boolean, val returnData: ByteArray) {
        override fun equals(other: Any?): Boolean =
            other is Result && success == other.success && returnData.contentEquals(other.returnData)
        override fun hashCode(): Int = success.hashCode() * 31 + returnData.contentHashCode()
    }

    fun getEthBalanceCall(account: String): Call3 =
        Call3(ADDRESS, true, Hex.hexToBytes("0x$GET_ETH_BALANCE_SELECTOR${Hex.addressWord(account)}"))

    fun balanceOfCall(token: String, account: String): Call3 =
        Call3(token, true, Hex.hexToBytes("0x$BALANCE_OF_SELECTOR${Hex.addressWord(account)}"))

    fun encodeAggregate3(calls: List<Call3>): String {
        val sb = StringBuilder()
        sb.append(AGGREGATE3_SELECTOR)
        sb.append(Hex.uintWord(BigInteger.valueOf(32))) // offset to array
        sb.append(Hex.uintWord(BigInteger.valueOf(calls.size.toLong())))
        // Tuple encodings first so offsets are known.
        val tuples = calls.map { encodeCall3Tuple(it) }
        var offset = calls.size * 32
        for (tuple in tuples) {
            sb.append(Hex.uintWord(BigInteger.valueOf(offset.toLong())))
            offset += tuple.length / 2
        }
        tuples.forEach { sb.append(it) }
        return "0x$sb"
    }

    private fun encodeCall3Tuple(call: Call3): String {
        val sb = StringBuilder()
        sb.append(Hex.addressWord(call.target))
        sb.append(Hex.uintWord(if (call.allowFailure) BigInteger.ONE else BigInteger.ZERO))
        sb.append(Hex.uintWord(BigInteger.valueOf(96))) // bytes offset within tuple
        sb.append(Hex.uintWord(BigInteger.valueOf(call.callData.size.toLong())))
        val dataHex = call.callData.joinToString("") { "%02x".format(it) }
        sb.append(dataHex.padEnd(((call.callData.size + 31) / 32) * 64, '0'))
        return sb.toString()
    }

    fun decodeAggregate3Result(resultHex: String): List<Result> {
        val data = Hex.hexToBytes(resultHex)
        // AUD-042: every offset/length word below comes from
        // the network and was narrowed with an unchecked
        // toInt() — a hostile or broken endpoint could wrap
        // an offset negative, read out of bounds, or size a
        // huge allocation (and copyOfRange would silently
        // zero-pad a short read). Each word is now range-
        // checked against the actual payload before use;
        // malformed data throws, which callers already treat
        // as a failed call.
        fun wordAt(byteOffset: Int): BigInteger {
            require(byteOffset >= 0 && byteOffset + 32 <= data.size) {
                "aggregate3 word out of bounds"
            }
            return BigInteger(1, data.copyOfRange(byteOffset, byteOffset + 32))
        }
        fun checkedInt(word: BigInteger, what: String): Int {
            require(word.signum() >= 0 && word <= BigInteger.valueOf(Int.MAX_VALUE.toLong())) {
                "aggregate3 $what out of range"
            }
            return word.toInt()
        }
        fun checkedOffset(base: Int, rel: BigInteger, what: String): Int {
            val total = base.toLong() + checkedInt(rel, what).toLong()
            require(total <= Int.MAX_VALUE) { "aggregate3 $what out of range" }
            return total.toInt()
        }
        val arrayOffset = checkedInt(wordAt(0), "array offset")
        val length = checkedInt(wordAt(arrayOffset), "array length")
        val results = mutableListOf<Result>()
        val headsBase = arrayOffset + 32
        for (i in 0 until length) {
            val tupleOffset = checkedOffset(headsBase, wordAt(headsBase + i * 32), "tuple offset")
            val success = wordAt(tupleOffset) != BigInteger.ZERO
            val bytesOffset = checkedOffset(tupleOffset, wordAt(tupleOffset + 32), "bytes offset")
            val bytesLength = checkedInt(wordAt(bytesOffset), "bytes length")
            require(bytesOffset.toLong() + 32 + bytesLength <= data.size) {
                "aggregate3 bytes out of bounds"
            }
            val bytes = data.copyOfRange(bytesOffset + 32, bytesOffset + 32 + bytesLength)
            results.add(Result(success, bytes))
        }
        return results
    }

    /** Decodes a uint256 return value; null if the call failed or data is short. */
    fun decodeUint256(result: Result): BigInteger? {
        if (!result.success) return null
        return decodeUint256(result.returnData)
    }

    /**
     * DEEP-FIX (DL-093): the ONE uint256 word decode, shared
     * with Erc20.decodeUint256 (which used to carry a second
     * copy). Null when fewer than 32 bytes are present.
     */
    fun decodeUint256(bytes: ByteArray): BigInteger? {
        if (bytes.size < 32) return null
        return BigInteger(1, bytes.copyOfRange(0, 32))
    }
}
