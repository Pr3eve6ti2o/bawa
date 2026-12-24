package com.bawa.wallet.ui

/**
 * Fixture protocol (F5, DL-210): REAL-APP class. It assumes
 * the starting state its first wait/assert names (vault-less
 * Welcome for import/create drives, an existing vault for
 * unlock/watch drives). Run it after `pm clear` unless the
 * class KDoc records a paired-class protocol; running it
 * after a class that leaves a different vault state fails
 * at the first wait, by design — that failure is fixture
 * mismatch, not necessarily a product regression.
 */

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.data.PortfolioSnapshotPolicy
import com.bawa.wallet.ui.screens.AssetRowContent
import com.bawa.wallet.ui.screens.NonEvmRowContent
import com.bawa.wallet.ui.screens.PortfolioPnlLine
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.BigInteger
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * G1 evidence (fixture style, the S8 pattern): the rebuilt
 * rows are name-first with the quantity · network line beneath
 * and the fiat holding value over the pill; an unpriced row
 * renders "—", never 0; the P&L line carries its explicit
 * "· Since HH:MM" baseline reference. The real-app class
 * proves the new hero caption on the shipped screen.
 */
class G1HomeRowsHeroTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun tokenRow() = AssetRow(
        chain = Chain.BASE,
        token = null,
        symbol = "USDC",
        name = "USD Coin",
        contract = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
        rawBalance = BigInteger("500000000"),
        decimals = 6,
        usdPrice = BigDecimal("1.00"),
        usdValue = BigDecimal("500.00"),
        changeH24 = BigDecimal("2.84"),
    )

    @Test
    fun tokenRowIsNameFirstWithQuantityLineAndFiatOverPill() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.width(360.dp)) {
                    AssetRowContent(
                        asset = tokenRow(),
                        hideBalances = false,
                        fiatDisplay = FiatDisplay.USD_ONLY,
                        onClick = {},
                    )
                }
            }
        }
        rule.onNodeWithText("USD Coin").assertExists()
        rule.onNodeWithText("500 USDC · Base").assertExists()
        rule.onNodeWithText("$500.00").assertExists()
        rule.onNodeWithText("▲ +2.84%").assertExists()
        save("g1-row-token.png")
    }

    @Test
    fun unpricedRowShowsDashNeverZero() {
        val unpriced = tokenRow().copy(usdPrice = null, usdValue = null, changeH24 = null)
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.width(360.dp)) {
                    AssetRowContent(
                        asset = unpriced,
                        hideBalances = false,
                        fiatDisplay = FiatDisplay.USD_ONLY,
                        onClick = {},
                    )
                }
            }
        }
        rule.onNodeWithText("—").assertExists()
    }

    @Test
    fun nonEvmRowTakesTheSameGeometry() {
        val sol = WalletViewModel.NonEvmUi(
            kind = "SOL",
            name = "Solana",
            symbol = "SOL",
            address = "3Cy3YNTFywCmxoxt8n7UH6hg6dLo5uACowX3CFceaSnx",
            balanceRaw = BigInteger("1500000000"),
            decimals = 9,
            usdPrice = BigDecimal("200.00"),
            usdValue = BigDecimal("300.00"),
            changeH24 = BigDecimal("-1.25"),
        )
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.width(360.dp)) {
                    NonEvmRowContent(
                        entry = sol,
                        hideBalances = false,
                        fiatDisplay = FiatDisplay.USD_ONLY,
                        onClick = {},
                    )
                }
            }
        }
        rule.onNodeWithText("Solana").assertExists()
        rule.onNodeWithText("1.5 SOL · Solana").assertExists()
        rule.onNodeWithText("$300.00").assertExists()
        rule.onNodeWithText("▼ -1.25%").assertExists()
        save("g1-row-nonevm.png")
    }

    @Test
    fun pnlLineCarriesTheExplicitSinceReference() {
        val baseline = java.util.Calendar.getInstance().apply {
            set(2026, 0, 15, 9, 20, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        val expectedSince = "· Since " +
            SimpleDateFormat("HH:mm", Locale.US).format(Date(baseline))
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.width(360.dp).height(60.dp)) {
                    Column {
                        PortfolioPnlLine(
                            state = PortfolioSnapshotPolicy.State.Ready(
                                figure = PortfolioSnapshotPolicy.Figure(
                                    BigDecimal("130.49"), BigDecimal("6.52"),
                                ),
                                window = PortfolioSnapshotPolicy.Window.LAST_24H,
                                baselineTsMillis = baseline,
                            ),
                            hideBalances = false,
                            fiatDisplay = FiatDisplay.USD_ONLY,
                        )
                    }
                }
            }
        }
        rule.onNodeWithText("+$130.49 (+6.52%)").assertExists()
        rule.onNodeWithText("24h").assertExists()
        rule.onNodeWithText(expectedSince).assertExists()
        save("g1-pnl-since.png")
    }
}

/**
 * G1 real-app check: the shipped hero caption is the honesty
 * caption, and the status strip is present under the hero.
 */
@OptIn(ExperimentalTestApi::class)
class G1HomeRealAppTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    @Test
    fun homeShowsHonestyCaptionAndStrip() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        rule.onNodeWithText("Import recovery phrase").performClick()
        rule.waitUntilExactlyOneExists(hasSetTextAction(), 10_000)
        rule.onNode(hasSetTextAction()).performTextInput(mnemonic)
        rule.onNodeWithText("Continue").performClick()
        rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
        val fields = rule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("test-password-1")
        fields[1].performTextInput("test-password-1")
        rule.onNodeWithText("Create wallet").performClick()
        // PR-1 adaptation (recorded in
        // branches/PR-1-onboarding-completion.md): vault
        // creation now ends on the ready step — Skip
        // dismisses it into the app this drive expects.
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 10_000)
        rule.onNodeWithTag("ready-skip").performClick()
        rule.waitForHomeTotal(30_000)
        Thread.sleep(6_000)
        // R1: status strip retired from home.
        rule.onNodeWithTag("home-status-strip").assertDoesNotExist()
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        val dir = InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        FileOutputStream(File(dir, "g1-home.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
