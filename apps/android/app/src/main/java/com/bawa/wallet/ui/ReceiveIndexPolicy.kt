package com.bawa.wallet.ui

/**
 * RECHECK F3 (CORE-032): receive/change index selection.
 *
 * This wallet's accounts are address indices on the BIP-44
 * external chain (m/44'/60'/0'/0/i — account i IS receive
 * index i). The picker therefore offers two things, in order:
 * the account (switching it is the existing account switch),
 * and the branch/index within the account level
 * (m/44'/60'/0'/{0,1}/index, KeyEngine.evmAddressAt).
 *
 * The default selection is always the current account's own
 * address (receive branch, index = account index), so opening
 * Receive shows exactly the address it showed before this
 * picker existed. Any other selection is a deliberate
 * deviation and carries [warningFor]: a receive-branch index
 * is another account's address (switch or add that account to
 * see and spend it here); a change-branch address is
 * derivable from the phrase but this app does not show its
 * balance or spend from it — funds sent there are recoverable
 * with the phrase in any BIP-44 wallet, and the warning says
 * so before the QR is shared, never after.
 */
object ReceiveIndexPolicy {

    /** Indices offered per branch (0..19) — beyond the account list's reach. */
    const val MAX_INDEX = 19

    data class Selection(val branch: Int, val index: Int) {
        val isChange: Boolean get() = branch == 1
    }

    /** The selection that reproduces [accountIndex]'s own address. */
    fun defaultFor(accountIndex: Int): Selection = Selection(branch = 0, index = accountIndex)

    fun isDefault(selection: Selection, accountIndex: Int): Boolean =
        selection == defaultFor(accountIndex)

    /** Picker labels: "Receive #0" … "Receive #19", "Change #0" … "Change #19". */
    fun options(): List<String> =
        (0..MAX_INDEX).map { "Receive #$it" } + (0..MAX_INDEX).map { "Change #$it" }

    fun selectionAt(optionIndex: Int): Selection =
        if (optionIndex <= MAX_INDEX) {
            Selection(branch = 0, index = optionIndex)
        } else {
            Selection(branch = 1, index = optionIndex - MAX_INDEX - 1)
        }

    fun optionIndexOf(selection: Selection): Int =
        if (selection.branch == 0) selection.index else MAX_INDEX + 1 + selection.index

    fun label(selection: Selection): String =
        (if (selection.isChange) "Change" else "Receive") + " #${selection.index}"

    /** The derivation path, for the picker's detail line. */
    fun path(selection: Selection): String =
        "m/44'/60'/0'/${selection.branch}/${selection.index}"

    /**
     * The warning a non-default selection carries, or null for
     * the account's own address. [accountCount] distinguishes
     * "another account you already have" from "an index with
     * no account yet".
     */
    fun warningFor(selection: Selection, accountIndex: Int, accountCount: Int): String? {
        if (isDefault(selection, accountIndex)) return null
        return when {
            selection.isChange ->
                "This is a change-branch address (${path(selection)}). " +
                    "Funds sent here are controlled by your recovery phrase, " +
                    "but this app does not show its balance or spend from it. " +
                    "Only share it if you know you can recover it elsewhere."
            selection.index < accountCount ->
                "This is Account ${selection.index + 1}'s address, not the " +
                    "account you are viewing. Funds sent here appear under " +
                    "that account."
            else ->
                "This address has no account in this wallet yet. Funds sent " +
                    "here are controlled by your recovery phrase; add accounts " +
                    "until index ${selection.index} to see and spend them here."
        }
    }
}
