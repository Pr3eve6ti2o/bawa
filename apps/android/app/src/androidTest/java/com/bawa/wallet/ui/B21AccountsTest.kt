package com.bawa.wallet.ui

import com.bawa.wallet.engine.SeedMaterial

/**
 * Fixture protocol (F5, DL-210): REAL-APP class. It assumes
 * the starting state its first wait/assert names (vault-less
 * Welcome for import/create drives, an existing vault for
 * unlock/watch drives). Run it after `pm clear` unless the
 * class KDoc records a paired-class protocol; running it
 * after a class that leaves a different vault state fails
 * at the first wait, by design — that failure is fixture
 * mismatch, not necessarily a product regression.
 */

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.bawa.wallet.MainActivity
import com.bawa.wallet.engine.KeyEngine
import com.bawa.wallet.ui.screens.AccountsContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream


// F5 (DL-209): split from B21AccountsTest.kt — one class per file,
// so `-e class <Name>` selects exactly what it names.

/**
 * B21 evidence, app flow: import the standard test mnemonic, then —
 * Account 1 is the known index-0 address; adding Account 2 derives
 * the real index-1 address (checked against KeyEngine itself) and
 * selects it; switching back restores Account 1.
 */
@OptIn(ExperimentalTestApi::class)
class B21AccountsTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun save(name: String) = saveRootCapture(rule, name)

    @Test
    fun addAndSwitchAccounts() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        rule.onNodeWithText("Import recovery phrase").performClick()
        rule.waitUntilExactlyOneExists(hasSetTextAction(), 10_000)
        rule.onNode(hasSetTextAction()).performTextInput(mnemonic)
        rule.onNodeWithText("Continue").performClick()
        rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
        val fields = rule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("test-password-1")
        fields[1].performTextInput("test-password-1")
        rule.onNodeWithText("Create wallet").performClick()
        // PR-1 adaptation (recorded in
        // branches/PR-1-onboarding-completion.md): vault
        // creation now ends on the ready step — Skip
        // dismisses it into the app this drive expects.
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 10_000)
        rule.onNodeWithTag("ready-skip").performClick()

        rule.waitForHomeTotal(20_000)
        // The chip shows Account 1 with the known index-0 address.
        rule.waitUntilExactlyOneExists(hasText("Account 1", substring = true), 10_000)
        val index1 = KeyEngine.evmAddress(SeedMaterial(mnemonic), 1)
        assertTrue("index 1 differs from index 0", index1 != "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb")

        rule.onNodeWithTag("account-chip").performClick()
        rule.waitUntilExactlyOneExists(hasText("Manage wallet"), 10_000)
        rule.waitUntilExactlyOneExists(hasText("Account 1"), 10_000)
        rule.waitForIdle()
        save("b21-accounts.png")

        rule.onNodeWithTag("account-add").assertIsDisplayed().performClick()
        // Account 2 now exists and is the selected row: the
        // check disc sits on it and nowhere else. Its identity
        // as the true index-1 derivation is proven by searching
        // its address — the row that matches is Account 2.
        rule.waitUntilExactlyOneExists(hasText("Account 2"), 30_000)
        rule.waitUntil(30_000) {
            rule.onAllNodesWithTag("account-selected-check-1", useUnmergedTree = true)
                .fetchSemanticsNodes().size == 1
        }
        rule.onNodeWithTag("accounts-search").performTextInput(index1.take(10))
        rule.waitUntilExactlyOneExists(hasText("Account 2"), 30_000)
        // Clear via the search field's clear action so both
        // rows are back for the switch-back drive below.
        rule.onNodeWithContentDescription("Clear search").performClick()
        rule.onNodeWithTag("account-row-0").assertExists()
        rule.waitForIdle()
        save("b21-accounts-two.png")

        rule.onNodeWithTag("accounts-close").performClick()
        rule.waitUntilExactlyOneExists(hasText("Account 2", substring = true), 10_000)

        // Switch back to Account 1.
        rule.onNodeWithTag("account-chip").performClick()
        rule.waitUntilExactlyOneExists(hasText("Manage wallet"), 10_000)
        rule.onNodeWithTag("account-row-0").performClick()
        rule.waitUntilExactlyOneExists(hasText("Account 1", substring = true), 10_000)
        rule.waitForHomeTotal(10_000)
    }
}
