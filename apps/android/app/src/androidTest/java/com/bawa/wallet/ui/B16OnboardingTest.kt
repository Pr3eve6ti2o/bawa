package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.bawa.wallet.ui.screens.BackupContent
import com.bawa.wallet.ui.screens.PhraseWarningContent
import com.bawa.wallet.ui.screens.QuizContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * B16 evidence: captures the real onboarding compositions — the
 * concealed backup (words masked, continue disabled), the revealed
 * backup, the masked-grid quiz with word chips, and the 4-point
 * warning sheet that gates the Settings phrase reveal.
 */
class B16OnboardingTest {

    @get:Rule
    val rule = createComposeRule()

    private val words = listOf(
        "legal", "winner", "thank", "year", "wave", "sausage",
        "worth", "useful", "legal", "winner", "thank", "yellow",
        "voyage", "together", "obtain", "token", "rare", "horror",
        "glance", "profit", "yellow", "vibrant", "theory", "vintage",
    )

    private fun save(name: String) = saveRootCapture(rule, name)

    @Test
    fun captureBackupConcealedThenRevealed() {
        rule.setContent {
            BawaWalletTheme {
                Column(modifier = Modifier.padding(16.dp)) {
                    BackupContent(words = words, onContinue = {})
                }
            }
        }
        save("b16-backup-concealed.png")
        // RP1F adaptation (recorded in branches/RP1F-create-flow-fix.md):
        // the reveal is a latched tap again (G31b's hold is
        // retired) — tap Reveal, capture, tap Hide to re-cover.
        rule.onNodeWithTag("backup-reveal").performClick()
        save("b16-backup-revealed.png")
        rule.onNodeWithTag("backup-hide").performClick()
        rule.waitForIdle()
    }

    @Test
    fun captureQuiz() {
        rule.setContent {
            BawaWalletTheme {
                Column(modifier = Modifier.padding(16.dp)) {
                    QuizContent(words = words, onPassed = {}, onBack = {})
                }
            }
        }
        save("b16-quiz.png")
    }

    @Test
    fun capturePhraseWarning() {
        rule.setContent {
            BawaWalletTheme {
                Column(modifier = Modifier.padding(16.dp)) {
                    PhraseWarningContent(onContinue = {}, onCancel = {})
                }
            }
        }
        save("b16-phrase-warning.png")
    }
}
