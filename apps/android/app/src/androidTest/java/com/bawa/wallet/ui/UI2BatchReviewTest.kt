package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.send.BatchLegStatus
import com.bawa.wallet.send.BatchScreenPresentation
import com.bawa.wallet.send.ScreenLevel
import com.bawa.wallet.send.ScreenResult
import com.bawa.wallet.ui.screens.BatchLegView
import com.bawa.wallet.ui.screens.BatchReviewContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * UI2-5 (AUD-094) — the batch review under its word budget.
 *
 * The fixture is the plan's acceptance fixture: ONE leg,
 * READY, the relationship note a prepared leg always
 * carries, and a screening WARNING present (rendered as a
 * banner — banners are excluded from the count, per the
 * plan: they never fold). Counting follows the DU §2
 * convention the plan states: visible words on the surface
 * (a collapsed expander counts its label only), and a
 * dynamic figure (an amount, a fee, an address) counts as
 * ONE word-token. On the pre-UI2-5 code this fixture counts
 * 76 by the same convention (hand-count recorded in
 * branches/UI2-5-batchsend.md); the acceptance is ≤ 45.
 *
 * Harness compositions, labelled as such — the real-app
 * batch drive is G31BatchAnvilTest.
 */
@OptIn(ExperimentalTestApi::class)
class UI2BatchReviewTest {
    @get:Rule
    val rule = createComposeRule()

    private val vitalik = "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045"
    private val anvil0 = "0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266"

    /** The fixture's screening warning — a banner, excluded
     *  from the word count by exact text. */
    private val bannerText = "Token safety (GoPlus): CAUTION — mintable supply"

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun warningItems() = BatchScreenPresentation.items(
        ScreenResult(ScreenLevel.CAUTION, listOf("mintable supply"), null),
        null,
    )

    private fun readyLeg(recipient: String) = BatchLegView(
        recipient = recipient,
        amountText = "0.25 ETH",
        feeText = "≈ 0.0004 ETH",
        status = BatchLegStatus.READY,
        relationshipText = "First time sending to this address.",
        screenItems = warningItems(),
    )

    @androidx.compose.runtime.Composable
    private fun host(
        legs: List<BatchLegView>,
        dark: Boolean = false,
        finished: Boolean = false,
        startEnabled: Boolean = true,
    ) {
        BawaWalletTheme(darkTheme = dark) {
            Surface(Modifier.size(360.dp, 900.dp)) {
                BatchReviewContent(
                    legs = legs,
                    totalAmountText = "0.25 ETH",
                    totalFeeText = "≈ 0.0004 ETH",
                    chainName = "Ethereum",
                    batchError = null,
                    startEnabled = startEnabled,
                    busy = false,
                    finished = finished,
                    onTokenAck = { _, _ -> },
                    onScreenAck = { _, _ -> },
                    onPoisoningReview = {},
                    onRemoveLeg = {},
                    onStart = {},
                    onBackToEdit = {},
                    onDone = {},
                )
            }
        }
    }

    /** Every visible Text value on the surface, in tree order. */
    private fun surfaceTexts(): List<String> {
        val texts = mutableListOf<String>()
        fun walk(node: SemanticsNode) {
            if (SemanticsProperties.Text in node.config) {
                node.config[SemanticsProperties.Text].forEach { texts += it.text }
            }
            node.children.forEach(::walk)
        }
        walk(rule.onRoot().fetchSemanticsNode())
        return texts
    }

    /**
     * The DU §2 count of the composed surface: each text node
     * contributes its whitespace-split words, except a banner
     * (excluded — banners never fold, so they are not surface
     * prose) and a dynamic figure, which counts as ONE token
     * wherever it appears (the node's text is rewritten with
     * the fixture's known figures replaced by a placeholder
     * before splitting).
     */
    private fun surfaceWordCount(): Int {
        val figures = listOf(
            AddressFormat.grouped(vitalik),
            "0.25 ETH",
            "≈ 0.0004 ETH",
        )
        return surfaceTexts().sumOf { raw ->
            if (raw == bannerText) {
                0
            } else {
                var text = raw
                figures.forEach { text = text.replace(it, "§") }
                text.split(Regex("\\s+")).count { it.isNotEmpty() }
            }
        }
    }

    @Test
    fun reviewMeetsTheWordBudget() {
        rule.setContent { host(listOf(readyLeg(vitalik))) }
        val count = surfaceWordCount()
        // Sanity floor first: a counting failure that read
        // nothing must not pass as a budget success.
        assertTrue("count suspiciously low ($count) — the walk read too little", count >= 40)
        assertTrue("review is $count words, over the ≤45 budget", count <= 45)
        save("ui2-batch-review-light.png")
    }

    @Test
    fun headerStatesCountAndChain() {
        rule.setContent { host(listOf(readyLeg(vitalik))) }
        rule.onNodeWithText("1 recipient on Ethereum").assertExists()
    }

    @Test
    fun explainerFullTextIsOneTapAway() {
        rule.setContent { host(listOf(readyLeg(vitalik))) }
        // The surface carries the one fact; the full text is
        // NOT on the surface while the expander is collapsed.
        rule.onNodeWithText("One separate transaction per recipient.").assertExists()
        rule.onNodeWithText("not a single combined transaction", substring = true)
            .assertDoesNotExist()
        rule.onNodeWithTag("batch-review-details").performClick()
        // Verbatim, one tap away — the honesty fact is folded,
        // never deleted (VU7).
        rule.onNodeWithText("not a single combined transaction", substring = true)
            .assertExists()
        rule.onNodeWithText("remaining legs are not sent", substring = true)
            .assertExists()
        save("ui2-batch-review-expanded-light.png")
    }

    @Test
    fun reQuoteDisclosureSitsAtTheTotalsBeforeSigning() {
        rule.setContent { host(listOf(readyLeg(vitalik))) }
        rule.onNodeWithText("Fees are re-quoted when sent.").assertExists()
    }

    @Test
    fun reQuoteDisclosureAbsentFromTheFinishedSummary() {
        // The finished summary is history, not a signing
        // surface: the disclosure does not render there.
        val sent = BatchLegView(
            recipient = vitalik, amountText = "0.25 ETH", feeText = null,
            status = BatchLegStatus.SENT, txHash = "0xabc123",
        )
        rule.setContent { host(listOf(sent), finished = true, startEnabled = false) }
        rule.onNodeWithText("Fees are re-quoted when sent.").assertDoesNotExist()
        rule.onNodeWithTag("batch-summary").assertExists()
    }

    @Test
    fun ctaUsesTheSingularForOneLeg() {
        rule.setContent { host(listOf(readyLeg(vitalik))) }
        rule.onNodeWithText("Send 1 transaction").assertExists()
        rule.onNodeWithText("Send 1 transactions").assertDoesNotExist()
    }

    @Test
    fun ctaUsesThePluralForTwoLegs() {
        rule.setContent { host(listOf(readyLeg(vitalik), readyLeg(anvil0))) }
        rule.onNodeWithText("Send 2 transactions").assertExists()
        rule.onNodeWithText("2 recipients on Ethereum").assertExists()
    }

    @Test
    fun reviewDark() {
        rule.setContent { host(listOf(readyLeg(vitalik)), dark = true) }
        rule.onNodeWithText("One separate transaction per recipient.").assertExists()
        val count = surfaceWordCount()
        assertTrue("dark review is $count words, over the ≤45 budget", count <= 45)
        save("ui2-batch-review-dark.png")
    }
}
