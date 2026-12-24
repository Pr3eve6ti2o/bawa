package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.ui.screens.DataDetailsContent
import com.bawa.wallet.ui.screens.HomeEmptyState
import com.bawa.wallet.ui.screens.HomeListHeader
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * G3 evidence: the list header's interactions (sort menu,
 * the Cached tag), the Data details sheet's content (scope,
 * statuses, exclusions, method), and the empty state's
 * action buttons. Sort/small-balance decisions themselves
 * are JVM-pinned in HomePolicyTest; this class proves the
 * pixels and the wiring.
 *
 * DU-1 adaptation (recorded in branches/DU-1-home.md): the
 * header's search toggle and in-list filter field are
 * deleted — the global search field is the one search on
 * Home — so the header's search parameters are gone from
 * every call below and the typing test became an absence
 * assertion.
 */
class G3HomeListTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    @Test
    fun headerShowsCountCachedTagAndSortLabel() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.width(360.dp)) {
                    HomeListHeader(
                        count = 7,
                        cached = true,
                        sortMode = HomeSort.VALUE,
                        hideBalances = false,
                        onSort = {},
                    )
                }
            }
        }
        rule.onNodeWithText("7 assets").assertExists()
        rule.onNodeWithText("Cached").assertExists()
        rule.onNodeWithText("Sort: Value").assertExists()
        save("g3-header.png")
    }

    @Test
    fun sortMenuSelectsAndNoSearchToggleExists() {
        var chosen: HomeSort? = null
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.width(360.dp)) {
                    HomeListHeader(
                        count = 3,
                        cached = false,
                        sortMode = HomeSort.VALUE,
                        hideBalances = false,
                        onSort = { chosen = it },
                    )
                }
            }
        }
        rule.onNodeWithTag("home-sort").performClick()
        rule.onNodeWithText("Name").performClick()
        assertEquals(HomeSort.NAME, chosen)
        // DU-1: the duplicated in-list search is gone — the
        // toggle and its field must not exist in the header.
        rule.onNodeWithTag("home-search-toggle").assertDoesNotExist()
        rule.onNodeWithTag("home-search-field").assertDoesNotExist()
    }

    @Test
    fun hiddenBalancesWithdrawAmountSortsFromTheMenu() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.width(360.dp)) {
                    HomeListHeader(
                        count = 3,
                        cached = false,
                        sortMode = HomeSort.NAME,
                        hideBalances = true,
                        onSort = {},
                    )
                }
            }
        }
        rule.onNodeWithTag("home-sort").performClick()
        rule.onNodeWithText("Name").assertExists()
        // The amount-based options are not offered while hidden.
        rule.onAllNodes(hasText("24h change")).fetchSemanticsNodes().let {
            assertEquals(0, it.size)
        }
    }

    @Test
    fun dataDetailsStatesScopeStatusesAndExclusions() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.width(360.dp)) {
                    DataDetailsContent(
                        accountShort = "0xF278…1cdb",
                        networksChecked = 12,
                        assetsListed = 9,
                        balancesText = "Updated 10:32",
                        feesText = "Typical · Ethereum",
                        approvalsText = "None in checked pairs",
                        pendingCount = 1,
                    )
                }
            }
        }
        rule.onNodeWithText("Data details").assertExists()
        rule.onNodeWithText("Updated 10:32").assertExists()
        rule.onNodeWithText("Typical · Ethereum").assertExists()
        rule.onNodeWithText("None in checked pairs").assertExists()
        rule.onNodeWithText("1 pending").assertExists()
        rule.onNodeWithText("not a profit figure", substring = true).assertExists()
        rule.onNodeWithText("doesn't track is not seen", substring = true).assertExists()
        save("g3-data-details.png")
    }

    @Test
    fun emptyStateActsInsteadOfInstructing() {
        var receives = 0
        var refreshes = 0
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.width(360.dp)) {
                    Column {
                        HomeEmptyState(
                            onReceive = { receives++ },
                            onRefresh = { refreshes++ },
                        )
                    }
                }
            }
        }
        // R1: art + 3-word heading + Refresh; no second
        // Receive (the nav is home's one Receive).
        rule.onNodeWithText("No assets yet").assertExists()
        rule.onNodeWithTag("home-empty-receive").assertDoesNotExist()
        rule.onNodeWithTag("home-empty-refresh").performClick()
        assertEquals(0, receives)
        assertEquals(1, refreshes)
        save("g3-empty-state.png")
    }
}
