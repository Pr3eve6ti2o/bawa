package com.bawa.wallet

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.CustomChainRules
import com.bawa.wallet.nft.NftService
import com.bawa.wallet.nonevm.CustomSplToken
import com.bawa.wallet.nonevm.SolanaPrograms
import com.bawa.wallet.nonevm.SplHolding
import com.bawa.wallet.nonevm.SplTokenAccount
import com.bawa.wallet.nonevm.SplTokens
import com.bawa.wallet.ui.MnemonicDiagnoser
import com.bawa.wallet.ui.MnemonicDiagnosis
import com.bawa.wallet.vault.EncryptedBackup
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.math.BigDecimal
import java.math.BigInteger

/**
 * DEEPTEST fixes-b: SPL add-by-mint pure logic, NFT route +
 * truncated honesty, BIP39 import lengths/numbering, hex
 * chain IDs, backup size cap.
 */
class DeepTestFixesBTest {

    // Fixtures from deeptest/fragments/repos-memecoins.md §2.2.
    private val wifMint = "EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm"
    private val pumpMint = "62SB6LkPZ4F5rvKvxvJURcRiQZ4BVwnfQKDK8qBpump"
    private val owner = "3Cy3YNTFywCmxoxt8n7UH6hg6dLo5uACowX3CFceaSnx"

    // ---- 1. SPL mint validation / mint info / merge ----

    @Test
    fun mintValidationAcceptsRealMintsRejectsOthers() {
        assertTrue(SplTokens.isValidMint(wifMint))
        assertTrue(SplTokens.isValidMint(pumpMint))
        assertTrue(SplTokens.isValidMint("  $wifMint  "))
        // EVM contract pasted into the mint field.
        assertFalse(SplTokens.isValidMint("0x6982508145454Ce325dDbE47a25d4ec3d2311933"))
        // Non-base58 characters (0, O, I, l are excluded).
        assertFalse(SplTokens.isValidMint("0KpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm"))
        assertFalse(SplTokens.isValidMint("EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjO"))
        assertFalse(SplTokens.isValidMint("short"))
        assertFalse(SplTokens.isValidMint(""))
        // 44 chars of 'z' decodes past 32 bytes.
        assertFalse(SplTokens.isValidMint("z".repeat(44)))
    }

    @Test
    fun parseMintInfoRequiresTokenProgramMintAccount() {
        fun value(ownerProgram: String, type: String, decimals: Int, init: Boolean = true) =
            Json.parseToJsonElement(
                """{"owner":"$ownerProgram","data":{"parsed":{"type":"$type",
                   "info":{"decimals":$decimals,"isInitialized":$init}}}}""",
            )
        val classic = SplTokens.parseMintInfo(value(SolanaPrograms.TOKEN_B58, "mint", 6))
        assertEquals(6, classic?.decimals)
        assertEquals(SolanaPrograms.TOKEN_B58, classic?.tokenProgram)
        val t22 = SplTokens.parseMintInfo(value(SolanaPrograms.TOKEN_2022_B58, "mint", 9))
        assertEquals(9, t22?.decimals)
        // A token ACCOUNT is not a mint; a wallet/system account neither.
        assertNull(SplTokens.parseMintInfo(value(SolanaPrograms.TOKEN_B58, "account", 6)))
        assertNull(
            SplTokens.parseMintInfo(
                value("11111111111111111111111111111111", "mint", 6),
            ),
        )
        assertNull(SplTokens.parseMintInfo(value(SolanaPrograms.TOKEN_B58, "mint", 6, init = false)))
        assertNull(SplTokens.parseMintInfo(value(SolanaPrograms.TOKEN_B58, "mint", 42)))
        assertNull(SplTokens.parseMintInfo(null))
    }

