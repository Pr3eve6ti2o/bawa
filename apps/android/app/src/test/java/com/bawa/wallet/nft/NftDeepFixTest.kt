package com.bawa.wallet.nft

import com.bawa.wallet.chains.Chain
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DEEP-FIX nft pins: DL-144 (page de-duplication), DL-145
 * (blank collection name), DL-146 (media resolution and
 * classification), DL-148 (hide-rule normalisation).
 */
class NftDeepFixTest {

    private fun page(ids: List<String>, next: String? = null): kotlinx.serialization.json.JsonObject {
        val items = ids.joinToString(",") { id ->
            """{"id": "$id", "token": {"address_hash": "0x1111111111111111111111111111111111111111",
               "name": "Coll", "symbol": "C", "type": "ERC-721"}, "metadata": {"name": "Item $id"}}"""
        }
        val nextJson = next?.let { """, "next_page_params": {"cursor": "$it"}""" } ?: ""
        return Json.parseToJsonElement("""{"items": [$items]$nextJson}""").jsonObject
    }

    @Test
    fun repeatedPageItemsAreDeduplicated() = runBlocking {
        val pages = ArrayDeque(listOf(page(listOf("1", "2"), next = "a"), page(listOf("1", "2", "3"))))
        val service = NftService(
            mintOpenSeaKey = { throw IllegalStateException("mint offline") },
            routescanGet = { throw IllegalStateException("rs offline") },
        ) { pages.removeFirst() }
        val gallery = service.fetchGallery(Chain.ETHEREUM, "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045")
        assertEquals(listOf("1", "2", "3"), gallery.items.map { it.tokenId })
    }

    @Test
    fun blankCollectionNameFallsBackWithoutLeadingSpace() {
        val item = NftItem(
            chainId = 1, contract = "0x1111111111111111111111111111111111111111",
            tokenId = "7", name = null, imageUrl = null, collectionName = "  ",
            collectionSymbol = null, tokenType = "ERC-721", description = null,
            attributes = emptyList(),
        )
        assertEquals("Collectible #7", item.displayName)
    }

    @Test
    fun mediaResolutionHandlesSchemesAndEncoding() {
        assertEquals(
            "https://ipfs.io/ipfs/QmHash/a%20b.png",
            NftMedia.resolve("IPFS://QmHash/a b.png"),
        )
        assertEquals(
            "https://arweave.net/abc123",
            NftMedia.resolve("ar://abc123"),
        )
        assertEquals(
            NftMediaState.UNSUPPORTED,
            NftMediaPolicy.classify("https://example.com/image%2Esvg"),
        )
        assertEquals(
            NftMediaState.REMOTE,
            NftMediaPolicy.classify("https://example.com/image.png"),
        )
    }

    @Test
    fun hideRuleEncodingNormalisesCaseAndWhitespace() {
        val key = NftHideKey(1L, "0xABC0000000000000000000000000000000000001", " 42 ")
        val encoded = NftHideRules.encode(setOf(key))
        assertTrue(encoded.contains("0xabc0000000000000000000000000000000000001|42"))
        val decoded = NftHideRules.decode("1|0xABC0000000000000000000000000000000000001| 42 ")
        assertEquals("42", decoded.single().tokenId)
        assertEquals("0xabc0000000000000000000000000000000000001", decoded.single().contract)
    }
}
