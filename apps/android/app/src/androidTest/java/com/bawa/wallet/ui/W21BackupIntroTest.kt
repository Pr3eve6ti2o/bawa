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
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.bawa.wallet.ui.screens.BackupIntroContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * W2-1: the "Why your backup matters" intro step renders its
 * three points (only way back / nobody can recover it / never
 * share it) and its Continue action hands over to the existing
 * backup step. The B16 backup itself is covered by
 * B16OnboardingTest, unchanged.
 */
class W21BackupIntroTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun render(dark: Boolean = false, onContinue: () -> Unit = {}) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface {
                    Column(modifier = Modifier.padding(16.dp)) {
                        BackupIntroContent(onContinue = onContinue)
                    }
                }
            }
        }
    }

    @Test
    fun introStatesTheThreePoints() {
        render()
        rule.onNodeWithText("Backup matters").assertIsDisplayed()
        rule.onNodeWithText(
            "Your recovery phrase is the only way back into this wallet if this phone is lost, broken or replaced.",
        ).assertIsDisplayed()
        rule.onNodeWithText(
            "Nobody can recover it for you. There is no password reset for the phrase, and no support team can restore it.",
        ).assertIsDisplayed()
        rule.onNodeWithText(
            "Anyone who sees the phrase can take the funds in this wallet. Keep it offline, and never share it — support will never ask for it.",
        ).assertIsDisplayed()
        save("w21-backup-intro.png")
    }

    @Test
    fun continueHandsOverToTheBackupStep() {
        var continued = false
        render(onContinue = { continued = true })
        rule.onNodeWithTag("backup-intro-continue").performClick()
        assertTrue(continued)
    }

    @Test
    fun introRendersInDarkTheme() {
        render(dark = true)
        rule.onNodeWithText("Backup matters").assertIsDisplayed()
        save("w21-backup-intro-dark.png")
    }
}
