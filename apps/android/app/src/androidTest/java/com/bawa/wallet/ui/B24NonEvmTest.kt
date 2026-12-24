package com.bawa.wallet.ui

import com.bawa.wallet.engine.SeedMaterial

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.captureToImage
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.engine.KeyEngine
import com.bawa.wallet.nonevm.BtcService
import com.bawa.wallet.nonevm.NonEvmSigner
import com.bawa.wallet.nonevm.SolService
import com.bawa.wallet.ui.screens.NonEvmScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.math.BigDecimal
import java.math.BigInteger

/**
 * B24: WalletCore derivation for BTC/SOL (on-device — JNI), the
 * portfolio detail screen capture, a full Solana DEVNET send
 * (airdrop → transfer between the wallet's own two derived
 * addresses → balance delta), and BTC construction against a
 * fabricated UTXO (plan + sign; broadcast proof needs testnet
 * coins — see the branch file).
 */
class B24NonEvmTest {

    @get:Rule
    val compose = createComposeRule()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    @Test
    fun derivation_formatsAndAccountSeparation() {
        val btc0 = KeyEngine.btcAddress(SeedMaterial(mnemonic), 0)
        val btc1 = KeyEngine.btcAddress(SeedMaterial(mnemonic), 1)
        assertTrue("BTC must be native segwit: $btc0", btc0.startsWith("bc1q") && btc0.length == 42)
        assertEquals(
            "local Bech32 encoding must match WalletCore's own BIP-84 address",
            KeyEngine.btcAddressWalletCoreDefault(SeedMaterial(mnemonic)), btc0,
        )
        assertTrue(btc0 != btc1)
        val sol0 = KeyEngine.solAddress(SeedMaterial(mnemonic), 0)
        val sol1 = KeyEngine.solAddress(SeedMaterial(mnemonic), 1)
        assertTrue("SOL base58 length: $sol0", sol0.length in 32..44)
        assertTrue(sol0 != sol1)
        // The P2WPKH script built from our own pubkey must hash back
        // to the same address's witness program.
        val script = NonEvmSigner.p2wpkhScript(KeyEngine.btcPublicKeyBytes(SeedMaterial(mnemonic), 0))
        assertEquals(22, script.size)
        assertEquals(0x00.toByte(), script[0])
        assertEquals(0x14.toByte(), script[1])
    }

    @Test
    fun detailScreen_capture() {
        val item = WalletViewModel.NonEvmUi(
            kind = "BTC", name = "Bitcoin", symbol = "BTC",
            address = KeyEngine.btcAddress(SeedMaterial(mnemonic), 0),
            balanceRaw = BigInteger("250000"), decimals = 8,
            usdPrice = BigDecimal("97412.50"),
            usdValue = BigDecimal("243.53"),
        )
        val vm = WalletViewModel(
            InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
                as com.bawa.wallet.WalletApplication,
        )
        compose.setContent { NonEvmScreen(vm, item, onBack = {}) }
        val file = File(
            InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null),
            "b24-btc-detail.png",
        )
        compose.onRoot().captureToImage().asAndroidBitmap()
            .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, file.outputStream())
        assertTrue(file.length() > 0)
    }

    @Test
    fun solanaLocalValidator_endToEndSend() = runBlocking {
        // The public devnet RPC faucet is CLOSED (error 410, verified
        // 1 Dec 2026: "The RPC faucet is closed on this cluster"), so
        // the end-to-end proof runs against a local Agave validator
        // on the build host — same JSON-RPC, same signing, real
        // confirmation; only the cluster differs. 10.0.2.2 is the
        // emulator's route to the host.
        val devnet = SolService("http://10.0.2.2:8899")
        val from = KeyEngine.solAddress(SeedMaterial(mnemonic), 0)
        val to = KeyEngine.solAddress(SeedMaterial(mnemonic), 1)
        val before = devnet.balanceLamports(from)
        if (before < BigInteger.valueOf(150_000_000L)) {
            // Devnet airdrops are rate-limited; retry a few times.
            var funded = false
            repeat(4) {
                if (!funded) {
                    funded = runCatching {
                        com.bawa.wallet.nonevm.SolTestAirdrop.requestAirdrop("http://10.0.2.2:8899", from, 1_000_000_000L)
                    }.isSuccess
                    if (!funded) Thread.sleep(5000)
                }
            }
            assertTrue("devnet airdrop did not land", funded)
            // Wait for the airdrop to become visible.
            var visible = false
            repeat(12) {
                if (!visible) {
                    Thread.sleep(3000)
                    visible = devnet.balanceLamports(from) >= BigInteger.valueOf(150_000_000L)
                }
            }
            assertTrue("airdrop not visible in balance", visible)
        }
        val toBefore = devnet.balanceLamports(to)
        val blockhash = devnet.latestBlockhash()
        val encoded = NonEvmSigner.signSolTransfer(SeedMaterial(mnemonic), 0, to, 100_000_000L, blockhash)
        val signature = devnet.sendTransaction(encoded)
        assertTrue(signature.isNotEmpty())
        assertTrue("signature did not confirm", devnet.awaitSignature(signature, 90_000))
        // RPC balance reads can lag the status cache by a slot or
        // two on a local validator; poll for the exact delta instead
        // of trusting one read (the delta itself is asserted exactly).
        var delta = BigInteger.ZERO
        repeat(20) {
            if (delta != BigInteger.valueOf(100_000_000L)) {
                Thread.sleep(1500)
                delta = devnet.balanceLamports(to) - toBefore
            }
        }
        assertEquals(
            "recipient must gain exactly the sent lamports",
            BigInteger.valueOf(100_000_000L), delta,
        )
    }

    @Test
    fun bitcoin_planAndSign_fabricatedUtxo() {
        val from = KeyEngine.btcAddress(SeedMaterial(mnemonic), 0)
        val to = KeyEngine.btcAddress(SeedMaterial(mnemonic), 1)
        val fakeTxId = "aa".repeat(32)
        val plan = NonEvmSigner.planAndSignBtc(
            mnemonic = SeedMaterial(mnemonic),
            accountIndex = 0,
            fromAddress = from,
            toAddress = to,
            amountSats = 50_000L,
            feeRateSatPerVb = 2L,
            utxos = listOf(
                // JOB5-WAVE2G NE-01: the fabricated UTXO stands
                // in for a confirmed output (post-fix BtcUtxo
                // defaults to unconfirmed, which the planner
                // would now exclude).
                com.bawa.wallet.nonevm.BtcUtxo(fakeTxId, 0, 100_000L, confirmed = true),
            ),
        )
        assertTrue("fee must be positive", plan.feeSats > 0)
        assertTrue("signed tx hex expected", plan.signedTxHex.length > 100)
        assertTrue("tx id expected", plan.txId.length == 64)
    }

    @Test
    fun bitcoinLive_balanceRead() = runBlocking {
        val address = KeyEngine.btcAddress(SeedMaterial(mnemonic), 0)
        val balance = BtcService().balanceSats(address)
        assertTrue("balance read must succeed (>= 0)", balance.signum() >= 0)
    }
}
