package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.dp
import com.bawa.wallet.ui.screens.TokenIcon
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * V13 evidence: native-asset rows rendered through the
 * production TokenIcon for a spread of built-in chains — two
 * of the original six (Ethereum, Base) and three of the B25
 * chains whose natives previously fell back to initials
 * avatars (Avalanche, Linea, zkSync) — plus a custom-network
 * row (chainId 31337) that must keep the initials fallback.
 * Light theme, then the same tiles on the app's near-black
 * dark surface (the S6 harness pattern: the theme follows the
 * system setting, so the dark capture composes the tiles on a
 * dark Surface under a dark colour scheme instead). The
 * bundled logos are local resources, so unlike the old CDN
 * path these rows render identically with no network.
 */
class V13ChainIconsTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    @androidx.compose.runtime.Composable
    private fun IconRows() {
        Column(modifier = Modifier.padding(24.dp)) {
            listOf(
                Triple("ETH", 1L, "Ethereum"),
                Triple("ETH", 8453L, "Base"),
                Triple("AVAX", 43114L, "Avalanche"),
                Triple("ETH", 59144L, "Linea"),
                Triple("ETH", 324L, "zkSync Era"),
                Triple("ETH", 31337L, "Anvil Local"),
            ).forEach { (symbol, chainId, name) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(vertical = 10.dp),
                ) {
                    TokenIcon(symbol, chainId, null)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(symbol, style = MaterialTheme.typography.titleMedium)
                        Text(
                            name,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    @Test
    fun captureChainIconsLight() {
        rule.setContent {
            BawaWalletTheme {
                Surface { IconRows() }
            }
        }
        rule.onNodeWithText("Avalanche").assertExists()
        rule.onNodeWithText("Linea").assertExists()
        save("v13-chain-icons-light.png")
    }

    @Test
    fun captureChainIconsDark() {
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(color = Color(0xFF0C0D10)) { IconRows() }
            }
        }
        rule.onNodeWithText("Avalanche").assertExists()
        rule.onNodeWithText("Linea").assertExists()
        save("v13-chain-icons-dark.png")
    }
}
