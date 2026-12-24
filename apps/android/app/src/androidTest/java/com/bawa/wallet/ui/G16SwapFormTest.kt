package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.swap.PickerOption
import com.bawa.wallet.swap.SwapTokenKey
import com.bawa.wallet.ui.screens.SwapTokenPickerSheet
import com.bawa.wallet.ui.screens.UnverifiedTokenDialog
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.BigInteger

/**
 * G16: the swap token picker sheet and the unverified-token
 * interstitial (GPT-04 §1.3). The sheet searches locally,
 * filters by chain, marks unverified tokens, and offers an
 * exact-address row only for a valid address on the receive
 * side; the interstitial puts Cancel first and shows the
 * full contract address.
 */
class G16SwapFormTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) {
        // A ModalBottomSheet/dialog adds a second root; the
        // topmost root is the popup (sheet/dialog) surface.
        val roots = rule.onAllNodes(isRoot())
        val bitmap = roots[roots.fetchSemanticsNodes().size - 1]
            .captureToImage().asAndroidBitmap()
        val dir = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        FileOutputStream(File(dir, name)).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private val usdcBase = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"

    private fun options() = listOf(
        PickerOption(
            key = SwapTokenKey(8453L, null), symbol = "ETH", name = "Ether",
            decimals = 18, verified = true,
            heldRaw = BigInteger("1245000000000000000"), usdValue = BigDecimal("2130.49"),
        ),
        PickerOption(
            key = SwapTokenKey(8453L, usdcBase), symbol = "USDC", name = "USD Coin",
            decimals = 6, verified = true,
            heldRaw = BigInteger("500000000"), usdValue = BigDecimal("500"),
        ),
        PickerOption(
            key = SwapTokenKey(8453L, "0xfaKe00000000000000000000000000000000faKe"),
            symbol = "USDC", name = "USD Coin (copy)", decimals = 6, verified = false,
        ),
        PickerOption(
            key = SwapTokenKey(1L, "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"),
            symbol = "USDC", name = "USD Coin", decimals = 6, verified = true,
        ),
    )

    private fun hostPicker(dark: Boolean = false, allowAddressEntry: Boolean = true) {
        rule.setContent {
            if (dark) {
                androidx.compose.material3.MaterialTheme(
                    colorScheme = androidx.compose.material3.darkColorScheme(),
                ) {
                    Surface(modifier = Modifier.size(360.dp, 780.dp)) {
                        SwapTokenPickerSheet(
                            options = options(),
                            addressChain = Chain.BASE,
                            allowAddressEntry = allowAddressEntry,
                            onDismiss = {},
                            onPick = {},
                            onPickAddress = { _, _ -> },
                        )
                    }
                }
            } else {
                BawaWalletTheme {
                    Surface(modifier = Modifier.size(360.dp, 780.dp)) {
                        SwapTokenPickerSheet(
                            options = options(),
                            addressChain = Chain.BASE,
                            allowAddressEntry = allowAddressEntry,
                            onDismiss = {},
                            onPick = {},
                            onPickAddress = { _, _ -> },
                        )
                    }
                }
            }
        }
    }

    @Test
    fun pickerShowsRowsChipsAndUnverifiedMark() {
        hostPicker()
        rule.onNodeWithTag("swap-picker-search").assertIsDisplayed()
        // C1: rows DISPLAY at rest (were assertExists under
        // the chip wall), count + one chip row visible.
        rule.onNodeWithTag("swap-picker-row-8453-native").assertIsDisplayed()
        rule.onNodeWithTag("swap-picker-row-8453-$usdcBase").assertIsDisplayed()
        rule.onNodeWithTag("swap-picker-count").assertIsDisplayed()
        rule.onNodeWithTag("swap-picker-chips").assertIsDisplayed()
        // The unverified namesake carries the chip; the real one doesn't.
        rule.onNodeWithText("Unverified").assertExists()
        rule.onNodeWithTag("swap-picker-chain-1").assertExists()
        save("g16-picker.png")
    }

    @Test
    fun pickerSearchFiltersLocally() {
        hostPicker()
        rule.onNodeWithTag("swap-picker-search").performTextInput("ether")
        rule.onNodeWithTag("swap-picker-row-8453-native").assertExists()
        rule.onNodeWithTag("swap-picker-row-8453-$usdcBase").assertDoesNotExist()
    }

