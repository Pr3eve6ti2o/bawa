package com.bawa.wallet.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import com.bawa.wallet.ui.icons.AppIcons
import com.bawa.wallet.ui.screens.EmptyScene
import com.bawa.wallet.ui.screens.EmptyStateArt
import com.bawa.wallet.ui.screens.FromToArrow
import com.bawa.wallet.ui.screens.HouseAckRow
import com.bawa.wallet.ui.screens.HouseIconButton
import com.bawa.wallet.ui.screens.HousePickerField
import com.bawa.wallet.ui.screens.HousePrimaryButton
import com.bawa.wallet.ui.screens.HouseSearchField
import com.bawa.wallet.ui.screens.HouseSecondaryButton
import com.bawa.wallet.ui.screens.HouseSelectChip
import com.bawa.wallet.ui.screens.Mascot
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.OverlayColors
import com.bawa.wallet.ui.theme.QrCardColors
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test

/**
 * Wave36 visual captures (mega 18h): search/scan
 * alignment, picker, ack fit, settle verbs, QR plate
 * cap species, chip fade, art tokens, quiz chip —
 * Nord light, dark 320dp font1.3/2.0, night 360dp,
 * landscape, 600dp font2.0. Fixtures only.
 */
class Wave36CaptureTest {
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
        Column(modifier = Modifier.fillMaxSize().padding(Spacing.lg)
            .verticalScroll(rememberScrollState())) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = if (
                    LocalDensity.current.fontScale > 1.15f
                ) Alignment.Top else Alignment.CenterVertically,
            ) {
                HouseSearchField(
                    value = "Alexander Christopher",
                    onValueChange = {},
                    placeholder = "Search Alexander Christopher Benjamin",
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(Spacing.sm))
                HouseIconButton(
                    icon = AppIcons.QrCode,
                    contentDescription = "Scan",
                    onClick = {},
                )
            }
            Spacer(Modifier.height(Spacing.md))
            HouseSearchField(
                value = "",
                onValueChange = {},
                placeholder = "Search Alexander Christopher Benjamin tokens",
            )
            Spacer(Modifier.height(Spacing.md))
            HousePickerField(
                label = "Alexander Christopher",
                value = "Benjamin Alexander Christopher",
                options = listOf("Alexander", "Benjamin"),
                onSelect = {},
            )
            Spacer(Modifier.height(Spacing.md))
            HouseAckRow(
                text = "Alexander Christopher Benjamin understands this safety check fully",
                checked = true,
                onCheckedChange = {},
            )
            Spacer(Modifier.height(Spacing.md))
            HousePrimaryButton(
                label = "Copy address",
                content = {
                    SettleButtonContent(
                        settled = false,
                        idle = {
                            Text(
                                "Copy Alexander address",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onPrimary,
                                maxLines = Int.MAX_VALUE,
                                textAlign = TextAlign.Center,
                            )
                        },
                        done = {
                            Text(
                                "Copied",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onPrimary,
                                maxLines = Int.MAX_VALUE,
                                textAlign = TextAlign.Center,
                            )
                        },
                    )
                },
                onClick = {},
            )
            Spacer(Modifier.height(Spacing.md))
            HouseSecondaryButton(
                label = "Copy payment link",
                modifier = Modifier.fillMaxWidth(),
                content = {
                    SettleButtonContent(
                        settled = true,
                        idle = {
                            Text(
                                "Copy Alexander payment link",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = Int.MAX_VALUE,
                                textAlign = TextAlign.Center,
                            )
                        },
                        done = {
                            Text(
                                "Copied",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = Int.MAX_VALUE,
                                textAlign = TextAlign.Center,
                            )
                        },
                    )
                },
                onClick = {},
            )
            Spacer(Modifier.height(Spacing.md))
            Surface(
                shape = MaterialTheme.shapes.large,
                color = OverlayColors.OnImage,
                contentColor = QrCardColors.Ink,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(Spacing.md),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(SizeTokens.QrDisplay)
                            .background(Color.Black),
                    )
                    Text(
                        "Alexander Christopher",
                        style = MaterialTheme.typography.bodyMedium,
                        color = QrCardColors.Ink,
                    )
                }
            }
            Spacer(Modifier.height(Spacing.md))
            Box(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                ) {
                    HouseSelectChip(
                        label = "Alexander Christopher",
                        selected = true,
                        wrapLabel = true,
                        onClick = {},
                    )
                    Spacer(Modifier.width(Spacing.sm))
                    HouseSelectChip(
                        label = "Benjamin Alexander",
                        selected = false,
                        wrapLabel = true,
                        onClick = {},
                    )
                }
                Box(
                    modifier = Modifier.align(Alignment.CenterEnd)
                        .width(Spacing.xl)
                        .fillMaxHeight()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.background.copy(alpha = 0f),
                                    MaterialTheme.colorScheme.background,
                                ),
                            ),
                        ),
                )
            }
            Spacer(Modifier.height(Spacing.md))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Mascot()
                Spacer(Modifier.width(Spacing.md))
                EmptyStateArt(EmptyScene.SEARCH)
                Spacer(Modifier.width(Spacing.md))
                FromToArrow()
            }
            Spacer(Modifier.height(Spacing.md))
            Surface(
                onClick = {},
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                Text(
                    "Alexander Christopher",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = Int.MAX_VALUE,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(
                        horizontal = Spacing.lg,
                        vertical = Spacing.md,
                    ),
                )
            }
            Spacer(Modifier.height(Spacing.md))
            Text(
                "Wave36 Alexander",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(Spacing.xxl))
        }
    }
    @Test fun rowsNordLight() { phone { rows() }; saveRootCapture(rule, "wave36-rows-nord-light.png") }
    @Test fun rowsDark320Font13() { phone(dark=true,width=320,height=1000,fontScale=1.3f){rows()}; saveRootCapture(rule, "wave36-rows-dark-320-font13.png") }
    @Test fun rowsDark320Font20() { phone(dark=true,width=320,height=1100,fontScale=2f){rows()}; saveRootCapture(rule, "wave36-rows-dark-320-font20.png") }
    @Test fun rowsNight360Font13() { phone(dark=true,night=true,width=360,fontScale=1.3f){rows()}; saveRootCapture(rule, "wave36-rows-night-360-font13.png") }
    @Test fun rowsNight600Font20() { phone(dark=true,night=true,width=600,height=1000,fontScale=2f){rows()}; saveRootCapture(rule, "wave36-rows-night-600-font20.png") }
    @Test fun rowsLandscapeLight() { phone(width=800,height=420){rows()}; saveRootCapture(rule, "wave36-rows-landscape-light.png") }
    @Test fun rowsLandscapeNight() { phone(dark=true,night=true,width=800,height=420){rows()}; saveRootCapture(rule, "wave36-rows-landscape-night.png") }
    @Test fun rowsDark360Font20() { phone(dark=true,width=360,height=1100,fontScale=2f){rows()}; saveRootCapture(rule, "wave36-rows-dark-360-font20.png") }
    @Test fun rowsLight320Font20() { phone(width=320,height=1100,fontScale=2f){rows()}; saveRootCapture(rule, "wave36-rows-light-320-font20.png") }
}
