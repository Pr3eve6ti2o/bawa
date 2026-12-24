package com.bawa.wallet.ui

import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import com.bawa.wallet.ui.screens.DefenseReportContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * G5: the Defense report renders the policy's rows — a
 * recorded screen result with its time, the live-read
 * approvals row, the ceiling's absolute block — and an off
 * check reads Off with its consequence, never a green tick.
 *
 * VU7 adaptations (recorded in branches/VU7b-defense-sleek.md):
 * the surface now shows each row's summary, not its full
 * detail — the screening summary drops the flags, and the off
 * consequence paragraph moved to the row's detail sheet. The
 * verbatim detail texts are asserted in the sheet by
 * VU7DefenseSleekTest; the JVM DefensePolicyTest still pins
 * every detailText byte-for-byte.
 */
class G5DefenseReportTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    @Test
    fun reportShowsRecordedResultAndLiveRows() {
        val rows = DefensePolicy.rows(
            screeningOn = true,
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
        rule.setContent {
            BawaWalletTheme {
                Surface { DefenseReportContent(rows) }
            }
        }
        rule.onNodeWithText("Address & token checks").assertIsDisplayed()
        // BF2 (adaptation, recorded in branches/BF2-defense.md):
        // the surface carries NO summary sentence anymore —
        // the summary (level + time) renders in the row's
        // detail sheet; the flags stay there too, verbatim.
        assertEquals(
            0,
            rule.onAllNodesWithText("Last result: CAUTION · 14:02")
                .fetchSemanticsNodes().size,
        )
        rule.onNodeWithText("Blocks above 30%").assertIsDisplayed()
        rule.onNodeWithText("Checked live").assertIsDisplayed()
        save("g5-defense-report.png")
    }

    @Test
    fun offCheckReadsOffWithItsConsequence() {
        val rows = DefensePolicy.rows(
            screeningOn = false,
            calldataOn = true,
            relationshipOn = true,
            ceilingPct = 30,
            gateSend = false,
            gateSwap = false,
            gateReveal = false,
            lastScreen = null,
        )
        rule.setContent {
            BawaWalletTheme {
                Surface { DefenseReportContent(rows) }
            }
        }
        // (VM verification fix, 4 Dec: W2C2's allowlist row
        // also reads "Off" in this fixture — the mode defaults
        // off — so "Off" now matches two nodes: the screening
        // row's chip and the allowlist row. The screening
        // row's own consequence is the "Not running" summary
        // below, which remains unique to it.)
        assertEquals(
            2,
            rule.onAllNodesWithText("Off").fetchSemanticsNodes().size,
        )
        // BF2 (adaptation): the "Not running" summary moved
        // to the row's detail sheet with every other summary;
        // the full consequence text is asserted there too
        // (VU7DefenseSleekTest).
        assertEquals(
            0,
            rule.onAllNodesWithText("Not running").fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            rule.onAllNodesWithText(
                "Off — sends are not screened, and review screens say so.",
            ).fetchSemanticsNodes().size,
        )
        save("g5-defense-report-off.png")
    }
}
