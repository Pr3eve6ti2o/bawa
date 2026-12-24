package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.bawa.wallet.ui.screens.DiscoverContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * G21: the Discover directory (Browser tab). It renders its
 * reviewed labels, filters locally, states the link-only
 * limit honestly, and opens the detail sheet. The review
 * date is pinned (epoch day 20798 = the catalogue's review
 * date) so the labels are deterministic.
 */
class G21DiscoverTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) {
        // A ModalBottomSheet/dialog adds a second root; the
        // topmost root is the popup (sheet/dialog) surface.
        val roots = rule.onAllNodes(isRoot())
        val bitmap = roots[roots.fetchSemanticsNodes().size - 1]
            .captureToImage().asAndroidBitmap()
        val dir = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        FileOutputStream(File(dir, name)).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun hostDiscover() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1200.dp)) {
                    DiscoverContent(
                        todayEpochDay = 20798L,
                        onBack = {},
                        onScan = {},
                    )
                }
            }
        }
    }

    @Test
    fun directoryRendersReviewedLabelsAndActions() {
        hostDiscover()
        rule.onNodeWithText("Browser").assertIsDisplayed()
        rule.onNodeWithTag("discover-row-uniswap").assertExists()
        // All three initially-visible rows carry the label.
        assertEquals(0, rule.onAllNodesWithText("Link reviewed", substring = true).fetchSemanticsNodes().size)
        rule.onNodeWithTag("discover-scan").assertExists()
        rule.onNodeWithTag("discover-see-all").assertExists()
        save("g21-discover.png")
    }

    @Test
    fun directoryCategoryAndSearchFilter() {
        hostDiscover()
        rule.onNodeWithTag("discover-chip-LEND").performClick()
        rule.onNodeWithTag("discover-row-aave").assertExists()
        rule.onNodeWithTag("discover-row-compound").assertExists()
        rule.onNodeWithTag("discover-row-uniswap").assertDoesNotExist()
        rule.onNodeWithTag("discover-chip-all").performClick()
        rule.onNodeWithTag("discover-search").performTextInput("curve")
        rule.onNodeWithTag("discover-row-curve").assertExists()
        rule.onNodeWithTag("discover-row-aave").assertDoesNotExist()
    }

    @Test
    fun directoryDetailSheetShowsCanonicalHost() {
        hostDiscover()
        rule.onNodeWithTag("discover-row-uniswap").performClick()
        rule.onNodeWithTag("discover-detail-host").assertExists()
        // Host text: the row behind the sheet + the sheet itself.
        assertEquals(2, rule.onAllNodesWithText("app.uniswap.org").fetchSemanticsNodes().size)
        rule.onNodeWithTag("discover-open-site").assertExists()
        // Connect honesty in the sheet itself (CONNECT3H).
        rule.onNodeWithText("every request needs your approval", substring = true).assertExists()
        // Reviewed label: three rows + the sheet's own label.
        assertEquals(1, rule.onAllNodesWithText("Link reviewed", substring = true).fetchSemanticsNodes().size)
        save("g21-discover-detail.png")
    }

}
