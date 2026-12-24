package com.bawa.wallet.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.bawa.wallet.ui.icons.AppIcons
import com.bawa.wallet.ui.screens.ChipTone
import com.bawa.wallet.ui.screens.HouseBanner
import com.bawa.wallet.ui.screens.HouseBannerTone
import com.bawa.wallet.ui.screens.HouseChipRow
import com.bawa.wallet.ui.screens.HouseIconButton
import com.bawa.wallet.ui.screens.HouseSearchField
import com.bawa.wallet.ui.screens.HouseSelectChip
import com.bawa.wallet.ui.screens.HouseStatusPill
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test

/**
 * Wave28 visual captures (mega 18h): real connect
 * radio colours + browser progress + HouseField label/
 * colours + kit banner/pill/chip/search/icon-button
 * surface ink — Nord light, dark 320dp font1.3/2.0,
 * night 360dp, landscape, 600dp font2.0. Fixtures only.
 */
class Wave28CaptureTest {
    @get:Rule val rule = createComposeRule()
    private fun save(name: String) = saveRootCapture(rule, name)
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(
                    selected = true, onClick = {},
                    colors = RadioButtonDefaults.colors(
                        selectedColor = MaterialTheme.colorScheme.primary,
                        unselectedColor = MaterialTheme.colorScheme.outline,
                        disabledSelectedColor = MaterialTheme.colorScheme.outline,
                        disabledUnselectedColor = MaterialTheme.colorScheme.outline,
                    ),
                )
                Text(
                    "Account 1 Alexander Christopher",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                HouseIconButton(
                    icon = AppIcons.CloseOutline,
                    contentDescription = "Clear",
                    onClick = {},
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(
                    selected = false, onClick = {},
                    colors = RadioButtonDefaults.colors(
                        selectedColor = MaterialTheme.colorScheme.primary,
                        unselectedColor = MaterialTheme.colorScheme.outline,
                        disabledSelectedColor = MaterialTheme.colorScheme.outline,
                        disabledUnselectedColor = MaterialTheme.colorScheme.outline,
                    ),
                )
                Text(
                    "Account 2",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(Modifier.height(Spacing.md))
            LinearProgressIndicator(
                progress = { 0.62f },
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
            Spacer(Modifier.height(Spacing.md))
            HouseField(
                value = "0x1234567890abcdef",
                onValueChange = {},
                label = "Recipient address Alexander",
                description = "1,234.56 VERYLONGMEMECOIN available",
            )
            Spacer(Modifier.height(Spacing.md))
            HouseSearchField(
                value = "",
                onValueChange = {},
                placeholder = "Search tokens, activity, contacts",
            )
            Spacer(Modifier.height(Spacing.md))
            HouseBanner(
                text = "This site can ask you to sign. Check every character.",
                tone = HouseBannerTone.CAUTION,
            )
            Spacer(Modifier.height(Spacing.md))
            HouseChipRow {
                HouseSelectChip(label = "Arbitrum One", selected = true, onClick = {})
                HouseSelectChip(label = "Base", selected = false, onClick = {})
            }
            Spacer(Modifier.height(Spacing.md))
            HouseStatusPill(text = "Confirmed", tone = ChipTone.OK)
            Spacer(Modifier.height(Spacing.xxl))
        }
    }
    @Test fun rowsNordLight() { phone { rows() }; save("wave28-rows-nord-light.png") }
    @Test fun rowsDark320Font13() { phone(dark=true,width=320,height=1000,fontScale=1.3f){rows()}; save("wave28-rows-dark-320-font13.png") }
    @Test fun rowsDark320Font20() { phone(dark=true,width=320,height=1100,fontScale=2f){rows()}; save("wave28-rows-dark-320-font20.png") }
    @Test fun rowsNight360Font13() { phone(dark=true,night=true,width=360,fontScale=1.3f){rows()}; save("wave28-rows-night-360-font13.png") }
    @Test fun rowsNight600Font20() { phone(dark=true,night=true,width=600,height=1000,fontScale=2f){rows()}; save("wave28-rows-night-600-font20.png") }
    @Test fun rowsLandscapeLight() { phone(width=800,height=420){rows()}; save("wave28-rows-landscape-light.png") }
    @Test fun rowsLandscapeNight() { phone(dark=true,night=true,width=800,height=420){rows()}; save("wave28-rows-landscape-night.png") }
    @Test fun rowsDark360Font20() { phone(dark=true,width=360,height=1100,fontScale=2f){rows()}; save("wave28-rows-dark-360-font20.png") }
    @Test fun rowsLight320Font20() { phone(width=320,height=1100,fontScale=2f){rows()}; save("wave28-rows-light-320-font20.png") }
}
