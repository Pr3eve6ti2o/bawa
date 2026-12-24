package com.bawa.wallet.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.bawa.wallet.ui.screens.ChipTone
import com.bawa.wallet.ui.screens.HouseChipRow
import com.bawa.wallet.ui.screens.HouseFittedToken
import com.bawa.wallet.ui.screens.HouseRow
import com.bawa.wallet.ui.screens.HouseSelectChip
import com.bawa.wallet.ui.screens.HouseStatusPill
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test

/**
 * Wave21 visual captures (mega 18h): real HouseRow mono
 * subtitle, wrapped select/status chips, identity
 * headings — Nord light, dark 320dp font1.3/2.0, night
 * 360dp, landscape, 600dp font2.0. Fixtures only.
 */
class Wave21CaptureTest {
    @get:Rule val rule = createComposeRule()
    private fun save(name: String) = saveRootCapture(rule, name)
    private fun phone(dark: Boolean = false, night: Boolean = false,
        width: Int = 412, height: Int = 915, fontScale: Float = 1f,
        content: @Composable () -> Unit) {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f, fontScale),
                LocalAnimatorScale provides 1f) {
                BawaWalletTheme(darkTheme = dark, nightTheme = night) {
                    Surface(modifier = Modifier.size(width.dp, height.dp)) { content() }
                }
            }
        }
    }
    @Composable private fun rows() {
        Column(modifier = Modifier.fillMaxSize().padding(Spacing.lg)
            .verticalScroll(rememberScrollState())) {
            HouseRow(
                title = "Address 42",
                titleMaxLines = Int.MAX_VALUE,
                subtitle = "bc1qxy2kgdygjrsqtzq2n0yrf2493p83kkfjhx0wlh...x0wlh",
                subtitleMono = true,
                chevron = true,
            )
            Spacer(Modifier.height(Spacing.md))
            HouseChipRow {
                HouseSelectChip(
                    label = "A Very Long Chain Name For Filtering",
                    selected = true, wrapLabel = true, onClick = {},
                )
                HouseSelectChip(
                    label = "Another Long Marketplace Name",
                    selected = false, wrapLabel = true, onClick = {},
                )
            }
            Spacer(Modifier.height(Spacing.md))
            HouseStatusPill(
                text = "Safety check passed for this token",
                tone = ChipTone.OK, wrapLabel = true,
            )
            Spacer(Modifier.height(Spacing.sm))
            HouseStatusPill(
                text = "Not loaded yet", tone = ChipTone.NEUTRAL,
                wrapLabel = true,
            )
            Spacer(Modifier.height(Spacing.lg))
            HouseFittedToken("VERYLONGMEMECOIN",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface)
            Text("Claimable incentives",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface)
            Text("Before you reveal it",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(Spacing.md))
            Text("A Very Long Collection Name Society Number Forty Two",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = Int.MAX_VALUE)
            Spacer(Modifier.height(Spacing.md))
            Text("VERYLONGMEMECOIN · Wrapped Pool · A Long Chain Name",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = Int.MAX_VALUE)
        }
    }
    @Test fun rowsNordLight() { phone { rows() }; save("wave21-rows-nord-light.png") }
    @Test fun rowsDark320Font13() { phone(dark=true,width=320,height=1000,fontScale=1.3f){rows()}; save("wave21-rows-dark-320-font13.png") }
    @Test fun rowsDark320Font20() { phone(dark=true,width=320,height=1100,fontScale=2f){rows()}; save("wave21-rows-dark-320-font20.png") }
    @Test fun rowsNight360Font13() { phone(dark=true,night=true,width=360,fontScale=1.3f){rows()}; save("wave21-rows-night-360-font13.png") }
    @Test fun rowsNight600Font20() { phone(dark=true,night=true,width=600,height=1000,fontScale=2f){rows()}; save("wave21-rows-night-600-font20.png") }
    @Test fun rowsLandscapeLight() { phone(width=800,height=420){rows()}; save("wave21-rows-landscape-light.png") }
    @Test fun rowsLandscapeNight() { phone(dark=true,night=true,width=800,height=420){rows()}; save("wave21-rows-landscape-night.png") }
    @Test fun rowsDark360Font20() { phone(dark=true,width=360,height=1100,fontScale=2f){rows()}; save("wave21-rows-dark-360-font20.png") }
    @Test fun rowsLight320Font20() { phone(width=320,height=1100,fontScale=2f){rows()}; save("wave21-rows-light-320-font20.png") }
}
