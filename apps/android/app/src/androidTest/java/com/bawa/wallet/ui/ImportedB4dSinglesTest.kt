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
import com.bawa.wallet.nonevm.SinglesFees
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
import wallet.core.jni.Curve
import wallet.core.jni.Derivation
import wallet.core.jni.HDVersion
import wallet.core.jni.HDWallet
import wallet.core.jni.Purpose

/**
 * UPSTREAM-DATA Batch 4d (R6, real app + on-device): XRP,
 * Near, Stellar, Algorand, Polkadot, Cardano —
 * derivation against the independent Python vectors
 * (incl. the WalletCore-default arbitration), plan+sign
 * for all six chains with the signed transactions
 * written out for the offline Python signature verifier,
 * live balance/chain reads, broadcast-attempt proofs
 * (the node must reject an unfunded send — that
 * rejection IS the proof the broadcast endpoint is
 * live), and real-app captures into upstream-data/tourB4d/.
 *
 * TEST VECTORS: pure-Python derivation from the test
 * mnemonic "abandon"×23 + " art", account 0
 * (~/workspace/importedb4d-vectors.py) — not WalletCore
 * output. Cardano has no pure-Python derivation path
 * in the script (no BIP32-Ed25519), so its derivation
 * is arbitrated against WalletCore's own default
 * address plus the published spec vectors the JVM
 * test pins (the SS58 Alice vectors, the Cardanoscan
 * address) — see branches/IMPORTEDB4d-singles.md for the
 * per-chain method. (Polkadot's key IS pure-Python
 * derivable — SLIP-0010 ed25519, established by the
 * B4d reconciliation; the vectors script predates
 * that finding.)
 *
 * Account states (probed 9 Dec 2026): the XRP test
 * account exists but holds 999,964 drops — below the
 * 1-XRP reserve — with its master key disabled and a
 * regular key set; the NEAR test account holds ~1.405
 * NEAR; the Stellar, Algorand, Polkadot and Cardano
 * test accounts hold nothing. Every broadcast attempt
 * therefore signs a spend the account cannot fund (or,
 * for NEAR, a 100-NEAR spend against a ~1.4-NEAR
 * balance) and expects the node's rejection. The
 * assertions are >= 0 on balances and sequence, not
 * == 0 — the public test mnemonic's accounts could be
 * funded and used by anyone at any time (the TON
 * precedent in ImportedB4bTonTronTest).
 *
 * Polkadot runs on Asset Hub, not the relay chain
 * (the T1 networkId is "Polkadot Asset Hub"): the
 * runtime, genesis, header, account and broadcast
 * reads all go to the Asset Hub RPC.
 *
 * Cardano note: the test account holds no UTXOs, so
 * the sign test plans over a fabricated UTXO (tx hash
 * 32 zero bytes, 10,000,000 lovelace, our own address)
 * — WalletCore plans over any UTXO set, and the node
 * rejects the nonexistent input at broadcast, which
 * is the live-endpoint proof.
 */
