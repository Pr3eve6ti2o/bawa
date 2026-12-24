package com.bawa.wallet.nft

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/**
 * Connect3h NFT marketplace: parsers against the live shapes
 * measured 19 Dec 2026 (OpenSea listings docs/SDK shape,
 * Magic Eden v2 live page, TON Center v3 live pages), price
 * formatting, buy-URL allowlist, leg fail-soft.
 */
class NftMarketplaceTest {

    private fun obj(json: String) =
        Json.parseToJsonElement(json).jsonObject

    @Test
    fun priceFormattingIsExactAndNeverZero() {
        assertEquals(
            "5.324 SOL",
            NftMarketplacePolicy.formatPrice(
                BigInteger("5324000000"), 9, "SOL",
            ),
        )
        assertEquals(
            "0.0002 ETH",
            NftMarketplacePolicy.formatPrice(
                BigInteger("200000000000000"), 18, "ETH",
            ),
        )
        assertEquals(
            "0.00001 ETH",
            NftMarketplacePolicy.formatPrice(
                BigInteger("10000000000000"), 18, "ETH",
            ),
        )
        assertEquals(
            "30000 TON",
            NftMarketplacePolicy.formatPrice(
                BigInteger("30000000000000"), 9, "TON",
            ),
        )
        assertEquals(
            "0.000000000000000001 ETH",
            NftMarketplacePolicy.formatPrice(
                BigInteger.ONE, 18, "ETH",
            ),
        )
        assertEquals(
            "1.5 ETH",
            NftMarketplacePolicy.formatPrice(
                BigInteger("1500000000000000000"), 18, "ETH",
            ),
        )
    }

    @Test
    fun buyUrlAllowlistRejectsPhishingShapes() {
        assertTrue(
            NftMarketplacePolicy.allowedBuyUrl(
                "https://opensea.io/item/ethereum/0xabc/1",
            ),
        )
        assertTrue(
            NftMarketplacePolicy.allowedBuyUrl(
                "https://getgems.io/nft/EQabc",
            ),
        )
        assertFalse(
            NftMarketplacePolicy.allowedBuyUrl(
                "https://opensea.io@evil.example/item",
            ),
        )
        assertFalse(
            NftMarketplacePolicy.allowedBuyUrl(
                "http://opensea.io/item/ethereum/0xabc/1",
            ),
        )
        assertFalse(
            NftMarketplacePolicy.allowedBuyUrl(
                "https://opensea.io.evil.example/item",
            ),
        )
        assertFalse(NftMarketplacePolicy.allowedBuyUrl("wc:abc"))
        assertFalse(
            NftMarketplacePolicy.allowedBuyUrl(
                "https://opensea.io:8443/item/ethereum/0xabc/1",
            ),
        )
        assertFalse(
            NftMarketplacePolicy.allowedBuyUrl(
                "https://opensea.io/item/ethereum/0xabc/1#buy",
            ),
        )
    }

