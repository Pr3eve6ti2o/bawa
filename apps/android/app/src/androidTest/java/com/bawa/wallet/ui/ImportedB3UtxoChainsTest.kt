package com.bawa.wallet.ui

import com.bawa.wallet.engine.SeedMaterial

/**
 * Fixture protocol (F5, DL-210): REAL-APP class. It assumes
 * the starting state its first wait/assert names (vault-less
 * Welcome for import/create drives, an existing vault for
 * unlock/watch drives). Run it after `pm clear` unless the
 * class KDoc records a paired-class protocol; running it
 * after a class that leaves a different vault state fails
 * at the first wait, by design — that failure is fixture
 * mismatch, not necessarily a product regression.
 */

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import com.bawa.wallet.WalletApplication
import com.bawa.wallet.engine.KeyEngine
import com.bawa.wallet.nonevm.BtcUtxo
import com.bawa.wallet.nonevm.NonEvmSigner
import com.bawa.wallet.nonevm.UtxoChains
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import wallet.core.jni.CoinType

/**
 * UPSTREAM-DATA Batch 3 (R7, real app + on-device): the five
 * UTXO chains — derivation against the independent Python
 * vectors, plan+sign against fabricated confirmed UTXOs,
 * live balance reads, broadcast-attempt proofs (the node
 * must reject a fabricated-input transaction — that
 * rejection IS the proof the broadcast endpoint is live),
 * and real-app captures into upstream-data/tourB3/.
 *
 * TEST VECTORS: pure-Python BIP39/BIP32/secp256k1 from the
 * test mnemonic "abandon"×23 + " art", account 0
 * (~/workspace/importedb3-vectors.py) — not WalletCore output.
 */
