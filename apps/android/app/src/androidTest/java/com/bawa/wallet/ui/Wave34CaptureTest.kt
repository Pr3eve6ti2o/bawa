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
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import com.bawa.wallet.ui.icons.AppIcons
import com.bawa.wallet.ui.screens.HouseAckRow
import com.bawa.wallet.ui.screens.HouseCompactSegment
import com.bawa.wallet.ui.screens.HouseFilterButton
import com.bawa.wallet.ui.screens.HouseInfoRow
import com.bawa.wallet.ui.screens.HouseMenuItem
import com.bawa.wallet.ui.screens.HouseSearchField
import com.bawa.wallet.ui.screens.HouseSelectChip
import com.bawa.wallet.ui.screens.HouseSnackbarHost
import com.bawa.wallet.ui.screens.HouseStatusChip
import com.bawa.wallet.ui.screens.HouseTextButton
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test

/**
 * Wave34 visual captures (mega 18h): safety ack top
 * alignment, field/search identity+disabled, pill
 * verb centred, menu item, snackbar action, chips/
 * segment/filter, info-row money whole, divider —
 * Nord light, dark 320dp font1.3/2.0, night 360dp,
 * landscape, 600dp font2.0. Fixtures only.
 */
class Wave34CaptureTest {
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
            HouseAckRow(
                text = "Alexander Christopher Benjamin " +
                    "anyone with these words can take " +
                    "the wallet funds",
                checked = true,
                onCheckedChange = {},
                testTag = "wave34-ack",
            )
            Spacer(Modifier.height(Spacing.md))
            HouseField(
                value = "Alexander",
                onValueChange = {},
                label = "Account name Alexander",
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(Spacing.md))
            HouseSearchField(
                value = "Alexander",
                onValueChange = {},
                placeholder = "Search Alexander",
                enabled = false,
            )
            Spacer(Modifier.height(Spacing.md))
            HouseTextButton(
                label = "Copy Alexander Christopher",
                pill = true,
                strongLabel = true,
                testTag = "wave34-pill",
                onClick = {},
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
            HouseStatusChip(
                label = "Alexander Christopher",
                icon = AppIcons.AlertOutline,
                alert = true,
                onClick = {},
            )
            Spacer(Modifier.height(Spacing.md))
            HouseSelectChip(
                label = "Alexander Christopher",
                selected = true,
                wrapLabel = true,
                onClick = {},
            )
            Spacer(Modifier.height(Spacing.md))
            HouseFilterButton(activeCount = 99, onClick = {})
            Spacer(Modifier.height(Spacing.md))
            HouseCompactSegment(
                items = listOf("Alexander", "Christopher"),
                selected = "Alexander",
                onSelect = {},
                equalWeight = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(Spacing.md))
            HouseInfoRow(
                label = "Alexander Christopher total",
                value = "1,234,567.89 ETH",
                valueStrong = true,
                reflow = true,
            )
            Spacer(Modifier.height(Spacing.md))
            HorizontalDivider(
                thickness = Spacing.hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            Spacer(Modifier.height(Spacing.md))
            HouseSnackbarHost(hostState = snack, strongMessage = true)
            Spacer(Modifier.height(Spacing.md))
            Text(
                "Wave34 Alexander",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(Spacing.xxl))
        }
    }
    @Test fun rowsNordLight() { phone { rows() }; saveRootCapture(rule, "wave34-rows-nord-light.png") }
    @Test fun rowsDark320Font13() { phone(dark=true,width=320,height=1000,fontScale=1.3f){rows()}; saveRootCapture(rule, "wave34-rows-dark-320-font13.png") }
    @Test fun rowsDark320Font20() { phone(dark=true,width=320,height=1100,fontScale=2f){rows()}; saveRootCapture(rule, "wave34-rows-dark-320-font20.png") }
    @Test fun rowsNight360Font13() { phone(dark=true,night=true,width=360,fontScale=1.3f){rows()}; saveRootCapture(rule, "wave34-rows-night-360-font13.png") }
    @Test fun rowsNight600Font20() { phone(dark=true,night=true,width=600,height=1000,fontScale=2f){rows()}; saveRootCapture(rule, "wave34-rows-night-600-font20.png") }
    @Test fun rowsLandscapeLight() { phone(width=800,height=420){rows()}; saveRootCapture(rule, "wave34-rows-landscape-light.png") }
    @Test fun rowsLandscapeNight() { phone(dark=true,night=true,width=800,height=420){rows()}; saveRootCapture(rule, "wave34-rows-landscape-night.png") }
    @Test fun rowsDark360Font20() { phone(dark=true,width=360,height=1100,fontScale=2f){rows()}; saveRootCapture(rule, "wave34-rows-dark-360-font20.png") }
    @Test fun rowsLight320Font20() { phone(width=320,height=1100,fontScale=2f){rows()}; saveRootCapture(rule, "wave34-rows-light-320-font20.png") }
}
