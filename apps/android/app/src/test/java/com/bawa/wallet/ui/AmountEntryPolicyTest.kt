package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * G13: the amount-entry honesty contract (GPT-03 §2, audit
 * §3.13). The pinned rules: toggling never re-derives the
 * entered value (forth-and-back restores the exact string,
 * both directions); a first press in the non-authoritative
 * mode starts fresh there and claims authority; fiat
 * submission is exact BigDecimal division at scale
 * decimals+10; dot/zero/length rules are exact.
 */
class AmountEntryPolicyTest {

    private fun type(state: AmountEntryState, text: String): AmountEntryState {
        var s = state
        for (c in text) {
            s = if (c == '.') {
                AmountEntryPolicy.pressDot(s)
            } else {
                AmountEntryPolicy.pressDigit(s, c)
            }
        }
        return s
    }

    private val price = BigDecimal("2000")
    private val rate = BigDecimal.ONE

    @Test
    fun toggleForthAndBackRestoresExactTokenEntry() {
        var s = type(AmountEntryState(), "1.2300")
        assertEquals("1.2300", s.tokenText)
        s = AmountEntryPolicy.toggle(s, AmountMode.FIAT)
        // The fiat side shows a derived estimate, not a buffer.
        assertEquals("2460.00", AmountEntryPolicy.displayText(s, 18, price, rate))
        assertEquals("", s.fiatText)
        s = AmountEntryPolicy.toggle(s, AmountMode.TOKEN)
        assertEquals("1.2300", AmountEntryPolicy.displayText(s, 18, price, rate))
        assertEquals("1.2300", s.tokenText)
        assertEquals(AmountMode.TOKEN, s.authoritative)
    }

    @Test
    fun toggleForthAndBackRestoresExactFiatEntry() {
        var s = AmountEntryPolicy.toggle(AmountEntryState(), AmountMode.FIAT)
        s = type(s, "250.50")
        assertEquals("250.50", s.fiatText)
        assertEquals(AmountMode.FIAT, s.authoritative)
        s = AmountEntryPolicy.toggle(s, AmountMode.TOKEN)
        assertEquals("0.12525", AmountEntryPolicy.displayText(s, 18, price, rate))
        assertEquals("", s.tokenText)
        s = AmountEntryPolicy.toggle(s, AmountMode.FIAT)
        assertEquals("250.50", AmountEntryPolicy.displayText(s, 18, price, rate))
    }

    @Test
    fun firstPressInNonAuthoritativeModeStartsFreshAndClaimsAuthority() {
        var s = type(AmountEntryState(), "1.5")
        s = AmountEntryPolicy.toggle(s, AmountMode.FIAT)
        s = AmountEntryPolicy.pressDigit(s, '3')
        assertEquals("3", s.fiatText)
        assertEquals(AmountMode.FIAT, s.authoritative)
        // The old token buffer is untouched — never written back.
        assertEquals("1.5", s.tokenText)
        // And the token side now displays the fiat entry's estimate.
        s = AmountEntryPolicy.toggle(s, AmountMode.TOKEN)
        assertEquals("0.0015", AmountEntryPolicy.displayText(s, 18, price, rate))
    }

    @Test
    fun fiatSubmissionIsExactDivision() {
        var s = AmountEntryPolicy.toggle(AmountEntryState(), AmountMode.FIAT)
        s = type(s, "100")
        // 100 / (2000 × 1) = 0.05 ETH exactly.
        assertEquals(
            BigInteger("50000000000000000"),
            AmountEntryPolicy.submissionRaw(s, 18, price, rate),
        )
        // With an FX rate: 100 / (2000 × 0.5) = 0.1 ETH exactly.
        assertEquals(
            BigInteger("100000000000000000"),
            AmountEntryPolicy.submissionRaw(s, 18, price, BigDecimal("0.5")),
        )
        // A 6-decimal token at $1: $25 is exactly 25,000,000 units.
        var s25 = AmountEntryPolicy.toggle(AmountEntryState(), AmountMode.FIAT)
        s25 = type(s25, "25")
        assertEquals(
            BigInteger("25000000"),
            AmountEntryPolicy.submissionRaw(s25, 6, BigDecimal.ONE, rate),
        )
    }

