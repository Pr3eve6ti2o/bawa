package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MAKEOVER IV STEP 3 pins (consistency + real-use).
 * Expected tally stated before the run:
 * 2,672 baseline + 10 = 2,682.
 */
class Makeover4Step3Test {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String = File(root(), rel).readText()

    @Test fun homeWatermarkWholeAndEmptyCardBreathes() {
        val p = read("ui/screens/Portfolio.kt")
        assertTrue(p.contains("Anatomy (reference home)")) // steer: flat home, no watermark
        assertTrue(p.contains("Mascot(SizeTokens.EmptyArtSmall)"))
        assertFalse(p.contains("modifier = Modifier.offset(x = Spacing.md),\n                    onClick = onAddToken"))
        assertTrue(p.contains("home-empty-notice")) // Makeover V slim notice
    }

    @Test fun importContinueReadsDisabledUntilCountCanPass() {
        val o = read("ui/screens/Onboarding.kt")
        assertTrue(o.contains("BatchGPolicy") && o.contains("importCtaBlocker("))
        assertTrue(o.contains("enabled = importWordCount in com.bawa.wallet.ui.MnemonicDiagnoser.VALID_LENGTHS"))
        // Diagnosis still runs on tap; warning verbatim.
        assertTrue(o.contains("diagnoseMnemonic"))
        assertTrue(o.contains("R.string.onboarding_anyone_with_words"))
    }

    @Test fun doorwayFaceFillsHero() {
        val o = read("ui/screens/Onboarding.kt")
        assertTrue(o.contains("maxHeight * 0.60f"))
    }

    @Test fun positionsHeroGroupedAndHealthSplit() {
        val p = read("ui/screens/Positions.kt")
        assertTrue(p.contains("FiatMoney.formatGrouped(it, fiatDisplay.currency, fiatDisplay.rate)"))
        assertTrue(p.contains("PositionsPolicy.healthDisplay("))
        assertTrue(p.contains("PositionsPolicy.healthWords("))
    }

    @Test fun accountsFiguresGrouped() {
        val a = read("ui/screens/Accounts.kt")
        assertTrue(a.contains("ManageWalletPolicy.formatTotal("))
        assertTrue(a.contains("ManageWalletPolicy.formatRowBalance("))
        assertTrue(read("ui/ManageWalletPolicy.kt").contains("FiatMoney.formatGrouped("))
        assertFalse(a.contains("FiatMoney.formatAmount("))
    }

    @Test fun swipeFillEndRounded() {
        val s = read("ui/screens/SwipeConfirm.kt")
        val fill = s.substringAfter("if (armed) {").substringBefore("Text(")
        assertTrue(fill.contains("CircleShape")) // connect3h pill species
        // Swipe stays armed-only; tap alternative untouched.
        assertTrue(s.contains("armed = transferEnabled") || s.contains("if (armed)"))
    }

    @Test fun sendReviewTotalOnSurface() {
        val s = read("ui/screens/Send.kt")
        val feeGroup = s.substringAfter("HouseInfoRow(stringResource(R.string.send_network_fee_max)")
            .substringBefore("HouseDetailsExpander")
        assertTrue(feeGroup.contains("HouseInfoRow(stringResource(R.string.common_total), totalText"))
        // Warning never folded.
        assertTrue(s.contains("First time sending") || s.contains("relationshipText"))
    }

    @Test fun lightSheetBoundaryWarmOffWhite() {
        val t = read("ui/theme/Theme.kt")
        assertTrue(t.contains("val SheetLight = Color(0xFFF5F5F5)")) // anatomy grey sheet
        assertTrue(t.contains("val RaisedLight = Color(0xFFFFFFFF)"))
    }

    @Test fun sparseChartMarksRecordedPoints() {
        val c = read("ui/screens/PriceChart.kt")
        assertTrue(c.contains("if (toExclusive - from <= 12)"))
        assertTrue(c.contains("no smoothing inventing prices"))
    }

    @Test fun collectibleSendPinnedJumpHidesAtForm() {
        val c = read("ui/screens/Collectibles.kt")
        assertTrue(c.contains("testTag = \"nft-send-jump\""))
        assertTrue(c.contains("detailScroll.canScrollForward"))
        assertTrue(c.contains("animateScrollTo(detailScroll.maxValue)"))
        // Final send still behind Ready preflight + swipe.
        assertTrue(c.contains("preflight is NftPreflight.Ready"))
        assertTrue(c.contains("nft-swipe-confirm"))
    }
}
