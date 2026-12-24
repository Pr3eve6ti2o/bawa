package com.bawa.wallet.ui

/**
 * S1: hide-balances privacy toggle.
 *
 * One prefs key, one mask string, one pure function — so the masking
 * rule itself is unit-testable and every screen applies the same
 * replacement. This is a privacy convenience, not a security
 * control: balances still exist in the app's state and history.
 */
object BalancePrivacy {
    const val PREF_KEY = "hide_balances"
    const val MASK = "••••"

    fun mask(text: String, hidden: Boolean): String = if (hidden) MASK else text
}
