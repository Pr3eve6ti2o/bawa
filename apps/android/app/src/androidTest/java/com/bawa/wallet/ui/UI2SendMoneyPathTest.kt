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
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.bawa.wallet.send.ScreenLevel
import com.bawa.wallet.send.ScreenResult
import com.bawa.wallet.ui.screens.SendReviewContent
import com.bawa.wallet.ui.screens.SimulationState
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigInteger

/**
 * UI2-3 (AUD-063): the Send review's L1-fee states. The
 * composition is BF1's fixture with the fee line in its three
 * L1 states:
 *  - known zero (non-OP chain / priced zero): no L1 wording
 *    anywhere — the default review is byte-for-byte the
 *    pre-fix one (10 el / 28 w);
 *  - known positive: the fee text carries the pinned
 *    "· incl. L1 data fee …" suffix, no extra line;
 *  - UNKNOWN (OP-stack oracle could not price it): exactly
 *    ONE added line under the fee row states the exclusion.
 * The service-level behaviour (nullable estimate, MAX
 * refusal, gas buffer) is pinned in the JVM suites
 * (L1FeeTest, SendMathTest, GasLimitPolicyTest) and driven
 * live in SendMoneyPathLiveTest.
 */
class UI2SendMoneyPathTest {

    @get:Rule
    val rule = createComposeRule()

    private val label =
        "L1 data fee unavailable (connection problem) — the fee above does not include it."

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun review(
        dark: Boolean = false,
        feeText: String = "0.00042 ETH · ≈ $1.29",
        l1FeeUnknown: Boolean = false,
    ) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.size(360.dp, 1400.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        SendReviewContent(
                            recipient = "0x3fC91A3afd70395Cd496C647d5a6CC9D4B2b7FAD",
                            amountText = "0.5000 ETH",
                            amountUsdText = "$1,542.33",
                            chainName = "Base",
                            chainId = 8453,
                            feeText = feeText,
                            totalText = "0.50042 ETH · ≈ $1,543.62",
                            relationshipText = "First time sending to this address.",
                            relationshipLevel = ScreenLevel.CAUTION,
                            screen = ScreenResult(ScreenLevel.SAFE, emptyList()),
                            nonce = BigInteger.valueOf(7),
                            recipientScreen = ScreenResult(ScreenLevel.SAFE, emptyList()),
                            simulation = SimulationState.Available(BigInteger("21000")),
                            l1FeeUnknown = l1FeeUnknown,
                        )
                    }
                }
            }
        }
    }

    private fun absentCount(text: String): Int =
        rule.onAllNodesWithText(text).fetchSemanticsNodes().size

    @Test
    fun knownZeroShowsNoL1Line() {
        review()
        rule.onNodeWithText("Network fee (max)").assertIsDisplayed()
        rule.onNodeWithText("0.00042 ETH · ≈ $1.29").assertIsDisplayed()
        assertEquals(0, absentCount(label))
        assertEquals(
            0,
            rule.onAllNodesWithTag("send-l1-fee-unknown").fetchSemanticsNodes().size,
        )
    }

    @Test
    fun knownPositiveShowsTheInclSuffixAndNoUnknownLine() {
        review(feeText = "0.00042 ETH · ≈ $1.29 · incl. L1 data fee 0.000003 ETH")
        rule.onNodeWithText(
            "0.00042 ETH · ≈ $1.29 · incl. L1 data fee 0.000003 ETH",
        ).assertIsDisplayed()
        assertEquals(0, absentCount(label))
        assertEquals(
            0,
            rule.onAllNodesWithTag("send-l1-fee-unknown").fetchSemanticsNodes().size,
        )
        save("ui2-send-review-l1-known-light.png")
    }

    @Test
    fun unknownShowsExactlyOneFailureLineLight() {
        review(l1FeeUnknown = true)
        // The fee figure itself is unchanged (it excludes the
        // L1 fee); the ONE added line says so.
        rule.onNodeWithText("0.00042 ETH · ≈ $1.29").assertIsDisplayed()
        rule.onNodeWithTag("send-l1-fee-unknown").assertIsDisplayed()
        rule.onNodeWithText(label).assertIsDisplayed()
        assertEquals(1, absentCount(label))
        save("ui2-send-review-l1-unknown-light.png")
    }

    @Test
    fun unknownShowsExactlyOneFailureLineDark() {
        review(dark = true, l1FeeUnknown = true)
        rule.onNodeWithTag("send-l1-fee-unknown").assertIsDisplayed()
        rule.onNodeWithText(label).assertIsDisplayed()
        assertEquals(1, absentCount(label))
        save("ui2-send-review-l1-unknown-dark.png")
    }
}
