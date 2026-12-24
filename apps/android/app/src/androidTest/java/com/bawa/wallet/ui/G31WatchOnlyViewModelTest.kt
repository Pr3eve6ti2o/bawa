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

@OptIn(ExperimentalTestApi::class)
class G31WatchOnlyViewModelTest {

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"
    private val own = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
    private val vitalik = "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045"

    /** The androidTest classpath resolves JUnit 4.12 (via
     *  androidx.test.ext:junit), which has no Assert.assertThrows —
     *  this helper asserts the same refusal. */
    private fun assertWatchRefused(block: () -> Unit) {
        try {
            block()
            fail("expected WatchOnlyAccountException")
        } catch (expected: WatchOnlyAccountException) {
            // Refused at the signing layer, as required.
        }
    }

    @Test
    fun watchSelectionRefusesSigningAndLeavesTheVaultUntouched() {
        val app = ApplicationProvider.getApplicationContext<WalletApplication>()
        lateinit var vm: WalletViewModel
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            vm = WalletViewModel(app)
            // PR-1 adaptation (recorded): createWallet now
            // takes the vault's origin record.
            vm.createWallet(
                mnemonic,
                "test-password-1".toCharArray(),
                null,
                com.bawa.wallet.vault.WalletOrigin.CREATED,
            )
        }
        assertEquals(Gate.UNLOCKED, vm.gate.value)
        // Control: the derived account signs.
        assertEquals(own, vm.currentSigner().address)

        vm.addWatchAccount(vitalik, "")
        assertEquals(1, vm.watchAccounts.value.size)
        assertEquals(vitalik, vm.watchAccount.value?.address)
        assertEquals(vitalik, vm.address.value)

        // Every signing funnel refuses while watching: the
        // funnel runs the private requireSignable guard first,
        // so this call proves the guard itself; the guard has
        // no public surface to call directly.
        assertWatchRefused { vm.currentSigner() }

        // The vault was never touched: same phrase, same
        // derived account set.
        assertEquals(mnemonic, vm.secrets().mnemonic)
        assertEquals(1, vm.accounts.value.size)
        assertEquals(own, vm.accounts.value[0].address)

        // Duplicates are refused with reasons.
        vm.addWatchAccount(vitalik, "")
        assertTrue(vm.watchMessage.value!!.contains("already in your watch list"))
        vm.addWatchAccount(own, "")
        assertTrue(vm.watchMessage.value!!.contains("one of your own accounts"))

        // Switching back restores signing.
        vm.selectAccount(0)
        assertEquals(null, vm.watchAccount.value)
        assertEquals(own, vm.currentSigner().address)
    }
}
