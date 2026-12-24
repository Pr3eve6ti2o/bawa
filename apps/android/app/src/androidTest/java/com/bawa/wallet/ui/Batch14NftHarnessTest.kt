package com.bawa.wallet.ui

import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.nft.NftItem
import com.bawa.wallet.nft.NftService
import com.bawa.wallet.ui.screens.CollectiblesSegmentContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Rule
import org.junit.Test

/**
 * Batch14 Worker C NFT honesty captures (fixture harness —
 * the segment's own shipped composition): every built-in
 * settled as loadAllNfts settles it (17 readable loaded,
 * 12 route-less unavailable). B14-NFT-01: the toolbar count
 * reads "2+" — never an exact total over unchecked chains.
 * B14-NFT-02: a no-hit search heading carries the
 * checked-so-far qualifier itself.
 */
class Batch14NftHarnessTest {

    @get:Rule
    val rule = createComposeRule()

    private fun item(tokenId: String) = NftItem(
        chainId = 1,
        contract = "0x1111111111111111111111111111111111111111",
        tokenId = tokenId,
        name = "Seal #$tokenId",
        imageUrl = null,
        collectionName = "Harbour Seals",
        collectionSymbol = "SEAL",
        tokenType = "ERC-721",
        description = null,
        attributes = emptyList(),
    )

    private fun sections() = Chain.BUILT_INS.map { chain ->
        when {
            chain.chainId == 1L -> chain to WalletViewModel.NftUiState(
                chainId = 1,
                collections = NftService.group(listOf(item("7"), item("8"))),
            )
            NftService.isReadable(chain) -> chain to
                WalletViewModel.NftUiState(chainId = chain.chainId)
            else -> chain to WalletViewModel.NftUiState(
                chainId = chain.chainId,
                unavailable = true,
            )
        }
    }

    @Test
    fun countIsPlusWhileTwelveChainsUnchecked() {
        rule.setContent {
            BawaWalletTheme(darkTheme = false) {
                Surface {
                    CollectiblesSegmentContent(
                        sections = sections(),
                        query = "",
                        onQuery = {},
                        onOpenItem = { _, _ -> },
                    )
                }
            }
        }
        rule.onNodeWithText("2+ collectibles").assertIsDisplayed()
        rule.onNodeWithText("2 collectibles").assertDoesNotExist()
        rule.onNodeWithText(
            "Can’t check Linea, Gnosis, World Chain +9 more yet.",
        ).assertIsDisplayed()
        du8SaveCapture(rule, "batch14-nft-count-plus.png")
    }

    @Test
    fun searchNoMatchHeadingIsQualified() {
        rule.setContent {
            BawaWalletTheme(darkTheme = false) {
                Surface {
                    CollectiblesSegmentContent(
                        sections = sections(),
                        query = "zzz",
                        onQuery = {},
                        onOpenItem = { _, _ -> },
                    )
                }
            }
        }
        rule.onNodeWithText(
            "No collectibles match “zzz” on the networks checked so far.",
        ).assertIsDisplayed()
        du8SaveCapture(rule, "batch14-nft-search-qualified.png")
    }
}
