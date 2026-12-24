package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.data.PortfolioSnapshotPolicy
import com.bawa.wallet.ui.screens.AssetRowContent
import com.bawa.wallet.ui.screens.PortfolioPnlLine
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.BigInteger

/**
 * V2 evidence: animated numbers settle exactly. A still
 * capture cannot prove motion — the JVM policy tests pin the
 * tween decision (first value snaps, masked/reduced snap,
 * subject change snaps, real change tweens) and V1's captures
 * prove the motion system on this device; what these tests
 * prove is the contract that matters for correctness:
 *
 * - the first real value is shown exactly, immediately (no
 *   count-up from a fabricated zero);
 * - after a value change, once the test clock has run the
 *   finite tween out, the rendered text is the final figure
 *   formatted by the production formatter — byte-identical to
 *   what the pre-V2 static text showed;
 * - while S1-masked, the mask renders and the figure never
 *   appears (no leak through frames), and unmasking shows the
 *   current figure, not a stale one.
 *
 * The production surfaces are exercised directly where they
 * are fixture-testable (AssetRowContent, PortfolioPnlLine);
 * the hero total itself is the same helper + formatter over
 * the combined value, covered by the harness test.
 */
class V2AnimatedNumbersTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    /** The hero's shape: helper over a value, S2 formatter. */
    @Composable
    private fun AnimatedFigure(target: MutableState<BigDecimal?>, masked: MutableState<Boolean>) {
        val animated = rememberAnimatedValue(
            target.value,
            subjectKey = "account",
            masked = masked.value,
        ) ?: target.value
        Text(
            if (masked.value) {
                BalancePrivacy.MASK
            } else {
                animated?.let { FiatMoney.formatAmount(it, FiatCurrency.USD, BigDecimal.ONE) } ?: "—"
            },
        )
    }

    @Test
    fun figureTweensAndSettlesExactlyOnTheNewValue() {
        val target = mutableStateOf<BigDecimal?>(BigDecimal("1000"))
        val masked = mutableStateOf(false)
        rule.setContent {
            BawaWalletTheme {
                Surface {
                    AnimatedFigure(target, masked)
                }
            }
        }
        // First appearance: the real value, exactly — no
        // count-up from zero ever renders.
        rule.onNodeWithText("$1000.00").assertExists()
        target.value = BigDecimal("2130.49")
        rule.waitForIdle()
        // Settled: byte-identical to the static formatter.
        rule.onNodeWithText("$2130.49").assertExists()
        rule.onNodeWithText("$1000.00").assertDoesNotExist()
        // A settled frame — labelled as such in the branch
        // file; motion itself is proven by the policy tests
        // plus V1's on-device motion evidence, not by a still.
        save("v2-animated-numbers.png")
    }

    @Test
    fun maskedFigureNeverShowsAndUnmaskShowsTheCurrentValue() {
        val target = mutableStateOf<BigDecimal?>(BigDecimal("500"))
        val masked = mutableStateOf(false)
        rule.setContent {
            BawaWalletTheme {
                Surface {
                    AnimatedFigure(target, masked)
                }
            }
        }
        rule.onNodeWithText("$500.00").assertExists()
        masked.value = true
        rule.waitForIdle()
        rule.onNodeWithText(BalancePrivacy.MASK).assertExists()
        rule.onNodeWithText("$500.00").assertDoesNotExist()
        // A refresh lands while masked: still only the mask —
        // no frame of the tween may leak the new figure.
        target.value = BigDecimal("750")
        rule.waitForIdle()
        rule.onNodeWithText(BalancePrivacy.MASK).assertExists()
        rule.onNodeWithText("$750.00").assertDoesNotExist()
        // Unmasking shows the CURRENT figure (the helper
        // tracked it silently), exactly formatted.
        masked.value = false
        rule.waitForIdle()
        rule.onNodeWithText("$750.00").assertExists()
    }

    private fun ethRow(rawBalance: String, usdValue: String) = AssetRow(
        chain = Chain.BASE,
        token = null,
        symbol = "ETH",
        name = "Ethereum",
        contract = null,
        rawBalance = BigInteger(rawBalance),
        decimals = 18,
        usdPrice = BigDecimal("1711.24"),
        usdValue = BigDecimal(usdValue),
        changeH24 = null,
    )

    @Test
    fun assetRowSettlesOnRefreshedBalanceAndFiat() {
        val row = mutableStateOf(ethRow("1245000000000000000", "2130.49"))
        rule.setContent {
            BawaWalletTheme {
                Surface {
                    AssetRowContent(
                        asset = row.value,
                        hideBalances = false,
                        fiatDisplay = FiatDisplay.USD_ONLY,
                        onClick = {},
                    )
                }
            }
        }
        rule.onNodeWithText("1.245 ETH · Base").assertExists()
        rule.onNodeWithText("$2130.49").assertExists()
        // A refresh lands: both figures tween and settle on
        // the new values, formatted exactly as the static row
        // formatted them.
        row.value = ethRow("2500000000000000000", "4275.00")
        rule.waitForIdle()
        rule.onNodeWithText("2.5 ETH · Base").assertExists()
        rule.onNodeWithText("$4275.00").assertExists()
        rule.onNodeWithText("1.245 ETH · Base").assertDoesNotExist()
    }

    /** Baseline $2,000 a day ago; the figure for [current]. */
    private fun readyState(current: String): PortfolioSnapshotPolicy.State {
        val now = System.currentTimeMillis()
        val baseline = PortfolioSnapshotPolicy.SnapshotPoint(
            now - 24L * 60 * 60 * 1000, BigDecimal("2000"),
        )
        return PortfolioSnapshotPolicy.State.Ready(
            figure = PortfolioSnapshotPolicy.figure(BigDecimal(current), baseline),
            window = PortfolioSnapshotPolicy.windowFor(baseline.tsMillis, now),
            baselineTsMillis = baseline.tsMillis,
        )
    }

    @Test
    fun pnlLineSettlesOnTheNewFigure() {
        val state = mutableStateOf(readyState("2130.49"))
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.padding(16.dp)) {
                    Column {
                        PortfolioPnlLine(
                            state = state.value,
                            hideBalances = false,
                            fiatDisplay = FiatDisplay.USD_ONLY,
                            subjectKey = "account",
                        )
                    }
                }
            }
        }
        rule.onNodeWithText("+$130.49 (+6.52%)").assertExists()
        // The next refresh moves the figure (and fires the
        // change flash — background only, no text impact);
        // after the clock runs out, the line reads exactly
        // the new figure.
        state.value = readyState("1900")
        rule.waitForIdle()
        rule.onNodeWithText("-$100.00 (-5.00%)").assertExists()
        rule.onNodeWithText("+$130.49 (+6.52%)").assertDoesNotExist()
    }
}
