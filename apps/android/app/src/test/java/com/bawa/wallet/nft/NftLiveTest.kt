package com.bawa.wallet.nft

import com.bawa.wallet.chains.Chain
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * B26 live read: the gallery data path against real Blockscout for
 * a public, well-known holder (vitalik.eth's address — reads are
 * address-public). Proves pagination + parse + grouping end-to-end.
 */
class NftLiveTest {
    @Test
    fun vitalikHoldingsOnEthereum() = runBlocking {
        val items = NftService().fetchGallery(
            Chain.ETHEREUM,
            "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045",
        ).items
        assertTrue("expected a non-empty gallery, got ${items.size}", items.isNotEmpty())
        assertTrue(items.all { it.chainId == 1L })
        assertTrue(items.any { it.collectionName != null })
        val groups = NftService.group(items)
        assertTrue(groups.isNotEmpty())
        println("live NFTs: ${items.size} items in ${groups.size} collections")
    }
}
