package com.bawa.wallet

import com.bawa.wallet.swap.SlippagePolicy
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Continuation batch 15 final deepening (17-18 Dec 2026):
 * B13-07 token-role fix (NonEvm SPL freshness/24h text was
 * onSurface at AlphaTokens.MutedText; now onSurfaceVariant,
 * contrast already passed both ways) and the batch14
 * observation that custom slippage 999 validation was not
 * asserted live — pinned here at the policy boundary.
 */
class ContinuationBatch15Test {

    private fun mainFile(path: String): File = listOf(
        File("app/src/main/java/com/bawa/wallet/$path"),
        File("src/main/java/com/bawa/wallet/$path"),
    ).first { it.exists() }

    @Test
    fun nonEvmMutedTextUsesVariantRoleNotAlpha() {
        val text = mainFile("ui/screens/NonEvm.kt").readText()
        assertFalse(
            "B13-07 alpha-muted text returned",
            text.contains("AlphaTokens.MutedText"),
        )
        // Wave14: range/freshness lines full ink
        // bodyMedium; alpha-muted still forbidden.
        assertEquals(
            0,
            text.split("onSurfaceVariant, // B13-07").size - 1,
        )
        assertTrue(text.contains("price freshness full ink"))
    }

    @Test
    fun customSlippage999IsRefused() {
        assertNull(SlippagePolicy.parseCustomPercent("999"))
        assertNull(SlippagePolicy.parseCustomPercent("50.0001"))
        assertEquals(
            0.5,
            SlippagePolicy.parseCustomPercent("50")!!,
            1e-12,
        )
    }
}
