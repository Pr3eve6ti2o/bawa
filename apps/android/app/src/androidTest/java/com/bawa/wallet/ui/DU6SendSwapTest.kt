package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.bawa.wallet.data.AddressBookEntity
import com.bawa.wallet.send.FeeTier
import com.bawa.wallet.send.ScreenLevel
import com.bawa.wallet.swap.ImpactLevel
import com.bawa.wallet.ui.screens.HouseDetailsExpander
import com.bawa.wallet.ui.screens.SendContactChips
import com.bawa.wallet.ui.screens.SendFeeLine
import com.bawa.wallet.ui.screens.SendFeeSheet
import com.bawa.wallet.ui.screens.SendReviewContent
import com.bawa.wallet.ui.screens.SimulationState
import com.bawa.wallet.ui.screens.SwapQuoteBanners
import com.bawa.wallet.ui.screens.SwapQuoteDetails
import com.bawa.wallet.ui.screens.SwapQuoteFreshnessPill
import com.bawa.wallet.ui.screens.SwapQuoteMinReceived
import com.bawa.wallet.ui.screens.SwapQuoteReceiveLine
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigInteger

/**
 * DU-6: the Send + Swap presentation pass — the form's fee
 * line + fee sheet and contact chips, the review's verdict
 * row + Details fold, and the swap quote's surface banners,
 * summary line and details expander. The gate texts are
 * asserted verbatim where they live now (the frozen
 * attestation for the move is branches/DU-6-attestation-diff.txt).
 */
class DU6SendSwapTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) {
        // An open sheet adds a second root: capture the
        // topmost (the sheet itself).
        val roots = rule.onAllNodes(isRoot()).fetchSemanticsNodes()
        val bitmap = if (roots.size > 1) {
            rule.onAllNodes(isRoot())[roots.size - 1].captureToImage().asAndroidBitmap()
        } else {
            rule.onRoot().captureToImage().asAndroidBitmap()
        }
        val dir = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        FileOutputStream(File(dir, name)).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private val recipient = "0x3fC91A3afd70395Cd496C647d5a6CC9D4B2b7FAD"

