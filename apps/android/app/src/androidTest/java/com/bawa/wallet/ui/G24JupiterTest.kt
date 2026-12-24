package com.bawa.wallet.ui

import com.bawa.wallet.engine.SeedMaterial

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.WalletApplication
import com.bawa.wallet.engine.KeyEngine
import com.bawa.wallet.nonevm.SolanaPrograms
import com.bawa.wallet.swap.JupiterClient
import com.bawa.wallet.swap.JupiterPolicy
import com.bawa.wallet.ui.screens.NonEvmScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.math.BigDecimal
import java.math.BigInteger

/**
 * G24: Jupiter swaps. Two halves: the swap surface renders
 * from the SOL detail (with B17's first-use gate pre-accepted
 * in prefs, so the form itself is what renders), and a LIVE
 * keyless quote against lite-api.jup.ag from the device —
 * the tier was verified keyless from the build machine on
 * 4 Dec 2026; this proves it from the app's own egress too.
 */
class G24JupiterTest {

    @get:Rule
    val compose = createComposeRule()

    private val wsolMint = "So11111111111111111111111111111111111111112"

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun app() =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
            as WalletApplication

    @Test
    fun swapSurface_capture() {
        // Pre-accept the shared first-use swap gate so the form
        // renders (the gate itself is B17-tested).
        app().prefs.edit()
            .putBoolean(com.bawa.wallet.send.DefenseSettings.KEY_GATE_SWAP, true)
            .commit()
        val item = WalletViewModel.NonEvmUi(
            kind = "SOL", name = "Solana", symbol = "SOL",
            address = KeyEngine.solAddress(SeedMaterial(mnemonic), 0),
            balanceRaw = BigInteger("1500000000"), decimals = 9,
            usdPrice = BigDecimal("232.41"),
            usdValue = BigDecimal("348.62"),
        )
        val vm = WalletViewModel(app())
        compose.setContent { NonEvmScreen(vm, item, onBack = {}) }
        // DU-5 verification adaptation: the receive block's
        // new QR-card frame is taller, so the swap entry now
        // sits below the fold of the detail column — scroll
        // it into view before asserting display (the same
        // pattern this test already uses for jupiter-amount).
        compose.onNodeWithTag("sol-swap-open").performScrollTo()
        compose.onNodeWithTag("sol-swap-open").assertIsDisplayed()
        compose.onNodeWithTag("sol-swap-open").performClick()
        // The swap form expands below the fold of the detail
        // screen's scroll column — scroll the amount field into
        // view before asserting display (it rendered fine; the
        // first run failed only on visibility).
        compose.onNodeWithTag("jupiter-amount").performScrollTo()
        compose.onNodeWithTag("jupiter-amount").assertIsDisplayed()
        compose.onNodeWithTag("jupiter-quote-open").assertExists()
        val file = File(
            InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null),
            "g24-jupiter-swap.png",
        )
        compose.onRoot().captureToImage().asAndroidBitmap()
            .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, file.outputStream())
        assertTrue(file.length() > 0)
    }

    @Test
    fun liveQuote_keylessLiteApi() = runBlocking {
        val client = JupiterClient()
        val quote = client.quote(
            inputMint = wsolMint,
            outputMint = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
            amountRaw = BigInteger("100000000"),
            slippageBps = 50,
        )
        assertTrue(
            JupiterPolicy.matchesRequest(
                quote, wsolMint,
                "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
                BigInteger("100000000"),
                50,
            ),
        )
        assertTrue("a 1 SOL quote must return a positive USDC amount", quote.outAmount.signum() > 0)
        assertEquals(50, quote.slippageBps)
    }
}