    @Test
    fun openSeaListingsParseSortAndDropBundles() {
        val root = obj(
            """
            {"listings":[
              {"status":"ACTIVE","chain":"ethereum",
               "price":{"current":{"value":"2000000000000000000","decimals":18,"currency":"ETH"}},
               "protocol_data":{"parameters":{"offerer":"0x1111111111111111111111111111111111111111",
                 "offer":[{"itemType":2,"token":"0xBC4CA0EdA7647A8aB7C2061c2E118A18a936f13D","identifierOrCriteria":"42"}]}}},
              {"status":"ACTIVE","chain":"ethereum",
               "price":{"current":{"value":"1000000000000000000","decimals":18,"currency":"ETH"}},
               "protocol_data":{"parameters":{"offerer":"0x2222222222222222222222222222222222222222",
                 "offer":[{"itemType":2,"token":"0xBC4CA0EdA7647A8aB7C2061c2E118A18a936f13D","identifierOrCriteria":"7"}]}}},
              {"status":"ACTIVE",
               "price":{"current":{"value":"1","decimals":18,"currency":"ETH"}},
               "protocol_data":{"parameters":{"offerer":"0x3333333333333333333333333333333333333333",
                 "offer":[{"itemType":4,"token":"0xBC4CA0EdA7647A8aB7C2061c2E118A18a936f13D","identifierOrCriteria":"9"}]}}},
              {"status":"ACTIVE","chain":"base",
               "price":{"current":{"value":"1","decimals":18,"currency":"ETH"}},
               "protocol_data":{"parameters":{"offerer":"0x5555555555555555555555555555555555555555",
                 "offer":[{"itemType":2,"token":"0xBC4CA0EdA7647A8aB7C2061c2E118A18a936f13D","identifierOrCriteria":"11"}]}}},
              {"status":"ACTIVE","chain":"ethereum",
               "price":{"current":{"value":"1","decimals":18,"currency":"ETH"}},
               "protocol_data":{"parameters":{"offerer":"0x6666666666666666666666666666666666666666",
                 "offer":[{"token":"0xBC4CA0EdA7647A8aB7C2061c2E118A18a936f13D","identifierOrCriteria":"12"}]}}},
              {"status":"EXPIRED",
               "price":{"current":{"value":"1","decimals":18,"currency":"ETH"}},
               "protocol_data":{"parameters":{"offerer":"0x4444444444444444444444444444444444444444",
                 "offer":[{"itemType":2,"token":"0xBC4CA0EdA7647A8aB7C2061c2E118A18a936f13D","identifierOrCriteria":"10"}]}}}
            ],"next":null}
            """.trimIndent(),
        )
        val listings = NftMarketplaceService.parseOpenSeaListings(
            root,
            NftMarketplaceService.OPENSEA_COLLECTIONS.first(),
        )
        assertEquals(2, listings.size)
        assertEquals("7", listings[0].tokenId)
        assertEquals("1 ETH", listings[0].priceText)
        assertTrue(listings[0].canConnectInApp)
        assertEquals(
            "https://opensea.io/item/ethereum/" +
                "0xBC4CA0EdA7647A8aB7C2061c2E118A18a936f13D/7",
            listings[0].buyUrl,
        )
        assertEquals(
            "https://rarible.com/token/" +
                "0xBC4CA0EdA7647A8aB7C2061c2E118A18a936f13D:7",
            listings[0].altBuyUrl,
        )
    }

    @Test
    fun openSeaMetadataJoin() {
        val listing = MarketListing(
            marketplace = Marketplace.OPENSEA, chainId = 1,
            chainName = "Ethereum", name = "Azuki #1",
            collectionName = "Azuki", imageUrl = null,
            priceText = "1 ETH", contract = "0xabc", tokenId = "1",
            seller = null, buyUrl = "https://opensea.io/item/ethereum/0xabc/1",
            canConnectInApp = true,
        )
        val joined = NftMarketplaceService.applyOpenSeaMetadata(
            listing,
            obj(
                """{"nft":{"name":"Azuki #1","image_url":"ipfs://QmX/1.png",
                   "description":"d","traits":[{"trait_type":"Hair","value":"Pink"}]}}""",
            ),
        )
        assertEquals("https://ipfs.io/ipfs/QmX/1.png", joined.imageUrl)
        assertEquals(1, joined.attributes.size)
        assertEquals("Pink", joined.attributes[0].value)
    }

    @Test
    fun magicEdenListingsParseLiveShape() {
        val root = Json.parseToJsonElement(
            """
            [{"tokenMint":"9zZG2DqMLzqx1fumuQSqk6rTWnPJ3SEZY2GSSSUzZ4iR",
              "seller":"FRcfhfbffT6qyHwQRWAJAK2PoiEQS9AEgURtXrbYexUB",
              "price":5.324,
              "priceInfo":{"solPrice":{"rawAmount":"5324000000","decimals":9}},
              "token":{"name":"Okay Bear #687","collectionName":"Okay Bears",
                "image":"https://arweave.net/abc",
                "attributes":[{"trait_type":"Fur","value":"Tan"}]}}]
            """.trimIndent(),
        )
        val listings = NftMarketplaceService.parseMagicEdenListings(root)
        assertEquals(1, listings.size)
        assertEquals("Okay Bear #687", listings[0].name)
        assertEquals("5.324 SOL", listings[0].priceText)
        assertFalse(listings[0].canConnectInApp)
        assertEquals(
            "https://magiceden.io/item-details/" +
                "9zZG2DqMLzqx1fumuQSqk6rTWnPJ3SEZY2GSSSUzZ4iR",
            listings[0].buyUrl,
        )
    }

