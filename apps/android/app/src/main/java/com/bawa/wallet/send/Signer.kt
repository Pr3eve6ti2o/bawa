package com.bawa.wallet.send

import com.bawa.wallet.engine.KeyEngine
import com.bawa.wallet.engine.SeedMaterial
import com.bawa.wallet.vault.VaultCrypto

/** Signs 32-byte hashes for one account. Production: WalletCore. Tests: BouncyCastle. */
fun interface Signer {
    fun signHash(hash: ByteArray): ByteArray
}

/**
 * Production signer: keys stay inside WalletCore via KeyEngine (B03).
 *
 * RECHECK F3 (CORE-014/015/021): the phrase is held as a
 * CharArray copy, not a long-lived String field, and [close]
 * wipes it. Signers are single-use (currentSigner() per
 * execution) and SendService.execute closes the signer on
 * every path out, so no signer handle survives a lock or an
 * execution. The transient String inside [signHash] /
 * [address] is unavoidable — WalletCore's JNI API takes
 * String — but it now lives for one call, not for the
 * signer's lifetime.
 */
class WalletCoreSigner(
    mnemonic: SeedMaterial,
    private val accountIndex: Int = 0,
) : Signer, AutoCloseable {
    private val mnemonicChars: CharArray = mnemonic.mnemonic.toCharArray()
    // BUGFIX B2: the extra word is held and wiped exactly like
    // the phrase — a signer for a passphrase wallet must sign
    // with the passphrase keys, never the plain wallet's.
    private val passphraseChars: CharArray = mnemonic.passphrase.toCharArray()

    private fun seedMaterial(): SeedMaterial =
        SeedMaterial(String(mnemonicChars), String(passphraseChars))
    private var closed = false

    val address: String by lazy {
        check(!closed) { "signer already wiped" }
        KeyEngine.evmAddress(seedMaterial(), accountIndex)
    }

    override fun signHash(hash: ByteArray): ByteArray {
        check(!closed) { "signer already wiped" }
        return KeyEngine.signHash(seedMaterial(), accountIndex, hash)
    }

    /** Wipes the held phrase. Idempotent; the signer is unusable after. */
    override fun close() {
        VaultCrypto.wipe(mnemonicChars)
        VaultCrypto.wipe(passphraseChars)
        closed = true
    }

    // IMPORTEDB8 (A6): pinned redacted — a future conversion to a
    // data class must not start printing the mnemonic.
    override fun toString(): String =
        "WalletCoreSigner(accountIndex=$accountIndex, mnemonic=<redacted>)"
}
