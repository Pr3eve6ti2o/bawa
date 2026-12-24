package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.WalletApplication
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.ui.screens.AllocationSheetContent
import com.bawa.wallet.ui.screens.AssetRowContent
import com.bawa.wallet.ui.screens.UnlockScreen
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.priceGainColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.BigInteger

/**
 * VU evidence (harness level): the allocation sheet renders
 * its slices, the Other grouping and the stated exclusion —
 * and masks every figure under S1; the sparkline slot exists
 * only on rows that carry a sourced series; the theme honours
 * an explicit dark/light choice over the system (the VU4
 * plumbing AppRoot drives from the persisted preference); the
 * unlock screen shows its VU5 presentation with the B16 field
 * and copy untouched. The real-app wiring (hero eye, hero
 * total tap, Settings picker) is VURealAppTest.
 */
@OptIn(ExperimentalTestApi::class)
class VUVisualUpgradeTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    // ---------------------------------------------------------------
    // VU3: allocation sheet
    // ---------------------------------------------------------------

    private fun allocationResult() = AllocationPolicy.compute(
        listOf(
            AllocationPolicy.Holding("eth", "Ethereum", BigDecimal("300")),
            AllocationPolicy.Holding("usdc", "USD Coin", BigDecimal("100")),
            AllocationPolicy.Holding("dust", "Dust Token", BigDecimal("2")),
            AllocationPolicy.Holding("mystery", "Mystery Token", null),
        ),
    )

    @Test
    fun allocationSheetRendersSlicesOtherAndExclusion() {
        rule.setContent {
            BawaWalletTheme {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    AllocationSheetContent(
                        result = allocationResult(),
                        hideBalances = false,
                        fiatDisplay = FiatDisplay.USD_ONLY,
                    )
                }
            }
        }
        rule.onNodeWithText("Allocation").assertIsDisplayed()
        rule.onNodeWithTag("allocation-donut").assertExists()
        rule.onNodeWithText("Ethereum").assertExists()
        rule.onNodeWithText("USD Coin").assertExists()
        // The 0.5% dust holding groups into Other.
        rule.onNodeWithText("Other (1)").assertExists()
        rule.onNodeWithText("74.6%").assertExists()
        rule.onNodeWithText("$402.00").assertExists()
        rule.onNodeWithText("$300.00").assertExists()
        // The unpriced holding's exclusion is stated, not silent.
        rule.onNodeWithText("1 holding without a price isn't included.").assertExists()
        save("vu3-allocation-light.png")
    }

    @Test
    fun allocationSheetDarkCapture() {
        rule.setContent {
            BawaWalletTheme(darkTheme = true) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    AllocationSheetContent(
                        result = allocationResult(),
                        hideBalances = false,
                        fiatDisplay = FiatDisplay.USD_ONLY,
                    )
                }
            }
        }
        rule.onNodeWithText("Allocation").assertIsDisplayed()
        rule.onNodeWithText("Other (1)").assertExists()
        save("vu3-allocation-dark.png")
    }

    @Test
    fun allocationSheetMasksEveryFigureWhenHidden() {
        rule.setContent {
            BawaWalletTheme {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    AllocationSheetContent(
                        result = allocationResult(),
                        hideBalances = true,
                        fiatDisplay = FiatDisplay.USD_ONLY,
                    )
                }
            }
        }
        // Labels stay (they are not figures); every figure masks.
        rule.onNodeWithText("Ethereum").assertExists()
        assertTrue(rule.onAllNodesWithText("$300.00").fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithText("74.6%").fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithText("$402.00").fetchSemanticsNodes().isEmpty())
        // Centre total + 3 legend rows × (share + value).
        assertTrue(
            rule.onAllNodesWithText("••••").fetchSemanticsNodes().size >= 4,
        )
        save("vu3-allocation-masked.png")
    }

    // ---------------------------------------------------------------
    // VU2: sparkline slot
    // ---------------------------------------------------------------

    private fun ethRow(spark: List<BigDecimal>?) = AssetRow(
        chain = Chain.ETHEREUM,
        token = null,
        contract = null,
        symbol = "ETH",
        name = "Ethereum",
        decimals = 18,
        rawBalance = BigInteger("1500000000000000000"),
        usdValue = BigDecimal("4500"),
        usdPrice = BigDecimal("3000"),
        changeH24 = BigDecimal("2.5"),
        sparkSeries = spark,
    )

    private fun usdcRow() = AssetRow(
        chain = Chain.BASE,
        token = null,
        contract = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
        symbol = "USDC",
        name = "USD Coin",
        decimals = 6,
        rawBalance = BigInteger("500000000"),
        usdValue = BigDecimal("500"),
        usdPrice = BigDecimal("1"),
        changeH24 = BigDecimal("0.01"),
        sparkSeries = null,
    )

    private fun sparklineHarness(dark: Boolean) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.width(360.dp)) {
                    Column {
                        AssetRowContent(
                            asset = ethRow(
                                listOf(
                                    BigDecimal("0.8"), BigDecimal("0.9"),
                                    BigDecimal("1.05"), BigDecimal("0.97"),
                                    BigDecimal.ONE,
                                ),
                            ),
                            hideBalances = false,
                            fiatDisplay = FiatDisplay.USD_ONLY,
                            onClick = {},
                        )
                        AssetRowContent(
                            asset = usdcRow(),
                            hideBalances = false,
                            fiatDisplay = FiatDisplay.USD_ONLY,
                            onClick = {},
                        )
                    }
                }
            }
        }
    }

    @Test
    fun sparklineSlotExistsOnlyOnRowsWithASeries() {
        sparklineHarness(dark = false)
        // Exactly one of the two rows carries the slot: the
        // honest-absence rule made structural.
        assertEquals(
            1,
            rule.onAllNodesWithTag("row-sparkline", useUnmergedTree = true)
                .fetchSemanticsNodes().size,
        )
        save("vu2-sparkline-rows-light.png")
    }

    @Test
    fun sparklineSlotDarkCapture() {
        sparklineHarness(dark = true)
        assertEquals(
            1,
            rule.onAllNodesWithTag("row-sparkline", useUnmergedTree = true)
                .fetchSemanticsNodes().size,
        )
        save("vu2-sparkline-rows-dark.png")
    }

    // ---------------------------------------------------------------
    // VU4: theme plumbing probes
    // ---------------------------------------------------------------

    @Test
    fun darkChoicePinsTheDarkSchemeAndDarkGain() {
        var background: Color? = null
        var gain: Color? = null
        rule.setContent {
            BawaWalletTheme(darkTheme = true) {
                background = MaterialTheme.colorScheme.background
                gain = priceGainColor()
                Box(Modifier.size(10.dp).background(background!!))
            }
        }
        rule.runOnIdle {
            // MK-3: the dark page is the indigo ladder's page
            // step (was the neutral #0C0D10) — pin updated with
            // the deliberate token change, recorded in
            // branches/MK-3-craft-large.md.
            assertEquals(Color(0xFF0B0B17), background)
            // The gain/loss roles follow the CHOSEN theme (the
            // LocalDarkTheme plumbing), not the system setting.
            assertEquals(Color(0xFF20C080), gain)
        }
    }

    @Test
    fun lightChoicePinsTheLightSchemeAndLightGain() {
        var background: Color? = null
        var gain: Color? = null
        rule.setContent {
            BawaWalletTheme(darkTheme = false) {
                background = MaterialTheme.colorScheme.background
                gain = priceGainColor()
                Box(Modifier.size(10.dp).background(background!!))
            }
        }
        rule.runOnIdle {
            // MK-3: the light page is the mirrored ladder's
            // page step (was #FAFAFC) — pin updated with the
            // token change, as above.
            assertEquals(Color(0xFFF7F7FC), background)
            assertEquals(Color(0xFF157454), gain)
        }
    }

    // ---------------------------------------------------------------
    // VU5: unlock presentation
    // ---------------------------------------------------------------

    private fun unlockHarness(dark: Boolean) {
        val app = InstrumentationRegistry.getInstrumentation()
            .targetContext.applicationContext as WalletApplication
        val vm = WalletViewModel(app)
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    UnlockScreen(vm, onRequestBiometricUnwrap = {})
                }
            }
        }
    }

    @Test
    fun unlockScreenShowsTheVu5Presentation() {
        unlockHarness(dark = false)
        rule.onNodeWithText("Welcome back").assertIsDisplayed()
        // The B16 password field is the same field (label +
        // text action). DU-8 adaptation (recorded in
        // branches/DU-8-onboarding-collectibles.md): the VU5
        // dots row this test's comment once described is
        // removed — it duplicated the field's own masking
        // bullets; the field's bullets are the only echo now
        // (the capture shows the row's absence).
        rule.onNode(hasSetTextAction()).assertExists()
        rule.onNode(hasSetTextAction()).performTextInput("hunter2")
        rule.onNodeWithText("Unlock").assertExists()
        save("vu5-unlock-light.png")
    }

    @Test
    fun unlockScreenDarkCapture() {
        unlockHarness(dark = true)
        rule.onNodeWithText("Welcome back").assertIsDisplayed()
        rule.onNode(hasSetTextAction()).performTextInput("hunter2")
        save("vu5-unlock-dark.png")
    }
}
