package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.nft.NftAttribute
import com.bawa.wallet.nft.NftItem
import com.bawa.wallet.nft.NftService
import com.bawa.wallet.ui.screens.CollectiblesSegmentContent
import com.bawa.wallet.ui.screens.PortfolioSegment
import com.bawa.wallet.ui.screens.PortfolioSegmentControl
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * U10 evidence, updated for the unified gallery: the control
 * switches, every chain merges into one grid with one count,
 * search filters loaded items, and a tile tap emits the
 * (chain, item) pair PortfolioScreen hands to the detail.
 * Fixture states in the B26 pattern; the detail composable itself
 * is B26's, covered by B26GalleryTest.
 */
class U10CollectiblesSegmentTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun ethItems(): List<NftItem> = listOf(
        NftItem(
            chainId = 1,
            contract = "0x0000000000696760E15f265e828DB644A0c242EB",
            tokenId = "34454361969670104802583458346517400542074712368450903800518897101070583190115",
            name = "vitalik.wei",
            imageUrl = null,
            collectionName = "Wei Name Service",
            collectionSymbol = "WEI",
            tokenType = "ERC-721",
            description = "Wei Name Service: vitalik.wei",
            attributes = listOf(NftAttribute("Expires", "1801481255")),
        ),
        NftItem(
            chainId = 1,
            contract = "0x1111111111111111111111111111111111111111",
            tokenId = "7",
            name = "Harbour Seal #7",
            imageUrl = null,
            collectionName = "Harbour Seals",
            collectionSymbol = "SEAL",
            tokenType = "ERC-721",
            description = null,
            attributes = emptyList(),
        ),
        NftItem(
            chainId = 1,
            contract = "0x1111111111111111111111111111111111111111",
            tokenId = "8",
            name = null,
            imageUrl = null,
            collectionName = "Harbour Seals",
            collectionSymbol = "SEAL",
            tokenType = "ERC-1155",
            description = null,
            attributes = emptyList(),
        ),
    )

    private fun baseItems(): List<NftItem> = listOf(
        NftItem(
            chainId = 8453,
            contract = "0x2222222222222222222222222222222222222222",
            tokenId = "42",
            name = "Base Buddy #42",
            imageUrl = null,
            collectionName = "Base Buddies",
            collectionSymbol = "BUD",
            tokenType = "ERC-721",
            description = null,
            attributes = emptyList(),
        ),
    )

    private fun fixtureSections(): List<Pair<Chain, WalletViewModel.NftUiState>> = listOf(
        Chain.ETHEREUM to WalletViewModel.NftUiState(
            chainId = 1,
            collections = NftService.group(ethItems()),
        ),
        Chain.BASE to WalletViewModel.NftUiState(
            chainId = 8453,
            collections = NftService.group(baseItems()),
        ),
        Chain.AVALANCHE to WalletViewModel.NftUiState(
            chainId = 43114,
            unavailable = true,
        ),
    )

    @Test
    fun segmentControlSwitchesBetweenAssetsAndCollectibles() {
        val selected = mutableStateOf(PortfolioSegment.ASSETS)
        rule.setContent {
            BawaWalletTheme {
                Surface {
                    PortfolioSegmentControl(
                        segment = selected.value,
                        onSegment = { selected.value = it },
                    )
                }
            }
        }
        // Shipped tab labels: Tokens / NFTs (home_tokens /
        // nav_nfts); the segment enum names are unchanged.
        rule.onNodeWithText("Tokens").assertExists()
        rule.onNodeWithText("NFTs").assertExists()
        assertEquals(PortfolioSegment.ASSETS, selected.value)
        rule.onNodeWithText("NFTs").performClick()
        assertEquals(PortfolioSegment.COLLECTIBLES, selected.value)
        rule.onNodeWithText("Tokens").performClick()
        assertEquals(PortfolioSegment.ASSETS, selected.value)
    }

    @Test
    fun unifiedGalleryMergesChainsAndOpensTiles() {
        var opened: Pair<Chain, NftItem>? = null
        rule.setContent {
            BawaWalletTheme {
                Surface {
                    CollectiblesSegmentContent(
                        sections = fixtureSections(),
                        query = "",
                        onQuery = {},
                        onOpenItem = { chain, item -> opened = chain to item },
                    )
                }
            }
        }
        // One gallery, one honest count; no chain chips/sections.
        // Avalanche is readable now but settled unavailable in
        // this fixture: it must not block the exact count
        // (nftAllCount policy; the partial notice names the gap).
        rule.onNodeWithText("NFT owned").assertExists()
        rule.onNodeWithTag("nft-tab-listed").assertExists()
        rule.onNodeWithTag("nft-unified-grid").assertExists()
        rule.onNodeWithText("vitalik.wei").assertExists()
        rule.onNodeWithText("Base Buddy #42").assertExists()
        rule.onNodeWithText("Ethereum · 3").assertDoesNotExist()
        rule.onNodeWithText("Base · 1").assertDoesNotExist()
        save("u10-collectibles-segment.png")

        rule.onNodeWithText("vitalik.wei").performClick()
        assertEquals(Chain.ETHEREUM, opened?.first)
        assertEquals("vitalik.wei", opened?.second?.name)
    }

    @Test
    fun searchFiltersLoadedItemsByNameAndTokenId() {
        val query = mutableStateOf("")
        rule.setContent {
            BawaWalletTheme {
                Surface {
                    CollectiblesSegmentContent(
                        sections = fixtureSections(),
                        query = query.value,
                        onQuery = { query.value = it },
                        onOpenItem = { _, _ -> },
                    )
                }
            }
        }
        rule.onNodeWithTag("nft-search").performTextInput("seal")
        rule.onNodeWithText("Harbour Seal #7").assertExists()
        rule.onNodeWithText("vitalik.wei").assertDoesNotExist()

        rule.onNodeWithTag("nft-search").performTextClearance()
        rule.onNodeWithTag("nft-search").performTextInput("8")
        // Token-ID search keeps only the matching item: #8's tile
        // (unnamed, so its display name is derived from the
        // collection) shows; #7 is filtered out.
        rule.onNodeWithText("Harbour Seals #8").assertExists()
        rule.onNodeWithText("Harbour Seal #7").assertDoesNotExist()
    }
}
