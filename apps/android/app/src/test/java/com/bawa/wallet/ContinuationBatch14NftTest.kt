package com.bawa.wallet

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.nft.NftCollection
import com.bawa.wallet.nft.NftItem
import com.bawa.wallet.nft.NftService
import com.bawa.wallet.ui.WalletViewModel
import com.bawa.wallet.ui.screens.nftGalleryPartial
import com.bawa.wallet.ui.screens.nftSearchNoMatchIsExact
import com.bawa.wallet.ui.screens.nftToolbarCountText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Continuation batch 14 Worker C (NFT live matrix,
 * 17 Dec 2026): display only what can be checked, honestly.
 * Live re-probe (findings/batch14-nft.md): 17/29 built-ins
 * readable, 12 with no keyless route; no new marketplace /
 * indexer route verified (OpenSea mint 429 on the build machine,
 * timeout on local egress; Routescan still exactly
 * Ethereum/Avalanche/Mantle; no candidate Blockscout
 * instance answers keyless for the 12). B14-NFT-01/02 pin
 * that the headline count and the search no-match heading
 * can never claim completeness over unchecked chains.
 */
class ContinuationBatch14NftTest {

    private fun item(chainId: Long, tokenId: String) = NftItem(
        chainId = chainId,
        contract = "0xaaaa",
        tokenId = tokenId,
        name = null,
        imageUrl = null,
        collectionName = null,
        collectionSymbol = null,
        tokenType = "ERC-721",
        description = null,
        attributes = emptyList(),
    )

    private fun loaded(chain: Chain, count: Int) =
        chain to WalletViewModel.NftUiState(
            chainId = chain.chainId,
            collections = if (count == 0) {
                emptyList()
            } else {
                listOf(
                    NftCollection(
                        contract = "0xaaaa",
                        name = "Seals",
                        symbol = null,
                        tokenType = "ERC-721",
                        items = (1..count).map { item(chain.chainId, "$it") },
                        chainId = chain.chainId,
                    ),
                )
            },
        )

    private fun unavailable(chain: Chain) =
        chain to WalletViewModel.NftUiState(
            chainId = chain.chainId,
            unavailable = true,
        )

    /** Every built-in settled the way loadAllNfts settles it:
     *  readable chains loaded, the 12 route-less unavailable. */
    private fun settledBuiltIns(loadedCount: Int = 0) =
        Chain.BUILT_INS.map { chain ->
            if (NftService.isReadable(chain)) {
                loaded(chain, loadedCount)
            } else {
                unavailable(chain)
            }
        }

    @Test
    fun unreadableElevenMakeGalleryPartial() {
        // B14-NFT-01: pre-fix this was false once every
        // readable chain loaded, and the toolbar claimed an
        // exact total over 12 unchecked networks.
        assertTrue(nftGalleryPartial(settledBuiltIns()))
        assertEquals(11, NftService.unreadableChains(Chain.BUILT_INS).size)
        assertEquals(18, Chain.BUILT_INS.count { NftService.isReadable(it) })
    }

    @Test
    fun toolbarCountIsPlusWhileAnyChainUnchecked() {
        val partial = nftGalleryPartial(settledBuiltIns(loadedCount = 1))
        assertEquals(
            "17+",
            nftToolbarCountText("", 17, 17, 17, galleryPartial = partial),
        )
    }

    @Test
    fun fullyCheckedGalleryIsExact() {
        val sections = listOf(
            loaded(Chain.ETHEREUM, 2),
            loaded(Chain.BASE, 0),
        )
        assertFalse(nftGalleryPartial(sections))
        assertEquals(
            "2",
            nftToolbarCountText(
                "", 2, 2, 2,
                galleryPartial = nftGalleryPartial(sections),
            ),
        )
        assertTrue(nftSearchNoMatchIsExact(sections))
    }

    @Test
    fun loadingFailedTruncatedDegradedStayPartial() {
        val eth = Chain.ETHEREUM
        assertTrue(
            nftGalleryPartial(
                listOf(eth to WalletViewModel.NftUiState(1, loading = true)),
            ),
        )
        assertTrue(
            nftGalleryPartial(
                listOf(eth to WalletViewModel.NftUiState(1, error = "x")),
            ),
        )
        assertTrue(
            nftGalleryPartial(
                listOf(eth to WalletViewModel.NftUiState(1, truncated = true)),
            ),
        )
        assertTrue(
            nftGalleryPartial(
                listOf(loaded(eth, 1)),
                degradedChainIds = setOf(1L),
            ),
        )
        // A readable chain settling unavailable (slug 400 /
        // mint cooldown) is partial even with nothing cached.
        assertTrue(nftGalleryPartial(listOf(unavailable(Chain.BASE))))
    }

    @Test
    fun searchNoMatchIsQualifiedWhileChainsUnchecked() {
        // B14-NFT-02: exact absence needs every chain checked.
        assertFalse(nftSearchNoMatchIsExact(settledBuiltIns()))
        assertFalse(
            nftSearchNoMatchIsExact(
                listOf(
                    loaded(Chain.ETHEREUM, 0),
                    Chain.BASE to WalletViewModel.NftUiState(
                        8453, loading = true,
                    ),
                ),
            ),
        )
        assertFalse(
            nftSearchNoMatchIsExact(
                listOf(
                    loaded(Chain.ETHEREUM, 0),
                    Chain.BASE to WalletViewModel.NftUiState(
                        8453, error = "x",
                    ),
                ),
            ),
        )
    }
}