    @Test
    fun tonOnSaleFilterAndSalesParse() {
        val items = obj(
            """
            {"nft_items":[
              {"address":"0:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","on_sale":true,"sale_contract_address":"0:bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
               "content":{"uri":"https://s.getgems.io/nft/c/x/1/meta.json"}},
              {"address":"0:cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc","on_sale":false},
              {"address":"0:dddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd","on_sale":true}
            ]}
            """.trimIndent(),
        )
        assertEquals(
            1, NftMarketplaceService.tonOnSaleItems(items).size,
        )
        val sales = NftMarketplaceService.parseTonSales(
            obj(
                """
                {"nft_sales":[
                  {"type":"getgems_sale","nft_address":"0:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                   "nft_owner_address":"0:eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
                   "details":{"is_complete":false,"full_price":"2500000000"}},
                  {"type":"getgems_sale","nft_address":"0:ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff",
                   "details":{"is_complete":true,"full_price":"1"}}
                ],
                 "address_book":{"0:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa":{"user_friendly":"EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c"}}}
                """.trimIndent(),
            ),
        )
        assertEquals(1, sales.size)
        assertEquals(BigInteger("2500000000"), sales["0:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"]?.priceNano)
        val listing = NftMarketplaceService.parseTonListing(
            "0:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", sales.getValue("0:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"),
            obj("""{"name":"Cake #1","image":"https://s.getgems.io/x.png"}"""),
        )
        assertEquals("2.5 TON", listing?.priceText)
        assertEquals(
            "https://getgems.io/nft/" +
                "EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c",
            listing?.buyUrl,
        )
        assertFalse(listing!!.canConnectInApp)
        // No art / no name / bad friendly address: not shown.
        assertNull(
            NftMarketplaceService.parseTonListing(
                "0:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", sales.getValue("0:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"),
                obj("""{"name":"Cake #1"}"""),
            ),
        )
    }

    @Test
    fun fetchIsFailSoftPerLegAndInterleaves() = runBlocking {
        val service = NftMarketplaceService(
            openSeaJson = { throw IllegalStateException("down") },
            getJson = { url ->
                when {
                    url.contains("magiceden") -> Json.parseToJsonElement(
                        """[{"tokenMint":"9zZG2DqMLzqx1fumuQSqk6rTWnPJ3SEZY2GSSSUzZ4iR",
                            "seller":"s","priceInfo":{"solPrice":{"rawAmount":"1000000000"}},
                            "token":{"name":"Okay Bear #1","collectionName":"Okay Bears",
                            "image":"https://arweave.net/a"}}]""",
                    )
                    else -> throw IllegalStateException("down")
                }
            },
        )
        val result = service.fetchListings()
        assertEquals(1, result.listings.size)
        assertEquals(Marketplace.MAGIC_EDEN, result.listings[0].marketplace)
        assertTrue(Marketplace.OPENSEA in result.failed)
        assertTrue(Marketplace.GETGEMS in result.failed)
    }

    @Test
    fun tonSales429IsRetriedOnce() = runBlocking {
        // Live 19 Dec: TON Center keyless burst -> sales 429
        // emptied the whole Getgems leg. One paced retry.
        var salesCalls = 0
        val service = NftMarketplaceService(
            openSeaJson = { throw IllegalStateException("down") },
            getJson = { url ->
                when {
                    url.contains("nft/items") ->
                        Json.parseToJsonElement(
                            """{"nft_items":[{"address":"0:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","on_sale":true,"sale_contract_address":"0:bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb","content":{"uri":"https://s.getgems.io/nft/c/x/1/meta.json"}}]}""",
                        )
                    url.contains("nft/sales") -> {
                        salesCalls++
                        if (salesCalls == 1) {
                            throw NftHttpException(
                                429, 1L, "NFT marketplace HTTP 429",
                            )
                        }
                        Json.parseToJsonElement(
                            """{"nft_sales":[{"nft_address":"0:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","details":{"is_complete":false,"full_price":"2500000000"}}],"address_book":{"0:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa":{"user_friendly":"EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c"}}}""",
                        )
                    }
                    url.contains("meta.json") ->
                        Json.parseToJsonElement(
                            """{"name":"Cake #1","image":"https://s.getgems.io/x.png"}""",
                        )
                    else -> throw IllegalStateException("down")
                }
            },
        )
        val result = service.fetchListings()
        assertEquals(2, salesCalls)
        assertEquals(
            listOf("2.5 TON"),
            result.listings.map { it.priceText },
        )
        assertFalse(Marketplace.GETGEMS in result.failed)
    }

