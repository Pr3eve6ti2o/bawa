package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * GP-C verification (gap pass GP-1, §3.2): "Watch an
 * address" as a Welcome entry. Fresh state per method is
 * the runner's protocol (pm clear before each method).
 * The main drive: three entries on Welcome → watch a valid
 * address → a watch-only session is admitted with NO vault
 * on disk → signing surfaces refuse via the watch-only
 * notice → Accounts offers "Create or import a wallet"
 * instead of Add account → exit lands on the doorway →
 * the WATCH stage offers the resume row → re-admission →
 * Settings lock exits to the doorway → the create corridor
 * still opens unchanged ("Step 1 of 4").
 */
@OptIn(ExperimentalTestApi::class)
class GPWatchEntryTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val vitalik = "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045"

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun tapNav(label: String) = tapBottomNav(rule, label)

    private fun openWatchStage() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        rule.onNodeWithTag("welcome-watch").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("watch-address"), 15_000)
    }

    @Test
    fun watchEntryAdmitsVaultLessSessionAndRoutesBack() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        rule.onNodeWithTag("welcome-watch").assertExists()
        save("gp-welcome-three-entries.png")

        rule.onNodeWithTag("welcome-watch").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("watch-address"), 15_000)
        save("gp-watch-stage.png")
        rule.onNodeWithTag("watch-address").performTextInput(vitalik)
        rule.onNodeWithTag("watch-name").performTextInput("Cold storage")
        rule.onNodeWithTag("watch-add").performScrollTo()
        rule.onNodeWithTag("watch-add").performClick()

        // Admitted: watch context on Portfolio, no unlock
        // demand — and no vault file exists.
        rule.waitUntilExactlyOneExists(hasText("WATCH-ONLY"), 30_000)
        val vaultFile = File(
            InstrumentationRegistry.getInstrumentation().targetContext.filesDir,
            "vault.json",
        )
        assertFalse("a vault was created for a watch session", vaultFile.exists())
        save("gp-watch-portfolio.png")

        // Signing surfaces refuse via the existing funnel's
        // surface: Send shows the watch-only notice.
        tapNav("Send")
        rule.waitUntilExactlyOneExists(hasTestTag("watch-only-notice"), 15_000)

        // Accounts in-session: the create/import route
        // replaces Add account.
        tapNav("Portfolio")
        rule.waitUntilExactlyOneExists(hasTestTag("account-chip"), 15_000)
        rule.onNodeWithTag("account-chip").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("accounts-create-import"), 15_000)
        save("gp-watch-accounts.png")

        // Exit to the doorway; the WATCH stage then offers
        // the resume row, and tapping it re-admits.
        rule.onNodeWithTag("accounts-create-import").performClick()
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 15_000)
        rule.onNodeWithTag("welcome-watch").performClick()
        rule.waitUntilExactlyOneExists(hasText("Watch Cold storage"), 15_000)
        save("gp-watch-resume.png")
        rule.onNodeWithText("Watch Cold storage").performClick()
        rule.waitUntilExactlyOneExists(hasText("WATCH-ONLY"), 30_000)

        // Settings lock exits a watch session to the
        // doorway (never an unlock screen for a vault that
        // does not exist).
        tapNav("Settings")
        rule.waitUntilExactlyOneExists(hasText("Lock wallet now"), 15_000)
        rule.onNodeWithText("Lock wallet now").performScrollTo().performClick()
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 15_000)

        // The create corridor opens unchanged.
        rule.onNodeWithText("Create new wallet").performClick()
        rule.waitUntilExactlyOneExists(hasText("Step 1 of 4"), 15_000)
    }

    @Test
    fun invalidAddressIsRefusedAndSessionNotAdmitted() {
        openWatchStage()
        rule.onNodeWithTag("watch-address").performTextInput("0x123")
        rule.onNodeWithTag("watch-add").performScrollTo()
        rule.onNodeWithTag("watch-add").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("watch-message"), 15_000)
        // Still on the doorway stage; no session admitted.
        rule.onNodeWithTag("welcome-watch").assertDoesNotExist()
        assertEquals(
            0,
            rule.onAllNodesWithText("WATCH-ONLY").fetchSemanticsNodes().size,
        )
        rule.onNodeWithTag("watch-address").assertExists()
    }

    @Test
    fun unresolvableEnsIsRefusedAndSessionNotAdmitted() {
        openWatchStage()
        rule.onNodeWithTag("watch-address").performTextInput("zzz-no-record-98765.eth")
        rule.onNodeWithTag("watch-add").performScrollTo()
        rule.onNodeWithTag("watch-add").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("watch-message"), 60_000)
        assertEquals(
            0,
            rule.onAllNodesWithText("WATCH-ONLY").fetchSemanticsNodes().size,
        )
        rule.onNodeWithTag("watch-address").assertExists()
    }
}
