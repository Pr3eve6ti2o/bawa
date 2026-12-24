package com.bawa.wallet.ui

/**
 * BUGFIX B2 (CORE-025/103): the BIP39 passphrase in plain
 * words — the "extra word". One home for the copy so import,
 * create-advanced and the Settings phrase reveal can never
 * drift into three different explanations of the same risk.
 *
 * The rule the words carry: the extra word is part of the
 * wallet. The same recovery phrase with a different extra
 * word (or none) is a different wallet with different
 * addresses — there is no "wrong word" error to catch it,
 * which is exactly why the warning sits beside the field,
 * not behind an expander.
 */
object PassphrasePolicy {

    /** The expander title on import / create-advanced. */
    const val SECTION_TITLE: String = "Extra word (advanced)"

    const val FIELD_LABEL: String = "Extra word only you know"

    const val CONFIRM_LABEL: String = "Type the extra word again"

    /** Beside the import field. */
    const val IMPORT_LINE: String =
        "Only if this wallet was made with an extra word. " +
            "A different word means a different wallet — check the " +
            "address on the next screen is yours. Leave empty if " +
            "you never set one."

    /** Beside the create-advanced field. */
    const val CREATE_LINE: String =
        "Optional. An extra word only you know, on top of your " +
            "recovery phrase. A different word means a different " +
            "wallet, and nobody can recover it for you. Write it " +
            "down with your words. Most people leave this empty."

    /** On the Settings phrase reveal when one is set. */
    const val REVEAL_LINE: String =
        "This wallet also uses an extra word. These words alone " +
            "open a different wallet — you need both."

    const val MISMATCH_LINE: String =
        "The extra words don't match. Nothing was created."

    /**
     * Create-path gate: an empty extra word needs no confirm;
     * a set one must be typed twice, byte for byte. The word
     * is never trimmed or case-folded anywhere — BIP39 treats
     * "Word", "word" and "word " as three different wallets,
     * so the confirm compares exactly what will be derived.
     */
    fun confirmOk(passphrase: String, confirm: String): Boolean =
        passphrase.isEmpty() || passphrase == confirm
}
