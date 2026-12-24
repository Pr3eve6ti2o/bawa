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
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.bawa.wallet.MainActivity
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.data.ContactAddressRecord
import com.bawa.wallet.data.ContactRecord
import com.bawa.wallet.history.ContactHistory
import com.bawa.wallet.history.Direction
import com.bawa.wallet.history.FeedEntry
import com.bawa.wallet.history.HistoryItem
import com.bawa.wallet.ui.screens.AccountsContent
import com.bawa.wallet.ui.screens.ContactPageContent
import com.bawa.wallet.ui.screens.ContactsContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal

// F5 (DL-209): split from G28NetWorthContactsTest.kt — one class per file,
// so `-e class <Name>` selects exactly what it names.

/**
 * G28 evidence, real app: import the test wallet, create a
 * contact through the Contacts UI (More > Contacts, current
 * IA), leave and re-enter the list, open its page from the
 * list row, and Send from the page — landing on
 * the send form with the recipient prefilled (the
 * pendingScanned route, B17 gate passed on the way).
 */
@OptIn(ExperimentalTestApi::class)
class G28RealAppTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun save(name: String) = saveRootCapture(rule, name)

    /** Bottom-nav label — the lowest node with this text is the nav item. */
    private fun tapNav(label: String) = tapBottomNav(rule, label)

    @Test
    fun contactCreatedInUiAppearsInBookAndSends() {
        val contactAddress = com.bawa.wallet.engine.KeyEngine.evmAddress(SeedMaterial(mnemonic), 1)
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

        // More -> Contacts -> Add contact (current IA:
        // Contacts live in More only, VA-31; the list is
        // reached directly, no Settings hub sub-screen).
        tapNav("More")
        rule.waitUntilExactlyOneExists(hasTestTag("more-contacts"), 10_000)
        rule.onNodeWithTag("more-contacts").performScrollTo()
        rule.onNodeWithTag("more-contacts").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("contact-add"), 10_000)
        rule.onNodeWithTag("contact-add").performClick()
        rule.waitUntilExactlyOneExists(hasText("Add contact"), 10_000)
        rule.onNodeWithTag("contact-name-field").performTextInput("Mom")
        rule.onNodeWithTag("contact-address-field-0").performTextInput(contactAddress)
        rule.onNodeWithTag("contact-save").performClick()
        // Back on the list, the new contact is there.
        rule.waitUntilExactlyOneExists(hasText("Mom"), 10_000)

        // Leave to More and re-enter: the list still carries
        // the entry, and its row opens the same page.
        rule.onNodeWithContentDescription("Back").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("more-contacts"), 10_000)
        rule.onNodeWithTag("more-contacts").performScrollTo()
        rule.onNodeWithTag("more-contacts").performClick()
        rule.waitUntilExactlyOneExists(hasText("Mom"), 10_000)
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Mom"))
        rule.onNodeWithText("Mom").performClick()
        rule.waitUntilExactlyOneExists(hasText("Mom"), 10_000)
        rule.onNodeWithTag("contact-page-name").assertIsDisplayed()
        save("g28-realapp-contact-page.png")

        // Send from the page: the B17 first-use gate may cover
        // the form on this fresh wallet — pass it if it shows,
        // then the recipient is prefilled on the form.
        rule.onNodeWithTag("contact-send-0").performClick()
        // The stored/prefilled recipient is the lowercase form.
        val storedAddress = contactAddress.lowercase()
        rule.waitUntil(15_000) {
            rule.onAllNodesWithTag("scam-gate-checkbox").fetchSemanticsNodes().isNotEmpty() ||
                rule.onAllNodesWithText(storedAddress).fetchSemanticsNodes().isNotEmpty()
        }
        if (rule.onAllNodesWithTag("scam-gate-checkbox").fetchSemanticsNodes().isNotEmpty()) {
            rule.onNodeWithTag("scam-gate-checkbox").performClick()
            rule.onNodeWithTag("scam-gate-confirm").performClick()
        }
        rule.waitUntilExactlyOneExists(hasText(storedAddress), 15_000)
    }
}
