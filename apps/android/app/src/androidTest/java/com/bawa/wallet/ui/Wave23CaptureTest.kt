package com.bawa.wallet.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.bawa.wallet.data.AddressBookEntity
import com.bawa.wallet.send.Poisoning
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import com.bawa.wallet.ui.screens.HouseFittedToken
import com.bawa.wallet.ui.screens.PoisoningOneEndBanner
import com.bawa.wallet.ui.screens.SendContactChips
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test

/**
 * Wave23 visual captures (mega 18h): real SendContactChips
 * long contact name, PoisoningOneEndBanner safety copy +
 * compare toggle, choice-label / view-only badge /
 * network-chip / description bodyMedium rows — Nord
 * light, dark 320dp font1.3/2.0, night 360dp, landscape,
 * 600dp font2.0. Fixtures only.
 */
class Wave23CaptureTest {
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
            SendContactChips(
                entries = listOf(
                    AddressBookEntity(
                        "0x1234567890abcdef1234567890abcdef12345678",
                        "Alexander Christopher Montgomery",
                    ),
                    AddressBookEntity(
                        "0xabcdef1234567890abcdef1234567890abcdef12",
                        "Priya",
                    ),
                ),
                onPick = {},
            )
            Spacer(Modifier.height(Spacing.md))
            PoisoningOneEndBanner(
                match = Poisoning.Match(
                    reference = "0x1234567890abcdef1234567890abcdef12345678",
                    entered = "0x1234999999999999999999999999999999995678",
                    bothEnds = false,
                    matchedStart = true,
                ),
            )
            Spacer(Modifier.height(Spacing.md))
            Row {
                listOf("Light", "Dark", "Night", "System").forEach { label ->
                    Box(Modifier.weight(1f),
                        contentAlignment = Alignment.Center) {
                        HouseFittedToken(label,
                            MaterialTheme.typography.bodyMedium,
                            MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
            Spacer(Modifier.height(Spacing.sm))
            Row {
                listOf("Default", "Violet", "Midnight").forEach { label ->
                    Box(Modifier.weight(1f),
                        contentAlignment = Alignment.Center) {
                        HouseFittedToken(label,
                            MaterialTheme.typography.bodyMedium,
                            MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
            Spacer(Modifier.height(Spacing.md))
            Text("View only — can't send",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface)
            Text("Arbitrum One",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(Spacing.sm))
            Text("Note: pays rent on the first of every month",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface)
            Text("Swap tokens and provide liquidity on this chain",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface)
            Text("A long collectible description that wraps whole at large font scales",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface)
        }
    }
    @Test fun rowsNordLight() { phone { rows() }; save("wave23-rows-nord-light.png") }
    @Test fun rowsDark320Font13() { phone(dark=true,width=320,height=1000,fontScale=1.3f){rows()}; save("wave23-rows-dark-320-font13.png") }
    @Test fun rowsDark320Font20() { phone(dark=true,width=320,height=1100,fontScale=2f){rows()}; save("wave23-rows-dark-320-font20.png") }
    @Test fun rowsNight360Font13() { phone(dark=true,night=true,width=360,fontScale=1.3f){rows()}; save("wave23-rows-night-360-font13.png") }
    @Test fun rowsNight600Font20() { phone(dark=true,night=true,width=600,height=1000,fontScale=2f){rows()}; save("wave23-rows-night-600-font20.png") }
    @Test fun rowsLandscapeLight() { phone(width=800,height=420){rows()}; save("wave23-rows-landscape-light.png") }
    @Test fun rowsLandscapeNight() { phone(dark=true,night=true,width=800,height=420){rows()}; save("wave23-rows-landscape-night.png") }
    @Test fun rowsDark360Font20() { phone(dark=true,width=360,height=1100,fontScale=2f){rows()}; save("wave23-rows-dark-360-font20.png") }
    @Test fun rowsLight320Font20() { phone(width=320,height=1100,fontScale=2f){rows()}; save("wave23-rows-light-320-font20.png") }
}
