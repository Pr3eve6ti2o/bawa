package com.bawa.wallet.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import com.bawa.wallet.ui.screens.AllocationStrip
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import java.math.BigDecimal
import org.junit.Rule
import org.junit.Test

/**
 * D1 allocation-strip fixture (test code only): unknown/
 * testnet chain segments on dark ground — the grey-strip
 * regression surface. Fixture shares, no wallet data.
 */
@OptIn(ExperimentalTestApi::class)
class Makeover3D1CaptureTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun captureAllocationStripDark() {
        val segments = listOf(
            ChainAllocationPolicy.Segment(11155111L, "Sepolia", BigDecimal("50"), BigDecimal("0.50")),
            ChainAllocationPolicy.Segment(84532L, "Base Sepolia", BigDecimal("30"), BigDecimal("0.30")),
            ChainAllocationPolicy.Segment(1L, "Ethereum", BigDecimal("20"), BigDecimal("0.20")),
        )
        rule.setContent {
            BawaWalletTheme(darkTheme = true) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(modifier = Modifier.padding(Spacing.lg)) {
                        Text("Allocation by network")
                        AllocationStrip(segments = segments)
                    }
                }
            }
        }
        Thread.sleep(1_000)
        saveRootCapture(rule, "after-d1-allocation-dark.png")
    }
}
