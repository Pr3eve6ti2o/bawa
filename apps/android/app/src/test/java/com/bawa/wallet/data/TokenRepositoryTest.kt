package com.bawa.wallet.data

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** The bundled token export parses and matches the Step 1 counts. */
class TokenRepositoryTest {

    private fun tokens(): TokenRepository =
        TokenRepository.load(File("src/main/assets/registry/tokens.json").readText())

    @Test
    fun exportCountsMatchStep1() {
        val repo = tokens()
        assertEquals(1, repo.version)
        assertEquals(23, repo.allTokens.size)
        assertEquals(11, repo.allTokens.map { it.chain }.toSet().size)
        assertEquals(false, repo.sourceDirty)
    }

    // 1D-F21: a duplicate token key used to be silently dropped by
    // associateBy; load() must fail loudly instead.
    @Test
    fun duplicateTokenKeyFailsLoad() {
        val parsed = Json.parseToJsonElement(
            File("src/main/assets/registry/tokens.json").readText()
        ).jsonObject
        val tokens = parsed["tokens"]!!.jsonArray
        val duplicated = JsonObject(
            parsed + ("tokens" to JsonArray(tokens + tokens[0]))
        )
        try {
            TokenRepository.load(duplicated.toString())
            fail("expected load to reject a duplicate token key")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("Duplicate token keys"))
            assertTrue(e.message!!.contains(tokens[0].jsonObject["tokenKey"]!!.jsonPrimitive.content))
        }
    }

    @Test
    fun usdcOnEthFields() {
        val usdc = tokens().tokenByKey("eth:0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48")
        assertNotNull(usdc)
        usdc!!
        assertEquals("eth", usdc.chain)
        assertEquals("USD Coin", usdc.name)
        assertEquals("USDC", usdc.symbol)
        assertEquals(6, usdc.decimals)
        assertEquals("usd-coin", usdc.coingeckoId)
        assertEquals("coingecko", usdc.priceSource)
        assertEquals("dexscreener", usdc.priceFallback)
    }

    @Test
    fun tokensForChainCounts() {
        val repo = tokens()
        assertEquals(7, repo.tokensForChain("eth").size)
        assertEquals(2, repo.tokensForChain("arb").size)
        assertEquals(2, repo.tokensForChain("sol").size)
        assertEquals(1, repo.tokensForChain("ton").size)
        assertTrue(repo.tokensForChain("no-such-chain").isEmpty())
    }

    @Test
    fun everyTokenHasContractAndCoingeckoId() {
        for (token in tokens().allTokens) {
            assertTrue("no contract for ${token.tokenKey}", token.contract.isNotEmpty())
            // CoinGecko ids are optional in the schema (L-14), but
            // every token in the current export carries one — a future
            // export that drops one must update this test deliberately,
            // not silently.
            assertTrue(
                "no coingecko id for ${token.tokenKey}",
                token.coingeckoId?.isNotEmpty() == true
            )
            // Canonical identity (validate-registry contractIdentity):
            // hex contracts fold to lowercase, base58 contracts
            // (Solana mints, TRON) stay exact, and the TON friendly
            // address canonicalises to its raw workchain:hash form.
            val expectedKey = when {
                token.chain == "ton" ->
                    "ton:0:b113a994b5024a16719f69139328eb759596c38a25f59028b146fecdc3621dfe"
                token.contract.startsWith("0x") ->
                    "${token.chain}:${token.contract.lowercase()}"
                else -> "${token.chain}:${token.contract}"
            }
            assertEquals(expectedKey, token.tokenKey)
        }
    }
}
