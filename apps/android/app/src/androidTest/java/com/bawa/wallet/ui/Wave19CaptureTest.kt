package com.bawa.wallet.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.bawa.wallet.ui.screens.HouseCompactSegment
import com.bawa.wallet.ui.screens.HouseFittedToken
import com.bawa.wallet.ui.screens.HouseSectionLabel
import com.bawa.wallet.ui.screens.NonEvmAmountHero
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test

/**
 * Wave19 visual captures (mega 18h): real
 * HouseCompactSegment pill growth, impact-pill species,
 * NFT detail/hidden/tile identity species, ENS/watch
 * uncapped species, NonEvm hero fitted-symbol species,
 * Learn header squeeze species, search-title species —
 * Nord light, dark 320dp font1.3/2.0, night 360dp,
 * landscape, 600dp font2.0. Fixtures only, home untouched.
 */
class Wave19CaptureTest {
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
        Column(modifier = Modifier.fillMaxSize().padding(Spacing.lg)
            .verticalScroll(rememberScrollState())) {
            HouseCompactSegment(
                items = listOf("24H", "7D", "30D", "1Y"),
                selected = "7D", onSelect = {}, equalWeight = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(Spacing.md))
            HouseCompactSegment(
                items = listOf("Line", "Candles"),
                selected = "Line", onSelect = {},
            )
            Spacer(Modifier.height(Spacing.md))
            Row(horizontalArrangement =
                androidx.compose.foundation.layout.Arrangement.spacedBy(Spacing.sm)) {
                listOf("0.5%", "1%", "3%").forEach { pct ->
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.weight(1f)
                            .heightIn(min = SizeTokens.SegmentPillHeight)
                            .background(MaterialTheme.colorScheme.surfaceVariant,
                                MaterialTheme.shapes.extraLarge)
                            .padding(vertical = Spacing.xs),
                    ) {
                        Text(pct, style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.height(Spacing.lg))
            Text("Very Long Named Collectible Number Forty Two",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = Int.MAX_VALUE)
            Text("The Extremely Long Collection Name Society",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = Int.MAX_VALUE)
            Text("Hidden Collectible With A Long Name",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = Int.MAX_VALUE)
            Spacer(Modifier.height(Spacing.lg))
            Text("0xF278cF59…f25C1cdb",
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = Int.MAX_VALUE)
            Text("averylongensnameforawatchaccount.eth",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = Int.MAX_VALUE)
            Spacer(Modifier.height(Spacing.lg))
            NonEvmAmountHero("1,234,567.89", "VERYLONGMEMECOIN")
            Spacer(Modifier.height(Spacing.lg))
            if (LocalDensity.current.fontScale > 1.15f) {
                Row(modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically) {
                    HouseSectionLabel("News")
                    Spacer(Modifier.weight(1f))
                    Text("Search",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1, softWrap = false)
                }
                Text("Updated 14:32",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = Int.MAX_VALUE)
            } else Row(modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically) {
                HouseSectionLabel("News")
                Spacer(Modifier.weight(1f))
                Text("Updated 14:32",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = Int.MAX_VALUE,
                    modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(Spacing.sm))
                Text("Search",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1, softWrap = false)
            }
            Spacer(Modifier.height(Spacing.lg))
            Box(
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.surfaceVariant,
                        MaterialTheme.shapes.small)
                    .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
            ) {
                Text("1,234,567.89 ETH",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = Int.MAX_VALUE)
            }
            Spacer(Modifier.height(Spacing.lg))
            Text("A Very Long Token Name For Search Results",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = Int.MAX_VALUE)
        }
    }
    @Test fun rowsNordLight() { phone { rows() }; save("wave19-rows-nord-light.png") }
    @Test fun rowsDark320Font13() { phone(dark=true,width=320,height=1000,fontScale=1.3f){rows()}; save("wave19-rows-dark-320-font13.png") }
    @Test fun rowsDark320Font20() { phone(dark=true,width=320,height=1100,fontScale=2f){rows()}; save("wave19-rows-dark-320-font20.png") }
    @Test fun rowsNight360Font13() { phone(dark=true,night=true,width=360,fontScale=1.3f){rows()}; save("wave19-rows-night-360-font13.png") }
    @Test fun rowsNight600Font20() { phone(dark=true,night=true,width=600,height=1000,fontScale=2f){rows()}; save("wave19-rows-night-600-font20.png") }
    @Test fun rowsLandscapeLight() { phone(width=800,height=420){rows()}; save("wave19-rows-landscape-light.png") }
    @Test fun rowsLandscapeNight() { phone(dark=true,night=true,width=800,height=420){rows()}; save("wave19-rows-landscape-night.png") }
    @Test fun rowsDark360Font20() { phone(dark=true,width=360,height=1100,fontScale=2f){rows()}; save("wave19-rows-dark-360-font20.png") }
    @Test fun rowsLight320Font20() { phone(width=320,height=1100,fontScale=2f){rows()}; save("wave19-rows-light-320-font20.png") }
}
