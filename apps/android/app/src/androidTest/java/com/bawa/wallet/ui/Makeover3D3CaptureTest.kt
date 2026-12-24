package com.bawa.wallet.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.engine.KeyEngine
import com.bawa.wallet.engine.SeedMaterial
import com.bawa.wallet.ui.screens.NonEvmScreen
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * MAKEOVER III Step 4 D3 fixture captures (test code
 * only): paper-sweep warning/ack/key form with a fixture
 * account (B6 could only capture no-account), and the
 * Non-EVM send form with its CTA pinned at the foot.
 * Test mnemonic/fixtures only; no real keys or sends.
 */
@OptIn(ExperimentalTestApi::class)
class Makeover3D3CaptureTest {
    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) {
        val ctx = androidx.test.platform.app.InstrumentationRegistry
            .getInstrumentation().targetContext
        val dir = ctx.getExternalFilesDir(null) ?: return
        val file = java.io.File(dir, name)
        val bitmap = rule.onAllNodes(isRoot())[0].captureToImage()
        file.outputStream().use { out ->
            bitmap.asAndroidBitmap()
                .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        }
        android.util.Log.i("M3D3", "SAVED $name ${file.length()}B")
    }

    private fun phone(
        content: @androidx.compose.runtime.Composable () -> Unit,
    ) {
        rule.setContent {
            BawaWalletTheme(darkTheme = false) {
                Surface(modifier = Modifier.size(412.dp, 915.dp)) { content() }
            }
        }
        rule.waitForIdle()
        Thread.sleep(800)
    }

    @Test
    fun captureNonevmSendPinned() {
        val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"
        val vm = WalletViewModel(
            androidx.test.platform.app.InstrumentationRegistry
                .getInstrumentation().targetContext.applicationContext
                as com.bawa.wallet.WalletApplication,
        )
        val sol = WalletViewModel.NonEvmUi(
            kind = "SOL", name = "Solana", symbol = "SOL",
            address = KeyEngine.solAddress(SeedMaterial(mnemonic), 0),
            balanceRaw = BigInteger("1500000000"), decimals = 9,
            usdPrice = BigDecimal("210.00"),
            usdValue = BigDecimal("315.00"),
        )
        phone { NonEvmScreen(vm, sol, onBack = {}) }
        Thread.sleep(1_000)
        rule.onNodeWithTag("nonevm-send-open").performScrollTo().performClick()
        Thread.sleep(1_000)
        val cta = rule.onNodeWithTag("nonevm-review") // VH-211: review gate pins first; confirm appears in review
        cta.assertIsDisplayed()
        // Pinned: CTA sits in the lower thumb zone, not
        // mid-screen under the fields (B5 remain).
        val bounds = cta.getBoundsInRoot()
        assertTrue(
            "CTA top ${bounds.top} not in lower zone",
            bounds.top > 600.dp,
        )
        save("after-d3-nonevm-send-pinned.png")
    }
}
