package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.bawa.wallet.MainActivity
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.data.ContactAddressRecord
import com.bawa.wallet.data.ContactRecord
import com.bawa.wallet.history.ContactHistory
import com.bawa.wallet.history.Direction
import com.bawa.wallet.history.FeedEntry
import com.bawa.wallet.history.HistoryItem
import com.bawa.wallet.ui.screens.AccountsContent
import com.bawa.wallet.ui.screens.ContactPageContent
import com.bawa.wallet.ui.screens.ContactsContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal

// F5 (DL-209): split from G28NetWorthContactsTest.kt — one class per file,
// so `-e class <Name>` selects exactly what it names.

internal fun g28SaveCapture(rule: androidx.compose.ui.test.junit4.ComposeContentTestRule, name: String) {
    val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
    val dir = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        .targetContext.getExternalFilesDir(null)
    FileOutputStream(File(dir, name)).use {
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
    }
}

internal val ADDR_A = "0x1234567890abcdef1234567890abcdef12345678"
internal val ADDR_B = "0xabcdefabcdefabcdefabcdefabcdefabcdefabcd"

internal fun netWorthFixture() = NetWorthPolicy.Combined(
    rows = listOf(
        NetWorthPolicy.Row(0, "Account 1", "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb", false, true, BigDecimal("100"), 1),
        NetWorthPolicy.Row(1, "Trading", "0x8Ba1f109551bD432803012645Ac136ddd64DBA72", true, true, BigDecimal("57"), 0),
    ),
    combinedUsd = BigDecimal("157"),
    includedAccounts = 2,
    totalAccounts = 2,
    unpricedHoldings = 1,
    includesCurrentNonEvm = true,
)