    @Test
    fun searchFilterMatchesTileFacts() {
        val listing = MarketListing(
            marketplace = Marketplace.GETGEMS, chainId = -17,
            chainName = "TON", name = "Cake #1",
            collectionName = null, imageUrl = null,
            priceText = "2.5 TON", contract = "EQabc", tokenId = "0:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
            seller = null, buyUrl = "https://getgems.io/nft/EQabc",
            canConnectInApp = false,
        )
        assertEquals(
            1, NftMarketplacePolicy.filter(listOf(listing), "getgems").size,
        )
        assertEquals(
            1, NftMarketplacePolicy.filter(listOf(listing), "cake").size,
        )
        assertEquals(
            0, NftMarketplacePolicy.filter(listOf(listing), "azuki").size,
        )
    }

    @Test
    fun redirectsAreAllowlistedAndHonest() {
        val redirects = NftMarketplacePolicy.REDIRECTS
        assertEquals(2, redirects.size)
        assertTrue(redirects.all {
            NftMarketplacePolicy.allowedBuyUrl(it.url)
        })
        // Rarible is EVM/connectable; HOT Craft (NEAR) is not.
        assertTrue(redirects.first { it.name == "Rarible" }
            .canConnectInApp)
        assertFalse(redirects.first { it.name == "HOT Craft" }
            .canConnectInApp)
    }

    @Test
    fun baseListingHasNoGuessedRaribleAlternate() {
        val base = NftMarketplaceService.OPENSEA_COLLECTIONS
            .first { it.chainId == 8453L }
        val listings = NftMarketplaceService.parseOpenSeaListings(
            obj(
                """{"listings":[{"status":"ACTIVE","chain":"base",
                   "price":{"current":{"value":"11300000000000000","decimals":18,"currency":"ETH"}},
                   "protocol_data":{"parameters":{"offerer":"0x1111111111111111111111111111111111111111",
                     "offer":[{"itemType":2,"token":"0x2222222222222222222222222222222222222222","identifierOrCriteria":"5"}]}}}]}""",
            ),
            base,
        )
        assertEquals(1, listings.size)
        assertEquals("0.0113 ETH", listings[0].priceText)
        assertNull(listings[0].altBuyUrl)
        assertTrue(listings[0].buyUrl.startsWith(
            "https://opensea.io/item/base/",
        ))
    }

    @Test
    fun onlyDisplayableListingsRender() {
        fun listing(
            image: String? = "https://arweave.net/a",
            price: String = "1 ETH",
            name: String = "Cake #1",
            buy: String = "https://opensea.io/item/ethereum/0xabc/1",
        ) = MarketListing(
            marketplace = Marketplace.OPENSEA, chainId = 1,
            chainName = "Ethereum", name = name,
            collectionName = null, imageUrl = image,
            priceText = price, contract = "0xabc", tokenId = "1",
            seller = null, buyUrl = buy, canConnectInApp = true,
        )
        assertTrue(NftMarketplacePolicy.isDisplayable(listing()))
        assertFalse(NftMarketplacePolicy.isDisplayable(listing(image = null)))
        assertFalse(
            NftMarketplacePolicy.isDisplayable(
                listing(image = "file:///sdcard/x.png"),
            ),
        )
        assertFalse(NftMarketplacePolicy.isDisplayable(listing(price = "")))
        assertFalse(NftMarketplacePolicy.isDisplayable(listing(name = " ")))
        assertFalse(
            NftMarketplacePolicy.isDisplayable(
                listing(buy = "https://evil.example/item/1"),
            ),
        )
        assertEquals(
            1,
            NftMarketplacePolicy.displayable(
                listOf(listing(), listing(image = null)),
            ).size,
        )
    }

    @Test
    fun interleaveRoundRobinsMarketplaces() {
        fun listing(market: Marketplace, id: String) = MarketListing(
            marketplace = market, chainId = 1, chainName = "Ethereum",
            name = id, collectionName = null, imageUrl = null,
            priceText = "1 ETH", contract = "0x$id", tokenId = id,
            seller = null, buyUrl = "https://opensea.io/item/ethereum/0x$id/$id",
            canConnectInApp = true,
        )
        val mixed = NftMarketplacePolicy.interleave(
            listOf(
                listing(Marketplace.OPENSEA, "a"),
                listing(Marketplace.OPENSEA, "b"),
                listing(Marketplace.MAGIC_EDEN, "c"),
                listing(Marketplace.GETGEMS, "d"),
            ),
        )
        assertEquals(
            listOf("a", "c", "d", "b"), mixed.map { it.tokenId },
        )
    }
}
