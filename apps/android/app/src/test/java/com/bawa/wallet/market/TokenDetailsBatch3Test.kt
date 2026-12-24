package com.bawa.wallet.market

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * Batch 3 (minor12h item 5): professional token details —
 * DexScreener windows/links/composition, GeckoTerminal
 * windows/mcap, CoinGecko supply/ATH/ATL, supply reads.
 */
class TokenDetailsBatch3Test {

    private val pepe = "0x6982508145454ce325ddbe47a25d4ec3d2311933"
    private val weth = "0xc02aaa39b223fe8d0a0e5c4f27ead9083c756cc2"

    private fun dexPair(
        base: String,
        quote: String,
        withInfo: Boolean,
    ): String = """
        {"chainId":"ethereum","dexId":"uniswap","pairAddress":"0xpool",
         "url":"https://dexscreener.com/ethereum/0xpool","labels":["v2"],
         "baseToken":{"address":"$base","symbol":"PEPE"},
         "quoteToken":{"address":"$quote","symbol":"WETH"},
         "priceUsd":"0.0000038","priceNative":"0.000000002",
         "txns":{"m5":{"buys":3,"sells":1},"h1":{"buys":20,"sells":13},
                 "h6":{"buys":122,"sells":135},"h24":{"buys":401,"sells":450}},
         "volume":{"h24":1360374.79,"h6":297115.03,"h1":44040.26},
         "priceChange":{"m5":0.5,"h1":0.09,"h6":1.48,"h24":-1.49},
         "liquidity":{"usd":22820881.81,"base":2989205172842,"quote":7613.4696},
         "marketCap":1600000000,"fdv":1600000000,"pairCreatedAt":1680000000000
         ${if (withInfo) {
            ""","info":{"websites":[{"url":"https://www.pepe.vip/","label":"Website"}],
                        "socials":[{"url":"https://twitter.com/pepecoineth","type":"twitter"},
                                   {"url":"http://insecure.example","type":"telegram"}]}"""
        } else {
            ""
        }}}
    """.trimIndent()

    @Test
    fun dexWindowsLinksCompositionParsed() {
        val root = Json.parseToJsonElement(
            "[${dexPair(pepe, weth, withInfo = true)}]",
        ).jsonArray
        val stats = MarketService.parsePairStats(root, 1L, pepe)!!
        assertEquals(0, BigDecimal("0.5").compareTo(stats.changeM5))
        assertEquals(4, stats.tradesM5)
        assertEquals(3, stats.buysM5)
        assertEquals(33, stats.tradesH1)
        assertEquals(257, stats.tradesH6)
        assertEquals(851, stats.tradesH24)
        assertTrue(stats.volumeH1 != null && stats.volumeH6 != null)
        assertTrue(stats.liquidityBase != null && stats.liquidityQuote != null)
        assertEquals("https://dexscreener.com/ethereum/0xpool", stats.pairUrl)
        assertEquals(listOf("v2"), stats.pairLabels)
        // Website + X; the http:// social is dropped (https only).
        assertEquals(listOf("Website", "X"), stats.links.map { it.label })
        assertEquals("dexscreener", stats.statsSource)
    }

    @Test
    fun dexLinksOnlyFromBaseSidePair() {
        // Token is the QUOTE side: info describes PEPE (the
        // base), never WETH — links/changes must not transfer.
        val root = Json.parseToJsonElement(
            "[${dexPair(pepe, weth, withInfo = true)}]",
        ).jsonArray
        val stats = MarketService.parsePairStats(root, 1L, weth)!!
        assertTrue(stats.links.isEmpty())
        assertNull(stats.changeM5)
        assertNull(stats.marketCap)
    }

    @Test
    fun gtWindowsAndMcapParsed() {
        val root = Json.parseToJsonElement(
            """
            {"data":[{"attributes":{
              "address":"0xpool","name":"PEPE / WETH",
              "base_token_price_usd":"0.0000038",
              "quote_token_price_usd":"1900","reserve_in_usd":"22000000",
              "market_cap_usd":"1597316939.26","fdv_usd":"1571051269.07",
              "price_change_percentage":{"m5":"0.1","h1":"0.2","h6":"0.76","h24":"-2.09"},
              "volume_usd":{"m5":"100","h1":"43955","h6":"296557","h24":"1358930"},
              "transactions":{"m5":{"buys":1,"sells":2},"h1":{"buys":20,"sells":13},
                              "h6":{"buys":123,"sells":135},"h24":{"buys":402,"sells":450}},
              "pool_created_at":"2023-04-17T00:00:00Z"},
             "relationships":{
              "base_token":{"data":{"id":"eth_$pepe"}},
              "quote_token":{"data":{"id":"eth_$weth"}},
              "dex":{"data":{"id":"uniswap_v2"}}}}]}
            """.trimIndent(),
        )
        val stats = MarketService.parseGtPoolStats(root, 1L, pepe)!!
        assertEquals(0, BigDecimal("0.1").compareTo(stats.changeM5))
        assertEquals(3, stats.tradesM5)
        assertTrue(stats.volumeM5 != null)
        assertTrue(stats.marketCap != null && stats.fdv != null)
        assertEquals("geckoterminal", stats.statsSource)
    }

    @Test
    fun coinGeckoDetailsParsed() {
        val root = Json.parseToJsonElement(
            """
            {"market_cap_rank":47,
             "description":{"en":"<p>Pepe is a <b>meme</b> token.</p>"},
             "links":{"homepage":["https://www.pepe.vip/"],
                      "whitepaper":"",
                      "twitter_screen_name":"pepecoineth",
                      "telegram_channel_identifier":"",
                      "repos_url":{"github":[]}},
             "market_data":{
               "market_cap":{"usd":1601150515},
               "fully_diluted_valuation":{"usd":1601150515},
               "circulating_supply":420690000000000.0,
               "total_supply":420690000000000.0,
               "max_supply":420690000000000.0,
               "ath":{"usd":0.00002803},
               "ath_change_percentage":{"usd":-86.42},
               "ath_date":{"usd":"2024-12-09T08:30:35.000Z"},
               "atl":{"usd":0.000000055142},
               "atl_change_percentage":{"usd":6800.51},
               "atl_date":{"usd":"2023-04-17T18:14:41.000Z"}}}
            """.trimIndent(),
        )
        val d = MarketService.parseTokenDetails(root)
        assertEquals(47, d.marketCapRank)
        assertTrue(d.circulatingSupply != null)
        assertTrue(d.maxSupply != null)
        assertEquals(0, BigDecimal("-86.42").compareTo(d.athChangePct))
        assertTrue(d.athDateMillis != null && d.atlDateMillis != null)
        assertEquals(listOf("Website", "X"), d.links.map { it.label })
        assertEquals("https://x.com/pepecoineth", d.links[1].url)
        assertEquals("Pepe is a meme token.", d.description)
        assertTrue(!d.isEmpty)
        // Empty payload -> empty details (rows absent).
        assertTrue(
            MarketService.parseTokenDetails(
                Json.parseToJsonElement("{}"),
            ).isEmpty,
        )
    }

    @Test
    fun supplyWordParse() {
        val word = "0x" + BigInteger("420690000000000000000000000000")
            .toString(16).padStart(64, '0')
        assertEquals(
            BigInteger("420690000000000000000000000000"),
            TokenSecurityService.parseUint256Result(word),
        )
        assertNull(TokenSecurityService.parseUint256Result("0x"))
        assertNull(
            TokenSecurityService.parseUint256Result(
                "0x" + "0".repeat(64),
            ),
        )
        assertNull(TokenSecurityService.parseUint256Result("0xzz"))
    }
}
