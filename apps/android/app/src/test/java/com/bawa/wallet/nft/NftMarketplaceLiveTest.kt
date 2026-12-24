package com.bawa.wallet.nft

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Connect3h live listings read: Magic Eden (Solana) and
 * Getgems-via-TON-Center legs against the real keyless
 * endpoints; OpenSea through a fresh per-device-style mint
 * (no stored key — the mint is per-IP rate-limited, so an
 * OpenSea failure here is reported, not fatal, exactly as
 * the app's fail-soft leg treats it). Read-only: no signing,
 * no buying, public listings only.
 */
class NftMarketplaceLiveTest {
    @Test
    fun liveListingsFromKeylessLegs() = runBlocking {
        val nftService = NftService()
        val service = NftMarketplaceService(
            openSeaJson = { path -> nftService.openSeaJson(path) },
        )
        val result = service.fetchListings()
        val byMarket = result.listings.groupBy { it.marketplace }
        println(
            "live listings: total=${result.listings.size} " +
                byMarket.mapValues { it.value.size } +
                " failed=${result.failed}",
        )
        result.listings.take(12).forEach {
            println(
                "  ${it.marketplace.displayName} ${it.chainName} " +
                    "${it.name} ${it.priceText} ${it.buyUrl}",
            )
        }
        assertTrue(
            "Magic Eden leg empty/failed: ${result.failed}",
            byMarket[Marketplace.MAGIC_EDEN].orEmpty().isNotEmpty(),
        )
        assertTrue(
            "Getgems leg empty/failed: ${result.failed}",
            byMarket[Marketplace.GETGEMS].orEmpty().isNotEmpty(),
        )
        assertTrue(
            result.listings.all {
                NftMarketplacePolicy.allowedBuyUrl(it.buyUrl) &&
                    it.priceText.isNotBlank() && it.name.isNotBlank()
            },
        )
    }
}
