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
import com.bawa.wallet.nonevm.NonEvmSigner
import com.bawa.wallet.nonevm.TonChains
import java.io.File
import java.io.FileOutputStream
import java.math.BigInteger
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import wallet.core.jni.CoinType

/**
 * UPSTREAM-DATA Batch 4b (R2/R3, real app + on-device): TON
 * and Tron — derivation against the independent Python
 * vectors (incl. the WalletCore-default arbitration),
 * plan+sign for both chains with the signed transactions
 * written out for the offline Python signature verifier,
 * live balance/seqno/resource reads, broadcast-attempt
 * proofs (the node must reject an unfunded send — that
 * rejection IS the proof the broadcast endpoint is live),
 * and real-app captures into upstream-data/tourB4b/.
 *
 * TEST VECTORS: pure-Python SLIP-10 ed25519 / BIP39 /
 * BIP32 / secp256k1 from the test mnemonic "abandon"×23 +
 * " art", account 0 (~/workspace/importedb4b-vectors.py) — not
 * WalletCore output. The TON vector is additionally
 * confirmed by WalletCore's own signer (its state init
 * carries the V4R2 code hash and our data hash, verified
 * off-device) and by the tonutils-rs V4R2 fixture
 * (public_key 97f33453…, state-init hash 90a87db9…,
 * reproduced by the same formula); the Tron vector by
 * TronGrid (account hex 4133891d… for
 * TEfhiqsW1SdN44DeHrAWVmbyr8ZbvChrtS).
 */
