package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import com.bawa.wallet.WalletApplication
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.nft.NftHideKey
import com.bawa.wallet.nft.NftHideRules
import com.bawa.wallet.nft.NftItem
import com.bawa.wallet.nft.NftService
import com.bawa.wallet.ui.screens.CollectiblesSegmentContent
import com.bawa.wallet.ui.screens.OnboardingScreen
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

// F5 (DL-209): split from DU8OnboardingCollectiblesTest.kt — one class per file,
// so `-e class <Name>` selects exactly what it names.

/**
 * DU-8 (fixture harness — the segment's own shipped
 * composition with fixture gallery data, the B26/U10/G20
 * evidence pattern for this surface; NOT a real-app screen):
 * the Collectibles chrome after alignment — the Assets-style
 * toolbar count, the grid with name-only tiles, the Hidden
 * footer row, and the designed empty state whose Receive
 * action fires the host callback. The dark Welcome capture
 * also lives here (the Welcome step's own composition under
 * the dark theme; its light capture is the real-app one in
 * DU8WelcomeFlowTest).
 */
class DU8CollectiblesHarnessTest {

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

    private fun grid(dark: Boolean) {
        val items = listOf(item("7"), item("8"), item("9"))
        val rules = mutableStateOf<Set<NftHideKey>>(
            NftHideRules.addItemHide(emptySet(), items[2]),
        )
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface {
                    CollectiblesSegmentContent(
                        sections = listOf(
                            Chain.ETHEREUM to WalletViewModel.NftUiState(
                                chainId = 1,
                                collections = NftService.group(items),
                            ),
                        ),
                        query = "",
                        onQuery = {},
                        onOpenItem = { _, _ -> },
                        hideRules = rules.value,
                        onHideItem = { rules.value = NftHideRules.addItemHide(rules.value, it) },
                        onHideContract = {
                            rules.value = NftHideRules.addContractHide(rules.value, it)
                        },
                        onUnhide = { rules.value = NftHideRules.removeForItem(rules.value, it) },
                    )
                }
            }
        }
    }

    @Test
    fun gridToolbarFooterRowLight() {
        grid(dark = false)
        // The toolbar count is the visible-only count (the
        // hidden item never inflates it), in the Assets
        // grammar.
        rule.onNodeWithText("NFT owned").assertIsDisplayed()
        rule.onNodeWithTag("nft-owned-count", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("Seal #7").assertExists()
        // The tile's second text line is gone — the name is
        // the tile's only text.
        rule.onNodeWithText("Token #7").assertDoesNotExist()
        // The Hidden entry is the footer row, spec wording.
        rule.onNodeWithText("Hidden items (1)").assertExists()
        rule.onNodeWithTag("nft-hidden-entry").assertExists()
        du8SaveCapture(rule, "du8-collectibles-grid-light.png")
        // The footer row opens the same G20 Hidden view.
        rule.onNodeWithTag("nft-hidden-entry").performClick()
        rule.onNodeWithTag("nft-hidden-view").assertExists()
    }

    @Test
    fun gridDark() {
        grid(dark = true)
        rule.onNodeWithText("NFT owned").assertIsDisplayed()
        rule.onNodeWithTag("nft-owned-count", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("Hidden items (1)").assertExists()
        du8SaveCapture(rule, "du8-collectibles-grid-dark.png")
    }

    private fun empty(dark: Boolean, onReceive: () -> Unit) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface {
                    CollectiblesSegmentContent(
                        sections = listOf(
                            Chain.ETHEREUM to WalletViewModel.NftUiState(
                                chainId = 1,
                                collections = emptyList(),
                            ),
                        ),
                        query = "",
                        onQuery = {},
                        onOpenItem = { _, _ -> },
                        onReceive = onReceive,
                    )
                }
            }
        }
    }

    @Test
    fun emptyStateLight() {
        var received = false
        empty(dark = false, onReceive = { received = true })
        rule.onNodeWithText("No collectibles yet").assertIsDisplayed()
        du8SaveCapture(rule, "du8-collectibles-empty-light.png")
        rule.onNodeWithTag("nft-empty-receive").performClick()
        assertTrue(received)
    }

    @Test
    fun emptyStateDark() {
        empty(dark = true, onReceive = {})
        rule.onNodeWithText("No collectibles yet").assertIsDisplayed()
        du8SaveCapture(rule, "du8-collectibles-empty-dark.png")
    }

    @Test
    fun welcomeDarkHarness() {
        val app = InstrumentationRegistry.getInstrumentation()
            .targetContext.applicationContext as WalletApplication
        val vm = WalletViewModel(app)
        rule.setContent {
            BawaWalletTheme(darkTheme = true) {
                Surface {
                    OnboardingScreen(
                        vm = vm,
                        biometricAvailable = false,
                        onRequestBiometricCipher = {},
                    )
                }
            }
        }
        rule.onNodeWithText("Create new wallet").assertIsDisplayed()
        rule.onNodeWithText("Import recovery phrase").assertIsDisplayed()
        du8SaveCapture(rule, "du8-welcome-dark.png")
    }
}
