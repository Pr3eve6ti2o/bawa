package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.bawa.wallet.ui.screens.OnboardingProgressHeader
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * G31a (D12): the onboarding progress header renders the
 * counted create path ("Step N of 4") and nothing outside it.
 * The step transitions themselves ride AppRoot's provided
 * animator scale through Motion.sharedAxis in OnboardingScreen
 * — the real-app drive is on the branch file's VM checklist;
 * this harness pins the header's states + captures.
 */
class G31OnboardingProgressTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun render(step: OnboardStage, createPath: Boolean, dark: Boolean = false) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface {
                    Column(modifier = Modifier.padding(16.dp)) {
                        OnboardingProgressHeader(step = step, createPath = createPath)
                    }
                }
            }
        }
    }

    // Split into one render per test (verification fix, 4 Dec
    // 2026): createComposeRule forbids a second setContent in
    // one test — the assertions and captures are unchanged.
    @Test
    fun step1ShowsItsCount() {
        render(OnboardStage.BACKUP_INTRO, createPath = true)
        rule.onNodeWithText("Step 1 of 4").assertIsDisplayed()
        rule.onNodeWithTag("onboarding-progress").assertIsDisplayed()
        save("g31a-progress-step1.png")
    }

    @Test
    fun step2ShowsItsCount() {
        render(OnboardStage.BACKUP, createPath = true)
        rule.onNodeWithText("Step 2 of 4").assertIsDisplayed()
    }

    @Test
    fun step3ShowsItsCount() {
        render(OnboardStage.QUIZ, createPath = true)
        rule.onNodeWithText("Step 3 of 4").assertIsDisplayed()
    }

    @Test
    fun step4ShowsItsCountDark() {
        render(OnboardStage.PASSWORD, createPath = true, dark = true)
        rule.onNodeWithText("Step 4 of 4").assertIsDisplayed()
        save("g31a-progress-step4-dark.png")
    }

    @Test
    fun welcomeRendersNothing() {
        render(OnboardStage.WELCOME, createPath = true)
        assertEquals(0, rule.onAllNodesWithTag("onboarding-progress").fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithTag("onboarding-progress-label").fetchSemanticsNodes().size)
    }

    @Test
    fun importRendersNothing() {
        render(OnboardStage.IMPORT, createPath = false)
        assertEquals(0, rule.onAllNodesWithTag("onboarding-progress").fetchSemanticsNodes().size)
    }

    @Test
    fun importPathPasswordRendersNothing() {
        // The import path's password step carries no count.
        render(OnboardStage.PASSWORD, createPath = false)
        assertEquals(0, rule.onAllNodesWithTag("onboarding-progress").fetchSemanticsNodes().size)
    }
}