@OptIn(ExperimentalTestApi::class)
class ImportedB3UtxoChainsTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private val ltcAddress = "ltc1qj0xmcw3ttxgsfhzzcft9ac9nwp8smzq778lu3c"
    private val bchAddress = "bitcoincash:qzlpu4vqftmmufrt2zvh8v2l8kskjuwllcmx6mydzm"
    private val dogeAddress = "DL1DoPj4HvpnRT9n3YfCkhHXe5287wMyWD"
    private val dashAddress = "Xn4QfejpcWVkijM1EbPmDaFTLrnAixXUcC"
    private val zecAddress = "t1dUDJ62ANtmebE8drFg7g2MWYwXHQ6Xu3F"

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun app(): WalletApplication =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
            as WalletApplication

    private fun importWallet() {
        // Same three launch states as ImportedB2EvmChainsTest:
        // onboarding, Unlock over an earlier vault, or
        // straight into the app.
        var settled = false
        for (i in 0 until 30) {
            if (rule.onAllNodesWithText("Create new wallet").fetchSemanticsNodes().isNotEmpty() ||
                rule.onAllNodesWithText("Welcome back").fetchSemanticsNodes().isNotEmpty() ||
                rule.homeTotalNodes().fetchSemanticsNodes().isNotEmpty()
            ) {
                settled = true
                break
            }
            Thread.sleep(1_000)
        }
        assertTrue("neither onboarding, unlock nor portfolio appeared", settled)
        if (rule.homeTotalNodes().fetchSemanticsNodes().isNotEmpty()) {
            return // already in — nothing to import
        }
        if (rule.onAllNodesWithText("Welcome back").fetchSemanticsNodes().isNotEmpty()) {
            rule.onNode(hasSetTextAction()).performTextInput("test-password-1")
            rule.onNodeWithText("Unlock").performClick()
            rule.waitForHomeTotal(20_000)
            return
        }
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        rule.onNodeWithText("Import recovery phrase").performClick()
        rule.waitUntilExactlyOneExists(hasSetTextAction(), 10_000)
        rule.onAllNodes(hasSetTextAction())[0].performTextInput(mnemonic)
        rule.onNodeWithText("Continue").performClick()
        rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
        val fields = rule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("test-password-1")
        fields[1].performTextInput("test-password-1")
        rule.onNodeWithText("Create wallet").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 10_000)
        rule.onNodeWithTag("ready-skip").performClick()
        rule.waitForHomeTotal(20_000)
    }

    @Test
    fun derivation_matchesPythonVectors() {
        // Our encoders agree with the independent vectors…
        assertEquals(ltcAddress, KeyEngine.ltcAddress(SeedMaterial(mnemonic), 0))
        assertEquals(bchAddress, KeyEngine.bchAddress(SeedMaterial(mnemonic), 0))
        assertEquals(dogeAddress, KeyEngine.dogeAddress(SeedMaterial(mnemonic), 0))
        assertEquals(dashAddress, KeyEngine.dashAddress(SeedMaterial(mnemonic), 0))
        assertEquals(zecAddress, KeyEngine.zecAddress(SeedMaterial(mnemonic), 0))
        // …and with WalletCore's own default derivation.
        assertEquals(ltcAddress, KeyEngine.ltcAddressWalletCoreDefault(SeedMaterial(mnemonic)))
        assertEquals(bchAddress, KeyEngine.bchAddressWalletCoreDefault(SeedMaterial(mnemonic)))
        assertEquals(dogeAddress, KeyEngine.dogeAddressWalletCoreDefault(SeedMaterial(mnemonic)))
        assertEquals(dashAddress, KeyEngine.dashAddressWalletCoreDefault(SeedMaterial(mnemonic)))
        assertEquals(zecAddress, KeyEngine.zecAddressWalletCoreDefault(SeedMaterial(mnemonic)))
        // Account separation on every chain.
        assertTrue(KeyEngine.ltcAddress(SeedMaterial(mnemonic), 1) != ltcAddress)
        assertTrue(KeyEngine.bchAddress(SeedMaterial(mnemonic), 1) != bchAddress)
        assertTrue(KeyEngine.dogeAddress(SeedMaterial(mnemonic), 1) != dogeAddress)
        assertTrue(KeyEngine.dashAddress(SeedMaterial(mnemonic), 1) != dashAddress)
        assertTrue(KeyEngine.zecAddress(SeedMaterial(mnemonic), 1) != zecAddress)
        // WalletCore's own version-byte table agrees with T1.
        // p2pkhPrefix() is a single byte in this binding, so
        // ZEC's two-byte prefix (0x1CB8) is pinned by its low
        // byte here; the full two-byte value is pinned by the
        // JVM Base58Check test and by the address equality
        // above.
        assertEquals(0x30.toByte(), CoinType.LITECOIN.p2pkhPrefix())
        assertEquals(0x00.toByte(), CoinType.BITCOINCASH.p2pkhPrefix())
        assertEquals(0x1E.toByte(), CoinType.DOGECOIN.p2pkhPrefix())
        assertEquals(0x4C.toByte(), CoinType.DASH.p2pkhPrefix())
        assertEquals(0xB8.toByte(), CoinType.ZCASH.p2pkhPrefix())
        assertEquals("ltc", CoinType.LITECOIN.hrp().toString())
    }

    @Test
    fun planAndSign_fabricatedUtxos() {
        val fakeTxId = "aa".repeat(32)
        val cases = listOf(
            Triple("LTC", ltcAddress, KeyEngine.ltcAddress(SeedMaterial(mnemonic), 1)),
            Triple("BCH", bchAddress, KeyEngine.bchAddress(SeedMaterial(mnemonic), 1)),
            Triple("DOGE", dogeAddress, KeyEngine.dogeAddress(SeedMaterial(mnemonic), 1)),
            Triple("DASH", dashAddress, KeyEngine.dashAddress(SeedMaterial(mnemonic), 1)),
        )
        for ((kind, from, to) in cases) {
            val chain = UtxoChains.byKind(kind)!!
            val plan = NonEvmSigner.planAndSignUtxo(
                mnemonic = SeedMaterial(mnemonic),
                accountIndex = 0,
                chain = chain,
                fromAddress = from,
                toAddress = to,
                amountSats = 50_000L,
                feeRateSatPerVb = 2L,
                utxos = listOf(BtcUtxo(fakeTxId, 0, 100_000L, confirmed = true)),
            )
            assertTrue("$kind fee must be positive", plan.feeSats > 0)
            assertTrue("$kind signed tx hex expected", plan.signedTxHex.length > 100)
            assertEquals("$kind tx id must be 64 hex", 64, plan.txId.length)
        }
    }

    @Test
    fun zecSendDisabled() {
        // No verified broadcast endpoint (SoChain v3 dropped
        // broadcast) — the chain ships receive-only.
        assertFalse(UtxoChains.byKind("ZEC")!!.sendEnabled)
        assertTrue(UtxoChains.byKind("LTC")!!.sendEnabled)
        assertTrue(UtxoChains.byKind("BCH")!!.sendEnabled)
        assertTrue(UtxoChains.byKind("DOGE")!!.sendEnabled)
        assertTrue(UtxoChains.byKind("DASH")!!.sendEnabled)
    }

    @Test
    fun liveBalanceReads() = runBlocking {
        val app = app()
        assertTrue(app.ltcService.balanceSats(ltcAddress).signum() >= 0)
        assertTrue(app.bchService.balanceSats("bitcoin-cash", bchAddress).signum() >= 0)
        assertTrue(app.dogeService.balanceSats(dogeAddress).signum() >= 0)
        assertTrue(app.dashService.balanceSats(dashAddress).signum() >= 0)
        assertTrue(app.zecService.balanceSats("ZEC", zecAddress).signum() >= 0)
    }

    /** Signs a fabricated-UTXO transaction for [kind] and
     *  broadcasts it: the node MUST reject it (the input
     *  does not exist) — that rejection, naming the missing
     *  input, is the proof the broadcast endpoint is live.
     *  Returns the rejection text for the caller to pin. */
    private fun broadcastRejection(kind: String, from: String, to: String): String {
        val chain = UtxoChains.byKind(kind)!!
        val plan = NonEvmSigner.planAndSignUtxo(
            mnemonic = SeedMaterial(mnemonic),
            accountIndex = 0,
            chain = chain,
            fromAddress = from,
            toAddress = to,
            amountSats = 50_000L,
            feeRateSatPerVb = 2L,
            utxos = listOf(BtcUtxo("aa".repeat(32), 0, 100_000L, confirmed = true)),
        )
        val app = app()
        val error = runBlocking {
            runCatching {
                when (kind) {
                    "LTC" -> app.ltcService.broadcast(plan.signedTxHex)
                    "BCH" -> app.bchService.broadcast("bitcoin-cash", plan.signedTxHex)
                    "DOGE" -> app.dogeService.broadcast(plan.signedTxHex)
                    "DASH" -> app.dashService.broadcast(plan.signedTxHex)
                    else -> error("no broadcast for $kind")
                }
            }.exceptionOrNull()
        }
        assertTrue(
            "$kind broadcast of a fabricated-input tx must be rejected by the node",
            error != null,
        )
        return error!!.message ?: ""
    }

    /** A node rejection names the missing/unknown input —
     *  a rate limit or a blacklist code does not. */
    private fun assertNodeRejection(kind: String, message: String) {
        val lower = message.lowercase()
        assertFalse(
            "$kind push was not verifiable (rate-limit/blacklist): $message",
            lower.contains("430") || lower.contains("429") || lower.contains("rate"),
        )
        assertTrue(
            "$kind node must reject with a missing-input-style error, got: $message",
            lower.contains("missing") || lower.contains("input") ||
                lower.contains("unknown") || lower.contains("not found"),
        )
    }

    @Test
    fun broadcastAttempt_ltc() {
        assertNodeRejection(
            "LTC",
            broadcastRejection("LTC", ltcAddress, KeyEngine.ltcAddress(SeedMaterial(mnemonic), 1)),
        )
    }

    @Test
    fun broadcastAttempt_dogeDash() {
        assertNodeRejection(
            "DOGE",
            broadcastRejection("DOGE", dogeAddress, KeyEngine.dogeAddress(SeedMaterial(mnemonic), 1)),
        )
        assertNodeRejection(
            "DASH",
            broadcastRejection("DASH", dashAddress, KeyEngine.dashAddress(SeedMaterial(mnemonic), 1)),
        )
    }

    @Test
    fun broadcastAttempt_bch() {
        // The BCH sendEnabled=true flag is provisional on
        // this verification: if Blockchair's push cannot be
        // proven live here, the flag must be flipped to
        // false and BCH send recorded BLOCKED.
        assertNodeRejection(
            "BCH",
            broadcastRejection("BCH", bchAddress, KeyEngine.bchAddress(SeedMaterial(mnemonic), 1)),
        )
    }

    /** Scrolls the named portfolio row into view, retrying
     *  while the background refresh still publishes the
     *  rows. No waitUntil on the text first: the list is a
     *  LazyColumn, so an off-screen row is not in the
     *  semantics tree until the scroll composes it — and the
     *  zero-balance rows are NOT in the collapsed "Small
     *  balances" group (isSmallBalance needs a priced value
     *  above zero), so there is nothing to expand. */
    private fun scrollToRow(name: String) {
        var found = false
        repeat(6) {
            if (!found) {
                found = runCatching {
                    rule.onNode(hasScrollAction())
                        .performScrollToNode(hasText(name))
                }.isSuccess
                if (!found) Thread.sleep(5_000)
            }
        }
        assertTrue("portfolio row $name never appeared", found)
    }

    @Test
    fun portfolioShowsNewChains_capture() {
        importWallet()
        scrollToRow("Litecoin")
        save("upstream-b3-portfolio-utxo.png")
    }

    @Test
    fun litecoinDetailReceive_capture() {
        importWallet()
        scrollToRow("Litecoin")
        rule.onNodeWithText("Litecoin").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("nonevm-qr"), 20_000)
        save("upstream-b3-ltc-receive.png")
    }
}
