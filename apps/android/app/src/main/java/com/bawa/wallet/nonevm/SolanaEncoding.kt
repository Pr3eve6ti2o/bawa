package com.bawa.wallet.nonevm

import java.util.Base64

/**
 * AUD-005 (2026-12 re-audit): the encoding bridge between
 * WalletCore's Solana signing output and the RPC.
 *
 * WalletCore 4.8.4's Solana `SigningOutput.encoded` is Base58 —
 * always. The shipped B24 code guessed: a string whose length
 * was divisible by 4 and whose characters all sat in the
 * Base64 alphabet was passed through as "already Base64". The
 * Base58 alphabet is a subset of the Base64 alphabet, so length
 * was the only real discriminator, and roughly one signed
 * transfer in four has a Base58 length divisible by 4 — those
 * were sent to the RPC unconverted and rejected ("invalid
 * base64" / garbage-decoded signature failure), intermittently
 * and with no pattern the user could see.
 *
 * The fix is at the cause: the encoding is known at the source,
 * so the conversion never guesses. Every WalletCore Solana
 * output is Base58-decoded and Base64-encoded, deterministically.
 * Pure (java.util.Base64 + the pure [Base58] codec), so the
 * round-trip is pinned by JVM tests, including the exact
 * length-divisible-by-4 shapes the heuristic misfired on.
 */
object SolanaEncoding {

    /** WalletCore Solana output (Base58) → the Base64 string
     *  `sendTransaction` requires. Throws on a character outside
     *  the Base58 alphabet (a malformed signing output must fail
     *  here, never reach the RPC as a guess). */
    fun walletCoreOutputToBase64(encoded: String): String =
        Base64.getEncoder().encodeToString(Base58.decode(encoded))
}