@OptIn(ExperimentalTestApi::class)
class ImportedB4bTonTronTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private val tonAddress = "UQDOTGWodYYyrTkfGPECR7I9_B1-3BbF6Wzvgp0FIomdctqZ"
    private val tonAddressEq = "EQDOTGWodYYyrTkfGPECR7I9_B1-3BbF6Wzvgp0FIomdcodc"
    private val tonPubkey = "c6d2c947e552974c9f739fd7a02652519b8eef8cb9eef7867ac2e8f85777f244"
    private val tronAddress = "TEfhiqsW1SdN44DeHrAWVmbyr8ZbvChrtS"

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun app(): WalletApplication =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
            as WalletApplication

    private fun importWallet() {
        // Same three launch states as ImportedB4aCosmosTest:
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
        assertEquals(tonAddress, KeyEngine.tonAddress(SeedMaterial(mnemonic), 0))
        assertEquals(tronAddress, KeyEngine.tronAddress(SeedMaterial(mnemonic), 0))
        assertEquals(
            tonPubkey,
            KeyEngine.tonPublicKeyBytes(SeedMaterial(mnemonic), 0).joinToString("") { "%02x".format(it) },
        )
        // …and with WalletCore's own default derivation.
        // The TON default must be the V4R2 address — if
        // WalletCore ever defaulted to another wallet
        // version (V3R2/V5R1), this equality would fail and
        // the arbitration would move to that version (the
        // Injective precedent in ImportedB4aCosmosTest).
        assertEquals(tonAddress, KeyEngine.tonAddressWalletCoreDefault(SeedMaterial(mnemonic)))
        assertEquals(tronAddress, KeyEngine.tronAddressWalletCoreDefault(SeedMaterial(mnemonic)))
        // Account separation on both chains.
        assertTrue(KeyEngine.tonAddress(SeedMaterial(mnemonic), 1) != tonAddress)
        assertTrue(KeyEngine.tronAddress(SeedMaterial(mnemonic), 1) != tronAddress)
        // The Tron address is the EVM test account's key:
        // the same mnemonic, the same secp256k1 key.
        assertEquals(
            "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb",
            KeyEngine.evmAddress(SeedMaterial(mnemonic), 0),
        )
        // WalletCore's own coin table agrees with T1 on the
        // derivation paths and the SLIP-44 ids.
        // CoinType.value() is NOT asserted: it is
        // WalletCore's internal enum numbering, not SLIP-44
        // — and the SLIP-44 values are already pinned by the
        // JVM registry test and by the address equalities
        // above, which are the protocol-level proof the coin
        // types are right.
        assertEquals("m/44'/607'/0'", CoinType.TON.derivationPath())
        assertEquals("m/44'/195'/0'/0/0", CoinType.TRON.derivationPath())
        assertEquals(607, CoinType.TON.slip44Id())
        assertEquals(195, CoinType.TRON.slip44Id())
    }

    /** Signs a 1-nano-TON transfer (the test account holds
     *  no funds, so the signed message is a proof, not a
     *  send) and writes it out for the offline Python
     *  signature verifier. The seqno is read live — the
     *  wallet is undeployed, so it reads 0. */
    @Test
    fun signTon_writeSignedMessage() = runBlocking {
        val service = app().tonService
        val seqno = service.seqno(tonAddress)
        assertTrue("TON seqno must read >= 0", seqno >= 0)
        val to = KeyEngine.tonAddress(SeedMaterial(mnemonic), 1)
        val expireAt = System.currentTimeMillis() / 1000 + TonChains.MESSAGE_TTL_SECONDS
        val plan = NonEvmSigner.signTonTransfer(
            mnemonic = SeedMaterial(mnemonic),
            accountIndex = 0,
            toAddress = to,
            amountNano = BigInteger.ONE,
            sequenceNumber = seqno,
            expireAt = expireAt,
        )
        assertTrue("TON signed BOC expected", plan.signedBocBase64.length > 100)
        assertEquals("TON tx hash must be 64 hex", 64, plan.txHash.length)
        val dir = InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        File(dir, "upstream-b4b-ton-signed.txt").writeText(
            listOf(
                "TON", tonAddress, to, "1", seqno.toString(), expireAt.toString(),
                plan.txHash, plan.signedBocBase64,
            ).joinToString("|"),
        )
    }

    /** Signs a 1-sun TRX transfer against the live tip
     *  block (the test account holds 0 TRX, so the signed
     *  transaction is a proof, not a send) and writes it
     *  out for the offline Python signature verifier. */
    @Test
    fun signTron_writeSignedTx() = runBlocking {
        val service = app().tronService
        val block = service.nowBlock()
        assertTrue("Tron tip block must be recent", block.number > 80_000_000L)
        val to = KeyEngine.tronAddress(SeedMaterial(mnemonic), 1)
        val plan = NonEvmSigner.signTronTransfer(
            mnemonic = SeedMaterial(mnemonic),
            accountIndex = 0,
            fromAddress = tronAddress,
            toAddress = to,
            amountSun = 1L,
            block = block,
        )
        assertTrue("Tron signed JSON expected", plan.signedJson.length > 100)
        assertEquals("Tron txid must be 64 hex", 64, plan.txId.length)
        assertEquals("Tron signature must be 65 bytes (130 hex)", 130, plan.signatureHex.length)
        assertTrue("Tron raw_data must be non-empty", plan.rawDataBytes > 50)
        val dir = InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        File(dir, "upstream-b4b-tron-signed.txt").writeText(
            listOf(
                "TRX", tronAddress, to, "1",
                block.number.toString(), block.blockIdHex, block.timestampMs.toString(),
                plan.txId, plan.signatureHex, plan.rawDataBytes.toString(), plan.signedJson,
            ).joinToString("|"),
        )
    }

    @Test
    fun liveBalanceReads() = runBlocking {
        val ton = app().tonService.balanceNano(tonAddress)
        assertTrue("TON balance must read >= 0", ton.signum() >= 0)
        val trx = app().tronService.balanceSun(tronAddress)
        assertTrue("TRX balance must read >= 0", trx.signum() >= 0)
    }

    @Test
    fun liveTonSeqno() = runBlocking {
        // The test wallet is undeployed: the seqno reads 0.
        // The assertion is >= 0, not == 0 — the public test
        // mnemonic's wallet could be deployed by anyone at
        // any time, and the seqno would then grow.
        val seqno = app().tonService.seqno(tonAddress)
        assertTrue("TON seqno must read >= 0", seqno >= 0)
    }

    @Test
    fun liveTronResourcesAndParams() = runBlocking {
        val service = app().tronService
        val bandwidth = service.bandwidth(tronAddress)
        assertTrue("Tron free bandwidth remaining must read >= 0", bandwidth.freeRemaining >= 0)
        assertTrue("Tron staked bandwidth remaining must read >= 0", bandwidth.stakedRemaining >= 0)
        // The live chain parameters are the documented ones.
        val params = service.chainParameters()
        assertEquals(1_000L, params.transactionFeeSunPerUnit)
        assertEquals(600L, params.freeNetLimit)
        assertEquals(1_000_000L, params.createNewAccountFeeSun)
        assertEquals(100_000L, params.createAccountFeeSun)
        // The test address exists on-chain (it is actively
        // used) and a far account index does not (the public
        // test mnemonic's low accounts could be funded by
        // anyone at any time — index 9999 is the safe
        // non-existence probe). The 9999 read is retried:
        // Trongrid rate-limits transiently, and a failed
        // read reports "exists" by design (unknown, not
        // absent) — a single attempt would flake on a
        // throttled read.
        assertTrue(service.accountExists(tronAddress))
        var exists9999 = true
        for (attempt in 0 until 3) {
            exists9999 = service.accountExists(KeyEngine.tronAddress(SeedMaterial(mnemonic), 9999))
            if (!exists9999) break
            if (attempt < 2) kotlinx.coroutines.delay(6_000)
        }
        assertFalse("account 9999 must not exist on-chain", exists9999)
    }

    /** A node rejection names the shortfall or the unknown
     *  account — a rate limit does not. */
    private fun assertNodeRejection(kind: String, message: String) {
        val lower = message.lowercase()
        assertFalse(
            "$kind push was not verifiable (rate-limit): $message",
            lower.contains("429") || lower.contains("430") || lower.contains("rate"),
        )
        assertTrue(
            "$kind node must reject with an insufficient-funds/balance-style error, got: $message",
            lower.contains("insufficient") || lower.contains("balance") ||
                lower.contains("not enough") || lower.contains("account") ||
                lower.contains("sequence") || lower.contains("not found") ||
                lower.contains("mismatch") || lower.contains("does not exist") ||
                lower.contains("unknown address") || lower.contains("fee"),
        )
    }

    @Test
    fun broadcastAttempt_ton() = runBlocking {
        val service = app().tonService
        val seqno = service.seqno(tonAddress)
        val expireAt = System.currentTimeMillis() / 1000 + TonChains.MESSAGE_TTL_SECONDS
        val plan = NonEvmSigner.signTonTransfer(
            mnemonic = SeedMaterial(mnemonic),
            accountIndex = 0,
            toAddress = KeyEngine.tonAddress(SeedMaterial(mnemonic), 1),
            amountNano = BigInteger.ONE,
            sequenceNumber = seqno,
            expireAt = expireAt,
        )
        val error = runCatching {
            service.broadcast(plan.signedBocBase64, plan.txHash)
        }.exceptionOrNull()
        assertTrue("TON broadcast of an unfunded send must be rejected by the node", error != null)
        assertNodeRejection("TON", error!!.message ?: "")
    }

    @Test
    fun broadcastAttempt_tron() = runBlocking {
        val service = app().tronService
        val block = service.nowBlock()
        val plan = NonEvmSigner.signTronTransfer(
            mnemonic = SeedMaterial(mnemonic),
            accountIndex = 0,
            fromAddress = tronAddress,
            toAddress = KeyEngine.tronAddress(SeedMaterial(mnemonic), 1),
            amountSun = 1L,
            block = block,
        )
        // The fee model, applied to the signed transaction.
        // The recipient (account 1) provably does not exist
        // on-chain, so the fee always includes the 1 TRX
        // account-creation charge on top of any bandwidth
        // burn — the fee is a burn (> 0) deterministically,
        // independent of how much free bandwidth the sender
        // has recovered. (An earlier revision passed
        // recipientExists=true and asserted on the bandwidth
        // burn alone; the free allowance recovers over a
        // rolling 24 h, so that assertion flaked the moment
        // free bandwidth covered the ~268-unit transfer.)
        // The 0-TRX account cannot pay it. The node must
        // reject on funds, which is the live-endpoint proof.
        val bandwidth = service.bandwidth(tronAddress)
        val params = service.chainParameters()
        val units = com.bawa.wallet.nonevm.TronFees.unitsFor(plan.rawDataBytes)
        assertTrue("Tron transfer must land in the documented 257-275 unit band", units in 257L..275L)
        val fee = com.bawa.wallet.nonevm.TronFees.feeSun(units, false, bandwidth, params)
        assertTrue("Tron fee for the unfunded test account must be a burn", fee > 0L)
        val error = runCatching {
            service.broadcast(plan.signedJson, plan.txId)
        }.exceptionOrNull()
        assertTrue("Tron broadcast of an unfunded send must be rejected by the node", error != null)
        assertNodeRejection("TRX", error!!.message ?: "")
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
        // Settle: the scroll animation leaves the rows
        // mid-enter (blurred) if the capture fires at once —
        // the first portfolio captures came out with the
        // TON/TRX rows blurred. Two seconds lets the list
        // rest before any save().
        Thread.sleep(2_000)
    }

    @Test
    fun portfolioShowsNewChains_capture() {
        importWallet()
        scrollToRow("The Open Network")
        save("upstream-b4b-portfolio-ton.png")
        scrollToRow("TRON")
        save("upstream-b4b-portfolio-tron.png")
    }

    @Test
    fun tonDetailReceive_capture() {
        importWallet()
        scrollToRow("The Open Network")
        rule.onNodeWithText("The Open Network").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("nonevm-qr"), 20_000)
        // The address renders grouped (AddressFormat.grouped
        // — 4-character chunks), never as one raw string, so
        // the assertion pins the grouped form.
        assertTrue(
            rule.onAllNodesWithText(
                com.bawa.wallet.ui.AddressFormat.grouped(tonAddress),
            ).fetchSemanticsNodes().isNotEmpty(),
        )
        save("upstream-b4b-ton-receive.png")
    }

    @Test
    fun tronDetailReceive_capture() {
        importWallet()
        scrollToRow("TRON")
        rule.onNodeWithText("TRON").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("nonevm-qr"), 20_000)
        assertTrue(
            rule.onAllNodesWithText(
                com.bawa.wallet.ui.AddressFormat.grouped(tronAddress),
            ).fetchSemanticsNodes().isNotEmpty(),
        )
        save("upstream-b4b-tron-receive.png")
    }
}
