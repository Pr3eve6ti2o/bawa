package com.bawa.wallet.engine

/**
 * WB-5 (decision-free part): watch-only extended-public-key
 * import for hardware wallets. Accepts a bare xpub/ypub/zpub
 * (and testnet forms) or an output-descriptor key expression
 * `[fingerprint/path]xpub…` as hardware wallets export, and
 * derives the EVM receive addresses. This is the watch half
 * of hardware-wallet support — no vendor USB/BLE protocol is
 * claimed, and no private material is ever accepted: an
 * extended PRIVATE key is refused by name, because importing
 * one into a watch list would silently turn a cold key hot.
 */
object XpubImport {

    const val MAX_DERIVED_ADDRESSES = 20

    private val PRIVATE_PREFIXES = listOf("xprv", "yprv", "zprv", "tprv", "uprv", "vprv")
    private val PUBLIC_PREFIXES = listOf("xpub", "ypub", "zpub", "tpub", "upub", "vpub")

    data class Imported(
        val xpub: String,
        /** Master fingerprint from a descriptor origin, lowercase hex, if given. */
        val fingerprint: String?,
        /** Derivation path from a descriptor origin, if given (e.g. "44'/60'/0'"). */
        val originPath: String?,
        /** First [MAX_DERIVED_ADDRESSES] external-chain addresses, index 0 first. */
        val addresses: List<String>,
    )

    sealed interface Result {
        data class Ok(val imported: Imported) : Result
        data class Fail(val reason: String) : Result
    }

    fun parse(raw: String, deriveCount: Int = MAX_DERIVED_ADDRESSES): Result {
        val text = raw.trim()
        if (text.isEmpty()) return Result.Fail("Paste the extended public key (xpub) from your hardware wallet.")
        var fingerprint: String? = null
        var originPath: String? = null
        var key = text
        if (text.startsWith("[")) {
            val close = text.indexOf(']')
            if (close < 0) return Result.Fail("That descriptor origin is malformed (missing ']').")
            val origin = text.substring(1, close)
            key = text.substring(close + 1).trim()
            // Descriptor key expressions may carry a trailing
            // /* or /<0;1>/* branch suffix — the account key
            // itself is what we import; branches derive here.
            key = key.substringBefore("/<").substringBefore("/*").trim()
            val parts = origin.split("/")
            val fp = parts.firstOrNull()?.lowercase().orEmpty()
            if (fp.length != 8 || fp.any { it !in '0'..'9' && it !in 'a'..'f' }) {
                return Result.Fail("That descriptor fingerprint isn't valid.")
            }
            fingerprint = fp
            originPath = parts.drop(1).joinToString("/").ifBlank { null }
            if (originPath != null && originPath.any { it !in "0123456789'’hH/" }) {
                return Result.Fail("That descriptor derivation path isn't valid.")
            }
        }
        val lower = key.lowercase()
        if (PRIVATE_PREFIXES.any { lower.startsWith(it) }) {
            return Result.Fail(
                "That is an extended PRIVATE key — never import it. " +
                    "Export the xpub (watch-only) from your hardware wallet instead.",
            )
        }
        if (PUBLIC_PREFIXES.none { lower.startsWith(it) }) {
            return Result.Fail("That isn't an extended public key (xpub/ypub/zpub).")
        }
        val count = deriveCount.coerceIn(1, MAX_DERIVED_ADDRESSES)
        val addresses = runCatching { XpubDerivation.evmAddresses(key, count) }.getOrElse {
            // RETEST10H: Fail reasons render verbatim — no
            // raw parser exception text in the line.
            return Result.Fail(
                "That extended public key couldn't be read. " +
                    "Check it was copied in full and try again.",
            )
        }
        return Result.Ok(Imported(key, fingerprint, originPath, addresses))
    }

    /** Whether [raw] looks like an extended key at all (watch-input routing). */
    fun looksLikeExtendedKey(raw: String): Boolean {
        val text = raw.trim().lowercase()
        val key = if (text.startsWith("[")) text.substringAfter(']', "") else text
        return (PUBLIC_PREFIXES + PRIVATE_PREFIXES).any { key.startsWith(it) }
    }
}
