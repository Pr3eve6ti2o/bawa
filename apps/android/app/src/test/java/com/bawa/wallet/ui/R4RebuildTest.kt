package com.bawa.wallet.ui

import com.bawa.wallet.ui.icons.AppIcons
import androidx.compose.ui.graphics.Color
import com.bawa.wallet.ui.theme.DepthColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.pow

/**
 * R4 rebuild batch (Settings/Security+Widget/Accounts/
 * Contacts/Alerts/Networks/Licences/DApps/Unlock/onboarding
 * + gaps #7 icons, #8 motion/sound, #10 onboarding,
 * #11 dark): feedback defaults, motion tiers, import
 * progress + ready checklist, icon discipline, dark
 * inversion contrast, Widget hub-row rule.
 */
class R4RebuildTest {

    // ---- Gap #8: sound + reduce motion ----

    @Test
    fun successSoundDefaultOnPreservesShippedBehaviour() {
        assertTrue(FeedbackPolicy.SOUND_DEFAULT)
        assertTrue(FeedbackPolicy.shouldPlaySuccessSound(true))
        assertFalse(FeedbackPolicy.shouldPlaySuccessSound(false))
    }

    @Test
    fun reduceMotionForcesZeroScale() {
        assertEquals(0f, FeedbackPolicy.effectiveAnimatorScale(1f, true))
        assertEquals(0f, FeedbackPolicy.effectiveAnimatorScale(2f, true))
    }

    @Test
    fun reduceMotionOffPassesSystemScaleThrough() {
        assertEquals(1f, FeedbackPolicy.effectiveAnimatorScale(1f, false))
        assertEquals(0.5f, FeedbackPolicy.effectiveAnimatorScale(0.5f, false))
        // System animations-off can never be overridden back on.
        assertEquals(0f, FeedbackPolicy.effectiveAnimatorScale(0f, false))
    }

    @Test
    fun motionTiersNavBandAndBrand() {
        assertEquals(300, Motion.NAV_ICON_MS) // Step 4 ≤300 law
        assertEquals(2000, Motion.BRAND_MS)
        assertTrue(Motion.EXIT_MS < Motion.CONTENT_MS)
        assertTrue(Motion.EXIT_MS < Motion.OVERLAY_MS)
        assertEquals(0, Motion.effectiveMs(Motion.BRAND_MS, 0f))
    }

    // ---- Gap #10: onboarding progress + checklist ----

    @Test
    fun importProgressCountsTwoSteps() {
        assertEquals(1 to 2, OnboardingFlow.progressFor(OnboardStage.IMPORT, false))
        assertEquals(2 to 2, OnboardingFlow.progressFor(OnboardStage.PASSWORD, false))
        assertNull(OnboardingFlow.progressFor(OnboardStage.WATCH, false))
        assertNull(OnboardingFlow.progressFor(OnboardStage.READY, false))
    }

    @Test
    fun checklistCreatedVerified() {
        val items = OnboardingFlow.checklist(imported = false, backupVerified = true)
        assertEquals(
            listOf("Wallet set up", "Recovery phrase backed up", "Add funds"),
            items.map { it.label },
        )
        assertEquals(listOf(true, true, false), items.map { it.done })
    }

    @Test
    fun checklistCreatedPostponedBackupNotDone() {
        val items = OnboardingFlow.checklist(imported = false, backupVerified = false)
        assertEquals("Back up recovery phrase", items[1].label)
        assertFalse(items[1].done)
        assertFalse(items[2].done)
    }

    @Test
    fun checklistImported() {
        val items = OnboardingFlow.checklist(imported = true, backupVerified = false)
        assertEquals("Wallet set up", items[0].label)
        assertEquals("Recovery phrase imported", items[1].label)
        assertTrue(items[1].done)
    }

    // ---- Gap #7: icon discipline ----

    @Test
    fun iconPairsCompleteOnOneCanvas() {
        assertEquals(40, AppIcons.PAIRS.size)
        AppIcons.PAIRS.values.forEach { (outline, solid) ->
            assertEquals(24f, outline.viewportWidth)
            assertEquals(24f, outline.viewportHeight)
            assertEquals(24f, solid.viewportWidth)
            assertEquals(24f, solid.viewportHeight)
        }
    }

    @Test
    fun noMaterialIconsOutsideFrozenDefense() {
        val root = listOf(
            File("app/src/main/java/com/bawa/wallet"),
            File("src/main/java/com/bawa/wallet"),
            File("../app/src/main/java/com/bawa/wallet"),
        ).firstOrNull { it.exists() } ?: error("source root not found")
        val offenders = root.walkTopDown()
            .filter { it.extension == "kt" && it.name != "Defense.kt" }
            .filter { it.readText().contains("androidx.compose.material.icons") }
            .map { it.name }
            .toList()
        assertEquals(emptyList<String>(), offenders)
    }

    @Test
    fun solidIconsOnlyOnTabs() {
        val root = listOf(
            File("app/src/main/java/com/bawa/wallet"),
            File("src/main/java/com/bawa/wallet"),
            File("../app/src/main/java/com/bawa/wallet"),
        ).firstOrNull { it.exists() } ?: error("source root not found")
        val offenders = root.walkTopDown()
            .filter { it.extension == "kt" && it.name != "AppIcons.kt" && it.name != "AppRoot.kt" }
            // Sole exception, file+symbol: Accounts SelectedCheck disc.
            .filter { f -> Regex("""AppIcons\.\w+Solid""").findAll(f.readText()).any { !(f.name == "Accounts.kt" && it.value == "AppIcons.CheckSolid") } }
            .map { it.name }
            .toList()
        assertEquals(emptyList<String>(), offenders)
    }

    // ---- Gap #11: dark as token inversion ----

    private fun luminance(color: Color): Double {
        fun channel(c: Float): Double {
            val v = c.toDouble()
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) +
            0.7152 * channel(color.green) +
            0.0722 * channel(color.blue)
    }

    private fun contrast(a: Color, b: Color): Double {
        val (hi, lo) = listOf(luminance(a), luminance(b)).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }

    @Test
    fun darkGroundIsNearBlackAndInvertsLight() {
        assertTrue(luminance(DepthColors.PageDark) < 0.01)
        assertTrue(luminance(DepthColors.PageLight) > 0.8)
        assertTrue(
            luminance(DepthColors.RaisedDark) >
                luminance(DepthColors.PageDark),
        )
        assertTrue(
            luminance(DepthColors.SheetDark) >
                luminance(DepthColors.RaisedDark),
        )
    }

    @Test
    fun darkBodyTextContrastClearsFloor() {
        // onSurfaceVariant dark #B9BCD6 on page/raised dark.
        assertTrue(contrast(Color(0xFFB9BCD6), DepthColors.PageDark) >= 4.5)
        assertTrue(contrast(Color(0xFFB9BCD6), DepthColors.RaisedDark) >= 4.5)
        // Light mirror: onSurfaceVariant #3F4260 on page light.
        assertTrue(contrast(Color(0xFF3F4260), DepthColors.PageLight) >= 4.5)
    }

    // ---- Widget rule (enable -> section, disable -> gone) ----

}