    @Test
    fun pickerChainChipRestrictsToThatChain() {
        hostPicker()
        rule.onNodeWithTag("swap-picker-chain-1").performClick()
        rule.onNodeWithTag("swap-picker-row-1-0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48").assertExists()
        rule.onNodeWithTag("swap-picker-row-8453-$usdcBase").assertDoesNotExist()
    }

    @Test
    fun pickerEmptySearchIsVisibleAndClearable() {
        hostPicker()
        rule.onNodeWithTag("swap-picker-search").performTextInput("SOL")
        rule.onNodeWithTag("swap-picker-empty").assertIsDisplayed()
        rule.onNodeWithText(
            "SOL is not an EVM token", substring = true,
        ).assertIsDisplayed()
        rule.onNodeWithTag("swap-picker-clear").performClick()
        rule.onNodeWithTag("swap-picker-row-8453-native").assertIsDisplayed()
    }

    @Test
    fun pickerExactAddressRowAppearsForValidAddress() {
        hostPicker()
        rule.onNodeWithTag("swap-picker-search")
            .performTextInput("0x1111111111111111111111111111111111111111")
        rule.onNodeWithTag("swap-picker-exact-address").assertExists()
    }

    @Test
    fun pickerExactAddressRowHiddenOnPaySide() {
        hostPicker(allowAddressEntry = false)
        rule.onNodeWithTag("swap-picker-search")
            .performTextInput("0x1111111111111111111111111111111111111111")
        rule.onNodeWithTag("swap-picker-exact-address").assertDoesNotExist()
    }

    @Test
    fun pickerDarkCapture() {
        hostPicker(dark = true)
        save("g16-picker-dark.png")
    }

    @Test
    fun unverifiedDialogWarnsAndCancelIsPrimary() {
        // DS-2 dialog exit leg: the chosen action is deferred
        // by the 200 ms exit animation (DialogExitState.
        // requestExit) and then runs exactly once. The old
        // test asserted synchronously after the click and so
        // read the pre-exit state — a stale test, not a wiring
        // bug (skill-test triage, 15 Dec 2026): the safety
        // semantics are that nothing is selected until the
        // exit completes, Cancel is the filled primary, and
        // Use is the destructive text action. Both paths are
        // proven here, each exactly once.
        var usedCount = 0
        var cancelledCount = 0
        var showDialog: (() -> Unit)? = null
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 780.dp)) {
                    var shown by remember { mutableStateOf(true) }
                    showDialog = { shown = true }
                    if (shown) {
                        UnverifiedTokenDialog(
                            symbol = "USDC",
                            name = "USD Coin (copy)",
                            address = "0xfaKe00000000000000000000000000000000faKe",
                            chainName = "Base",
                            onCancel = { cancelledCount++; shown = false },
                            onUse = { usedCount++; shown = false },
                        )
                    }
                }
            }
        }
        rule.onNodeWithText("Anyone can create a token with this name.", substring = true)
            .assertIsDisplayed()
        // B13-02: grouped mono grammar, exact grouped form.
        rule.onNodeWithText("0xfaKe 0000 0000 0000 0000\n0000 0000 0000 0000 faKe")
            .assertExists()
        rule.onNodeWithText("Network: Base").assertExists()
        // Cancel is present as the primary action; Use is the
        // explicitly-worded destructive alternative.
        rule.onNodeWithTag("swap-unverified-cancel").assertIsDisplayed()
        rule.onNodeWithTag("swap-unverified-use").assertIsDisplayed()
        rule.onNodeWithText("Use unverified token").assertExists()
        save("g16-unverified-dialog.png")

        // Use path: nothing fires synchronously is NOT
        // asserted (timing), but the action must land, once,
        // and dismiss the dialog without cancelling.
        rule.onNodeWithTag("swap-unverified-use").performClick()
        rule.waitUntil(5_000) { usedCount == 1 }
        org.junit.Assert.assertEquals(0, cancelledCount)
        rule.onNodeWithTag("swap-unverified-use").assertDoesNotExist()

        // Cancel path on a fresh showing: cancels once,
        // never uses.
        rule.runOnIdle { showDialog?.invoke() }
        rule.waitUntil(5_000) {
            rule.onAllNodesWithTag("swap-unverified-cancel")
                .fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithTag("swap-unverified-cancel").performClick()
        rule.waitUntil(5_000) { cancelledCount == 1 }
        org.junit.Assert.assertEquals(1, usedCount)
        rule.onNodeWithTag("swap-unverified-cancel").assertDoesNotExist()
    }
}
