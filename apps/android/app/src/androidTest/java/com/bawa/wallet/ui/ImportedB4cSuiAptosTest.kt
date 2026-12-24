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
import com.bawa.wallet.nonevm.AptosChains
import com.bawa.wallet.nonevm.NonEvmSigner
import com.bawa.wallet.nonevm.SuiChains
import com.bawa.wallet.nonevm.SuiCoinRef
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
 * UPSTREAM-DATA Batch 4c (R4/R5, real app + on-device): Sui
 * and Aptos — derivation against the independent Python
 * vectors (incl. the WalletCore-default arbitration),
 * plan+sign for both chains with the signed transactions
 * written out for the offline Python signature verifier,
 * live balance/epoch/gas reads, broadcast-attempt proofs
 * (the node must reject an unfunded send — that rejection
 * IS the proof the broadcast endpoint is live), and
 * real-app captures into upstream-data/tourB4c/.
 *
 * TEST VECTORS: pure-Python SLIP-10 ed25519 / BIP39 from
 * the test mnemonic "abandon"×23 + " art", account 0
 * (~/workspace/importedb4c-vectors.py) — not WalletCore output.
 * The Aptos address is the authentication-key form,
 * SHA3-256(pubkey || 0x00): the first revision of this
 * file used the bare SHA3-256(pubkey) form and this test
 * caught it — WalletCore's own default derivation
 * returns the auth-key form, and the Aptos account model
 * says address = auth_key for a single-key account. The
 * bare-form address (0x7fe19fac…) does exist on-chain,
 * but that proves nothing: any address exists once
 * funded (its auth key is then itself by construction),
 * and no key of ours can authenticate as it.
 *
 * Sui note: the test account holds no SUI Coin objects,
 * so the sign test uses a fabricated Coin object
 * (objectId 0x + 64 zeros, version 1, digest the base58
 * of 32 zero bytes) — WalletCore signs the PaySui over
 * any ObjectRef, and the node rejects the nonexistent
 * object at broadcast, which is the live-endpoint proof.
 * The broadcast-attempt test signs the same fabricated
 * spend; the node must reject it with an object / funds /
 * gas wording, never a rate limit.
 *
 * Sui broadcast-attempt correction (found by the first
 * instrumented run): the validly signed fabricated-coin
 * spend does NOT fail fast — the GraphQL endpoint's
 * upstream times out after 30 s (HTTP 504) instead of
 * rejecting the missing object, which is past the app's
 * 20 s read timeout. So the attempt corrupts one byte
 * of the signature after signing: the node then rejects
 * the transaction in ~0.16 s with "Invalid user
 * signature" (BAD_USER_INPUT), which is the fast,
 * deterministic live-endpoint proof. A real funded
 * broadcast does not hit the slow path — valid
 * transactions execute in ~1–2 s.
 *
 * Aptos note: a correctly signed + sequenced transfer
 * from an unfunded account is rejected fast with
 * INSUFFICIENT_BALANCE_FOR_TRANSACTION_FEE (reached
 * only after the signature verifies), so the
 * broadcast-attempt test signs the LIVE sequence and
 * expects that rejection; the offline verifier still
 * validates the signature. The earlier design signed a
 * fabricated too-new sequence — wrong: the fullnode
 * ACCEPTS future-sequence transactions into the mempool,
 * so a too-new sequence proves nothing. The gas cap is
 * 20,000 units, not 2,000: the node rejects 2,000–5,100
 * as below the intrinsic minimum for a transfer.
 */
