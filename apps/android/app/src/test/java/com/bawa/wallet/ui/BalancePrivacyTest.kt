package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** S1: the masking rule itself — every screen must apply the same one. */
class BalancePrivacyTest {

    @Test
    fun maskReplacesAnyAmountWithBulletsWhenHidden() {
        assertEquals("••••", BalancePrivacy.mask("$1,234.56", true))
        assertEquals("••••", BalancePrivacy.mask("1.245 ETH", true))
        assertEquals("••••", BalancePrivacy.mask("—", true))
    }

    @Test
    fun maskPassesAmountsThroughWhenShown() {
        assertEquals("$1,234.56", BalancePrivacy.mask("$1,234.56", false))
        assertEquals("1.245 ETH", BalancePrivacy.mask("1.245 ETH", false))
    }

    @Test
    fun prefsKeyIsStable() {
        // The ViewModel and the UI agree on this key; renaming it
        // would silently drop every user's saved choice.
        assertEquals("hide_balances", BalancePrivacy.PREF_KEY)
    }
}
