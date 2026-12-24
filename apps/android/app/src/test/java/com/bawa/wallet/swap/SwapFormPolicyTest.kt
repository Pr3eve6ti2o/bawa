package com.bawa.wallet.swap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigInteger

/**
 * G16/G17 form policies (GPT-04 §1.1/§1.2/§1.5, audit §3.8):
 * the flip swaps identities only (clearing a side whose token
 * is not selectable on the other side, never substituting);
 * percentage shortcuts are floored integer math on a base the
 * caller sourced honestly; the CTA reason slot names the
 * FIRST blocker in a fixed precedence.
 */
class SwapFormPolicyTest {

    private val ethBase = SwapTokenKey(8453L, null)
    private val usdcBase = SwapTokenKey(8453L, "0xusdc")
    private val wethBase = SwapTokenKey(8453L, "0xweth")
    private val solPhantom = SwapTokenKey(999L, "0xother")

    // ---- Flip ----

    @Test
    fun flipSwapsBothSidesWhenBothSelectable() {
        val (from, to) = SwapFlipPolicy.flip(
            fromKey = ethBase,
            toKey = usdcBase,
            fromKeys = setOf(ethBase, usdcBase),
            toKeys = setOf(ethBase, usdcBase),
        )
        assertEquals(usdcBase, from)
        assertEquals(ethBase, to)
    }

    @Test
    fun flipClearsSideWhoseTokenIsNotSelectableOpposite() {
        // The receive token lives on a chain the pay list does
        // not carry: the From side clears rather than inventing
        // a substitute.
        val (from, to) = SwapFlipPolicy.flip(
            fromKey = ethBase,
            toKey = solPhantom,
            fromKeys = setOf(ethBase, usdcBase),
            toKeys = setOf(ethBase, usdcBase, solPhantom),
        )
        assertNull(from)
        assertEquals(ethBase, to)
    }

    @Test
    fun flipWithNoSelectionIsNoOp() {
        val (from, to) = SwapFlipPolicy.flip(null, null, emptySet(), emptySet())
        assertNull(from)
        assertNull(to)
    }

    @Test
    fun flipOneSidedSelectionMovesItAcross() {
        val (from, to) = SwapFlipPolicy.flip(
            fromKey = null,
            toKey = wethBase,
            fromKeys = setOf(ethBase, wethBase),
            toKeys = setOf(ethBase),
        )
        assertEquals(wethBase, from)
        assertNull(to)
    }

    // ---- Shortcuts ----

    @Test
    fun percentOfFloors() {
        assertEquals(BigInteger("249"), SwapShortcutPolicy.percentOf(BigInteger("999"), 25))
        assertEquals(BigInteger("500"), SwapShortcutPolicy.percentOf(BigInteger("1000"), 50))
        assertEquals(BigInteger("1000"), SwapShortcutPolicy.percentOf(BigInteger("1000"), 100))
        assertEquals(BigInteger.ZERO, SwapShortcutPolicy.percentOf(BigInteger.ZERO, 50))
        assertEquals(BigInteger.ZERO, SwapShortcutPolicy.percentOf(BigInteger("-5"), 50))
    }

    // ---- CTA reason precedence ----

    @Test
    fun receiveFigure_noFigureMarkIsThePanelsOwn() {
        // The mark the policy reverts to is the panel's existing
        // no-quote rendering — one character, pinned so a future
        // restyle cannot drift the two apart silently.
        assertEquals("—", SwapReceiveFigurePolicy.NO_FIGURE)
    }

    @Test
    fun receiveFigure_freshShowsTheFormattedFigure() {
        assertEquals(
            "2,040.12 USDC",
            SwapReceiveFigurePolicy.panelFigure("2,040.12 USDC", QuoteFreshness.State.FRESH),
        )
    }

    @Test
    fun receiveFigure_bufferStillShowsTheFormattedFigure() {
        // The plan scopes the change to EXPIRED only: in BUFFER
        // the quote is seconds from expiry, its countdown is on
        // screen, and Confirm is already disabled.
        assertEquals(
            "2,040.12 USDC",
            SwapReceiveFigurePolicy.panelFigure("2,040.12 USDC", QuoteFreshness.State.BUFFER),
        )
    }

    @Test
    fun receiveFigure_expiredRevertsToTheNoFigureMark() {
        assertEquals(
            "—",
            SwapReceiveFigurePolicy.panelFigure("2,040.12 USDC", QuoteFreshness.State.EXPIRED),
        )
    }

    @Test
    fun receiveFigure_noQuoteShowsTheMarkInEveryState() {
        for (state in QuoteFreshness.State.entries) {
            assertEquals("—", SwapReceiveFigurePolicy.panelFigure(null, state))
        }
    }
}
