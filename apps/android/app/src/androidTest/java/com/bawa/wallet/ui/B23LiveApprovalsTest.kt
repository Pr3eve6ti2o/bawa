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

class B23LiveApprovalsTest {

    @Test
    fun scanBaseForTestAccount() = runBlocking {
        val account = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
        val tokens = TokenRegistry.BUNDLED.filter { it.chainId == 8453L }
        // AUD-009 adaptation: scan() now returns ApprovalsScan —
        // the invariant is checked over its verified entries.
        val scan = ApprovalsService().scan(Chain.BASE, account, tokens)
        // The standard test account is public; whatever is found must
        // be a real, live, non-zero allowance — the scan's invariant.
        assertTrue(scan.entries.all { it.allowance > BigInteger.ZERO })
        println("B23 live scan: ${scan.entries.size} live approvals on Base for the test account")
    }
}
