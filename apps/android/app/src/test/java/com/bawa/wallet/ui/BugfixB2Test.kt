package com.bawa.wallet.ui

import com.bawa.wallet.chains.Hex
import com.bawa.wallet.engine.SeedMaterial
import com.bawa.wallet.nft.NftItem
import com.bawa.wallet.nft.NftService
import com.bawa.wallet.nft.NftTransfer
import com.bawa.wallet.send.EnsResolver
import com.bawa.wallet.send.FeeOracle
import com.bawa.wallet.send.FeeQuote
import com.bawa.wallet.send.FeeTier
import com.bawa.wallet.send.TxBuilder
import com.bawa.wallet.send.TxIntent
import com.bawa.wallet.vault.WalletSecrets
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.bouncycastle.jcajce.provider.digest.Keccak
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger
import java.text.Normalizer
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * BUGFIX B2 regression tests: passphrase (CORE-025/103),
 * ERC-1155 (CORE-315), tx digest/raw (WB-4),
 * ENSIP-9 (R10), draft fee (CORE-379),
 * biometric-every-send (CORE-038).
 */
class BugfixB2Test {

    private val phrase =
        "abandon abandon abandon abandon abandon abandon " +
            "abandon abandon abandon abandon abandon about"
    private val from = "0x1111111111111111111111111111111111111111"
    private val to = "0x2222222222222222222222222222222222222222"

    // ---- CORE-025/103 passphrase ----

    @Test
    fun passphraseRoundTripsInsideVaultPayloadOnly() {
        val secrets = WalletSecrets(mnemonic = phrase, passphrase = "extra word")
        val payload = secrets.toPayload()
        val parsed = WalletSecrets.fromPayload(payload)
        assertEquals(phrase, parsed.mnemonic)
        assertEquals("extra word", parsed.passphrase)
        assertEquals("extra word", parsed.seedMaterial().passphrase)
        // Redacted: neither half prints.
        assertFalse(secrets.toString().contains("extra word"))
        assertFalse(secrets.toString().contains("abandon"))
    }

    @Test
    fun emptyPassphrasePayloadIsByteIdenticalToBefore() {
        val payload = String(
            WalletSecrets(mnemonic = phrase).toPayload(), Charsets.UTF_8,
        )
        assertFalse(payload.contains("passphrase"))
        assertEquals("", WalletSecrets.fromPayload(payload.toByteArray()).passphrase)
    }

    @Test
    fun corruptPassphraseFieldFailsClosed() {
        val payload =
            """{"mnemonic":"$phrase","apiKeys":{},"passphrase":123}"""
        assertThrows(IllegalStateException::class.java) {
            WalletSecrets.fromPayload(payload.toByteArray())
        }
    }

    @Test
    fun bip39SeedVectorsWithAndWithoutPassphrase() {
        // Official BIP39 vectors for abandon×11+about: the seed
        // is PBKDF2-HMAC-SHA512(phrase, "mnemonic"+passphrase).
        assertEquals(
            "5eb00bbddcf069084889a8ab9155568165f5c453ccb85e70811aaed6f6da5fc" +
                "19a5ac40b389cd370d086206dec8aa6c43daea6690f20ad3d8d48b2d2ce9e38e4",
            bip39SeedHex(phrase, ""),
        )
        assertEquals(
            "c55257c360c07c72029aebc1b53c05ed0362ada38ead3e3e9efa3708e5349553" +
                "1f09a6987599d18264c1e1c92f2cf141630c7a3c4ab7c81b2f001698e7463b04",
            bip39SeedHex(phrase, "TREZOR"),
        )
        // A different extra word is a different seed — the
        // wrong-passphrase = different wallet fact, in bytes.
        assertFalse(bip39SeedHex(phrase, "TREZOR") == bip39SeedHex(phrase, "trezor"))
    }

    @Test
    fun seedMaterialAndConfirmPolicy() {
        assertFalse(SeedMaterial(phrase).hasPassphrase)
        assertTrue(SeedMaterial(phrase, "x").hasPassphrase)
        assertFalse(SeedMaterial(phrase, "x").toString().contains("abandon"))
        assertTrue(PassphrasePolicy.confirmOk("", ""))
        assertTrue(PassphrasePolicy.confirmOk("Word ", "Word "))
        assertFalse(PassphrasePolicy.confirmOk("Word", "word"))
        assertFalse(PassphrasePolicy.confirmOk("word", "word "))
        assertTrue(PassphrasePolicy.IMPORT_LINE.contains("different wallet"))
        assertTrue(PassphrasePolicy.CREATE_LINE.contains("different"))
        // A005: composed form normalises to decomposed NFKD, spaces kept.
        assertTrue(PassphrasePolicy.needsNfkdWarning("caf\u00e9"))
        assertFalse(PassphrasePolicy.needsNfkdWarning("cafe\u0301"))
        assertTrue(
            PassphrasePolicy.normalizeNfkd(" caf\u00e9 ") == " cafe\u0301 ",
        )
    }

