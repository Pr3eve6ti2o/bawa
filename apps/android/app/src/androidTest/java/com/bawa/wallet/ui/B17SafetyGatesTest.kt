package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.bawa.wallet.send.ScreenLevel
import com.bawa.wallet.swap.ImpactLevel
import com.bawa.wallet.ui.screens.DefenseToggleRow
import com.bawa.wallet.ui.screens.ScamGateContent
import com.bawa.wallet.ui.screens.SendReviewContent
import com.bawa.wallet.ui.screens.SwapQuoteContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigInteger
import java.util.concurrent.atomic.AtomicInteger

/**
 * B17 evidence: captures the real gate compositions — the send review
 * with a token-contract recipient + permanently-failed screen +
 * fee-share warning all stacked, the FORBIDDEN price-impact swap card
 * (no override checkbox), the first-use scam gate, and the Defense
 * System settings rows.
 *
 * JOB5-WAVE3J2 (F-02): strengthened in place — every drive now also
 * ASSERTS the gate state it captures, mirroring the asserted
 * successors in this tree (BF1/BF2 for the review + Defense shapes,
 * G14 for acknowledgement-gated enablement, G21 for
 * blocked-with-no-approve, VU6 for a locked confirm affordance).
 * Nothing was removed: the fixtures, drives and PNG captures are
 * byte-for-byte the originals, and each save still happens at the
 * original point in the drive (assertions that change state —
 * expanding details, ticking acknowledgements, toggling a Defense
 * row — run AFTER the capture, so the evidence PNGs are unchanged).
 * Where a fixture cannot reach a state, the strongest reachable
 * invariant is asserted and the gap is recorded in
 * deep-level/JOB5-WAVE3J2.md.
 */
