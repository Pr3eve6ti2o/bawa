package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.swap.QuoteFreshness
import com.bawa.wallet.ui.screens.SwapReceiveFigure
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * UI2-6 (AUD-101): the YOU RECEIVE panel's headline figure,
 * composed exactly as SwapScreen renders it — the extracted
 * SwapReceiveFigure piece on a themed surface (the BF4 harness
 * pattern; SwapPanel itself is screen-private). The panel's
 * figure text is resolved by SwapReceiveFigurePolicy: a held
 * quote in FRESH state shows its formatted figure; once the
 * freshness machine marks the quote EXPIRED the panel shows
 * the no-figure mark instead of the stale amount. The stable
 * user-visible EXPIRED state is the re-quote-failed one (the
 * screen auto re-quotes on expiry; when that fails the stale
 * quote stays on screen, visibly expired) — before this batch
 * its panel figure kept presenting the stale figure as
 * current indefinitely.
 */
class UI2SwapExpiredFigureTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    /** The panel figure exactly as SwapScreen composes it. */
    private fun figure(formattedFigure: String?, freshness: QuoteFreshness.State, dark: Boolean = false) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.size(360.dp, 120.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        SwapReceiveFigure(
                            formattedFigure = formattedFigure,
                            freshness = freshness,
                        )
                    }
                }
            }
        }
    }

    @Test
    fun freshQuote_panelShowsTheFormattedFigure() {
        figure("2,040.12 USDC", QuoteFreshness.State.FRESH)
        rule.onNodeWithTag("swap-receive-figure").assertTextEquals("2,040.12 USDC")
        save("ui2-swap-fresh-figure-light.png")
    }

    @Test
    fun expiredQuote_panelRevertsToTheNoFigureMark_light() {
        figure("2,040.12 USDC", QuoteFreshness.State.EXPIRED)
        rule.onNodeWithTag("swap-receive-figure").assertTextEquals("—")
        rule.onNodeWithText("2,040.12 USDC").assertDoesNotExist()
        save("ui2-swap-expired-light.png")
    }

    @Test
    fun expiredQuote_panelRevertsToTheNoFigureMark_dark() {
        figure("2,040.12 USDC", QuoteFreshness.State.EXPIRED, dark = true)
        rule.onNodeWithTag("swap-receive-figure").assertTextEquals("—")
        rule.onNodeWithText("2,040.12 USDC").assertDoesNotExist()
        save("ui2-swap-expired-dark.png")
    }

    @Test
    fun noQuote_panelShowsTheNoFigureMark() {
        figure(null, QuoteFreshness.State.FRESH)
        rule.onNodeWithTag("swap-receive-figure").assertTextEquals("—")
    }
}
