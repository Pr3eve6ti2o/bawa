package com.bawa.wallet.ui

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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import com.bawa.wallet.ui.screens.HouseBanner
import com.bawa.wallet.ui.screens.HouseBannerTone
import com.bawa.wallet.ui.screens.HousePrimaryButton
import com.bawa.wallet.ui.screens.HouseSecondaryButton
import com.bawa.wallet.ui.screens.HouseSheetTitle
import com.bawa.wallet.ui.screens.HouseTextButton
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test

/**
 * Wave33 visual captures (mega 18h): real sheet title,
 * primary/secondary long verbs centred whole, strong
 * text pill, banner action, house progress species —
 * Nord light, dark 320dp font1.3/2.0, night 360dp,
 * landscape, 600dp font2.0. Fixtures only.
 */
class Wave33CaptureTest {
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
            HouseSheetTitle(
                title = "Alexander Christopher Benjamin",
            )
            Spacer(Modifier.height(Spacing.md))
            HousePrimaryButton(
                label = "Send Alexander",
                blockerLabel = "Enter amount Alexander Christopher",
                enabled = false,
                testTag = "wave33-primary",
                onClick = {},
            )
            Spacer(Modifier.height(Spacing.md))
            HouseSecondaryButton(
                label = "Review Alexander Christopher",
                modifier = Modifier.fillMaxWidth(),
                testTag = "wave33-secondary",
                onClick = {},
            )
            Spacer(Modifier.height(Spacing.md))
            Row {
                HouseTextButton(
                    label = "Copy Alexander",
                    pill = true,
                    strongLabel = true,
                    testTag = "wave33-text",
                    onClick = {},
                )
                Spacer(Modifier.width(Spacing.md))
                CircularProgressIndicator(
                    modifier = Modifier.size(SizeTokens.IconDisc),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    strokeWidth = SizeTokens.RingStroke,
                )
            }
            Spacer(Modifier.height(Spacing.md))
            LinearProgressIndicator(
                progress = { 0.62f },
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                strokeCap = StrokeCap.Round,
            )
            Spacer(Modifier.height(Spacing.md))
            HouseBanner(
                text = "Alexander Christopher Benjamin " +
                    "check this address carefully",
                tone = HouseBannerTone.CAUTION,
                actionLabel = "Review",
                onAction = {},
            )
            Spacer(Modifier.height(Spacing.md))
            Text(
                "Wave33 Alexander",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(Spacing.xxl))
        }
    }
    @Test fun rowsNordLight() { phone { rows() }; saveRootCapture(rule, "wave33-rows-nord-light.png") }
    @Test fun rowsDark320Font13() { phone(dark=true,width=320,height=1000,fontScale=1.3f){rows()}; saveRootCapture(rule, "wave33-rows-dark-320-font13.png") }
    @Test fun rowsDark320Font20() { phone(dark=true,width=320,height=1100,fontScale=2f){rows()}; saveRootCapture(rule, "wave33-rows-dark-320-font20.png") }
    @Test fun rowsNight360Font13() { phone(dark=true,night=true,width=360,fontScale=1.3f){rows()}; saveRootCapture(rule, "wave33-rows-night-360-font13.png") }
    @Test fun rowsNight600Font20() { phone(dark=true,night=true,width=600,height=1000,fontScale=2f){rows()}; saveRootCapture(rule, "wave33-rows-night-600-font20.png") }
    @Test fun rowsLandscapeLight() { phone(width=800,height=420){rows()}; saveRootCapture(rule, "wave33-rows-landscape-light.png") }
    @Test fun rowsLandscapeNight() { phone(dark=true,night=true,width=800,height=420){rows()}; saveRootCapture(rule, "wave33-rows-landscape-night.png") }
    @Test fun rowsDark360Font20() { phone(dark=true,width=360,height=1100,fontScale=2f){rows()}; saveRootCapture(rule, "wave33-rows-dark-360-font20.png") }
    @Test fun rowsLight320Font20() { phone(width=320,height=1100,fontScale=2f){rows()}; saveRootCapture(rule, "wave33-rows-light-320-font20.png") }
}
