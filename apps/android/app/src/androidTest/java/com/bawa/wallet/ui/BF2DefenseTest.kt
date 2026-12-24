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
import androidx.compose.ui.unit.dp
import com.bawa.wallet.ui.screens.DefenseDetailSheetContent
import com.bawa.wallet.ui.screens.DefenseReportContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * BF2: the Defense report goes visual — each row is icon +
 * title + status chip with NO summary sentence on the
 * surface. The summaries render in the rows' detail sheets,
 * above the verbatim detail text (which DefensePolicyTest
 * pins byte-identical on the JVM side). A summary that only
 * repeats its chip word is not duplicated in the sheet.
 */
class BF2DefenseTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun rows() = DefensePolicy.rows(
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

    private fun report(dark: Boolean = false) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.size(360.dp, 900.dp)) {
                    DefenseReportContent(rows(), onRowClick = {})
                }
            }
        }
    }

    @Test
    fun rowsAreIconTitleChipOnlyLight() {
        report()
        // Titles + chips on the surface…
        rule.onNodeWithText("Address & token checks").assertIsDisplayed()
        rule.onNodeWithText("Price limit").assertIsDisplayed()
        rule.onNodeWithText("Blocks above 30%").assertIsDisplayed()
        rule.onNodeWithText("Checked live").assertIsDisplayed()
        rule.onNodeWithText("One-time").assertIsDisplayed()
        assertEquals(
            3,
            rule.onAllNodesWithText("On").fetchSemanticsNodes().size,
        )
        rule.onNodeWithTag("defense-row-0").assertIsDisplayed()
        // NOTE (VM verification fix, recorded in BF2's
        // branch file): the first draft also asserted the
        // "defense-approvals" button here — but that button
        // is rendered by DefenseScreen, not by the
        // DefenseReportContent this harness hosts, so the
        // node never existed in this composition. The
        // button is untouched by BF2 and is exercised via
        // the real-app Settings → Defense navigation.
        // …and not one summary sentence.
        listOf(
            "Last result: CAUTION · 14:02",
            "Runs before every swap signature",
            "Compared against your confirmed sends at review",
            "50%+ is always blocked — no override",
            "Send shown · Swap not shown yet · Phrase reveal not shown yet",
            "Read from the chain when you open approvals",
        ).forEach { summary ->
            assertEquals(
                0,
                rule.onAllNodesWithText(summary).fetchSemanticsNodes().size,
            )
        }
        save("bf2-defense-light.png")
    }

    @Test
    fun rowsAreIconTitleChipOnlyDark() {
        report(dark = true)
        rule.onNodeWithText("Address & token checks").assertIsDisplayed()
        assertEquals(
            0,
            rule.onAllNodesWithText("Last result: CAUTION · 14:02")
                .fetchSemanticsNodes().size,
        )
        save("bf2-defense-dark.png")
    }

    @Test
    fun ceilingSummaryLivesInItsSheet() {
        val row = rows().first { it.title == "Price limit" }
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 600.dp)) {
                    DefenseDetailSheetContent(row)
                }
            }
        }
        rule.onNodeWithTag("defense-detail-sheet").assertIsDisplayed()
        rule.onNodeWithText("50%+ is always blocked — no override").assertIsDisplayed()
        rule.onNodeWithText(
            "Swaps at 50% price impact or more are always blocked, " +
                "whatever this is set to. There is no override.",
        ).assertIsDisplayed()
        save("bf2-defense-sheet.png")
    }

    @Test
    fun chipWordSummaryIsNotDuplicatedInTheSheet() {
        // The allowlist row's summary IS its chip word
        // ("Off"): the sheet shows the chip once and goes
        // straight to the verbatim detail text.
        val row = rows().first { it.title == "Address allowlist" }
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 600.dp)) {
                    DefenseDetailSheetContent(row)
                }
            }
        }
        assertEquals(
            1,
            rule.onAllNodesWithText("Off").fetchSemanticsNodes().size,
        )
        rule.onNodeWithText(
            "Warn before I send to an address that isn't in my " +
                "contacts, one of my own accounts, or an address I've confirmed " +
                "a payment to on that network before.",
        ).assertIsDisplayed()
    }
}
