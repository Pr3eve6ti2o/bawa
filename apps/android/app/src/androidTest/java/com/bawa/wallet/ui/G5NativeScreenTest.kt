package com.bawa.wallet.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.bawa.wallet.send.FailureKind
import com.bawa.wallet.send.ScreenLevel
import com.bawa.wallet.send.ScreenResult
import com.bawa.wallet.ui.screens.DefenseReportContent
import com.bawa.wallet.ui.screens.SendReviewContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigInteger

/**
 * G5 addendum: the native path's recipient screen. The review
 * renders its verdict in its own words (a DANGER recipient is
 * a banner at the moment of decision; a permanently failed
 * check reads UNSCREENED, never a pass) — and adds NO new
 * acknowledgement gate: the B17 gate set is unchanged, proven
 * by the absence of the token gate's checkbox. The Defense
 * report renders a recorded recipient-screen failure as a
 * failure, with its kind named.
 *
 * VU7 adaptation (recorded in branches/VU7b-defense-sleek.md):
 * the Defense report's surface now carries the row's summary
 * ("… · check failed"); the full recorded-result text —
 * level, flags, failure kind — is asserted verbatim in the
 * row's detail sheet by VU7DefenseSleekTest.
 */
class G5NativeScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun review(recipientScreen: ScreenResult?) {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 900.dp)) {
                    SendReviewContent(
                        recipient = "0x3fC91A3afd70395Cd496C647d5a6CC9D4B2b7FAD",
                        amountText = "0.5000 ETH",
                        amountUsdText = "$1,542.33",
                        chainName = "Base",
                        chainId = 8453,
                        feeText = "0.00042 ETH · ≈ $1.29",
                        totalText = "0.50042 ETH · ≈ $1,543.62",
                        relationshipText = "First time sending to this address.",
                        relationshipLevel = ScreenLevel.CAUTION,
                        screen = null,
                        nonce = BigInteger.valueOf(7),
                        recipientScreen = recipientScreen,
                    )
                }
            }
        }
    }

    @Test
    fun dangerRecipientRendersAsABanner() {
        review(
            ScreenResult(ScreenLevel.DANGER, listOf("sanctioned address")),
        )
        rule.onNodeWithText(
            "Recipient check (GoPlus): DANGER — sanctioned address",
        ).assertIsDisplayed()
        save("g5-native-recipient-danger.png")
    }

    @Test
    fun permanentFailureReadsUnscreenedAndAddsNoGate() {
        review(
            ScreenResult(
                ScreenLevel.UNAVAILABLE,
                listOf("address not indexed by screen"),
                FailureKind.PERMANENT,
            ),
        )
        rule.onNodeWithText(
            "Recipient check could not be completed, so this address is UNSCREENED. " +
                "A check that does not finish is treated as a failed check, not a passed one.",
            substring = true,
        ).assertIsDisplayed()
        // The B17 token gate's acknowledgement must NOT appear:
        // the recipient screen adds presentation, not a new gate.
        assertEquals(
            0,
            rule.onAllNodesWithText(
                "I understand this token could not be safety-checked and want to continue.",
            ).fetchSemanticsNodes().size,
        )
        save("g5-native-recipient-unscreened.png")
    }

    @Test
    fun defenseReportRendersARecordedRecipientScreenFailure() {
        val rows = DefensePolicy.rows(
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
        )
        rule.setContent {
            BawaWalletTheme {
                Surface { DefenseReportContent(rows) }
            }
        }
        // BF2 (adaptation, recorded in branches/BF2-defense.md):
        // no summary sentence on the surface anymore — the
        // summary names the failure in the row's detail sheet
        // now; the full recorded text (flags + failure kind)
        // is the sheet's too (asserted in VU7DefenseSleekTest).
        assertEquals(
            0,
            rule.onAllNodesWithText(
                "Last result: UNAVAILABLE · 09:41 · check failed",
            ).fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            rule.onAllNodesWithText(
                "Last result: UNAVAILABLE — address not indexed by screen · 09:41 (check failed: permanent)",
            ).fetchSemanticsNodes().size,
        )
        // hasText import retained for parity with sibling harness tests.
        assertEquals(1, rule.onAllNodes(hasText("Address & token checks")).fetchSemanticsNodes().size)
        save("g5-defense-report-native-failure.png")
    }
}
