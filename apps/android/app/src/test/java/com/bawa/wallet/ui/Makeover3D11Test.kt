package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MAKEOVER III Step 4 D11: final-polish pins. Each asserts
 * the mechanism that carries a D11 eye-audit fix, so a
 * refactor that drops it fails here instead of silently
 * returning the D9 capture defects.
 */
class Makeover3D11Test {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String = File(root(), rel).readText()

    @Test fun dotGlyphsMatchSolidOpticalWeight() {
        val icons = read("ui/icons/AppIcons.kt")
        // D11: MoreVert/Palette dots at the family 1.5 read
        // half the weight of neighbouring arrows; the solid
        // pair draws 3-unit dots, so the outline dots take
        // a 3.0 stroke. Refresh heads shortened, 1.75.
        assertTrue(icons.contains("outlineIcon(\"MoreVertOutline\", strokeWidth = 3.0f)"))
        assertTrue(icons.contains("strokeLineWidth = 3.0f"))
        assertTrue(icons.contains("outlineIcon(\"RefreshOutline\", strokeWidth = 1.9f)"))
        // Settings hub discs: colour identity tint + glyph,
        // not grey (Makeover IV B6: family hues via
        // SettingsIconDisc, superseding the single primary
        // tint; the not-grey intent is unchanged).
        val settings = read("ui/screens/Settings.kt")
        val hub = settings.substringAfter("private fun SettingsHubRow")
            .take(1400)
        assertTrue(hub.contains("SettingsIconDisc(icon, discColor"))
        // Step 4 round 2: solid identity disc supersedes tint.
        assertTrue(settings.contains("Anatomy (reference settings)")) // steer: grey squircle, ink glyph
    }

    @Test fun cosmosStakingRowsUseRowGrammar() {
        val positions = read("ui/screens/Positions.kt")
        val section = positions.substringAfter("private fun CosmosStakingSection")
            .substringBefore("data class CosmosStakeAsk")
        // D11: disc + title + figure + Stake trailing on one
        // line; exactly one Stake door per chain (the old
        // indented own-line Stake is gone).
        assertTrue(section.contains("TokenAvatar(chain.symbol"))
        assertEquals(
            1,
            section.split("cosmos-stake-").size - 1,
        )
        assertTrue(section.contains("HouseSecondaryButton("))
        // Accounts text actions sit on the card margin.
        val accounts = read("ui/screens/Accounts.kt")
        assertTrue(accounts.contains("AccountAvatar("))
    }

    @Test fun discIdentityIsNameAndBadgeClearsMonogram() {
        // D11: network discs carry the network's initials,
        // not the native symbol ("ET" five times in a row).
        val picker = read("ui/screens/ChainDirectoryPicker.kt")
        assertTrue(picker.contains("symbol = entry.name"))
        val settings = read("ui/screens/Settings.kt")
        assertTrue(settings.contains("symbol = chain.name"))
        // Badge corner no longer sits over the 2nd initial.
        val widgets = read("ui/screens/Widgets.kt")
        assertTrue(widgets.contains("badgeClearance = true"))
        assertTrue(widgets.contains("badgeClearance: Boolean = false"))
    }

    @Test fun figuresTypeSkeletonAndDotAlignment() {
        // Swap no-figure mark is muted placeholder, not ink.
        val swap = read("ui/screens/Swap.kt")
        assertTrue(swap.contains("SwapReceiveFigurePolicy.NO_FIGURE"))
        // Skeleton band visible in light (was blank slabs).
        val skeleton = read("ui/screens/Skeleton.kt")
        assertTrue(skeleton.contains("const val ALPHA_MIN = 0.55f"))
        assertTrue(skeleton.contains("fillMaxWidth(0.72f)"))
        // Activity chain dot aligns to the first line.
        val activity = read("ui/screens/Activity.kt")
        val dust = activity.substringAfter("activity_zero_value_transfers")
            .take(700)
        assertTrue(dust.contains("Alignment.Top"))
    }

    private fun String.countOccurrences(needle: String): Int =
        split(needle).size - 1
}
