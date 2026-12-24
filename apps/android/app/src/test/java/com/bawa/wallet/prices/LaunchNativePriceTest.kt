package com.bawa.wallet.prices

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.nft.NftService
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/** LAUNCH: MON/HYPE/OKB price legs + OpenSea NFT parse. */
class LaunchNativePriceTest {

    @Test
    fun wrappedNativesRegistered() {
        assertNotNull(PriceService.wrappedNative(143L))
        assertNotNull(PriceService.wrappedNative(999L))
        // SA-08: legacy Fantom has no wrapped-native leg.
        org.junit.Assert.assertNull(PriceService.wrappedNative(250L))
        assertNotNull(PriceService.wrappedNative(196L))
        assertTrue(PriceService.nativePriceSourceLabel(143L).contains("WMON"))
        assertTrue(PriceService.nativePriceSourceLabel(196L).contains("WOKB"))
    }

    @Test
    fun spotParsers() {
        val binance = Json.parseToJsonElement(
            """{"symbol":"MONUSDT","price":"0.042"}""",
        ).jsonObject
        assertEquals(BigDecimal("0.042"), PriceService.parseBinanceTicker(binance))
        val okx = Json.parseToJsonElement(
            """{"code":"0","data":[{"instId":"OKB-USDT","last":"51.25"}]}""",
        ).jsonObject
        assertEquals(BigDecimal("51.25"), PriceService.parseOkxTicker(okx))
        val llama = Json.parseToJsonElement(
            """{"coins":{"coingecko:wrapped-okb":{"price":51.1,"confidence":0.99}}}""",
        ).jsonObject
        assertEquals(BigDecimal("51.1"), PriceService.parseDefiLlamaPrice(llama))
    }

    @Test
    fun openSeaParseAndReadable() {
        val root = Json.parseToJsonElement(
            """{"nfts":[{"contract":"0xabc","identifier":"7","name":"Thing",
            "display_image_url":"https://example.com/7.png","collection":"things",
            "token_standard":"erc1155","quantity":"3"}]}""",
        ).jsonObject
        val items = NftService.parseOpenSea(root, 8453L)
        assertEquals(1, items.size)
        assertEquals("ERC-1155", items[0].tokenType)
        assertEquals("3", items[0].amount)
        assertTrue(NftService.isReadable(Chain.byIdOrNull(8453L)!!))
        assertTrue(NftService.isReadable(Chain.byIdOrNull(56L)!!))
    }
}