    @Test
    fun feeLineShowsTheTierAndOpensTheSheet() {
        var lineClicked = false
        var selected: FeeTier? = null
        // VM-verification fix (recorded): createComposeRule
        // forbids a second setContent per test — the sheet
        // is composed conditionally in the ONE content block,
        // driven by snapshot state, exactly as the form hosts
        // it. "Standard" exists on both the line and the
        // sheet's selected row once the sheet is open, so the
        // in-sheet assertion keys on the tier row's tag.
        var showSheet by mutableStateOf(false)
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 700.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        SendFeeLine(
                            tier = FeeTier.NORMAL,
                            onClick = { lineClicked = true; showSheet = true },
                        )
                    }
                }
                if (showSheet) {
                    SendFeeSheet(
                        current = FeeTier.NORMAL,
                        onDismiss = { showSheet = false },
                        onSelect = { selected = it },
                    )
                }
            }
        }
        // R3: R1's line is "Network fee · Standard · about … est."
        rule.onNodeWithText("Network fee · Standard", substring = true)
            .assertIsDisplayed()
        rule.onNodeWithTag("send-fee-line").performClick()
        assertTrue(lineClicked)

        rule.waitUntil(timeoutMillis = 5_000) {
            try {
                rule.onNodeWithText("Slow · may get stuck").assertIsDisplayed()
                true
            } catch (e: AssertionError) {
                false
            }
        }
        rule.onNodeWithText("Paid to the network.").assertIsDisplayed()
        rule.onNodeWithTag("send-fee-tier-normal").assertIsDisplayed()
        rule.onNodeWithText("Fast · costs more").assertIsDisplayed()
        save("du6-fee-sheet-light.png")
        rule.onNodeWithTag("send-fee-tier-fast").performClick()
        assertEquals(FeeTier.FAST, selected)
    }

    @Test
    fun contactChipsFillTheRecipient() {
        var picked: AddressBookEntity? = null
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 300.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        SendContactChips(
                            entries = listOf(
                                AddressBookEntity(recipient.lowercase(), "Treasury"),
                            ),
                            onPick = { picked = it },
                        )
                    }
                }
            }
        }
        rule.onNodeWithText("Treasury").assertIsDisplayed()
        rule.onNodeWithText("Treasury").performClick()
        assertEquals(recipient.lowercase(), picked?.address)
        save("du6-contact-chips-light.png")
    }

    private fun review(dark: Boolean = false) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.size(360.dp, 800.dp)) {
                    // R3: the real review scrolls; the fixture
                    // does too, so fold asserts scroll instead
                    // of weakening to existence.
                    Column(
                        modifier = Modifier.padding(16.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        SendReviewContent(
                            recipient = recipient,
                            amountText = "0.5000 ETH",
                            amountUsdText = "$1,542.33",
                            chainName = "Base",
                            chainId = 8453,
                            feeText = "0.00042 ETH · ≈ $1.29",
                            totalText = "0.50042 ETH · ≈ $1,543.62",
                            relationshipText = "First time sending to this address.",
                            relationshipLevel = ScreenLevel.CAUTION,
                            screen = null,
                            nonce = BigInteger.valueOf(7),
                            simulation = SimulationState.Available(BigInteger("21000")),
                        )
                    }
                }
            }
        }
    }

    @Test
    fun reviewVerdictRowAndDetailsFoldLight() {
        review()
        // The verdict is on the surface; the technical
        // lines (nonce included) are folded.
        rule.onNodeWithTag("simulation-card").assertIsDisplayed()
        rule.onNodeWithText("— did not revert").assertIsDisplayed()
        assertEquals(
            0,
            rule.onAllNodesWithText("Nonce").fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            rule.onAllNodesWithText("A simulation is not a guarantee.")
                .fetchSemanticsNodes().size,
        )
        save("du6-send-review-light.png")
        rule.onNodeWithTag("send-review-details").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Nonce").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("7").assertIsDisplayed()
        rule.onNodeWithText(
"Checked locally before this review — it did not fail.",
        ).performScrollTo().assertIsDisplayed()
        // AUD-014 adaptation: the row now reads "Gas limit" —
        // the figure was always the intent's limit, mislabelled.
        rule.onNodeWithText("Gas limit").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("21000").assertIsDisplayed()
        rule.onNodeWithText("A simulation is not a guarantee.").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun reviewVerdictRowDark() {
        review(dark = true)
        rule.onNodeWithTag("simulation-card").assertIsDisplayed()
        rule.onNodeWithText("— did not revert").assertIsDisplayed()
        save("du6-send-review-dark.png")
    }

    private fun quoteRegion(dark: Boolean = false) {
        // The exact composition SwapScreen renders for a
        // held quote. DU-6: banners -> summary -> details
        // fold. BF4: banners -> minimum + freshness on the
        // surface -> details fold (the summary line retired;
        // its rate/fee figures are the details' own lines).
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.size(360.dp, 1400.dp)) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SwapQuoteBanners(
                            impactText = "Price impact 6.0% — you'll lose ~$12.00 versus the market rate.",
                            impactLevel = ImpactLevel.WARN,
                            ceilingText = null,
                            feeShareText = null,
                            severeAck = false,
                            onSevereAck = {},
                        )
                        SwapQuoteMinReceived("2,029.90 USDC")
                        SwapQuoteFreshnessPill("Quote fresh for 0:24")
                        HouseDetailsExpander(testTag = "swap-quote-details") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                SwapQuoteReceiveLine("You receive ≈ 2,040.12 USDC")
                                SwapQuoteDetails(
                                    minReceivedText = "2,029.90 USDC",
                                    rateText = "1 ETH ≈ 2,040.12 USDC",
                                    toolText = "Route: LI.FI · Target: 0x1231DEB6f5… (policy-checked)",
                                    routeText = null,
                                    feeLines = emptyList(),
                                    netText = "Net after network fee ≈ $2,038.90 · fee ≈ $1.20",
                                    approvalText = "Approval: LI.FI Diamond — known spender · exact 1 ETH — never unlimited",
                                    slippageText = "Slippage tolerance: Auto (0.5%)",
                                    defenseText = "Defense System: calldata verification on",
                                    freshnessText = "Quote fresh for 0:24",
                                    includeMinReceived = false,
                                    includeFreshness = false,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    fun quoteSurfaceAndDetailsFoldLight() {
        quoteRegion()
        // The banner is on the surface. BF4 (adaptation,
        // recorded in branches/BF4-swap.md): the surface
        // carries the minimum-received block + the freshness
        // line; the DU-6 summary line is retired and the
        // card's other rows stay folded.
        rule.onNodeWithText(
            "Price impact 6.0% — you'll lose ~$12.00 versus the market rate.",
        ).assertIsDisplayed()
        assertEquals(
            0,
            rule.onAllNodesWithText("1 ETH ≈ 2,040.12 USDC · Fee ≈ $1.20")
                .fetchSemanticsNodes().size,
        )
        rule.onNodeWithText(
            "Minimum received",
            substring = true,
            ignoreCase = true,
        ).assertIsDisplayed()
        rule.onNodeWithText("2,029.90 USDC").assertIsDisplayed()
        rule.onNodeWithText("Quote fresh for 0:24").assertIsDisplayed()
        assertEquals(
            0,
            rule.onAllNodesWithText("You receive ≈ 2,040.12 USDC")
                .fetchSemanticsNodes().size,
        )
        save("du6-swap-quote-light.png")
        rule.onNodeWithTag("swap-quote-details").performClick()
        // VM-verification fix (recorded): "Minimum received"
        // is a SectionLabel — its semantics text is stored
        // UPPERCASED, so the case-sensitive matcher found no
        // node at all (assertIsDisplayed then reports "not
        // displayed"). ignoreCase = true is the established
        // SectionLabel assertion form; the waitUntil keeps
        // the sheet-settle robustness for the fold's last row.
        rule.waitUntil(timeoutMillis = 5_000) {
            try {
                rule.onNodeWithText(
                    "Minimum received",
                    substring = true,
                    ignoreCase = true,
                ).assertIsDisplayed()
                true
            } catch (e: AssertionError) {
                false
            }
        }
        rule.onNodeWithText("You receive ≈ 2,040.12 USDC").assertIsDisplayed()
        // BF4: the retired summary line's rate is the
        // details' own rate line, verbatim.
        rule.onNodeWithText("1 ETH ≈ 2,040.12 USDC").assertIsDisplayed()
        rule.onNodeWithText(
            "Minimum received",
            substring = true,
            ignoreCase = true,
        ).assertIsDisplayed()
        rule.onNodeWithText("2,029.90 USDC").assertIsDisplayed()
        rule.onNodeWithText("Slippage tolerance: Auto (0.5%)").assertIsDisplayed()
        rule.onNodeWithText("Quote fresh for 0:24").assertIsDisplayed()
    }

    @Test
    fun quoteSurfaceDark() {
        quoteRegion(dark = true)
        // BF4: minimum + freshness on the surface (dark).
        rule.onNodeWithText("2,029.90 USDC").assertIsDisplayed()
        rule.onNodeWithText("Quote fresh for 0:24").assertIsDisplayed()
        save("du6-swap-quote-dark.png")
    }
}
