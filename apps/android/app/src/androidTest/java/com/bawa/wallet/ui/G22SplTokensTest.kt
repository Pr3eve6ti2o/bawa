package com.bawa.wallet.ui

import com.bawa.wallet.engine.SeedMaterial

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.captureToImage
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.WalletApplication
import com.bawa.wallet.engine.KeyEngine
import com.bawa.wallet.nonevm.AccountMeta
import com.bawa.wallet.nonevm.Base58
import com.bawa.wallet.nonevm.LeWriter
import com.bawa.wallet.nonevm.SolService
import com.bawa.wallet.nonevm.SolanaInstruction
import com.bawa.wallet.nonevm.SolanaKeys
import com.bawa.wallet.nonevm.SolanaMessageCompiler
import com.bawa.wallet.nonevm.SolanaPrograms
import com.bawa.wallet.nonevm.SplHolding
import com.bawa.wallet.nonevm.SplTokenAccount
import com.bawa.wallet.nonevm.SplTokens
import com.bawa.wallet.ui.screens.SplSendForm
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.math.BigInteger

/**
 * G22: SPL tokens end-to-end on the local Agave validator
 * (B24's pattern — the public faucets are closed; same
 * JSON-RPC, same signing, real confirmation). A throwaway
 * mint is created with raw instructions assembled from the
 * production SolanaTx primitives; everything the WALLET does
 * (discovery via getTokenAccountsByOwner, ATA derivation,
 * TransferChecked sends) runs through the production code
 * paths the ViewModel uses, in the same shapes splSend uses.
 */
class G22SplTokensTest {

    @get:Rule
    val compose = createComposeRule()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"
    private val rpc = SolService("http://10.0.2.2:8899")

    private fun app() =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
            as WalletApplication

