package com.bawa.wallet.ui

import com.bawa.wallet.engine.SeedMaterial

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.WalletApplication
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.data.ContactAddressRecord
import com.bawa.wallet.data.ContactRecord
import com.bawa.wallet.engine.KeyEngine
import com.bawa.wallet.history.ContactHistory
import com.bawa.wallet.history.Direction
import com.bawa.wallet.history.FeedEntry
import com.bawa.wallet.history.HistoryItem
import com.bawa.wallet.positions.AaveAssetRow
import com.bawa.wallet.positions.AavePosition
import com.bawa.wallet.positions.LidoPosition
import com.bawa.wallet.positions.PositionsDeployments
import com.bawa.wallet.positions.PositionsSnapshot
import com.bawa.wallet.positions.ProtocolOutcome
import com.bawa.wallet.positions.UniPosition
import com.bawa.wallet.positions.UniPositions
import com.bawa.wallet.send.TxFinalityState
import com.bawa.wallet.ui.screens.ContactPageContent
import com.bawa.wallet.ui.screens.DefenseReportContent
import com.bawa.wallet.ui.screens.NonEvmScreen
import com.bawa.wallet.ui.screens.PositionsContent
import com.bawa.wallet.ui.screens.SolanaSections
import com.bawa.wallet.ui.screens.TxResultContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.BigInteger

/**
 * MK-4 evidence, COMPONENT HARNESS (labelled as such — these
 * captures prove the treated components/sections, not full
 * app flows; the shipped flows are covered by the B24 / G5 /
 * G28 / G29 / G4 suites, which remain the regression set):
 *
 *  · NonEvm casing: the BTC detail + send form render their
 *    SectionLabels as written ("Bitcoin", "Your BTC address",
 *    "Send Bitcoin") — the pre-uppercased literals are gone.
 *  · SolanaSections labels as written ("Staking", "Swap").
 *  · Defense rows render with the MK-4 icon placements
 *    (Swap/Clock/Users glyphs in the discs — visual evidence;
 *    the assertions pin the rows' titles and tags).
 *  · The result screen's PENDING medallion (Clock) and the
 *    CONFIRMED state render in both themes.
 *  · Positions renders with its money rows in the mono role
 *    (style-only; the assertions pin the figures' texts).
 *  · The contact page's activity rows render flat (the Card
 *    is retired; the amount texts are pinned as before).
 *
 * Captures land in the app's external files dir as
 * tourMK4/mk4-*.png names when the runner pulls them. One
 * setContent per method (the standing ui-test rule); themes
 * are split per method for the same reason.
 */
