package com.bawa.wallet.nft

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Hex
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** B26: NFT parsing, media resolution, grouping, transfer calldata. */
class NftServiceTest {

    private fun fixture(): kotlinx.serialization.json.JsonObject {
        val text = javaClass.getResourceAsStream("/blockscout-nft-vitalik.json")!!
            .readBytes().toString(Charsets.UTF_8)
        return Json.parseToJsonElement(text).jsonObject
    }

    @Test
    fun parseRealBlockscoutPage() {
        val items = NftService.parse(fixture(), chainId = 1)
        assertEquals(2, items.size)
        val wei = items[0]
        assertEquals("Wei Name Service", wei.collectionName)
        assertEquals("WEI", wei.collectionSymbol)
        assertEquals("ERC-721", wei.tokenType)
        assertTrue(wei.isErc721)
        assertEquals("vitalik.wei", wei.name)
        assertEquals("vitalik.wei", wei.displayName)
        assertEquals(1, wei.attributes.size)
        assertEquals("Expires", wei.attributes[0].traitType)
        // The 77-digit token id shortens to its last 8 digits.
        assertTrue(wei.shortId.startsWith("…"))
        assertEquals(9, wei.shortId.length)
        val namefi = items[1]
        assertEquals("NamefiNFT", namefi.collectionName)
        assertTrue(namefi.imageUrl!!.startsWith("https://"))
    }

    @Test
    fun parseSkipsNullTokenItems() {
        // Live pages include items whose token is JSON null
        // (unindexed contracts) — they must degrade, not throw.
        val page = Json.parseToJsonElement(
            """{"items": [{"id": "5", "token": null, "metadata": null}]}""",
        ).jsonObject
        assertEquals(0, NftService.parse(page, 1).size)
    }

    @Test
    fun parseEmptyAndMalformedPages() {
        val empty = Json.parseToJsonElement("""{"items": []}""").jsonObject
        assertEquals(0, NftService.parse(empty, 1).size)
        // Batch4: missing items array is a shape failure,
        // never a complete empty gallery.
        val noItems = Json.parseToJsonElement("""{}""").jsonObject
        val error = runCatching { NftService.parse(noItems, 1) }
            .exceptionOrNull()
        assertTrue(error is NftShapeException)
    }

    @Test
    fun groupByCollectionLargestFirst() {
        val items = NftService.parse(fixture(), 1)
        val extra = items[1].copy(tokenId = "999")
        val groups = NftService.group(items + extra)
        assertEquals(2, groups.size)
        assertEquals("NamefiNFT", groups[0].name)
        assertEquals(2, groups[0].items.size)
        assertEquals("Wei Name Service", groups[1].name)
    }

    @Test
    fun mediaResolution() {
        assertEquals(
            "https://ipfs.io/ipfs/QmV4s7NMmDh64Z2GkDPAFnRL7w4uLhkCwM5jGJ3xK2yZ/1.png",
            NftMedia.resolve("ipfs://QmV4s7NMmDh64Z2GkDPAFnRL7w4uLhkCwM5jGJ3xK2yZ/1.png"),
        )
        assertEquals(
            "https://ipfs.io/ipfs/QmV4s7",
            NftMedia.resolve("ipfs://ipfs/QmV4s7"),
        )
        assertEquals("https://example.com/a.png", NftMedia.resolve("https://example.com/a.png"))
        assertNull(NftMedia.resolve(null))
        assertNull(NftMedia.resolve("  "))
    }

    @Test
    fun transferCalldataShape() {
        val from = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
        val to = "0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266"
        val data = NftTransfer.safeTransferFromData(from, to, "42")
        val hex = Hex.bytesToHex(data)
        assertTrue(hex.startsWith("0x42842e0e"))
        assertEquals(4 + 96, data.size)
        assertTrue(hex.contains("f278cf59f82edcf871d630f28ecc8056f25c1cdb"))
        assertTrue(hex.contains("f39fd6e51aad88f6f4ce6ab8827279cfffb92266"))
        assertTrue(hex.endsWith("2a".padStart(64, '0')))
        // Huge token IDs (77 digits, as real collections use) encode fully.
        val huge = "34454361969670104802583458346517400542074712368450903800518897101070583190115"
        val hugeData = NftTransfer.safeTransferFromData(from, to, huge)
        assertEquals(100, hugeData.size)
    }

    @Test
    fun parseAnimationUrlFromFixtureShape() {
        // G20: the real Blockscout shape carries animation_url
        // at the item top level (null in the shipped fixture);
        // metadata is the fallback. Both parse, top level wins.
        val topLevel = Json.parseToJsonElement(
            """{"items": [{"id": "9", "animation_url": "https://example.com/9.mp4",
              "token": {"address_hash": "0x1111111111111111111111111111111111111111",
              "name": "Anims", "symbol": "ANM", "type": "ERC-721"},
              "metadata": {"name": "Anim #9", "animation_url": "https://example.com/other.mp4"}}]}""",
        ).jsonObject
        val parsedTop = NftService.parse(topLevel, 1)
        assertEquals(1, parsedTop.size)
        assertEquals("https://example.com/9.mp4", parsedTop[0].animationUrl)

        val metadataOnly = Json.parseToJsonElement(
            """{"items": [{"id": "10", "animation_url": null,
              "token": {"address_hash": "0x1111111111111111111111111111111111111111",
              "name": "Anims", "symbol": "ANM", "type": "ERC-721"},
              "metadata": {"name": "Anim #10", "animation_url": "ipfs://QmV4s7/10.mp4"}}]}""",
        ).jsonObject
        val parsedMeta = NftService.parse(metadataOnly, 1)
        assertEquals("https://ipfs.io/ipfs/QmV4s7/10.mp4", parsedMeta[0].animationUrl)

        // The shipped fixture's items carry animation_url: null.
        assertTrue(NftService.parse(fixture(), 1).all { it.animationUrl == null })
    }

    @Test
    fun fetchRejectsChainsWithoutBlockscout() = runBlocking {
        // RETEST10H: Avalanche gained OpenSea+Routescan legs;
        // Linea still has no route at all — unavailable, and
        // no network is touched proving it.
        val service = NftService()
        val error = runCatching {
            service.fetchGallery(Chain.LINEA, "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb")
        }.exceptionOrNull()
        assertNotNull(error)
        assertTrue(error is NftUnavailableException)
        assertTrue(error!!.message!!.contains("available"))
    }

    @Test
    fun groupKeepsTheSameContractOnTwoChainsSeparate() {
        // AUD-079: grouping keyed on the contract alone
        // merged one address's collections across chains.
        val items = NftService.parse(fixture(), 1)
        val onBase = items.map { it.copy(chainId = 8453) }
        val groups = NftService.group(items + onBase)
        assertEquals(4, groups.size)
        assertTrue(groups.all { g -> g.items.all { it.chainId == g.chainId } })
    }

    @Test
    fun transferDataRejectsOverlongAddresses() {
        // AUD-078: a >20-byte "address" used to pass through
        // unpadded into malformed calldata.
        try {
            NftTransfer.safeTransferFromData(
                "0x1234567890abcdef1234567890abcdef1234567890abcdef12",
                "0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266", "42",
            )
            fail("an over-long address must be refused")
        } catch (expected: IllegalArgumentException) {
            // refused by shape, as required
        }
    }
}