    private fun bip39SeedHex(mnemonic: String, passphrase: String): String {
        val spec = PBEKeySpec(
            Normalizer.normalize(mnemonic, Normalizer.Form.NFKD).toCharArray(),
            Normalizer.normalize("mnemonic$passphrase", Normalizer.Form.NFKD)
                .toByteArray(Charsets.UTF_8),
            2048,
            512,
        )
        val seed = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA512")
            .generateSecret(spec).encoded
        return seed.joinToString("") { "%02x".format(it) }
    }

    // ---- CORE-315 ERC-1155 ----

    @Test
    fun erc1155CalldataVectors() {
        val data = Hex.bytesToHex(
            NftTransfer.safeTransferFrom1155Data(from, to, "42", BigInteger.valueOf(3)),
        )
        // selector + from + to + id + amount + offset(160) + length(0)
        assertEquals(
            "0xf242432a" +
                "0000000000000000000000001111111111111111111111111111111111111111" +
                "0000000000000000000000002222222222222222222222222222222222222222" +
                "000000000000000000000000000000000000000000000000000000000000002a" +
                "0000000000000000000000000000000000000000000000000000000000000003" +
                "00000000000000000000000000000000000000000000000000000000000000a0" +
                "0000000000000000000000000000000000000000000000000000000000000000",
            data,
        )
        assertEquals(
            "0x00fdd58e" +
                "0000000000000000000000001111111111111111111111111111111111111111" +
                "000000000000000000000000000000000000000000000000000000000000002a",
            Hex.bytesToHex(NftTransfer.balanceOf1155Data(from, "42")),
        )
        assertThrows(IllegalArgumentException::class.java) {
            NftTransfer.safeTransferFrom1155Data(from, to, "42", BigInteger.ZERO)
        }
    }

    @Test
    fun nftItemSendableAndHeldAmountParse() {
        val root = Json.parseToJsonElement(
            """{"items":[{"id":"7","value":"5","token":{
                "address_hash":"0x3333333333333333333333333333333333333333",
                "name":"Copies","symbol":"CPY","type":"ERC-1155"}}]}""",
        ).jsonObject
        val item = NftService.parse(root, 1).single()
        assertTrue(item.isErc1155)
        assertTrue(item.isSendable)
        assertEquals("5", item.amount)
        val unknown = NftItem(
            1, from, "1", null, null, null, null, "ERC-20", null, emptyList(),
        )
        assertFalse(unknown.isSendable)
        assertThrows(IllegalArgumentException::class.java) {
            NftTransfer.transferData(unknown, from, to, BigInteger.ONE)
        }
    }

    // ---- WB-4 digest + raw hex ----

    @Test
    fun txDigestIsKeccakOfRawUnsignedBytes() {
        val intent = TxIntent(
            chainId = 1, from = from, to = to,
            value = BigInteger.valueOf(1000),
            data = Hex.hexToBytes("0xa9059cbb"),
            nonce = BigInteger.valueOf(7),
            gasLimit = BigInteger.valueOf(65_000),
            maxPriorityFeePerGas = BigInteger.valueOf(1_000_000_000),
            maxFeePerGas = BigInteger.valueOf(30_000_000_000),
        )
        val raw = TxBuilder.unsignedBytes(intent)
        assertEquals(0x02.toByte(), raw[0]) // EIP-1559 type prefix
        val digest = TxBuilder.signingHash(intent)
        assertEquals(32, digest.size)
        assertTrue(
            digest.contentEquals(Keccak.Digest256().digest(raw)),
        )
    }

    // ---- R10 ENSIP-9 wildcard ----

    private fun wordAddress(address: String): String =
        "0x" + "0".repeat(24) + address.removePrefix("0x")

    private fun bytesResult(inner: ByteArray): String {
        val hex = Hex.bytesToHex(inner).removePrefix("0x")
        val padded = hex.padEnd(((hex.length + 63) / 64) * 64, '0')
        return "0x" + (32).toString(16).padStart(64, '0') +
            inner.size.toString(16).padStart(64, '0') + padded
    }

