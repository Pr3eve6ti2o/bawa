package com.bawa.wallet.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.bawa.wallet.ui.screens.HouseInfoRow
import com.bawa.wallet.ui.screens.HouseMenuItem
import com.bawa.wallet.ui.screens.HousePrimaryButton
import com.bawa.wallet.ui.screens.HouseSecondaryButton
import com.bawa.wallet.ui.screens.HouseSnackbarHost
import com.bawa.wallet.ui.screens.HouseTextButton
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test

/**
 * Wave26 visual captures (mega 18h): real
 * HouseInfoRow reflow (long identity/money/digest
 * fitted whole) + CopyToast + strong snackbar +
 * menu strong colours + button/settle/headline ink
 * — Nord light, dark 320dp font1.3/2.0, night 360dp,
 * landscape, 600dp font2.0. Fixtures only.
 */
class Wave26CaptureTest {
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
        val snackbar = remember { SnackbarHostState() }
        LaunchedEffect(Unit) {
            snackbar.showSnackbar(
                message = "VERYLONGMEMECOIN hidden",
                actionLabel = "Undo",
                duration = SnackbarDuration.Indefinite,
            )
        }
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize().padding(Spacing.lg)
                .verticalScroll(rememberScrollState())) {
                HouseInfoRow(
                    "Token",
                    "Alexander Christopher VERYLONGMEMECOIN",
                    reflow = true,
                )
                HouseInfoRow(
                    "Network fee (max)",
                    "0.000123456789 ETH",
                    valueMono = true,
                    valueStrong = true,
                    reflow = true,
                )
                HouseInfoRow(
                    "Signing digest",
                    "0x1234567890abcdef1234567890abcdef12345678",
                    valueMono = true,
                    reflow = true,
                )
                HouseInfoRow(
                    "Validator",
                    "cosmosvaloper1verylongvalidatoridentity",
                    reflow = true,
                )
                Spacer(Modifier.height(Spacing.md))
                CopyToast(message = "Address copied")
                Spacer(Modifier.height(Spacing.md))
                // Wave26 capture-found: expanded menu popup
                // hijacked root capture (menu-only PNGs);
                // menu items render inline instead.
                Column {
                    HouseSecondaryButton(
                        label = "Network: Arbitrum One",
                        onClick = {},
                    )
                    Column {
                        HouseMenuItem(
                            text = {
                                Text(
                                    "VERYLONGMEMECOIN · Arbitrum One (1,234.56)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            },
                            onClick = {},
                            strongColors = true,
                        )
                        HouseMenuItem(
                            text = {
                                Text(
                                    "Hide this item",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            },
                            onClick = {},
                            strongColors = true,
                        )
                    }
                }
                Spacer(Modifier.height(Spacing.xxl))
                Spacer(Modifier.height(Spacing.xxl))
                Text(
                    "How recovery phrases protect Alexander Christopher",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    "You send 1,234.5678 VERYLONGMEMECOIN",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(Spacing.sm))
                HousePrimaryButton(
                    label = "Copy address",
                    content = {
                        Text(
                            "Copy address",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    },
                    onClick = {},
                )
                HouseSecondaryButton(label = "Share", onClick = {})
                HouseTextButton(label = "Cancel", onClick = {})
                Spacer(Modifier.height(Spacing.xxl))
            }
            HouseSnackbarHost(
                hostState = snackbar,
                strongMessage = true,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
    @Test fun rowsNordLight() { phone { rows() }; save("wave26-rows-nord-light.png") }
    @Test fun rowsDark320Font13() { phone(dark=true,width=320,height=1000,fontScale=1.3f){rows()}; save("wave26-rows-dark-320-font13.png") }
    @Test fun rowsDark320Font20() { phone(dark=true,width=320,height=1100,fontScale=2f){rows()}; save("wave26-rows-dark-320-font20.png") }
    @Test fun rowsNight360Font13() { phone(dark=true,night=true,width=360,fontScale=1.3f){rows()}; save("wave26-rows-night-360-font13.png") }
    @Test fun rowsNight600Font20() { phone(dark=true,night=true,width=600,height=1000,fontScale=2f){rows()}; save("wave26-rows-night-600-font20.png") }
    @Test fun rowsLandscapeLight() { phone(width=800,height=420){rows()}; save("wave26-rows-landscape-light.png") }
    @Test fun rowsLandscapeNight() { phone(dark=true,night=true,width=800,height=420){rows()}; save("wave26-rows-landscape-night.png") }
    @Test fun rowsDark360Font20() { phone(dark=true,width=360,height=1100,fontScale=2f){rows()}; save("wave26-rows-dark-360-font20.png") }
    @Test fun rowsLight320Font20() { phone(width=320,height=1100,fontScale=2f){rows()}; save("wave26-rows-light-320-font20.png") }
}
