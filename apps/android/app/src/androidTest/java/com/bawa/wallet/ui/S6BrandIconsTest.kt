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
 * S6 evidence: the bundled BTC/SOL brand marks rendered through
 * the production TokenIcon (sentinel chainIds -1/-2), beside one
 * EVM asset for contrast — light theme, then the same tiles on
 * the app's near-black dark surface (the theme follows the system
 * setting, so the dark capture composes the tiles on a dark
 * Surface under a dark colour scheme instead).
 */
class S6BrandIconsTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    @androidx.compose.runtime.Composable
    private fun IconRows() {
        Column(modifier = Modifier.padding(24.dp)) {
            listOf(
                Triple("BTC", -1L, "Bitcoin"),
                Triple("SOL", -2L, "Solana"),
                Triple("ETH", 1L, "Ethereum"),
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
    fun captureIconsLight() {
        rule.setContent {
            BawaWalletTheme {
                Surface { IconRows() }
            }
        }
        rule.onNodeWithText("Bitcoin").assertExists()
        rule.onNodeWithText("Solana").assertExists()
        save("s6-icons-light.png")
    }

    @Test
    fun captureIconsDark() {
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(color = Color(0xFF0C0D10)) { IconRows() }
            }
        }
        rule.onNodeWithText("Bitcoin").assertExists()
        rule.onNodeWithText("Solana").assertExists()
        save("s6-icons-dark.png")
    }
}
