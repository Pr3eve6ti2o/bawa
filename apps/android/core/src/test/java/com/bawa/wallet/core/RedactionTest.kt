package com.bawa.wallet.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1E-F52: unit tests for the diagnostic redaction (Redaction).
 *
 * The redaction mirrors extended-key.js REDACTION_PATTERN exactly:
 * extended keys, 100+ Base58 runs, 64-hex private keys and WIF-shaped
 * keys. Fixtures are fake shapes built at runtime, never real secrets
 * (the 64-hex fixture is the letter 'a' repeated; the WIF fixture is
 * '5' + 'a' repeated — the same shapes the JS-side tests use).
 */
class RedactionTest {

    @Test
    fun `redacts a 64-hex private key`() {
        val hex64 = "a".repeat(64)
        assertEquals("[REDACTED]", Redaction.redact(hex64))
        assertEquals("key [REDACTED] end", Redaction.redact("key $hex64 end"))
    }

    @Test
    fun `redacts WIF-shaped keys`() {
        // 5/K/L uncompressed/compressed mainnet, c compressed testnet,
        // 9 as in the JS pattern.
        for (prefix in listOf("5", "K", "L", "9", "c")) {
            val wif = prefix + "a".repeat(50)
            assertEquals("[REDACTED]", Redaction.redact(wif))
        }
        assertEquals("[REDACTED]", Redaction.redact("5" + "a".repeat(51)))
    }

    @Test
    fun `still redacts extended keys and long base58 runs`() {
        val xprv = "xprv" + "1".repeat(111)
        assertEquals("[REDACTED]", Redaction.redact(xprv))
        assertEquals("[REDACTED]", Redaction.redact("1".repeat(100)))
        assertEquals("nothing secret here", Redaction.redact("nothing secret here"))
    }

    @Test
    fun `null redacts to empty`() {
        assertEquals("", Redaction.redact(null))
    }

    @Test
    fun `log line redacts the message but keeps module and code`() {
        val line = Redaction.logLine("Core", "E1", "failed: " + "a".repeat(64))
        assertTrue(line.startsWith("[Core][E1] "))
        assertTrue(!line.contains("a".repeat(64)))
        assertTrue(line.contains("[REDACTED]"))
    }
}
