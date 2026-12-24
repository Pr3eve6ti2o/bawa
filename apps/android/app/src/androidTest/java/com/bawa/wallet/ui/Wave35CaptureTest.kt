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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import com.bawa.wallet.ui.icons.AppIcons
import com.bawa.wallet.ui.screens.AmountEntryArea
import com.bawa.wallet.ui.screens.ChipTone
import com.bawa.wallet.ui.screens.HouseBigTitleHeader
import com.bawa.wallet.ui.screens.HouseDetailsExpander
import com.bawa.wallet.ui.screens.HouseIconButton
import com.bawa.wallet.ui.screens.HouseMenuItem
import com.bawa.wallet.ui.screens.HouseQuickAction
import com.bawa.wallet.ui.screens.HouseSelectorRow
import com.bawa.wallet.ui.screens.HouseSheetTitle
import com.bawa.wallet.ui.screens.HouseSnackbarHost
import com.bawa.wallet.ui.screens.HouseStatusChip
import com.bawa.wallet.ui.screens.HouseStatusPill
import com.bawa.wallet.ui.screens.HouseTopBar
import com.bawa.wallet.ui.screens.HouseSelectChip
import com.bawa.wallet.ui.screens.NavTabIcon
import com.bawa.wallet.ui.screens.SkeletonLines
import com.bawa.wallet.ui.screens.SkeletonStatsGrid
import com.bawa.wallet.ui.screens.StripCell
import com.bawa.wallet.ui.screens.StripRow
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test

/**
 * Wave35 visual captures (mega 18h): header/sheet/
 * expander/selector alignment, chip/pill/denom fit,
 * skeleton + bonding-bar species, strip/menu/snackbar/
 * quick-action — Nord light, dark 320dp font1.3/2.0,
 * night 360dp, landscape, 600dp font2.0. Fixtures only.
 */
