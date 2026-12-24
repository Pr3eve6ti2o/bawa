package com.bawa.wallet.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.bawa.wallet.ui.icons.AppIcons
import com.bawa.wallet.ui.screens.HouseIconButton
import com.bawa.wallet.ui.screens.HouseSecondaryButton
import com.bawa.wallet.ui.screens.HouseTextButton
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test

/**
 * Wave44 visual captures (mega 18h): AllowlistGate/AddressBlock/PoisoningTakeover/BatchSend/
 * ReplacementReview uncapped safety/identity/money species — Nord light,
 * dark 320dp font1.3/2.0, night 360dp, landscape,
 * 600dp font2.0. Fixtures only.
 */
class Wave44CaptureTest {
    @get:Rule val rule = createComposeRule()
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

    @Composable private fun disc(letter: String) {
        Box(
            modifier = Modifier.size(SizeTokens.IconDisc)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) {
            Text(letter, style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimary)
        }
    }

    @Composable private fun rows() {
        val large = LocalDensity.current.fontScale > 1.15f
        val align = if (large) Alignment.Top else Alignment.CenterVertically
        Column(modifier = Modifier.fillMaxSize().padding(Spacing.lg)
            .verticalScroll(rememberScrollState())) {
            // Allowlist/poisoning safety species.
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = align) {
                HouseSecondaryButton(label = "First payment Alexander", onClick = {})
                Spacer(Modifier.width(Spacing.sm))
                HouseSecondaryButton(label = "Similar", onClick = {})
                Spacer(Modifier.width(Spacing.sm))
                HouseSecondaryButton(label = "Compare Alexander", onClick = {})
            }
            Spacer(Modifier.height(Spacing.sm))
            Text("Alexander Christopher allowlist verdict safety whole Wave44",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = Int.MAX_VALUE)
            Spacer(Modifier.height(Spacing.md))
            // Address identity species.
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = align) {
                Column(modifier = Modifier.weight(1f)) {
                    disc("R")
                    Text("0x1234 Alexander address whole",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE)
                }
                Spacer(Modifier.width(Spacing.sm))
                Column(modifier = Modifier.weight(1f)) {
                    disc("S")
                    Text("Sheet address whole",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE)
                }
                Spacer(Modifier.width(Spacing.sm))
                Column(modifier = Modifier.weight(1f)) {
                    disc("A")
                    Text("Poisoning whole",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE)
                }
            }
            Spacer(Modifier.height(Spacing.md))
            // Batch fee money species.
            Text("Fee up to 1,234.56789 Alexander whole",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = Int.MAX_VALUE)
            Spacer(Modifier.height(Spacing.sm))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = align) {
                HouseSecondaryButton(label = "Cancel fee Alexander", onClick = {})
                Spacer(Modifier.width(Spacing.sm))
                HouseSecondaryButton(label = "Speed up", onClick = {})
            }
            Spacer(Modifier.height(Spacing.sm))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = align) {
                Column(modifier = Modifier.weight(1f)) {
                    disc("N")
                    Text("Alexander Christopher winner hash whole",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE)
                    Text("0xabcd Alexander whole",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE)
                }
                Spacer(Modifier.width(Spacing.md))
                Column(modifier = Modifier.weight(1f)) {
                    disc("M")
                    Text("Short whole",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE)
                    Text("Short path whole",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE)
                }
            }
            Spacer(Modifier.height(Spacing.sm))
            Text("Batch finished / separate detail whole",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = Int.MAX_VALUE)
            Spacer(Modifier.height(Spacing.md))
            // Replacement safety species.
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = align) {
                disc("U")
                Spacer(Modifier.width(Spacing.md))
                Text("Alexander Christopher replacement body safety whole",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = Int.MAX_VALUE,
                    modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(Spacing.sm))
            Text("Entered name Alexander disclosure whole Wave44",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = Int.MAX_VALUE)
            Spacer(Modifier.height(Spacing.md))
            // Replacement error species (top at large).
            Row(modifier = Modifier.fillMaxWidth(),
                verticalAlignment = align) {
                Box(modifier = Modifier.padding(top = Spacing.sm)
                    .size(Spacing.sm).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary))
                Text("Alexander Christopher replacement error whole",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = Int.MAX_VALUE,
                    modifier = Modifier.weight(1f)
                        .padding(start = Spacing.md))
            }
            Spacer(Modifier.height(Spacing.xxl))
        }
    }
    @Test fun rowsNordLight() { phone { rows() }; saveRootCapture(rule, "wave44-rows-nord-light.png") }
    @Test fun rowsDark320Font13() { phone(dark=true,width=320,height=1000,fontScale=1.3f){rows()}; saveRootCapture(rule, "wave44-rows-dark-320-font13.png") }
    @Test fun rowsDark320Font20() { phone(dark=true,width=320,height=1100,fontScale=2f){rows()}; saveRootCapture(rule, "wave44-rows-dark-320-font20.png") }
    @Test fun rowsNight360Font13() { phone(dark=true,night=true,width=360,fontScale=1.3f){rows()}; saveRootCapture(rule, "wave44-rows-night-360-font13.png") }
    @Test fun rowsNight600Font20() { phone(dark=true,night=true,width=600,height=1000,fontScale=2f){rows()}; saveRootCapture(rule, "wave44-rows-night-600-font20.png") }
    @Test fun rowsLandscapeLight() { phone(width=800,height=420){rows()}; saveRootCapture(rule, "wave44-rows-landscape-light.png") }
    @Test fun rowsLandscapeNight() { phone(dark=true,night=true,width=800,height=420){rows()}; saveRootCapture(rule, "wave44-rows-landscape-night.png") }
    @Test fun rowsDark360Font20() { phone(dark=true,width=360,height=1100,fontScale=2f){rows()}; saveRootCapture(rule, "wave44-rows-dark-360-font20.png") }
    @Test fun rowsLight320Font20() { phone(width=320,height=1100,fontScale=2f){rows()}; saveRootCapture(rule, "wave44-rows-light-320-font20.png") }
}
