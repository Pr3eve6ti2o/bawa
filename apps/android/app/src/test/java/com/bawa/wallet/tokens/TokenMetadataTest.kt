package com.bawa.wallet.tokens

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.FakeRpc
import com.bawa.wallet.chains.Hex
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigInteger

class TokenMetadataTest {
    @Test
    fun decodesAbiString() {
        val data = Hex.hexToBytes(
            "0x0000000000000000000000000000000000000000000000000000000000000020" +
                "0000000000000000000000000000000000000000000000000000000000000004" +
                "5553444300000000000000000000000000000000000000000000000000000000",
        )
        assertEquals("USDC", TokenMetadata.decodeString(data))
    }

    @Test
    fun decodesBytes32Symbol() {
        val data = Hex.hexToBytes("0x4d4b520000000000000000000000000000000000000000000000000000000000")
        assertEquals("MKR", TokenMetadata.decodeString(data))
    }

    /** ABI-encodes a string return the way a real token answers name()/symbol(). */
    private fun abiString(value: String): String {
        val bytes = value.toByteArray(Charsets.UTF_8)
        val padded = ByteArray(32 * ((bytes.size + 31) / 32).coerceAtLeast(1))
        bytes.copyInto(padded)
        return "0x" + Hex.uintWord(BigInteger.valueOf(32)) +
            Hex.uintWord(BigInteger.valueOf(bytes.size.toLong())) +
            padded.joinToString("") { "%02x".format(it) }
    }

    private fun metadataRpc(decimalsResult: String): com.bawa.wallet.chains.RpcClient {
        val fake = FakeRpc()
        fake.handler = { rec ->
            when (rec.method) {
                "eth_chainId" -> JsonPrimitive("0x1")
                "eth_call" -> {
                    val data = rec.params[0].jsonObject["data"]!!.jsonPrimitive.content
                    when {
                        data.startsWith("0x06fdde03") -> JsonPrimitive(abiString("Token"))
                        data.startsWith("0x95d89b41") -> JsonPrimitive(abiString("TKN"))
                        data.startsWith("0x313ce567") -> JsonPrimitive(decimalsResult)
                        else -> JsonPrimitive("0x")
                    }
                }
                else -> JsonPrimitive("0x")
            }
        }
        return fake.client(Chain.ETHEREUM)
    }

    @Test
    fun fetchRejectsEmptyDecimalsReturn() {
        // DEEP-F06: a contract answering name()/symbol() but
        // returning NO data for decimals() used to decode as
        // BigInteger 0, pass the AUD-066 range check and save
        // the token with 0 decimals — mis-scaling every amount.
        val rpc = metadataRpc("0x")
        try {
            runBlocking {
                TokenMetadata.fetch(
                    rpc, Chain.ETHEREUM,
                    "0x0000000000000000000000000000000000000001",
                )
            }
            fail("an empty decimals() return must fail, not become 0")
        } catch (expected: IllegalArgumentException) {
            // refused by the ≥32-byte uint256 discipline
        }
    }

    @Test
    fun fetchRejectsShortDecimalsReturn() {
        // Same discipline: a truncated (non-word) decimals
        // return is a failure, not a small number.
        val rpc = metadataRpc("0x12")
        try {
            runBlocking {
                TokenMetadata.fetch(
                    rpc, Chain.ETHEREUM,
                    "0x0000000000000000000000000000000000000001",
                )
            }
            fail("a short decimals() return must fail")
        } catch (expected: IllegalArgumentException) {
            // refused by shape
        }
    }

    @Test
    fun fetchReadsWellFormedDecimals() {
        val rpc = metadataRpc("0x" + Hex.uintWord(BigInteger.valueOf(6)))
        val info = runBlocking {
            TokenMetadata.fetch(
                rpc, Chain.ETHEREUM,
                "0x0000000000000000000000000000000000000001",
            )
        }
        assertEquals("TKN", info.symbol)
        assertEquals("Token", info.name)
        assertEquals(6, info.decimals)
    }

    @Test
    fun decodeStringRejectsOutOfBoundsWords() {
        // AUD-066: offset/length words are bounds-checked —
        // copyOfRange used to zero-pad a hostile layout into
        // a plausible-looking string.
        val hugeOffset = ByteArray(64)
        System.arraycopy(
            com.bawa.wallet.chains.Hex.hexToBytes(
                "0x" + com.bawa.wallet.chains.Hex.uintWord(
                    java.math.BigInteger.ONE.shiftLeft(32),
                ),
            ), 0, hugeOffset, 0, 32,
        )
        try {
            TokenMetadata.decodeString(hugeOffset)
            fail("an out-of-range offset word must be refused")
        } catch (expected: IllegalArgumentException) {
            // refused by shape
        }
        // Length word claiming more than the payload holds.
        val lying = ByteArray(96)
        System.arraycopy(
            com.bawa.wallet.chains.Hex.hexToBytes(
                "0x" + com.bawa.wallet.chains.Hex.uintWord(java.math.BigInteger.valueOf(32)),
            ), 0, lying, 0, 32,
        )
        System.arraycopy(
            com.bawa.wallet.chains.Hex.hexToBytes(
                "0x" + com.bawa.wallet.chains.Hex.uintWord(java.math.BigInteger.valueOf(500)),
            ), 0, lying, 32, 32,
        )
        try {
            TokenMetadata.decodeString(lying)
            fail("a length beyond the payload must be refused")
        } catch (expected: IllegalArgumentException) {
            // refused by shape
        }
    }

    // DEEP-FIX (DL-103): a client built for another chain
    // fails at the door with the reason.
    @Test
    fun fetchRejectsAClientBuiltForAnotherChain() {
        val rpc = metadataRpc("0x" + Hex.uintWord(BigInteger.valueOf(6)))
        try {
            runBlocking {
                TokenMetadata.fetch(
                    rpc, Chain.BASE,
                    "0x0000000000000000000000000000000000000001",
                )
            }
            fail("a mismatched client must fail before any read")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("chain mismatch"))
        }
    }

    // DEEP-FIX (DL-102): a blank on-chain name falls back to
    // the symbol.
    @Test
    fun fetchFallsBackToSymbolForABlankName() {
        val fake = FakeRpc()
        fake.handler = { rec ->
            when (rec.method) {
                "eth_chainId" -> JsonPrimitive("0x1")
                "eth_call" -> {
                    val data = rec.params[0].jsonObject["data"]!!.jsonPrimitive.content
                    when {
                        data.startsWith("0x06fdde03") -> JsonPrimitive(abiString(""))
                        data.startsWith("0x95d89b41") -> JsonPrimitive(abiString("TKN"))
                        data.startsWith("0x313ce567") ->
                            JsonPrimitive("0x" + Hex.uintWord(BigInteger.valueOf(6)))
                        else -> JsonPrimitive("0x")
                    }
                }
                else -> JsonPrimitive("0x")
            }
        }
        val info = runBlocking {
            TokenMetadata.fetch(
                fake.client(Chain.ETHEREUM), Chain.ETHEREUM,
                "0x0000000000000000000000000000000000000001",
            )
        }
        assertEquals("TKN", info.name)
    }
}
