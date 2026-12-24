package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.bawa.wallet.send.ScreenLevel
import com.bawa.wallet.swap.ImpactLevel
import com.bawa.wallet.ui.screens.BackupContent
import com.bawa.wallet.ui.screens.DefenseToggleRow
import com.bawa.wallet.ui.screens.ImpactCeilingRow
import com.bawa.wallet.ui.screens.QuizContent
import com.bawa.wallet.ui.screens.ScamGateContent
import com.bawa.wallet.ui.screens.SendReviewContent
import com.bawa.wallet.ui.screens.SwapQuoteContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigInteger

/**
 * B19 evidence: the polished screens captured the way the app actually
 * renders them — inside a themed Surface at phone size, unlike the
 * B13–B18 content crops (no background, default content colour) that
 * made the tour look broken. Same fixture values as the B16/B17/B18
 * capture tests, so before/after is apples-to-apples.
 */
class B19ScreenCapturesTest {

    @get:Rule
    val rule = createComposeRule()

    private val words = listOf(
        "legal", "winner", "thank", "year", "wave", "sausage",
        "worth", "useful", "legal", "winner", "thank", "yellow",
        "voyage", "together", "obtain", "token", "rare", "horror",
        "glance", "profit", "yellow", "vibrant", "theory", "vintage",
    )

    private fun save(name: String) = saveRootCapture(rule, name)

    /** Phone-size themed surface, padded scrolling column — the app's real host shape. */
    private fun phone(content: @Composable () -> Unit) {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 780.dp)) {
                    Column(
                        modifier = Modifier.padding(16.dp).verticalScroll(rememberScrollState()),
                    ) { content() }
                }
            }
        }
    }

    @Test
    fun captureScamGate() {
        phone { ScamGateContent(surface = "send", onConfirm = {}) }
        save("b19-scam-gate.png")
    }

    @Test
    fun captureQuiz() {
        phone { QuizContent(words = words, onPassed = {}, onBack = {}) }
        save("b19-quiz.png")
    }

    @Test
    fun captureBackup() {
        phone { BackupContent(words = words, onContinue = {}) }
        save("b19-backup-concealed.png")
        // RP1F adaptation (recorded in branches/RP1F-create-flow-fix.md):
        // the reveal is a latched tap again (G31b's hold is
        // retired) — tap Reveal, capture, tap Hide to re-cover.
        rule.onNodeWithTag("backup-reveal").performClick()
        save("b19-backup-revealed.png")
        rule.onNodeWithTag("backup-hide").performClick()
        rule.waitForIdle()
    }

    @Test
    fun captureSendReview() {
        phone {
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
                tokenContractText = "This address is a token contract (USDC). " +
                    "Tokens and funds sent directly to a token contract's own address are usually lost permanently.",
                screenFailureText = "The token safety check could not be completed, so this token is UNSCREENED. " +
                    "A check that does not finish is treated as a failed check, not a passed one.",
                feeShareText = "High network fees: the fee is 5.6% of the amount you are sending.",
                defenseText = "Defense System: screening on · recipient history on",
            )
        }
        save("b19-send-review.png")
    }

    @Test
    fun captureQuoteCard() {
        phone {
            SwapQuoteContent(
                minReceivedText = "17.07 USDC",
                receiveText = "You receive ≈ 17.11 USDC",
                rateText = "1 ETH ≈ 1711.24 USDC",
                toolText = "Route: Fly · Target: 0x1231DEB6f5… (policy-checked)",
                routeText = "ETH ─[Integrator Fee]→ ETH ─[Fly]→ USDC",
                feeLines = listOf(
                    "LIFI Fixed Fee (0.25%) · 0.000025 ETH · ≈ $0.04 · included in the quote",
                    "Bridge fee · 0.10 USDC · ≈ $0.10 · paid on top of the amount",
                ),
                netText = "Net after network fee ≈ $17.02 · fee ≈ $0.05",
                impactText = "Price impact 34.0% — you'll lose ~$5.90 versus the market rate.",
                impactLevel = ImpactLevel.SEVERE,
                approvalText = "Approval: LI.FI Diamond — known spender · exact 0.01 ETH — never unlimited",
                freshnessText = "Quote fresh for 0:24",
                severeAck = false,
                onSevereAck = {},
                ceilingText = "Price impact 34.0% is above your ceiling of 30% — this swap is blocked. " +
                    "You can change the ceiling in Settings → Defense System.",
                defenseText = "Defense System: calldata verification on",
            )
        }
        save("b19-quote-card.png")
    }

    @Test
    fun captureDefenseSection() {
        phone {
            DefenseToggleRow(
                title = "Token & recipient screening",
                subtitle = "GoPlus safety screen on token sends and custom tokens.",
                checked = true, tag = "defense-screening", onChange = {},
            )
            DefenseToggleRow(
                title = "Calldata verification",
                subtitle = "Pre-sign check that swap calldata pays you and hides no approval.",
                checked = true, tag = "defense-calldata", onChange = {},
            )
            DefenseToggleRow(
                title = "Recipient history",
                subtitle = "Shows whether you have sent to a recipient before.",
                checked = true, tag = "defense-relationship", onChange = {},
            )
            ImpactCeilingRow(selected = 30, onSelect = {})
        }
        save("b19-defense.png")
    }
}