@OptIn(ExperimentalTestApi::class)
class ImportedB4cSuiAptosTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private val suiAddress =
        "0xf967e21c16a4757daafec13ee79c0dc5c5329199be5d70c86fd07b8e75db892c"
    private val suiPubkey =
        "205c576e0a4a30626e1470d6b2e88cf44704f03fba15315970ece7be0aeb5796"
    private val aptosAddress =
        "0x226b5b5c15d19946b1fd26c3e4ad36833fd8c9c11c612b1327e608f824a5f2d4"
    private val aptosPubkey =
        "ba489e5562452afe9b4d4b4fdb0a1abcd4ddce7401276675a71715de5d6d16c2"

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
        assertEquals(suiAddress, KeyEngine.suiAddress(SeedMaterial(mnemonic), 0))
        assertEquals(aptosAddress, KeyEngine.aptosAddress(SeedMaterial(mnemonic), 0))
        assertEquals(
            suiPubkey,
            KeyEngine.suiPublicKeyBytes(SeedMaterial(mnemonic), 0).joinToString("") { "%02x".format(it) },
        )
        assertEquals(
            aptosPubkey,
            KeyEngine.aptosPublicKeyBytes(SeedMaterial(mnemonic), 0).joinToString("") { "%02x".format(it) },
        )
        // …and with WalletCore's own default derivation.
        assertEquals(suiAddress, KeyEngine.suiAddressWalletCoreDefault(SeedMaterial(mnemonic)))
        assertEquals(aptosAddress, KeyEngine.aptosAddressWalletCoreDefault(SeedMaterial(mnemonic)))
        // Account separation on both chains.
        assertTrue(KeyEngine.suiAddress(SeedMaterial(mnemonic), 1) != suiAddress)
        assertTrue(KeyEngine.aptosAddress(SeedMaterial(mnemonic), 1) != aptosAddress)
        // WalletCore's own coin table agrees with T1 on the
        // derivation paths and the SLIP-44 ids.
        // CoinType.value() is NOT asserted: it is
        // WalletCore's internal enum numbering, not SLIP-44
        // — and the SLIP-44 values are already pinned by the
        // JVM registry test and by the address equalities
        // above, which are the protocol-level proof the coin
        // types are right.
        assertEquals("m/44'/784'/0'/0'/0'", CoinType.SUI.derivationPath())
        assertEquals("m/44'/637'/0'/0'/0'", CoinType.APTOS.derivationPath())
        assertEquals(784, CoinType.SUI.slip44Id())
        assertEquals(637, CoinType.APTOS.slip44Id())
    }

    /**
     * Signs a 1-MIST Sui transfer over a fabricated Coin
     * object (see the class note — the test account holds
     * no SUI coins) and writes it out for the offline
     * Python signature verifier. The gas price is read
     * live from the current epoch.
     */
    @Test
    fun signSui_writeSignedTx() = runBlocking {
        val service = app().suiService
        val epoch = service.epoch()
        assertTrue("Sui epoch must read > 0", epoch.epochId > 0)
        assertTrue("Sui reference gas price must read > 0", epoch.referenceGasPrice > 0)
        val fabricated = SuiCoinRef(
            objectId = "0x" + "00".repeat(32),
            version = 1L,
            digest = "11111111111111111111111111111111",
        )
        val plan = NonEvmSigner.signSuiTransfer(
            mnemonic = SeedMaterial(mnemonic),
            accountIndex = 0,
            fromAddress = suiAddress,
            toAddress = KeyEngine.suiAddress(SeedMaterial(mnemonic), 1),
            amountMist = 1L,
            coins = listOf(fabricated),
            gasBudgetMist = SuiChains.GAS_BUDGET_MIST,
            referenceGasPrice = epoch.referenceGasPrice,
        )
        assertTrue("Sui unsigned tx expected", plan.unsignedTxBase64.length > 20)
        assertTrue("Sui signature expected", plan.signatureBase64.length > 100)
        // A base58 digest of 32 bytes is 43–44 characters
        // (the leading-byte count varies with the hash).
        assertTrue(
            "Sui tx digest must be base58 of 32 bytes",
            plan.txDigest.length in 43..44,
        )
        assertEquals(SuiChains.GAS_BUDGET_MIST, plan.gasBudgetMist)
        val dir = InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        File(dir, "upstream-b4c-sui-signed.txt").writeText(
            listOf(
                "SUI", suiAddress, KeyEngine.suiAddress(SeedMaterial(mnemonic), 1), "1",
                SuiChains.GAS_BUDGET_MIST.toString(), epoch.referenceGasPrice.toString(),
                plan.txDigest, plan.unsignedTxBase64, plan.signatureBase64,
            ).joinToString("|"),
        )
    }

    /**
     * Signs a 1-octa Aptos transfer against the live
     * sequence and gas price (the test account holds 0
     * APT, so the signed transaction is a proof, not a
     * send) and writes it out for the offline Python
     * signature verifier.
     */
    @Test
    fun signAptos_writeSignedTx() = runBlocking {
        val service = app().aptosService
        val account = service.account(aptosAddress)
        assertTrue("Aptos test account must exist on-chain", account.exists)
        assertTrue("Aptos sequence must read >= 0", account.sequence >= 0)
        val gasPrice = service.gasPrice()
        assertTrue("Aptos gas price must read > 0", gasPrice > 0)
        val expiration = System.currentTimeMillis() / 1000 + AptosChains.TX_TTL_SECONDS
        val plan = NonEvmSigner.signAptosTransfer(
            mnemonic = SeedMaterial(mnemonic),
            accountIndex = 0,
            fromAddress = aptosAddress,
            toAddress = KeyEngine.aptosAddress(SeedMaterial(mnemonic), 1),
            amountOctas = 1L,
            sequenceNumber = account.sequence,
            maxGasAmount = AptosChains.MAX_GAS_AMOUNT,
            gasUnitPrice = gasPrice,
            expirationTimestampSecs = expiration,
        )
        assertTrue("Aptos submission JSON expected", plan.submissionJson.length > 100)
        assertTrue("Aptos local plan id is not a hash", plan.localPlanId.startsWith("local-plan-"))
        assertEquals("Aptos signature must be 64 bytes (128 hex)", 128, plan.signatureHex.length)
        assertEquals("Aptos public key must be 32 bytes (64 hex)", 64, plan.publicKeyHex.length)
        val dir = InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        File(dir, "upstream-b4c-aptos-signed.txt").writeText(
            listOf(
                "APT", aptosAddress, KeyEngine.aptosAddress(SeedMaterial(mnemonic), 1), "1",
                account.sequence.toString(), AptosChains.MAX_GAS_AMOUNT.toString(),
                gasPrice.toString(), expiration.toString(), AptosChains.CHAIN_ID.toString(),
                plan.localPlanId, plan.signatureHex, plan.publicKeyHex,
                plan.encodedBase64, plan.rawTxBase64, plan.submissionJson,
            ).joinToString("|"),
        )
    }

    @Test
    fun liveBalanceReads() = runBlocking {
        val sui = app().suiService.balanceMist(suiAddress)
        assertTrue("Sui balance must read >= 0", sui.signum() >= 0)
        val apt = app().aptosService.balanceOctas(aptosAddress)
        assertTrue("Aptos balance must read >= 0", apt.signum() >= 0)
    }

    @Test
    fun liveSuiEpochAndGas() = runBlocking {
        val service = app().suiService
        val epoch = service.epoch()
        assertTrue("Sui epoch must read > 0", epoch.epochId > 0)
        assertTrue("Sui reference gas price must read > 0", epoch.referenceGasPrice > 0)
        val tip = service.tipCheckpoint()
        assertTrue("Sui tip checkpoint must read > 0", tip > 0)
    }

    @Test
    fun liveAptosAccountAndGas() = runBlocking {
        val service = app().aptosService
        val account = service.account(aptosAddress)
        assertTrue("Aptos test account must exist on-chain", account.exists)
        // The assertion is >= 0, not == 0 — the public test
        // mnemonic's account could be funded and used by
        // anyone at any time, and the sequence would then
        // grow (the TON precedent in ImportedB4bTonTronTest).
        assertTrue("Aptos sequence must read >= 0", account.sequence >= 0)
        assertTrue("Aptos gas price must read > 0", service.gasPrice() > 0)
        assertTrue("Aptos ledger version must read > 0", service.ledgerVersion() > 0)
    }

    /** A node rejection names the shortfall or the unknown
     *  object/account — a rate limit does not. */
    private fun assertNodeRejection(kind: String, message: String) {
        val lower = message.lowercase()
        assertFalse(
            "$kind push was not verifiable (rate-limit): $message",
            lower.contains("429") || lower.contains("430") || lower.contains("rate"),
        )
        assertTrue(
            "$kind node must reject with an insufficient-funds/balance/object-style error, got: $message",
            lower.contains("insufficient") || lower.contains("balance") ||
                lower.contains("not enough") || lower.contains("account") ||
                lower.contains("sequence") || lower.contains("not found") ||
                lower.contains("mismatch") || lower.contains("does not exist") ||
                lower.contains("unknown address") || lower.contains("fee") ||
                lower.contains("object") || lower.contains("gas") ||
                lower.contains("invalid"),
        )
    }

    @Test
    fun broadcastAttempt_sui() = runBlocking {
        val service = app().suiService
        val epoch = service.epoch()
        val fabricated = SuiCoinRef(
            objectId = "0x" + "00".repeat(32),
            version = 1L,
            digest = "11111111111111111111111111111111",
        )
        val plan = NonEvmSigner.signSuiTransfer(
            mnemonic = SeedMaterial(mnemonic),
            accountIndex = 0,
            fromAddress = suiAddress,
            toAddress = KeyEngine.suiAddress(SeedMaterial(mnemonic), 1),
            amountMist = 1L,
            coins = listOf(fabricated),
            gasBudgetMist = SuiChains.GAS_BUDGET_MIST,
            referenceGasPrice = epoch.referenceGasPrice,
        )
        // The validly signed fabricated-coin spend does NOT
        // fail fast — the GraphQL upstream times out after
        // 30 s (HTTP 504) on the missing object, past the
        // app's 20 s read timeout (see the class note).
        // Corrupting one signature byte after signing makes
        // the node reject in ~0.16 s with "Invalid user
        // signature" — the fast, deterministic proof the
        // broadcast endpoint is live. The corruption is
        // inside the 64-byte signature region, so the
        // format checks (97 bytes, 0x00 flag, our public
        // key tail) still pass and the rejection comes from
        // the node's own signature verification.
        val signatureBytes = android.util.Base64.decode(
            plan.signatureBase64, android.util.Base64.DEFAULT,
        )
        signatureBytes[10] = (signatureBytes[10].toInt() xor 0xFF).toByte()
        val corruptedSignature = android.util.Base64.encodeToString(
            signatureBytes, android.util.Base64.NO_WRAP,
        )
        val error = runCatching {
            service.broadcast(plan.unsignedTxBase64, corruptedSignature, plan.txDigest)
        }.exceptionOrNull()
        assertTrue("Sui broadcast of a spend with a corrupted signature must be rejected by the node", error != null)
        assertNodeRejection("SUI", error!!.message ?: "")
        assertTrue(
            "Sui node must reject with an invalid-signature wording, got: ${error.message}",
            (error.message ?: "").contains("signature", ignoreCase = true),
        )
    }

    @Test
    fun broadcastAttempt_aptos() = runBlocking {
        val service = app().aptosService
        val account = service.account(aptosAddress)
        val gasPrice = service.gasPrice()
        val expiration = System.currentTimeMillis() / 1000 + AptosChains.TX_TTL_SECONDS
        // The LIVE sequence (not a fabricated too-new one):
        // probed live 9 Dec 2026, the fullnode ACCEPTS
        // future-sequence transactions into the mempool
        // (signature verified, balance an execution-time
        // check), so a too-new sequence proves nothing and
        // leaves a mempool entry behind. A correctly
        // sequenced, correctly signed transfer from this
        // unfunded account is instead rejected fast with
        // INSUFFICIENT_BALANCE_FOR_TRANSACTION_FEE — a
        // vm_error reached only after the signature
        // verifies (a garbage signature is rejected
        // INVALID_SIGNATURE; a too-low max_gas is rejected
        // MAX_GAS_UNITS_BELOW_MIN). That rejection is the
        // proof the endpoint is live and the submission
        // parses. The gas cap is 20,000, not 2,000: the
        // node rejects 2,000–5,100 as below the intrinsic
        // minimum for a transfer.
        val plan = NonEvmSigner.signAptosTransfer(
            mnemonic = SeedMaterial(mnemonic),
            accountIndex = 0,
            fromAddress = aptosAddress,
            toAddress = KeyEngine.aptosAddress(SeedMaterial(mnemonic), 1),
            amountOctas = 1L,
            sequenceNumber = account.sequence,
            maxGasAmount = AptosChains.MAX_GAS_AMOUNT,
            gasUnitPrice = gasPrice,
            expirationTimestampSecs = expiration,
        )
        val error = runCatching {
            service.broadcast(plan.submissionJson)
        }.exceptionOrNull()
        assertTrue("Aptos broadcast of an unfunded live-sequence send must be rejected by the node", error != null)
        assertNodeRejection("APT", error!!.message ?: "")
        assertTrue(
            "Aptos node must reject with an insufficient-balance wording, got: ${error.message}",
            (error.message ?: "").contains("insufficient", ignoreCase = true),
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
        scrollToRow("Sui")
        save("upstream-b4c-portfolio-sui.png")
        scrollToRow("Aptos")
        save("upstream-b4c-portfolio-aptos.png")
    }

    @Test
    fun suiDetailReceive_capture() {
        importWallet()
        scrollToRow("Sui")
        rule.onNodeWithText("Sui").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("nonevm-qr"), 20_000)
        // The address renders grouped (AddressFormat.grouped
        // — 4-character chunks), never as one raw string, so
        // the assertion pins the grouped form.
        assertTrue(
            rule.onAllNodesWithText(
                com.bawa.wallet.ui.AddressFormat.grouped(suiAddress),
            ).fetchSemanticsNodes().isNotEmpty(),
        )
        save("upstream-b4c-sui-receive.png")
    }

    @Test
    fun aptosDetailReceive_capture() {
        importWallet()
        scrollToRow("Aptos")
        rule.onNodeWithText("Aptos").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("nonevm-qr"), 20_000)
        assertTrue(
            rule.onAllNodesWithText(
                com.bawa.wallet.ui.AddressFormat.grouped(aptosAddress),
            ).fetchSemanticsNodes().isNotEmpty(),
        )
        save("upstream-b4c-aptos-receive.png")
    }
}
