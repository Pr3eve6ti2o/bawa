package com.bawa.wallet.engine

/**
 * BUGFIX B2 (CORE-025/103): the seed material every derivation
 * runs on — the recovery phrase plus the optional BIP39
 * passphrase (the "extra word" in the app's plain words).
 *
 * Before this type existed, every KeyEngine entry point took a
 * bare mnemonic String and withWallet always passed an empty
 * passphrase to WalletCore, so importing a passphrase wallet
 * silently derived a DIFFERENT wallet's addresses. Making the
 * pair one type means the compiler now refuses any derivation
 * call site that has not decided which passphrase applies —
 * there is no default to forget.
 *
 * The passphrase is never stored anywhere except inside the
 * encrypted vault payload, beside the phrase it belongs to
 * (WalletSecrets.passphrase); this object is its in-memory
 * form for the duration of one operation, like the phrase
 * itself. toString is redacted: neither half ever prints.
 */
class SeedMaterial(
    val mnemonic: String,
    val passphrase: String = "",
) {
    /** True when an extra word is set (empty = the plain wallet). */
    val hasPassphrase: Boolean get() = passphrase.isNotEmpty()

    override fun toString(): String =
        "SeedMaterial(mnemonic=<redacted>, passphrase=<redacted>, " +
            "hasPassphrase=$hasPassphrase)"
}
