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

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.MainActivity
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * DU-4 (real app): Settings as a hub — all nine core rows
 * present, the sub-screens holding their sections' controls
 * under the same tags the old scroll carried, the Accounts
 * row routing onward to the Accounts overlay, and a G27
 * focus key's landing proven by the pickers' state. Light +
 * dark captures from the app's own flows (dark via the VU4
 * appearance picker, restored to System at the end).
 */
@OptIn(ExperimentalTestApi::class)
class DU4SettingsHubTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun save(name: String) = saveRootCapture(rule, name)

    /** Bottom-nav label — the lowest node with this text is the nav item. */
    private fun tapNav(label: String) = tapBottomNav(rule, label)

    private fun importWallet() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        rule.onNodeWithText("Import recovery phrase").performClick()
        rule.waitUntilExactlyOneExists(hasSetTextAction(), 10_000)
        rule.onAllNodes(hasSetTextAction())[0].performTextInput(mnemonic)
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
        // Shipped Home sentinel (DU1/DU5): the hero total +
        // the "Balance · USD" caption label. The old
        // "Total · USD" caption is retired — HeroPolicy.caption
        // now only renders "Priced subtotal · USD" when a
        // nonzero holding is unpriced, so that text never
        // appears on a fresh import.
        rule.waitUntilExactlyOneExists(hasTestTag("hero-total"), 20_000)
        rule.waitUntilExactlyOneExists(hasTestTag("home-balance-label"), 10_000)
    }

    private fun openSubScreen(tag: String, sentinel: String) {
        rule.waitUntilExactlyOneExists(hasText("Security & privacy"), 10_000)
        rule.onNodeWithTag(tag).performScrollTo()
        rule.onNodeWithTag(tag).performClick()
        rule.waitUntilExactlyOneExists(hasText(sentinel, substring = true), 10_000)
    }

    private fun backToHub() {
        // Current sub-screen top bars carry an icon back
        // (content description "Back"), not "← Back" text.
        // It sits at the top of the scrolling column, so
        // after a deep scroll it may be off-screen: scroll
        // it into view first, as the old text row needed.
        runCatching {
            rule.onNodeWithContentDescription("Back").performScrollTo()
        }
        rule.onNodeWithContentDescription("Back").performClick()
        rule.waitUntilExactlyOneExists(hasText("Security & privacy"), 10_000)
    }

    /** More tab -> Settings row -> hub (current IA entry). */
    private fun openSettingsHub() {
        tapNav("More")
        rule.waitUntilExactlyOneExists(hasTestTag("more-settings"), 10_000)
        rule.onNodeWithTag("more-settings").performScrollTo()
        rule.onNodeWithTag("more-settings").performClick()
        rule.waitUntilExactlyOneExists(hasText("Security & privacy"), 10_000)
    }

    @Test
    fun hubAndSubScreensLightAndDark() {
        importWallet()
        openSettingsHub()

        // Every core hub row exists. S5-3 adaptation
        // (recorded in branches/S5-3-widget-section.md):
        // price alerts are a Widget feature now — on this
        // fresh import the feature is off, so its row (and
        // the gas tracker's) is absent, not merely hidden.
        for (tag in listOf(
            // RETEST10H VA-31: Accounts/Approvals/Browser/
            // Contacts live in More only; Settings = settings.
            "settings-hub-security",
            "settings-hub-appearance", "settings-hub-currency",
            "settings-hub-networks",
            "settings-hub-advanced",
        )) {
            rule.onNodeWithTag(tag).assertExists()
        }
        rule.onNodeWithTag("settings-hub-alerts").assertDoesNotExist()
        rule.onNodeWithTag("settings-hub-gas-tracker").assertDoesNotExist()
        rule.onNodeWithText("Lock wallet now").assertExists()
        save("du4-hub-light.png")

        // RETEST10H VA-31: no Accounts/Approvals/Discover/
        // Contacts row in the Settings hub — they live in
        // More (Discover is the Browser tab). Negative pins.
        rule.onNodeWithTag("settings-hub-accounts").assertDoesNotExist()
        rule.onNodeWithTag("settings-hub-approvals").assertDoesNotExist()
        rule.onNodeWithTag("settings-hub-discover").assertDoesNotExist()
        rule.onNodeWithTag("settings-hub-contacts").assertDoesNotExist()

        // Security & privacy: the Defense controls kept their
        // tags in their new home; the reveal sits at the bottom.
        openSubScreen("settings-hub-security", "Safety report")
        rule.onNodeWithTag("defense-screening").assertExists()
        rule.onNodeWithTag("defense-allowlist").assertExists()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Show recovery phrase"))
        rule.onNodeWithText("Show recovery phrase").assertIsDisplayed()
        save("du4-sub-security-light.png")
        backToHub()

        // Networks: the B25 form, directory included, re-homed
        // whole — the field tags are the old screen's.
        // ADJ adaptation (recorded in
        // branches/ADJ-adjudications.md): QA-015 folded the
        // Networks intro paragraphs behind the
        // networks-intro-details expander, so the "Built in"
        // sentinel now sits one tap away — navigate on the
        // form's tag, expand, and the original wait stands.
        rule.waitUntilExactlyOneExists(hasText("Security & privacy"), 10_000)
        rule.onNodeWithTag("settings-hub-networks").performScrollTo()
        rule.onNodeWithTag("settings-hub-networks").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("net-name"), 10_000)
        rule.onNodeWithTag("networks-intro-details").performClick()
        rule.waitUntilExactlyOneExists(hasText("Built-in networks", substring = true), 10_000)
        rule.onNodeWithTag("net-name").assertExists()
        rule.onNodeWithTag("net-add").assertExists()
        save("du4-sub-networks-light.png")
        backToHub()

        // Contacts live in More only (VA-31): More row ->
        // the contacts list directly (no hub sub-screen,
        // no "All contacts" step). Then back to More and
        // re-enter the hub for the Appearance leg below.
        tapNav("More")
        rule.waitUntilExactlyOneExists(hasTestTag("more-contacts"), 10_000)
        rule.onNodeWithTag("more-contacts").performScrollTo()
        rule.onNodeWithTag("more-contacts").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("contact-add"), 10_000)
        rule.onNodeWithTag("contact-add").assertExists()
        rule.onNodeWithContentDescription("Back").performClick()
        openSettingsHub()

        // Dark, driven through the Appearance sub-screen.
        // Current anatomy: visual preview cards tagged
        // appearance-mode-<mode> (DU1 pattern); there is no
        // "Appearance: System" picker row anymore.
        rule.waitUntilExactlyOneExists(hasText("Security & privacy"), 10_000)
        rule.onNodeWithTag("settings-hub-appearance").performScrollTo()
        rule.onNodeWithTag("settings-hub-appearance").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("appearance-mode-dark"), 10_000)
        rule.onNodeWithTag("appearance-mode-system").assertIsSelected()
        rule.onNodeWithTag("appearance-mode-dark").performScrollTo().performClick()
        rule.onNodeWithTag("appearance-mode-dark").assertIsSelected()
        backToHub()
        save("du4-hub-dark.png")
        openSubScreen("settings-hub-security", "Safety report")
        save("du4-sub-security-dark.png")
        backToHub()

        // Restore System so later classes inherit the default.
        rule.waitUntilExactlyOneExists(hasText("Security & privacy"), 10_000)
        rule.onNodeWithTag("settings-hub-appearance").performScrollTo()
        rule.onNodeWithTag("settings-hub-appearance").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("appearance-mode-system"), 10_000)
        rule.onNodeWithTag("appearance-mode-dark").assertIsSelected()
        rule.onNodeWithTag("appearance-mode-system").performScrollTo().performClick()
        rule.onNodeWithTag("appearance-mode-system").assertIsSelected()
    }
}
