package com.bawa.wallet.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Wallets screen never shows a full xpub (F-30): the display is
 * first 12 + "…" + last 8, and the truncation lives in
 * truncateXpubForDisplay so the privacy invariant is unit-tested
 * here instead of only eyeballed on the screen.
 */
class XpubDisplayTest {

    // Real ETH test xpub (ExtendedKeyValidatorTest fixture).
    private val xpub =
        "xpub6BsRBaXawwf5vGydzpBSDXrQJ5rZKrZQGPTWkXRTWXz1KZ11D8TixEwX3uBWHwZE1DzQJuyLT9hgZcp4bFKfYNCx5cYCYBQqP5jbxcVQumc"

    @Test
    fun truncatedFormShowsFirst12AndLast8() {
        assertEquals("${xpub.take(12)}…${xpub.takeLast(8)}", truncateXpubForDisplay(xpub))
    }

    @Test
    fun fullXpubNeverAppears() {
        val shown = truncateXpubForDisplay(xpub)
        assertFalse(shown.contains(xpub))
        assertTrue(shown.length < xpub.length)
    }

    @Test
    fun shortInputIsNeverShownInFull() {
        // A short string (not a real xpub) shows first 4 + "…" only.
        assertEquals("shor…", truncateXpubForDisplay("short"))
        assertFalse(truncateXpubForDisplay("short").contains("short"))
    }
}