class B17SafetyGatesTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun absent(text: String, substring: Boolean = false) {
        assertEquals(
            "expected no node with text '$text'",
            0,
            rule.onAllNodesWithText(text, substring = substring)
                .fetchSemanticsNodes().size,
        )
    }

    private val tokenContractText = "This address is a token contract (USDC). " +
        "Tokens and funds sent directly to a token contract's own address are usually lost permanently."
    private val screenFailureText = "The token safety check could not be completed, so this token is UNSCREENED. " +
        "A check that does not finish is treated as a failed check, not a passed one."
    private val feeShareText = "High network fees: the fee is 5.6% of the amount you are sending."
    private val sendDefenseText = "Defense System: screening on · recipient history on"
    private val impactText = "Price impact 52.3% — this swap is BLOCKED. At 50% or more you would lose over half " +
        "the value to the rate. There is no override for this."

    @Test
    fun captureSendReviewWithAllGates() {
        // Stateful ack host (G14's pattern): the two B17 ack gates
        // start unticked, and ticking one must actually flip it —
        // the review's Confirm CTA itself lives in SendScreen, not
        // in this content composition, so the reachable invariant
        // asserted here is: both gate callouts on the surface, both
        // acks present and OFF, and no confirm affordance of any
        // kind inside the review content (see JOB5-WAVE3J2.md).
        var tokenAck by mutableStateOf(false)
        var screenAck by mutableStateOf(false)
        rule.setContent {
            BawaWalletTheme {
                Column(
                    modifier = Modifier.padding(16.dp).verticalScroll(rememberScrollState()),
                ) {
                    SendReviewContent(
                        recipient = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
                        amountText = "25.00 USDC",
                        amountUsdText = "$25.00",
                        chainName = "Base",
                        chainId = 8453,
                        feeText = "0.00042 ETH · ≈ $1.40 · incl. L1 data fee 0.00001 ETH",
                        totalText = null,
                        relationshipText = "First time sending to this address.",
                        relationshipLevel = ScreenLevel.CAUTION,
                        screen = null,
                        nonce = BigInteger.valueOf(7),
                        tokenContractText = tokenContractText,
                        tokenAck = tokenAck,
                        onTokenAck = { tokenAck = it },
                        screenFailureText = screenFailureText,
                        screenAck = screenAck,
                        onScreenAck = { screenAck = it },
                        feeShareText = feeShareText,
                        defenseText = sendDefenseText,
                    )
                }
            }
        }
        // The essentials and both gate callouts are on the surface.
        rule.onNodeWithText("You send 25.00 USDC").assertIsDisplayed()
        rule.onNodeWithTag("address-block").assertIsDisplayed()
        rule.onNodeWithText("First time sending to this address.").assertIsDisplayed()
        rule.onNodeWithText("Network fee (max)").assertIsDisplayed()
        rule.onNodeWithText(tokenContractText).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(screenFailureText).performScrollTo().assertIsDisplayed()
        // Both acknowledgement gates exist and start OFF.
        rule.onNodeWithText(
            "I understand this address is a token contract and funds sent to it may be lost.",
        ).assertExists()
        rule.onNodeWithText(
            "I understand this token could not be safety-checked and want to continue.",
        ).assertExists()
        rule.onNodeWithTag("token-contract-ack").assertIsOff()
        rule.onNodeWithTag("screen-failure-ack").assertIsOff()
        // No confirm affordance inside the review content at all:
        // nothing labelled Confirm, and no swipe-to-confirm track —
        // the (gate-bound) CTA is SendScreen's, outside this fixture.
        absent("Confirm", substring = true)
        rule.onNodeWithTag("send-swipe-confirm").assertDoesNotExist()
        // BF1's fold discipline: the fee-share callout and the
        // Defense line are NOT on the surface — they live in the
        // Details expander, verbatim, one tap away.
        absent(feeShareText)
        absent(sendDefenseText)
        save("b17-send-review-gates.png")
        // One tap on Details: both folded lines appear verbatim.
        rule.onNodeWithTag("send-review-details").performClick()
        rule.waitForIdle()
        rule.onNodeWithText(feeShareText).assertIsDisplayed()
        rule.onNodeWithText(sendDefenseText).assertIsDisplayed()
        // The ack gates actually wire: ticking each flips its state.
        rule.onNodeWithTag("token-contract-ack").performScrollTo().performClick()
        rule.onNodeWithTag("token-contract-ack").assertIsOn()
        assertTrue(tokenAck)
        rule.onNodeWithTag("screen-failure-ack").performScrollTo().performClick()
        rule.onNodeWithTag("screen-failure-ack").assertIsOn()
        assertTrue(screenAck)
    }

    @Test
    fun captureForbiddenSwap() {
        rule.setContent {
            BawaWalletTheme {
                Column(
                    modifier = Modifier.padding(16.dp).verticalScroll(rememberScrollState()),
                ) {
                    SwapQuoteContent(
                        minReceivedText = "0.41 WOW",
                        receiveText = "You receive ≈ 0.44 WOW",
                        rateText = "1 ETH ≈ 0.00015 WOW",
                        toolText = "Route: lifi · Target: 0x1231DEB6f5… (allowlist-checked)",
                        netText = "Net after network fee ≈ $48.10 · fee ≈ $1.90",
                        impactText = impactText,
                        impactLevel = ImpactLevel.FORBIDDEN,
                        approvalText = null,
                        freshnessText = "Quote fresh for 0:27",
                        severeAck = false,
                        onSevereAck = {},
                        defenseText = "Defense System: calldata verification on",
                    )
                }
            }
        }
        // The blocked banner is on the surface, verbatim (G21's
        // blocked-state shape: the block is present and named).
        rule.onNodeWithText("You receive ≈ 0.44 WOW").assertIsDisplayed()
        rule.onNodeWithText(impactText).assertIsDisplayed()
        // FORBIDDEN exposes NO override: the SEVERE acknowledgement
        // ("I understand this price impact…") is not composed at
        // this level, and the card carries no confirm affordance —
        // no Confirm-labelled node and no swap swipe track (VU6:
        // a blocked review's confirm stays locked/absent, never
        // an enabled bypass).
        absent("I understand this price impact and want to continue.")
        absent("Confirm", substring = true)
        rule.onNodeWithTag("swap-swipe-confirm").assertDoesNotExist()
        save("b17-forbidden-swap.png")
        // The card's closing figures still render under the block.
        rule.onNodeWithText("Minimum received").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("0.41 WOW").assertIsDisplayed()
        rule.onNodeWithText("Defense System: calldata verification on").assertExists()
    }

    @Test
    fun captureScamGate() {
        val confirms = AtomicInteger(0)
        rule.setContent {
            BawaWalletTheme {
                Column(modifier = Modifier.padding(16.dp)) {
                    ScamGateContent(surface = "send", onConfirm = { confirms.incrementAndGet() })
                }
            }
        }
        // The gate's block state is present: title, the three
        // warning bullets and the agreement row (G14's shape —
        // the gate renders and its confirm starts gated).
        rule.onNodeWithText("Before your first send").assertIsDisplayed()
        rule.onNodeWithText(
            "Bawa wallet will never give financial advice, contact you about investments, or ask for your recovery phrase.",
        ).assertIsDisplayed()
        rule.onNodeWithText(
            "Cryptocurrency transactions are irreversible. A sent transaction cannot be cancelled, refunded, or reversed by anyone.",
        ).assertIsDisplayed()
        rule.onNodeWithText(
            "Do not send money to people or organizations you do not know. If someone is pressuring you to send quickly, stop — that is how scams work.",
        ).assertIsDisplayed()
        rule.onNodeWithText("I understand and agree to the terms").assertIsDisplayed()
        rule.onNodeWithText("Tick to continue").assertIsDisplayed() // R1 blocker label
        // Unticked: the checkbox is OFF and Confirm is DISABLED —
        // the gate cannot be passed without the agreement.
        rule.onNodeWithTag("scam-gate-checkbox").assertIsOff()
        rule.onNodeWithTag("scam-gate-confirm").assertIsNotEnabled()
        save("b17-scam-gate.png")
        // Tick the agreement: Confirm arms, and only then does
        // tapping it fire onConfirm — exactly once.
        rule.onNodeWithTag("scam-gate-checkbox").performClick()
        rule.onNodeWithTag("scam-gate-checkbox").assertIsOn()
        rule.onNodeWithTag("scam-gate-confirm").assertIsEnabled()
        assertEquals(0, confirms.get())
        rule.onNodeWithTag("scam-gate-confirm").performClick()
        assertEquals(1, confirms.get())
    }

    @Test
    fun captureDefenseRows() {
        // Stateful host (BF2's discipline: assert the rendered
        // states, not just the pixels): screening ON, calldata
        // ON, relationship OFF — the fixture's expected states.
        var screening by mutableStateOf(true)
        var calldata by mutableStateOf(true)
        var relationship by mutableStateOf(false)
        rule.setContent {
            BawaWalletTheme {
                Column(modifier = Modifier.padding(16.dp)) {
                    DefenseToggleRow(
                        title = "Token & recipient screening",
                        subtitle = "GoPlus safety screen on token sends and custom tokens.",
                        checked = screening, tag = "defense-screening", onChange = { screening = it },
                    )
                    DefenseToggleRow(
                        title = "Calldata verification",
                        subtitle = "Pre-sign check that swap calldata pays you and hides no approval.",
                        checked = calldata, tag = "defense-calldata", onChange = { calldata = it },
                    )
                    DefenseToggleRow(
                        title = "Recipient history",
                        subtitle = "Shows whether you have sent to a recipient before.",
                        checked = relationship, tag = "defense-relationship", onChange = { relationship = it },
                    )
                }
            }
        }
        // Every row renders its title + subtitle…
        rule.onNodeWithText("Token & recipient screening").assertIsDisplayed()
        rule.onNodeWithText("GoPlus safety screen on token sends and custom tokens.").assertExists()
        rule.onNodeWithText("Calldata verification").assertIsDisplayed()
        rule.onNodeWithText("Pre-sign check that swap calldata pays you and hides no approval.").assertExists()
        rule.onNodeWithText("Recipient history").assertIsDisplayed()
        rule.onNodeWithText("Shows whether you have sent to a recipient before.").assertExists()
        // …and its expected switch state: ON, ON, OFF.
        rule.onNodeWithTag("defense-screening").assertIsOn()
        rule.onNodeWithTag("defense-calldata").assertIsOn()
        rule.onNodeWithTag("defense-relationship").assertIsOff()
        save("b17-defense-rows.png")
        // The rows actually wire: toggling the OFF row turns it
        // ON, toggling an ON row turns it OFF.
        rule.onNodeWithTag("defense-relationship").performClick()
        rule.onNodeWithTag("defense-relationship").assertIsOn()
        assertTrue(relationship)
        rule.onNodeWithTag("defense-screening").performClick()
        rule.onNodeWithTag("defense-screening").assertIsOff()
        assertTrue(!screening)
    }
}
