package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave3 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * capture-proven finer-details fixes — NFT marketplace
 * price pill / tile alignment / detail duplication, Send
 * fee sheet per-tier figures. Source pins; visual proof
 * is Wave3CaptureTest PNGs in connect3h/shots/wave3-*.
 */
class Wave3VisualTest {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String = File(root(), rel).readText()

    @Test
    fun nftPricePillNeverEllipsisesCurrency() {
        val market = read("ui/screens/NftMarketplace.kt")
        // Step-down + two-line wrap, never Ellipsis on price.
        assertTrue(market.contains("priceFontScale > 1.15f"))
        assertTrue(market.contains("listing.priceText.length > 9"))
        assertTrue(market.contains("nft-market-price-"))
        val pill = market.substringAfter("Price pill, lower-right")
            .substringBefore("val titleMinHeight")
        assertFalse(pill.contains("TextOverflow.Ellipsis"))
        // Wave19: uncapped wrap, stronger than 2 lines.
        assertTrue(pill.contains("maxLines = Int.MAX_VALUE"))
    }

    @Test
    fun nftTileTitleReservesTwoLinesSubtitleMarketplaceOnly() {
        val market = read("ui/screens/NftMarketplace.kt")
        // Anatomy integration VH-332/712: reserve all three
        // title lines (uniform name box, names never cut).
        assertTrue(
            market.contains(
                "titleSmall.lineHeight.toDp() * 3",
            ),
        )
        // Chain lives on the badge; subtitle is marketplace.
        assertFalse(
            market.contains(
                "\"\${listing.marketplace.displayName} · " +
                    "\${listing.chainName}\"",
            ),
        )
    }

    @Test
    fun nftDetailProvenanceDoesNotDuplicateHero() {
        val market = read("ui/screens/NftMarketplace.kt")
        val provenance = market.substringAfter("collectibles_provenance")
        assertFalse(provenance.contains("collectibles_price"))
        assertFalse(provenance.contains("collectibles_marketplace)"))
        // Contract/token/seller remain reachable.
        assertTrue(provenance.contains("collectibles_contract"))
        assertTrue(provenance.contains("collectibles_token_id"))
        assertTrue(provenance.contains("collectibles_seller"))
    }

    @Test
    fun sendFeeSheetPricesEveryTier() {
        val send = read("ui/screens/Send.kt")
        assertTrue(send.contains("estimates: Map<FeeTier, String>"))
        assertTrue(send.contains("FeeOracle.quotes(RpcClient(a.chain))"))
        assertTrue(send.contains("feeSheetEstimates"))
        // Divider between tiers only, not under the last row.
        assertTrue(
            send.contains("index < FeeTier.entries.lastIndex"),
        )
        val oracle = read("send/FeeOracle.kt")
        assertTrue(oracle.contains("suspend fun quotes("))
        assertTrue(oracle.contains("quotesFromHistory(history)"))
    }
}
