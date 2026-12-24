package com.bawa.wallet

import com.bawa.wallet.market.MarketService
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * Batch 11: search-row price backing. Live 19 Dec: BTC
 * search Market matches showed Wrapped Bitcoin (Celo)
 * $90,474,542.78 +218% from a broken pool with $449,803
 * liquidity (unit price 201x the whole pool). Price and
 * change hide; the row stays listed.
 */
class Minor12hBatch11Test {

    @Test
    fun brokenPoolPriceIsNotBacked() {
        assertFalse(
            MarketService.searchPriceBacked(
                BigDecimal("90474542.78"), BigDecimal("449803.1"),
            ),
        )
    }

    @Test
    fun realPricesStayBacked() {
        // BTCB live row: $46,201 on a deep pool.
        assertTrue(
            MarketService.searchPriceBacked(
                BigDecimal("46201.62"), BigDecimal("5000000"),
            ),
        )
        // Tiny memecoin price, thin pool.
        assertTrue(
            MarketService.searchPriceBacked(
                BigDecimal("0.00004173"), BigDecimal("1200"),
            ),
        )
        // Unknown liquidity: no evidence, keep price.
        assertTrue(
            MarketService.searchPriceBacked(BigDecimal("1.00"), null),
        )
        assertFalse(MarketService.searchPriceBacked(null, BigDecimal("10")))
    }

    @Test
    fun absurdChangeHidden() {
        assertNull(MarketService.searchChangeSane(BigDecimal("6401130.00")))
        assertEquals(
            BigDecimal("218.0"),
            MarketService.searchChangeSane(BigDecimal("218.0")),
        )
        assertNull(MarketService.searchChangeSane(null))
    }

    @Test
    fun parseHidesBrokenPriceButKeepsRow() {
        val root = Json.parseToJsonElement(
            """
            {"pairs":[
              {"chainId":"celo","priceUsd":"90474542.78",
               "priceNative":"90474542.7860",
               "liquidity":{"usd":449803.1},
               "volume":{"h24":220997.67},
               "priceChange":{"h24":218.0},
               "txns":{"h24":{"buys":10,"sells":9}},
               "baseToken":{"address":"0xD629eb00dEced2a080B7EC630eF6aC117e614f1b",
                            "name":"Wrapped Bitcoin","symbol":"BTC"},
               "quoteToken":{"address":"0x64dEFa3544c695db8c535D289d843a189aa26b98",
                             "name":"Moola cUSD AToken","symbol":"mCUSD"}},
              {"chainId":"bsc","priceUsd":"46201.62",
               "priceNative":"46201.62",
               "liquidity":{"usd":5000000},
               "volume":{"h24":900000},
               "priceChange":{"h24":2.0},
               "txns":{"h24":{"buys":100,"sells":90}},
               "baseToken":{"address":"0x7130d2A12B9BCbFAe4f2634d864A1Ee1Ce3Ead9c",
                            "name":"BTCB Token","symbol":"BTCB"},
               "quoteToken":{"address":"0x55d398326f99059fF775485246999027B3197955",
                             "name":"Tether USD","symbol":"USDT"}}
            ]}
            """.trimIndent(),
        )
        val out = MarketService.parseSearchResults(root, query = "BTC")
        val celo = out.first { it.symbol == "BTC" }
        assertNull(celo.priceUsd)
        assertNull(celo.changeH24)
        val btcb = out.first { it.symbol == "BTCB" }
        assertEquals(0, BigDecimal("46201.62").compareTo(btcb.priceUsd))
    }
}
