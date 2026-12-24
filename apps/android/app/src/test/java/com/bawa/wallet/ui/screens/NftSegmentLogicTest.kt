package com.bawa.wallet.ui.screens

import com.bawa.wallet.R
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.nft.NftCollection
import com.bawa.wallet.nft.NftItem
import com.bawa.wallet.ui.WalletViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * U10 pure segment logic: counts (never stitched from partial loads), client-side
 * search, merged order, partial notices and stable tile keys.
 */
class NftSegmentLogicTest {

    private fun item(contract: String, tokenId: String, chainId: Long = 1) = NftItem(
        chainId = chainId,
        contract = contract,
        tokenId = tokenId,
        name = null,
        imageUrl = null,
        collectionName = null,
        collectionSymbol = null,
        tokenType = "ERC-721",
        description = null,
        attributes = emptyList(),
    )

    private fun collection(
        contract: String,
        name: String?,
        ids: List<String>,
        chainId: Long = 1,
        symbol: String? = null,
    ) = NftCollection(
        contract = contract,
        name = name,
        symbol = symbol,
        tokenType = "ERC-721",
        items = ids.map { item(contract, it, chainId) },
        chainId = chainId,
    )

    private fun loaded(vararg collections: NftCollection, chainId: Long = 1) =
        WalletViewModel.NftUiState(chainId = chainId, collections = collections.toList())

    private val seals = collection("0xaaaa", "Harbour Seals", listOf("7", "8"), symbol = "SEAL")
    private val wei = collection("0xbbbb", "Wei Name Service", listOf("90115"))
    private val ethSections = listOf(Chain.ETHEREUM to loaded(seals, wei))

    // ---------- JOB5-WAVE2H (F-06): session-saved snapshots ----------

    @Test
    fun savedSnapshotEntersTheFallbackMapInTheSameSession() {
        // Pre-fix the segment's snapshot map was a read-once
        // remember: a snapshot saved during the visit never
        // entered it, so a later same-session failure had no
        // degraded fallback. The fold-in seam is what the
        // save effect now writes through.
        val start = emptyMap<Long, List<NftCollection>>()
        val withSeals = nftSnapshotsWithSaved(start, 1L, listOf(seals))
        assertEquals(listOf(seals), withSeals[1L])
        // And the degraded fallback now fires for a chain
        // whose state turned to error after that save.
        val failed = WalletViewModel.NftUiState(chainId = 1, error = "HTTP 500")
        assertTrue(nftIsDegraded(failed, withSeals[1L]))
        assertEquals(listOf(seals), nftEffectiveCollections(failed, withSeals[1L]))
    }

    @Test
    fun savedSnapshotReplacesOnlyItsOwnChain() {
        val start = mapOf(8453L to listOf(wei))
        val updated = nftSnapshotsWithSaved(start, 1L, listOf(seals))
        assertEquals(listOf(seals), updated[1L])
        assertEquals(listOf(wei), updated[8453L])
        // A fresher save for the same chain replaces, never stacks.
        val refreshed = nftSnapshotsWithSaved(updated, 1L, listOf(wei))
        assertEquals(listOf(wei), refreshed[1L])
    }

    // ---------- nftChainCount ----------

    @Test
    fun chainCountSumsLoadedCollections() {
        assertEquals(3, nftChainCount(loaded(seals, wei)))
    }

    @Test
    fun chainCountIsNullUntilTheGalleryHasLoaded() {
        assertNull(nftChainCount(WalletViewModel.NftUiState(chainId = 1, loading = true)))
        assertNull(nftChainCount(WalletViewModel.NftUiState(chainId = 43114, unavailable = true)))
        assertNull(nftChainCount(WalletViewModel.NftUiState(chainId = 1, error = "HTTP 500")))
    }

    @Test
    fun chainCountOfALoadedEmptyGalleryIsHonestlyZero() {
        assertEquals(0, nftChainCount(loaded()))
    }

    // ---------- nftAllCount ----------

    @Test
    fun allCountSumsReadableChainsOnceAllLoaded() {
        val base = Chain.BASE to loaded(
            collection("0xcccc", "Base Buddies", listOf("1"), chainId = 8453),
            chainId = 8453,
        )
        // RETEST10H: Avalanche is readable now (OpenSea+
        // Routescan); Linea is the unreadable example.
        val linea = Chain.LINEA to
            WalletViewModel.NftUiState(chainId = 59144, unavailable = true)
        // Unreadable chains don't block the total: it describes the
        // merged view, which only ever contains readable chains.
        assertEquals(4, nftAllCount(ethSections + base + linea))
    }

