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
import com.bawa.wallet.nonevm.CosmosAddress
import com.bawa.wallet.nonevm.CosmosChains
import com.bawa.wallet.nonevm.NonEvmSigner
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
 * UPSTREAM-DATA Batch 4a (R1, real app + on-device): the
 * eight Cosmos chains — derivation against the independent
 * Python vectors (incl. the Injective keccak/hash160
 * arbitration), plan+sign for every chain with the signed
 * transactions written out for the offline Python signature
 * verifier, live balance/account reads, broadcast-attempt
 * proofs (the node must reject an unfunded send — that
 * rejection IS the proof the broadcast endpoint is live),
 * and real-app captures into upstream-data/tourB4a/.
 *
 * TEST VECTORS: pure-Python BIP39/BIP32/secp256k1 from the
 * test mnemonic "abandon"×23 + " art", account 0
 * (~/workspace/importedb4a-vectors.py) — not WalletCore output.
 * The Cosmos Hub vector is additionally confirmed by the
 * chain itself: the LCD reports the pubkey
 * 02ba66a84c… for cosmos1r5v5…, exactly the vector's
 * compressed public key.
 */
@OptIn(ExperimentalTestApi::class)
class ImportedB4aCosmosTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private val atomAddress = "cosmos1r5v5srda7xfth3hn2s26txvrcrntldjumt8mhl"
    private val osmoAddress = "osmo1r5v5srda7xfth3hn2s26txvrcrntldjuns5tpd"
    private val tiaAddress = "celestia1r5v5srda7xfth3hn2s26txvrcrntldju2pktdj"
    private val injHash160Address = "inj1ucpjdmp8yfpzs4hq82csm50wu79k9x4gvlekws"
    private val injKeccakAddress = "inj17fuv7k0c9mw0suwkxreganyq2me9c8xmna9hem"
    private val seiAddress = "sei1r5v5srda7xfth3hn2s26txvrcrntldjuk8kd37"
    private val runeAddress = "thor1tzqpazne9ku5ds4jghr94qy2ry2xf7qp33l4kv"
    private val cacaoAddress = "maya1tzqpazne9ku5ds4jghr94qy2ry2xf7qp3xpequ"
    private val nobleAddress = "noble1r5v5srda7xfth3hn2s26txvrcrntldjungjn03"

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun app(): WalletApplication =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
            as WalletApplication

    private fun importWallet() {
        // Same three launch states as ImportedB3UtxoChainsTest:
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
        assertEquals(atomAddress, KeyEngine.cosmosAddress(SeedMaterial(mnemonic), 0))
        assertEquals(osmoAddress, KeyEngine.osmosisAddress(SeedMaterial(mnemonic), 0))
        assertEquals(tiaAddress, KeyEngine.celestiaAddress(SeedMaterial(mnemonic), 0))
        assertEquals(injKeccakAddress, KeyEngine.injectiveAddress(SeedMaterial(mnemonic), 0))
        assertEquals(seiAddress, KeyEngine.seiCosmosAddress(SeedMaterial(mnemonic), 0))
        assertEquals(runeAddress, KeyEngine.thorchainAddress(SeedMaterial(mnemonic), 0))
        assertEquals(cacaoAddress, KeyEngine.mayachainAddress(SeedMaterial(mnemonic), 0))
        assertEquals(nobleAddress, KeyEngine.nobleAddress(SeedMaterial(mnemonic), 0))
        // …and with WalletCore's own default derivation.
        assertEquals(atomAddress, KeyEngine.cosmosAddressWalletCoreDefault(SeedMaterial(mnemonic)))
        assertEquals(osmoAddress, KeyEngine.osmosisAddressWalletCoreDefault(SeedMaterial(mnemonic)))
        assertEquals(injKeccakAddress, KeyEngine.injectiveAddressWalletCoreDefault(SeedMaterial(mnemonic)))
        assertEquals(seiAddress, KeyEngine.seiCosmosAddressWalletCoreDefault(SeedMaterial(mnemonic)))
        assertEquals(runeAddress, KeyEngine.thorchainAddressWalletCoreDefault(SeedMaterial(mnemonic)))
        assertEquals(nobleAddress, KeyEngine.nobleAddressWalletCoreDefault(SeedMaterial(mnemonic)))
        // The two path-sibling chains have no WalletCore
        // coin type of their own: their defaults are the
        // sibling coin's default, re-encoded under their
        // own hrp (the key is the same either way).
        assertEquals(
            tiaAddress,
            CosmosAddress.convert(KeyEngine.cosmosAddressWalletCoreDefault(SeedMaterial(mnemonic)), "celestia"),
        )
        assertEquals(
            cacaoAddress,
            CosmosAddress.convert(KeyEngine.thorchainAddressWalletCoreDefault(SeedMaterial(mnemonic)), "maya"),
        )
        // The Injective arbitration: WalletCore's default is
        // the keccak/ethsecp256k1 address — the same key as
        // the EVM test account 0xF278…1cdb — NOT the
        // hash160 candidate.
        assertTrue(KeyEngine.injectiveAddress(SeedMaterial(mnemonic), 0) != injHash160Address)
        // Account separation on every chain.
        assertTrue(KeyEngine.cosmosAddress(SeedMaterial(mnemonic), 1) != atomAddress)
        assertTrue(KeyEngine.osmosisAddress(SeedMaterial(mnemonic), 1) != osmoAddress)
        assertTrue(KeyEngine.celestiaAddress(SeedMaterial(mnemonic), 1) != tiaAddress)
        assertTrue(KeyEngine.injectiveAddress(SeedMaterial(mnemonic), 1) != injKeccakAddress)
        assertTrue(KeyEngine.seiCosmosAddress(SeedMaterial(mnemonic), 1) != seiAddress)
        assertTrue(KeyEngine.thorchainAddress(SeedMaterial(mnemonic), 1) != runeAddress)
        assertTrue(KeyEngine.mayachainAddress(SeedMaterial(mnemonic), 1) != cacaoAddress)
        assertTrue(KeyEngine.nobleAddress(SeedMaterial(mnemonic), 1) != nobleAddress)
        // WalletCore's own coin table agrees with T1 on the
        // address prefixes (hrp). CoinType.value() is NOT
        // asserted: it is WalletCore's internal enum
        // numbering, not SLIP-44 — in 4.8.4 OSMOSIS.value()
        // returns 10000118, not 459 — and the SLIP-44 values
        // are already pinned by the JVM registry test and by
        // the address equalities above, which are the
        // protocol-level proof the coin types are right.
        assertEquals("cosmos", CoinType.COSMOS.hrp().toString())
        assertEquals("osmo", CoinType.OSMOSIS.hrp().toString())
        assertEquals("inj", CoinType.NATIVEINJECTIVE.hrp().toString())
        assertEquals("thor", CoinType.THORCHAIN.hrp().toString())
        assertEquals("sei", CoinType.SEI.hrp().toString())
        assertEquals("noble", CoinType.NOBLE.hrp().toString())
    }

    /** Signs a 1-base-unit MsgSend for every chain (the
     *  test accounts hold no funds, so the signed
     *  transactions are proofs, not sends) and writes the
     *  full signed transactions to the external files dir
     *  for the offline Python signature verifier. The ATOM
     *  and OSMO accounts are real (read live); the other
     *  six do not exist on-chain, so a fabricated
     *  (1, 0) account number/sequence is used there. */
    @Test
    fun signAllChains_writeSignedTxs() = runBlocking {
        val app = app()
        val from = mapOf(
            "ATOM" to atomAddress, "OSMO" to osmoAddress, "TIA" to tiaAddress,
            "INJ" to injKeccakAddress, "SEI" to seiAddress, "RUNE" to runeAddress,
            "CACAO" to cacaoAddress, "NOBLE" to nobleAddress,
        )
        val to = mapOf(
            "ATOM" to KeyEngine.cosmosAddress(SeedMaterial(mnemonic), 1),
            "OSMO" to KeyEngine.osmosisAddress(SeedMaterial(mnemonic), 1),
            "TIA" to KeyEngine.celestiaAddress(SeedMaterial(mnemonic), 1),
            "INJ" to KeyEngine.injectiveAddress(SeedMaterial(mnemonic), 1),
            "SEI" to KeyEngine.seiCosmosAddress(SeedMaterial(mnemonic), 1),
            "RUNE" to KeyEngine.thorchainAddress(SeedMaterial(mnemonic), 1),
            "CACAO" to KeyEngine.mayachainAddress(SeedMaterial(mnemonic), 1),
            "NOBLE" to KeyEngine.nobleAddress(SeedMaterial(mnemonic), 1),
        )
        val lines = mutableListOf<String>()
        for (chain in CosmosChains.ALL) {
            val (accountNumber, sequence) = when (chain.kind) {
                "ATOM", "OSMO" -> {
                    val account = app.cosmosServiceByKind.getValue(chain.kind)
                        .account(from.getValue(chain.kind))
                    account.accountNumber to account.sequence
                }
                else -> 1L to 0L
            }
            val plan = NonEvmSigner.signCosmosTransfer(
                mnemonic = SeedMaterial(mnemonic),
                accountIndex = 0,
                chain = chain,
                fromAddress = from.getValue(chain.kind),
                toAddress = to.getValue(chain.kind),
                amountBaseUnits = BigInteger.ONE,
                accountNumber = accountNumber,
                sequence = sequence,
            )
            assertEquals(chain.kind, chain.feeBaseUnits, plan.feeBaseUnits)
            assertTrue("${chain.kind} signed tx expected", plan.signedTxBase64.length > 100)
            assertEquals("${chain.kind} tx hash must be 64 hex", 64, plan.txHash.length)
            assertEquals("${chain.kind} signature must be 64 bytes (128 hex)", 128, plan.signatureHex.length)
            lines.add(
                listOf(
                    chain.kind, from.getValue(chain.kind), to.getValue(chain.kind),
                    "1", plan.feeBaseUnits.toString(), chain.chainId,
                    accountNumber.toString(), sequence.toString(),
                    plan.txHash, plan.signatureHex, plan.signedTxBase64,
                ).joinToString("|"),
            )
        }
        val dir = InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        File(dir, "upstream-b4a-signed-txs.txt").writeText(lines.joinToString("\n"))
    }

    @Test
    fun liveBalanceReads() = runBlocking {
        val app = app()
        val addresses = mapOf(
            "ATOM" to atomAddress, "OSMO" to osmoAddress, "TIA" to tiaAddress,
            "INJ" to injKeccakAddress, "SEI" to seiAddress, "RUNE" to runeAddress,
            "CACAO" to cacaoAddress, "NOBLE" to nobleAddress,
        )
        for (chain in CosmosChains.ALL) {
            val balance = app.cosmosServiceByKind.getValue(chain.kind)
                .balanceBaseUnits(addresses.getValue(chain.kind))
            assertTrue("${chain.kind} balance must read >= 0", balance.signum() >= 0)
        }
    }

    @Test
    fun liveAccountReads() = runBlocking {
        val app = app()
        // The two funded-history accounts: the account
        // numbers never change; the sequences only grow
        // (the vectors were read at sequence 7 / 25).
        val atom = app.cosmosServiceByKind.getValue("ATOM").account(atomAddress)
        assertEquals(1_236_783L, atom.accountNumber)
        assertTrue(atom.sequence >= 7L)
        val osmo = app.cosmosServiceByKind.getValue("OSMO").account(osmoAddress)
        assertEquals(619_950L, osmo.accountNumber)
        assertTrue(osmo.sequence >= 25L)
        // The other six test accounts do not exist on-chain
        // (unfunded): the LCD answers 404, and the service
        // throws rather than inventing an account.
        for (kind in listOf("TIA", "INJ", "SEI", "RUNE", "CACAO", "NOBLE")) {
            val address = when (kind) {
                "TIA" -> tiaAddress
                "INJ" -> injKeccakAddress
                "SEI" -> seiAddress
                "RUNE" -> runeAddress
                "CACAO" -> cacaoAddress
                else -> nobleAddress
            }
            val thrown = runCatching {
                app.cosmosServiceByKind.getValue(kind).account(address)
            }.exceptionOrNull()
            assertTrue("$kind test account must not exist on-chain", thrown != null)
        }
    }

    /** Signs a 1-base-unit MsgSend for [kind] and
     *  broadcasts it: the node MUST reject it (the test
     *  account holds no funds) — that rejection, naming
     *  the shortfall, is the proof the broadcast endpoint
     *  is live. Returns the rejection text for the caller
     *  to pin. */
    private fun broadcastRejection(
        kind: String,
        from: String,
        to: String,
        accountNumber: Long,
        sequence: Long,
    ): String {
        val chain = CosmosChains.byKind(kind)!!
        val plan = NonEvmSigner.signCosmosTransfer(
            mnemonic = SeedMaterial(mnemonic),
            accountIndex = 0,
            chain = chain,
            fromAddress = from,
            toAddress = to,
            amountBaseUnits = BigInteger.ONE,
            accountNumber = accountNumber,
            sequence = sequence,
        )
        val app = app()
        val error = runBlocking {
            runCatching {
                app.cosmosServiceByKind.getValue(kind).broadcast(plan.signedTxBase64)
            }.exceptionOrNull()
        }
        assertTrue(
            "$kind broadcast of an unfunded send must be rejected by the node",
            error != null,
        )
        return error!!.message ?: ""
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
            "$kind node must reject with an insufficient-funds/account-style error, got: $message",
            lower.contains("insufficient") || lower.contains("account") ||
                lower.contains("sequence") || lower.contains("not found") ||
                lower.contains("mismatch") || lower.contains("does not exist") ||
                lower.contains("unknown address"),
        )
    }

    @Test
    fun broadcastAttempt_atom() = runBlocking {
        val account = app().cosmosServiceByKind.getValue("ATOM").account(atomAddress)
        assertNodeRejection(
            "ATOM",
            broadcastRejection(
                "ATOM", atomAddress, KeyEngine.cosmosAddress(SeedMaterial(mnemonic), 1),
                account.accountNumber, account.sequence,
            ),
        )
    }

    @Test
    fun broadcastAttempt_osmo() = runBlocking {
        val account = app().cosmosServiceByKind.getValue("OSMO").account(osmoAddress)
        assertNodeRejection(
            "OSMO",
            broadcastRejection(
                "OSMO", osmoAddress, KeyEngine.osmosisAddress(SeedMaterial(mnemonic), 1),
                account.accountNumber, account.sequence,
            ),
        )
    }

    @Test
    fun broadcastAttempt_otherChains() {
        // The six unfunded chains: fabricated (1, 0)
        // account/sequence — the node rejects at the
        // account lookup, which still proves the endpoint
        // parsed and ante-checked the transaction.
        val cases = listOf(
            Triple("TIA", tiaAddress, KeyEngine.celestiaAddress(SeedMaterial(mnemonic), 1)),
            Triple("INJ", injKeccakAddress, KeyEngine.injectiveAddress(SeedMaterial(mnemonic), 1)),
            Triple("SEI", seiAddress, KeyEngine.seiCosmosAddress(SeedMaterial(mnemonic), 1)),
            Triple("RUNE", runeAddress, KeyEngine.thorchainAddress(SeedMaterial(mnemonic), 1)),
            Triple("CACAO", cacaoAddress, KeyEngine.mayachainAddress(SeedMaterial(mnemonic), 1)),
            Triple("NOBLE", nobleAddress, KeyEngine.nobleAddress(SeedMaterial(mnemonic), 1)),
        )
        for ((kind, from, to) in cases) {
            assertNodeRejection(kind, broadcastRejection(kind, from, to, 1L, 0L))
        }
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
        scrollToRow("Cosmos Hub")
        save("upstream-b4a-portfolio-cosmos.png")
    }

    @Test
    fun atomDetailReceive_capture() {
        importWallet()
        scrollToRow("Cosmos Hub")
        rule.onNodeWithText("Cosmos Hub").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("nonevm-qr"), 20_000)
        // The address renders grouped (AddressFormat.grouped
        // — 4-character chunks), never as one raw string, so
        // the assertion pins the grouped form.
        assertTrue(
            rule.onAllNodesWithText(
                com.bawa.wallet.ui.AddressFormat.grouped(atomAddress),
            ).fetchSemanticsNodes().isNotEmpty(),
        )
        save("upstream-b4a-atom-receive.png")
    }
}
