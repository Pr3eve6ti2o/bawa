package com.bawa.wallet

import com.bawa.wallet.chains.Hex
import com.bawa.wallet.chains.Multicall3
import com.bawa.wallet.qr.AddressValidation
import com.bawa.wallet.qr.ParseResult
import com.bawa.wallet.qr.PaymentUri
import com.bawa.wallet.qr.ScanRoute
import com.bawa.wallet.qr.ScanRouting
import com.bawa.wallet.send.ChainQualifiedAddress
import com.bawa.wallet.send.NameServices
import com.bawa.wallet.send.SnsResolver
import com.bawa.wallet.vault.Vault
import java.io.File
import java.math.BigInteger
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * IMPORTEDB8 (A4): property suites for the parsers that eat
 * untrusted bytes — PaymentUri, ScanRouting,
 * ChainQualifiedAddress, the Multicall3 ABI codec,
 * the Vault record loader. Deterministic
 * seeded generators (no fuzz dependency): every run feeds
 * the same corpus, so a failure reproduces exactly.
 *
 * The invariants are the safety shape of each parser:
 * totality (never an unclassified crash), and on success
 * the output satisfies the contract the send pipeline
 * relies on (a valid recipient, a positive chain, a
 * well-formed record). A parser that throws the WRONG
 * exception type fails here — callers classify
 * IllegalArgumentException as a refusal and anything else
 * as a bug.
 */
class ImportedB8bPropertyTest {

    private val rng = Random(0xB8A4)

    private fun randomText(maxLen: Int = 80): String {
        val alphabet = "abcXYZ019:@.?/&=#%+-_ \t"
        val len = rng.nextInt(0, maxLen)
        return buildString { repeat(len) { append(alphabet[rng.nextInt(alphabet.length)]) } }
    }

    private fun randomHexAddress(): String {
        val bytes = ByteArray(20) { rng.nextInt(256).toByte() }
        return "0x" + bytes.joinToString("") { "%02x".format(it) }
    }

    @Test
    fun paymentUriIsTotalAndOkImpliesValidRecipient() {
        val seeds = listOf(
            "ethereum:", "ethereum:0x", "@8453", "?value=", "/transfer?address=",
            "0x", ":", "?", "&uint256=",
        )
        repeat(600) {
            val input = when (rng.nextInt(4)) {
                0 -> randomText()
                1 -> seeds[rng.nextInt(seeds.size)] + randomText(40)
                2 -> "ethereum:${randomHexAddress()}@${rng.nextInt(0, 100000)}" +
                    if (rng.nextBoolean()) "?value=${rng.nextLong(0, Long.MAX_VALUE)}" else ""
                else -> randomHexAddress()
            }
            when (val result = PaymentUri.parse(input) { _, _ -> 6 }) {
                is ParseResult.Ok -> {
                    assertTrue(
                        "Ok recipient must be a valid EVM address: $input",
                        AddressValidation.isValidEvmAddress(result.request.recipient),
                    )
                    assertTrue(result.request.chainId > 0)
                    val amount = result.request.amountBaseUnits
                    assertTrue(amount == null || amount.signum() >= 0)
                }
                is ParseResult.Fail ->
                    assertTrue(result.reason.isNotBlank())
            }
        }
    }

    @Test
    fun scanRoutingIsTotalAndCapsPayload() {
        val prefixes = listOf("wc:", "bitcoin:", "solana:", "http://", "ethereum:", "")
        repeat(600) {
            val input = prefixes[rng.nextInt(prefixes.size)] + randomText(120)
            val route = ScanRouting.classify(input)
            when (route) {
                is ScanRoute.Evm -> {
                    assertTrue(route.request.chainId > 0)
                    assertTrue(
                        AddressValidation.isValidEvmAddress(route.request.recipient) ||
                            NameServices.isName(route.request.recipient),
                    )
                }
                is ScanRoute.Unsupported ->
                    assertTrue(route.reason.isNotBlank())
                else -> Unit
            }
        }
        // The 4,096-byte cap holds for any oversized payload.
        repeat(20) {
            val big = "a".repeat(4097 + rng.nextInt(5000))
            assertTrue(ScanRouting.classify(big) is ScanRoute.Unsupported)
        }
    }

    @Test
    fun chainQualifiedParseIsTotalAndStable() {
        repeat(600) {
            val input = when (rng.nextInt(3)) {
                0 -> randomText()
                1 -> "${randomHexAddress()}@eip155:${rng.nextLong(-5, 100000)}"
                else -> "${randomText(12)}@${randomText(12)}"
            }
            when (val parsed = ChainQualifiedAddress.parse(input)) {
                is ChainQualifiedAddress.Parsed.Qualified -> {
                    assertTrue(parsed.chainId > 0)
                    assertTrue(!parsed.target.contains("@"))
                    assertTrue(parsed.target.isNotEmpty())
                    // Re-serialising and re-parsing is stable.
                    val again = ChainQualifiedAddress.parse(
                        "${parsed.target}@eip155:${parsed.chainId}",
                    )
                    assertEquals(parsed, again)
                }
                is ChainQualifiedAddress.Parsed.Plain ->
                    assertTrue(!parsed.target.contains("@"))
                is ChainQualifiedAddress.Parsed.Invalid ->
                    assertTrue(parsed.reason.isNotBlank())
            }
        }
    }

