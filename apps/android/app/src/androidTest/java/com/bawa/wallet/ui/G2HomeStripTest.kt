package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.ui.screens.HomeStatusStrip
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * G2 evidence: the status strip renders every cell state the
 * policy can decide — the full strip (pending + fees +
 * unlimited), the quiet strip (approvals only, clean wording),
 * the not-checked micro-state and the incomplete check — and
 * the approvals cell routes its tap. Fixture models are built
 * through HomeStripPolicy itself, so the harness proves the
 * policy-to-pixels path, not a hand-copied string.
 */
class G2HomeStripTest {

    @get:Rule
    val rule = createComposeRule()

    private val now = System.currentTimeMillis()

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun strip(
        model: HomeStripPolicy.Model,
        onApprovals: () -> Unit = {},
        onTransactions: () -> Unit = {},
    ) {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.width(360.dp)) {
                    HomeStatusStrip(
                        model = model,
                        onTransactions = onTransactions,
                        onFees = {},
                        onApprovals = onApprovals,
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun fullStripShowsAllThreeCells() {
        val model = HomeStripPolicy.model(
            pendingCount = 2,
            feeBand = FeeBand.TYPICAL,
            feeChainName = "Ethereum",
            approvals = ApprovalsCheck.Result(1, 2, 12, now, complete = true),
            nowMillis = now,
        )
        strip(model)
        rule.onNodeWithText("2 pending").assertExists()
        // DU-1 adaptation (recorded in branches/DU-1-home.md):
        // the strip is one StripRow and the fee cell takes the
        // glossary's plain label — the sampled chain's name
        // moved to the Data details sheet ("Typical · Ethereum"
        // is that sheet's Network fees row, G3-pinned), which
        // is this cell's own tap destination.
        // QA-012 adaptation: in the full 3-cell state the fee
        // label shortens to "Fees" (the register's own
        // prescription — "Network fee" wrapped mid-phrase) and
        // the approvals value takes its compact two-line form,
        // broken at the phrase's joint instead of mid-word.
        rule.onNodeWithText("Fees").assertExists()
        rule.onNodeWithText("Typical").assertExists()
        rule.onNodeWithText("1\nunlimited detected").assertExists()
        rule.onNodeWithTag("home-strip-transactions").assertExists()
        rule.onNodeWithTag("home-strip-fees").assertExists()
        rule.onNodeWithTag("home-strip-approvals").assertExists()
        save("g2-strip-full.png")
    }

    @Test
    fun quietStripShowsOnlyTheApprovalsCell() {
        val model = HomeStripPolicy.model(
            pendingCount = 0,
            feeBand = FeeBand.UNAVAILABLE,
            feeChainName = "Ethereum",
            approvals = ApprovalsCheck.Result(0, 0, 12, now, complete = true),
            nowMillis = now,
        )
        strip(model)
        rule.onNodeWithText("None in checked pairs").assertExists()
        rule.onNodeWithTag("home-strip-transactions").assertDoesNotExist()
        rule.onNodeWithTag("home-strip-fees").assertDoesNotExist()
        save("g2-strip-quiet.png")
    }

    @Test
    fun microStatesRenderVerbatim() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.width(360.dp)) {
                    Column {
                        HomeStatusStrip(
                            model = HomeStripPolicy.model(
                                0, FeeBand.UNAVAILABLE, "Ethereum",
                                ApprovalsCheck.NotChecked, now,
                            ),
                            onTransactions = {}, onFees = {}, onApprovals = {},
                        )
                        HomeStatusStrip(
                            model = HomeStripPolicy.model(
                                0, FeeBand.UNAVAILABLE, "Ethereum",
                                ApprovalsCheck.Result(0, 0, 12, now, complete = false), now,
                            ),
                            onTransactions = {}, onFees = {}, onApprovals = {},
                        )
                    }
                }
            }
        }
        rule.onNodeWithText("Not checked").assertExists()
        rule.onNodeWithText("Check incomplete").assertExists()
        save("g2-strip-microstates.png")
    }

    @Test
    fun approvalsCellRoutesItsTap() {
        var taps = 0
        val model = HomeStripPolicy.model(
            pendingCount = 0,
            feeBand = FeeBand.UNAVAILABLE,
            feeChainName = "Ethereum",
            approvals = ApprovalsCheck.NotChecked,
            nowMillis = now,
        )
        strip(model, onApprovals = { taps++ })
        rule.onNodeWithTag("home-strip-approvals").performClick()
        assertEquals(1, taps)
    }
}
