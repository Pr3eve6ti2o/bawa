package com.bawa.wallet.ui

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

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import com.bawa.wallet.MainActivity
import org.junit.Rule
import org.junit.Test

/**
 * DU-1 (real app): Home after the simplification — the hero
 * carries no address copy pill, the caption is the shipped
 * "Balance · USD [· Updated HH:mm]" label (home-balance-label;
 * the old "Total · USD" caption was retired by the anatomy
 * rounds — skill-test fix, 15 Dec 2026) with the precise
 * claim one tap away in Data details, the freshness fact is
 * folded into that label (no separate hero-freshness line),
 * and the duplicated search toggle and refresh icon are
 * gone. Light + dark captures from the app's own flows
 * (dark via More → Settings → Appearance, restored to
 * System at the end; bottom nav is Home/Send/Swap/Browser/
 * More — there is no Settings or Portfolio nav item).
 */
@OptIn(ExperimentalTestApi::class)
class DU1HomeTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun importWallet() {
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
        // Shipped home sentinel: hero total + the Balance
        // caption naming the display currency.
        rule.waitUntilExactlyOneExists(hasTestTag("hero-total"), 20_000)
        rule.waitUntilExactlyOneExists(hasTestTag("home-balance-label"), 10_000)
    }

    /** More → Settings → Appearance; pick [modeTag], prove it selected. */
    private fun pickAppearance(modeTag: String) {
        rule.onNodeWithTag("nav-more").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("more-settings"), 10_000)
        rule.onNodeWithTag("more-settings").performScrollTo().performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("settings-hub-appearance"), 10_000)
        rule.onNodeWithTag("settings-hub-appearance").performScrollTo().performClick()
        rule.waitUntilExactlyOneExists(hasTestTag(modeTag), 10_000)
        rule.onNodeWithTag(modeTag).performScrollTo().performClick()
        rule.onNodeWithTag(modeTag).assertIsSelected()
    }

    @Test
    fun slimmedHomeLightAndDark() {
        importWallet()
        // The caption names the currency; the old separate
        // freshness line is retired (its fact is folded into
        // the caption / Data-details sheet).
        rule.onNodeWithTag("home-balance-label").assertIsDisplayed()
        rule.onNodeWithTag("home-balance-label")
            .assertTextContains("Balance", substring = true)
        rule.onNodeWithTag("home-balance-label")
            .assertTextContains("USD", substring = true)
        rule.onNodeWithTag("hero-total").assertIsDisplayed()
        rule.onNodeWithTag("hero-freshness").assertDoesNotExist()

        // The duplications are gone.
        rule.onNodeWithContentDescription("Copy address").assertDoesNotExist()
        rule.onNodeWithContentDescription("Refresh balances").assertDoesNotExist()
        rule.onNodeWithTag("home-search-toggle").assertDoesNotExist()

        // R1: no developer-status strip on home; chips only
        // when actionable.
        rule.onNodeWithTag("home-status-strip").assertDoesNotExist()
        save("du1-home-light.png")

        // The precise caption claim is one tap away, in the
        // Data details sheet (opened from the footer's
        // "Data details" row; the sheet's Total row is the
        // precise basis the hero caption abbreviates).
        rule.onNode(hasScrollAction())
            .performScrollToNode(hasTestTag("home-data-details"))
        rule.onNodeWithTag("home-data-details").assertIsDisplayed()
        rule.onNodeWithText("Data details").performClick()
        rule.waitUntil(15_000) {
            rule.onAllNodesWithTag("data-details-sheet").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Total").assertExists()
        // Dismiss with system back (sheet is taller at the
        // new density; the old scrim tap lands on the sheet).
        androidx.test.espresso.Espresso.pressBack()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("Tracked token value").fetchSemanticsNodes().isEmpty() &&
                rule.onAllNodesWithText("Priced subtotal").fetchSemanticsNodes().isEmpty()
        }

        // Dark via More → Settings → Appearance; restore System.
        pickAppearance("appearance-mode-dark")
        rule.onNodeWithTag("nav-home").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithTag("hero-total").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithTag("home-balance-label")
            .assertTextContains("USD", substring = true)
        rule.onNodeWithTag("hero-freshness").assertDoesNotExist()
        save("du1-home-dark.png")
        pickAppearance("appearance-mode-system")
    }
}