    @Test
    fun multicallCodecRoundTripsAndRefusesGarbage() {
        // Encode shape: selector + word-aligned body.
        repeat(100) {
            val calls = List(rng.nextInt(0, 6)) {
                Multicall3.Call3(
                    target = randomHexAddress(),
                    allowFailure = rng.nextBoolean(),
                    callData = ByteArray(rng.nextInt(0, 70)) { rng.nextInt(256).toByte() },
                )
            }
            val encoded = Multicall3.encodeAggregate3(calls)
            assertTrue(encoded.startsWith("0x82ad56cb"))
            assertEquals(0, (encoded.length - 2 - 8) % 64)
        }
        // Result round-trip: hand-encode (bool,bytes)[] in
        // the ABI layout and decode it back.
        repeat(100) {
            val results = List(rng.nextInt(0, 6)) {
                Multicall3.Result(
                    success = rng.nextBoolean(),
                    returnData = ByteArray(rng.nextInt(0, 70)) { rng.nextInt(256).toByte() },
                )
            }
            val decoded = Multicall3.decodeAggregate3Result(encodeResults(results))
            assertEquals(results, decoded)
        }
        // Arbitrary bytes: results or IllegalArgumentException,
        // never another crash and never a silent misread.
        repeat(300) {
            val bytes = ByteArray(rng.nextInt(0, 200)) { rng.nextInt(256).toByte() }
            try {
                Multicall3.decodeAggregate3Result(Hex.bytesToHex(bytes))
            } catch (e: IllegalArgumentException) {
                // The classified refusal.
            }
        }
    }

    private fun encodeResults(results: List<Multicall3.Result>): String {
        fun word(v: Long) = "%064x".format(BigInteger.valueOf(v))
        val sb = StringBuilder()
        sb.append(word(32))
        sb.append(word(results.size.toLong()))
        val tuples = results.map { result ->
            val dataHex = result.returnData.joinToString("") { "%02x".format(it) }
            word(if (result.success) 1 else 0) + word(64) +
                word(result.returnData.size.toLong()) +
                dataHex.padEnd(((result.returnData.size + 31) / 32) * 64, '0')
        }
        var offset = results.size * 32
        for (tuple in tuples) {
            sb.append(word(offset.toLong()))
            offset += tuple.length / 2
        }
        tuples.forEach { sb.append(it) }
        return "0x$sb"
    }

    private fun mutate(text: String): String {
        val chars = text.toCharArray()
        repeat(rng.nextInt(1, 6)) {
            when (rng.nextInt(3)) {
                0 -> if (chars.isNotEmpty()) {
                    chars[rng.nextInt(chars.size)] = "abcXYZ019{}[]\",: ".let {
                        it[rng.nextInt(it.length)]
                    }
                }
                1 -> return text.drop(rng.nextInt(0, text.length / 2 + 1))
                else -> return text + randomText(10)
            }
        }
        return String(chars)
    }

    @Test
    fun vaultLoaderNeverReturnsAMalformedRecord() {
        val dir = java.nio.file.Files.createTempDirectory("importedb8b-vault").toFile()
        try {
            val file = File(dir, "vault.json")
            Vault.create(
                file, "property-test-password".toCharArray(), byteArrayOf(1, 2, 3), null,
            )
            val original = file.readText()
            // The untouched record loads.
            Vault.load(file)
            repeat(100) {
                file.writeText(mutate(original))
                try {
                    val loaded = Vault.load(file)
                    // A record that loads is well-formed by
                    // construction; unlocking it with the wrong
                    // password must fail closed, never crash.
                    assertTrue(!loaded.unlockWithPassword("wrong".toCharArray()))
                } catch (e: IllegalArgumentException) {
                    // Classified refusal (size/version/shape).
                } catch (e: kotlinx.serialization.SerializationException) {
                    // Classified refusal (strict parse).
                }
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun snsDerivationIsDeterministicAndInjective() {
        val labels = (0 until 200).map {
            buildString {
                repeat(rng.nextInt(1, 16)) { append("abcdefghijklmnopqrstuvwxyz0123456789"[rng.nextInt(36)]) }
            }
        }.distinct()
        val keys = labels.map { label ->
            val key = SnsResolver.snsDomainKey(label).pubkey
            // Deterministic: same label, same key.
            assertTrue(key.contentEquals(SnsResolver.snsDomainKey(label).pubkey))
            // A PDA is off-curve by construction.
            assertTrue(!SnsResolver.isOnCurve(key))
            key.joinToString("") { "%02x".format(it) }
        }
        // Distinct labels derive distinct keys.
        assertEquals(keys.size, keys.distinct().size)
        // Name shapes agree with the suffix discipline.
        for (label in labels) {
            assertTrue(SnsResolver.isSnsName("$label.sns"))
            assertTrue(!SnsResolver.isSnsName("$label..sns"))
            assertTrue(!SnsResolver.isSnsName("$label.eth"))
        }
    }
}
