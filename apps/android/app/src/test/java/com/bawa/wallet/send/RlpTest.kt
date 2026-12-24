package com.bawa.wallet.send

import com.bawa.wallet.chains.Hex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

class RlpTest {
    private fun enc(item: Rlp.Item): String = Hex.bytesToHex(Rlp.encode(item))

    @Test
    fun classicVectors() {
        assertEquals("0x83646f67", enc(Rlp.Item.Bytes("dog".toByteArray())))
        assertEquals("0x80", enc(Rlp.Item.Bytes(ByteArray(0))))
        assertEquals("0xc0", enc(Rlp.Item.List(emptyList())))
        assertEquals("0x820400", enc(Rlp.uint(BigInteger.valueOf(1024))))
        assertEquals("0x80", enc(Rlp.uint(BigInteger.ZERO)))
        // [ [], [[]], [ [], [[]] ] ] -> 0xc7c0c1c0c3c0c1c0 (Ethereum RLP spec example)
        val nested = Rlp.Item.List(
            listOf(
                Rlp.Item.List(emptyList()),
                Rlp.Item.List(listOf(Rlp.Item.List(emptyList()))),
                Rlp.Item.List(
                    listOf(
                        Rlp.Item.List(emptyList()),
                        Rlp.Item.List(listOf(Rlp.Item.List(emptyList()))),
                    ),
                ),
            ),
        )
        assertEquals("0xc7c0c1c0c3c0c1c0", enc(nested))
    }

    @Test
    fun decodeRoundTrips() {
        val item = Rlp.Item.List(
            listOf(
                Rlp.uint(BigInteger.valueOf(8453)),
                Rlp.Item.Bytes(Hex.hexToBytes("0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb")),
                Rlp.Item.Bytes(ByteArray(0)),
                Rlp.Item.List(emptyList()),
            ),
        )
        assertEquals(item, Rlp.decode(Rlp.encode(item)))
    }

    @Test
    fun malformedInputsFailWithTypedDescriptiveErrors() {
        // DL-172: truncated/overrunning/absurd inputs used to
        // die with untyped array exceptions from blind copies.
        val cases = listOf(
            ByteArray(0), // empty
            byteArrayOf(0x83.toByte(), 0x64, 0x6f), // "dog" header, 2 of 3 bytes
            byteArrayOf(0xb8.toByte(), 0x38), // long-string header, length byte missing a byte
            byteArrayOf(0xbb.toByte(), 0xff.toByte(), 0xff.toByte(), 0xff.toByte(), 0xff.toByte()), // absurd length
            byteArrayOf(0xc5.toByte(), 0x83.toByte(), 0x64, 0x6f), // list overruns its items
            byteArrayOf(0xf8.toByte(), 0x10), // long list declares 16 bytes, none follow
        )
        for (bytes in cases) {
            val error = assertThrows(IllegalArgumentException::class.java) { Rlp.decode(bytes) }
            assertTrue(error.message!!.contains("RLP"))
        }
    }

    @Test
    fun erc20TransferCalldataLayout() {
        val intent = TxIntent.erc20Transfer(
            chainId = 1,
            from = "0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266",
            tokenContract = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48",
            recipient = "0x70997970C51812dc3A010C7d01b50e0d17dc79C8",
            amount = BigInteger("25000000"),
            nonce = BigInteger.ONE,
            gasLimit = BigInteger.valueOf(60_000),
            maxPriorityFeePerGas = BigInteger.ONE,
            maxFeePerGas = BigInteger.TEN,
        )
        assertEquals(BigInteger.ZERO, intent.value)
        assertEquals(
            "0xa9059cbb" +
                "00000000000000000000000070997970c51812dc3a010c7d01b50e0d17dc79c8" +
                "00000000000000000000000000000000000000000000000000000000017d7840",
            Hex.bytesToHex(intent.data),
        )
    }
}
