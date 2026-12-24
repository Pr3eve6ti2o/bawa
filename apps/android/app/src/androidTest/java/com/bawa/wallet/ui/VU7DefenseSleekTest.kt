package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.bawa.wallet.ui.screens.DefenseDetailSheetContent
import com.bawa.wallet.ui.screens.DefenseReportContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * VU7b: the Defense declutter — six compact rows (title +
 * status chip + one-line summary) on the surface, and every
 * G5 explanation asserted verbatim in the row's detail sheet
 * content. Light + dark captures prove the decluttered rows.
 *
 * BF2: the rows are icon + title + chip only; the summaries
 * moved into the sheets (asserted there now).
 */
class VU7DefenseSleekTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun rows(screeningOn: Boolean = true) = DefensePolicy.rows(
        screeningOn = screeningOn,
        calldataOn = true,
        relationshipOn = true,
        ceilingPct = 30,
        gateSend = true,
        gateSwap = false,
        gateReveal = false,
        lastScreen = DefensePolicy.LastScreen(
            level = "CAUTION",
            flags = "mintable supply",
            failure = "",
            timeText = "14:02",
        ),
    )

    private fun content(dark: Boolean = false, onRowClick: (DefensePolicy.Row) -> Unit = {}) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.size(360.dp, 900.dp)) {
                    DefenseReportContent(rows(), onRowClick = onRowClick)
                }
            }
        }
    }

    @Test
    fun sleekRowsLight() {
        content()
        // Chips on the surface…
        assertEquals(
            3,
            rule.onAllNodesWithText("On").fetchSemanticsNodes().size,
        )
        // BF2 (adaptation, recorded in branches/BF2-defense.md):
        // the rows carry NO summary sentence anymore — the
        // summaries live in the detail sheets (asserted in
        // the sheet tests below).
        assertEquals(
            0,
            rule.onAllNodesWithText("Last result: CAUTION · 14:02")
                .fetchSemanticsNodes().size,
        )
        rule.onNodeWithText("Blocks above 30%").assertIsDisplayed()
        assertEquals(
            0,
            rule.onAllNodesWithText("50%+ is always blocked — no override")
                .fetchSemanticsNodes().size,
        )
        rule.onNodeWithText("One-time").assertIsDisplayed()
        rule.onNodeWithText("Checked live").assertIsDisplayed()
        // …and none of the six explanation paragraphs.
        assertEquals(
            0,
            rule.onAllNodesWithText("mintable supply", substring = true)
                .fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            rule.onAllNodesWithText("There is no stored result", substring = true)
                .fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            rule.onAllNodesWithText("never cached as a verdict", substring = true)
                .fetchSemanticsNodes().size,
        )
        save("vu7-defense-light.png")
    }

    @Test
    fun sleekRowsDark() {
        content(dark = true)
        // BF2: no summary sentence on the surface (dark too).
        assertEquals(
            0,
            rule.onAllNodesWithText("Last result: CAUTION · 14:02")
                .fetchSemanticsNodes().size,
        )
        rule.onNodeWithTag("defense-row-0").assertIsDisplayed()
        save("vu7-defense-dark.png")
    }

    @Test
    fun tappingARowReportsItForTheSheet() {
        var clicked: DefensePolicy.Row? = null
        content(onRowClick = { clicked = it })
        rule.onNodeWithTag("defense-row-0").performClick()
        rule.waitForIdle()
        assertTrue(clicked?.title == "Address & token checks")
    }

    @Test
    fun detailSheetCarriesTheVerbatimExplanation() {
        // The G3 pattern: the sheet's content pinned directly.
        val row = rows().first { it.title == "Address & token checks" }
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 600.dp)) {
                    DefenseDetailSheetContent(row)
                }
            }
        }
        rule.onNodeWithTag("defense-detail-sheet").assertIsDisplayed()
        // BF2: the row's summary line renders in the sheet,
        // above the verbatim detail text.
        rule.onNodeWithText("Last result: CAUTION · 14:02").assertIsDisplayed()
        rule.onNodeWithText(
            "Last result: CAUTION — mintable supply · 14:02",
        ).assertIsDisplayed()
        save("vu7-defense-sheet.png")
    }

    @Test
    fun detailSheetForAnOffCheckCarriesItsConsequence() {
        val row = rows(screeningOn = false)
            .first { it.title == "Address & token checks" }
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 600.dp)) {
                    DefenseDetailSheetContent(row)
                }
            }
        }
        rule.onNodeWithText("Off").assertIsDisplayed()
        rule.onNodeWithText(
            "Off — sends are not screened, and review screens say so.",
        ).assertIsDisplayed()
    }

    @Test
    fun detailSheetCarriesARecordedFailureVerbatim() {
        // The G5NativeScreenTest fixture: its full recorded text
        // used to be asserted on the report surface; it is the
        // sheet's text now, word for word (flags + failure kind).
        val row = DefensePolicy.rows(
            screeningOn = true,
            calldataOn = true,
            relationshipOn = true,
            ceilingPct = 30,
            gateSend = true,
            gateSwap = false,
            gateReveal = false,
            lastScreen = DefensePolicy.LastScreen(
                level = "UNAVAILABLE",
                flags = "address not indexed by screen",
                failure = "PERMANENT",
                timeText = "09:41",
            ),
        ).first { it.title == "Address & token checks" }
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 600.dp)) {
                    DefenseDetailSheetContent(row)
                }
            }
        }
        rule.onNodeWithText(
            "Last result: UNAVAILABLE — address not indexed by screen · 09:41 (check failed: permanent)",
        ).assertIsDisplayed()
    }
}
