package com.bawa.wallet.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.bawa.wallet.ui.screens.AllocationStrip
import com.bawa.wallet.ui.screens.DataDetailsContent
import com.bawa.wallet.ui.screens.HomeStatusStrip
import com.bawa.wallet.ui.theme.BrandColors
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal

/**
 * VR-2 (harness): the hero's new pieces composed directly —
 * the allocation strip, the status
 * strip's icon discs and the Data-details breakdown rows.
 * The fixture hero below is a HARNESS composition of the
 * shipped pieces (the same gradient construction, the real
 * AllocationStrip, the screen's own
 * stripVisible gate expression) — it is not the shipped
 * PortfolioScreen; the shipped hero's integration is proven
 * by VR2HeroRealAppTest. A funded multi-chain portfolio
 * cannot be staged in the real app on the test account, so
 * the populated and hidden strip states are proven here on
 * the real pieces, per the UI2-3/UI2-6/UI2-8 precedent.
 *
 * Captures land in the app's external files dir as vr2-*.png
 * (pulled into tourVR/ at verification).
 */
class VR2HeroHarnessTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun holding(chainId: Long, name: String, value: String) =
        ChainAllocationPolicy.Holding(chainId, name, BigDecimal(value))

    private val multiChain = listOf(
        holding(1L, "Ethereum", "300"),
        holding(8453L, "Base", "100"),
        holding(-1L, "Bitcoin", "100"),
    )

    /**
     * The fixture hero: the shipped hero's gradient
     * construction and padding, the real watermark at its
     * shipped placement, and the strip behind the screen's
     * own gate expression.
     */
    @androidx.compose.runtime.Composable
    private fun FixtureHero(result: ChainAllocationPolicy.Result, hideBalances: Boolean) {
        Box(
            modifier = Modifier.fillMaxWidth()
                .clip(MaterialTheme.shapes.extraLarge)
                .background(
                    Brush.linearGradient(
                        listOf(BrandColors.HeroStart, BrandColors.HeroMid, BrandColors.HeroEnd),
                        start = Offset(0f, 0f),
                        end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
                    ),
                ),
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    "Balance · USD", // shipped caption anatomy (batch R)
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.75f),
                )
                Text(
                    "$500.00",
                    style = MaterialTheme.typography.headlineLarge,
                    color = Color.White,
                )
                if (ChainAllocationPolicy.stripVisible(result, hideBalances)) {
                    Spacer(Modifier.height(10.dp))
                    AllocationStrip(
                        segments = result.segments,
                        modifier = Modifier.testTag("hero-allocation-strip"),
                    )
                }
            }
        }
    }

    private fun hero(result: ChainAllocationPolicy.Result, hideBalances: Boolean, dark: Boolean) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.width(360.dp).padding(16.dp)) {
                    FixtureHero(result, hideBalances)
                }
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun populatedStripRendersOneSegmentPerChainLight() {
        val result = ChainAllocationPolicy.compute(multiChain, hideBalances = false)
        hero(result, hideBalances = false, dark = false)
        rule.onNodeWithTag("hero-owl-watermark").assertExists()
        rule.onNodeWithTag("hero-allocation-strip").assertExists()
        rule.onAllNodesWithTag("hero-allocation-segment").assertCountEquals(3)
        save("vr2-hero-populated-light.png")
    }

    @Test
    fun populatedStripRendersInDark() {
        val result = ChainAllocationPolicy.compute(multiChain, hideBalances = false)
        hero(result, hideBalances = false, dark = true)
        rule.onNodeWithTag("hero-allocation-strip").assertExists()
        rule.onAllNodesWithTag("hero-allocation-segment").assertCountEquals(3)
        save("vr2-hero-populated-dark.png")
    }

    @Test
    fun hiddenBalancesHeroHasNoStrip() {
        // The policy suppresses the result itself; the gate
        // expression the screen uses therefore never opens.
        val result = ChainAllocationPolicy.compute(multiChain, hideBalances = true)
        hero(result, hideBalances = true, dark = false)
        rule.onNodeWithTag("hero-owl-watermark").assertExists()
        rule.onNodeWithTag("hero-allocation-strip").assertDoesNotExist()
        rule.onAllNodesWithTag("hero-allocation-segment").assertCountEquals(0)
        save("vr2-hero-hidden-light.png")
    }

    @Test
    fun emptyPortfolioHeroHasNoStrip() {
        val result = ChainAllocationPolicy.compute(emptyList(), hideBalances = false)
        hero(result, hideBalances = false, dark = false)
        rule.onNodeWithTag("hero-allocation-strip").assertDoesNotExist()
        rule.onAllNodesWithTag("hero-allocation-segment").assertCountEquals(0)
        save("vr2-hero-empty-light.png")
    }

    @Test
    fun statusStripCellsCarryTheirDiscs() {
        val model = HomeStripPolicy.model(
            pendingCount = 2,
            feeBand = FeeBand.TYPICAL,
            feeChainName = "Ethereum",
            approvals = ApprovalsCheck.Result(
                unlimitedCount = 0, liveCount = 2, chainsChecked = 12,
                checkedAtMillis = System.currentTimeMillis(), complete = true,
            ),
            nowMillis = System.currentTimeMillis(),
        )
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.width(360.dp)) {
                    HomeStatusStrip(
                        model = model,
                        onTransactions = {},
                        onFees = {},
                        onApprovals = {},
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("2 pending").assertExists()
        rule.onNodeWithText("Network fee").assertExists()
        rule.onNodeWithText("None in checked pairs").assertExists()
        save("vr2-strip-discs-light.png")
    }

    @Test
    fun dataDetailsShowsTheByNetworkBreakdown() {
        rule.setContent {
            BawaWalletTheme {
                Surface {
                    DataDetailsContent(
                        accountShort = "0xF278…1cdb",
                        networksChecked = 12,
                        assetsListed = 5,
                        balancesText = "Just now",
                        feesText = "Typical · Ethereum",
                        approvalsText = "None in checked pairs",
                        pendingCount = 0,
                        allocationRows = listOf(
                            "Ethereum" to "$300.00 · 60.0%",
                            "Base" to "$100.00 · 20.0%",
                            "Bitcoin" to "$100.00 · 20.0%",
                        ),
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("By network").assertExists()
        rule.onNodeWithText("Ethereum").assertExists()
        rule.onNodeWithText("$300.00 · 60.0%").assertExists()
        rule.onNodeWithText("Bitcoin").assertExists()
        save("vr2-data-details-breakdown-light.png")
    }

    @Test
    fun dataDetailsWithoutRowsHasNoBreakdown() {
        rule.setContent {
            BawaWalletTheme {
                Surface {
                    DataDetailsContent(
                        accountShort = "0xF278…1cdb",
                        networksChecked = 12,
                        assetsListed = 0,
                        balancesText = "Not refreshed yet",
                        feesText = "Unavailable",
                        approvalsText = "Not checked",
                        pendingCount = 0,
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("By network").assertDoesNotExist()
    }
}
