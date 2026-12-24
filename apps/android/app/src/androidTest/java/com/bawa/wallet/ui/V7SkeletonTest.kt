package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.ui.screens.ActivityFeedContent
import com.bawa.wallet.ui.screens.CollectiblesSegmentContent
import com.bawa.wallet.ui.screens.SkeletonApprovalCards
import com.bawa.wallet.ui.screens.SkeletonAssetRows
import com.bawa.wallet.ui.screens.SkeletonChart
import com.bawa.wallet.ui.screens.SkeletonHeroValue
import com.bawa.wallet.ui.screens.SkeletonHistoryRows
import com.bawa.wallet.ui.screens.SkeletonLines
import com.bawa.wallet.ui.screens.SkeletonQuoteBlock
import com.bawa.wallet.ui.screens.SkeletonStatsGrid
import com.bawa.wallet.ui.screens.SkeletonTileGrid
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * V7 evidence: the skeleton kit's variants rendered in a
 * harness (light + dark), plus two REAL surfaces in their
 * loading states — the U11 activity feed before its first
 * sections publish, and a Collectibles chain body mid-load.
 * The load-bearing assertion is the audit's exit shape: no
 * visible "Loading" text anywhere — the word survives only
 * as the skeleton groups' accessibility description, which
 * onAllNodesWithText does not match.
 */
@OptIn(ExperimentalTestApi::class)
class V7SkeletonTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun assertNoVisibleLoadingText() {
        assertTrue(
            "a visible \"Loading\" text node survived V7",
            rule.onAllNodesWithText("Loading", substring = true)
                .fetchSemanticsNodes().isEmpty(),
        )
    }

    @Composable
    private fun KitPartOne() {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Asset rows", style = MaterialTheme.typography.titleSmall)
            SkeletonAssetRows(count = 2)
            Spacer(Modifier.height(16.dp))
            Text("History rows", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            SkeletonHistoryRows(count = 2)
            Spacer(Modifier.height(16.dp))
            Text("NFT tiles", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            SkeletonTileGrid(count = 2)
            Spacer(Modifier.height(16.dp))
            Text("Chart", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            SkeletonChart(height = 72.dp)
        }
    }

    @Composable
    private fun KitPartTwo() {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Hero value", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            SkeletonHeroValue()
            Spacer(Modifier.height(16.dp))
            Text("Market stats", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            SkeletonStatsGrid()
            Spacer(Modifier.height(16.dp))
            Text("Swap quote", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            SkeletonQuoteBlock()
            Spacer(Modifier.height(16.dp))
            Text("Detail lines", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            SkeletonLines(count = 2)
            Spacer(Modifier.height(16.dp))
            Text("Approval cards", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            SkeletonApprovalCards(count = 1)
        }
    }

    @Test
    fun captureSkeletonsLight() {
        rule.setContent {
            BawaWalletTheme {
                Surface { KitPartOne() }
            }
        }
        rule.onNodeWithText("Asset rows").assertExists()
        assertNoVisibleLoadingText()
        save("v7-skeletons.png")
    }

    @Test
    fun captureSkeletonsDark() {
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(color = Color(0xFF0C0D10)) { KitPartOne() }
            }
        }
        rule.onNodeWithText("Asset rows").assertExists()
        assertNoVisibleLoadingText()
        save("v7-skeletons-dark.png")
    }

    @Test
    fun captureSkeletonSurfacesLight() {
        rule.setContent {
            BawaWalletTheme {
                Surface { KitPartTwo() }
            }
        }
        rule.onNodeWithText("Hero value").assertExists()
        assertNoVisibleLoadingText()
        save("v7-skeletons-2.png")
    }

    @Test
    fun activityLoadingStateShowsSkeletonNotText() {
        rule.setContent {
            BawaWalletTheme {
                Surface {
                    ActivityFeedContent(
                        sections = emptyList(),
                        prices = emptyMap(),
                        notes = emptyMap(),
                        onOpen = {},
                        onBack = {},
                    )
                }
            }
        }
        rule.onNodeWithText("Activity").assertExists()
        assertNoVisibleLoadingText()
        save("v7-activity-loading.png")
    }

    @Test
    fun collectiblesLoadingStateShowsSkeletonNotText() {
        val sections = listOf(
            Chain.ETHEREUM to WalletViewModel.NftUiState(chainId = 1L, loading = true),
        )
        rule.setContent {
            BawaWalletTheme {
                Surface {
                    CollectiblesSegmentContent(
                        sections = sections,
                        query = "",
                        onQuery = {},
                        onOpenItem = { _, _ -> },
                    )
                }
            }
        }
        assertNoVisibleLoadingText()
        save("v7-collectibles-loading.png")
    }
}
