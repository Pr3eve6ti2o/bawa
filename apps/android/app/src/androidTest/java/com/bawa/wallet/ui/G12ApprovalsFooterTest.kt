package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.bawa.wallet.approvals.ApprovalEntry
import com.bawa.wallet.approvals.TokenApprovalScan
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.market.ChartRange
import com.bawa.wallet.ui.screens.AssetDetailContent
import com.bawa.wallet.ui.screens.TokenApprovalsSheetContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.BigInteger

/**
 * G12: the token page's approvals footer — the first
 * applicable scan state in the position card, a read-only
 * sheet behind it, and no footer at all on a native asset.
 */
class G12ApprovalsFooterTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private val diamond = "0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE"

    private fun unlimitedEntry() = ApprovalEntry(
        chainId = 8453,
        tokenContract = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
        tokenName = "USD Coin",
        tokenSymbol = "USDC",
        tokenDecimals = 6,
        spender = diamond,
        spenderLabel = "LI.FI Diamond",
        allowance = BigInteger.ONE.shiftLeft(256) - BigInteger.ONE,
        unlimited = true,
    )

    private fun asset(contract: String?) = AssetRow(
        chain = Chain.BASE, token = null,
        symbol = if (contract == null) "ETH" else "USDC",
        name = if (contract == null) "Ethereum" else "USD Coin",
        contract = contract,
        rawBalance = BigInteger("1459500000"), decimals = 6,
        usdPrice = BigDecimal("1.00"), usdValue = BigDecimal("1459.50"),
    )

    private fun page(a: AssetRow, approvals: TokenApprovalsUi?) {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1400.dp)) {
                    AssetDetailContent(
                        asset = a,
                        history = emptyList(),
                        hideBalances = false,
                        stats = null,
                        points = emptyList(),
                        portfolioTotalUsd = BigDecimal("5850"),
                        range = ChartRange.H24,
                        loading = false,
                        onRange = {},
                        onBack = {},
                        onSend = {},
                        onReceive = {},
                        tokenApprovals = approvals,
                    )
                }
            }
        }
    }

    @Test
    fun unlimitedApprovalFooterNamesTheSpender() {
        val scan = TokenApprovalScan.Ok(observedSpenders = 3, active = listOf(unlimitedEntry()))
        page(
            asset("0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"),
            TokenApprovalsUi("8453:0x833589fcd6edb6e08f4c7c32d4f71b54bda02913", false, scan),
        )
        rule.onNodeWithTag("token-approvals-footer").assertIsDisplayed()
        rule.onNodeWithText("Unlimited approval: LI.FI Diamond").assertIsDisplayed()
        save("g12-footer-unlimited.png")
    }

    @Test
    fun noSpendersState() {
        page(
            asset("0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"),
            TokenApprovalsUi("k", false, TokenApprovalScan.Ok(0, emptyList())),
        )
        rule.onNodeWithText("No spenders tracked").assertIsDisplayed()
    }

    @Test
    fun unavailableState() {
        page(
            asset("0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"),
            TokenApprovalsUi("k", false, TokenApprovalScan.Failed),
        )
        rule.onNodeWithText("Approvals unavailable").assertIsDisplayed()
    }

    @Test
    fun nativeAssetHasNoFooter() {
        page(asset(null), TokenApprovalsUi("k", false, TokenApprovalScan.Ok(0, emptyList())))
        assertEquals(
            0,
            rule.onAllNodesWithTag("token-approvals-footer").fetchSemanticsNodes().size,
        )
    }

    @Test
    fun sheetListsSpendersReadOnly() {
        val scan = TokenApprovalScan.Ok(observedSpenders = 3, active = listOf(unlimitedEntry()))
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 800.dp)) {
                    TokenApprovalsSheetContent(scan = scan, symbol = "USDC", decimals = 6)
                }
            }
        }
        rule.onNodeWithText("LI.FI Diamond").assertIsDisplayed()
        // The full address is shown under the label — the sheet
        // is the evidence surface, nothing is truncated away.
        rule.onNodeWithText(diamond).assertIsDisplayed()
        rule.onNodeWithText("Unlimited").assertIsDisplayed()
        rule.onNodeWithText("3 spenders checked from this account's approval history.")
            .assertIsDisplayed()
        rule.onNodeWithText("To revoke an approval, use the Approvals manager. This page never signs.")
            .assertIsDisplayed()
        save("g12-approvals-sheet.png")
    }
}
