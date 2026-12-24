package com.bawa.wallet

import android.content.SharedPreferences
import com.bawa.wallet.chains.CustomChains
import com.bawa.wallet.qr.AddressValidation
import com.bawa.wallet.qr.ParseResult
import com.bawa.wallet.qr.PaymentLinks
import com.bawa.wallet.qr.PaymentUri
import com.bawa.wallet.qr.ScanRouting
import com.bawa.wallet.qr.StyledQrRaster
import com.bawa.wallet.send.SnsResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.math.BigInteger
import java.util.Random

/**
 * Continuation batch 10, Worker B (quality): detekt-251
 * triage — the safe top of TooGenericExceptionCaught (130)
 * narrowed where the callee's failure type is known and the
 * plain error outcome is preserved verbatim — plus B7-07
 * (Scan log throwables, already landed in the 0.10.15
 * baseline; pinned here so it cannot regress) and seeded
 * monkey/fault additions over every parser whose catch was
 * narrowed. Deterministic: one fixed seed, no wall clock.
 */
class ContinuationBatch10WorkerBTest {

    private fun mainFile(path: String): File = listOf(
        File("app/src/main/java/com/bawa/wallet/$path"),
        File("src/main/java/com/bawa/wallet/$path"),
    ).first { it.isFile }

    private fun mainRoot(): File = listOf(
        File("app/src/main/java/com/bawa/wallet"),
        File("src/main/java/com/bawa/wallet"),
    ).first { it.isDirectory }

    private val genericCatch =
        Regex("""catch \([^)]*: (Exception|Throwable)\)""")

    private fun genericCount(path: String): Int =
        genericCatch.findAll(mainFile(path).readText()).count()

    // ---- B7-07: Scan logs className only, never the throwable ----

    @Test
    fun b707ScanLogsClassNameOnlyNeverThrowable() {
        val scan = mainFile("ui/screens/Scan.kt").readText()
        // The two B7-07 sites (settings intent) plus the camera
        // site all log the simple class name only.
        assertTrue(scan.contains("App settings unavailable: \${failure.javaClass.simpleName}"))
        assertTrue(scan.contains("App settings blocked: \${failure.javaClass.simpleName}"))
        assertFalse(
            "a Log call passes the throwable itself",
            Regex("""Log\.[a-z]\([^)]*,\s*(failure|error|e|ex|throwable)\s*\)""")
                .containsMatchIn(scan),
        )
    }

