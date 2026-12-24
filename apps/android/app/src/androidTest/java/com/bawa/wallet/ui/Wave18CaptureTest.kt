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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.bawa.wallet.ui.screens.HouseFilterButton
import com.bawa.wallet.ui.screens.WatchBadge
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test

/**
 * Wave18 visual captures (mega 18h): filter count +
 * WatchBadge strong/default (real components), Accounts
 * name/address wrap species, licence/note uncapped
 * species, DApp address/status/calldata full-ink species
 * — Nord light, dark 320dp font1.3/2.0, night 360dp,
 * landscape, 600dp font2.0. Fixtures only, home untouched.
 */
class Wave18CaptureTest {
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
            Row {
                HouseFilterButton(activeCount = 9) {}
                Spacer(Modifier.width(Spacing.md))
                HouseFilterButton(activeCount = 99) {}
            }
            Spacer(Modifier.height(Spacing.lg))
            Row {
                WatchBadge(strong = true)
                Spacer(Modifier.width(Spacing.md))
                WatchBadge()
            }
            Spacer(Modifier.height(Spacing.lg))
            Text("Bawa wallet Main Account Number One",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface, maxLines = Int.MAX_VALUE)
            Text("0xF278cF59…f25C1cdb",
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurface, maxLines = 2)
            Spacer(Modifier.height(Spacing.lg))
            Text("Apache License Version 2.0 January 2004",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = Int.MAX_VALUE)
            Text("12 dust transfers · Ethereum · 0x1234…5678 counterparty",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = Int.MAX_VALUE)
            Spacer(Modifier.height(Spacing.lg))
            Text("Checking this transaction on-chain…",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface)
            Text("0xa9059cbb0000000000000000000000001234567890abcdef",
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = Int.MAX_VALUE)
        }
    }
    @Test fun rowsNordLight() { phone { rows() }; save("wave18-rows-nord-light.png") }
    @Test fun rowsDark320Font13() { phone(dark=true,width=320,height=1000,fontScale=1.3f){rows()}; save("wave18-rows-dark-320-font13.png") }
    @Test fun rowsDark320Font20() { phone(dark=true,width=320,height=1100,fontScale=2f){rows()}; save("wave18-rows-dark-320-font20.png") }
    @Test fun rowsNight360Font13() { phone(dark=true,night=true,width=360,fontScale=1.3f){rows()}; save("wave18-rows-night-360-font13.png") }
    @Test fun rowsNight600Font20() { phone(dark=true,night=true,width=600,height=1000,fontScale=2f){rows()}; save("wave18-rows-night-600-font20.png") }
    @Test fun rowsLandscapeLight() { phone(width=800,height=420){rows()}; save("wave18-rows-landscape-light.png") }
    @Test fun rowsLandscapeNight() { phone(dark=true,night=true,width=800,height=420){rows()}; save("wave18-rows-landscape-night.png") }
    @Test fun rowsDark360Font20() { phone(dark=true,width=360,height=1100,fontScale=2f){rows()}; save("wave18-rows-dark-360-font20.png") }
    @Test fun rowsLight320Font20() { phone(width=320,height=1100,fontScale=2f){rows()}; save("wave18-rows-light-320-font20.png") }
}
