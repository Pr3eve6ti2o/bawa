package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import com.bawa.wallet.WalletApplication
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.market.ChartPoint
import com.bawa.wallet.market.ChartRange
import com.bawa.wallet.market.PairStats
import com.bawa.wallet.ui.screens.AssetDetailContent
import com.bawa.wallet.ui.screens.TokenSecuritySection
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.BigInteger


// F5 (DL-209): split from PR2TokenSecurityTest.kt — one class per file,
// so `-e class <Name>` selects exactly what it names.

/**
 * The live SPL read: the real ViewModel + SolService against
 * mainnet for the USDC mint. The mint account settles the two
 * authority signals exactly (CHECKED); holders/top10 stay the
 * designed chips. (The branch file's local-validator variant
 * is the same code path with a fixture mint; mainnet is the
 * stronger proof and needs no validator.)
 */
class PR2SplSecurityReadTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    @Test
    fun liveUsdcMintSettlesChecked() {
        val app = InstrumentationRegistry.getInstrumentation()
            .targetContext.applicationContext as WalletApplication
        val vm = WalletViewModel(app)
        val mint = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
        vm.loadSplSecurity(mint)
        var ui: TokenSecurityUi? = null
        val deadline = System.currentTimeMillis() + 120_000
        while (System.currentTimeMillis() < deadline) {
            val v = vm.splSecurity.value
            if (v != null && v.assetKey == mint && v.signals != null) {
                ui = v
                break
            }
            Thread.sleep(1_000)
        }
        assertTrue("the live mint read never settled", ui != null)
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 700.dp)) {
                    Column {
                        TokenSecuritySection(
                            security = ui,
                            label = "Token checks",
                            sectionTag = "spl-security",
                        )
                    }
                }
            }
        }
        rule.onNodeWithTag("spl-security-supply").assertIsDisplayed()
        rule.onNodeWithTag("spl-security-freeze").assertIsDisplayed()
        assertEquals(
            "supply + freeze CHECKED live; holders + top10 chips",
            2,
            rule.onAllNodesWithText("Couldn't check").fetchSemanticsNodes().size,
        )
        save("pr2-spl-security-live.png")
    }
}
