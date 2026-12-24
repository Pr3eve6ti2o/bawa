package com.bawa.wallet

import com.bawa.wallet.ui.HeroPolicy
import com.bawa.wallet.ui.LabelScalePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** DEEPENING L4: home freshness honesty while refreshing. */
class DeepenL4Test {
    @Test fun refreshingSaysUpdatingNotUpdated() {
        // Anatomy B: quiet on the open surface (null, never
        // "Updated" certifying a partial total); the
        // detailed wording survives for Data details.
        val at = 1_700_000_000_000L
        assertNull(HeroPolicy.freshnessText(at, false, 0, refreshing = true))
        assertNull(HeroPolicy.freshnessText(null, false, 0, refreshing = true))
        assertEquals(
            "Updating…",
            HeroPolicy.freshnessText(at, false, 0, refreshing = true, detailed = true),
        )
    }

    @Test fun navLabelShrinksAtSmallWidth() {
        // 308dp: Browser must fit its ~61dp slot whole.
        val small = LabelScalePolicy.cappedSp(13f, 1.0f, 308)
        assertTrue(small < 13f)
        assertTrue(small >= 13f * 0.82f)
        assertEquals(13f, LabelScalePolicy.cappedSp(13f, 1.0f, 411), 0.01f)
        // Font damping still applies on top.
        assertTrue(
            LabelScalePolicy.cappedSp(13f, 2.0f, 308) <
                LabelScalePolicy.cappedSp(13f, 2.0f, 411),
        )
    }

    @Test fun settledStatesUnchanged() {
        val at = 1_700_000_000_000L
        assertEquals(
            "Updated ${HeroPolicy.clockTime(at)}",
            HeroPolicy.freshnessText(at, false, 0),
        )
        assertNull(HeroPolicy.freshnessText(null, false, 0))
        assertNull(HeroPolicy.freshnessText(null, true, 0, refreshing = true))
        assertEquals(
            "Refresh failed",
            HeroPolicy.freshnessText(null, true, 0, refreshing = true, detailed = true),
        )
    }
}
