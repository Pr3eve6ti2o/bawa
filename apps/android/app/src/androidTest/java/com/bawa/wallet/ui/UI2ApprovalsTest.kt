package com.bawa.wallet.ui

import android.graphics.Bitmap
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
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.bawa.wallet.approvals.ApprovalEntry
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.ui.screens.ApprovalsContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigInteger

/**
 * UI2-2 (labelled harness): the approvals manager's three
 * honesty fixes —
 *  - the partial-scan fact is stated ONCE (the banner owns
 *    it; the "check the notice above" body sentence and the
 *    all-clear reading are gone) and the state offers a
 *    Rescan control that fires in place;
 *  - the revoke confirm row shows the prepared network fee
 *    (AUD-100) and Confirm enables only with that figure;
 *  - a failed preparation renders its reason in the row,
 *    keeps Confirm disabled, and offers a retry.
 * Captures land in tourUI2/ at verification.
 */
class UI2ApprovalsTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private val entry = ApprovalEntry(
        chainId = 8453,
        tokenContract = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
        tokenName = "USD Coin",
        tokenSymbol = "USDC",
        tokenDecimals = 6,
        spender = "0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE",
        spenderLabel = "LI.FI Diamond",
        allowance = BigInteger("5000000"),
        unlimited = false,
    )

    private fun partialContent(dark: Boolean, onRescan: () -> Unit) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.size(360.dp, 780.dp)) {
                    ApprovalsContent(
                        chain = Chain.BASE,
                        entries = emptyList(),
                        failedTokens = listOf("DAI"),
                        scanning = false,
                        confirming = null,
                        busy = false,
                        message = null,
                        onChain = {},
                        onAskRevoke = {},
                        onCancelRevoke = {},
                        onConfirmRevoke = {},
                        onRescan = onRescan,
                        onBack = {},
                    )
                }
            }
        }
    }

    @Test
    fun partialStateStatesFactOnceAndOffersRescanLight() {
        var rescans = 0
        partialContent(dark = false) { rescans++ }
        // The one statement of the fact: the banner, naming
        // the failed token.
        // R3: the banner states it once; the named-token
        // caveat lives in the expander, verbatim.
        rule.onNodeWithText(
            "Check incomplete — some approvals may be missing.",
            substring = true,
        ).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("What wasn't checked").performScrollTo()
            .performClick()
        rule.onNodeWithText(
            "Couldn't check DAI on Base — this scan is incomplete",
            substring = true,
        ).performScrollTo().assertIsDisplayed()
        // The deleted repetitions must not exist: no body
        // sentence pointing at the notice, and no all-clear.
        rule.onNodeWithText("check the notice above", substring = true).assertDoesNotExist()
        rule.onNodeWithText("No live approvals found", substring = true).assertDoesNotExist()
        rule.onNodeWithText("No verified approvals were read", substring = true).assertDoesNotExist()
        // The shortened header replaced the 33-word paragraph.
        rule.onNodeWithText("How this check works").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Spenders you have allowed", substring = true).assertDoesNotExist()
        // Rescan exists and fires the callback in place.
        rule.onNodeWithTag("approvals-rescan").performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("approvals-rescan").performClick()
        assertEquals(1, rescans)
        save("ui2-approvals-partial-light.png")
    }

    @Test
    fun partialStateDark() {
        partialContent(dark = true) {}
        // R3: the banner states it once; the named-token
        // caveat lives in the expander, verbatim.
        rule.onNodeWithText(
            "Check incomplete — some approvals may be missing.",
            substring = true,
        ).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("What wasn't checked").performScrollTo()
            .performClick()
        rule.onNodeWithText(
            "Couldn't check DAI on Base — this scan is incomplete",
            substring = true,
        ).performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("approvals-rescan").performScrollTo().assertIsDisplayed()
        save("ui2-approvals-partial-dark.png")
    }

    @Test
    fun revokeConfirmShowsPreparedFeeAndEnables() {
        rule.setContent {
            BawaWalletTheme(darkTheme = false) {
                Surface(modifier = Modifier.size(360.dp, 780.dp)) {
                    ApprovalsContent(
                        chain = Chain.BASE,
                        entries = listOf(entry),
                        scanning = false,
                        confirming = entry,
                        busy = false,
                        message = null,
                        revokeFeeText = "0.00042 ETH",
                        onChain = {},
                        onAskRevoke = {},
                        onCancelRevoke = {},
                        onConfirmRevoke = {},
                        onBack = {},
                    )
                }
            }
        }
        rule.onNodeWithText("Network fee (up to)", substring = true).assertIsDisplayed()
        rule.onNodeWithText("0.00042 ETH", substring = true).assertIsDisplayed()
        rule.onNodeWithTag("approval-revoke-confirm").assertIsEnabled()
        save("ui2-approvals-revoke-fee-light.png")
    }

    @Test
    fun revokeConfirmWithoutPreparedFeeStaysDisabled() {
        rule.setContent {
            BawaWalletTheme(darkTheme = false) {
                Surface(modifier = Modifier.size(360.dp, 780.dp)) {
                    ApprovalsContent(
                        chain = Chain.BASE,
                        entries = listOf(entry),
                        scanning = false,
                        confirming = entry,
                        busy = false,
                        message = null,
                        revokePreparing = true,
                        onChain = {},
                        onAskRevoke = {},
                        onCancelRevoke = {},
                        onConfirmRevoke = {},
                        onBack = {},
                    )
                }
            }
        }
        // AUD-100: while preparation runs there is no fee
        // figure and Confirm cannot be used.
        rule.onNodeWithText("Network fee (up to)", substring = true).assertDoesNotExist()
        rule.onNodeWithTag("approval-revoke-confirm").assertIsNotEnabled()
    }

    @Test
    fun revokeConfirmPrepareFailureIsHonestAndRetryable() {
        var retries = 0
        rule.setContent {
            BawaWalletTheme(darkTheme = true) {
                Surface(modifier = Modifier.size(360.dp, 780.dp)) {
                    ApprovalsContent(
                        chain = Chain.BASE,
                        entries = listOf(entry),
                        scanning = false,
                        confirming = entry,
                        busy = false,
                        message = null,
                        revokePrepareError = "Simulation failed (transaction would revert)",
                        onRetryRevokePrepare = { retries++ },
                        onChain = {},
                        onAskRevoke = {},
                        onCancelRevoke = {},
                        onConfirmRevoke = {},
                        onBack = {},
                    )
                }
            }
        }
        rule.onNodeWithText(
            "Simulation failed (transaction would revert)",
            substring = true,
        ).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Network fee (up to)", substring = true).assertDoesNotExist()
        rule.onNodeWithTag("approval-revoke-confirm").assertIsNotEnabled()
        rule.onNodeWithTag("approval-revoke-retry").assertIsDisplayed()
        rule.onNodeWithTag("approval-revoke-retry").performClick()
        assertEquals(1, retries)
        save("ui2-approvals-revoke-failed-dark.png")
    }
}
