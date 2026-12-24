package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.bawa.wallet.approvals.ApprovalEntry
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.ui.screens.ApprovalsContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigInteger

/**
 * AUDF-B (2026-12 re-audit fix batch B): the user-visible
 * honesty changes — the approvals manager's partial-scan
 * states (AUD-009).
 */
class AUDFMediumsTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private val entry = ApprovalEntry(
        chainId = 8453,
        tokenContract = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
        tokenName = "USD Coin",
        tokenSymbol = "USDC",
        tokenDecimals = 6,
        spender = "0x3fC91A3afd70395Cd496C647d5a6CC9D4B2b7FAD",
        spenderLabel = "Uniswap Universal Router",
        allowance = BigInteger("5000000"),
        unlimited = false,
    )

    @Test
    fun approvalsPartialScanShowsCautionNotAllClear() {
        rule.setContent {
            BawaWalletTheme {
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
                        onBack = {},
                    )
                }
            }
        }
        // The incomplete-scan caution renders; the full
        // all-clear sentence must not.
        // UI2-2 adaptation (recorded): the partial body
        // sentence this test originally asserted ("No
        // verified approvals were read on Base… check the
        // notice above") was the plan's named duplication —
        // the fact is now stated once, by the banner — so
        // the assertion is inverted: the sentence must NOT
        // exist, and the Rescan control the state gained is
        // asserted instead.
        rule.onNodeWithText(
            "Couldn't check DAI on Base — this scan is incomplete",
            substring = true,
        ).assertIsDisplayed()
        rule.onNodeWithText(
            "No verified approvals were read on Base",
            substring = true,
        ).assertDoesNotExist()
        rule.onNodeWithText(
            "No live approvals found",
            substring = true,
        ).assertDoesNotExist()
        rule.onNodeWithTag("approvals-rescan").assertIsDisplayed()
        save("audf-approvals-partial.png")
    }

    @Test
    fun approvalsPartialScanWithEntriesKeepsThemAndWarns() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 780.dp)) {
                    ApprovalsContent(
                        chain = Chain.BASE,
                        entries = listOf(entry),
                        failedTokens = listOf("DAI", "WETH"),
                        scanning = false,
                        confirming = null,
                        busy = false,
                        message = null,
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
            "Couldn't check DAI, WETH on Base — this scan is incomplete",
            substring = true,
        ).assertIsDisplayed()
        rule.onNodeWithText("Uniswap Universal Router", substring = true).assertIsDisplayed()
        save("audf-approvals-partial-entries.png")
    }

}
