package com.bawa.wallet

import com.bawa.wallet.ui.LabelScalePolicy
import com.bawa.wallet.ui.SegmentedPillPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Continuation fix batch 6, Worker C (17 Dec 2026):
 * VA-15 segment convergence safe slice (sliding pill is
 * the compact 36dp pill centred in its 48dp item;
 * Settings impact-ceiling pills join the SegmentColors
 * anatomy), VA-27 Poppins = DoorwayHero only (step
 * titles Inter headlineSmall), VA-19 unified remainder
 * without product-call actions (wrapping title, merged
 * member-row semantics, tabular amount; chart and direct
 * Send/Receive/Swap stay deferred), VA-12 width-measuring
 * quick-action label fit (never above the proven 1.12
 * cap, floored at 0.82×). Policy math exercised directly;
 * anatomy source-pinned per batch pattern. No network.
 */
class ContinuationBatch6VisualTest {

    private fun mainFile(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }

    private fun screen(name: String): String = mainFile("ui/screens/$name")

    // ---- VA-15: sliding pill converges on 36-in-48 ----

    @Test
    fun visualRectCentres36PillIn48Item() {
        // Item bounds include the 4dp track padding offset.
        val item = SegmentedPillPolicy.PillRect(4f, 4f, 120f, 48f)
        assertEquals(
            SegmentedPillPolicy.PillRect(4f, 10f, 120f, 36f),
            SegmentedPillPolicy.visualRect(item, 6f),
        )
        // Large-font item: fixed inset, pill grows with it
        // instead of stranding tall text on a 36dp ground.
        val tall = SegmentedPillPolicy.PillRect(0f, 0f, 120f, 72f)
        assertEquals(
            SegmentedPillPolicy.PillRect(0f, 6f, 120f, 60f),
            SegmentedPillPolicy.visualRect(tall, 6f),
        )
        // Degenerate insets clamp, never invert the pill.
        assertEquals(
            SegmentedPillPolicy.PillRect(4f, 28f, 120f, 0f),
            SegmentedPillPolicy.visualRect(item, 100f),
        )
        assertEquals(item, SegmentedPillPolicy.visualRect(item, -6f))
    }

    @Test
    fun slidingControlDrawsVisualRectFromTokens() {
        val seg = mainFile("ui/SegmentedControl.kt")
        assertTrue(seg.contains("SegmentedPillPolicy.visualRect("))
        assertTrue(seg.contains("SizeTokens.SegmentPillHeight"))
        assertTrue(seg.contains("SizeTokens.TouchTarget"))
        assertTrue(seg.contains("SegmentColors.ActivePill"))
        // Token pair only — no re-typed white pill.
        assertFalse(seg.contains("Color.White"))
        // Touch floor on the item is unchanged.
        assertTrue(seg.contains("heightIn(min = SizeTokens.TouchTarget)"))
    }

    @Test
    fun impactCeilingJoinsSegmentAnatomy() {
        val settings = screen("Settings.kt")
        val impact = settings.substringAfter("fun ImpactCeilingRow")
            .substringBefore("fun AppIconPicker")
        assertTrue(impact.contains("SegmentColors.ActivePill"))
        assertTrue(impact.contains("SegmentColors.OnActivePill"))
        assertTrue(impact.contains("segmentInactiveColor()"))
        // Wave19: pill grows at large font (heightIn min).
        assertTrue(impact.contains("heightIn(min = SizeTokens.SegmentPillHeight)"))
        assertTrue(impact.contains("heightIn(min = SizeTokens.TouchTarget)"))
        // The fourth species is gone: no primary pill, no
        // secondaryContainer inactive fill.
        assertFalse(impact.contains("colorScheme.primary"))
        assertFalse(impact.contains("colorScheme.secondaryContainer"))
        assertFalse(impact.contains("colorScheme.onPrimary"))
        // Selection contract untouched: tag, tab role,
        // selected semantics, guarded onSelect.
        assertTrue(impact.contains("testTag(\"impact-ceiling-\$pct\")"))
        assertTrue(impact.contains("Role.Tab"))
        assertTrue(impact.contains("this.selected = isSelected"))
        assertTrue(impact.contains("if (!isSelected) onSelect(pct)"))
    }

    // ---- VA-27: Poppins is the DoorwayHero face only ----

    @Test
    fun poppinsConfinedToDoorwayHero() {
        val onboarding = screen("Onboarding.kt")
        // Every asDisplay use sits in the hero (before the
        // first step content); no step title uses it.
        val afterHero = onboarding.substringAfter("fun WelcomeChoices")
        assertFalse(afterHero.contains("asDisplay()"))
        assertTrue(
            onboarding.substringBefore("fun WelcomeChoices")
                .contains("asDisplay()"),
        )
        // The password step title now matches the other
        // step titles: Inter headlineSmall.
        val password = onboarding
            .substringAfter("private fun PasswordSetup")
            .substringBefore("fun BackupIntroContent")
        assertTrue(password.contains("R.string.onboarding_set_a_password"))
        assertTrue(password.contains("typography.headlineSmall"))
        assertFalse(password.contains("asDisplay"))
        // The rule is written where maintainers look.
        assertTrue(
            mainFile("ui/theme/Theme.kt")
                .contains("DoorwayHero headlines ONLY"),
        )
    }

