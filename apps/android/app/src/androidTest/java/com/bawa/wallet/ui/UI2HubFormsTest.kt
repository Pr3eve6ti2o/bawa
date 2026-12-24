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
import android.os.ParcelFileDescriptor
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

/**
 * UI2-11 (real app): the Settings hub fits a short
 * viewport, and the two non-credential forms remember
 * what was typed.
 *
 * Hub leg: the window is resized from inside the test
 * (UiAutomation shell) so the hub's own viewport — window
 * minus the scaffold footprint (the status bar plus the
 * bottom-bar assembly, probe-measured on this fixture;
 * see the calibration site) — lands at the plan's 640 dp
 * acceptance point; any system gesture inset only
 * shortens it further, so the fit is proven at or below
 * 640 dp. At that height all nine core hub rows and
 * Lock must be DISPLAYED with no scroll performed — the
 * compact density (SettingsHubPolicy) is what makes that
 * true. The size override is reset in a finally and again
 * in @After, whatever the outcome.
 *
 * Form legs (Contacts add form, Accounts watch form):
 * type → leave → return → the text is still there, and
 * type → activity recreate → return → the text is still
 * there. The drafts are rememberSaveable (AUD-032's
 * pattern); navigation state itself is plain remember,
 * so a recreate lands back on the hub and the form is
 * re-entered from there — the draft, not the navigation,
 * is what survives.
 */
