package com.bawa.wallet.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import com.bawa.wallet.ui.icons.AppIcons
import com.bawa.wallet.ui.screens.EmptyScene
import com.bawa.wallet.ui.screens.EmptyStateArt
import com.bawa.wallet.ui.screens.GradientBackedMascot
import com.bawa.wallet.ui.screens.HouseMenuDisc
import com.bawa.wallet.ui.screens.HouseRow
import com.bawa.wallet.ui.screens.HouseSelectChip
import com.bawa.wallet.ui.screens.HouseSelectorRow
import com.bawa.wallet.ui.screens.RefreshableList
import com.bawa.wallet.ui.screens.TokenAvatar
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test

/**
 * Wave30 visual captures (mega 18h): real refreshing
 * pull disc + mono row + select chips + selector +
 * avatar/empty/mascot/menu discs — Nord light, dark
 * 320dp font1.3/2.0, night 360dp, landscape, 600dp
 * font2.0. Fixtures only.
 */
class Wave30CaptureTest {
    @get:Rule val rule = createComposeRule()
    private fun save(name: String) {
        // Let the refreshing spinner arc advance past its
        // first frame so the disc reads as refreshing.
        rule.mainClock.advanceTimeBy(600)
        saveRootCapture(rule, name)
    }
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
    @OptIn(ExperimentalLayoutApi::class)
    @Composable private fun rows() {
        Column(modifier = Modifier.fillMaxSize().padding(Spacing.lg)
            .verticalScroll(rememberScrollState())) {
            Box(modifier = Modifier.fillMaxWidth().height(200.dp)) {
                RefreshableList(
                    isRefreshing = true,
                    onRefresh = {},
                    testTag = "wave30-pull",
                    modifier = Modifier.fillMaxSize(),
                    refreshingIndicator = true,
                ) {
                    Column(modifier = Modifier.padding(top = 72.dp)) {
                        Text(
                            "Collectibles Alexander",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
            Spacer(Modifier.height(Spacing.md))
            HouseRow(
                title = "Address 12 Alexander",
                subtitle = "0x1234…cdef Alexander",
                subtitleMono = true,
                titleMaxLines = Int.MAX_VALUE,
            )
            Spacer(Modifier.height(Spacing.md))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                HouseSelectChip(
                    label = "Ethereum Alexander",
                    selected = true,
                    wrapLabel = true,
                    onClick = {},
                )
                HouseSelectChip(
                    label = "Solana",
                    selected = false,
                    wrapLabel = true,
                    onClick = {},
                )
            }
            Spacer(Modifier.height(Spacing.md))
            HouseSelectorRow(
                title = "Network Alexander",
                value = "Ethereum Alexander Christopher",
                subtitle = "Send on Ethereum only",
                onClick = {},
            )
            Spacer(Modifier.height(Spacing.md))
            Row {
                TokenAvatar(symbol = "ETH", chainId = 1L)
                Spacer(Modifier.size(Spacing.md))
                EmptyStateArt(scene = EmptyScene.COLLECTIBLES, size = 72.dp)
                Spacer(Modifier.size(Spacing.md))
                GradientBackedMascot(size = 56.dp)
                Spacer(Modifier.size(Spacing.md))
                HouseMenuDisc(
                    icon = AppIcons.SearchOutline,
                    discColor = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.height(Spacing.xxl))
        }
    }
    @Test fun rowsNordLight() { phone { rows() }; save("wave30-rows-nord-light.png") }
    @Test fun rowsDark320Font13() { phone(dark=true,width=320,height=1000,fontScale=1.3f){rows()}; save("wave30-rows-dark-320-font13.png") }
    @Test fun rowsDark320Font20() { phone(dark=true,width=320,height=1100,fontScale=2f){rows()}; save("wave30-rows-dark-320-font20.png") }
    @Test fun rowsNight360Font13() { phone(dark=true,night=true,width=360,fontScale=1.3f){rows()}; save("wave30-rows-night-360-font13.png") }
    @Test fun rowsNight600Font20() { phone(dark=true,night=true,width=600,height=1000,fontScale=2f){rows()}; save("wave30-rows-night-600-font20.png") }
    @Test fun rowsLandscapeLight() { phone(width=800,height=420){rows()}; save("wave30-rows-landscape-light.png") }
    @Test fun rowsLandscapeNight() { phone(dark=true,night=true,width=800,height=420){rows()}; save("wave30-rows-landscape-night.png") }
    @Test fun rowsDark360Font20() { phone(dark=true,width=360,height=1100,fontScale=2f){rows()}; save("wave30-rows-dark-360-font20.png") }
    @Test fun rowsLight320Font20() { phone(width=320,height=1100,fontScale=2f){rows()}; save("wave30-rows-light-320-font20.png") }
}
