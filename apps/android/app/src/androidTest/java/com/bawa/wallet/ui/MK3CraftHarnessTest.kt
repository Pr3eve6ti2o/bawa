package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.ui.icons.AppIcons
import com.bawa.wallet.ui.screens.NavTabIcon
import com.bawa.wallet.ui.screens.ChipTone
import com.bawa.wallet.ui.screens.StatusChip
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * MK-3 evidence, COMPONENT HARNESS (labelled as such — these
 * captures prove the components, not an app screen; the real
 * app is proven by MK3RealAppTest):
 *
 *  · The AppIcons set: all twenty vectors render (the grid
 *    names every one; a broken path would render blank and
 *    the capture shows it).
 *  · NavTabIcon (one glyph, both states; 15 Dec 2026)
 *    (the static final state the reduced-motion contract
 *    promises).
 *  · The tonal ladder as rendered swatches — page → raised →
 *    row → sheet steps visible side by side in both themes.
 *  · The muted success token on its working surface: the OK
 *    StatusChip in both themes.
 *
 * Captures land in the app's external files dir as
 * tourMK/mk3-*.png names when the runner pulls them.
 */
class MK3CraftHarnessTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private val set: List<Pair<String, ImageVector>> = listOf(
        "WalletOutline" to AppIcons.WalletOutline,
        "WalletSolid" to AppIcons.WalletSolid,
        "SendOutline" to AppIcons.SendOutline,
        "SendSolid" to AppIcons.SendSolid,
        "SwapOutline" to AppIcons.SwapOutline,
        "SwapSolid" to AppIcons.SwapSolid,
        "ReceiveOutline" to AppIcons.ReceiveOutline,
        "ReceiveSolid" to AppIcons.ReceiveSolid,
        "SettingsOutline" to AppIcons.SettingsOutline,
        "SettingsSolid" to AppIcons.SettingsSolid,
        "ShieldCheck" to AppIcons.ShieldCheck,
        "QrCode" to AppIcons.QrCode,
        "Bolt" to AppIcons.Bolt,
        "Eye" to AppIcons.Eye,
        "Key" to AppIcons.Key,
        "Clock" to AppIcons.Clock,
        "Collectibles" to AppIcons.Collectibles,
        "ChartBar" to AppIcons.ChartBar,
        "Users" to AppIcons.Users,
        "CheckBadge" to AppIcons.CheckBadge,
    )

    @Composable
    private fun IconGrid(dark: Boolean) {
        BawaWalletTheme(darkTheme = dark) {
            Surface(modifier = Modifier.width(380.dp)) {
                Column(modifier = Modifier.padding(12.dp)) {
                    set.chunked(4).forEach { rowItems ->
                        Row {
                            rowItems.forEach { (name, icon) ->
                                Column(modifier = Modifier.width(88.dp).padding(4.dp)) {
                                    Icon(icon, contentDescription = name, modifier = Modifier.size(28.dp))
                                    Text(name, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Split per theme: this ui-test version forbids a second
    // setContent in one test (the MK-2 harness lesson).
    @Test
    fun iconGridRendersAllTwentyLight() {
        rule.setContent { IconGrid(dark = false) }
        for ((name, _) in set) {
            rule.onNodeWithText(name).assertIsDisplayed()
        }
        save("mk3-icons-light.png")
    }

    @Test
    fun iconGridRendersAllTwentyDark() {
        rule.setContent { IconGrid(dark = true) }
        for ((name, _) in set) {
            rule.onNodeWithText(name).assertIsDisplayed()
        }
        save("mk3-icons-dark.png")
    }

    @Composable
    private fun NavStates(dark: Boolean, animatorScale: Float) {
        BawaWalletTheme(darkTheme = dark) {
            CompositionLocalProvider(LocalAnimatorScale provides animatorScale) {
                Surface(modifier = Modifier.width(380.dp)) {
                    Row(modifier = Modifier.padding(16.dp)) {
                        NavTabIcon(
                            icon = AppIcons.WalletOutline,
                            contentDescription = "Portfolio",
                            modifier = Modifier.size(28.dp),
                        )
                        Spacer(Modifier.width(20.dp))
                        NavTabIcon(
                            icon = AppIcons.SwapOutline,
                            contentDescription = "Swap",
                            modifier = Modifier.size(28.dp),
                        )
                        Spacer(Modifier.width(20.dp))
                        NavTabIcon(
                            icon = AppIcons.SettingsOutline,
                            contentDescription = "Settings",
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
            }
        }
    }

    @Test
    fun navIconStatesRenderScale1Dark() {
        // Settled state (no pop since 15 Dec 2026).
        rule.setContent { NavStates(dark = true, animatorScale = 1f) }
        rule.waitForIdle()
        save("mk3-navstates-dark.png")
    }

    @Test
    fun navIconStatesRenderScale0Light() {
        // Scale 0: the static final state — same render, no
        // animation window at all.
        rule.setContent { NavStates(dark = false, animatorScale = 0f) }
        rule.waitForIdle()
        save("mk3-navstates-static-light.png")
    }

    @Composable
    private fun LadderAndSuccess(dark: Boolean) {
        BawaWalletTheme(darkTheme = dark) {
            Surface(modifier = Modifier.width(380.dp)) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row {
                        val scheme = MaterialTheme.colorScheme
                        for ((label, color) in listOf(
                            "Page" to scheme.background,
                            "Raised" to scheme.surface,
                            "Row" to scheme.surfaceVariant,
                            "Sheet" to scheme.surfaceContainer,
                        )) {
                            Column(modifier = Modifier.padding(end = 8.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .background(color),
                                )
                                Text(label, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row {
                        StatusChip(text = "Confirmed", tone = ChipTone.OK)
                        Spacer(Modifier.width(8.dp))
                        StatusChip(text = "Connected", tone = ChipTone.OK)
                    }
                }
            }
        }
    }

    @Test
    fun ladderSwatchesAndSuccessChipRenderLight() {
        rule.setContent { LadderAndSuccess(dark = false) }
        rule.onNodeWithText("Confirmed").assertIsDisplayed()
        save("mk3-ladder-light.png")
    }

    @Test
    fun ladderSwatchesAndSuccessChipRenderDark() {
        rule.setContent { LadderAndSuccess(dark = true) }
        rule.onNodeWithText("Confirmed").assertIsDisplayed()
        save("mk3-ladder-dark.png")
    }
}
