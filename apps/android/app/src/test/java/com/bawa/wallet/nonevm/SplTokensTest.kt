package com.bawa.wallet.nonevm

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/** G22 pins: SPL account/metadata/price parsing and instruction shapes. */
class SplTokensTest {

    private val owner = "3Cy3YNTFywCmxoxt8n7UH6hg6dLo5uACowX3CFceaSnx"
    private val usdcMint = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
    private val usdcAta = "DVzExN61F5LA4AQ8GPucUqWs3y5MMKDuagtDvAMCHpgP"

    @Test
    fun parseTokenAccounts_classicAnd2022_malformedSkipped() {
        val json = """
        {"context":{"slot":1},"value":[
          {"pubkey":"$usdcAta","account":{"lamports":2039280,"owner":"TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA",
            "data":{"program":"spl-token","parsed":{"info":{
              "isNative":false,"mint":"$usdcMint","owner":"$owner","state":"initialized",
              "tokenAmount":{"amount":"1500000","decimals":6,"uiAmount":1.5,"uiAmountString":"1.5"}
            },"type":"account"},"space":165},"executable":false,"rentEpoch":0}},
          {"pubkey":"SomeToken2022Account1111111111111111111111","account":{"lamports":2039280,"owner":"TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb",
            "data":{"program":"spl-token-2022","parsed":{"info":{
              "isNative":false,"mint":"DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263","owner":"$owner","state":"frozen",
              "tokenAmount":{"amount":"42","decimals":5,"uiAmount":0.00042,"uiAmountString":"0.00042"}
            },"type":"account"},"space":165},"executable":false,"rentEpoch":0}},
          {"pubkey":"BrokenEntry","account":{"lamports":1,"owner":"TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA",
            "data":{"program":"spl-token","parsed":{"info":{},"type":"account"},"space":0},"executable":false,"rentEpoch":0}}
        ]}
        """.trimIndent()
        val accounts = SplTokens.parseTokenAccounts(Json.parseToJsonElement(json))
        assertEquals(2, accounts.size)
        val usdc = accounts[0]
        assertEquals(usdcAta, usdc.address)
        assertEquals(usdcMint, usdc.mint)
        assertEquals(BigInteger("1500000"), usdc.rawAmount)
        assertEquals(6, usdc.decimals)
        assertFalse(usdc.frozen)
        val bonk = accounts[1]
        assertEquals(SolanaPrograms.TOKEN_2022_B58, bonk.tokenProgram)
        assertTrue(bonk.frozen)
    }

    @Test
    fun parseMetadata_readsNameAndSymbol_trimsPadding() {
        val bytes = mutableListOf<Byte>()
        bytes.add(4) // key = MetadataV1
        ByteArray(32) { 1 }.forEach { bytes.add(it) } // update authority
        ByteArray(32) { 2 }.forEach { bytes.add(it) } // mint
        fun pushString(text: String, paddedTo: Int) {
            val raw = text.toByteArray(Charsets.UTF_8)
            val length = maxOf(raw.size, paddedTo)
            bytes.add((length and 0xff).toByte())
            bytes.add(((length ushr 8) and 0xff).toByte())
            bytes.add(0); bytes.add(0)
            raw.forEach { bytes.add(it) }
            repeat(length - raw.size) { bytes.add(0) }
        }
        pushString("USD Coin", 32)
        pushString("USDC", 10)
        val parsed = SplTokens.parseMetadata(bytes.toByteArray())
        assertEquals("USD Coin" to "USDC", parsed)
        assertNull(SplTokens.parseMetadata(ByteArray(10)))
        assertNull(SplTokens.parseMetadata(ByteArray(0)))
    }

    @Test
    fun parseDexPrice_deepestBasePairWins_quoteSideInverts() {
        val baseJson = """
        {"pairs":[
          {"chainId":"solana","liquidity":{"usd":1000},"priceUsd":"0.999",
           "baseToken":{"address":"$usdcMint"},"quoteToken":{"address":"So11111111111111111111111111111111111111112"}},
          {"chainId":"solana","liquidity":{"usd":5000},"priceUsd":"1.001",
           "baseToken":{"address":"$usdcMint"},"quoteToken":{"address":"Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB"}},
          {"chainId":"ethereum","liquidity":{"usd":999999},"priceUsd":"7.77",
           "baseToken":{"address":"$usdcMint"},"quoteToken":{"address":"x"}}
        ]}
        """.trimIndent()
        val root = Json.parseToJsonElement(baseJson) as kotlinx.serialization.json.JsonObject
        assertEquals(BigDecimal("1.001"), SplTokens.parseDexPrice(root, usdcMint))

        // Mint only on the quote side: 1 SOL = 200 USDC (priceNative),
        // SOL (base) = $150 → 1 USDC = 150/200 = $0.75.
        val quoteJson = """
        {"pairs":[
          {"chainId":"solana","liquidity":{"usd":8000},"priceUsd":"150","priceNative":"200",
           "baseToken":{"address":"So11111111111111111111111111111111111111112"},
           "quoteToken":{"address":"$usdcMint"}}
        ]}
        """.trimIndent()
        val quoteRoot = Json.parseToJsonElement(quoteJson) as kotlinx.serialization.json.JsonObject
        assertEquals(0, BigDecimal("0.75").compareTo(SplTokens.parseDexPrice(quoteRoot, usdcMint)))
        assertNull(SplTokens.parseDexPrice(quoteRoot, "NoSuchMint111111111111111111111111111111"))
    }

    @Test
    fun transferChecked_instructionShape() {
        val ownerBytes = Base58.decode(owner)
        val instruction = SplTokens.transferCheckedInstruction(
            source = Base58.decode(usdcAta),
            mint = Base58.decode(usdcMint),
            destination = Base58.decode(usdcAta),
            owner = ownerBytes,
            rawAmount = BigInteger("1500000"),
            decimals = 6,
            tokenProgram = SolanaPrograms.TOKEN,
        )
        assertTrue(instruction.programId.contentEquals(SolanaPrograms.TOKEN))
        // data = [12] ‖ u64 LE amount ‖ decimals
        assertEquals(10, instruction.data.size)
        assertEquals(12, instruction.data[0].toInt())
        assertEquals(0x60.toByte(), instruction.data[1]) // 1500000 = 0x16E360 → LE: 60 E3 16
        assertEquals(0xE3.toByte(), instruction.data[2])
        assertEquals(0x16.toByte(), instruction.data[3])
        assertEquals(6, instruction.data[9].toInt())
        assertEquals(4, instruction.accounts.size)
        assertTrue(instruction.accounts[3].isSigner)
    }

    @Test
    fun createAtaIdempotent_instructionShape() {
        val instruction = SplTokens.createAtaIdempotentInstruction(
            payer = Base58.decode(owner),
            ata = Base58.decode(usdcAta),
            owner = Base58.decode(owner),
            mint = Base58.decode(usdcMint),
            tokenProgram = SolanaPrograms.TOKEN,
        )
        assertTrue(instruction.programId.contentEquals(SolanaPrograms.ASSOCIATED_TOKEN))
        assertArrayEqualsByte(byteArrayOf(1), instruction.data)
        assertEquals(6, instruction.accounts.size)
    }

    private fun assertArrayEqualsByte(expected: ByteArray, actual: ByteArray) {
        assertTrue(expected.contentEquals(actual))
    }
}
