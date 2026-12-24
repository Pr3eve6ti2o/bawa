package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.nft.NftCollection
import com.bawa.wallet.nft.NftHideKey
import com.bawa.wallet.nft.NftHideRules
import com.bawa.wallet.nft.NftItem
import com.bawa.wallet.nft.NftLeg
import com.bawa.wallet.nft.NftService
import com.bawa.wallet.ui.screens.CollectiblesSegmentContent
import com.bawa.wallet.ui.screens.NftDetailContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * G20 evidence: the Collectibles pack — hide via long-press with
 * Undo, the Hidden view's two buckets with Unhide, media-state
 * tiles, the degraded snapshot body, and the detail's
 * provenance order + preflight Blocked (zero-address) state.
 *
 * The preflight Ready path needs a live RPC (ownerOf + simulate
 * + estimate against a stub/fork); it is on the VM checklist in
 * branches/G20-collectibles-pack.md — here the zero-address
 * Blocked path is exercised because it resolves before any RPC.
 */
class G20CollectiblesPackTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun item(
        tokenId: String,
        name: String? = "Seal #$tokenId",
        imageUrl: String? = null,
        contract: String = "0x1111111111111111111111111111111111111111",
        collectionName: String? = "Harbour Seals",
        description: String? = null,
    ) = NftItem(
        chainId = 1,
        contract = contract,
        tokenId = tokenId,
        name = name,
        imageUrl = imageUrl,
        collectionName = collectionName,
        collectionSymbol = "SEAL",
        tokenType = "ERC-721",
        description = description,
        attributes = emptyList(),
    )

    private fun spamCollection(): NftCollection {
        val bare = NftItem(
            chainId = 1,
            contract = "0x3333333333333333333333333333333333333333",
            tokenId = "9",
            name = null,
            imageUrl = null,
            collectionName = null,
            collectionSymbol = null,
            tokenType = "ERC-721",
            description = null,
            attributes = emptyList(),
            // DR-06: absence-spam only fires on Blockscout.
            source = NftLeg.BLOCKSCOUT,
        )
        return NftCollection(bare.contract, null, null, "ERC-721", listOf(bare), bare.chainId)
    }

    @Test
    fun hideViaLongPressThenUndoRestores() {
        val rules = mutableStateOf<Set<NftHideKey>>(emptySet())
        rule.setContent {
            BawaWalletTheme {
                Surface {
                    CollectiblesSegmentContent(
                        sections = listOf(
                            Chain.ETHEREUM to WalletViewModel.NftUiState(
                                chainId = 1,
                                collections = NftService.group(listOf(item("7"), item("8"))),
                            ),
                        ),
                        query = "",
                        onQuery = {},
                        onOpenItem = { _, _ -> },
                        hideRules = rules.value,
                        onHideItem = { rules.value = NftHideRules.addItemHide(rules.value, it) },
                        onHideContract = { rules.value = NftHideRules.addContractHide(rules.value, it) },
                        onUnhide = { rules.value = NftHideRules.removeForItem(rules.value, it) },
                    )
                }
            }
        }
        rule.onNodeWithText("Seal #7").assertExists()
        // The unified count excludes nothing yet: 2 visible.
        rule.onNodeWithText("2").assertExists()
        // VA-13: no ⋮ disc — long-press the tile (it keeps
        // the overflow tag) opens the same hide menu.
        rule.onNodeWithTag("nft-overflow-1:0x1111111111111111111111111111111111111111:7")
            .performTouchInput { longClick() }
        rule.onNodeWithText("Hide this item").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Seal #7").assertDoesNotExist()
        rule.onNodeWithText("1").assertExists()
        save("g20-after-hide.png")
        // Undo restores the tile and the count.
        rule.onNodeWithText("Undo").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Seal #7").assertExists()
        rule.onNodeWithText("2").assertExists()
    }

    @Test
    fun hiddenViewBucketsAndUnhide() {
        val hiddenItem = item("7")
        val rules = mutableStateOf<Set<NftHideKey>>(NftHideRules.addItemHide(emptySet(), hiddenItem))
        rule.setContent {
            BawaWalletTheme {
                Surface {
                    CollectiblesSegmentContent(
                        sections = listOf(
                            Chain.ETHEREUM to WalletViewModel.NftUiState(
                                chainId = 1,
                                collections = listOf(
                                    NftService.group(listOf(hiddenItem, item("8"))).first(),
                                    spamCollection(),
                                ),
                            ),
                        ),
                        query = "",
                        onQuery = {},
                        onOpenItem = { _, _ -> },
                        hideRules = rules.value,
                        onHideItem = { rules.value = NftHideRules.addItemHide(rules.value, it) },
                        onHideContract = { rules.value = NftHideRules.addContractHide(rules.value, it) },
                        onUnhide = { rules.value = NftHideRules.removeForItem(rules.value, it) },
                    )
                }
            }
        }
        // One hidden by the user + one suspected spam = 2 in
        // the hidden footer row; neither appears in the grid.
        // DU-8 adaptation (recorded in
        // branches/DU-8-onboarding-collectibles.md): the entry
        // is now the spec §5.11 footer row "Hidden items (N)"
        // at the segment's foot, where an outlined button
        // "Hidden (N)" stood above the grid; the tag and the
        // view behind it are unchanged.
        rule.onNodeWithText("Hidden items (2)").assertExists()
        rule.onNodeWithText("Seal #7").assertDoesNotExist()
        rule.onNodeWithTag("nft-hidden-entry").performClick()
        rule.onNodeWithText("Hidden by you", ignoreCase = true).assertExists()
        rule.onNodeWithText("Suspected spam", ignoreCase = true).assertExists()
        rule.onNodeWithText("look like spam airdrops", substring = true).assertExists()
        save("g20-hidden-view.png")
        // Unhide the user's item (first Unhide row), then the spam
        // row — both buckets empty out.
        rule.onAllNodesWithText("Unhide")[0].performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Nothing hidden by you.", substring = true).assertExists()
        rule.onAllNodesWithText("Unhide")[0].performClick()
        rule.waitForIdle()
        rule.onNodeWithText("No suspected spam.", substring = true).assertExists()
    }

    @Test
    fun mediaStateTilesKeepLabels() {
        rule.setContent {
            BawaWalletTheme {
                Surface {
                    CollectiblesSegmentContent(
                        sections = listOf(
                            Chain.ETHEREUM to WalletViewModel.NftUiState(
                                chainId = 1,
                                collections = NftService.group(
                                    listOf(
                                        item("1", name = "NoPic #1", imageUrl = null),
                                        item(
                                            "2",
                                            name = "DataPic #2",
                                            imageUrl = "data:image/svg+xml;base64,PHN2Zy8+",
                                        ),
                                        item(
                                            "3",
                                            name = "SvgPic #3",
                                            imageUrl = "https://example.com/art.svg",
                                        ),
                                    ),
                                ),
                            ),
                        ),
                        query = "",
                        onQuery = {},
                        onOpenItem = { _, _ -> },
                    )
                }
            }
        }
        // RETEST10H VA-28: the tile fallback is the collection
        // name under its initial — "No image" / "Unsupported
        // media" pills are retired as card content (the media
        // classification itself is NftMediaPolicyTest's pin).
        // All three states (no image, data: URI, .svg) keep a
        // labelled tile: collection fallback + item title.
        org.junit.Assert.assertEquals(
            3,
            rule.onAllNodesWithText("Harbour Seals").fetchSemanticsNodes().size,
        )
        rule.onNodeWithText("NoPic #1").assertExists()
        rule.onNodeWithText("DataPic #2").assertExists()
        rule.onNodeWithText("SvgPic #3").assertExists()
        rule.onNodeWithText("No image").assertDoesNotExist()
        rule.onNodeWithText("Unsupported media").assertDoesNotExist()
        save("g20-media-states.png")
    }

    @Test
    fun degradedSnapshotBodyShowsSavedHoldings() {
        val saved = NftService.group(listOf(item("7"), item("8")))
        rule.setContent {
            BawaWalletTheme {
                Surface {
                    CollectiblesSegmentContent(
                        sections = listOf(
                            Chain.ETHEREUM to WalletViewModel.NftUiState(
                                chainId = 1,
                                error = "HTTP 500",
                            ),
                        ),
                        query = "",
                        onQuery = {},
                        onOpenItem = { _, _ -> },
                        snapshots = mapOf(1L to saved),
                    )
                }
            }
        }
        rule.onNodeWithText("couldn’t refresh — saved holdings shown", substring = true)
            .assertExists()
        rule.onNodeWithTag("nft-retry-1").assertExists()
        // Missing never reads as zero: saved holdings show, count partial.
        rule.onNodeWithText("2+").assertExists()
        rule.onNodeWithText("Seal #7").assertExists()
        save("g20-degraded.png")
    }

    @Test
    fun detailProvenanceAndZeroAddressBlocked() {
        val owner = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
        rule.setContent {
            BawaWalletTheme {
                Surface {
                    NftDetailContent(
                        item = item("7"),
                        chain = Chain.ETHEREUM,
                        transferState = WalletViewModel.NftTransferState.Idle,
                        onTransfer = { _, _ -> },
                        onBack = {},
                        ownerAddress = owner,
                    )
                }
            }
        }
        // Provenance block: label + contract/owner AddressBlocks.
        rule.onNodeWithText("Provenance", ignoreCase = true).assertExists()
        rule.onNodeWithTag("nft-contract-address").assertExists()
        rule.onNodeWithTag("nft-owner-address").assertExists()
        rule.onNodeWithText("Held by this account", substring = true).assertExists()
        // The final send is disabled until a Ready preflight.
        rule.onNodeWithTag("nft-transfer-confirm").performScrollTo().assertIsNotEnabled()
        // Zero address → Blocked, before any RPC is attempted.
        rule.onNodeWithTag("nft-transfer-to").performScrollTo()
            .performTextInput("0x0000000000000000000000000000000000000000")
        rule.onNodeWithTag("nft-transfer-review").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("The zero address can't receive a collectible.").assertExists()
        rule.onNodeWithTag("nft-transfer-confirm").assertIsNotEnabled()
        save("g20-detail-preflight-blocked.png")
    }
}