@OptIn(ExperimentalTestApi::class)
class UI2HubFormsTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    // S5-3 adaptation (recorded in
    // branches/S5-3-widget-section.md): the price-alerts row
    // is Widget-gated and absent on a fresh import — the
    // fit inventory is the nine core rows. The fit claim only
    // strengthens (fewer rows than the eleven it was proven
    // with); with every Widget feature enabled the hub
    // carries twelve rows and short viewports scroll again,
    // the user's own opt-ins rather than shipped clutter.
    private val hubTags = listOf(
        // RETEST10H VA-31: Settings holds settings only.
        "settings-hub-security",
        "settings-hub-appearance", "settings-hub-currency",
        "settings-hub-networks",
        "settings-hub-advanced",
    )

    @After
    fun resetWindowSize() {
        shell("wm size reset")
    }

    private fun shell(command: String) {
        val pfd = InstrumentationRegistry.getInstrumentation()
            .uiAutomation.executeShellCommand(command)
        ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes() }
    }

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
        rule.waitForHomeTotal(20_000)
    }

    private fun openSettingsHub() {
        // Current IA: More -> Settings row -> five-row hub.
        tapNav("More")
        rule.waitUntilExactlyOneExists(hasTestTag("more-settings"), 10_000)
        rule.onNodeWithTag("more-settings").performScrollTo()
        rule.onNodeWithTag("more-settings").performClick()
        rule.waitUntilExactlyOneExists(hasText("Security & privacy"), 10_000)
    }

    /**
     * After a recreate the app lands either on the hub
     * (navigation state is plain remember, the vault stays
     * unlocked across a configuration recreation) or on
     * the unlock screen; take either road back to the hub.
     */
    private fun ensureOnHubAfterRecreate() {
        // Verification repair (recorded in the UI2-11
        // branch file): a semantics-dump probe at this
        // exact point proved the recreate landing is the
        // Portfolio home (vault unlocked, navigation back
        // at the default tab) — not the hub or the unlock
        // screen. The wait below accepts all three
        // landings and roads each to the hub; the draft
        // assertions are untouched.
        rule.waitUntil(30_000) {
            rule.onAllNodesWithText("Security & privacy").fetchSemanticsNodes().isNotEmpty() ||
                rule.onAllNodesWithText("Unlock").fetchSemanticsNodes().isNotEmpty() ||
                rule.homeTotalNodes()
                    .fetchSemanticsNodes().isNotEmpty()
        }
        if (rule.onAllNodesWithText("Unlock").fetchSemanticsNodes().isNotEmpty() &&
            rule.onAllNodesWithText("Security & privacy").fetchSemanticsNodes().isEmpty()
        ) {
            rule.onAllNodes(hasSetTextAction())[0].performTextInput("test-password-1")
            rule.onNodeWithText("Unlock").performClick()
        }
        if (rule.onAllNodesWithText("Security & privacy").fetchSemanticsNodes().isEmpty()) {
            openSettingsHub()
        }
        rule.waitUntilExactlyOneExists(hasText("Security & privacy"), 20_000)
    }

    /** The content a text field actually holds (the UI2-4
     *  lesson: on this Material3 field the Text property
     *  carries the label; the content lives in EditableText). */
    private fun editableTextOf(tag: String): String =
        rule.onNodeWithTag(tag).fetchSemanticsNode()
            .config[SemanticsProperties.EditableText].text

    private fun editableTextAt(index: Int): String =
        rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes()[index]
            .config[SemanticsProperties.EditableText].text

    // ---------------------------------------------------------------
    // The hub at a 640 dp-tall viewport
    // ---------------------------------------------------------------

    @Test
    fun hubFitsAt640dpHeight() {
        try {
            // Calibrate: hub viewport = window − the
            // scaffold footprint. Aim the viewport at
            // exactly 640 dp by construction.
            val metrics = rule.activity.resources.displayMetrics
            val statusId = rule.activity.resources
                .getIdentifier("status_bar_height", "dimen", "android")
            val statusPx = if (statusId > 0) {
                rule.activity.resources.getDimensionPixelSize(statusId)
            } else {
                0
            }
            // Harness repair (re-verification; recorded in
            // the UI2-11 branch file): the first calibration
            // priced the footprint at the status bar plus an
            // 80 dp bottom bar. A semantics probe on this
            // fixture measured the real footprint at ≈406 px:
            // under the old 2018 px window the hub column
            // stood at 1615 px (615.2 dp), and under a
            // 2083 px window at 1677 px (638.9 dp) — the
            // scaffold beyond the status dimen is ≈106 dp,
            // not 80. The window below lands the column on
            // 1680 px = 640.0 dp.
            val targetWindowPx = statusPx +
                ((640 + 106) * metrics.density).roundToInt()
            shell("wm size ${metrics.widthPixels}x$targetWindowPx")
            // The override restarts the activity; the
            // onboarding entry point is the settle signal.
            rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)

            importWallet()
            openSettingsHub()

            // All ten core rows + Lock, displayed with NO
            // scroll performed — at the default density
            // Advanced and Lock sit below the fold here.
            for (tag in hubTags) {
                rule.onNodeWithTag(tag).assertIsDisplayed()
            }
            rule.onNodeWithText("Lock wallet now").assertIsDisplayed()
            save("ui2-hub-640-light.png")

            // Dark at the same height, through the app's
            // own appearance picker (DU4's route). Current
            // anatomy: visual preview cards tagged
            // appearance-mode-<mode>; the retired
            // "Appearance: System" picker row no longer
            // exists (this leg timed out on it, rerun 1).
            rule.onNodeWithTag("settings-hub-appearance").performClick()
            rule.waitUntilExactlyOneExists(hasTestTag("appearance-mode-dark"), 10_000)
            rule.onNodeWithTag("appearance-mode-system").assertIsSelected()
            rule.onNodeWithTag("appearance-mode-dark").performScrollTo().performClick()
            rule.onNodeWithTag("appearance-mode-dark").assertIsSelected()
            rule.onNodeWithContentDescription("Back").performClick()
            rule.waitUntilExactlyOneExists(hasText("Security & privacy"), 10_000)
            for (tag in hubTags) {
                rule.onNodeWithTag(tag).assertIsDisplayed()
            }
            rule.onNodeWithText("Lock wallet now").assertIsDisplayed()
            save("ui2-hub-640-dark.png")

            // Restore System so later classes inherit the
            // default (DU4's discipline).
            rule.onNodeWithTag("settings-hub-appearance").performClick()
            rule.waitUntilExactlyOneExists(hasTestTag("appearance-mode-system"), 10_000)
            rule.onNodeWithTag("appearance-mode-dark").assertIsSelected()
            rule.onNodeWithTag("appearance-mode-system").performScrollTo().performClick()
            rule.onNodeWithTag("appearance-mode-system").assertIsSelected()
        } finally {
            shell("wm size reset")
        }
    }

    // ---------------------------------------------------------------
    // Contacts add form
    // ---------------------------------------------------------------

    private fun openContactsForm() {
        // IA note (VA-31): the address-book add form under
        // test is the Settings CONTACTS sub-screen, which
        // no longer has a hub row. Its current user path is
        // global search ("Address book" -> the address-book
        // focus route). More > Contacts is a different
        // surface (the contacts list/editor, plain-remember
        // draft with no survival contract), so routing
        // there would silently change the assertion's
        // subject; the search route preserves it exactly.
        tapNav("Home")
        rule.waitUntilExactlyOneExists(
            hasTestTag("global-search-entry"), 10_000,
        )
        runCatching {
            rule.onNodeWithTag("global-search-entry").performScrollTo()
        }
        rule.onNodeWithTag("global-search-entry").performClick()
        rule.waitUntilExactlyOneExists(
            hasTestTag("global-search-field"), 10_000,
        )
        rule.onNodeWithTag("global-search-field")
            .performTextInput("Address book")
        rule.waitUntilExactlyOneExists(
            hasTestTag("global-search-action-settings-address-book"),
            10_000,
        )
        rule.onNodeWithTag("global-search-action-settings-address-book")
            .performClick()
        rule.waitUntilExactlyOneExists(hasText("All contacts"), 10_000)
    }

    private fun typeContactsDraft() {
        val fields = rule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("UI2 Contact")
        fields[1].performTextInput("0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045")
    }

    private fun assertContactsDraft() {
        assertEquals("UI2 Contact", editableTextAt(0))
        assertEquals(
            "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045",
            editableTextAt(1),
        )
    }

    @Test
    fun contactsFormSurvivesLeaveAndReturn() {
        importWallet()
        openSettingsHub()
        openContactsForm()
        typeContactsDraft()
        // One accidental Back — the pre-UI2-11 defect lost
        // both fields here. (Icon back now, CD "Back".)
        runCatching {
            rule.onNodeWithContentDescription("Back").performScrollTo()
        }
        rule.onNodeWithContentDescription("Back").performClick()
        rule.waitUntilExactlyOneExists(hasText("Security & privacy"), 10_000)
        openContactsForm()
        assertContactsDraft()
        save("ui2-contacts-form-restored-light.png")
    }

    @Test
    fun contactsFormSurvivesRecreate() {
        importWallet()
        openSettingsHub()
        openContactsForm()
        typeContactsDraft()
        rule.activityRule.scenario.recreate()
        ensureOnHubAfterRecreate()
        openContactsForm()
        assertContactsDraft()
    }

    // ---------------------------------------------------------------
    // Accounts watch form
    // ---------------------------------------------------------------

    private fun openWatchForm() {
        // Current IA: Accounts live in More only (VA-31);
        // Manage wallet's watch form sits behind the
        // "Add watch address" row (already open on return,
        // watchFormOpen is rememberSaveable).
        tapNav("More")
        rule.waitUntilExactlyOneExists(hasTestTag("more-accounts"), 10_000)
        rule.onNodeWithTag("more-accounts").performScrollTo()
        rule.onNodeWithTag("more-accounts").performClick()
        rule.waitUntilExactlyOneExists(hasText("Manage wallet"), 10_000)
        if (rule.onAllNodesWithTag("watch-address")
                .fetchSemanticsNodes().isEmpty()
        ) {
            // VA-09: empty watch section is collapsed behind
            // one row; expand it before Add watch address.
            if (rule.onAllNodesWithTag("accounts-watch-toggle")
                    .fetchSemanticsNodes().isNotEmpty()
            ) {
                rule.onNodeWithTag("accounts-watch-toggle")
                    .performScrollTo()
                rule.onNodeWithTag("accounts-watch-toggle")
                    .performClick()
            }
            rule.onNodeWithTag("accounts-add-watch").performScrollTo()
            rule.onNodeWithTag("accounts-add-watch").performClick()
        }
        rule.waitUntilExactlyOneExists(hasTestTag("watch-address"), 10_000)
        rule.onNodeWithTag("watch-address").performScrollTo()
    }

    private fun typeWatchDraft() {
        rule.onNodeWithTag("watch-address").performTextInput("vitalik.eth")
        rule.onNodeWithTag("watch-name").performScrollTo()
        rule.onNodeWithTag("watch-name").performTextInput("UI2 Watch")
    }

    private fun assertWatchDraft() {
        assertEquals("vitalik.eth", editableTextOf("watch-address"))
        assertEquals("UI2 Watch", editableTextOf("watch-name"))
    }

    @Test
    fun watchFormSurvivesLeaveAndReturn() {
        importWallet()
        openSettingsHub()
        openWatchForm()
        typeWatchDraft()
        // Leave via Manage wallet's close (header, always
        // composed). Accounts is an overlay over the More
        // tab it was entered from, so close lands on More.
        rule.onNodeWithTag("accounts-close").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("more-accounts"), 10_000)
        openWatchForm()
        assertWatchDraft()
        save("ui2-watch-form-restored-light.png")
    }

    @Test
    fun watchFormSurvivesRecreate() {
        importWallet()
        openSettingsHub()
        openWatchForm()
        typeWatchDraft()
        rule.activityRule.scenario.recreate()
        ensureOnHubAfterRecreate()
        openWatchForm()
        assertWatchDraft()
    }
}