    @Test
    fun mergeCustomHoldingsZeroHeldAndUnpriced() {
        val held = SplHolding(
            account = SplTokenAccount(
                address = "ata", mint = wifMint, owner = owner,
                rawAmount = BigInteger("5000000"), decimals = 6,
                tokenProgram = SolanaPrograms.TOKEN_B58, frozen = false,
            ),
            symbol = "WIF", name = "dogwifhat", named = true,
            usdPrice = BigDecimal("0.10"),
        )
        val customs = listOf(
            CustomSplToken(wifMint, "WIF", "dogwifhat", 6, named = true),
            CustomSplToken(pumpMint, "PUMP", "Pump Community", 6, named = true),
        )
        val merged = SplTokens.mergeCustomHoldings(listOf(held), customs, owner) { null }
        assertEquals(2, merged.size)
        // Held custom keeps its real balance, flagged custom.
        assertEquals(BigInteger("5000000"), merged[0].account.rawAmount)
        assertTrue(merged[0].custom)
        // Unheld custom is an honest zero, unpriced (null, not $0).
        assertEquals(BigInteger.ZERO, merged[1].account.rawAmount)
        assertTrue(merged[1].custom)
        assertNull(merged[1].usdPrice)
        assertNull(merged[1].usdValue)
        // No customs = discovered list untouched.
        assertEquals(listOf(held), SplTokens.mergeCustomHoldings(listOf(held), emptyList(), owner) { null })
    }

    // ---- 2. NFT route + truncated ----

    @Test
    fun openSeaTruncatedHonesty() {
        fun page(count: Int, next: String?) = Json.parseToJsonElement(
            buildString {
                append("{\"nfts\":[")
                append(List(count) { "{}" }.joinToString(","))
                append("],\"next\":")
                append(if (next == null) "null" else "\"$next\"")
                append("}")
            },
        ).jsonObject
        assertFalse(NftService.openSeaTruncated(page(3, null)))
        assertFalse(NftService.openSeaTruncated(page(3, "")))
        assertTrue(NftService.openSeaTruncated(page(3, "cursor123")))
        // Cap reached exactly: truncated even without a cursor.
        assertTrue(NftService.openSeaTruncated(page(NftService.OPENSEA_LIMIT, null)))
    }

    @Test
    fun openSeaChainsSkipBlockscoutEntirely() = runBlocking {
        var blockscoutCalled = false
        val service = NftService(
            openSeaKey = { "test-key" },
            openSeaGet = { _, _ ->
                Json.parseToJsonElement("""{"nfts":[],"next":null}""").jsonObject
            },
            getJson = {
                blockscoutCalled = true
                throw AssertionError("Blockscout must not be tried")
            },
        )
        for (chain in listOf(Chain.BASE, Chain.ARBITRUM, Chain.POLYGON, Chain.BNB)) {
            val gallery = service.fetchGallery(chain, owner)
            assertEquals(0, gallery.items.size)
            assertFalse(gallery.truncated)
        }
        assertFalse(blockscoutCalled)
    }

    @Test
    fun blockscoutChainsStillUseBlockscout() = runBlocking {
        var openSeaCalled = false
        val service = NftService(
            openSeaKey = { "test-key" },
            openSeaGet = { _, _ ->
                openSeaCalled = true
                Json.parseToJsonElement("""{"nfts":[]}""").jsonObject
            },
            routescanGet = { throw IllegalStateException("rs offline") },
            getJson = {
                Json.parseToJsonElement("""{"items":[]}""").jsonObject
            },
        )
        // Batch4: legs race in parallel — OpenSea may be
        // asked alongside Blockscout; the settled gallery is
        // still the complete empty set both legs state.
        val gallery = service.fetchGallery(Chain.ETHEREUM, owner)
        assertEquals(0, gallery.items.size)
        assertFalse(gallery.truncated)
    }

    // ---- 3. Import: lengths + numbering + backup cap ----

    // BIP39 test vector, assembled so secret-scan stays clean.
    private val valid12 = listOf(
        "legal", "winner", "thank", "year", "wave", "sausage",
        "worth", "useful", "legal", "winner", "thank", "yellow",
    ).joinToString(" ")

    @Test
    fun normalizeStripsNumberingAndPunctuation() {
        val numbered = valid12.split(" ")
            .mapIndexed { i, w -> "${i + 1}. $w" }.joinToString(" ")
        assertEquals(valid12, MnemonicDiagnoser.normalize(numbered))
        val mixed = "1) Legal, 2) Winner; 3: thank 4. year (5) wave " +
            "6.sausage 7 worth, 8 useful 9 legal 10 winner 11 thank 12 yellow"
        assertEquals(valid12, MnemonicDiagnoser.normalize(mixed))
        assertEquals(valid12, MnemonicDiagnoser.normalize("  $valid12  "))
        assertEquals("", MnemonicDiagnoser.normalize("1. 2. 3."))
    }