class MK4SectionsTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun vm() = WalletViewModel(
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
            as WalletApplication,
    )

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun btcItem() = WalletViewModel.NonEvmUi(
        kind = "BTC", name = "Bitcoin", symbol = "BTC",
        address = KeyEngine.btcAddress(SeedMaterial(mnemonic), 0),
        balanceRaw = BigInteger("250000"), decimals = 8,
        usdPrice = BigDecimal("97412.50"),
        usdValue = BigDecimal("243.53"),
    )

    private fun solItem() = WalletViewModel.NonEvmUi(
        kind = "SOL", name = "Solana", symbol = "SOL",
        address = KeyEngine.solAddress(SeedMaterial(mnemonic), 0),
        balanceRaw = BigInteger("1500000000"), decimals = 9,
        usdPrice = BigDecimal("212.40"),
        usdValue = BigDecimal("318.60"),
    )

    // ---------- NonEvm casing ----------

    @Test
    fun nonEvmBtcDetail_casingLight() {
        val vm = vm()
        val item = btcItem()
        rule.setContent {
            BawaWalletTheme(darkTheme = false) {
                NonEvmScreen(vm, item, onBack = {})
            }
        }
        // The name label renders as written; the chip beside the
        // QR carries the same word — two "Bitcoin" nodes, and no
        // all-caps rendering anywhere.
        assertEquals(
            2,
            rule.onAllNodesWithText("Bitcoin").fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            rule.onAllNodesWithText("BITCOIN").fetchSemanticsNodes().size,
        )
        rule.onNodeWithText("Your BTC address").assertIsDisplayed()
        assertEquals(
            0,
            rule.onAllNodesWithText("YOUR BTC ADDRESS").fetchSemanticsNodes().size,
        )
        save("mk4-nonevm-btc-light.png")
    }

    @Test
    fun nonEvmBtcForm_casingDark() {
        val vm = vm()
        val item = btcItem()
        rule.setContent {
            BawaWalletTheme(darkTheme = true) {
                NonEvmScreen(vm, item, onBack = {})
            }
        }
        rule.onNodeWithTag("nonevm-send-open").performScrollTo().performClick()
        rule.onNodeWithText("Send Bitcoin").assertIsDisplayed()
        assertEquals(
            0,
            rule.onAllNodesWithText("SEND BITCOIN").fetchSemanticsNodes().size,
        )
        save("mk4-nonevm-btc-dark.png")
    }

    @Test
    fun solanaSections_casingLight() {
        val vm = vm()
        val item = solItem()
        rule.setContent {
            BawaWalletTheme(darkTheme = false) {
                Surface(modifier = Modifier.size(360.dp, 1400.dp)) {
                    Column { SolanaSections(vm, item) }
                }
            }
        }
        rule.onNodeWithText("Staking").assertIsDisplayed()
        rule.onNodeWithText("Swap").assertIsDisplayed()
        assertEquals(
            0,
            rule.onAllNodesWithText("STAKING").fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            rule.onAllNodesWithText("SWAP").fetchSemanticsNodes().size,
        )
        save("mk4-solana-sections-light.png")
    }

    @Test
    fun solanaSections_casingDark() {
        val vm = vm()
        val item = solItem()
        rule.setContent {
            BawaWalletTheme(darkTheme = true) {
                Surface(modifier = Modifier.size(360.dp, 1400.dp)) {
                    Column { SolanaSections(vm, item) }
                }
            }
        }
        rule.onNodeWithText("Staking").assertIsDisplayed()
        rule.onNodeWithText("Swap").assertIsDisplayed()
        save("mk4-solana-sections-dark.png")
    }

    // ---------- Defense icon placements ----------

    private fun defenseRows() = DefensePolicy.rows(
        screeningOn = true,
        calldataOn = true,
        relationshipOn = true,
        ceilingPct = 30,
        gateSend = true,
        gateSwap = false,
        gateReveal = false,
        lastScreen = null,
        allowlistOn = true,
    )

    @Test
    fun defenseRows_renderLight() {
        rule.setContent {
            BawaWalletTheme(darkTheme = false) {
                Surface(modifier = Modifier.size(360.dp, 1400.dp)) {
                    DefenseReportContent(defenseRows())
                }
            }
        }
        rule.onNodeWithTag("defense-row-0").assertIsDisplayed()
        rule.onNodeWithText("Address & token checks").assertIsDisplayed()
        rule.onNodeWithText("Swap instruction check").assertIsDisplayed()
        rule.onNodeWithText("Sent before (EVM)").assertIsDisplayed()
        save("mk4-defense-light.png")
    }

    @Test
    fun defenseRows_renderDark() {
        rule.setContent {
            BawaWalletTheme(darkTheme = true) {
                Surface(modifier = Modifier.size(360.dp, 1400.dp)) {
                    DefenseReportContent(defenseRows())
                }
            }
        }
        rule.onNodeWithTag("defense-row-0").assertIsDisplayed()
        rule.onNodeWithText("Address & token checks").assertIsDisplayed()
        save("mk4-defense-dark.png")
    }

    // ---------- Result screen medallion ----------

    private fun resultContent(state: TxFinalityState, dark: Boolean) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.size(360.dp, 1400.dp)) {
                    TxResultContent(
                        state = state,
                        confirmations = if (state == TxFinalityState.PENDING) 0 else 3,
                        amountLabel = "Intended amount",
                        amountText = "0.25 ETH",
                        recipientLabel = "Recipient",
                        recipientText = "0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266",
                        networkText = "Base",
                        feeText = "0.00042 ETH",
                        txHash = "0x1234567890abcdef1234567890abcdef1234567890abcdef1234567890abcdef",
                        explorerUrl = "https://basescan.org/tx/0x1234567890abcdef1234567890abcdef1234567890abcdef1234567890abcdef",
                        startedText = "22:13:20 UTC",
                        onDone = {},
                    )
                }
            }
        }
    }

    @Test
    fun resultPending_medallionLight() {
        resultContent(TxFinalityState.PENDING, dark = false)
        rule.onNodeWithTag("tx-result-headline").assertIsDisplayed()
        save("mk4-result-pending-light.png")
    }

    @Test
    fun resultConfirmed_dark() {
        resultContent(TxFinalityState.CONFIRMED, dark = true)
        rule.onNodeWithTag("tx-result-headline").assertIsDisplayed()
        save("mk4-result-confirmed-dark.png")
    }

    // ---------- Positions mono rows ----------

    private fun aavePosition() = AavePosition(
        collateralUsd = BigDecimal("5000"),
        debtUsd = BigDecimal("1000"),
        healthFactorRaw = BigInteger("1830000000000000000"),
        hasDebt = true,
        assets = listOf(
            AaveAssetRow(
                contract = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48",
                symbol = "USDC",
                name = "USD Coin",
                decimals = 6,
                suppliedRaw = BigInteger("5000000000"),
                borrowedRaw = BigInteger.ZERO,
                suppliedUsd = BigDecimal("5000"),
                borrowedUsd = null,
                supplyRateRay = BigInteger("32100000000000000000000000"),
                borrowRateRay = BigInteger("50200000000000000000000000"),
                collateral = true,
            ),
        ),
        assetsKnown = true,
        claimable = emptyList(),
    )

    private fun fullSnapshot() = PositionsSnapshot(
        blockNumber = 21_000_000,
        readAtMillis = System.currentTimeMillis(),
        aave = ProtocolOutcome.Ok(aavePosition()),
        lido = ProtocolOutcome.Ok(
            LidoPosition(
                stEthRaw = BigInteger("2500000000000000000"),
                wstEthRaw = BigInteger.ZERO,
                stEthPerWstEthRaw = null,
                stEthUsd = BigDecimal("7500"),
                wstEthUsd = null,
            ),
        ),
        uniswap = ProtocolOutcome.Ok(
            UniPositions(
                positions = listOf(
                    UniPosition(
                        tokenId = BigInteger.valueOf(42),
                        token0Contract = "0xC02aaA39b223FE8D0A5C4F27eAD9083C756Cc2",
                        token1Contract = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48",
                        token0Symbol = "WETH",
                        token1Symbol = "USDC",
                        feeText = "0.3%",
                        hasLiquidity = true,
                        amount0Units = BigDecimal("0.05"),
                        amount1Units = BigDecimal("150"),
                        inRange = true,
                        owed0Units = BigDecimal.ZERO,
                        owed1Units = BigDecimal.ZERO,
                        usdValue = BigDecimal("250"),
                        unpriced = false,
                    ),
                ),
                truncated = false,
            ),
        ),
        trackedWrappers = listOf(PositionsDeployments.STETH.lowercase()),
    )

    private fun positions(dark: Boolean) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.size(360.dp, 1600.dp)) {
                    PositionsContent(
                        snapshot = fullSnapshot(),
                        loading = false,
                        hideBalances = false,
                        fiatDisplay = FiatDisplay.USD_ONLY,
                        onBack = {},
                        onRetry = {},
                    )
                }
            }
        }
    }

    @Test
    fun positions_renderLight() {
        positions(dark = false)
        rule.onNodeWithTag("positions-total").assertIsDisplayed()
        rule.onNodeWithText("$11750.00").assertIsDisplayed()
        save("mk4-positions-light.png")
    }

    @Test
    fun positions_renderDark() {
        positions(dark = true)
        rule.onNodeWithTag("positions-total").assertIsDisplayed()
        save("mk4-positions-dark.png")
    }

    // ---------- Contacts flat activity rows ----------

    private fun contactEntries() = listOf(
        FeedEntry(
            HistoryItem(
                chainId = 1, hash = "0xaaa", timestampMillis = 1730000000000,
                direction = Direction.OUT, counterparty = ADDR_A,
                valueRaw = "500000000000000000", feeWei = null, status = "ok",
                method = null, isTokenTransfer = false, tokenContract = null,
                tokenSymbol = null, tokenDecimals = null, pending = false,
            ),
            Chain.ETHEREUM, BigDecimal("1000"),
        ),
        FeedEntry(
            HistoryItem(
                chainId = 8453, hash = "0xbbb", timestampMillis = 1730100000000,
                direction = Direction.IN, counterparty = ADDR_B,
                valueRaw = "25000000", feeWei = null, status = "ok",
                method = null, isTokenTransfer = true,
                tokenContract = "0x833589fcd6edb6e08f4c7c32d4f71b54bda02913",
                tokenSymbol = "USDC", tokenDecimals = 6, pending = false,
            ),
            Chain.BASE, BigDecimal("25"),
        ),
    )

    private fun contactPage(dark: Boolean) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.size(360.dp, 1400.dp)) {
                    ContactPageContent(
                        contact = ContactRecord(
                            7, "Mom", "Family — prefers Base",
                            listOf(ContactAddressRecord(ADDR_A), ContactAddressRecord(ADDR_B, 8453)),
                        ),
                        entries = contactEntries(),
                        totals = ContactHistory.Totals(1, 1, 0, 1730100000000),
                        fiatCurrency = FiatCurrency.USD,
                        fxRate = BigDecimal.ONE,
                        onSend = {},
                        onShare = {},
                        onOpenEntry = {},
                        onEdit = {},
                        onBack = {},
                    )
                }
            }
        }
    }

    @Test
    fun contactPage_flatActivityRowsLight() {
        contactPage(dark = false)
        // The flattened rows carry the same texts as the Card
        // rows did (G28's pins, restated for the new grammar).
        rule.onNodeWithText("0.5 ETH", substring = true).assertIsDisplayed()
        rule.onNodeWithText("25 USDC", substring = true).assertIsDisplayed()
        save("mk4-contact-page-light.png")
    }

    @Test
    fun contactPage_flatActivityRowsDark() {
        contactPage(dark = true)
        rule.onNodeWithText("0.5 ETH", substring = true).assertIsDisplayed()
        save("mk4-contact-page-dark.png")
    }

    private companion object {
        const val ADDR_A = "0x1234567890abcdef1234567890abcdef12345678"
        const val ADDR_B = "0xabcdefabcdefabcdefabcdefabcdefabcdefabcd"
    }
}
