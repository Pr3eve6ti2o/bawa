package com.bawa.wallet.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import com.bawa.wallet.ui.icons.AppIcons
import com.bawa.wallet.ui.screens.HouseGroupCard
import com.bawa.wallet.ui.screens.HouseIconButton
import com.bawa.wallet.ui.screens.HouseRow
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test

/**
 * Wave32 visual captures (mega 18h): real HouseRow
 * choice/expander state (selected check, expanded
 * chevron up, collapsed chevron down) + HouseIconButton
 * disc pressed ripple held — Nord light, dark 320dp
 * font1.3/2.0, night 360dp, landscape, 600dp font2.0.
 * Fixtures only.
 */
class Wave32CaptureTest {
    @get:Rule val rule = createComposeRule()
    private fun save(name: String) {
        rule.onNodeWithTag("wave32-icon")
            .performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(400)
        saveRootCapture(rule, name)
        rule.onNodeWithTag("wave32-icon")
            .performTouchInput { up() }
    }
    private fun phone(dark: Boolean = false, night: Boolean = false,
        width: Int = 412, height: Int = 915, fontScale: Float = 1f,
        content: @Composable () -> Unit) {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f, fontScale),
                LocalAnimatorScale provides 1f) {
                BawaWalletTheme(darkTheme = dark, nightTheme = night) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(width.dp, height.dp),
                    ) { content() }
                }
            }
        }
    }
    @Composable private fun rows() {
        Column(modifier = Modifier.fillMaxSize().padding(Spacing.lg)
            .verticalScroll(rememberScrollState())) {
            Text(
                "Wave32 Alexander",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(Spacing.md))
            HouseGroupCard {
                HouseRow(
                    title = "USD Alexander Christopher",
                    value = "✓",
                    selected = true,
                    role = androidx.compose.ui.semantics.Role.RadioButton,
                    titleMaxLines = Int.MAX_VALUE,
                    testTag = "wave32-currency",
                    onClick = {},
                )
                HouseRow(
                    title = "Ethereum Alexander Christopher",
                    subtitle = "rpc.example.com",
                    subtitleStrong = true,
                    chevron = true,
                    chevronExpanded = true,
                    stateText = "Expanded",
                    titleMaxLines = Int.MAX_VALUE,
                    testTag = "wave32-rpc-open",
                    onClick = {},
                )
                HouseRow(
                    title = "Base Alexander Christopher",
                    chevron = true,
                    chevronExpanded = false,
                    stateText = "Collapsed",
                    titleMaxLines = Int.MAX_VALUE,
                    testTag = "wave32-rpc-closed",
                    onClick = {},
                )
            }
            Spacer(Modifier.height(Spacing.md))
            Row {
                HouseIconButton(
                    icon = AppIcons.MoreVertOutline,
                    contentDescription = "More options Alexander",
                    testTag = "wave32-icon",
                    onClick = {},
                )
                Spacer(Modifier.width(Spacing.md))
                Text(
                    "Options Alexander Christopher",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(Modifier.height(Spacing.xxl))
        }
    }
    @Test fun rowsNordLight() { phone { rows() }; save("wave32-rows-nord-light.png") }
    @Test fun rowsDark320Font13() { phone(dark=true,width=320,height=1000,fontScale=1.3f){rows()}; save("wave32-rows-dark-320-font13.png") }
    @Test fun rowsDark320Font20() { phone(dark=true,width=320,height=1100,fontScale=2f){rows()}; save("wave32-rows-dark-320-font20.png") }
    @Test fun rowsNight360Font13() { phone(dark=true,night=true,width=360,fontScale=1.3f){rows()}; save("wave32-rows-night-360-font13.png") }
    @Test fun rowsNight600Font20() { phone(dark=true,night=true,width=600,height=1000,fontScale=2f){rows()}; save("wave32-rows-night-600-font20.png") }
    @Test fun rowsLandscapeLight() { phone(width=800,height=420){rows()}; save("wave32-rows-landscape-light.png") }
    @Test fun rowsLandscapeNight() { phone(dark=true,night=true,width=800,height=420){rows()}; save("wave32-rows-landscape-night.png") }
    @Test fun rowsDark360Font20() { phone(dark=true,width=360,height=1100,fontScale=2f){rows()}; save("wave32-rows-dark-360-font20.png") }
    @Test fun rowsLight320Font20() { phone(width=320,height=1100,fontScale=2f){rows()}; save("wave32-rows-light-320-font20.png") }
}
