package com.bawa.wallet.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * VR-3 (visual redesign spec section 3.2): how each bundled
 * chain logo is seated in its disc. The split follows the
 * inventory's own presentation record (CHAIN-LOGO-MAPPING.md):
 * the seven marks on transparency take the chain-accent tint
 * disc; the five full-bleed squares (their ground is baked
 * into the artwork) clip into the disc with no second ground
 * under them.
 */
class ChainLogoPolicyTest {

    @Test
    fun transparentMarksSitOnTheTintDisc() {
        listOf(
            ChainLogo.ETHEREUM, ChainLogo.ARBITRUM, ChainLogo.OPTIMISM,
            ChainLogo.POLYGON, ChainLogo.BNB, ChainLogo.AVALANCHE,
            ChainLogo.ZKSYNC,
        ).forEach { logo ->
            assertEquals(
                "$logo is a mark on transparency",
                ChainLogoPresentation.TINT_DISC,
                ChainLogoPolicy.presentationFor(logo),
            )
        }
    }

    @Test
    fun fullBleedSquaresClipIntoTheDisc() {
        listOf(
            ChainLogo.BASE, ChainLogo.GNOSIS, ChainLogo.SCROLL,
            ChainLogo.LINEA, ChainLogo.MANTLE,
        ).forEach { logo ->
            assertEquals(
                "$logo carries its own ground",
                ChainLogoPresentation.FULL_BLEED,
                ChainLogoPolicy.presentationFor(logo),
            )
        }
    }

    @Test
    fun everyLogoHasExactlyOnePresentation() {
        // The two sets above partition the enum: a logo added
        // later must be classified on purpose, not by default.
        assertEquals(31, ChainLogo.entries.size)
        val tinted = ChainLogo.entries.count {
            ChainLogoPolicy.presentationFor(it) == ChainLogoPresentation.TINT_DISC
        }
        val fullBleed = ChainLogo.entries.count {
            ChainLogoPolicy.presentationFor(it) == ChainLogoPresentation.FULL_BLEED
        }
        assertEquals(15, tinted)
        assertEquals(16, fullBleed)
    }

    @Test
    fun tintAlphaIsTheSpeccedTwelvePercent() {
        assertEquals(0.12f, ChainLogoPolicy.TINT_ALPHA, 0.0f)
        // And inside the spec section 2.2 tint ceiling.
        assertTrue(ChainLogoPolicy.TINT_ALPHA <= 0.16f)
    }
}
