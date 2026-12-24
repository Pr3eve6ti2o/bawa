package com.bawa.wallet.ui

import com.bawa.wallet.ui.theme.AllocationColors
import com.bawa.wallet.ui.theme.ChainColors
import com.bawa.wallet.ui.theme.SemanticColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * MAKEOVER III Step 4 D1 deepening pins (money + doorway
 * second critique): allocation strip unknown chains get
 * distinct rank colours (not one grey), known chains keep
 * brand accents, Portfolio alpha literals stay tokenised,
 * Welcome band balanced, mascot asset present.
 */
class Makeover3D1Test {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String = File(root(), rel).readText()

    @Test fun allocationUnknownChainsDistinctNotGrey() {
        // Testnet/custom ids: distinct palette slots, never Muted.
        val a = ChainColors.allocationFor(11155111L, 0)
        val b = ChainColors.allocationFor(84532L, 1)
        val c = ChainColors.allocationFor(999999L, 2)
        assertNotEquals(a, b)
        assertNotEquals(b, c)
        assertNotEquals(SemanticColors.Muted, a)
        assertEquals(AllocationColors.Palette[0], a)
        // Rank wraps safely, including negative.
        assertEquals(
            AllocationColors.Palette[AllocationColors.Palette.lastIndex],
            ChainColors.allocationFor(424242L, -1),
        )
        // Known chains keep the exact brand accent.
        assertEquals(ChainColors.forChain(1L), ChainColors.allocationFor(1L, 3))
        assertEquals(ChainColors.forChain(8453L), ChainColors.allocationFor(8453L, 0))
        assertTrue(ChainColors.isKnown(-1L))
        assertTrue(!ChainColors.isKnown(11155111L))
    }

    @Test fun portfolioAlphaLiteralsTokenisedAndStripWired() {
        val portfolio = read("ui/screens/Portfolio.kt")
        assertEquals(
            0,
            Regex("""copy\(alpha = [0-9]""").findAll(portfolio).count(),
        )
        assertTrue(portfolio.contains("ChainColors.allocationFor(segment.chainId, rank)"))
        assertTrue(portfolio.contains("Arrangement.spacedBy(Spacing.hairline * 2)")) // connect3h on-grid
        // Token header ellipsises inside its row.
        assertTrue(portfolio.contains("TextOverflow.Ellipsis"))
    }

    @Test fun welcomeBandBalancedAndFigureFirst() {
        val onboarding = read("ui/screens/Onboarding.kt")
        // MAKEOVER IV B2: hero composable owns the mascot call.
        assertTrue(onboarding.contains("mascotSize = SizeTokens.HeroMarkWelcome")) // Anatomy VH-601: 192
        assertTrue(onboarding.contains("minLines = 8"))
        val keypad = read("ui/screens/AmountKeypad.kt")
        assertTrue(keypad.contains("headlineLarge") && !keypad.contains("asDisplay"))
        val receive = read("ui/screens/Receive.kt")
        assertTrue(receive.contains("if (selectorOptions.isEmpty()) {\n                        Spacer"))
        // Mascot face asset still the one logo asset.
        val res = File("src/main/res/drawable-nodpi/wallet_splash.webp")
        val resAlt = File("app/src/main/res/drawable-nodpi/wallet_splash.webp")
        assertTrue(res.exists() || resAlt.exists())
    }
}
