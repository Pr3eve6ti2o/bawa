package com.bawa.wallet.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import com.bawa.wallet.ui.screens.HouseRow
import com.bawa.wallet.ui.screens.HouseSelectorRow
import com.bawa.wallet.ui.screens.StripCell
import com.bawa.wallet.ui.screens.StripRow
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test

/**
 * Wave20 visual captures (mega 18h): real HouseRow
 * uncapped identity title, HouseSelectorRow label,
 * StripRow status label/value, money-hero species —
 * Nord light, dark 320dp font1.3/2.0, night 360dp,
 * landscape, 600dp font2.0. Fixtures only, home untouched.
 */
class Wave20CaptureTest {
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
                title = "A Very Long Token Name For Search Results Number Forty Two",
                titleMaxLines = Int.MAX_VALUE,
                chevron = true,
            )
            HouseRow(
                title = "Avery Long Contact Name For The Address Book",
                titleMaxLines = Int.MAX_VALUE,
                chevron = true,
            )
            Spacer(Modifier.height(Spacing.md))
            HouseSelectorRow(
                title = "Network for receiving this asset",
                value = "VERYLONGMEMECOIN",
                modifier = Modifier.fillMaxWidth(),
                onClick = {},
            )
            Spacer(Modifier.height(Spacing.md))
            StripRow(cells = listOf(
                StripCell("Status", "Waiting for confirmations"),
                StripCell("Fee", "0.001234 ETH"),
            ))
            Spacer(Modifier.height(Spacing.lg))
            Text("You send 1,234,567.89 VERYLONGMEMECOIN",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = Int.MAX_VALUE)
            Spacer(Modifier.height(Spacing.md))
            Text("1,234,567.89 ETH",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = Int.MAX_VALUE)
            Spacer(Modifier.height(Spacing.md))
            Text("A Very Long Non EVM Token Name Society",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = Int.MAX_VALUE)
        }
    }
    @Test fun rowsNordLight() { phone { rows() }; save("wave20-rows-nord-light.png") }
    @Test fun rowsDark320Font13() { phone(dark=true,width=320,height=1000,fontScale=1.3f){rows()}; save("wave20-rows-dark-320-font13.png") }
    @Test fun rowsDark320Font20() { phone(dark=true,width=320,height=1100,fontScale=2f){rows()}; save("wave20-rows-dark-320-font20.png") }
    @Test fun rowsNight360Font13() { phone(dark=true,night=true,width=360,fontScale=1.3f){rows()}; save("wave20-rows-night-360-font13.png") }
    @Test fun rowsNight600Font20() { phone(dark=true,night=true,width=600,height=1000,fontScale=2f){rows()}; save("wave20-rows-night-600-font20.png") }
    @Test fun rowsLandscapeLight() { phone(width=800,height=420){rows()}; save("wave20-rows-landscape-light.png") }
    @Test fun rowsLandscapeNight() { phone(dark=true,night=true,width=800,height=420){rows()}; save("wave20-rows-landscape-night.png") }
    @Test fun rowsDark360Font20() { phone(dark=true,width=360,height=1100,fontScale=2f){rows()}; save("wave20-rows-dark-360-font20.png") }
    @Test fun rowsLight320Font20() { phone(width=320,height=1100,fontScale=2f){rows()}; save("wave20-rows-light-320-font20.png") }
}
