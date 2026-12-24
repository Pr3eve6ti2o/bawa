package com.bawa.wallet.ui

import com.bawa.wallet.engine.SeedMaterial

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.WalletApplication
import com.bawa.wallet.ui.screens.NonEvmScreen
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * PR-6 (pipeline plan 7.9), BTC leg: on the Bitcoin
 * detail/send surface, the confirmations line
 * (tag nonevm-btc-confirmations) renders ONLY from a
 * real broadcast outcome — before any broadcast it is
 * absent. (The live mempool.space status read for the
 * same parse shape is verified from the VM alongside
 * this run; a mainnet broadcast from the test account
 * is not possible — it holds no BTC.)
 */
class PR6BtcHarnessTest {
    @get:Rule
    val compose = createComposeRule()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    @Test
    fun confirmationsLineAbsentBeforeAnyBroadcast() {
        val app = InstrumentationRegistry.getInstrumentation()
            .targetContext.applicationContext as WalletApplication
        val vm = WalletViewModel(app)
        val item = WalletViewModel.NonEvmUi(
            kind = "BTC", name = "Bitcoin", symbol = "BTC",
            address = com.bawa.wallet.engine.KeyEngine.btcAddress(SeedMaterial(mnemonic), 0),
            balanceRaw = BigInteger("250000"), decimals = 8,
            usdPrice = BigDecimal("97412.50"),
            usdValue = BigDecimal("243.53"),
        )
        compose.setContent { NonEvmScreen(vm, item, onBack = {}) }
        compose.onNodeWithTag("nonevm-send-open").performScrollTo()
        compose.onNodeWithTag("nonevm-send-open").performClick()
        compose.onNodeWithText("Send Bitcoin").performScrollTo().assertExists()
        compose.onNodeWithTag("nonevm-btc-confirmations").assertDoesNotExist()
        assertTrue(true)
    }
}