    @Test
    fun b707NoMainLogSitePassesThrowableArgument() {
        // House pattern (30+ sites): simpleName only, so an
        // exception message/stack can never reach logcat.
        val offenders = mutableListOf<String>()
        mainRoot().walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val text = file.readText()
                Regex(
                    """Log\.[a-z]\(\s*"[^"]*"\s*,\s*"[^"]*"\s*,\s*""" +
                        """(failure|error|e|ex|throwable|t)\s*\)""",
                ).findAll(text).forEach { offenders += file.name }
            }
        assertEquals(emptyList<String>(), offenders)
    }

    // ---- Detekt narrowing pins ----

    @Test
    fun narrowedFilesHaveNoGenericCatchLeft() {
        // Fully narrowed in B10: every catch in these files now
        // names the callee's actual failure type.
        for (path in listOf(
            "qr/PaymentUri.kt",
            "qr/ScanRouting.kt",
            "qr/PaymentLinks.kt",
            "qr/StyledQrRaster.kt",
            "chains/CustomChains.kt",
        )) {
            assertEquals("$path generic catches", 0, genericCount(path))
        }
    }

    @Test
    fun partiallyNarrowedFilesOnlyKeepDocumentedBoundaries() {
        // NameServices: SNS derive (multi-type crypto) + the
        // RPC read stay generic; the registry parse narrowed.
        assertEquals(2, genericCount("send/NameServices.kt"))
        // DeviceTrustProbe: the PackageManager probe stays
        // generic (OEM runtime faults); SELinux read narrowed.
        assertEquals(1, genericCount("ui/DeviceTrustProbe.kt"))
        // Vault: crypto/migration boundaries stay generic;
        // only the directory-fsync IO catch narrowed (11 -> 10).
        assertEquals(10, genericCount("vault/Vault.kt"))
    }

    // ---- Monkey: seeded fuzz over the narrowed parsers ----

    private fun monkeyText(rng: Random, alphabet: String, maxLen: Int): String {
        val len = rng.nextInt(maxLen + 1)
        return buildString {
            repeat(len) { append(alphabet[rng.nextInt(alphabet.length)]) }
        }
    }

    @Test
    fun monkeyAmountParsersNeverThrowAndStayNonNegative() {
        val rng = Random(20261217L)
        val alphabet = "0123456789.eE+-xX,% abcdef"
        repeat(4_000) {
            val text = monkeyText(rng, alphabet, 40)
            val decimals = rng.nextInt(45) - 4
            val base = PaymentUri.parseAmountToBaseUnits(text, decimals)
            if (base != null) assertTrue(base.signum() >= 0)
            val sats = ScanRouting.parseBitcoinAmountSats(text)
            if (sats != null) assertTrue(sats > 0)
        }
    }

    @Test
    fun monkeyAddressValidationNeverThrows() {
        val rng = Random(20261217L)
        val alphabet = "0123456789abcdefABCDEFxX"
        repeat(4_000) {
            val text = "0x" + monkeyText(rng, alphabet, 44)
            // Boolean either way; the fault is a throw escaping
            // the narrowed IAE catch.
            AddressValidation.isValidEvmAddress(text)
        }
        assertTrue(
            AddressValidation.isValidEvmAddress(
                "0xde0b295669a9fd93d5f28d9ec85e40f4cb697bae",
            ),
        )
        assertTrue(
            AddressValidation.isValidEvmAddress(
                "0xde0B295669a9FD93d5F28D9Ec85E40f4cb697BAe",
            ),
        )
        // One flipped case letter breaks the EIP-55 checksum.
        assertFalse(
            AddressValidation.isValidEvmAddress(
                "0xDe0B295669a9FD93d5F28D9Ec85E40f4cb697BAe",
            ),
        )
    }

    @Test
    fun monkeyScanClassifyAndPaymentParseNeverThrow() {
        val rng = Random(20261217L)
        val alphabet =
            "abcdefghijklmnopqrstuvwxyz0123456789:/?&=%@.+-_"
        val prefixes = listOf(
            "", "ethereum:", "bitcoin:", "cosmos:", "solana:",
            "ton://transfer/", "https://",
        )
        repeat(3_000) {
            val text = prefixes[rng.nextInt(prefixes.size)] +
                monkeyText(rng, alphabet, 90)
            ScanRouting.classify(text)
            PaymentUri.parse(text)
            PaymentLinks.parse(text)
        }
    }

    // ---- Fault: exact plain outcomes after narrowing ----

    @Test
    fun faultExactConversionOverflowIsPlainNull() {
        // ArithmeticException leg (longValueExact / exact).
        assertNull(ScanRouting.parseBitcoinAmountSats("9223372036854775807"))
        assertNull(ScanRouting.parseBitcoinAmountSats("0.000000001"))
        assertEquals(1L, ScanRouting.parseBitcoinAmountSats("0.00000001"))
        assertEquals(
            BigInteger("1500000"),
            PaymentUri.parseAmountToBaseUnits("1.5", 6),
        )
        assertNull(PaymentUri.parseAmountToBaseUnits("0.0000001", 6))
        assertNull(PaymentUri.parseAmountToBaseUnits("1e3", 6))
    }

    @Test
    fun faultBadPercentEscapeIsPlainRefusal() {
        // IllegalArgumentException leg of URLDecoder, all three
        // narrowed decode sites.
        val evm = PaymentUri.parse(
            "ethereum:0xde0b295669a9fd93d5f28d9ec85e40f4cb697bae" +
                "?value=%zz",
        )
        assertTrue(evm is ParseResult.Fail)
        val atom = "cosmos1r5v5srda7xfth3hn2s26txvrcrntldjumt8mhl"
        assertTrue(
            PaymentLinks.parse("cosmos:$atom?amount=%zz")
                is PaymentLinks.Parsed.Fail,
        )
        assertTrue(
            ScanRouting.classify("bitcoin:bc1qxy2kgdygjrsqtzq2n0yrf2493p83kkfjhx0wlh?amount=%zz")
                is com.bawa.wallet.qr.ScanRoute.Unsupported,
        )
    }

    @Test
    fun faultQrDecodesToIsPlainFalseOnBadGeometry() {
        // ReaderException / IAE / IndexOutOfBounds legs.
        assertFalse(StyledQrRaster.decodesTo(IntArray(0), 0, "x"))
        assertFalse(StyledQrRaster.decodesTo(IntArray(10), 100, "x"))
        assertFalse(
            StyledQrRaster.decodesTo(
                IntArray(100 * 100) { -1 }, 100, "x",
            ),
        )
        val rng = Random(20261217L)
        repeat(50) {
            val size = 21 + rng.nextInt(120)
            val pixels = IntArray(size * size) { rng.nextInt() }
            assertFalse(StyledQrRaster.decodesTo(pixels, size, "payload-$it"))
        }
    }

    @Test
    fun faultNameRegistryShortDataIsIllegalArgument() {
        for (size in listOf(0, 1, 32, 95)) {
            try {
                SnsResolver.parseNameRegistry(ByteArray(size))
                fail("size $size must refuse")
            } catch (e: IllegalArgumentException) {
                // The exact type the B10 catch now names.
            }
        }
        val ok = SnsResolver.parseNameRegistry(ByteArray(96) { it.toByte() })
        assertEquals(32, ok.parent.size)
        assertEquals(32, ok.owner.size)
        assertEquals(32, ok.classKey.size)
    }

    // ---- Fault: CustomChains corrupt persistence ----

    private class FakePrefs : SharedPreferences {
        val strings = mutableMapOf<String, String>()
        override fun getString(key: String, defValue: String?): String? =
            strings[key] ?: defValue
        override fun edit(): SharedPreferences.Editor =
            throw UnsupportedOperationException("read-only fake")
        override fun getAll(): MutableMap<String, *> =
            throw UnsupportedOperationException("not used")
        override fun getStringSet(
            key: String,
            defValues: MutableSet<String>?,
        ): MutableSet<String>? = defValues
        override fun getInt(key: String, defValue: Int): Int = defValue
        override fun getLong(key: String, defValue: Long): Long = defValue
        override fun getFloat(key: String, defValue: Float): Float = defValue
        override fun getBoolean(key: String, defValue: Boolean): Boolean =
            defValue
        override fun contains(key: String): Boolean = key in strings
        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit
    }

    @Test
    fun faultCustomChainsCorruptVariantsKeepPlainError() {
        // Every data-driven decode failure is a
        // SerializationException; the plain corruption line
        // and the untouched stored string are preserved.
        val corrupt = listOf(
            "{not json",
            "",
            "null",
            "{}",
            "[{\"chainId\":\"x\"}]",
            "[{\"chainId\":99999999999999999999999,\"name\":\"N\"," +
                "\"nativeSymbol\":\"S\",\"rpcUrl\":\"https://r.example\"}]",
            "[{\"name\":\"missing id\"}]",
            "[[[[",
        )
        for (raw in corrupt) {
            val prefs = FakePrefs()
            prefs.strings["custom_chains"] = raw
            val result = CustomChains.load(prefs)
            assertTrue("raw=$raw", result.chains.isEmpty())
            assertNotNull("raw=$raw", result.error)
            assertEquals(raw, prefs.strings["custom_chains"])
        }
    }

    @Test
    fun monkeyCustomChainsLoadNeverThrowsOnGarbage() {
        val rng = Random(20261217L)
        val alphabet = "{}[]\",:0123456789truefalsenullchainIdname"
        repeat(500) {
            val prefs = FakePrefs()
            prefs.strings["custom_chains"] =
                monkeyText(rng, alphabet, 120)
            val result = CustomChains.load(prefs)
            // Garbage never silently installs a network; a
            // valid empty-list shape is the only clean verdict.
            assertTrue(result.chains.isEmpty())
        }
    }
}