    @Test
    fun allCountExcludesReadableChainThatSettledUnavailable() {
        // Avalanche has an NFT route now (OpenSea/Routescan),
        // so it is readable; settling unavailable (e.g. an
        // unknown OpenSea slug) excludes it from the exact
        // total instead of blocking it forever. The gallery
        // toolbar count follows this same policy.
        val avalanche = Chain.AVALANCHE to
            WalletViewModel.NftUiState(chainId = 43114, unavailable = true)
        assertEquals(3, nftAllCount(ethSections + avalanche))
    }

    @Test
    fun allCountIsNullWhileAnyReadableChainIsPendingOrFailed() {
        val loadingBase = Chain.BASE to
            WalletViewModel.NftUiState(chainId = 8453, loading = true)
        assertNull(nftAllCount(ethSections + loadingBase))
        val failedBase = Chain.BASE to
            WalletViewModel.NftUiState(chainId = 8453, error = "timeout")
        assertNull(nftAllCount(ethSections + failedBase))
    }

    // ---------- filterNftCollections ----------

    @Test
    fun blankQueryReturnsTheCollectionsUntouched() {
        val input = listOf(seals, wei)
        assertSame(input, filterNftCollections(input, "  "))
    }

    @Test
    fun searchMatchesCollectionNameAndSymbolCaseInsensitively() {
        val input = listOf(seals, wei)
        assertEquals(listOf(seals), filterNftCollections(input, "harbour"))
        assertEquals(listOf(seals), filterNftCollections(input, "seal"))
        assertEquals(listOf(wei), filterNftCollections(input, "WEI NAME"))
    }

    @Test
    fun searchByTokenIdKeepsOnlyTheMatchingItems() {
        val result = filterNftCollections(listOf(seals, wei), "8")
        assertEquals(1, result.size)
        assertEquals("Harbour Seals", result[0].name)
        assertEquals(listOf("8"), result[0].items.map { it.tokenId })
    }

    @Test
    fun searchWithNoMatchReturnsEmpty() {
        assertEquals(emptyList<NftCollection>(), filterNftCollections(listOf(seals, wei), "zzz"))
    }

    // ---------- merge + header ----------

    @Test
    fun mergeCombinesChainsLargestFirst() {
        val baseBig = collection("0xdddd", "Base Buddies", listOf("1", "2", "3", "4"), chainId = 8453)
        val sections = ethSections +
            (Chain.BASE to loaded(baseBig, chainId = 8453))
        val merged = mergeNftCollections(sections)
        assertEquals(listOf("Base Buddies", "Harbour Seals", "Wei Name Service"), merged.map { it.name })
    }

    @Test
    fun mergeSkipsUnloadedSections() {
        val sections = ethSections +
            (Chain.BASE to WalletViewModel.NftUiState(chainId = 8453, loading = true)) +
            (Chain.AVALANCHE to WalletViewModel.NftUiState(chainId = 43114, unavailable = true))
        assertEquals(listOf(seals, wei), mergeNftCollections(sections))
    }

    @Test
    fun partialCountsAndNoticeAreHonest() {
        assertEquals("12", nftCountLabel(12, partial = false))
        assertEquals("12+", nftCountLabel(12, partial = true))
        assertNull(
            nftPartialNotice(
                pending = 0,
                failed = 0,
                unavailable = 0,
                truncated = false,
            ),
        )
        assertEquals(
            listOf(NftNoticePart.Text(R.string.common_checking)), // REDO one quiet line
            nftPartialNotice(
                pending = 2,
                failed = 1,
                unavailable = 0,
                truncated = true,
            ),
        )
    }

    @Test
    fun tileIdentityIsStableAndChainScoped() {
        val eth = item("0xAAAA", "7", chainId = 1)
        val base = item("0xaaaa", "7", chainId = 8453)
        assertEquals("1:0xaaaa:7", nftTileKey(eth))
        assertEquals("8453:0xaaaa:7", nftTileKey(base))
        assertEquals("nft-overflow-1:0xaaaa:7", nftOverflowTag(eth))
    }

    @Test
    fun skeletonOnlyBeforeAnyReadableChainSettles() {
        val loading = listOf(
            Chain.ETHEREUM to WalletViewModel.NftUiState(chainId = 1, loading = true),
        )
        assertTrue(nftAllShowsSkeleton(loading, mergedEmpty = true))
        assertEquals(false, nftAllShowsSkeleton(loading, mergedEmpty = false))
        assertEquals(false, nftAllShowsSkeleton(ethSections, mergedEmpty = true))
    }

}
