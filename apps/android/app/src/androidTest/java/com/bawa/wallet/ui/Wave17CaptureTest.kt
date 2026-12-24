package com.bawa.wallet.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.bawa.wallet.swap.QuoteFreshness
import com.bawa.wallet.ui.screens.FromToArrow
import com.bawa.wallet.ui.screens.HouseRow
import com.bawa.wallet.ui.screens.SwapReceiveFigure
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test

/**
 * Wave17 visual captures (mega 18h): HouseRow identity
 * subtitles at body strength (contact/search/settings/
 * validator species), expired-quote dash + direction
 * arrow full ink — Nord light, dark 320dp font1.3/2.0,
 * night 360dp, landscape, 600dp font2.0. Fixtures only,
 * homepage untouched.
 */
class Wave17CaptureTest {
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
    @Composable private fun padded(content: @Composable () -> Unit) {
        Column(modifier = Modifier.fillMaxSize().padding(Spacing.lg)
            .verticalScroll(rememberScrollState())) { content() }
    }
    @Composable private fun rows() {
        padded {
            HouseRow(title = "Alice", subtitle = "0xF278cF59…f25C1cdb",
                subtitleStrong = true, chevron = true, showDivider = true)
            HouseRow(title = "Very Long Meme Coin",
                subtitle = "VERYLONGMEMECOIN · Wrapped",
                subtitleStrong = true, showDivider = true)
            HouseRow(title = "Risky address warnings",
                subtitle = "Warns about risky addresses and tokens",
                subtitleStrong = true, chevron = true, showDivider = true)
            HouseRow(title = "Vote account 7xKz…",
                subtitle = "5% commission · 1,234,567.89 SOL staked",
                subtitleStrong = true, value = "Selected", showDivider = true)
            HouseRow(title = "Uniswap", subtitle = "app.uniswap.org",
                subtitleStrong = true, showDivider = true)
            Spacer(Modifier.height(Spacing.lg))
            FromToArrow()
            Spacer(Modifier.height(Spacing.lg))
            SwapReceiveFigure(formattedFigure = "1.5 ETH",
                freshness = QuoteFreshness.State.EXPIRED)
        }
    }
    @Test fun rowsNordLight() { phone { rows() }; save("wave17-rows-nord-light.png") }
    @Test fun rowsDark320Font13() { phone(dark=true,width=320,height=1000,fontScale=1.3f){rows()}; save("wave17-rows-dark-320-font13.png") }
    @Test fun rowsDark320Font20() { phone(dark=true,width=320,height=1100,fontScale=2f){rows()}; save("wave17-rows-dark-320-font20.png") }
    @Test fun rowsNight360Font13() { phone(dark=true,night=true,width=360,fontScale=1.3f){rows()}; save("wave17-rows-night-360-font13.png") }
    @Test fun rowsNight600Font20() { phone(dark=true,night=true,width=600,height=1000,fontScale=2f){rows()}; save("wave17-rows-night-600-font20.png") }
    @Test fun rowsLandscapeLight() { phone(width=800,height=420){rows()}; save("wave17-rows-landscape-light.png") }
    @Test fun rowsLandscapeNight() { phone(dark=true,night=true,width=800,height=420){rows()}; save("wave17-rows-landscape-night.png") }
    @Test fun rowsDark360Font20() { phone(dark=true,width=360,height=1100,fontScale=2f){rows()}; save("wave17-rows-dark-360-font20.png") }
    @Test fun rowsLight320Font20() { phone(width=320,height=1100,fontScale=2f){rows()}; save("wave17-rows-light-320-font20.png") }
}
