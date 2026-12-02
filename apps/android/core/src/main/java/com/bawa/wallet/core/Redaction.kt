package com.bawa.wallet.core

/**
 * Diagnostic redaction — docs 14 §5.4, mirroring derive.js exactly.
 * Defence in depth only: this cannot recognise mnemonic phrases or
 * every short secret. Prevention (never collecting secrets) is the rule;
 * redaction is the backstop.
 */
object Redaction {
    private val EXTENDED_KEY_PREFIXES = listOf(
        "xprv", "xpub", "yprv", "ypub", "zprv", "zpub",
        "Yprv", "Ypub", "Zprv", "Zpub", "tprv", "tpub",
        "uprv", "upub", "vprv", "vpub",
    )
    private val extendedKeyRegex = Regex(
        "(?:${EXTENDED_KEY_PREFIXES.joinToString("|")})[1-9A-HJ-NP-Za-km-z]+",
    )
    private val longBase58Regex = Regex("[1-9A-HJ-NP-Za-km-z]{100,}")
    // 1E-F52: the 64-hex private-key and WIF patterns, mirroring
    // extended-key.js REDACTION_PATTERN (Phase 4, F-40). The header
    // used to claim an exact mirror while these two were missing.
    // Like the JS side, the 64-hex pattern also redacts tx-hash-shaped
    // strings in diagnostic messages — the same trade-off F-40
    // accepted there (a 64-hex key in an error message is the risk;
    // validation rejects private keys before the call, so exposure
    // needs a validation bypass, but redaction is the last line).
    private val hex64Regex = Regex("[0-9a-fA-F]{64}")
    private val wifRegex = Regex("[5KL9c][1-9A-HJ-NP-Za-km-z]{50,51}")

    /** Replace extended-key-like strings, 100+ Base58 runs, 64-hex strings and WIF-shaped keys with [REDACTED]. */
    fun redact(message: String?): String {
        if (message == null) return ""
        var out = extendedKeyRegex.replace(message, "[REDACTED]")
        out = longBase58Regex.replace(out, "[REDACTED]")
        out = hex64Regex.replace(out, "[REDACTED]")
        out = wifRegex.replace(out, "[REDACTED]")
        return out
    }

    /** Safe log line: redacted message + module + stable code, never raw causes. */
    fun logLine(module: String, code: String, message: String?): String =
        "[$module][$code] ${redact(message)}"
}
