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
import com.bawa.wallet.ui.screens.HouseSearchField
import com.bawa.wallet.ui.screens.HouseSectionLabel
import com.bawa.wallet.ui.screens.SwipeToConfirm
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test

/**
 * Wave22 visual captures (mega 18h): real HouseField
 * supporting slot (error + fee/balance description),
 * HouseSearchField long placeholder, SwipeToConfirm
 * long money verb, section heading, provenance and
 * progress lines — Nord light, dark 320dp font1.3/2.0,
 * night 360dp, landscape, 600dp font2.0. Fixtures only.
 */
class Wave22CaptureTest {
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
            HouseField(
                value = "0.25",
                onValueChange = {},
                label = "Amount",
                description = "Network fee balance 1.23456789 SOL available",
            )
            Spacer(Modifier.height(Spacing.md))
            HouseField(
                value = "",
                onValueChange = {},
                label = "Password",
                passwordField = true,
                error = "Wrong password, 3 attempts left before lock",
            )
            Spacer(Modifier.height(Spacing.md))
            HouseSearchField(
                value = "",
                onValueChange = {},
                placeholder = "Search tokens, contacts, collectibles and apps",
            )
            Spacer(Modifier.height(Spacing.md))
            SwipeToConfirm(
                label = "Swipe to send 123456.789 VERYLONGMEMECOIN",
                armed = true,
                onConfirm = {},
            )
            Spacer(Modifier.height(Spacing.md))
            HouseSectionLabel("Held on this device")
            Spacer(Modifier.height(Spacing.sm))
            Text("The Block · 2h ago · theblock.co",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface)
            Text("Security · 4 min read",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(Spacing.sm))
            Text("Step 2 of 4",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface)
            Text("Recovery phrase",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface)
        }
    }
    @Test fun rowsNordLight() { phone { rows() }; save("wave22-rows-nord-light.png") }
    @Test fun rowsDark320Font13() { phone(dark=true,width=320,height=1000,fontScale=1.3f){rows()}; save("wave22-rows-dark-320-font13.png") }
    @Test fun rowsDark320Font20() { phone(dark=true,width=320,height=1100,fontScale=2f){rows()}; save("wave22-rows-dark-320-font20.png") }
    @Test fun rowsNight360Font13() { phone(dark=true,night=true,width=360,fontScale=1.3f){rows()}; save("wave22-rows-night-360-font13.png") }
    @Test fun rowsNight600Font20() { phone(dark=true,night=true,width=600,height=1000,fontScale=2f){rows()}; save("wave22-rows-night-600-font20.png") }
    @Test fun rowsLandscapeLight() { phone(width=800,height=420){rows()}; save("wave22-rows-landscape-light.png") }
    @Test fun rowsLandscapeNight() { phone(dark=true,night=true,width=800,height=420){rows()}; save("wave22-rows-landscape-night.png") }
    @Test fun rowsDark360Font20() { phone(dark=true,width=360,height=1100,fontScale=2f){rows()}; save("wave22-rows-dark-360-font20.png") }
    @Test fun rowsLight320Font20() { phone(width=320,height=1100,fontScale=2f){rows()}; save("wave22-rows-light-320-font20.png") }
}
