package com.bawa.wallet.send

import java.math.BigInteger

/**
 * RLP encoding/decoding (Ethereum Yellow Paper). Encoding is used to build
 * EIP-1559 transactions; decoding is used by the post-sign verifier to parse
 * the signed transaction back and check every field against the intent.
 */
object Rlp {
    sealed interface Item {
        data class Bytes(val value: ByteArray) : Item {
            override fun equals(other: Any?) = other is Bytes && value.contentEquals(other.value)
            override fun hashCode() = value.contentHashCode()
        }
        data class List(val items: kotlin.collections.List<Item>) : Item
    }

    fun encode(item: Item): ByteArray = when (item) {
        is Item.Bytes -> encodeBytes(item.value)
        is Item.List -> {
            val payload = item.items.fold(ByteArray(0)) { acc, i -> acc + encode(i) }
            encodeLength(payload.size, 0xc0) + payload
        }
    }

    private fun encodeBytes(bytes: ByteArray): ByteArray {
        if (bytes.size == 1 && (bytes[0].toInt() and 0xff) < 0x80) return bytes
        return encodeLength(bytes.size, 0x80) + bytes
    }

    private fun encodeLength(length: Int, offset: Int): ByteArray {
        if (length < 56) return byteArrayOf((offset + length).toByte())
        val lengthBytes = bigEndianMinimal(BigInteger.valueOf(length.toLong()))
        return byteArrayOf((offset + 55 + lengthBytes.size).toByte()) + lengthBytes
    }

    /** Minimal big-endian bytes for a non-negative integer (0 -> empty). */
    fun bigEndianMinimal(value: BigInteger): ByteArray {
        if (value.signum() == 0) return ByteArray(0)
        val raw = value.toByteArray()
        return if (raw.size > 1 && raw[0] == 0.toByte()) raw.copyOfRange(1, raw.size) else raw
    }

    fun uint(value: BigInteger): Item = Item.Bytes(bigEndianMinimal(value))
    fun uint(value: Long): Item = uint(BigInteger.valueOf(value))

    fun decode(data: ByteArray): Item {
        // DEEP-FIX (DL-172): every malformed input fails with a
        // typed IllegalArgumentException naming the defect —
        // never an untyped array exception from a blind copy.
        require(data.isNotEmpty()) { "RLP input is empty" }
        val (item, consumed) = decodeAt(data, 0)
        require(consumed == data.size) { "trailing bytes after RLP item" }
        return item
    }

    private fun decodeAt(data: ByteArray, pos: Int): Pair<Item, Int> {
        require(pos in data.indices) { "RLP offset $pos out of bounds for ${data.size} bytes" }
        val first = data[pos].toInt() and 0xff
        return when {
            first < 0x80 -> Item.Bytes(byteArrayOf(data[pos])) to pos + 1
            first < 0xb8 -> {
                val length = first - 0x80
                require(pos + 1 + length <= data.size) {
                    "RLP string of $length bytes overruns the input at $pos"
                }
                Item.Bytes(data.copyOfRange(pos + 1, pos + 1 + length)) to pos + 1 + length
            }
            first < 0xc0 -> {
                val lengthBytes = first - 0xb7
                val length = readLength(data, pos + 1, lengthBytes)
                require(pos + 1 + lengthBytes + length <= data.size) {
                    "RLP long string of $length bytes overruns the input at $pos"
                }
                Item.Bytes(data.copyOfRange(pos + 1 + lengthBytes, pos + 1 + lengthBytes + length)) to
                    pos + 1 + lengthBytes + length
            }
            first < 0xf8 -> {
                val length = first - 0xc0
                require(pos + 1 + length <= data.size) {
                    "RLP list of $length bytes overruns the input at $pos"
                }
                decodeList(data, pos + 1, pos + 1 + length)
            }
            else -> {
                val lengthBytes = first - 0xf7
                val length = readLength(data, pos + 1, lengthBytes)
                require(pos + 1 + lengthBytes + length <= data.size) {
                    "RLP long list of $length bytes overruns the input at $pos"
                }
                decodeList(data, pos + 1 + lengthBytes, pos + 1 + lengthBytes + length)
            }
        }
    }

    /** A declared length field, bounds- and range-checked (DL-172). */
    private fun readLength(data: ByteArray, pos: Int, lengthBytes: Int): Int {
        require(pos + lengthBytes <= data.size) {
            "RLP length field of $lengthBytes bytes overruns the input at $pos"
        }
        val length = BigInteger(1, data.copyOfRange(pos, pos + lengthBytes))
        require(length <= BigInteger.valueOf(Int.MAX_VALUE.toLong())) {
            "RLP declared length $length is too large"
        }
        return length.toInt()
    }

    private fun decodeList(data: ByteArray, start: Int, end: Int): Pair<Item, Int> {
        val items = mutableListOf<Item>()
        var pos = start
        while (pos < end) {
            val (item, next) = decodeAt(data, pos)
            items.add(item)
            pos = next
        }
        require(pos == end) { "RLP list length mismatch" }
        return Item.List(items) to end
    }
}
