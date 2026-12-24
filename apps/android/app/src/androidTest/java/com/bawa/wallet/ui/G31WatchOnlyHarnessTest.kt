package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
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
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import com.bawa.wallet.WalletApplication
import com.bawa.wallet.ui.screens.AccountsContent
import com.bawa.wallet.ui.screens.WatchOnlyNoticeContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream


// F5 (DL-209): split from G31WatchOnlyTest.kt — one class per file,
// so `-e class <Name>` selects exactly what it names.

/**
 * G31 / U18 — watch-only accounts:
 *  1. harness captures: the Accounts watch section (badge,
 *     selected row) and the shared watch notice, both themes;
 *  2. the enforcement proof at the ViewModel layer: with a
 *     watch account selected, the signing funnels throw
 *     WatchOnlyAccountException, the vault is untouched, and
 *     switching back restores signing;
 *  3. a real-app drive: import → add a watch account → the
 *     Portfolio chip badges it → Send refuses with the
 *     notice → switch back and the form returns.
 */
@OptIn(ExperimentalTestApi::class)
class G31WatchOnlyHarnessTest {
    @get:Rule
    val rule = createComposeRule()

    private val own = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
    private val second = "0xf785bD07f31e95aA" // display fixture only
    private val vitalik = "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045"

    private fun save(bitmap: Bitmap, name: String) {
        val dir = InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        FileOutputStream(File(dir, name)).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @androidx.compose.runtime.Composable
    private fun accountsFixture(dark: Boolean) {
        BawaWalletTheme(darkTheme = dark) {
            Surface(Modifier.size(360.dp, 900.dp)) {
                AccountsContent(
                    accounts = listOf(
                        AccountUi(0, own, "Account 1"),
                        AccountUi(1, second, "Account 2"),
                    ),
                    selectedIndex = 0,
                    onSelect = {},
                    onAdd = {},
                    onRename = { _, _ -> },
                    onBack = {},
                    watchAccounts = listOf(
                        WatchAccountUi(id = "w1", address = vitalik, name = "Cold storage", ensName = null),
                    ),
                    watchingId = "w1",
                    watchMessage = null,
                    onAddWatch = { _, _ -> },
                    onSelectWatch = {},
                    onRemoveWatch = {},
                    onRenameWatch = { _, _ -> },
                )
            }
        }
    }

    @Test
    fun accountsWatchSectionLight() {
        rule.setContent { accountsFixture(dark = false) }
        // SectionLabel uppercases in the semantics tree.
        rule.onNodeWithText("Watch-only accounts", ignoreCase = true).assertExists()
        rule.onNodeWithTag("watch-row-w1").assertExists()
        rule.onAllNodesWithTag("watch-badge").assertCountEquals(1)
        rule.onNodeWithText("Cold storage").assertExists()
        rule.onNodeWithText("Current").assertExists()
        save(rule.onRoot().captureToImage().asAndroidBitmap(), "g31-watch-accounts-light.png")
    }

    @Test
    fun accountsWatchSectionDark() {
        rule.setContent { accountsFixture(dark = true) }
        rule.onNodeWithTag("watch-row-w1").assertExists()
        save(rule.onRoot().captureToImage().asAndroidBitmap(), "g31-watch-accounts-dark.png")
    }

    @Test
    fun watchNoticeLight() {
        rule.setContent {
            BawaWalletTheme {
                Surface(Modifier.size(360.dp, 300.dp)) {
                    WatchOnlyNoticeContent(accountName = "Cold storage")
                }
            }
        }
        rule.onNodeWithTag("watch-only-notice").assertExists()
        rule.onNodeWithText("Watch-only — this account can't sign").assertExists()
        save(rule.onRoot().captureToImage().asAndroidBitmap(), "g31-watch-notice-light.png")
    }

    @Test
    fun watchNoticeDark() {
        rule.setContent {
            BawaWalletTheme(darkTheme = true) {
                Surface(Modifier.size(360.dp, 300.dp)) {
                    WatchOnlyNoticeContent(accountName = "Cold storage")
                }
            }
        }
        rule.onNodeWithTag("watch-only-notice").assertExists()
        save(rule.onRoot().captureToImage().asAndroidBitmap(), "g31-watch-notice-dark.png")
    }
}
