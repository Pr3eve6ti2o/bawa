package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.bawa.wallet.send.Poisoning
import com.bawa.wallet.ui.screens.PoisoningOneEndBanner
import com.bawa.wallet.ui.screens.PoisoningTakeoverContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * G14: the poisoning defence surfaces — the both-ends
 * takeover renders from a fixture match with the chunk-aligned
 * Expected vs Entered comparison, Continue stays disabled
 * until the acknowledgement, and the one-end banner offers the
 * same comparison inline. (The classifier itself is pinned by
 * the JVM PoisoningTest; the full real-app send with a
 * lookalike fixture is on the branch's VM checklist.)
 */
class G14PoisoningDefenceTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private val reference = "0x1234" + "aa".repeat(16) + "cdef"
    private val bothEnds = "0x1234" + "bb".repeat(16) + "cdef"
    private val oneEnd = "0x1234" + "bb".repeat(16) + "9999"

    @Test
    fun takeoverRendersAndAckGatesContinue() {
        val match = Poisoning.classify(bothEnds, listOf(reference), Poisoning.Family.EVM)!!
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1000.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        PoisoningTakeoverContent(
                            match = match,
                            onEdit = {},
                            onContinue = {},
                        )
                    }
                }
            }
        }
        rule.onNodeWithText("Similar address, not the same").assertIsDisplayed()
        rule.onNodeWithTag("poisoning-expected").assertIsDisplayed()
        rule.onNodeWithTag("poisoning-entered").assertIsDisplayed()
        rule.onNodeWithText("Edit address").assertIsDisplayed()
        rule.onNodeWithText(
            "I checked the full entered address with the recipient.",
        ).assertIsDisplayed()
        // Continue is gated by the acknowledgement.
        rule.onNodeWithTag("poisoning-continue").assertIsNotEnabled()
        rule.onNodeWithTag("poisoning-ack").performClick()
        rule.onNodeWithTag("poisoning-continue").assertIsEnabled()
        save("g14-poisoning-takeover.png")
    }

    @Test
    fun oneEndBannerExpandsTheComparisonInline() {
        val match = Poisoning.classify(oneEnd, listOf(reference), Poisoning.Family.EVM)!!
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 800.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        PoisoningOneEndBanner(match)
                    }
                }
            }
        }
        rule.onNodeWithText("Part of this address looks familiar").assertIsDisplayed()
        rule.onNodeWithText("The full address is different. Check it before sending.")
            .assertIsDisplayed()
        rule.onNodeWithText("Compare addresses").assertIsDisplayed()
        rule.onNodeWithTag("poisoning-compare-toggle").performClick()
        rule.onNodeWithTag("poisoning-expected").assertIsDisplayed()
        rule.onNodeWithTag("poisoning-entered").assertIsDisplayed()
        save("g14-poisoning-one-end.png")
    }
}
