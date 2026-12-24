package com.bawa.wallet.nft

import com.bawa.wallet.R
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.ui.screens.NftNoticePart
import com.bawa.wallet.ui.screens.filterNftCollections
import com.bawa.wallet.ui.screens.nftCountLabel
import com.bawa.wallet.ui.screens.nftOverflowTag
import com.bawa.wallet.ui.screens.nftPartialNotice
import com.bawa.wallet.ui.screens.nftCoverageDetails
import com.bawa.wallet.ui.screens.nftTileKey
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * RETEST10H NFT batch: VA-28/29/30 + SA-05/09/20/32 pins.
 * Pagination bounds, OpenSea parse (dedupe/traits/slug),
 * tile identity keys, the one partial-failure line, partial
 * count labels, image-fallback naming, and the SA-04 search
 * regression (search finds the name printed on the tile).
 */
class NftRetest10hTest {

    private val owner = "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045"
    private val contract = "0x1111111111111111111111111111111111111111"

    private fun item(
        chainId: Long = 1,
        contract: String = this.contract,
        tokenId: String = "7",
        name: String? = "Seal #7",
        collectionName: String? = "Harbour Seals",
    ) = NftItem(
        chainId = chainId, contract = contract, tokenId = tokenId,
        name = name, imageUrl = null, collectionName = collectionName,
        collectionSymbol = null, tokenType = "ERC-721",
        description = null, attributes = emptyList(),
    )

