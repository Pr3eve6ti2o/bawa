package com.bawa.wallet.ui

import com.bawa.wallet.ui.theme.MotionTokens
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MAKEOVER IV STEP 4 pins (deepening).
 * Expected tally stated before the run:
 * 2,682 baseline + 12 = 2,694.
 */
class Makeover4Step4Test {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String = File(root(), rel).readText()

    @Test fun everyTransitionTierWithin300() {
        assertTrue(Motion.FEEDBACK_MS <= 300)
        assertTrue(Motion.CONTENT_MS <= 300)
        assertTrue(Motion.OVERLAY_MS <= 300)
        assertTrue(Motion.OVERLAY_SHEET_MS <= 300)
        assertTrue(Motion.EXIT_MS <= 300)
        assertTrue(Motion.NAV_ICON_MS <= 300)
        assertTrue(Motion.NUMBER_MS <= 300)
        assertTrue(MotionTokens.FlashMs <= 300)
        assertTrue(Motion.SEGMENT_MS <= 300)
        // Ambient loops are not transitions: brand bob +
        // skeleton pulse + QR beam recorded in fragment.
        assertEquals(0, Motion.effectiveMs(Motion.OVERLAY_MS, 0f))
    }

    @Test fun staggerTotalsWithin300() {
        assertTrue(
            ListEntrancePolicy.delayMs(99) + ListEntrancePolicy.FADE_MS <= 300,
        )
        assertTrue(WordStaggerPolicy.totalMs(14) <= 300)
        assertEquals(0, Motion.effectiveMs(WordStaggerPolicy.totalMs(14), 0f))
    }

    @Test fun wordStaggerClockScaled() {
        val b = read("ui/BrandMotion.kt")
        assertTrue(b.contains("Motion.effectiveMs(totalMs, animatorScale)"))
        assertFalse(b.contains("tween(durationMillis = totalMs"))
    }

    @Test fun accountsDragSettleHonoursReduceMotion() {
        val a = read("ui/screens/Accounts.kt")
        // Manage rebuild removed drag-reorder; reduce-motion at AppRoot.
        assertFalse(a.contains("drag"))
        assertFalse(a.contains("animateTo"))
        assertFalse(a.contains("LocalAnimatorScale"))
        assertTrue(read("ui/AppRoot.kt").contains("LocalAnimatorScale"))
    }

    @Test fun welcomeHeroCappedChoicesPinned() {
        val o = read("ui/screens/Onboarding.kt")
        assertTrue(o.contains("Modifier.fillMaxHeight(0.52f)")) // Anatomy VH-601: hero field 52%
        assertTrue(o.contains("Spacer(Modifier.weight(1f))"))
    }

    @Test fun importCopyDedupedWarningVerbatimPinned() {
        val o = read("ui/screens/Onboarding.kt")
        assertTrue(o.contains("label = stringResource(R.string.onboarding_recovery_phrase)"))
        assertFalse(o.contains("\"12 or 24 to continue\""))
        assertFalse(o.contains("12 or 24 words, separated by spaces"))
        assertTrue(
            o.contains(
                "R.string.onboarding_anyone_with_words",
            ),
        )
        assertTrue(o.contains("BatchGPolicy") && o.contains("importCtaBlocker("))
    }

    @Test fun homeRefreshFailedBannerWithRetry() {
        val p = read("ui/screens/Portfolio.kt")
        assertTrue(p.contains("testTag(\"home-refresh-failed\")"))
        assertTrue(p.contains("R.string.portfolio_couldnt_refresh_last_known"))
        assertTrue(p.contains("actionTestTag = \"home-refresh-retry\""))
        // Never claim offline unproven.
        assertFalse(p.contains("\"Offline — showing"))
    }

    @Test fun swapPlainWordsNotJargon() {
        val s = read("ui/screens/Swap.kt")
        assertTrue(s.contains("Text(stringResource(R.string.swap_slippage)"))
        assertFalse(s.contains("Text(\"Tolerance\""))
        assertTrue(s.contains("HouseSheetTitle(stringResource(R.string.swap_slippage_limit))"))
    }

    @Test fun approvalsChipPlainVerb() {
        assertEquals(
            "Approval check unfinished — tap to review",
            MoneyScreensPolicy.approvalsStatus("Check incomplete"),
        )
    }

    @Test fun hubIdentityCompact() {
        val s = read("ui/screens/Settings.kt")
        // Makeover VI BUG-008: owl seated in a TouchTarget disc.
        assertTrue(s.contains("Modifier.size(SizeTokens.TouchTarget)"))
        assertTrue(s.contains("Mascot(SizeTokens.TouchTarget * 0.82f, decorative = true)"))
        assertTrue(s.contains("settings-hub-identity"))
        assertTrue(s.contains("settings-lock"))
    }

    @Test fun quickActionPressedState() {
        val k = read("ui/screens/HouseKit.kt")
        val qa = k.substringAfter("fun HouseQuickAction")
            .substringBefore("StripRow")
        assertTrue(qa.contains("rememberPressScale(interaction, enabled)"))
        assertTrue(qa.contains("pressScale(press)"))
        assertTrue(qa.contains("interactionSource = interaction"))
    }

    @Test fun sendSwapDraftsSurviveRotationQuoteDoesNot() {
        val send = read("ui/screens/Send.kt")
        assertTrue(send.contains("rememberSaveable(stateSaver = com.bawa.wallet.ui.AmountEntrySaver)"))
        assertTrue(send.contains("AmountEntrySaver"))
        val swap = read("ui/screens/Swap.kt")
        assertTrue(swap.contains("AmountEntrySaver"))
        assertTrue(swap.contains("quote is never restored"))
        val entry = read("ui/AmountEntry.kt")
        assertTrue(entry.contains("val AmountEntrySaver"))
        assertTrue(entry.contains("it.tokenText, it.fiatText"))
    }
}
