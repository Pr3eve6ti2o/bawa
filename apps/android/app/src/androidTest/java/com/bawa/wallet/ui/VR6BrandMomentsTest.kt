package com.bawa.wallet.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.WalletApplication
import com.bawa.wallet.send.TxFinalityState
import com.bawa.wallet.ui.screens.EmptyScene
import com.bawa.wallet.ui.screens.EmptyStateArt
import com.bawa.wallet.ui.screens.OnboardingScreen
import com.bawa.wallet.ui.screens.TxResultContent
import com.bawa.wallet.ui.screens.UnlockScreen
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * VR-6 (harness captures — labelled as such; the surfaces
 * are the shipped composables composed directly, the
 * MK-2/G4/VU harness pattern): the brand-moment finishes.
 *
 * - The five empty scenes sit on their tinted ground discs
 *   (one disc node per scene; the tint itself is a capture
 *   judgement, the assignment is JVM-pinned by
 *   SceneTintTest).
 * - The Welcome step carries the brand wash behind the
 *   mascot and its frozen B16 strings render unchanged.
 * - Unlock keeps its B16 presentation contract (greeting,
 *   the same password field) under the medallion ring.
 * - The CONFIRMED result beat sits on the gradient backing;
 *   PENDING and FAILED are attested FLAT here — no backing
 *   node exists in their trees, so the flat rendering is
 *   proven structurally, not eyeballed.
 *
 * Captures land in tourVR/ at verification.
 */
class VR6BrandMomentsTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun host(dark: Boolean = false, content: @Composable () -> Unit) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    content()
                }
            }
        }
    }

    private fun appVm(): WalletViewModel {
        val app = InstrumentationRegistry.getInstrumentation()
            .targetContext.applicationContext as WalletApplication
        return WalletViewModel(app)
    }

    // ---------------------------------------------------------------
    // Empty states — the five scenes on their ground discs
    // ---------------------------------------------------------------

    @Composable
    private fun EmptyScenesFixture() {
        Column {
            EmptyScene.entries.forEach { scene ->
                Text(scene.name)
                EmptyStateArt(scene)
            }
        }
    }

    @Test
    fun emptyScenesSitOnTintedGroundDiscsLight() {
        host { EmptyScenesFixture() }
        assertEquals(
            EmptyScene.entries.size,
            rule.onAllNodesWithTag("empty-state-disc").fetchSemanticsNodes().size,
        )
        rule.onNodeWithText("ACTIVITY").assertExists()
        save("vr6-empty-scenes-light.png")
    }

    @Test
    fun emptyScenesSitOnTintedGroundDiscsDark() {
        host(dark = true) { EmptyScenesFixture() }
        assertEquals(
            EmptyScene.entries.size,
            rule.onAllNodesWithTag("empty-state-disc").fetchSemanticsNodes().size,
        )
        save("vr6-empty-scenes-dark.png")
    }

    // ---------------------------------------------------------------
    // Welcome — B2: wash/ring retired, face whole on ground
    // ---------------------------------------------------------------

    @Test
    fun welcomeCarriesTheWashAndItsFrozenStringsLight() {
        val vm = appVm()
        host {
            OnboardingScreen(
                vm = vm,
                biometricAvailable = false,
                onRequestBiometricCipher = {},
            )
        }
        // Makeover III B2: brand wash + medallion ring retired
        // (clipped mascot in white card); face whole, doors same.
        rule.onNodeWithText("Bawa wallet").assertIsDisplayed()
        rule.onNodeWithText("Create new wallet").assertIsDisplayed()
        rule.onNodeWithText("Import recovery phrase").assertIsDisplayed()
        save("vr6-welcome-light.png")
    }

    @Test
    fun welcomeDark() {
        val vm = appVm()
        host(dark = true) {
            OnboardingScreen(
                vm = vm,
                biometricAvailable = false,
                onRequestBiometricCipher = {},
            )
        }
        rule.onNodeWithText("Bawa wallet").assertIsDisplayed()
        save("vr6-welcome-dark.png")
    }

    // ---------------------------------------------------------------
    // Unlock — the medallion ring over the B16 contract
    // ---------------------------------------------------------------

    @Test
    fun unlockKeepsItsContractUnderTheRingLight() {
        val vm = appVm()
        host { UnlockScreen(vm, onRequestBiometricUnwrap = {}) }
        rule.onNodeWithText("Welcome back").assertIsDisplayed()
        rule.onNode(hasSetTextAction()).assertExists()
        rule.onNodeWithText("Unlock").assertExists()
        save("vr6-unlock-light.png")
    }

    @Test
    fun unlockDark() {
        val vm = appVm()
        host(dark = true) { UnlockScreen(vm, onRequestBiometricUnwrap = {}) }
        rule.onNodeWithText("Welcome back").assertIsDisplayed()
        save("vr6-unlock-dark.png")
    }

    // ---------------------------------------------------------------
    // Result — CONFIRMED on the gradient, PENDING/FAILED flat
    // ---------------------------------------------------------------

    private fun resultContent(state: TxFinalityState) {
        rule.setContent {
            BawaWalletTheme {
                Surface {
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
                        onAddNote = {},
                    )
                }
            }
        }
    }

    @Test
    fun confirmedResultSitsOnTheGradientBackingLight() {
        resultContent(TxFinalityState.CONFIRMED)
        rule.onNodeWithTag("mascot-gradient-backing").assertIsDisplayed()
        rule.onNodeWithText("Payment confirmed").assertIsDisplayed()
        rule.onNodeWithTag("tx-result-check").assertIsDisplayed()
        save("vr6-result-confirmed-light.png")
    }

    @Test
    fun confirmedResultSitsOnTheGradientBackingDark() {
        rule.setContent {
            BawaWalletTheme(darkTheme = true) {
                Surface {
                    TxResultContent(
                        state = TxFinalityState.CONFIRMED,
                        confirmations = 3,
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
                        onAddNote = {},
                    )
                }
            }
        }
        rule.onNodeWithTag("mascot-gradient-backing").assertIsDisplayed()
        rule.onNodeWithText("Payment confirmed").assertIsDisplayed()
        save("vr6-result-confirmed-dark.png")
    }

    @Test
    fun pendingResultStaysFlat() {
        resultContent(TxFinalityState.PENDING)
        rule.onNodeWithText("Payment pending").assertIsDisplayed()
        assertEquals(
            0,
            rule.onAllNodesWithTag("mascot-gradient-backing").fetchSemanticsNodes().size,
        )
        save("vr6-result-pending-light.png")
    }

    @Test
    fun failedResultStaysFlat() {
        resultContent(TxFinalityState.FAILED)
        rule.onNodeWithText("Payment failed").assertIsDisplayed()
        assertEquals(
            0,
            rule.onAllNodesWithTag("mascot-gradient-backing").fetchSemanticsNodes().size,
        )
        save("vr6-result-failed-light.png")
    }
}