    @Test
    fun tokenSubmissionUsesTheExactExistingParse() {
        val s = type(AmountEntryState(), "0.1")
        assertEquals(
            BigInteger("100000000000000000"),
            AmountEntryPolicy.submissionRaw(s, 18, price, rate),
        )
        // Excess precision is invalid, never rounded.
        val dust = type(AmountEntryState(), "0.0000001")
        assertNull(AmountEntryPolicy.submissionRaw(dust, 6, price, rate))
    }

    @Test
    fun dotAndLeadingZeroRules() {
        var s = AmountEntryState()
        s = AmountEntryPolicy.pressDigit(s, '0')
        assertEquals("0", s.tokenText)
        s = AmountEntryPolicy.pressDigit(s, '0')
        assertEquals("0", s.tokenText) // no pile-up
        s = AmountEntryPolicy.pressDigit(s, '5')
        assertEquals("5", s.tokenText) // zero replaced
        s = AmountEntryPolicy.pressDot(s)
        assertEquals("5.", s.tokenText)
        s = AmountEntryPolicy.pressDot(s)
        assertEquals("5.", s.tokenText) // single dot only
        s = AmountEntryPolicy.pressDigit(s, '5')
        assertEquals("5.5", s.tokenText)
        s = AmountEntryPolicy.backspace(s)
        assertEquals("5.", s.tokenText)
        // A dot on an empty buffer starts "0.".
        val fresh = AmountEntryPolicy.pressDot(AmountEntryState())
        assertEquals("0.", fresh.tokenText)
    }

    @Test
    fun lengthCapHolds() {
        var s = AmountEntryState()
        repeat(40) { s = AmountEntryPolicy.pressDigit(s, '9') }
        assertEquals(AmountEntryPolicy.MAX_CHARS, s.tokenText.length)
    }

    @Test
    fun maxLandsInTokenModeAsAuthoritativeAndEditingContinues() {
        var s = AmountEntryPolicy.toggle(AmountEntryState(), AmountMode.FIAT)
        s = type(s, "42")
        s = AmountEntryPolicy.setMax(s, "2.5")
        assertEquals(AmountMode.TOKEN, s.mode)
        assertEquals(AmountMode.TOKEN, s.authoritative)
        assertEquals("2.5", s.tokenText)
        // Editing after MAX is ordinary editing of the MAX text.
        s = AmountEntryPolicy.backspace(s)
        assertEquals("2.", s.tokenText)
        s = AmountEntryPolicy.pressDigit(s, '7')
        assertEquals("2.7", s.tokenText)
        assertEquals(
            BigInteger("2700000000000000000"),
            AmountEntryPolicy.submissionRaw(s, 18, price, rate),
        )
    }

    @Test
    fun backspaceInFiatViewOfTokenEntryIsANoOp() {
        // F-03: the user typed a token entry, toggled to the
        // fiat view (a derived estimate on screen) and pressed
        // backspace. Pre-fix, beginEdit transferred authority
        // to the empty fiat buffer and the token entry was
        // silently discarded (submission read null). The
        // backspace must change NOTHING.
        var s = type(AmountEntryState(), "1.5")
        s = AmountEntryPolicy.toggle(s, AmountMode.FIAT)
        val after = AmountEntryPolicy.backspace(s)
        assertEquals(s, after)
        assertEquals("1.5", after.tokenText)
        assertEquals("", after.fiatText)
        assertEquals(AmountMode.TOKEN, after.authoritative)
        assertEquals(AmountMode.FIAT, after.mode)
        // The entry still submits exactly what was typed.
        assertEquals(
            BigInteger("1500000000000000000"),
            AmountEntryPolicy.submissionRaw(after, 18, price, rate),
        )
        // And the fiat view still shows the typed entry's
        // derived estimate, untouched.
        assertEquals("3000.00", AmountEntryPolicy.displayText(after, 18, price, rate))
    }

