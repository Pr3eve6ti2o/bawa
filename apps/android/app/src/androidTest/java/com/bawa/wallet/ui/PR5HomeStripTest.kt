package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.ui.screens.HomeStatusStrip
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * PR-5 (VM harness, specced in branches/PR-5-home-strip.md):
 * the four own-life strip states composed through
 * HomeStripPolicy itself — (a) activity only, (b) activity +
 * staked in the strip, (c) the full strip with the staked
 * figure displaced to the footer text, (d) hidden balances —
 * at 360 dp and 411 dp, light/dark, with the strip's composed
 * height recorded against the pre-PR-5 fullest state
 * (the default-input model: pending + fees + approvals).
 * Heights land in pr5-strip-heights.txt beside the captures.
 */
class PR5HomeStripTest {

    @get:Rule
    val rule = createComposeRule()

    private val now = System.currentTimeMillis()

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun recordHeight(label: String, heightPx: Float) {
        val dir = InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        File(dir, "pr5-strip-heights.txt").appendText("$label=${heightPx}\n")
    }

    private fun approvalsClean() =
        ApprovalsCheck.Result(0, 0, 12, now, complete = true)

    private fun baselineModel() = HomeStripPolicy.model(
        pendingCount = 2,
        feeBand = FeeBand.TYPICAL,
        feeChainName = "Ethereum",
        approvals = ApprovalsCheck.Result(1, 2, 12, now, complete = true),
        nowMillis = now,
    )

    private val latest = HomeStripPolicy.LatestActivity(
        verb = "Sent", amountText = "0.5 ETH", pending = false, failed = false,
    )

    private fun strip(
        model: HomeStripPolicy.Model,
        widthDp: Int,
        dark: Boolean = false,
    ): Float {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.width(widthDp.dp)) {
                    Box(modifier = Modifier.testTag("pr5-strip-wrap")) {
                        HomeStatusStrip(
                            model = model,
                            onTransactions = {},
                            onFees = {},
                            onApprovals = {},
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
        return rule.onNodeWithTag("pr5-strip-wrap")
            .fetchSemanticsNode().boundsInRoot.height
    }

    @Test
    fun baselineFullestPrePr5Height() {
        val h = strip(baselineModel(), 360)
        recordHeight("baseline-fullest-360-light", h)
        save("pr5-strip-baseline-360-light.png")
    }

    @Test
    fun activityOnlyState() {
        val model = HomeStripPolicy.model(
            pendingCount = 0,
            feeBand = FeeBand.UNAVAILABLE,
            feeChainName = "Ethereum",
            approvals = approvalsClean(),
            nowMillis = now,
            latestActivity = latest,
        )
        val h = strip(model, 360)
        recordHeight("a-activity-only-360-light", h)
        rule.onNodeWithTag("home-strip-activity").assertExists()
        rule.onNodeWithText("Sent 0.5 ETH").assertExists()
        rule.onNodeWithTag("home-strip-staked").assertDoesNotExist()
        rule.onNodeWithTag("home-strip-transactions").assertDoesNotExist()
        save("pr5-strip-activity-360-light.png")
    }

    @Test
    fun activityAndStakedState() {
        val model = HomeStripPolicy.model(
            pendingCount = 0,
            feeBand = FeeBand.UNAVAILABLE,
            feeChainName = "Ethereum",
            approvals = approvalsClean(),
            nowMillis = now,
            latestActivity = latest,
            stakedFiatText = "$1,234.56",
        )
        assertEquals(null, model.stakedFooterText)
        val h = strip(model, 360)
        recordHeight("b-activity-staked-360-light", h)
        rule.onNodeWithTag("home-strip-activity").assertExists()
        rule.onNodeWithTag("home-strip-staked").assertExists()
        rule.onNodeWithText("$1,234.56").assertExists()
        save("pr5-strip-activity-staked-360-light.png")
    }

    @Test
    fun activityAndStakedState411() {
        val model = HomeStripPolicy.model(
            pendingCount = 0,
            feeBand = FeeBand.UNAVAILABLE,
            feeChainName = "Ethereum",
            approvals = approvalsClean(),
            nowMillis = now,
            latestActivity = latest,
            stakedFiatText = "$1,234.56",
        )
        val h = strip(model, 411)
        recordHeight("b-activity-staked-411-light", h)
        rule.onNodeWithTag("home-strip-staked").assertExists()
        save("pr5-strip-activity-staked-411-light.png")
    }

    @Test
    fun activityAndStakedStateDark() {
        val model = HomeStripPolicy.model(
            pendingCount = 0,
            feeBand = FeeBand.UNAVAILABLE,
            feeChainName = "Ethereum",
            approvals = approvalsClean(),
            nowMillis = now,
            latestActivity = latest,
            stakedFiatText = "$1,234.56",
        )
        val h = strip(model, 360, dark = true)
        recordHeight("b-activity-staked-360-dark", h)
        rule.onNodeWithTag("home-strip-staked").assertExists()
        save("pr5-strip-activity-staked-360-dark.png")
    }

    @Test
    fun fullStripDisplacesStakedToFooter() {
        val model = HomeStripPolicy.model(
            pendingCount = 1,
            feeBand = FeeBand.TYPICAL,
            feeChainName = "Ethereum",
            approvals = approvalsClean(),
            nowMillis = now,
            latestActivity = latest,
            stakedFiatText = "$1,234.56",
        )
        // Policy level: the figure survives as the footer
        // text — the plan's named fallback, not a disappearance.
        assertEquals("$1,234.56", model.stakedFooterText)
        val h = strip(model, 360)
        recordHeight("c-full-360-light", h)
        rule.onNodeWithTag("home-strip-transactions").assertExists()
        rule.onNodeWithTag("home-strip-activity").assertExists()
        rule.onNodeWithTag("home-strip-staked").assertDoesNotExist()
        rule.onNodeWithTag("home-strip-fees").assertDoesNotExist()
        save("pr5-strip-full-360-light.png")
    }

    @Test
    fun hiddenBalancesMaskAndVanish() {
        val model = HomeStripPolicy.model(
            pendingCount = 0,
            feeBand = FeeBand.UNAVAILABLE,
            feeChainName = "Ethereum",
            approvals = approvalsClean(),
            nowMillis = now,
            latestActivity = latest.copy(pending = true),
            stakedFiatText = "$1,234.56",
            hideBalances = true,
        )
        assertEquals(null, model.stakedFooterText)
        val h = strip(model, 360)
        recordHeight("d-hidden-360-light", h)
        // The amount is the shared mask; verb + status stay.
        rule.onNodeWithText("Sent •••• · Pending", substring = true).assertExists()
        assertTrue(
            rule.onAllNodesWithText("$1,234.56").fetchSemanticsNodes().isEmpty(),
        )
        rule.onNodeWithTag("home-strip-staked").assertDoesNotExist()
        rule.onNodeWithTag("home-strip-activity").assertExists()
        save("pr5-strip-hidden-360-light.png")
    }
}