@OptIn(ExperimentalTestApi::class)
class ImportedB4dSinglesTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private val xrpAddress = "rKxpJQ6hLWYbo7p1oo7WHjrcrRFv1TUQeC"
    private val xrpAddress1 = "rEWmLcu69zDU34a4inS1ws5BTEcwU2XJHk"
    private val nearAddress = "5cd11aa446d8db56ace1bd3781673e351af6481b86c4660a8acd424973f9827b"
    private val nearAddress1 = "a0c3dfd547d0f96cd0bdd6d682c164014dd7a60e9eb3ac7a3342d36f641bdc9d"
    private val nearPubkey = nearAddress
    private val xlmAddress = "GB3TCCIC6KLYKM72PX7KA6RNYC2BHC7DQYDMEAAN7PDMUZQD7UKJGSSY"
    private val xlmAddress1 = "GBDJ5GGW764LWDTKNYZWXFLOTLCTIFWQDEV2HGPRSCAIPLVRK5SVDXQZ"
    private val xlmPubkey =
        "77310902f2978533fa7dfea07a2dc0b4138be38606c2000dfbc6ca6603fd1493"
    private val algoAddress = "3DCHXKKTAQWB2PRAPY3IIMQ23F4J4Y2M57UCRV4ZBXRATQNAIYR7CPOPG4"
    private val algoAddress1 = "OMGXMTWHF5WMXMP4NEK2DJRBLDDKQLIJO5YATCUQEYKHKXTERJWUC42UVM"
    private val algoPubkey =
        "d8c47ba953042c1d3e207e3684321ad9789e634cefe828d7990de209c1a04623"

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun app(): WalletApplication =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
            as WalletApplication

    private fun importWallet() {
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

    private fun hex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }

    private fun writeArtefact(name: String, fields: List<String>) {
        val dir = InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        File(dir, name).writeText(fields.joinToString("|"))
    }

    @Test
    fun derivation_matchesPythonVectors() {
        // Our encoders agree with the independent vectors…
        assertEquals(xrpAddress, KeyEngine.xrpAddress(SeedMaterial(mnemonic), 0))
        assertEquals(xrpAddress1, KeyEngine.xrpAddress(SeedMaterial(mnemonic), 1))
        assertEquals(nearAddress, KeyEngine.nearAddress(SeedMaterial(mnemonic), 0))
        assertEquals(nearAddress1, KeyEngine.nearAddress(SeedMaterial(mnemonic), 1))
        assertEquals(xlmAddress, KeyEngine.xlmAddress(SeedMaterial(mnemonic), 0))
        assertEquals(xlmAddress1, KeyEngine.xlmAddress(SeedMaterial(mnemonic), 1))
        assertEquals(algoAddress, KeyEngine.algoAddress(SeedMaterial(mnemonic), 0))
        assertEquals(algoAddress1, KeyEngine.algoAddress(SeedMaterial(mnemonic), 1))
        assertEquals(nearPubkey, hex(KeyEngine.nearPublicKeyBytes(SeedMaterial(mnemonic), 0)))
        assertEquals(xlmPubkey, hex(KeyEngine.xlmPublicKeyBytes(SeedMaterial(mnemonic), 0)))
        assertEquals(algoPubkey, hex(KeyEngine.algoPublicKeyBytes(SeedMaterial(mnemonic), 0)))
        // …and with WalletCore's own default derivation.
        assertEquals(xrpAddress, KeyEngine.xrpAddressWalletCoreDefault(SeedMaterial(mnemonic)))
        assertEquals(nearAddress, KeyEngine.nearAddressWalletCoreDefault(SeedMaterial(mnemonic)))
        assertEquals(xlmAddress, KeyEngine.xlmAddressWalletCoreDefault(SeedMaterial(mnemonic)))
        assertEquals(algoAddress, KeyEngine.algoAddressWalletCoreDefault(SeedMaterial(mnemonic)))
        // Polkadot + Cardano: no pure-Python vector exists,
        // so the arbitration is WalletCore's own default
        // against our codec (the JVM test pins the codecs
        // against the published spec vectors).
        val dotAddress = KeyEngine.dotAddress(SeedMaterial(mnemonic), 0)
        assertEquals(dotAddress, KeyEngine.dotAddressWalletCoreDefault(SeedMaterial(mnemonic)))
        assertTrue("DOT address must be a prefix-0 SS58 address", dotAddress.startsWith("1"))
        assertTrue(
            "DOT address must differ by account",
            KeyEngine.dotAddress(SeedMaterial(mnemonic), 1) != dotAddress,
        )
        // Cardano keys come from the account xpub blob
        // (getPublicKeyEd25519Cardano on the payment
        // derived key): payment = blob[0..32], stake =
        // blob[64..96]. The earlier routes were both
        // wrong (getPublicKeyEd25519 is a different
        // scheme; getKeyByCurve returns null) — the
        // arbitration is the address itself: encodeBase
        // over the two blob keys must reproduce
        // WalletCore's own default address exactly,
        // which pins both Blake2b-224 hashes at once.
        // Proven byte-for-byte by the B4d reconciliation
        // probe (10 Dec 2026).
        val adaAddress = KeyEngine.adaAddress(SeedMaterial(mnemonic), 0)
        assertEquals(adaAddress, KeyEngine.adaAddressWalletCoreDefault(SeedMaterial(mnemonic)))
        assertTrue("ADA address must be a base address", adaAddress.startsWith("addr1"))
        assertTrue(
            "ADA address must differ by account",
            KeyEngine.adaAddress(SeedMaterial(mnemonic), 1) != adaAddress,
        )
        // Account separation on the four vector chains.
        assertTrue(KeyEngine.xrpAddress(SeedMaterial(mnemonic), 1) != xrpAddress)
        assertTrue(KeyEngine.nearAddress(SeedMaterial(mnemonic), 1) != nearAddress)
        assertTrue(KeyEngine.xlmAddress(SeedMaterial(mnemonic), 1) != xlmAddress)
        assertTrue(KeyEngine.algoAddress(SeedMaterial(mnemonic), 1) != algoAddress)
        // WalletCore's own coin table agrees with T1 on the
        // derivation paths and the SLIP-44 ids.
        // CoinType.value() is NOT asserted: it is
        // WalletCore's internal enum numbering, not SLIP-44
        // — and the SLIP-44 values are already pinned by the
        // JVM registry test and by the address equalities
        // above, which are the protocol-level proof the coin
        // types are right.
        assertEquals("m/44'/144'/0'/0/0", CoinType.XRP.derivationPath())
        assertEquals("m/44'/397'/0'", CoinType.NEAR.derivationPath())
        assertEquals("m/44'/148'/0'", CoinType.STELLAR.derivationPath())
        assertEquals("m/44'/283'/0'/0'/0'", CoinType.ALGORAND.derivationPath())
        assertEquals("m/44'/354'/0'/0'/0'", CoinType.POLKADOT.derivationPath())
        assertEquals("m/1852'/1815'/0'/0/0", CoinType.CARDANO.derivationPath())
        assertEquals(144, CoinType.XRP.slip44Id())
        assertEquals(397, CoinType.NEAR.slip44Id())
        assertEquals(148, CoinType.STELLAR.slip44Id())
        assertEquals(283, CoinType.ALGORAND.slip44Id())
        assertEquals(354, CoinType.POLKADOT.slip44Id())
        assertEquals(1815, CoinType.CARDANO.slip44Id())
    }

    /**
     * Signs a 1-drop XRP payment (with destination tag
     * 123456) against the live sequence and ledger index
     * and writes it out for the offline Python signature
     * verifier. The test account holds below the reserve,
     * so the signed transaction is a proof, not a send.
     */
    @Test
    fun signXrp_writeSignedTx() = runBlocking {
        val service = app().xrpService
        val account = service.accountInfo(xrpAddress)
        assertTrue("XRP test account must exist on-ledger", account.exists)
        assertTrue("XRP sequence must read >= 0", account.sequence >= 0)
        val fee = service.fee()
        assertTrue("XRP open-ledger fee must read > 0", fee.openLedgerFeeDrops > 0)
        val feeDrops = maxOf(fee.openLedgerFeeDrops, SinglesFees.XRP_MIN_FEE_DROPS)
        val lastLedger = (account.ledgerIndex + 20).toInt()
        val plan = NonEvmSigner.signXrpTransfer(
            mnemonic = SeedMaterial(mnemonic),
            accountIndex = 0,
            fromAddress = xrpAddress,
            toAddress = xrpAddress1,
            amountDrops = 1L,
            destinationTag = 123456L,
            feeDrops = feeDrops,
            sequence = account.sequence,
            lastLedgerSequence = lastLedger,
        )
        assertTrue("XRP signed blob expected", plan.signedTxHex.length > 100)
        assertEquals("XRP tx hash must be 64 uppercase hex", 64, plan.txHash.length)
        assertEquals(plan.txHash, plan.txHash.uppercase())
        writeArtefact(
            "upstream-b4d-xrp-signed.txt",
            listOf(
                "XRP", xrpAddress, xrpAddress1, "1", "123456",
                feeDrops.toString(), account.sequence.toString(), lastLedger.toString(),
                plan.txHash, plan.signedTxHex,
            ),
        )
    }

    /**
     * Signs a 1-yocto NEAR transfer against the live
     * nonce and block hash and writes it out for the
     * offline Python signature verifier. The nonce comes
     * from view_access_key_list (the first listed key):
     * the public test account's implicit key was
     * replaced by a third party (live probe 9 Dec 2026),
     * so OUR key is not on the account and a
     * view_access_key read for it is a node rejection.
     * The signed tx is still a genuine WalletCore
     * signature over a live block hash + live nonce.
     */
    @Test
    fun signNear_writeSignedTx() = runBlocking {
        val service = app().nearService
        val account = service.viewAccount(nearAddress)
        assertTrue("NEAR test account must exist on-chain", account.exists)
        assertTrue("NEAR balance must read >= 0", account.amountYocto.signum() >= 0)
        val listed = service.viewAccessKeyList(nearAddress)
        assertTrue("NEAR test account must hold at least one access key", listed.isNotEmpty())
        val listedNonce = listed.first().nonce
        assertTrue("NEAR listed nonce must read >= 0", listedNonce >= 0)
        val blockHash = service.latestBlockHash()
        assertEquals("NEAR block hash must be 32 bytes", 32, blockHash.size)
        val plan = NonEvmSigner.signNearTransfer(
            mnemonic = SeedMaterial(mnemonic),
            accountIndex = 0,
            signerId = nearAddress,
            receiverId = nearAddress1,
            amountYocto = BigInteger.ONE,
            nonce = listedNonce + 1,
            blockHash = blockHash,
        )
        assertTrue("NEAR signed tx expected", plan.signedTxBase64.length > 50)
        assertEquals("NEAR tx hash must be 64 hex", 64, plan.txHash.length)
        writeArtefact(
            "upstream-b4d-near-signed.txt",
            listOf(
                "NEAR", nearAddress, nearAddress1, "1",
                (listedNonce + 1).toString(), com.bawa.wallet.nonevm.Base58.encode(blockHash),
                plan.txHash, plan.signedTxBase64, nearPubkey,
            ),
        )
    }

    /**
     * Signs a 1-stroop Stellar payment (and a second one
     * with a text memo) and writes them out for the
     * offline Python signature verifier. The test account
     * does not exist on-chain, so the sequence is 0 and
     * the signed transactions are proofs, not sends.
     */
    @Test
    fun signStellar_writeSignedTx() = runBlocking {
        val service = app().stellarService
        val account = service.account(xlmAddress)
        assertFalse("Stellar test account must not exist on-chain", account.exists)
        val fee = maxOf(service.baseFeeStroops(), 100L)
        val plan = NonEvmSigner.signStellarTransfer(
            mnemonic = SeedMaterial(mnemonic),
            accountIndex = 0,
            fromAddress = xlmAddress,
            toAddress = xlmAddress1,
            amountStroops = 1L,
            memoText = null,
            sequence = account.sequence,
            feeStroops = fee.toInt(),
            destinationExists = true,
        )
        assertTrue("XLM envelope expected", plan.signedEnvelopeBase64.length > 50)
        assertEquals("XLM tx hash must be 64 hex", 64, plan.txHash.length)
        val memoPlan = NonEvmSigner.signStellarTransfer(
            mnemonic = SeedMaterial(mnemonic),
            accountIndex = 0,
            fromAddress = xlmAddress,
            toAddress = xlmAddress1,
            amountStroops = 1L,
            memoText = "test-memo",
            sequence = account.sequence,
            feeStroops = fee.toInt(),
            destinationExists = true,
        )
        assertTrue("XLM memo tx hash must differ", memoPlan.txHash != plan.txHash)
        writeArtefact(
            "upstream-b4d-xlm-signed.txt",
            listOf(
                "XLM", xlmAddress, xlmAddress1, "1", fee.toString(),
                account.sequence.toString(), plan.txHash, plan.signedEnvelopeBase64, xlmPubkey,
                "XLM-MEMO", xlmAddress, xlmAddress1, "1", "test-memo", fee.toString(),
                account.sequence.toString(), memoPlan.txHash, memoPlan.signedEnvelopeBase64, xlmPubkey,
            ),
        )
    }

    /**
     * Signs a 1-microAlgo payment against the live
     * transaction params and writes it out for the
     * offline Python signature verifier.
     */
    @Test
    fun signAlgorand_writeSignedTx() = runBlocking {
        val service = app().algorandService
        val account = service.account(algoAddress)
        assertTrue("ALGO balance must read >= 0", account.amountMicroAlgos >= 0)
        val params = service.txParams()
        assertTrue("ALGO min-fee must read > 0", params.minFeeMicroAlgos > 0)
        assertTrue("ALGO last-round must read > 0", params.lastRound > 0)
        val genesisHash = android.util.Base64.decode(params.genesisHashBase64, android.util.Base64.DEFAULT)
        assertEquals("ALGO genesis hash must be 32 bytes", 32, genesisHash.size)
        val plan = NonEvmSigner.signAlgorandTransfer(
            mnemonic = SeedMaterial(mnemonic),
            accountIndex = 0,
            toAddress = algoAddress1,
            amountMicroAlgos = 1L,
            firstRound = params.lastRound,
            lastRound = params.lastRound + 1000,
            feeMicroAlgos = maxOf(params.minFeeMicroAlgos, 1000L),
            genesisHash = genesisHash,
            genesisId = params.genesisId,
        )
        assertTrue("ALGO signed tx expected", plan.signedTxBase64.length > 50)
        assertEquals("ALGO txid must be 52-char base32", 52, plan.txId.length)
        writeArtefact(
            "upstream-b4d-algo-signed.txt",
            listOf(
                "ALGO", algoAddress, algoAddress1, "1",
                params.lastRound.toString(), (params.lastRound + 1000).toString(),
                maxOf(params.minFeeMicroAlgos, 1000L).toString(),
                plan.txId, plan.signedTxBase64, algoPubkey,
            ),
        )
    }

    /**
     * Signs a 1-planck Polkadot (Asset Hub) transfer
     * against the live runtime, header and account and
     * writes it out for the offline Python signature
     * verifier (which decodes the extrinsic and checks
     * the call, the era and the amount).
     */
    @Test
    fun signPolkadot_writeSignedTx() = runBlocking {
        val service = app().polkadotService
        val runtime = service.runtimeVersion()
        assertTrue("DOT spec version must read > 0", runtime.specVersion > 0)
        assertTrue("DOT transaction version must read > 0", runtime.transactionVersion > 0)
        val genesisHash = service.blockHash(0L)
        assertEquals("DOT genesis hash must be 0x + 64 hex", 66, genesisHash.length)
        val header = service.header()
        assertTrue("DOT header number must read > 0", header.number > 0)
        val pubkey = KeyEngine.dotPublicKeyBytes(SeedMaterial(mnemonic), 0)
        val account = service.accountInfo(pubkey)
        assertTrue("DOT nonce must read >= 0", account.nonce >= 0)
        val plan = NonEvmSigner.signPolkadotTransfer(
            mnemonic = SeedMaterial(mnemonic),
            accountIndex = 0,
            toAddress = KeyEngine.dotAddress(SeedMaterial(mnemonic), 1),
            valuePlancks = BigInteger.ONE,
            nonce = account.nonce,
            specVersion = runtime.specVersion,
            transactionVersion = runtime.transactionVersion,
            blockHash = com.bawa.wallet.chains.Hex.hexToBytes(header.hash),
            genesisHash = com.bawa.wallet.chains.Hex.hexToBytes(genesisHash),
            eraBlockNumber = header.number,
            eraPeriod = 64L,
        )
        assertTrue("DOT signed extrinsic expected", plan.signedExtrinsicHex.length > 100)
        assertEquals("DOT tx hash must be 64 hex", 64, plan.txHash.length)
        writeArtefact(
            "upstream-b4d-dot-signed.txt",
            listOf(
                "DOT", KeyEngine.dotAddress(SeedMaterial(mnemonic), 0), KeyEngine.dotAddress(SeedMaterial(mnemonic), 1), "1",
                account.nonce.toString(), runtime.specVersion.toString(),
                runtime.transactionVersion.toString(), header.hash, genesisHash,
                header.number.toString(), "64",
                plan.txHash, plan.signedExtrinsicHex, hex(pubkey),
            ),
        )
    }

    /**
     * Plans + signs a 1-ADA Cardano transfer over a
     * fabricated UTXO (see the class note — the test
     * account holds no UTXOs) and writes it out for the
     * offline Python signature verifier.
     */
    @Test
    fun signCardano_writeSignedTx() = runBlocking {
        val service = app().cardanoService
        val info = service.addressInfo(KeyEngine.adaAddress(SeedMaterial(mnemonic), 0))
        assertTrue("ADA balance must read >= 0", info.balanceLovelace >= 0)
        val tip = service.tip()
        assertTrue("ADA tip slot must read > 0", tip.slot > 0)
        val fabricated = NonEvmSigner.CardanoUtxoInput(
            txHashHex = "00".repeat(32),
            outputIndex = 0L,
            amountLovelace = 10_000_000L,
            address = KeyEngine.adaAddress(SeedMaterial(mnemonic), 0),
        )
        val plan = NonEvmSigner.planAndSignCardanoTransfer(
            mnemonic = SeedMaterial(mnemonic),
            accountIndex = 0,
            fromAddress = KeyEngine.adaAddress(SeedMaterial(mnemonic), 0),
            toAddress = KeyEngine.adaAddress(SeedMaterial(mnemonic), 1),
            amountLovelace = 1_000_000L,
            utxos = listOf(fabricated),
            ttl = tip.slot + 3600,
        )
        assertTrue("ADA signed tx expected", plan.signedTxHex.length > 100)
        assertEquals("ADA txid must be 64 hex", 64, plan.txId.length)
        assertTrue("ADA fee must read > 0", plan.feeLovelace > 0)
        writeArtefact(
            "upstream-b4d-ada-signed.txt",
            listOf(
                "ADA", KeyEngine.adaAddress(SeedMaterial(mnemonic), 0), KeyEngine.adaAddress(SeedMaterial(mnemonic), 1),
                "1000000", plan.feeLovelace.toString(), (tip.slot + 3600).toString(),
                plan.txId, plan.signedTxHex,
                fabricated.txHashHex, fabricated.outputIndex.toString(),
                fabricated.amountLovelace.toString(),
            ),
        )
    }

    @Test
    fun liveBalanceReads() = runBlocking {
        val xrp = app().xrpService.accountInfo(xrpAddress)
        assertTrue("XRP balance must read >= 0", xrp.balanceDrops.signum() >= 0)
        val near = app().nearService.viewAccount(nearAddress)
        assertTrue("NEAR balance must read >= 0", near.amountYocto.signum() >= 0)
        val xlm = app().stellarService.account(xlmAddress)
        assertTrue("XLM balance must read >= 0", xlm.balanceStroops >= 0)
        val algo = app().algorandService.account(algoAddress)
        assertTrue("ALGO balance must read >= 0", algo.amountMicroAlgos >= 0)
        val dot = app().polkadotService.accountInfo(KeyEngine.dotPublicKeyBytes(SeedMaterial(mnemonic), 0))
        assertTrue("DOT balance must read >= 0", dot.freePlancks.signum() >= 0)
        // The known live Asset Hub sender (nonce 296 at
        // probe time) — reading it validates the whole
        // storage-key path (twox128 prefixes +
        // blake2b-128-concat) against a real on-chain
        // account. The nonce only grows, so the
        // assertion is > 0, not == 296.
        val knownSender = app().polkadotService.accountInfo(
            com.bawa.wallet.chains.Hex.hexToBytes(
                "97eadfd45bd71975ae5e8fe3edc322de90cc23b0fbaff5e4e986c9a79d8e0591",
            ),
        )
        assertTrue("DOT known sender must exist on Asset Hub", knownSender.exists)
        assertTrue("DOT known sender nonce must read > 0", knownSender.nonce > 0)
        val ada = app().cardanoService.addressInfo(KeyEngine.adaAddress(SeedMaterial(mnemonic), 0))
        assertTrue("ADA balance must read >= 0", ada.balanceLovelace >= 0)
    }

    @Test
    fun liveChainReads() = runBlocking {
        val xrpFee = app().xrpService.fee()
        assertTrue("XRP fee must read > 0", xrpFee.openLedgerFeeDrops > 0)
        assertTrue("XRP ledger index must read > 0", xrpFee.ledgerIndex > 0)
        assertTrue("NEAR gas price must read > 0", app().nearService.gasPrice().signum() > 0)
        assertTrue("NEAR block height must read > 0", app().nearService.latestBlockHeight() > 0)
        assertTrue("XLM base fee must read > 0", app().stellarService.baseFeeStroops() > 0)
        assertTrue("XLM last ledger must read > 0", app().stellarService.lastLedger() > 0)
        val algoParams = app().algorandService.txParams()
        assertTrue("ALGO min-fee must read > 0", algoParams.minFeeMicroAlgos > 0)
        assertEquals("mainnet-v1.0", algoParams.genesisId)
        assertTrue("DOT runtime must read > 0", app().polkadotService.runtimeVersion().specVersion > 0)
        assertTrue("DOT header must read > 0", app().polkadotService.header().number > 0)
        val adaParams = app().cardanoService.epochParams()
        assertEquals("ADA min_fee_a must read 44", 44L, adaParams.minFeeA)
        assertEquals("ADA min_fee_b must read 155381", 155381L, adaParams.minFeeB)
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
                lower.contains("invalid") || lower.contains("master") ||
                lower.contains("disabled") || lower.contains("auth") ||
                lower.contains("utxo") || lower.contains("input") ||
                lower.contains("existential") || lower.contains("1010"),
        )
    }

    @Test
    fun broadcastAttempt_xrp() = runBlocking {
        val service = app().xrpService
        val account = service.accountInfo(xrpAddress)
        val fee = service.fee()
        val plan = NonEvmSigner.signXrpTransfer(
            mnemonic = SeedMaterial(mnemonic),
            accountIndex = 0,
            fromAddress = xrpAddress,
            toAddress = xrpAddress1,
            amountDrops = 1L,
            destinationTag = null,
            feeDrops = maxOf(fee.openLedgerFeeDrops, 12L),
            sequence = account.sequence,
            lastLedgerSequence = (account.ledgerIndex + 20).toInt(),
        )
        // The test account is below the 1-XRP reserve with
        // its master key disabled: the node must reject the
        // spend (a below-reserve and/or disabled-key
        // wording), never a rate limit.
        val error = runCatching { service.broadcast(plan.signedTxHex) }.exceptionOrNull()
        assertTrue("XRP broadcast of a below-reserve spend must be rejected by the node", error != null)
        assertNodeRejection("XRP", error!!.message ?: "")
    }

    @Test
    fun broadcastAttempt_near() = runBlocking {
        val service = app().nearService
        // The nonce comes from view_access_key_list: the
        // public test account's implicit key was replaced
        // by a third party (live probe 9 Dec 2026), so
        // the node must reject the signed tx with an
        // access-key wording — that rejection, from the
        // live endpoint, is the proof the broadcast path
        // is wired. A real user's own key IS on their
        // account, so production send is unaffected.
        val listed = service.viewAccessKeyList(nearAddress)
        assertTrue("NEAR test account must hold at least one access key", listed.isNotEmpty())
        val blockHash = service.latestBlockHash()
        // 100 NEAR against a ~1.4-NEAR balance.
        val plan = NonEvmSigner.signNearTransfer(
            mnemonic = SeedMaterial(mnemonic),
            accountIndex = 0,
            signerId = nearAddress,
            receiverId = nearAddress1,
            amountYocto = BigInteger.valueOf(100L).multiply(BigInteger.TEN.pow(24)),
            nonce = listed.first().nonce + 1,
            blockHash = blockHash,
        )
        val error = runCatching { service.broadcast(plan.signedTxBase64) }.exceptionOrNull()
        assertTrue("NEAR broadcast of a 100-NEAR spend must be rejected by the node", error != null)
        // Since the B4d reconciliation fix, a parsed RPC
        // error is a definitive rejection: broadcast()
        // throws the node's own wording directly instead
        // of failing over and wrapping it in an
        // "unreachable" shell. The assertions still read
        // the whole cause chain so either shape is read
        // the same way.
        val fullMessage = generateSequence(error) { it.cause }
            .joinToString(" | ") { it.message ?: "" }
        assertNodeRejection("NEAR", fullMessage)
        assertTrue(
            "NEAR node must reject with an access-key wording, got: $fullMessage",
            fullMessage.contains("access key", ignoreCase = true) ||
                fullMessage.contains("AccessKeyNotFound", ignoreCase = true) ||
                fullMessage.contains("InvalidAccessKeyError", ignoreCase = true) ||
                fullMessage.contains("does not exist", ignoreCase = true),
        )
    }

    @Test
    fun broadcastAttempt_stellar() = runBlocking {
        val service = app().stellarService
        val fee = maxOf(service.baseFeeStroops(), 100L)
        val plan = NonEvmSigner.signStellarTransfer(
            mnemonic = SeedMaterial(mnemonic),
            accountIndex = 0,
            fromAddress = xlmAddress,
            toAddress = xlmAddress1,
            amountStroops = 1L,
            memoText = null,
            sequence = 0L,
            feeStroops = fee.toInt(),
            destinationExists = true,
        )
        // The source account does not exist: Horizon must
        // answer 400 with tx_no_source_account.
        val error = runCatching { service.broadcast(plan.signedEnvelopeBase64) }.exceptionOrNull()
        assertTrue("Stellar broadcast from an unfunded account must be rejected by Horizon", error != null)
        assertNodeRejection("XLM", error!!.message ?: "")
        assertTrue(
            "Horizon must reject with tx_no_source_account, got: ${error.message}",
            (error.message ?: "").contains("tx_no_source_account"),
        )
    }

    @Test
    fun broadcastAttempt_algorand() = runBlocking {
        val service = app().algorandService
        val params = service.txParams()
        val genesisHash = android.util.Base64.decode(params.genesisHashBase64, android.util.Base64.DEFAULT)
        val plan = NonEvmSigner.signAlgorandTransfer(
            mnemonic = SeedMaterial(mnemonic),
            accountIndex = 0,
            toAddress = algoAddress1,
            amountMicroAlgos = 1L,
            firstRound = params.lastRound,
            lastRound = params.lastRound + 1000,
            feeMicroAlgos = maxOf(params.minFeeMicroAlgos, 1000L),
            genesisHash = genesisHash,
            genesisId = params.genesisId,
        )
        // The sender holds 0 ALGO: algod must reject the
        // spend, never a rate limit.
        val error = runCatching { service.broadcast(plan.signedTxBase64) }.exceptionOrNull()
        assertTrue("Algorand broadcast of an unfunded spend must be rejected by the node", error != null)
        assertNodeRejection("ALGO", error!!.message ?: "")
    }

    @Test
    fun broadcastAttempt_polkadot() = runBlocking {
        val service = app().polkadotService
        val runtime = service.runtimeVersion()
        val genesisHash = service.blockHash(0L)
        val header = service.header()
        val account = service.accountInfo(KeyEngine.dotPublicKeyBytes(SeedMaterial(mnemonic), 0))
        val plan = NonEvmSigner.signPolkadotTransfer(
            mnemonic = SeedMaterial(mnemonic),
            accountIndex = 0,
            toAddress = KeyEngine.dotAddress(SeedMaterial(mnemonic), 1),
            valuePlancks = BigInteger.ONE,
            nonce = account.nonce,
            specVersion = runtime.specVersion,
            transactionVersion = runtime.transactionVersion,
            blockHash = com.bawa.wallet.chains.Hex.hexToBytes(header.hash),
            genesisHash = com.bawa.wallet.chains.Hex.hexToBytes(genesisHash),
            eraBlockNumber = header.number,
            eraPeriod = 64L,
        )
        // The sender holds 0 DOT on Asset Hub: the node
        // must reject the extrinsic (1010 InsufficientBalance
        // when the call and era are right — any other
        // rejection code names the format fault instead).
        val error = runCatching {
            service.broadcast("0x" + plan.signedExtrinsicHex)
        }.exceptionOrNull()
        assertTrue("Polkadot broadcast of an unfunded spend must be rejected by the node", error != null)
        assertNodeRejection("DOT", error!!.message ?: "")
    }

    @Test
    fun broadcastAttempt_cardano() = runBlocking {
        val service = app().cardanoService
        val tip = service.tip()
        val fabricated = NonEvmSigner.CardanoUtxoInput(
            txHashHex = "00".repeat(32),
            outputIndex = 0L,
            amountLovelace = 10_000_000L,
            address = KeyEngine.adaAddress(SeedMaterial(mnemonic), 0),
        )
        val plan = NonEvmSigner.planAndSignCardanoTransfer(
            mnemonic = SeedMaterial(mnemonic),
            accountIndex = 0,
            fromAddress = KeyEngine.adaAddress(SeedMaterial(mnemonic), 0),
            toAddress = KeyEngine.adaAddress(SeedMaterial(mnemonic), 1),
            amountLovelace = 1_000_000L,
            utxos = listOf(fabricated),
            ttl = tip.slot + 3600,
        )
        // The input UTXO does not exist: Koios must reject
        // the submission, never a rate limit.
        val error = runCatching { service.broadcast(plan.signedTxHex) }.exceptionOrNull()
        assertTrue("Cardano broadcast of a fabricated-UTXO spend must be rejected by the node", error != null)
        assertNodeRejection("ADA", error!!.message ?: "")
    }

    /** Scrolls the named portfolio row into view, retrying
     *  while the background refresh still publishes the
     *  rows. No waitUntil on the text first: the list is a
     *  LazyColumn, so an off-screen row is not in the
     *  semantics tree until the scroll composes it.
     *
     *  A row whose priced value is above zero and below
     *  $1 sits in the collapsed "Small balances" group
     *  (HomeListPolicy.isSmallBalance) — the test XRP
     *  account holds ~1 XRP ≈ $0.81, so the XRP row is
     *  in that group, NOT the main list. When the plain
     *  scroll misses, this helper scrolls to the group
     *  header, expands it, and scrolls again. (The B4d
     *  reconciliation established this by a semantics
     *  walk: the group held XRP, Solana, Algorand and
     *  Near; the asset count rose 56 → 60 on expansion.) */
    private fun scrollToRow(name: String) {
        fun tryScroll(): Boolean {
            // Try EVERY scrollable container, not just
            // the first hasScrollAction() match: the
            // first match is not necessarily the asset
            // LazyColumn.
            val count = rule.onAllNodes(hasScrollAction())
                .fetchSemanticsNodes().size
            for (i in 0 until count) {
                val ok = runCatching {
                    rule.onAllNodes(hasScrollAction())[i]
                        .performScrollToNode(hasText(name))
                }.isSuccess
                if (ok) return true
            }
            return false
        }
        var found = false
        repeat(6) {
            if (!found) {
                found = tryScroll()
                if (!found) Thread.sleep(5_000)
            }
        }
        if (!found) {
            // Expand the small-balances group, then retry.
            val header = rule.onAllNodesWithText("Small balances", substring = true)
                .fetchSemanticsNodes()
            if (header.isNotEmpty()) {
                runCatching {
                    rule.onAllNodes(hasScrollAction())[0]
                        .performScrollToNode(hasText("Small balances", substring = true))
                }
                runCatching {
                    rule.onAllNodesWithText("Small balances", substring = true)[0]
                        .performClick()
                }
                Thread.sleep(2_000)
                repeat(6) {
                    if (!found) {
                        found = tryScroll()
                        if (!found) Thread.sleep(3_000)
                    }
                }
            }
        }
        if (!found) {
            // Diagnostic capture: what the portfolio
            // actually shows when the row never appears
            // (kept in tourB4d only when a run fails).
            runCatching { save("upstream-b4d-portfolio-debug.png") }
        }
        assertTrue("portfolio row $name never appeared", found)
        Thread.sleep(2_000)
    }

    @Test
    fun portfolioShowsNewChains_capture() {
        importWallet()
        scrollToRow("XRP")
        save("upstream-b4d-portfolio-xrp.png")
        scrollToRow("Cardano")
        save("upstream-b4d-portfolio-cardano.png")
    }

    @Test
    fun xrpDetailReceive_capture() {
        importWallet()
        scrollToRow("XRP")
        rule.onNodeWithText("XRP").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("nonevm-qr"), 20_000)
        assertTrue(
            rule.onAllNodesWithText(
                com.bawa.wallet.ui.AddressFormat.grouped(xrpAddress),
            ).fetchSemanticsNodes().isNotEmpty(),
        )
        save("upstream-b4d-xrp-receive.png")
    }
}
