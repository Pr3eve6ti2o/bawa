package com.bawa.wallet

import com.bawa.wallet.ui.AdaptiveLayoutPolicy
import com.bawa.wallet.ui.theme.SizeTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Continuation batch 14, Worker A: all-phones adaptive
 * layout (continuation/findings/batch14-adaptive.md).
 * B14-01 gate frame insets + width cap; B14-02 cutout union
 * in scaffold/nav insets; B14-03 bottom-nav slots capped to
 * the content column on wide windows. Frozen four untouched.
 */
class ContinuationBatch14AdaptiveTest {

    private fun mainFile(path: String): File = listOf(
        File("app/src/main/java/com/bawa/wallet/$path"),
        File("src/main/java/com/bawa/wallet/$path"),
    ).first { it.isFile }

    // ---------- policy: window size classes ----------

    @Test
    fun widthClassBreakpointsMatchMaterialGuidance() {
        val c = AdaptiveLayoutPolicy.WidthClass.COMPACT
        val m = AdaptiveLayoutPolicy.WidthClass.MEDIUM
        val e = AdaptiveLayoutPolicy.WidthClass.EXPANDED
        // Small/typical/tall phones, split-screen slivers.
        assertEquals(c, AdaptiveLayoutPolicy.widthClass(320))
        assertEquals(c, AdaptiveLayoutPolicy.widthClass(360))
        assertEquals(c, AdaptiveLayoutPolicy.widthClass(411))
        assertEquals(c, AdaptiveLayoutPolicy.widthClass(599))
        // Unfolded foldable / small tablet portrait.
        assertEquals(m, AdaptiveLayoutPolicy.widthClass(600))
        assertEquals(m, AdaptiveLayoutPolicy.widthClass(800))
        assertEquals(m, AdaptiveLayoutPolicy.widthClass(839))
        // Tablet landscape / desktop window.
        assertEquals(e, AdaptiveLayoutPolicy.widthClass(840))
        assertEquals(e, AdaptiveLayoutPolicy.widthClass(1280))
        assertEquals(c, AdaptiveLayoutPolicy.widthClass(-1))
    }

    @Test
    fun contentAndNavCapAtColumnOnWideWindows() {
        // Phones: full window, no cap.
        assertEquals(360, AdaptiveLayoutPolicy.contentWidthDp(360))
        assertEquals(411, AdaptiveLayoutPolicy.navBarWidthDp(411))
        assertFalse(AdaptiveLayoutPolicy.capsContent(411))
        // Foldable/tablet: capped to the 640dp column.
        assertEquals(640, AdaptiveLayoutPolicy.contentWidthDp(800))
        assertEquals(640, AdaptiveLayoutPolicy.navBarWidthDp(1280))
        assertTrue(AdaptiveLayoutPolicy.capsContent(800))
        assertFalse(AdaptiveLayoutPolicy.capsContent(640))
        assertEquals(0, AdaptiveLayoutPolicy.contentWidthDp(-5))
    }

    @Test
    fun policyCapMirrorsContentMaxWidthToken() {
        assertEquals(
            AdaptiveLayoutPolicy.CONTENT_MAX_WIDTH_DP.toFloat(),
            SizeTokens.ContentMaxWidth.value,
        )
    }

    // ---------- B14-01: gate frame ----------

    @Test
    fun gateScreensRenderInsideGateFrame() {
        val root = mainFile("ui/AppRoot.kt").readText()
        assertTrue(root.contains("private fun GateFrame"))
        // All three gate branches framed; scaffold not framed.
        assertEquals(3, root.split("GateFrame {").size - 1)
        val frame = root.substringAfter("private fun GateFrame")
            .substringBefore("private fun MainScaffold")
        assertTrue(frame.contains("SizeTokens.ContentMaxWidth"))
        assertTrue(frame.contains("WindowInsets.navigationBars"))
        assertTrue(frame.contains("WindowInsets.displayCutout"))
        assertTrue(frame.contains("WindowInsetsSides.Bottom"))
        assertTrue(frame.contains("windowInsetsPadding"))
    }

    @Test
    fun onboardingProgressHeaderClearsStatusBar() {
        val onboarding = mainFile("ui/screens/Onboarding.kt").readText()
        val header = onboarding
            .substringAfter("fun OnboardingProgressHeader")
        assertTrue(header.contains("Modifier.statusBarsPadding()"))
    }

    // ---------- B14-02: cutout union ----------

    @Test
    fun scaffoldAndNavInsetsIncludeDisplayCutout() {
        val root = mainFile("ui/AppRoot.kt").readText()
        assertTrue(
            root.contains(
                "contentWindowInsets = WindowInsets.systemBars",
            ),
        )
        // Anatomy nav 68: plain Row, insets via
        // windowInsetsPadding below the 68dp row.
        assertTrue(
            root.contains("windowInsetsPadding(") &&
                root.contains("WindowInsets.navigationBars"),
        )
        // Scaffold + nav + gate frame all union the cutout.
        assertTrue(
            root.split("WindowInsets.displayCutout").size - 1 >= 3,
        )
    }

    // ---------- B14-04/05: font-2.0 / short-hero clipping ----------

    @Test
    fun avatarInitialDampedInsideFixedDisc() {
        val portfolio = mainFile("ui/screens/Portfolio.kt").readText()
        val initial = portfolio
            .substringAfter("take(1).uppercase()")
            .substringBefore("Spacer(Modifier.width(Spacing.sm))")
        assertTrue(initial.contains("LabelScalePolicy.cappedSp"))
        assertTrue(initial.contains("maxLines = 1"))
    }

    @Test
    fun doorwayHeroRoomSubtractsItsOwnPadding() {
        val onboarding = mainFile("ui/screens/Onboarding.kt").readText()
        val hero = onboarding.substringAfter("fun DoorwayHero")
            .substringBefore("private fun WelcomeChoices")
        assertTrue(hero.contains("Spacing.sm - Spacing.xxl"))
    }

    // ---------- B14-03: nav slots capped ----------

    @Test
    fun bottomNavSlotsCapToContentColumn() {
        val root = mainFile("ui/AppRoot.kt").readText()
        // Anatomy package (VH-128): 68dp Row bar (M3
        // NavigationBar fixes 80dp), slots still capped.
        val nav = root.substringAfter("Anatomy package (VH-128)")
            .substringBefore("NavPolicy.items()")
        assertTrue(root.contains("SizeTokens.ContentMaxWidth"))
        assertTrue(nav.contains("widthIn("))
        assertTrue(nav.contains("SizeTokens.ContentMaxWidth"))
        assertTrue(nav.contains("fillMaxWidth()"))
    }
}
