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
 * Wave40 visual captures (mega 18h): Receive/LearnLiveUi/Send/Onboarding/NonEvm
 * identity-row top-align species — Nord light,
 * dark 320dp font1.3/2.0, night 360dp, landscape,
 * 600dp font2.0. Fixtures only.
 */
class Wave40CaptureTest {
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
            // Receive asset row + fold + chip species.
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = align) {
                disc("E")
                Spacer(Modifier.width(Spacing.md))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Alexander Christopher Ethereum",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE)
                    Text("ALEXANDER on Alexander Chain whole",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE)
                }
                Icon(AppIcons.ChevronRightOutline, contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(SizeTokens.GlyphSmall))
            }
            Spacer(Modifier.height(Spacing.sm))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = align) {
                Icon(AppIcons.CopyOutline, contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(SizeTokens.GlyphSmall))
                Spacer(Modifier.width(Spacing.sm))
                Text("Copy Alexander Christopher address whole",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = Int.MAX_VALUE,
                    modifier = Modifier.weight(1f))
                HouseTextButton(label = "Share", onClick = {})
            }
            Spacer(Modifier.height(Spacing.sm))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = align) {
                Text("Set Alexander Christopher amount whole",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = Int.MAX_VALUE,
                    modifier = Modifier.weight(1f))
                Icon(AppIcons.ChevronDownOutline, contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(SizeTokens.GlyphSmall))
            }
            Spacer(Modifier.height(Spacing.md))
            // Learn header/Search + skeleton + stamp species.
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = align) {
                Text("Alexander Christopher Learn whole",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = Int.MAX_VALUE,
                    modifier = Modifier.weight(1f))
                Icon(AppIcons.SearchOutline, contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(SizeTokens.GlyphSmall))
                Spacer(Modifier.width(Spacing.xs))
                Text("Search Alexander articles",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = Int.MAX_VALUE)
            }
            Spacer(Modifier.height(Spacing.sm))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = align) {
                disc("L")
                Spacer(Modifier.width(Spacing.md))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Alexander Christopher headline whole",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE)
                    Text("Updated Alexander Christopher 05:34 whole",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE)
                }
                HouseIconButton(icon = AppIcons.RefreshOutline,
                    contentDescription = "Refresh", onClick = {})
            }
            Spacer(Modifier.height(Spacing.md))
            // Send simulation + network + fee species.
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = align) {
                Text("Simulation Alexander",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = Int.MAX_VALUE)
                Spacer(Modifier.width(Spacing.sm))
                Text("Alexander Christopher did not revert whole",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = Int.MAX_VALUE,
                    modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(Spacing.sm))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = align) {
                Text("Network Alexander",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = Int.MAX_VALUE,
                    modifier = Modifier.weight(1f))
                disc("C")
                Spacer(Modifier.width(Spacing.sm))
                Text("Alexander Christopher Chain whole",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = Int.MAX_VALUE)
            }
            Spacer(Modifier.height(Spacing.sm))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = align) {
                Text("Network fee Alexander Christopher 0.00042 whole",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = Int.MAX_VALUE,
                    modifier = Modifier.weight(1f))
                Icon(AppIcons.ChevronDownOutline, contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(SizeTokens.GlyphSmall))
            }
            Spacer(Modifier.height(Spacing.md))
            // Onboarding watch doorway + progress species.
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = align) {
                disc("W")
                Spacer(Modifier.width(Spacing.md))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Watch Alexander Christopher address",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE)
                    Text("View only Alexander cannot send whole",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE)
                }
                Icon(AppIcons.ChevronRightOutline, contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(SizeTokens.GlyphSmall))
            }
            Spacer(Modifier.height(Spacing.sm))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = align) {
                Text("Step Alexander Christopher 2 of 4 whole",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = Int.MAX_VALUE,
                    modifier = Modifier.weight(1f))
                Spacer(Modifier.width(Spacing.sm))
                Text("Alexander backup words whole",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = Int.MAX_VALUE)
            }
            Spacer(Modifier.height(Spacing.md))
            // NonEvm header + price/pill + bonding species.
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = align) {
                HouseIconButton(icon = AppIcons.ChevronLeftOutline,
                    contentDescription = "Back", onClick = {})
                disc("S")
                Spacer(Modifier.width(Spacing.md))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Alexander Christopher Solana whole",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE)
                    Text("ALEXANDER symbol whole",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE)
                }
            }
            Spacer(Modifier.height(Spacing.sm))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = align) {
                Text("123,456.78 Alexander price whole",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = Int.MAX_VALUE,
                    modifier = Modifier.weight(1f))
                Spacer(Modifier.width(Spacing.sm))
                Text("+12.34% Alexander 24h whole",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = Int.MAX_VALUE)
            }
            Spacer(Modifier.height(Spacing.sm))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = align) {
                Text("Bonding Alexander Christopher curve whole",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = Int.MAX_VALUE,
                    modifier = Modifier.weight(1f))
                Spacer(Modifier.width(Spacing.sm))
                Text("87.65% whole Wave40",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = Int.MAX_VALUE)
            }
            Spacer(Modifier.height(Spacing.xxl))
        }
    }
    @Test fun rowsNordLight() { phone { rows() }; saveRootCapture(rule, "wave40-rows-nord-light.png") }
    @Test fun rowsDark320Font13() { phone(dark=true,width=320,height=1000,fontScale=1.3f){rows()}; saveRootCapture(rule, "wave40-rows-dark-320-font13.png") }
    @Test fun rowsDark320Font20() { phone(dark=true,width=320,height=1100,fontScale=2f){rows()}; saveRootCapture(rule, "wave40-rows-dark-320-font20.png") }
    @Test fun rowsNight360Font13() { phone(dark=true,night=true,width=360,fontScale=1.3f){rows()}; saveRootCapture(rule, "wave40-rows-night-360-font13.png") }
    @Test fun rowsNight600Font20() { phone(dark=true,night=true,width=600,height=1000,fontScale=2f){rows()}; saveRootCapture(rule, "wave40-rows-night-600-font20.png") }
    @Test fun rowsLandscapeLight() { phone(width=800,height=420){rows()}; saveRootCapture(rule, "wave40-rows-landscape-light.png") }
    @Test fun rowsLandscapeNight() { phone(dark=true,night=true,width=800,height=420){rows()}; saveRootCapture(rule, "wave40-rows-landscape-night.png") }
    @Test fun rowsDark360Font20() { phone(dark=true,width=360,height=1100,fontScale=2f){rows()}; saveRootCapture(rule, "wave40-rows-dark-360-font20.png") }
    @Test fun rowsLight320Font20() { phone(width=320,height=1100,fontScale=2f){rows()}; saveRootCapture(rule, "wave40-rows-light-320-font20.png") }
}
