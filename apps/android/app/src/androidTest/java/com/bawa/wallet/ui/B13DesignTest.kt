package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.bawa.wallet.send.ScreenLevel
import com.bawa.wallet.ui.screens.ChainDot
import com.bawa.wallet.ui.screens.TokenAvatar
import com.bawa.wallet.ui.screens.HouseBanner
import com.bawa.wallet.ui.screens.HouseBannerTone
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Alignment
import androidx.compose.material3.MaterialTheme

/**
 * B13 design evidence: renders the new theme + shared components
 * (TokenAvatar, ChainDot, WarningBanner) in a portfolio-row composition
 * and captures it to a PNG (FLAG_SECURE blocks device screencap, so the
 * visual proof is captured in-test). Capture-only: it makes no
 * assertions — the asserted successors for these components live
 * in the BF/DU suites (Job 4 F-04 KDoc correction, Wave 4D).
 */
class B13DesignTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun captureDesignRow() {
        rule.setContent { DesignSample() }
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        val dir = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        val out = File(dir, "b13-design.png")
        FileOutputStream(out).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Composable
    private fun DesignSample() {
        BawaWalletTheme {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            TokenAvatar("ETH", 1)
                            Column {
                                Text("ETH", style = MaterialTheme.typography.titleMedium)
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    ChainDot(1)
                                    Text("Ethereum", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("1.2450 ETH", style = MaterialTheme.typography.titleMedium)
                            Text("$3,842.10", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            TokenAvatar("USDC", 8453)
                            Column {
                                Text("USDC", style = MaterialTheme.typography.titleMedium)
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    ChainDot(8453)
                                    Text("Base", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("250.00 USDC", style = MaterialTheme.typography.titleMedium)
                            Text("$250.00", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                HouseBanner(text = "First time sending to this address.", tone = HouseBannerTone.CAUTION)
                HouseBanner(text = "This token was flagged by the safety screen.", tone = HouseBannerTone.DANGER)
            }
        }
    }
}
