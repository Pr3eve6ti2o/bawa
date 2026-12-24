package com.bawa.wallet.ui

import com.bawa.wallet.vault.WalletOrigin
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PR-1 (plan 1.15): the restored-empty explainer fires
 * only for an imported wallet at the checked-empty
 * outcome. A created wallet is expected to be empty; an
 * unknown origin (a pre-PR-1 vault) is never guessed at;
 * a non-empty portfolio has no empty state to annotate.
 */
class RestoreEmptyPolicyTest {

    @Test
    fun importedAndEmptyShowsTheExplainer() {
        assertTrue(RestoreEmptyPolicy.showsExplainer(WalletOrigin.IMPORTED, portfolioEmpty = true))
    }

    @Test
    fun importedWithHoldingsShowsNothing() {
        assertFalse(RestoreEmptyPolicy.showsExplainer(WalletOrigin.IMPORTED, portfolioEmpty = false))
    }

    @Test
    fun createdAndEmptyShowsNothing() {
        assertFalse(RestoreEmptyPolicy.showsExplainer(WalletOrigin.CREATED, portfolioEmpty = true))
    }

    @Test
    fun unknownOriginAndEmptyShowsNothing() {
        assertFalse(RestoreEmptyPolicy.showsExplainer(null, portfolioEmpty = true))
    }

    @Test
    fun explainerNamesTheDerivationPathPossibility() {
        // The copy's substance is the plan's: restored
        // correctly, and the other app's derivation path
        // named as a possibility — never a certainty.
        // B3 plain words: same possibility, no jargon.
        assertTrue(RestoreEmptyPolicy.LINE.contains("different addresses"))
        assertTrue(RestoreEmptyPolicy.LINE.contains("may"))
    }
}
