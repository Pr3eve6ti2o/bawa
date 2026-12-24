package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.market.ChartRange
import com.bawa.wallet.ui.screens.AssetDetailContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.BigInteger

/**
 * DEEP-FIX captures (tourDEEPFIX):
 *  - DL-020 (chains F-07 UI leg): a custom token's page shows
 *    "Remove token"; the confirmation dialog appears on tap;
 *    confirming fires the removal callback. A bundled token's
 *    page (no callback) shows no such action.
 *  - The production AssetDetailContent is rendered directly
 *    (the DU2 harness precedent); the removal wiring behind
 *    the callback is pinned by RemoveCustomTokenTest and
 *    DataDeepFixTest in the unit suite.
 */
class DeepFixCaptureTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) {
        // The confirmation dialog adds a second compose
        // root; fall back to the last (topmost) root, the
        // QABase pattern.
        val bitmap = runCatching { rule.onRoot().captureToImage().asAndroidBitmap() }
            .getOrElse {
                val roots = rule.onAllNodes(
                    androidx.compose.ui.test.isRoot(),
                ).fetchSemanticsNodes()
                rule.onAllNodes(
                    androidx.compose.ui.test.isRoot(),
                )[roots.size - 1].captureToImage().asAndroidBitmap()
            }
        val dir = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        FileOutputStream(File(dir, name)).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private val customAsset = AssetRow(
        chain = Chain.BASE,
        token = null,
        symbol = "CSTM",
        name = "Custom Token",
        contract = "0x1111111111111111111111111111111111111111",
        rawBalance = BigInteger("5000000"),
        decimals = 6,
        usdPrice = BigDecimal("0.25"),
        usdValue = BigDecimal("1.25"),
    )

    private fun page(onRemove: (() -> Unit)?) {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1400.dp)) {
                    AssetDetailContent(
                        asset = customAsset,
                        history = emptyList(),
                        hideBalances = false,
                        stats = null,
                        points = emptyList(),
                        portfolioTotalUsd = BigDecimal("10"),
                        range = ChartRange.H24,
                        loading = false,
                        onRange = {},
                        onBack = {},
                        onSend = {},
                        onReceive = {},
                        onRemoveCustomToken = onRemove,
                        accountScope = "Base · Account 1",
                    )
                }
            }
        }
    }

    @Test
    fun removeTokenAffordanceAndConfirmation() {
        var removed = false
        page(onRemove = { removed = true })
        // B1: remove lives in the More sheet (standalone link deleted).
        rule.onNodeWithTag("token-more").performScrollTo().assertIsDisplayed()
        save("deepfix-remove-token.png")
        rule.onNodeWithTag("token-more").performClick()
        rule.onNodeWithTag("token-more-remove_token").performClick()
        rule.onNodeWithTag("token-more-remove-confirm").assertIsDisplayed()
        save("deepfix-remove-token-confirm.png")
        rule.onNodeWithTag("token-more-remove-confirm").performClick()
        // DS-2: the confirm action runs after the dialog's
        // 200 ms exit leg (DialogExitState), exactly once —
        // wait for it instead of asserting in the same frame.
        rule.waitUntil(timeoutMillis = 5_000) { removed }
        assertTrue("confirming must fire the removal callback", removed)
    }

    @Test
    fun bundledTokenPageHasNoRemoveAction() {
        page(onRemove = null)
        assertEquals(
            0,
            rule.onAllNodesWithTag("token-more-remove_token").fetchSemanticsNodes().size,
        )
    }
}
