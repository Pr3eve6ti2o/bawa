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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import com.bawa.wallet.ui.icons.AppIcons
import com.bawa.wallet.ui.SweepArc
import com.bawa.wallet.ui.screens.HouseIconButton
import com.bawa.wallet.ui.screens.HouseStatusPill
import com.bawa.wallet.ui.screens.HouseTextButton
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.OverlayColors
import com.bawa.wallet.ui.theme.QrCardColors
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test

/**
 * Wave37 visual captures (mega 18h): browser chrome align,
 * licences chevron, About header, Xpub QR plate cap
 * species, sweep arc tokens —
 * Nord light, dark 320dp font1.3/2.0, night 360dp,
 * landscape, 600dp font2.0. Fixtures only.
 */
class Wave37CaptureTest {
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
    
@Composable private fun rows() {
        val large = LocalDensity.current.fontScale > 1.15f
        Column(modifier = Modifier.fillMaxSize().padding(Spacing.lg)
            .verticalScroll(rememberScrollState())) {
            // Browser host row species (Wave37 top-align).
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = if (large) Alignment.Top
                    else Alignment.CenterVertically,
            ) {
                HouseIconButton(icon = AppIcons.CloseOutline,
                    contentDescription = "Close", onClick = {})
                Spacer(Modifier.width(Spacing.sm))
                androidx.compose.material3.Icon(
                    AppIcons.ShieldCheck, contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(SizeTokens.IconGlyph),
                )
                Spacer(Modifier.width(Spacing.xs))
                Text(
                    "alexander.christopher.benjamin.example",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = Int.MAX_VALUE,
                    modifier = Modifier.weight(1f),
                )
                if (!large) {
                    HouseTextButton(label = "Open outside",
                        edgeAligned = true, edgeAlignEnd = true,
                        onClick = {})
                }
            }
            if (large) {
                Box(modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.CenterEnd) {
                    HouseTextButton(label = "Open outside",
                        edgeAligned = true, edgeAlignEnd = true,
                        onClick = {})
                }
            }
            Spacer(Modifier.height(Spacing.md))
            // Browser note pill species.
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(
                        start = Spacing.md,
                        top = if (large) Spacing.sm else Spacing.xs,
                        bottom = Spacing.xs,
                    ),
                    verticalAlignment = if (large) Alignment.Top
                        else Alignment.CenterVertically,
                ) {
                    Text(
                        "Alexander Christopher Benjamin view only note wraps whole",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = Int.MAX_VALUE,
                        modifier = Modifier.weight(1f),
                    )
                    HouseIconButton(icon = AppIcons.CloseOutline,
                        contentDescription = "Dismiss", onClick = {})
                }
            }
            Spacer(Modifier.height(Spacing.md))
            // Licences stacked row species.
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.sm),
                verticalAlignment = if (large) Alignment.Top
                    else Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Alexander Christopher Benjamin",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE,
                    )
                    if (large) {
                        Spacer(Modifier.height(Spacing.xs))
                        HouseStatusPill(
                            text = "SIL Open Font License 1.1",
                            wrapLabel = true,
                        )
                    }
                }
                if (!large) {
                    Spacer(Modifier.width(Spacing.md))
                    HouseStatusPill(
                        text = "SIL Open Font License 1.1",
                        wrapLabel = true,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                Spacer(Modifier.width(Spacing.xs))
                androidx.compose.material3.Icon(
                    AppIcons.ChevronRightOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(SizeTokens.GlyphSmall),
                )
            }
            Spacer(Modifier.height(Spacing.md))
            // About header + row species.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = if (large) Alignment.Top
                    else Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.width(SizeTokens.TouchTarget + Spacing.sm)) {
                    androidx.compose.material3.Icon(
                        AppIcons.ChevronLeftOutline,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(SizeTokens.IconGlyph),
                    )
                }
                Text(
                    "About Alexander Christopher",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = Int.MAX_VALUE,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(Spacing.md))
            Row(verticalAlignment = Alignment.Top) {
                Box(modifier = Modifier.width(SizeTokens.TouchTarget + Spacing.sm)) {
                    androidx.compose.material3.Icon(
                        AppIcons.WalletOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(SizeTokens.IconGlyph),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Alexander Christopher Benjamin",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE,
                    )
                    Spacer(Modifier.height(Spacing.xs))
                    Text(
                        "com.bawa.wallet Alexander Christopher Benjamin subtitle whole",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE,
                    )
                }
            }
            Spacer(Modifier.height(Spacing.md))
            // Xpub QR plate cap species.
            Text(
                "Address 12 Alexander",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = Int.MAX_VALUE,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(Spacing.sm))
            Box(modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = OverlayColors.OnImage,
                    contentColor = QrCardColors.Ink,
                ) {
                    androidx.compose.foundation.layout.BoxWithConstraints(
                        modifier = Modifier.padding(Spacing.md),
                    ) {
                        val qrSize = minOf(SizeTokens.QrDisplay,
                            maxWidth - Spacing.xl)
                        Box(modifier = Modifier.size(qrSize)
                            .background(Color.Black))
                    }
                }
            }
            Spacer(Modifier.height(Spacing.sm))
            Text(
                "bc1qAlexanderChristopherBenjaminAddressWhole",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = Int.MAX_VALUE,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(Spacing.md))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SweepArc(fraction = 0.72f,
                    color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(Spacing.md))
                SweepArc(fraction = 0.35f,
                    color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(Spacing.md))
                Text(
                    "Wave37 Alexander",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(Modifier.height(Spacing.xxl))
        }
    }
    @Test fun rowsNordLight() { phone { rows() }; saveRootCapture(rule, "wave37-rows-nord-light.png") }
    @Test fun rowsDark320Font13() { phone(dark=true,width=320,height=1000,fontScale=1.3f){rows()}; saveRootCapture(rule, "wave37-rows-dark-320-font13.png") }
    @Test fun rowsDark320Font20() { phone(dark=true,width=320,height=1100,fontScale=2f){rows()}; saveRootCapture(rule, "wave37-rows-dark-320-font20.png") }
    @Test fun rowsNight360Font13() { phone(dark=true,night=true,width=360,fontScale=1.3f){rows()}; saveRootCapture(rule, "wave37-rows-night-360-font13.png") }
    @Test fun rowsNight600Font20() { phone(dark=true,night=true,width=600,height=1000,fontScale=2f){rows()}; saveRootCapture(rule, "wave37-rows-night-600-font20.png") }
    @Test fun rowsLandscapeLight() { phone(width=800,height=420){rows()}; saveRootCapture(rule, "wave37-rows-landscape-light.png") }
    @Test fun rowsLandscapeNight() { phone(dark=true,night=true,width=800,height=420){rows()}; saveRootCapture(rule, "wave37-rows-landscape-night.png") }
    @Test fun rowsDark360Font20() { phone(dark=true,width=360,height=1100,fontScale=2f){rows()}; saveRootCapture(rule, "wave37-rows-dark-360-font20.png") }
    @Test fun rowsLight320Font20() { phone(width=320,height=1100,fontScale=2f){rows()}; saveRootCapture(rule, "wave37-rows-light-320-font20.png") }
}
