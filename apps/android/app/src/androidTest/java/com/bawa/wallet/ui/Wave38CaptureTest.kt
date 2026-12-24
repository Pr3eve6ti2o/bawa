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
import com.bawa.wallet.ui.screens.HouseStatusPill
import com.bawa.wallet.ui.screens.HouseTextButton
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test

/**
 * Wave38 visual captures (mega 18h): Accounts/AddToken/
 * Positions/Discover/Contacts identity-row top-align
 * species — Nord light, dark 320dp font1.3/2.0,
 * night 360dp, landscape, 600dp font2.0. Fixtures only.
 */
class Wave38CaptureTest {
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
            // Accounts account-row species (Wave38 top-align).
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = align) {
                disc("A")
                Spacer(Modifier.width(Spacing.md))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Alexander Christopher Benjamin Account",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE)
                    Text("123,456.78 USD last known whole",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE)
                }
                Spacer(Modifier.width(Spacing.sm))
                Icon(AppIcons.CheckOutline, contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(SizeTokens.GlyphSmall))
                HouseIconButton(icon = AppIcons.MoreVertOutline,
                    contentDescription = "More", onClick = {})
            }
            Spacer(Modifier.height(Spacing.md))
            // AddToken preview + added-row species.
            Row(verticalAlignment = align) {
                disc("T")
                Column(modifier = Modifier.weight(1f).padding(start = Spacing.md)) {
                    Text("Alexander Christopher Benjamin Token",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE)
                    Text("ALEXANDER on Alexander Chain whole",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE)
                }
            }
            Spacer(Modifier.height(Spacing.sm))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = align) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Alexander Christopher Added",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE)
                    Text("ALEX mint Alexander whole",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE)
                }
                HouseTextButton(label = "Remove", destructive = true, onClick = {})
            }
            Spacer(Modifier.height(Spacing.md))
            // Positions protocol + health + collateral species.
            Row(verticalAlignment = align) {
                disc("P")
                Spacer(Modifier.width(Spacing.md))
                Text("Alexander Christopher Protocol",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = Int.MAX_VALUE,
                    modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(Spacing.sm))
            Row(verticalAlignment = align) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Health factor Alexander whole",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE)
                    Text("Alexander verdict words whole",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE)
                }
                Spacer(Modifier.width(Spacing.md))
                SweepArc(fraction = 0.72f,
                    color = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.height(Spacing.sm))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = align) {
                Text("ALEXANDERCHRISTOPHER",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = Int.MAX_VALUE,
                    modifier = Modifier.weight(1f).padding(end = Spacing.sm))
                HouseStatusPill(text = "Collateral", wrapLabel = true)
            }
            Spacer(Modifier.height(Spacing.sm))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = align) {
                disc("C")
                Spacer(Modifier.width(Spacing.md))
                Text("Alexander Christopher Chain",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = Int.MAX_VALUE,
                    modifier = Modifier.weight(1f))
                Spacer(Modifier.width(Spacing.sm))
                HouseSecondaryButton(label = "Stake", onClick = {})
            }
            Spacer(Modifier.height(Spacing.md))
            // Discover dApp-row species.
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = align) {
                disc("D")
                Spacer(Modifier.width(Spacing.md))
                Column(modifier = Modifier.weight(1f).padding(end = Spacing.sm)) {
                    Text("Alexander Christopher Benjamin App",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE)
                    Text("alexander.christopher.benjamin.example",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE)
                    Text("Link review expired check address carefully",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = Int.MAX_VALUE)
                }
                Icon(AppIcons.ChevronRightOutline, contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(SizeTokens.GlyphSmall))
            }
            Spacer(Modifier.height(Spacing.md))
            // Contacts identity-panel species.
            Row(verticalAlignment = align) {
                disc("K")
                Spacer(Modifier.width(Spacing.md))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Alexander Christopher Benjamin",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE)
                }
            }
            Spacer(Modifier.height(Spacing.sm))
            Text("Alexander note disclosure whole Wave38",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = Int.MAX_VALUE)
            Spacer(Modifier.height(Spacing.xxl))
        }
    }
    @Test fun rowsNordLight() { phone { rows() }; saveRootCapture(rule, "wave38-rows-nord-light.png") }
    @Test fun rowsDark320Font13() { phone(dark=true,width=320,height=1000,fontScale=1.3f){rows()}; saveRootCapture(rule, "wave38-rows-dark-320-font13.png") }
    @Test fun rowsDark320Font20() { phone(dark=true,width=320,height=1100,fontScale=2f){rows()}; saveRootCapture(rule, "wave38-rows-dark-320-font20.png") }
    @Test fun rowsNight360Font13() { phone(dark=true,night=true,width=360,fontScale=1.3f){rows()}; saveRootCapture(rule, "wave38-rows-night-360-font13.png") }
    @Test fun rowsNight600Font20() { phone(dark=true,night=true,width=600,height=1000,fontScale=2f){rows()}; saveRootCapture(rule, "wave38-rows-night-600-font20.png") }
    @Test fun rowsLandscapeLight() { phone(width=800,height=420){rows()}; saveRootCapture(rule, "wave38-rows-landscape-light.png") }
    @Test fun rowsLandscapeNight() { phone(dark=true,night=true,width=800,height=420){rows()}; saveRootCapture(rule, "wave38-rows-landscape-night.png") }
    @Test fun rowsDark360Font20() { phone(dark=true,width=360,height=1100,fontScale=2f){rows()}; saveRootCapture(rule, "wave38-rows-dark-360-font20.png") }
    @Test fun rowsLight320Font20() { phone(width=320,height=1100,fontScale=2f){rows()}; saveRootCapture(rule, "wave38-rows-light-320-font20.png") }
}
