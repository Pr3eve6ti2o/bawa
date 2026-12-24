package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.ui.screens.HouseDetailsExpander
import com.bawa.wallet.ui.screens.HouseFilterButton
import com.bawa.wallet.ui.screens.HouseInfoRow
import com.bawa.wallet.ui.screens.HouseRow
import com.bawa.wallet.ui.screens.StripCell
import com.bawa.wallet.ui.screens.StripRow
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * DU-0 evidence: house-kit vocabulary (B7: UiKit2 deleted) renders and
 * behaves — the strip's cells route their taps, the hub row
 * routes its tap, the filter badge shows only while filters
 * are active, sheet facts render label + value, and the
 * details expander folds and unfolds its content.
 *
 * These are COMPONENT harness captures (labelled as such in
 * branches/DU-0-foundation.md) — they prove the components,
 * not an app screen; DU-1's class proves the first real
 * screen built from them.
 */
class DU0UiKit2Test {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    @Composable
    private fun Kit(dark: Boolean) {
        BawaWalletTheme(darkTheme = dark) {
            Surface(modifier = Modifier.width(360.dp)) {
                Column {
                    StripRow(
                        cells = listOf(
                            StripCell(
                                label = "Network fee",
                                value = "Typical",
                                testTag = "du0-strip-fees",
                                onClick = { stripTaps++ },
                            ),
                            StripCell(
                                label = "Approvals",
                                value = "None in checked pairs",
                                testTag = "du0-strip-approvals",
                                onClick = {},
                            ),
                        ),
                        modifier = Modifier.testTag("du0-strip"),
                    )
                    HouseRow(
                        title = "Appearance",
                        value = "System",
                        chevron = true,
                        testTag = "du0-hub",
                        onClick = { hubTaps++ },
                    )
                    HouseFilterButton(
                        activeCount = filterCount,
                        testTag = "du0-filter",
                        onClick = {},
                    )
                    HouseInfoRow("Total", "Tracked token value")
                    HouseDetailsExpander(testTag = "du0-expander") {
                        Text("Nonce · 7")
                    }
                }
            }
        }
    }

    private var stripTaps = 0
    private var hubTaps = 0
    private var filterCount = 0

    // (VM verification fix, 4 Dec: the original test called
    // setContent twice — light, then dark — which
    // createComposeRule forbids. Split into two tests,
    // assertions unchanged.)
    @Test
    fun vocabularyRendersAndRoutesLight() {
        stripTaps = 0
        hubTaps = 0
        filterCount = 2
        rule.setContent { Kit(dark = false) }
        rule.onNodeWithText("Network fee").assertExists()
        rule.onNodeWithText("Typical").assertExists()
        rule.onNodeWithText("Approvals").assertExists()
        rule.onNodeWithText("None in checked pairs").assertExists()
        rule.onNodeWithText("Appearance").assertExists()
        rule.onNodeWithText("System").assertExists()
        // The filter badge shows the active count.
        rule.onNodeWithText("2").assertExists()
        rule.onNodeWithText("Tracked token value").assertExists()
        // The expander starts folded: its content is absent,
        // not merely hidden.
        rule.onNodeWithText("Nonce · 7").assertDoesNotExist()
        save("du0-uikit2-light.png")

        rule.onNodeWithTag("du0-strip-fees").performClick()
        assertEquals(1, stripTaps)
        rule.onNodeWithTag("du0-hub").performClick()
        assertEquals(1, hubTaps)
        rule.onNodeWithTag("du0-expander").performClick()
        rule.onNodeWithText("Nonce · 7").assertExists()
    }

    @Test
    fun vocabularyRendersDark() {
        rule.setContent { Kit(dark = true) }
        rule.onNodeWithText("Network fee").assertExists()
        save("du0-uikit2-dark.png")
    }

    @Test
    fun filterBadgeHidesWhenNothingIsActive() {
        filterCount = 0
        rule.setContent { Kit(dark = false) }
        rule.onNodeWithText("Filters").assertExists()
        rule.onNodeWithText("2").assertDoesNotExist()
    }
}
