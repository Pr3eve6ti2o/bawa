package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.bawa.wallet.approvals.ApprovalEntry
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.history.Direction
import com.bawa.wallet.history.HistoryItem
import com.bawa.wallet.ui.screens.ApprovalsContent
import com.bawa.wallet.ui.screens.AssetDetailContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.approvals.ApprovalsService
import com.bawa.wallet.tokens.TokenRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger


// F5 (DL-209): split from B23HistoryApprovalsTest.kt — one class per file,
// so `-e class <Name>` selects exactly what it names.

/**
 * B23 evidence: history rows v2 on a USDC page (signed amounts, USD
 * values, Confirmed/Pending status, counterparties) and the
 * approvals manager with a labelled unlimited entry in its revoke
 * confirmation state. Plus the live scan against Base.
 */
class B23HistoryApprovalsTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    @Test
    fun captureHistoryRows() {
        val usdc = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"
        val asset = AssetRow(
            chain = Chain.BASE,
            token = null,
            symbol = "USDC",
            name = "USD Coin",
            contract = usdc,
            rawBalance = BigInteger("1459500000"),
            decimals = 6,
            usdPrice = BigDecimal("1.00"),
            usdValue = BigDecimal("1459.50"),
        )
        fun item(
            direction: Direction,
            raw: String,
            tokenTransfer: Boolean,
            pending: Boolean,
            status: String,
            counterparty: String,
            ts: Long,
        ) = HistoryItem(
            chainId = 8453,
            hash = "0xabcdefabcdefabcdefabcdefabcdefabcdefabcdefabcdefabcdefabcdefabcd",
            timestampMillis = ts,
            direction = direction,
            counterparty = counterparty,
            valueRaw = raw,
            feeWei = "21000000000000",
            status = status,
            method = null,
            isTokenTransfer = tokenTransfer,
            tokenContract = if (tokenTransfer) usdc else null,
            tokenSymbol = if (tokenTransfer) "USDC" else null,
            tokenDecimals = if (tokenTransfer) 6 else null,
            pending = pending,
        )
        val history = listOf(
            item(Direction.IN, "250000000", true, false, "ok", "0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE", 1_764_100_000_000L),
            item(Direction.OUT, "40500000", true, false, "ok", "0x8Ba1f109551bD432803012645Ac136ddd64DBA72", 1_764_050_000_000L),
            item(Direction.OUT, "12000000000000000", false, true, "ok", "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913", 1_764_000_000_000L),
        )
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 780.dp)) {
                    AssetDetailContent(
                        asset = asset,
                        history = history,
                        stats = null,
                        points = emptyList(),
                        range = com.bawa.wallet.market.ChartRange.H24,
                        loading = false,
                        onRange = {},
                        onBack = {},
                        onSend = {},
                        onReceive = {},
                    )
                }
            }
        }
        save("b23-history-rows.png")
    }

    @Test
    fun captureApprovals() {
        val unlimited = ApprovalEntry(
            chainId = 8453,
            tokenContract = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
            tokenName = "USD Coin",
            tokenSymbol = "USDC",
            tokenDecimals = 6,
            spender = "0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE",
            spenderLabel = "LI.FI Diamond",
            allowance = ApprovalsService.UINT256_MAX,
            unlimited = true,
        )
        val limited = ApprovalEntry(
            chainId = 8453,
            tokenContract = "0x50c5725949A6F0c72E6C4a641F24049A917DB0Cb",
            tokenName = "Dai Stablecoin",
            tokenSymbol = "DAI",
            tokenDecimals = 18,
            spender = "0x111111125421cA6dc452d289314280a0f8842A65",
            spenderLabel = "1inch Router v6",
            allowance = BigInteger("250000000000000000000"),
            unlimited = false,
        )
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 780.dp)) {
                    ApprovalsContent(
                        chain = Chain.BASE,
                        entries = listOf(unlimited, limited),
                        scanning = false,
                        confirming = unlimited,
                        busy = false,
                        message = null,
                        // UI2-2 adaptation (recorded): a
                        // confirm row now exists in its
                        // prepared state — the fixture passes
                        // the prepared fee AUD-100 requires
                        // before Confirm can enable, so the
                        // capture shows the fee row.
                        revokeFeeText = "0.00042 ETH",
                        onChain = {},
                        onAskRevoke = {},
                        onCancelRevoke = {},
                        onConfirmRevoke = {},
                        onBack = {},
                    )
                }
            }
        }
        save("b23-approvals.png")
    }
}
