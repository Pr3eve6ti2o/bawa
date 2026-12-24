package com.bawa.wallet.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.bawa.wallet.ui.screens.HousePrimaryButton
import com.bawa.wallet.ui.screens.HouseSecondaryButton
import com.bawa.wallet.ui.screens.HouseTextButton
import com.bawa.wallet.ui.screens.PhraseWarningContent
import com.bawa.wallet.ui.screens.WalletKeypad
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test

/**
 * MAKEOVER III Step 4 D4 stills (test code only): kit
 * press species + keypad at rest, the same under reduced
 * motion (animator scale 0 — identical resting state),
 * and the shortened copy doors. Motion timings are
 * token-recorded in fragments/d4-motion-copy.md; stills
 * prove resting composition, not frame timing.
 */
@OptIn(ExperimentalTestApi::class)
class Makeover3D4CaptureTest {
    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) {
        val ctx = androidx.test.platform.app.InstrumentationRegistry
            .getInstrumentation().targetContext
        val dir = ctx.getExternalFilesDir(null) ?: return
        val file = java.io.File(dir, name)
        val bitmap = rule.onAllNodes(isRoot())[0].captureToImage()
        file.outputStream().use { out ->
            bitmap.asAndroidBitmap()
                .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        }
        android.util.Log.i("M3D4", "SAVED $name ${file.length()}B")
    }

    private fun phone(
        dark: Boolean = false,
        animatorScale: Float = 1f,
        content: @androidx.compose.runtime.Composable () -> Unit,
    ) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                CompositionLocalProvider(
                    LocalAnimatorScale provides animatorScale,
                ) {
                    Surface(modifier = Modifier.size(412.dp, 915.dp)) {
                        content()
                    }
                }
            }
        }
        rule.waitForIdle()
        Thread.sleep(800)
    }

    @androidx.compose.runtime.Composable
    private fun KitAndKeypad() {
        Column(modifier = Modifier.padding(Spacing.lg)) {
            HousePrimaryButton(label = "Review", onClick = {})
            Spacer(Modifier.height(Spacing.md))
            HouseSecondaryButton(
                label = "View in explorer",
                modifier = Modifier,
                onClick = {},
            )
            HouseTextButton(label = "Back", onClick = {})
            Spacer(Modifier.height(Spacing.xl))
            WalletKeypad(onDigit = {}, onDot = {}, onBackspace = {})
        }
    }

    @Test
    fun captureMotionKit() {
        phone { KitAndKeypad() }
        rule.onNodeWithText("Review").assertIsDisplayed()
        rule.onNodeWithText("View in explorer").assertIsDisplayed()
        save("after-d4-motion-kit.png")
    }

    @Test
    fun captureMotionReducedDark() {
        phone(dark = true, animatorScale = 0f) { KitAndKeypad() }
        rule.onNodeWithText("Review").assertIsDisplayed()
        save("after-d4-motion-reduced-dark.png")
    }



    @Test
    fun captureCopyPhraseWarning() {
        phone {
            Column(modifier = Modifier.padding(Spacing.lg)) {
                PhraseWarningContent(onContinue = {}, onCancel = {})
            }
        }
        rule.onNodeWithText("Understand & continue").assertIsDisplayed()
        save("after-d4-copy-phrase-warning.png")
    }
}