    private fun openSeaPage(ids: List<String>, next: String? = null): JsonObject {
        val nfts = ids.joinToString(",") { id ->
            """{"contract":"$contract","identifier":"$id","name":"Thing $id",""" +
                """"collection":"harbour-seals","token_standard":"erc721"}"""
        }
        val nextJson = next?.let { ""","next":"$it"""" } ?: ""","next":null"""
        return Json.parseToJsonElement("""{"nfts":[$nfts]$nextJson}""").jsonObject
    }

    private fun blockscoutPage(ids: List<String>, next: String? = null): JsonObject {
        val items = ids.joinToString(",") { id ->
            """{"id":"$id","token":{"address_hash":"$contract","name":"Coll",""" +
                """"symbol":"C","type":"ERC-721"},"metadata":{"name":"Item $id"}}"""
        }
        val nextJson = next?.let { ""","next_page_params":{"cursor":"$it"}""" } ?: ""
        return Json.parseToJsonElement("""{"items":[$items]$nextJson}""").jsonObject
    }

    // ---------- SA-05: OpenSea cursor pagination ----------

    @Test
    fun openSeaFollowsNextCursorAndDedupesAcrossPages() = runBlocking {
        val urls = mutableListOf<String>()
        val pages = ArrayDeque(
            listOf(
                openSeaPage(listOf("1", "2"), next = "cur sor+1"),
                // Page 2 repeats token 2 (indexer overlap).
                openSeaPage(listOf("2", "3")),
            ),
        )
        val service = NftService(
            openSeaKey = { "test-key" },
            openSeaGet = { url, _ -> urls += url; pages.removeFirst() },
            getJson = { throw AssertionError("Blockscout must not be tried") },
        )
        val gallery = service.fetchGallery(Chain.BASE, owner)
        assertEquals(listOf("1", "2", "3"), gallery.items.map { it.tokenId })
        assertFalse(gallery.truncated)
        assertEquals(2, urls.size)
        // The cursor rides URL-encoded, never raw.
        assertTrue(urls[1].contains("next=cur+sor%2B1"))
    }

    @Test
    fun openSeaStopsAtPageBoundAndReportsTruncated() = runBlocking {
        var calls = 0
        val service = NftService(
            openSeaKey = { "test-key" },
            openSeaGet = { _, _ ->
                calls++
                openSeaPage(listOf("$calls"), next = "cursor-$calls")
            },
            getJson = { throw AssertionError("Blockscout must not be tried") },
        )
        val gallery = service.fetchGallery(Chain.BASE, owner)
        assertEquals(NftService.MAX_PAGES, calls)
        assertEquals(NftService.MAX_PAGES, gallery.items.size)
        assertTrue(gallery.truncated)
    }

    @Test
    fun openSeaLaterPageFailureReturnsPartialTruncated() = runBlocking {
        var calls = 0
        val service = NftService(
            openSeaKey = { "test-key" },
            openSeaGet = { _, _ ->
                calls++
                if (calls == 1) {
                    openSeaPage(listOf("1"), next = "c1")
                } else {
                    throw IllegalStateException("OpenSea HTTP 500")
                }
            },
            getJson = { throw AssertionError("Blockscout must not be tried") },
        )
        val gallery = service.fetchGallery(Chain.BASE, owner)
        assertEquals(listOf("1"), gallery.items.map { it.tokenId })
        assertTrue(gallery.truncated)
    }

    @Test
    fun openSeaRepeatedCursorStopsTruncated() = runBlocking {
        val service = NftService(
            openSeaKey = { "test-key" },
            openSeaGet = { _, _ -> openSeaPage(listOf("1"), next = "same") },
            getJson = { throw AssertionError("Blockscout must not be tried") },
        )
        val gallery = service.fetchGallery(Chain.BASE, owner)
        assertEquals(1, gallery.items.size)
        assertTrue(gallery.truncated)
    }

    // ---------- SA-05: Blockscout page bound ----------

    @Test
    fun blockscoutFollowsPagesToBoundThenTruncated() = runBlocking {
        var calls = 0
        val service = NftService(
            mintOpenSeaKey = { throw IllegalStateException("mint offline") },
            routescanGet = { throw IllegalStateException("rs offline") },
            getJson = {
                calls++
                blockscoutPage(listOf("$calls"), next = "c$calls")
            },
        )
        val gallery = service.fetchGallery(Chain.ETHEREUM, owner)
        assertEquals(NftService.MAX_PAGES, calls)
        assertTrue(gallery.truncated)
    }

    @Test
    fun blockscoutExhaustedPagesAreNotTruncated() = runBlocking {
        val pages = ArrayDeque(
            listOf(
                blockscoutPage(listOf("1"), next = "c1"),
                blockscoutPage(listOf("2")),
            ),
        )
        val service = NftService(
            mintOpenSeaKey = { throw IllegalStateException("mint offline") },
            routescanGet = { throw IllegalStateException("rs offline") },
        ) { pages.removeFirst() }
        val gallery = service.fetchGallery(Chain.ETHEREUM, owner)
        assertEquals(listOf("1", "2"), gallery.items.map { it.tokenId })
        assertFalse(gallery.truncated)
    }

    @Test
    fun blockscoutItemCapTruncatesHonestly() = runBlocking {
        val ids = (1..(NftService.MAX_ITEMS + 1)).map { "$it" }
        val service = NftService(
            mintOpenSeaKey = { throw IllegalStateException("mint offline") },
            routescanGet = { throw IllegalStateException("rs offline") },
        ) { blockscoutPage(ids) }
        val gallery = service.fetchGallery(Chain.ETHEREUM, owner)
        assertEquals(NftService.MAX_ITEMS, gallery.items.size)
        assertTrue(gallery.truncated)
    }

    // ---------- SA-32: OpenSea parse ----------

    @Test
    fun parseOpenSeaDedupesTraitsAndPrettifiesSlug() {
        val root = Json.parseToJsonElement(
            """{"nfts":[
              {"contract":"0xABC0000000000000000000000000000000000001","identifier":"7",
               "name":"Ape #7","collection":"bored-ape_yacht-club",
               "token_standard":"erc721","animation_url":"https://example.com/7.mp4",
               "traits":[{"trait_type":"Fur","value":"Gold"},
                         {"trait_type":"Level","value":3},
                         {"trait_type":"","value":"dropped"}]},
              {"contract":"0xabc0000000000000000000000000000000000001","identifier":"7",
               "name":"Duplicate","collection":"bored-ape_yacht-club",
               "token_standard":"erc721"}
            ]}""",
        ).jsonObject
        val items = NftService.parseOpenSea(root, 8453L)
        assertEquals(1, items.size)
        assertEquals("Bored Ape Yacht Club", items[0].collectionName)
        assertEquals(
            listOf(NftAttribute("Fur", "Gold"), NftAttribute("Level", "3")),
            items[0].attributes,
        )
        assertEquals("https://example.com/7.mp4", items[0].animationUrl)
    }

    @Test
    fun parseOpenSeaObjectCollectionAndBlankName() {
        val root = Json.parseToJsonElement(
            """{"nfts":[{"contract":"$contract","identifier":"9","name":"  ",
              "collection":{"name":"Real Name","slug":"real-name"},
              "token_standard":"erc1155","quantity":"2",
              "attributes":[{"trait_type":"Bg","value":"Blue"}]}]}""",
        ).jsonObject
        val items = NftService.parseOpenSea(root, 137L)
        assertEquals(1, items.size)
        assertEquals("Real Name", items[0].collectionName)
        assertNull(items[0].name)
        assertEquals("Real Name #9", items[0].displayName)
        assertEquals(listOf(NftAttribute("Bg", "Blue")), items[0].attributes)
    }

    @Test
    fun prettifyCollectionSlugShapes() {
        assertEquals("Harbour Seals", NftService.prettifyCollectionSlug("harbour-seals"))
        assertEquals("Things", NftService.prettifyCollectionSlug("things"))
        assertEquals("A B C", NftService.prettifyCollectionSlug("a--b__c"))
        assertNull(NftService.prettifyCollectionSlug("  "))
        assertNull(NftService.prettifyCollectionSlug(null))
    }

    @Test
    fun groupTakesFirstStatedCollectionFacts() {
        val blankFirst = item(tokenId = "1", collectionName = "  ")
            .copy(tokenType = null)
        val stated = item(tokenId = "2", collectionName = "Harbour Seals")
        val groups = NftService.group(listOf(blankFirst, stated))
        assertEquals(1, groups.size)
        assertEquals("Harbour Seals", groups[0].name)
        assertEquals("ERC-721", groups[0].tokenType)
    }

    // ---------- SA-20: tile identity keys ----------

    @Test
    fun tileKeyAndOverflowTagAreUniquePerChainContractToken() {
        val eth = item(chainId = 1)
        val base = item(chainId = 8453)
        val otherContract = item(
            contract = "0x2222222222222222222222222222222222222222",
        )
        assertEquals("1:$contract:7", nftTileKey(eth))
        assertEquals("nft-overflow-1:$contract:7", nftOverflowTag(eth))
        assertTrue(nftTileKey(eth) != nftTileKey(base))
        assertTrue(nftOverflowTag(eth) != nftOverflowTag(otherContract))
        // Contract case never splits one NFT into two keys.
        assertEquals(
            nftTileKey(eth),
            nftTileKey(item(contract = contract.uppercase())),
        )
    }

    // ---------- VA-28 / SA-05: partial line + count label ----------

    @Test
    fun partialNoticeIsOneQuietLine() {
        // REDO C7: exactly one quiet part; pending = checking.
        assertNull(nftPartialNotice(pending = 0, failed = 0, unavailable = 0, truncated = false))
        assertEquals(
            listOf(NftNoticePart.Text(R.string.collectibles_notice_some_couldnt_load)),
            nftPartialNotice(pending = 0, failed = 2, unavailable = 0, truncated = false),
        )
        assertEquals(
            listOf(NftNoticePart.Text(R.string.common_checking)),
            nftPartialNotice(pending = 3, failed = 0, unavailable = 1, truncated = true,
                degradedNames = listOf("Ethereum")),
        )
        assertTrue(nftCoverageDetails(emptyList(), emptyList(), listOf("Ethereum"), emptyList()).any { it.contains("Ethereum") })
    }

    @Test
    fun countLabelMarksPartialTotals() {
        assertEquals("12", nftCountLabel(12, partial = false))
        assertEquals("12+", nftCountLabel(12, partial = true))
    }

    // ---------- VA-28: image fallback naming ----------

    @Test
    fun fallbackIsCollectionInitialAndName() {
        val named = item(name = "Seal #7", collectionName = "Harbour Seals")
        assertEquals("Harbour Seals", NftMediaPolicy.fallbackLabel(named))
        assertEquals("H", NftMediaPolicy.fallbackInitial(named))
        val unnamedCollection = item(name = "Seal #7", collectionName = null)
        assertEquals("Seal #7", NftMediaPolicy.fallbackLabel(unnamedCollection))
        assertEquals("S", NftMediaPolicy.fallbackInitial(unnamedCollection))
        val nothing = item(name = null, collectionName = "  ", tokenId = "9")
        assertEquals("Collectible #9", NftMediaPolicy.fallbackLabel(nothing))
        assertEquals("C", NftMediaPolicy.fallbackInitial(nothing))
    }

    // ---------- SA-04 regression: search finds the tile name ----------

    @Test
    fun searchMatchesItemNameAndContract() {
        val seals = NftCollection(
            contract = contract, name = "Harbour Seals", symbol = null,
            tokenType = "ERC-721",
            items = listOf(
                item(tokenId = "7", name = "Seal #7"),
                item(tokenId = "8", name = "Walrus #8"),
            ),
            chainId = 1,
        )
        val byTileName = filterNftCollections(listOf(seals), "walrus")
        assertEquals(1, byTileName.size)
        assertEquals(listOf("8"), byTileName[0].items.map { it.tokenId })
        val byContract = filterNftCollections(listOf(seals), contract.take(10))
        assertEquals(1, byContract.size)
        assertEquals(2, byContract[0].items.size)
    }
}
