package com.bawa.wallet

import com.bawa.wallet.ui.HeroPricePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** DEEPENING D1 regression: hero price vs font scale. */
class DeepenD1Test {
    @Test fun normalFontEthStaysLarge() {
        assertEquals(
            HeroPricePolicy.Size.LARGE,
            HeroPricePolicy.size("$1,400.99", 1.0f),
        )
        assertFalse(HeroPricePolicy.stackChange(1.0f))
    }

    @Test fun font13EthStaysLargeUnstacked() {
        assertEquals(
            HeroPricePolicy.Size.LARGE,
            HeroPricePolicy.size("$1,401.03", 1.3f),
        )
        assertFalse(HeroPricePolicy.stackChange(1.3f))
    }

    @Test fun font20EthStepsDownAndStacks() {
        // The captured bug: "$1,400.9..." truncated + overlap.
        assertEquals(
            HeroPricePolicy.Size.MEDIUM,
            HeroPricePolicy.size("$1,400.99", 2.0f),
        )
        assertTrue(HeroPricePolicy.stackChange(2.0f))
    }

    @Test fun longFigureStepsDownAtNormalFont() {
        assertEquals(
            HeroPricePolicy.Size.MEDIUM,
            HeroPricePolicy.size("$0.000003476123", 1.0f),
        )
        // RETEST10H SA-13: pressure 30 now steps below the old
        // TITLE floor to COMPACT instead of clipping at 40sp
        // effective; the hero also wraps to a second line.
        assertEquals(
            HeroPricePolicy.Size.COMPACT,
            HeroPricePolicy.size("$0.000003476123", 2.0f),
        )
    }

    @Test fun labelScaleUncappedUpTo13() {
        assertEquals(13f, com.bawa.wallet.ui.LabelScalePolicy.cappedSp(13f, 1.0f), 0.001f)
        assertEquals(13f * 1.12f / 1.3f, com.bawa.wallet.ui.LabelScalePolicy.cappedSp(13f, 1.3f), 0.001f) // RETEST10H VA-02 tighter cap
    }

    @Test fun labelScaleDampedAt20StillLargerThanNormal() {
        val eff = com.bawa.wallet.ui.LabelScalePolicy.effectiveSp(13f, 2.0f)
        assertEquals(14.56f, eff, 0.01f) // 13*1.12 RETEST10H VA-02
        assertTrue(eff > 13f)
        // Browser (7 chars) at ~0.5em avg fits an 82dp slot.
        assertTrue(7 * 0.5f * eff < 82f)
    }

    @Test fun tinySubscriptStaysLargeAtNormalFont() {
        assertEquals(
            HeroPricePolicy.Size.LARGE,
            HeroPricePolicy.size("$0.0\u20853476", 1.0f),
        )
    }
}
