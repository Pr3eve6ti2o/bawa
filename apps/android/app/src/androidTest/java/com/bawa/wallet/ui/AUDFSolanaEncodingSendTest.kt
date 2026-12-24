package com.bawa.wallet.ui

import com.bawa.wallet.engine.SeedMaterial

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.engine.KeyEngine
import com.bawa.wallet.nonevm.NonEvmSigner
import com.bawa.wallet.nonevm.SolService
import com.bawa.wallet.send.BatchLegStatus
import com.bawa.wallet.send.BatchRunner
import com.bawa.wallet.send.ConfirmationOutcome
import com.bawa.wallet.send.BatchScreenPresentation
import com.bawa.wallet.send.FailureKind
import com.bawa.wallet.send.ReceiptInfo
import com.bawa.wallet.send.RecipientProbeResult
import com.bawa.wallet.send.ScreenLevel
import com.bawa.wallet.send.ScreenResult
import com.bawa.wallet.send.TxIntent
import com.bawa.wallet.ui.screens.BatchLegView
import com.bawa.wallet.ui.screens.BatchReviewContent
import com.bawa.wallet.ui.screens.NonEvmRowContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigInteger

// F5 (DL-209): split from AUDFBatchATest.kt — one class per file,
// so `-e class <Name>` selects exactly what it names.

/**
 * AUDF batch A (2026-12 re-audit fixes): the instrumented
 * evidence for AUD-001, AUD-002, AUD-005, AUD-006, AUD-007 and
 * AUD-016. The pure rules are JVM-pinned (BatchSendPolicyTest,
 * NonEvmRefreshPolicyTest, SolanaEncodingTest);
 * these classes prove the surfaces and the on-chain behaviour.
 * Harness compositions are labelled as such — they are not
 * real-app captures.
 *
 * AUD-002: the runner's timeout outcome, driven directly.
 *
 * AUD-005: repeated SOL sends against the local validator.
 * The old Base58→Base64 heuristic misfired on roughly one
 * signing output in four, so a single successful send proved
 * nothing; six consecutive sends, each confirmed with the
 * exact lamport delta, cover the misfire set with margin.
 * (The deterministic conversion itself is JVM-pinned in
 * SolanaEncodingTest, including a fixture drawn from the old
 * heuristic's misfire set.)
 */
class AUDFSolanaEncodingSendTest {

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    @Test
    fun repeatedSendsAllLand() = runBlocking {
        val devnet = SolService("http://10.0.2.2:8899")
        val from = KeyEngine.solAddress(SeedMaterial(mnemonic), 0)
        val to = KeyEngine.solAddress(SeedMaterial(mnemonic), 1)
        val before = devnet.balanceLamports(from)
        if (before < BigInteger.valueOf(100_000_000L)) {
            var funded = false
            repeat(4) {
                if (!funded) {
                    funded = runCatching {
                        com.bawa.wallet.nonevm.SolTestAirdrop.requestAirdrop("http://10.0.2.2:8899", from, 1_000_000_000L)
                    }.isSuccess
                    if (!funded) Thread.sleep(5000)
                }
            }
            assertTrue("validator airdrop did not land", funded)
            var visible = false
            repeat(12) {
                if (!visible) {
                    Thread.sleep(3000)
                    visible = devnet.balanceLamports(from) >= BigInteger.valueOf(100_000_000L)
                }
            }
            assertTrue("airdrop not visible in balance", visible)
        }
        val amount = 1_000_000L
        val sends = 6
        val toBefore = devnet.balanceLamports(to)
        repeat(sends) { i ->
            val blockhash = devnet.latestBlockhash()
            val encoded = NonEvmSigner.signSolTransfer(SeedMaterial(mnemonic), 0, to, amount, blockhash)
            val signature = devnet.sendTransaction(encoded)
            assertTrue("send ${i + 1} rejected by the RPC", signature.isNotEmpty())
            assertTrue("send ${i + 1} did not confirm", devnet.awaitSignature(signature, 90_000))
        }
        var delta = BigInteger.ZERO
        repeat(20) {
            if (delta != BigInteger.valueOf(amount * sends)) {
                Thread.sleep(1500)
                delta = devnet.balanceLamports(to) - toBefore
            }
        }
        assertEquals(
            "recipient must gain exactly the six sent amounts",
            BigInteger.valueOf(amount * sends), delta,
        )
    }
}
