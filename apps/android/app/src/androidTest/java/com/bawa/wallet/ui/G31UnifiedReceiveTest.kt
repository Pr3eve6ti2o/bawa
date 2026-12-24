package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.bawa.wallet.ui.screens.ReceiveAssetList
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * G31d (U16): the unified Receive entry's asset list — every
 * family listed with its network, the local search filtering
 * across families, the no-match state, and taps reporting the
 * tapped target (the routing onto ReceiveContent / NonEvmScreen
 * is ReceiveScreen's, driven in the real-app pass on the
 * branch file's VM checklist).
 */
class G31UnifiedReceiveTest {

    @get:Rule
    val rule = createComposeRule()

    private val targets = listOf(
        ReceiveAsset.Evm(1, null, "ETH", "Ethereum", "Ethereum"),
        ReceiveAsset.Evm(
            8453, "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913", "USDC", "USD Coin", "Base",
        ),
        ReceiveAsset.NonEvm("BTC", null, "BTC", "Bitcoin", "Bitcoin"),
        ReceiveAsset.NonEvm("SOL", null, "SOL", "Solana", "Solana"),
        ReceiveAsset.NonEvm(
            "SPL", "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v", "USDC", "USD Coin", "Solana",
        ),
    )

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun render(dark: Boolean = false, onSelect: (ReceiveAsset) -> Unit = {}) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.size(360.dp, 900.dp)) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        ReceiveAssetList(targets = targets, onBack = {}, onSelect = onSelect)
                    }
                }
            }
        }
    }

    @Test
    fun listShowsEveryFamilyWithItsNetwork() {
        render()
        rule.onNodeWithTag("receive-asset-evm-1-native").assertIsDisplayed()
        rule.onNodeWithTag("receive-asset-evm-8453-0x833589fcd6edb6e08f4c7c32d4f71b54bda02913")
            .assertIsDisplayed()
        rule.onNodeWithTag("receive-asset-nonevm-btc").assertIsDisplayed()
        rule.onNodeWithTag("receive-asset-nonevm-sol").assertIsDisplayed()
        rule.onNodeWithTag(
            "receive-asset-nonevm-spl-EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
        ).assertIsDisplayed()
        // R2 contract fix: title-only rows (makeover round 2)
        // retired the "BTC · Bitcoin" subtitle; the row title
        // is the name, the network rides the icon badge.
        rule.onNodeWithText("Bitcoin").assertIsDisplayed()
        rule.onNodeWithText("Base").assertIsDisplayed()
        save("g31d-receive-list.png")
    }

    @Test
    fun searchFiltersAcrossFamilies() {
        render()
        rule.onNodeWithTag("receive-search").performTextInput("solana")
        rule.onNodeWithTag("receive-asset-nonevm-sol").assertIsDisplayed()
        assertEquals(
            0,
            rule.onAllNodesWithTag("receive-asset-nonevm-btc").fetchSemanticsNodes().size,
        )
        save("g31d-receive-search.png")
    }

    @Test
    fun searchWithNoMatchSaysSo() {
        render()
        rule.onNodeWithTag("receive-search").performTextInput("dogecoin")
        rule.onNodeWithTag("receive-search-empty").assertIsDisplayed()
        rule.onNodeWithText("No assets match your search.").assertIsDisplayed()
    }

    @Test
    fun tapReportsTheTarget() {
        var selected: ReceiveAsset? = null
        render(onSelect = { selected = it })
        rule.onNodeWithTag("receive-asset-nonevm-btc").performClick()
        assertEquals(targets[2], selected)
    }

    @Test
    fun listRendersInDarkTheme() {
        render(dark = true)
        rule.onNodeWithTag("receive-asset-evm-1-native").assertIsDisplayed()
        save("g31d-receive-list-dark.png")
    }
}
