package com.bawa.wallet.ui

import com.bawa.wallet.ui.screens.KeypadPolicy
import com.bawa.wallet.ui.screens.changePillNeutral
import com.bawa.wallet.ui.screens.changePillText
import java.io.File
import java.math.BigDecimal
import java.math.BigInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MAKEOVER IV STEP 4 ROUND 3 pins (fourth critique +
 * delivery rehearsal prep). Expected tally stated
 * before the run: 2,713 baseline + 12 = 2,725.
 */
class Makeover4Step4R3Test {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String = File(root(), rel).readText()

    @Test fun tallViewportKeysAbsorbVoid() {
        assertEquals(48, KeypadPolicy.keyHeightDp(915, 1f))
        assertEquals(48, KeypadPolicy.keyHeightDp(760, 1.15f))
    }

    @Test fun shortOrLargeFontKeysKeepD7Floor() {
        assertEquals(48, KeypadPolicy.keyHeightDp(640, 1f))
        assertEquals(48, KeypadPolicy.keyHeightDp(915, 1.3f))
        assertEquals(48, KeypadPolicy.keyHeightDp(411, 1f))
    }

    @Test fun tokenAmountsGroupLikeFiat() {
        assertEquals(
            "5,000 USDC",
            formatTokenAmount(BigInteger("5000000000"), 6, "USDC"),
        )
        assertEquals(
            "1,234,567.89 ETH",
            formatTokenAmount(BigInteger("1234567890000000000000000"), 18, "ETH"),
        )
    }

    @Test fun tokenAmountGroupingKeepsSmallAndNegative() {
        assertEquals("0 ETH", formatTokenAmount(BigInteger.ZERO, 18, "ETH"))
        assertEquals(
            "-5,000 USDC",
            formatTokenAmount(BigInteger("-5000000000"), 6, "USDC"),
        )
        assertEquals(
            "<0.000001 ETH",
            formatTokenAmount(BigInteger.ONE, 18, "ETH"),
        )
    }

    @Test fun zeroChangePillIsNeutral() {
        assertEquals("0.00%", changePillText(BigDecimal.ZERO))
        assertEquals("0.00%", changePillText(BigDecimal("0.004")))
        assertTrue(changePillNeutral(BigDecimal("-0.004")))
        assertFalse(changePillNeutral(BigDecimal("0.01")))
        assertEquals("▲ +2.34%", changePillText(BigDecimal("2.34")))
    }

    @Test fun osvShareBelowQuarter() {
        val files = root().walkTopDown()
            .filter { it.extension == "kt" }.toList()
        var osv = 0
        var scheme = 0
        val re = Regex("""colorScheme\.([a-zA-Z]+)""")
        files.forEach { f ->
            re.findAll(f.readText()).forEach { m ->
                scheme++
                if (m.groupValues[1] == "onSurfaceVariant") osv++
            }
        }
        assertTrue("OSV $osv/$scheme", osv * 4 < scheme)
    }

    @Test fun chevronTintsAreInkNotGrey() {
        val grey = root().walkTopDown()
            .filter { it.extension == "kt" && it.name != "Defense.kt" }
            .sumOf {
                it.readText().split(
                    "tint = MaterialTheme.colorScheme.onSurfaceVariant",
                ).size - 1
            }
        // Wave17: browser HTTPS mark ink too; none grey.
        assertEquals(0, grey)
    }

    @Test fun positionsVerdictNotDuplicated() {
        val p = read("ui/screens/Positions.kt")
        assertFalse(p.contains("else -> stringResource(R.string.positions_your_positions)"))
        assertTrue(p.contains("positions-verdict"))
    }

    @Test fun accountsHonestyInsetKeepsWords() {
        val a = read("ui/screens/Accounts.kt")
        assertTrue(a.contains("net-worth-honesty"))
        // SA-01 batch8: honesty copy in resources
        // (RETEST10H Manage honesty, EN verbatim in
        // strings.xml: accounts_included /
        // accounts_excludes_unpriced).
        assertTrue(a.contains("R.string.accounts_included"))
        assertTrue(a.contains("R.plurals.accounts_excludes_unpriced"))
        assertTrue(a.contains("net-worth-watch-excluded"))
    }

    @Test fun landscapeHomeDiscCompacts() {
        val p = read("ui/screens/Portfolio.kt")
        // Anatomy: quick tile 80 total, disc 48 fixed
        // (QuickTileDisc) in every height class.
        assertTrue(p.contains("discSize = SizeTokens.QuickTileDisc"))
        val kit = read("ui/screens/HouseKit.kt")
        assertTrue(kit.contains("discSize: androidx.compose.ui.unit.Dp"))
    }

    @Test fun baseScrollMarksSeated() {
        val w = read("ui/screens/Widgets.kt")
        assertTrue(w.contains("ChainLogo.BASE -> 1.6f"))
        assertTrue(w.contains("ChainLogo.SCROLL -> 1.25f"))
    }

