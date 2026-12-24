package com.bawa.wallet.data

import com.bawa.wallet.tokens.TokenInfo
import java.security.MessageDigest

/**
 * Digest-pinned bundled data (B17, Noone's verified pattern): data the
 * wallet ships and trusts — the token registry and the BIP39 wordlist —
 * carries a SHA-256 pin computed over a canonical serialization. The
 * check runs when the holder object initializes and fails closed: if
 * the bundled data were ever altered (build tampering, a bad edit),
 * the app refuses to use it rather than silently trusting it.
 *
 * The wordlist pin uses Noone's exact scheme — SHA-256 over the words
 * concatenated with NO separators — and equals the constant Noone pins
 * for the standard list (ad90bf3b…), which independently confirms our
 * bundled list is byte-identical to the standard BIP39 English list.
 */
object DigestPins {
    const val WORDLIST_SHA256 = "ad90bf3beb7b0eb7e5acd74727dc0da96e0a280a258354e7293fb7e211ac03db"
    // Batch 6 (19 Dec 2026): recomputed for the 114-entry
    // registry (78 verified AAVE/LINK/UNI/USDC/USDT family
    // members added). Python replica of the canonical
    // serialization below; TokenRegistryLiveTest arbitrates
    // every entry on-chain.
    // fixall Batch B (BH-102/701): recomputed for the
    // 116-entry registry (canonical PEPE/SHIB added, same
    // replica; replica first re-verified against the
    // 114-entry pin above before the entries landed).
    const val REGISTRY_SHA256 = "f968520482f379f26c88363732eabe7a02868fd83c135d30eeb6bed69190875f"

    private fun sha256Hex(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    fun wordlistDigest(words: List<String>): String = sha256Hex(words.joinToString(""))

    fun registryDigest(entries: List<TokenInfo>): String = sha256Hex(
        entries.joinToString("\n") { e ->
            "${e.chainId}|${e.contract.lowercase()}|${e.symbol}|${e.name}|${e.decimals}"
        },
    )

    fun verifyWordlist(words: List<String>) {
        check(words.size == 2048) { "BIP39 wordlist must hold exactly 2048 words, has ${words.size}" }
        check(wordlistDigest(words) == WORDLIST_SHA256) {
            "BIP39 wordlist digest mismatch — bundled data altered, refusing to use it."
        }
    }

    fun verifyRegistry(entries: List<TokenInfo>) {
        check(registryDigest(entries) == REGISTRY_SHA256) {
            "Token registry digest mismatch — bundled data altered, refusing to use it."
        }
    }
}
