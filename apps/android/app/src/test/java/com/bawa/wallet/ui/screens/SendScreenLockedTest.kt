package com.bawa.wallet.ui.screens

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import com.bawa.wallet.MainActivity
import com.bawa.wallet.WalletViewModelFactory
import com.bawa.wallet.ui.Screen
import com.bawa.wallet.ui.WalletViewModel
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * DA-152: SendScreen hides while locked. Drives the real activity
 * and its own ViewModel (same activity-scoped instance the UI
 * observes): navigate to Send, lock, and the prefilled form must
 * give way to the locked interstitial; unlock, and the form returns.
 * Same harness shape as ImportWalletAddButtonTest (real MainActivity
 * under Robolectric, createComposeRule() unusable there).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class SendScreenLockedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun viewModel(): WalletViewModel {
        val activity = composeRule.activity
        return ViewModelProvider(activity, WalletViewModelFactory(activity.applicationContext))
            .get(WalletViewModel::class.java)
    }

    @Test
    fun sendScreenWhileLockedHidesTheForm() {
        val vm = viewModel()
        composeRule.activity.runOnUiThread { vm.navigate(Screen.Send) }
        // The Recipient field sits below the fold in the 320x470 test
        // viewport: scroll it into view first, as in
        // ImportWalletAddButtonTest, or the assertion sees an
        // off-screen node.
        composeRule.onNodeWithText("Recipient").performScrollTo().assertIsDisplayed()

        composeRule.activity.runOnUiThread { vm.lock() }
        composeRule.onNodeWithText(
            "Locked — send details are hidden until you unlock.",
        ).performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText("Recipient").assertCountEquals(0)

        composeRule.activity.runOnUiThread { vm.unlock() }
        composeRule.onNodeWithText("Recipient").performScrollTo().assertIsDisplayed()
    }
}