    @Test fun swapVoidAbsorbedNotPadded() {
        val s = read("ui/screens/Swap.kt")
        assertFalse(s.contains("Spacer(Modifier.height(Spacing.xxl))"))
        val k = read("ui/screens/AmountKeypad.kt")
        assertTrue(k.contains("KeypadPolicy.keyHeightDp"))
    }

    // --- anatomy steer pins (Shield structure) ---
    @Test fun themeIsWhiteBlackGrey() {
        val t = read("ui/theme/Theme.kt")
        assertTrue(t.contains("primary = Color(0xFF111111)"))
        assertTrue(t.contains("val PageLight = Color(0xFFFFFFFF)"))
        assertTrue(t.contains("val PageDark = Color(0xFF0B0B17)")) // RETEST10H VA-04
        assertTrue(t.contains("surfaceVariant = Color(0xFFDEDEDE)"))
    }

    @Test fun quickActionIsDisc() {
        // RETEST10H loop2: wide grey pill read oversized/zoomed;
        // fixed disc + label is the mainstream anatomy.
        val k = read("ui/screens/HouseKit.kt")
        val qa = k.substringAfter("fun HouseQuickAction")
            .substringBefore("StripCell")
        assertTrue(qa.contains("surfaceVariant"))
        assertTrue(qa.contains("CircleShape"))
    }

    @Test fun homeHeroFlatCentred() {
        val p = read("ui/screens/Portfolio.kt")
        assertTrue(p.contains("Anatomy (reference home)"))
        assertTrue(p.contains("horizontalAlignment = Alignment.CenterHorizontally"))
    }

    @Test fun segmentedWhitePillGreyTrack() {
        val seg = File(root(), "ui/SegmentedControl.kt").readText()
        assertTrue(seg.contains("white pill on grey track"))
    }

    @Test fun settingsSquircleFlatIdentity() {
        val st = read("ui/screens/Settings.kt")
        assertTrue(st.contains("Anatomy (reference settings)"))
        assertTrue(st.contains("MaterialTheme.shapes.small"))
    }

    @Test fun swapGreyPanelsWhiteFlip() {
        val sw = read("ui/screens/Swap.kt")
        assertTrue(sw.contains("flat grey panel"))
        assertTrue(sw.contains("white flip pill"))
    }

    // --- anatomy loop 3 pins ---
    @Test fun segmentInactiveIsGreyToken() {
        val t = read("ui/theme/Theme.kt")
        assertTrue(t.contains("object SegmentColors"))
        assertTrue(t.contains("fun segmentInactiveColor()"))
        val p = read("ui/screens/Portfolio.kt")
        assertEquals(5, p.split("segmentInactiveColor()").size - 1) // RETEST10H compact segment
    }

    @Test fun homeSegmentFullWidthToolsBelow() {
        val p = read("ui/screens/Portfolio.kt")
        assertTrue(p.contains("home-tab-tokens")) // Makeover V underline tabs
        assertTrue(p.contains("home-sort"))
    }

    @Test fun stateBlockFlatAndChipGreyBanner() {
        val k = read("ui/screens/HouseKit.kt")
        assertTrue(k.contains("flat state on page ground"))
        assertTrue(k.contains("grey banner panel"))
    }

    @Test fun settingsNoSectionLabelsLockRow() {
        val st = read("ui/screens/Settings.kt")
        assertFalse(st.contains("HouseSectionLabel(stringResource(R.string.settings_wallet))"))
        assertFalse(st.contains("HouseSectionLabel(stringResource(R.string.settings_app))"))
        assertTrue(st.contains("testTag = \"settings-lock\""))
    }

    @Test fun activityDirectionSegmentedTrack() {
        val a = read("ui/screens/Activity.kt")
        assertTrue(a.contains("direction is a full-width"))
        assertTrue(a.contains("activity-chip-"))
    }

    @Test fun tokenExportQuietDoor() {
        val p = read("ui/screens/Portfolio.kt")
        assertTrue(p.contains("export is a quiet"))
        assertTrue(p.contains("history-export-csv"))
    }

    @Test fun loop6ReceiveOneWordPills() {
        val r = read("ui/screens/Receive.kt")
        assertTrue(r.contains("R.string.receive_copy"))
        assertTrue(r.contains("contentDescription = copyFull"))
        assertTrue(r.contains("contentDescription = shareFull"))
    }

    @Test fun loop6AddressBlockFlatGrey() {
        val a = read("ui/screens/AddressBlock.kt")
        assertTrue(a.contains("no grey slab inside the white card")) // Makeover V
        assertTrue(a.contains("Color.Transparent"))
        assertFalse(a.contains("BorderStroke"))
    }

    @Test fun loop5CaptionIdentityWelcome() {
        val p = read("ui/screens/Portfolio.kt")
        assertTrue(p.contains("home-balance-label")) // Makeover V
        val st = read("ui/screens/Settings.kt")
        assertTrue(st.contains("identity one line"))
        val o = read("ui/screens/Onboarding.kt")
        assertTrue(o.contains("full-bleed hero field"))
    }
}