    // ---- VA-19: unified remainder, no product-call actions ----

    @Test
    fun unifiedRemainderWithoutProductCallActions() {
        val portfolio = screen("Portfolio.kt")
        val unified = portfolio.substringAfter("fun UnifiedTokenScreen(")
            .substringBefore("fun AssetRowContent(")
        // Name wraps instead of ellipsising.
        assertTrue(unified.contains("maxLines = 2")) // mega header: name wraps two lines, never ellipsised
        // One TalkBack stop per member row.
        assertTrue(
            unified.contains(".semantics(mergeDescendants = true) {}"),
        )
        // Combined amount is tabular figures, tagged.
        assertTrue(unified.contains("typography.bodyLarge.asFigures()"))
        assertTrue(unified.contains("unified-detail-amount"))
        // Mega: chart + Send/Swap/Receive on the highest
        // held member landed (Bawa unified direction);
        // member rows still act on the tapped chain.
        assertTrue(unified.contains("HouseQuickAction("))
        assertTrue(unified.contains("UnifiedChartSection("))
        assertTrue(unified.contains("clickable(role = Role.Button)"))
    }

    // ---- VA-12: width-measuring label fit ----

    @Test
    fun fittedSpShowsWholeWordWhereCapEllipsised() {
        // 90dp word (at effective 15sp) in an 82dp slot:
        // the capped size ellipsises; the fitted size is
        // exactly the size whose width is the slot.
        val atOne = LabelScalePolicy.fittedSp(15f, 1.0f, 82f, 90f)
        assertEquals(15f * 82f / 90f, atOne, 0.001f)
        assertEquals(82f, 90f * atOne / 15f, 0.01f)
        // At fontScale 2.0 the same effective size is
        // requested at half the sp — smaller than the
        // width-blind cap, and the word still fits whole.
        val atTwo = LabelScalePolicy.fittedSp(15f, 2.0f, 82f, 90f)
        assertEquals(atOne / 2f, atTwo, 0.001f)
        assertTrue(atTwo < LabelScalePolicy.cappedSp(15f, 2.0f))
        assertEquals(82f, 90f * (atTwo * 2.0f) / 15f, 0.01f)
    }

    @Test
    fun fittedSpNeverExceedsProvenCap() {
        // A short word in a wide slot keeps today's size
        // exactly — the fit only ever shrinks.
        assertEquals(
            LabelScalePolicy.cappedSp(15f, 2.0f),
            LabelScalePolicy.fittedSp(15f, 2.0f, 200f, 40f),
            0.001f,
        )
        assertEquals(15f, LabelScalePolicy.fittedSp(15f, 1.0f, 82f, 60f), 0.001f)
        assertEquals(15f, LabelScalePolicy.fittedSp(15f, 0.85f, 82f, 60f), 0.001f)
        for (fontScale in listOf(0.7f, 0.85f, 1.0f, 1.3f, 2.0f)) {
            for (slot in listOf(48f, 61f, 72f, 82f, 120f, 320f)) {
                for (text in listOf(30f, 62f, 90f, 140f)) {
                    val fitted = LabelScalePolicy.fittedSp(
                        15f, fontScale, slot, text,
                    )
                    assertTrue(
                        "fitted $fitted above cap at fs=$fontScale " +
                            "slot=$slot text=$text",
                        fitted <= LabelScalePolicy.cappedSp(15f, fontScale) +
                            0.001f,
                    )
                    assertTrue(fitted > 0f)
                }
            }
        }
    }

    @Test
    fun fittedSpFloorsAndDegenerateInputsFallBack() {
        // Hopelessly long word: floor at 0.82× effective,
        // ellipsis remains the last resort past the floor.
        assertEquals(
            15f * 0.82f,
            LabelScalePolicy.fittedSp(15f, 1.0f, 60f, 300f),
            0.001f,
        )
        // Degenerate measurements fall back to the cap.
        assertEquals(
            LabelScalePolicy.cappedSp(15f, 2.0f),
            LabelScalePolicy.fittedSp(15f, 2.0f, 0f, 90f),
            0.001f,
        )
        assertEquals(
            LabelScalePolicy.cappedSp(15f, 2.0f),
            LabelScalePolicy.fittedSp(15f, 2.0f, 82f, 0f),
            0.001f,
        )
        assertEquals(
            15f,
            LabelScalePolicy.fittedSp(15f, 0f, 82f, 90f),
            0.001f,
        )
    }

    @Test
    fun houseQuickActionMeasuresLabelAgainstSlot() {
        val kit = screen("HouseKit.kt")
        val action = kit.substringAfter("fun HouseQuickAction(")
            .substringBefore("fun HouseCompactSegment")
        assertTrue(action.contains("BoxWithConstraints"))
        assertTrue(action.contains("rememberTextMeasurer()"))
        assertTrue(action.contains("LabelScalePolicy.fittedSp("))
        assertTrue(action.contains("slotWidthDp = maxWidth.value"))
        // The width-blind call is gone from this component.
        assertFalse(action.contains("LabelScalePolicy.cappedSp"))
        // Tag + touch floor stay on the clickable column.
        assertTrue(action.contains("Modifier.testTag(testTag)"))
        assertTrue(action.contains(".widthIn(min = SizeTokens.TouchTarget)"))
    }
}