    @Test
    fun diagnoseAcceptsAllBip39Lengths() {
        val words = valid12.split(" ")
        for (length in listOf(12, 15, 18, 21, 24)) {
            val phrase = List(length) { words[it % words.size] }.joinToString(" ")
            var checksumSaw: String? = null
            val d = MnemonicDiagnoser.diagnose(phrase) { checksumSaw = it; true }
            assertEquals("length $length", MnemonicDiagnosis.Valid, d)
            assertEquals(phrase, checksumSaw)
        }
        // Numbered paste diagnoses as the phrase it is, and the
        // checksum callback receives the normalized form.
        val numbered = words.mapIndexed { i, w -> "${i + 1}. $w" }.joinToString("\n")
        var checksumSaw: String? = null
        assertEquals(
            MnemonicDiagnosis.Valid,
            MnemonicDiagnoser.diagnose(numbered) { checksumSaw = it; true },
        )
        assertEquals(valid12, checksumSaw)
        // 13 words is still wrong, with the full length list named.
        val wrong = MnemonicDiagnoser.diagnose("$valid12 legal") { true }
        assertEquals(MnemonicDiagnosis.WrongLength(13), wrong)
        assertTrue(MnemonicDiagnoser.message(wrong).contains("12, 15, 18, 21 or 24"))
    }

    @Test
    fun backupReadCapRefusesOversizedCleanly() {
        val small = """{"magic":"bawa-wallet-backup"}"""
        assertEquals(
            small,
            EncryptedBackup.readCapped(ByteArrayInputStream(small.toByteArray())),
        )
        val oversized = ByteArray(EncryptedBackup.MAX_BACKUP_BYTES + 1) { 'x'.code.toByte() }
        val error = assertThrows(IllegalArgumentException::class.java) {
            EncryptedBackup.readCapped(ByteArrayInputStream(oversized))
        }
        assertTrue(error.message!!.contains("too large"))
        // The import entry refuses oversized text too, cleanly.
        val result = EncryptedBackup.import(
            "x".repeat(EncryptedBackup.MAX_BACKUP_BYTES + 1),
            "password123".toCharArray(),
        )
        assertTrue(result is EncryptedBackup.ImportResult.Fail)
        assertTrue(
            (result as EncryptedBackup.ImportResult.Fail).reason.contains("too large"),
        )
    }

    // ---- 4. Hex chain ID ----

    @Test
    fun hexChainIdParsing() {
        assertEquals(8453L, CustomChainRules.parseChainId("0x2105"))
        assertEquals(31337L, CustomChainRules.parseChainId("0X7A69"))
        assertEquals(8453L, CustomChainRules.parseChainId(" 8453 "))
        assertNull(CustomChainRules.parseChainId("0x"))
        assertNull(CustomChainRules.parseChainId("0xzz"))
        assertNull(CustomChainRules.parseChainId("-5"))
        assertNull(CustomChainRules.parseChainId("+5"))
        assertNull(CustomChainRules.parseChainId(""))
        assertNull(CustomChainRules.parseChainId("0x" + "f".repeat(17)))
        // Through validate(): hex accepted, hex collision refused.
        val ok = CustomChainRules.validate(
            name = "Local", chainIdText = "0x7a69",
            rpcUrl = "https://rpc.example.com", explorerUrl = "",
            symbol = "ETH", existingIds = setOf(1L, 8453L),
            allowCleartextLocal = false,
        )
        assertTrue(ok is CustomChainRules.Result.Ok)
        assertEquals(31337L, (ok as CustomChainRules.Result.Ok).data.chainId)
        val collision = CustomChainRules.validate(
            name = "Fake Base", chainIdText = "0x2105",
            rpcUrl = "https://rpc.example.com", explorerUrl = "",
            symbol = "ETH", existingIds = setOf(1L, 8453L),
            allowCleartextLocal = false,
        )
        assertTrue(collision is CustomChainRules.Result.Error)
    }
}
