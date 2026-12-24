package com.bawa.wallet.ui

import com.bawa.wallet.vault.WalletOrigin

/**
 * PR-1 (plan 1.15, ADAPT): the empty-restored-wallet
 * explainer. A restored wallet that reads empty is usually
 * not broken — it is usually a derivation-path difference
 * between the app that held the funds and this one (this
 * wallet derives only the standard paths: BIP-44 EVM,
 * BIP-84 BTC, Phantom-path SOL). The home empty state
 * carries the hint only when the vault's own record says
 * the wallet was imported AND the checked-scope read came
 * back empty:
 *
 * - a CREATED wallet is expected to be empty — the plain
 *   empty state is the whole story, no hint;
 * - an origin of null (a vault written before PR-1
 *   recorded it) is unknown, and the policy never guesses;
 * - a non-empty portfolio has no empty state to annotate.
 *
 * The line is a statement of the likely cause, worded as a
 * possibility ("may differ") — the app cannot know which
 * path another wallet used, and never claims to.
 */
object RestoreEmptyPolicy {

    // B3: plain verdict, no jargon ("derivation path" retired
    // from the surface; the fact is unchanged). R1: the
    // heading ("No balance yet") is the state block's; this
    // line is only the consequence under it.
    const val LINE: String =
        "Other apps may use different addresses."

    fun showsExplainer(origin: WalletOrigin?, portfolioEmpty: Boolean): Boolean =
        origin == WalletOrigin.IMPORTED && portfolioEmpty
}