    @Test
    fun backspaceInTokenViewOfFiatEntryIsANoOp() {
        // F-03, the mirror direction: a fiat entry viewed from
        // the token side survives a backspace there.
        var s = AmountEntryPolicy.toggle(AmountEntryState(), AmountMode.FIAT)
        s = type(s, "250.50")
        s = AmountEntryPolicy.toggle(s, AmountMode.TOKEN)
        val after = AmountEntryPolicy.backspace(s)
        assertEquals(s, after)
        assertEquals("250.50", after.fiatText)
        assertEquals(AmountMode.FIAT, after.authoritative)
        // 250.50 / 2000 = 0.12525 ETH exactly.
        assertEquals(
            BigInteger("125250000000000000"),
            AmountEntryPolicy.submissionRaw(after, 18, price, rate),
        )
    }

    @Test
    fun repeatedBackspacesInDerivedViewStillDiscardNothing() {
        var s = type(AmountEntryState(), "12.34")
        s = AmountEntryPolicy.toggle(s, AmountMode.FIAT)
        repeat(5) { s = AmountEntryPolicy.backspace(s) }
        assertEquals("12.34", s.tokenText)
        assertEquals(AmountMode.TOKEN, s.authoritative)
        // Toggling back shows the entry exactly as typed.
        s = AmountEntryPolicy.toggle(s, AmountMode.TOKEN)
        assertEquals("12.34", AmountEntryPolicy.displayText(s, 18, price, rate))
    }

    @Test
    fun backspaceEditsAFreshEntryStartedInTheSwitchedMode() {
        // The no-op is only for the DERIVED view: once a digit
        // press in the switched mode has claimed authority
        // (the documented start-fresh behaviour), backspace is
        // ordinary editing of that fresh entry.
        var s = type(AmountEntryState(), "1.5")
        s = AmountEntryPolicy.toggle(s, AmountMode.FIAT)
        s = AmountEntryPolicy.pressDigit(s, '3')
        assertEquals(AmountMode.FIAT, s.authoritative)
        s = AmountEntryPolicy.backspace(s)
        assertEquals("", s.fiatText)
        assertEquals(AmountMode.FIAT, s.authoritative)
        // The abandoned token buffer was never edited in place.
        assertEquals("1.5", s.tokenText)
    }

    @Test
    fun digitAfterDerivedViewBackspaceStillStartsFresh() {
        // The F-03 no-op must not disturb the documented
        // digit behaviour in the non-authoritative mode.
        var s = type(AmountEntryState(), "1.5")
        s = AmountEntryPolicy.toggle(s, AmountMode.FIAT)
        s = AmountEntryPolicy.backspace(s)
        s = AmountEntryPolicy.pressDigit(s, '7')
        assertEquals("7", s.fiatText)
        assertEquals(AmountMode.FIAT, s.authoritative)
        assertEquals("1.5", s.tokenText)
    }

    @Test
    fun unpricedAssetHasNoFiatMath() {
        var s = AmountEntryPolicy.toggle(AmountEntryState(), AmountMode.FIAT)
        s = type(s, "100")
        assertNull(AmountEntryPolicy.fiatPerToken(null, rate))
        assertNull(AmountEntryPolicy.submissionRaw(s, 18, null, rate))
        assertNull(AmountEntryPolicy.secondaryEstimate(s, 18, null, rate))
        // The non-authoritative display has nothing honest to show.
        val tokenSide = AmountEntryPolicy.toggle(s, AmountMode.TOKEN)
        assertEquals("", AmountEntryPolicy.displayText(tokenSide, 18, null, rate))
    }
}
