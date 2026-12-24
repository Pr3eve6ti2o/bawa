package com.bawa.wallet.ui

import android.content.ComponentName
import android.content.pm.PackageManager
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
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.ui.screens.AppIconPicker
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * G31c (U20): the launcher-icon picker renders the three owl
 * variants and reports selections; and LauncherIcons.apply —
 * driven against the real package manager — leaves exactly the
 * chosen alias enabled (restoring the shipped default after
 * itself, whatever it finds).
 */
class G31LauncherIconsTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    @Test
    fun pickerShowsThreeVariantsAndReportsSelection() {
        var chosen: LauncherIcon? = null
        rule.setContent {
            BawaWalletTheme {
                Surface {
                    Column(modifier = Modifier.padding(16.dp)) {
                        AppIconPicker(
                            selected = LauncherIcon.DEFAULT,
                            onSelect = { chosen = it },
                        )
                    }
                }
            }
        }
        rule.onNodeWithText("App icon").assertIsDisplayed()
        rule.onNodeWithTag("app-icon-default").assertIsDisplayed()
        rule.onNodeWithTag("app-icon-violet").assertIsDisplayed()
        rule.onNodeWithTag("app-icon-midnight").assertIsDisplayed()
        save("g31c-icon-picker.png")
        rule.onNodeWithTag("app-icon-violet").performClick()
        assertEquals(LauncherIcon.VIOLET, chosen)
    }

    @Test
    fun pickerRendersInDarkTheme() {
        rule.setContent {
            BawaWalletTheme(darkTheme = true) {
                Surface {
                    Column(modifier = Modifier.padding(16.dp)) {
                        AppIconPicker(
                            selected = LauncherIcon.MIDNIGHT,
                            onSelect = {},
                        )
                    }
                }
            }
        }
        rule.onNodeWithText("Midnight").assertIsDisplayed()
        save("g31c-icon-picker-dark.png")
    }

    @Test
    fun applyLeavesExactlyTheChosenAliasEnabled() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val pm = context.packageManager
        fun state(icon: LauncherIcon): Int = pm.getComponentEnabledSetting(
            ComponentName(
                context.packageName,
                "${context.packageName}.${LauncherIcons.aliasName(icon)}",
            ),
        )
        try {
            LauncherIcons.apply(context, LauncherIcon.VIOLET)
            assertEquals(
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                state(LauncherIcon.VIOLET),
            )
            assertEquals(
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                state(LauncherIcon.DEFAULT),
            )
            assertEquals(
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                state(LauncherIcon.MIDNIGHT),
            )
            assertEquals(LauncherIcon.VIOLET, LauncherIcons.current(context))
        } finally {
            // Restore the shipped default whatever happened, so
            // the device's launcher state is the shipped state.
            LauncherIcons.apply(context, LauncherIcon.DEFAULT)
        }
        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            state(LauncherIcon.DEFAULT),
        )
        assertTrue(state(LauncherIcon.VIOLET) != PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
    }
}
