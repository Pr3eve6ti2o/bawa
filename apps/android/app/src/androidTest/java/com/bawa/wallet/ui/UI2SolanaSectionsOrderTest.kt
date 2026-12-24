package com.bawa.wallet.ui

import com.bawa.wallet.engine.SeedMaterial

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.WalletApplication
import com.bawa.wallet.engine.KeyEngine
import com.bawa.wallet.ui.screens.SolanaSections
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.BigInteger

/**
 * UI2-9 evidence, COMPONENT HARNESS (labelled as such, the
 * MK4SectionsTest pattern — these captures prove the treated
 * sections, not a full app flow; the shipped staking flow is
 * covered by G23SolStakingTest, which remains the regression
 * set): the SOL detail's staking section used to open with the
 * unavailable product as its headline ("Liquid staking ·
 * Marinade", titleMedium) over the filled Stake SOL button,
 * with the note explaining that the button is NATIVE staking
 * below the button — a first-time user could not tell whether
 * Stake SOL stakes through the product just declared
 * unavailable.
 *
 * The pins: the native note renders ABOVE the sol-stake-open
 * button (bounds order), the Marinade row renders BELOW the
 * native block still carrying its own "Not available yet",
 * and the fixture's total word count is unchanged (43 by the
 * walk below — the reorder moves and re-styles text, it adds
 * and removes none; the attestation diff over SolanaExtras.kt
 * is empty). One setContent per method (the standing ui-test
 * rule); themes are split per method for the same reason.
 */
class UI2SolanaSectionsOrderTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun vm() = WalletViewModel(
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
            as WalletApplication,
    )

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun solItem() = WalletViewModel.NonEvmUi(
        kind = "SOL", name = "Solana", symbol = "SOL",
        address = KeyEngine.solAddress(SeedMaterial(mnemonic), 0),
        balanceRaw = BigInteger("1500000000"), decimals = 9,
        usdPrice = BigDecimal("212.40"),
        usdValue = BigDecimal("318.60"),
    )

    private fun sections(dark: Boolean) {
        val vm = vm()
        val item = solItem()
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.size(360.dp, 1400.dp)) {
                    Column { SolanaSections(vm, item) }
                }
            }
        }
    }

    /** Every visible Text value on the surface, in tree order. */
    private fun surfaceTexts(): List<String> {
        val texts = mutableListOf<String>()
        fun walk(node: SemanticsNode) {
            if (SemanticsProperties.Text in node.config) {
                node.config[SemanticsProperties.Text].forEach { texts += it.text }
            }
            node.children.forEach(::walk)
        }
        walk(rule.onRoot().fetchSemanticsNode())
        return texts
    }

    private fun wordCount(): Int = surfaceTexts().sumOf { raw ->
        raw.split(Regex("\\s+")).count { it.isNotEmpty() }
    }

    private fun assertNativeLeadsMarinadeFollows() {
        val note = rule.onNodeWithText("Native staking keeps SOL", substring = true)
        note.assertIsDisplayed()
        val button = rule.onNodeWithTag("sol-stake-open")
        button.assertIsDisplayed()
        val marinade = rule.onNodeWithText("Liquid staking · Marinade")
        marinade.assertIsDisplayed()
        // The unavailable row still carries its own marker and
        // its description — demoted, not deleted.
        rule.onNodeWithText("Not available yet").assertIsDisplayed()
        rule.onNodeWithText("Receive mSOL instead of a stake account.")
            .assertIsDisplayed()

        val noteBounds = note.fetchSemanticsNode().boundsInRoot
        val buttonBounds = button.fetchSemanticsNode().boundsInRoot
        val marinadeBounds = marinade.fetchSemanticsNode().boundsInRoot
        assertTrue(
            "native note must sit above the Stake SOL button",
            noteBounds.bottom <= buttonBounds.top,
        )
        assertTrue(
            "Marinade row must sit below the native block",
            buttonBounds.bottom <= marinadeBounds.top,
        )
        // Words after == words before: the reorder adds and
        // removes no text (attestation over the file is empty).
        assertEquals(43, wordCount())
    }

    @Test
    fun stakingSections_nativeLeads_light() {
        sections(dark = false)
        assertNativeLeadsMarinadeFollows()
        save("ui2-solana-sections-light.png")
    }

    @Test
    fun stakingSections_nativeLeads_dark() {
        sections(dark = true)
        assertNativeLeadsMarinadeFollows()
        save("ui2-solana-sections-dark.png")
    }
}