    private fun capture(name: String) {
        val file = File(
            InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null),
            name,
        )
        // DL-212 (F5): the capture oracle is no longer "any
        // non-empty PNG" — the semantics tree must be composed
        // and the bitmap must be a real full-frame image.
        compose.onRoot().assertExists()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        assertTrue("capture width ${bitmap.width}", bitmap.width > 100)
        assertTrue("capture height ${bitmap.height}", bitmap.height > 100)
        bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, file.outputStream())
        assertTrue(file.length() > 1_000)
    }

    private fun sendAndConfirm(
        feePayer: String,
        instructions: List<SolanaInstruction>,
        seedsByPubkey: Map<String, ByteArray>,
    ): String = runBlocking {
        val compiled = SolanaMessageCompiler.compile(
            feePayer = Base58.decode(feePayer),
            instructions = instructions,
            recentBlockhash = Base58.decode(rpc.latestBlockhash()),
        )
        val tx = SolanaMessageCompiler.signTransaction(compiled, seedsByPubkey)
        val signature = rpc.sendTransaction(
            android.util.Base64.encodeToString(tx, android.util.Base64.NO_WRAP),
        )
        assertTrue("transaction did not confirm: $signature", rpc.awaitSignature(signature, 90_000))
        signature
    }

    @Test
    fun splSendForm_capture() {
        val owner = KeyEngine.solAddress(SeedMaterial(mnemonic), 0)
        val holding = SplHolding(
            account = SplTokenAccount(
                address = "DVzExN61F5LA4AQ8GPucUqWs3y5MMKDuagtDvAMCHpgP",
                mint = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
                owner = owner,
                rawAmount = BigInteger("1500000"),
                decimals = 6,
                tokenProgram = SolanaPrograms.TOKEN_B58,
                frozen = false,
            ),
            symbol = "USDC",
            name = "USD Coin",
            named = true,
            usdPrice = java.math.BigDecimal("0.999"),
        )
        val vm = WalletViewModel(app())
        compose.setContent { SplSendForm(vm, holding) {} }
        compose.onNodeWithTag("spl-recipient").assertIsDisplayed()
        compose.onNodeWithTag("spl-amount").assertIsDisplayed()
        capture("g22-spl-send.png")
    }

    @Test
    fun spl_mintDiscoverAndTransfer_localValidator() = runBlocking {
        val owner = KeyEngine.solAddress(SeedMaterial(mnemonic), 0)
        val ownerBytes = Base58.decode(owner)
        val ownerSeed = KeyEngine.solPrivateKeyBytes(SeedMaterial(mnemonic), 0)
        val recipient = KeyEngine.solAddress(SeedMaterial(mnemonic), 1)

        // Fund the wallet account if the validator is fresh.
        if (rpc.balanceLamports(owner) < BigInteger.valueOf(50_000_000L)) {
            var funded = false
            repeat(4) {
                if (!funded) {
                    funded = runCatching { com.bawa.wallet.nonevm.SolTestAirdrop.requestAirdrop("http://10.0.2.2:8899", owner, 1_000_000_000L) }.isSuccess
                    if (!funded) Thread.sleep(5000)
                }
            }
            assertTrue("validator airdrop did not land", funded)
            // Wait for the airdrop credit to become visible before
            // building transactions against it (B24 pattern): RPC
            // acceptance alone races the mint creation below, whose
            // simulation then fails with fee-payer AccountNotFound.
            var visible = false
            repeat(15) {
                if (!visible) {
                    Thread.sleep(2000)
                    visible = rpc.balanceLamports(owner) >= BigInteger.valueOf(50_000_000L)
                }
            }
            assertTrue("validator airdrop never became visible", visible)
        }

        // --- Create a throwaway mint (test scaffolding built
        // from production primitives; minting is not a wallet
        // feature). Deterministic seed → the same mint every
        // run; if it already exists from a previous run, the
        // create fails and the test reuses it (balance asserted
        // as a delta below).
        val mintSeed = ByteArray(32) { (it * 7 + 11).toByte() }
        val mintPubkey = SolanaKeys.publicKey(mintSeed)
        val mint = Base58.encode(mintPubkey)
        val mintExists = runCatching { rpc.accountData(mint) }.getOrNull() != null
        if (!mintExists) {
            val mintRent = rpc.minimumBalanceForRentExemption(82)
            sendAndConfirm(
                feePayer = owner,
                instructions = listOf(
                    SolanaInstruction(
                        programId = SolanaPrograms.SYSTEM,
                        accounts = listOf(
                            AccountMeta(ownerBytes, isSigner = true, isWritable = true),
                            AccountMeta(mintPubkey, isSigner = true, isWritable = true),
                        ),
                        // createAccount: index 0 ‖ lamports ‖ space ‖ owner
                        data = LeWriter.u32(0) + LeWriter.u64(mintRent) +
                            LeWriter.u64(82) + SolanaPrograms.TOKEN,
                    ),
                    SolanaInstruction(
                        programId = SolanaPrograms.TOKEN,
                        accounts = listOf(
                            AccountMeta(mintPubkey, isSigner = false, isWritable = true),
                            AccountMeta(SolanaPrograms.SYSVAR_RENT, isSigner = false, isWritable = false),
                        ),
                        // initializeMint: [0] ‖ decimals ‖ authority ‖ freeze COption(None)
                        data = byteArrayOf(0, 6) + ownerBytes + byteArrayOf(0),
                    ),
                ),
                seedsByPubkey = mapOf(owner to ownerSeed, mint to mintSeed),
            )
        }

        // --- Mint 2,500.000000 test tokens to the wallet's ATA
        // (production ATA derivation + create instruction).
        val ata = SplTokens.ataAddress(owner, mint, SolanaPrograms.TOKEN_B58)
        val balanceBefore = rpc.tokenAccounts(owner)
            .firstOrNull { it.mint == mint }?.rawAmount ?: BigInteger.ZERO
        sendAndConfirm(
            feePayer = owner,
            instructions = listOf(
                SplTokens.createAtaIdempotentInstruction(
                    payer = ownerBytes,
                    ata = Base58.decode(ata),
                    owner = ownerBytes,
                    mint = mintPubkey,
                    tokenProgram = SolanaPrograms.TOKEN,
                ),
                SolanaInstruction(
                    programId = SolanaPrograms.TOKEN,
                    accounts = listOf(
                        AccountMeta(mintPubkey, isSigner = false, isWritable = true),
                        AccountMeta(Base58.decode(ata), isSigner = false, isWritable = true),
                        AccountMeta(ownerBytes, isSigner = true, isWritable = false),
                    ),
                    // mintTo: [7] ‖ u64 amount
                    data = byteArrayOf(7) + LeWriter.u64(2_500_000_000L),
                ),
            ),
            seedsByPubkey = mapOf(owner to ownerSeed),
        )

        // --- Production discovery: the holding must appear with
        // the minted amount added exactly.
        var discovered: List<SplTokenAccount> = emptyList()
        repeat(15) {
            if (discovered.isEmpty()) {
                Thread.sleep(1500)
                discovered = rpc.tokenAccounts(owner).filter { it.mint == mint }
            }
        }
        assertEquals(1, discovered.size)
        assertEquals(balanceBefore + BigInteger("2500000000"), discovered[0].rawAmount)
        assertEquals(6, discovered[0].decimals)

        // --- Production send path (the exact steps of
        // WalletViewModel.splSend): create the recipient ATA
        // idempotently + TransferChecked, signed locally.
        val recipientAta = SplTokens.ataAddress(recipient, mint, SolanaPrograms.TOKEN_B58)
        val recipientBefore = rpc.tokenAccounts(recipient)
            .firstOrNull { it.mint == mint }?.rawAmount ?: BigInteger.ZERO
        sendAndConfirm(
            feePayer = owner,
            instructions = listOf(
                SplTokens.createAtaIdempotentInstruction(
                    payer = ownerBytes,
                    ata = Base58.decode(recipientAta),
                    owner = Base58.decode(recipient),
                    mint = mintPubkey,
                    tokenProgram = SolanaPrograms.TOKEN,
                ),
                SplTokens.transferCheckedInstruction(
                    source = Base58.decode(ata),
                    mint = mintPubkey,
                    destination = Base58.decode(recipientAta),
                    owner = ownerBytes,
                    rawAmount = BigInteger("1000000000"),
                    decimals = 6,
                    tokenProgram = SolanaPrograms.TOKEN,
                ),
            ),
            seedsByPubkey = mapOf(owner to ownerSeed),
        )
        var received = BigInteger.ZERO
        repeat(15) {
            if (received != recipientBefore + BigInteger("1000000000")) {
                Thread.sleep(1500)
                received = rpc.tokenAccounts(recipient)
                    .firstOrNull { it.mint == mint }?.rawAmount ?: BigInteger.ZERO
            }
        }
        assertEquals(
            "recipient must gain exactly the transferred amount",
            recipientBefore + BigInteger("1000000000"), received,
        )
    }
}
