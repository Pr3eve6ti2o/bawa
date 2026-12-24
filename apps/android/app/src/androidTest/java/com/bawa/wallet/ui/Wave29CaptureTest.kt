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
import com.bawa.wallet.ui.screens.AddressBlock
import com.bawa.wallet.ui.screens.ScamGateContent
import com.bawa.wallet.ui.screens.WalletKeypad
import com.bawa.wallet.ui.screens.WatchBadge
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test

/**
 * Wave29 visual captures (mega 18h): real segment track +
 * copy toast + watch badge + safety gate + address panel +
 * keypad surface ink — Nord light, dark 320dp font1.3/2.0,
 * night 360dp, landscape, 600dp font2.0. Fixtures only.
 */
class Wave29CaptureTest {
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
            SlidingSegmentedControl(
                items = listOf("Assets Alexander", "Collectibles"),
                selected = "Assets Alexander",
                onSelect = {},
                modifier = Modifier.fillMaxWidth(),
                equalWeight = true,
            ) { label, active ->
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (active) {
                        com.bawa.wallet.ui.theme.SegmentColors.OnActivePill
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.padding(
                        horizontal = Spacing.md, vertical = Spacing.sm),
                )
            }
            Spacer(Modifier.height(Spacing.md))
            Row {
                WatchBadge(strong = true)
                Spacer(Modifier.size(Spacing.md))
                CopyToast(message = "Address copied Alexander Christopher")
            }
            Spacer(Modifier.height(Spacing.md))
            ScamGateContent(surface = "send", onConfirm = {})
            Spacer(Modifier.height(Spacing.md))
            AddressBlock(
                address = "0x1234567890abcdef1234567890abcdef12345678",
            )
            Spacer(Modifier.height(Spacing.md))
            WalletKeypad(onDigit = {}, onDot = {}, onBackspace = {})
            Spacer(Modifier.height(Spacing.xxl))
        }
    }
    @Test fun rowsNordLight() { phone { rows() }; save("wave29-rows-nord-light.png") }
    @Test fun rowsDark320Font13() { phone(dark=true,width=320,height=1000,fontScale=1.3f){rows()}; save("wave29-rows-dark-320-font13.png") }
    @Test fun rowsDark320Font20() { phone(dark=true,width=320,height=1100,fontScale=2f){rows()}; save("wave29-rows-dark-320-font20.png") }
    @Test fun rowsNight360Font13() { phone(dark=true,night=true,width=360,fontScale=1.3f){rows()}; save("wave29-rows-night-360-font13.png") }
    @Test fun rowsNight600Font20() { phone(dark=true,night=true,width=600,height=1000,fontScale=2f){rows()}; save("wave29-rows-night-600-font20.png") }
    @Test fun rowsLandscapeLight() { phone(width=800,height=420){rows()}; save("wave29-rows-landscape-light.png") }
    @Test fun rowsLandscapeNight() { phone(dark=true,night=true,width=800,height=420){rows()}; save("wave29-rows-landscape-night.png") }
    @Test fun rowsDark360Font20() { phone(dark=true,width=360,height=1100,fontScale=2f){rows()}; save("wave29-rows-dark-360-font20.png") }
    @Test fun rowsLight320Font20() { phone(width=320,height=1100,fontScale=2f){rows()}; save("wave29-rows-light-320-font20.png") }
}