    @Test
    fun ensWildcardParentExtendedResolverAnswersSubdomain() = runBlocking {
        val parentResolver = "0x4444444444444444444444444444444444444444"
        val answer = "0x5555555555555555555555555555555555555555"
        val calls = mutableListOf<Pair<String, String>>()
        val resolved = EnsResolver.resolveWith("sub.example.eth") { to, data ->
            calls += to to data
            when {
                // Registry: no resolver for the subdomain, one
                // for the parent.
                data.startsWith("0x0178b8bf") -> {
                    val node = data.removePrefix("0x0178b8bf")
                    val subNode = Hex.bytesToHex(EnsResolver.namehash("sub.example.eth"))
                        .removePrefix("0x")
                    if (node == subNode) wordAddress(
                        "0x0000000000000000000000000000000000000000",
                    ) else wordAddress(parentResolver)
                }
                data.startsWith("0x01ffc9a7") ->
                    "0x" + "0".repeat(63) + "1"
                data.startsWith("0x9061b923") -> {
                    // The extended call carries the FULL name's
                    // DNS encoding and addr(node) calldata.
                    assertTrue(
                        data.contains(
                            Hex.bytesToHex(EnsResolver.dnsEncode("sub.example.eth"))
                                .removePrefix("0x"),
                        ),
                    )
                    bytesResult(Hex.hexToBytes(wordAddress(answer)))
                }
                else -> throw IllegalStateException("unexpected call $data")
            }
        }
        assertEquals(answer, resolved?.lowercase())
        assertTrue(calls.any { it.second.startsWith("0x9061b923") })
    }

    @Test
    fun ensNonExtendedParentAndMalformedAnswerFailClosed() = runBlocking {
        val parentResolver = "0x4444444444444444444444444444444444444444"
        // Parent resolver without the extended interface:
        // cannot speak for the subdomain.
        val refused = EnsResolver.resolveWith("sub.example.eth") { _, data ->
            when {
                data.startsWith("0x0178b8bf") -> {
                    val node = data.removePrefix("0x0178b8bf")
                    val subNode = Hex.bytesToHex(EnsResolver.namehash("sub.example.eth"))
                        .removePrefix("0x")
                    if (node == subNode) {
                        wordAddress("0x0000000000000000000000000000000000000000")
                    } else {
                        wordAddress(parentResolver)
                    }
                }
                data.startsWith("0x01ffc9a7") -> "0x" + "0".repeat(64)
                else -> throw IllegalStateException("must not be called")
            }
        }
        assertNull(refused)
        // Extended resolver answering garbage: null, no fall-through.
        val garbage = EnsResolver.resolveWith("example.eth") { _, data ->
            when {
                data.startsWith("0x0178b8bf") -> wordAddress(parentResolver)
                data.startsWith("0x01ffc9a7") -> "0x" + "0".repeat(63) + "1"
                data.startsWith("0x9061b923") -> "0x1234"
                else -> throw IllegalStateException("unexpected")
            }
        }
        assertNull(garbage)
        // DNS encoding shape.
        assertEquals(
            "03737562076578616d706c650365746800",
            Hex.bytesToHex(EnsResolver.dnsEncode("sub.example.eth"))
                .removePrefix("0x"),
        )
        assertNull(EnsResolver.decodeBytesResult("0x00"))
    }

    // ---- CORE-379 draft fee estimate ----

    @Test
    fun draftFeeEstimateMathAndCache() {
        val quote = FeeQuote(
            maxPriorityFeePerGas = BigInteger.valueOf(1_000_000_000),
            maxFeePerGas = BigInteger.valueOf(20_000_000_000),
            baseFeePerGas = BigInteger.valueOf(10_000_000_000),
        )
        assertEquals(
            BigInteger.valueOf(21_000) * quote.maxFeePerGas,
            FeeOracle.draftEstimateWei(quote, isTokenTransfer = false),
        )
        assertEquals(
            BigInteger.valueOf(65_000) * quote.maxFeePerGas,
            FeeOracle.draftEstimateWei(quote, isTokenTransfer = true),
        )
        FeeOracle.recordQuote(999_002, FeeTier.FAST, quote)
        assertEquals(quote, FeeOracle.cachedQuote(999_002, FeeTier.FAST))
        assertNull(FeeOracle.cachedQuote(999_002, FeeTier.SLOW))
    }

    // ---- CORE-038 biometric every send ----

    @Test
    fun everySendOptInDefaultsOffAndChecksAnyAmount() {
        val shipped = StepUpSettings()
        assertFalse(shipped.everySend)
        // Default behaviour unchanged: small priced send, no check.
        assertFalse(
            StepUpPolicy.required(
                shipped, StepUpValue.Priced(BigDecimal("5")),
            ),
        )
        val every = shipped.copy(everySend = true)
        assertTrue(
            StepUpPolicy.required(every, StepUpValue.Priced(BigDecimal("5"))),
        )
        assertTrue(StepUpPolicy.required(every, StepUpValue.Unpriceable))
        // Even with the threshold tier off, every-send checks.
        assertTrue(
            StepUpPolicy.required(
                every.copy(enabled = false),
                StepUpValue.Priced(BigDecimal("5")),
            ),
        )
        // Message signatures are not sends.
        assertFalse(StepUpPolicy.required(every, StepUpValue.NotApplicable))
    }
}
