package com.bawa.wallet.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.nft.NftItem
import com.bawa.wallet.ui.screens.ExtraWordSection
import com.bawa.wallet.ui.screens.NftDetailContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Rule
import org.junit.Test

/**
 * BUGFIX B2 captures: the extra-word section (CORE-025/103)
 * and the ERC-1155 send surface (CORE-315), fixture-rendered
 * like B26's detail capture.
 */
class BugfixB2CaptureTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun captureExtraWordSection() {
        rule.setContent {
            BawaWalletTheme {
                Surface {
                    var value by remember { mutableStateOf("my extra word") }
                    var confirm by remember { mutableStateOf("") }
                    Column(modifier = Modifier.padding(24.dp)) {
                        ExtraWordSection(
                            value = value,
                            onValueChange = { value = it },
                            line = PassphrasePolicy.CREATE_LINE,
                            confirmValue = confirm,
                            onConfirmChange = { confirm = it },
                            error = null,
                        )
                    }
                }
            }
        }
        rule.onNodeWithText(PassphrasePolicy.SECTION_TITLE).assertIsDisplayed()
        rule.onNodeWithTag("extra-word-field").assertIsDisplayed()
        rule.onNodeWithTag("extra-word-confirm").assertIsDisplayed()
        saveRootCapture(rule, "b2-extra-word.png")
    }

    @Test
    fun captureErc1155Detail() {
        val item = NftItem(
            chainId = 1,
            contract = "0x1111111111111111111111111111111111111111",
            tokenId = "8",
            name = "Harbour Seal",
            imageUrl = null,
            collectionName = "Harbour Seals",
            collectionSymbol = "SEAL",
            tokenType = "ERC-1155",
            description = null,
            attributes = emptyList(),
            amount = "5",
        )
        rule.setContent {
            BawaWalletTheme {
                Surface {
                    NftDetailContent(
                        item = item,
                        chain = Chain.ETHEREUM,
                        transferState = WalletViewModel.NftTransferState.Idle,
                        onTransfer = { _, _ -> },
                        onBack = {},
                        ownerAddress = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb",
                    )
                }
            }
        }
        rule.onNodeWithTag("nft-transfer-copies").performScrollTo()
        rule.onNodeWithText("You hold 5 copies.").assertIsDisplayed()
        rule.onNodeWithText("Copies to send").assertIsDisplayed()
        saveRootCapture(rule, "b2-erc1155.png")
    }
}