class Wave35CaptureTest {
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
        val snack = remember { SnackbarHostState() }
        LaunchedEffect(Unit) {
            snack.showSnackbar(
                message = "Alexander Christopher Benjamin saved",
                actionLabel = "Undo Alexander",
                withDismissAction = true,
                duration = SnackbarDuration.Indefinite,
            )
        }
        Column(modifier = Modifier.fillMaxSize().padding(Spacing.lg)
            .verticalScroll(rememberScrollState())) {
            HouseTopBar(
                title = "Alexander Christopher Benjamin",
                onBack = {},
                actions = {
                    HouseIconButton(
                        icon = AppIcons.RefreshOutline,
                        contentDescription = "Refresh",
                        onClick = {},
                    )
                },
            )
            Spacer(Modifier.height(Spacing.md))
            HouseBigTitleHeader(
                title = "Alexander Christopher",
                trailing = {
                    Text(
                        "Account Alexander",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                },
            )
            Spacer(Modifier.height(Spacing.md))
            HouseSheetTitle(
                title = "Alexander Christopher Benjamin",
                trailing = {
                    HouseIconButton(
                        icon = AppIcons.CloseOutline,
                        contentDescription = "Close",
                        onClick = {},
                    )
                },
            )
            Spacer(Modifier.height(Spacing.md))
            HouseSelectorRow(
                title = "Alexander Christopher",
                value = "Benjamin Alexander Christopher",
                subtitle = "Alexander network",
                onClick = {},
            )
            Spacer(Modifier.height(Spacing.md))
            HouseDetailsExpander(
                title = "Alexander Christopher Benjamin details",
            ) {
                Text(
                    "Alexander",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(Modifier.height(Spacing.md))
            HouseStatusChip(
                label = "Alexander Christopher Benjamin",
                icon = AppIcons.CheckOutline,
                alert = false,
                onClick = {},
            )
            Spacer(Modifier.height(Spacing.md))
            HouseStatusChip(
                label = "Alexander Christopher Benjamin",
                icon = AppIcons.AlertOutline,
                alert = true,
                onClick = {},
            )
            Spacer(Modifier.height(Spacing.md))
            HouseSelectChip(
                label = "Alexander Christopher Benjamin",
                selected = true,
                wrapLabel = true,
                onClick = {},
            )
            Spacer(Modifier.height(Spacing.md))
            HouseStatusPill(
                text = "Alexander Christopher Benjamin",
                tone = ChipTone.OK,
                wrapLabel = true,
                onClick = {},
            )
            Spacer(Modifier.height(Spacing.md))
            AmountEntryArea(
                state = AmountEntryState(),
                symbol = "ALEXANDERCHRISTOPHER",
                fiatCurrencyCode = "USD",
                displayText = "0.25",
                secondaryText = null,
                fiatAvailable = true,
                locked = false,
                onDigit = {}, onDot = {}, onBackspace = {},
                onToggle = {}, onMax = {},
            )
            Spacer(Modifier.height(Spacing.md))
            LinearProgressIndicator(
                progress = { 0.62f },
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                strokeCap = StrokeCap.Round,
            )
            Spacer(Modifier.height(Spacing.md))
            SkeletonStatsGrid()
            Spacer(Modifier.height(Spacing.md))
            SkeletonLines(count = 3)
            Spacer(Modifier.height(Spacing.md))
            StripRow(
                cells = listOf(
                    StripCell(
                        label = "Alexander Christopher",
                        value = "Benjamin Alexander",
                        icon = AppIcons.CheckOutline,
                        iconSuccess = true,
                        onClick = {},
                    ),
                ),
            )
            Spacer(Modifier.height(Spacing.md))
            HouseMenuItem(
                text = {
                    Text(
                        "Alexander Christopher Benjamin",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                },
                onClick = {},
                strongColors = true,
            )
            Spacer(Modifier.height(Spacing.md))
            Row(modifier = Modifier.fillMaxWidth()) {
                HouseQuickAction(
                    icon = AppIcons.SendOutline,
                    label = "Alexander",
                    onClick = {},
                    enabled = true,
                    modifier = Modifier.weight(1f),
                )
                NavTabIcon(AppIcons.WalletOutline, "Home")
            }
            Spacer(Modifier.height(Spacing.md))
            HouseSnackbarHost(hostState = snack, strongMessage = true)
            Spacer(Modifier.height(Spacing.md))
            Text(
                "Wave35 Alexander",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(Spacing.xxl))
        }
    }
    @Test fun rowsNordLight() { phone { rows() }; saveRootCapture(rule, "wave35-rows-nord-light.png") }
    @Test fun rowsDark320Font13() { phone(dark=true,width=320,height=1000,fontScale=1.3f){rows()}; saveRootCapture(rule, "wave35-rows-dark-320-font13.png") }
    @Test fun rowsDark320Font20() { phone(dark=true,width=320,height=1100,fontScale=2f){rows()}; saveRootCapture(rule, "wave35-rows-dark-320-font20.png") }
    @Test fun rowsNight360Font13() { phone(dark=true,night=true,width=360,fontScale=1.3f){rows()}; saveRootCapture(rule, "wave35-rows-night-360-font13.png") }
    @Test fun rowsNight600Font20() { phone(dark=true,night=true,width=600,height=1000,fontScale=2f){rows()}; saveRootCapture(rule, "wave35-rows-night-600-font20.png") }
    @Test fun rowsLandscapeLight() { phone(width=800,height=420){rows()}; saveRootCapture(rule, "wave35-rows-landscape-light.png") }
    @Test fun rowsLandscapeNight() { phone(dark=true,night=true,width=800,height=420){rows()}; saveRootCapture(rule, "wave35-rows-landscape-night.png") }
    @Test fun rowsDark360Font20() { phone(dark=true,width=360,height=1100,fontScale=2f){rows()}; saveRootCapture(rule, "wave35-rows-dark-360-font20.png") }
    @Test fun rowsLight320Font20() { phone(width=320,height=1100,fontScale=2f){rows()}; saveRootCapture(rule, "wave35-rows-light-320-font20.png") }
}
