package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave8 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * finer-details fixes in sections no sibling wave owns —
 * About row alignment, More quick-action fit, watch-only
 * tint/heading, skeleton bar geometry, field reserved
 * slot, QR image fill, segmented selected-on-screen,
 * Scan panel padding/frame guard.
 * Homepage anatomy and frozen four untouched.
 * Visual proof: Wave8CaptureTest PNGs wave8-*.
 */
class Wave8VisualTest {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String =
        File(root(), rel).readText()

    @Test
    fun aboutIconAlignsTitleLine() {
        val s = read("ui/screens/About.kt")
        assertTrue(s.contains("icon aligns with the title line"))
        assertTrue(s.contains("verticalAlignment = Alignment.Top"))
        assertTrue(s.contains("Modifier.weight(1f)"))
    }

    @Test
    fun moreQuickActionMeasurerSafety() {
        val s = read("ui/screens/More.kt")
        assertTrue(s.contains("0.88 measurer safety"))
        assertTrue(s.contains("cell.roundToPx() * 0.88f"))
        assertTrue(s.contains("val threeFit"))
        assertFalse(s.contains("FlowRow("))
    }

    @Test
    fun morePasswordErrorAnnounces() {
        val s = read("ui/screens/More.kt")
        assertTrue(s.contains("more-password-error"))
        assertTrue(s.contains("LiveRegionMode.Assertive"))
    }

    @Test
    fun watchTintIsCardFillAndHeading() {
        val s = read("ui/screens/WatchOnly.kt")
        assertTrue(s.contains("the tint was a background"))
        assertFalse(s.contains("HouseGroupCard("))
        assertTrue(s.contains("semantics { heading() }"))
        assertTrue(s.contains("\"watch-only-notice\""))
    }

    @Test
    fun skeletonBarsFractionalAndDividersBetween() {
        val s = read("ui/screens/Skeleton.kt")
        assertTrue(s.contains("bars are fractions of the title"))
        assertTrue(s.contains("if (i < count - 1) HorizontalDivider("))
        assertFalse(s.contains("width = 220.dp"))
        assertFalse(s.contains("width = 200.dp"))
    }

    @Test
    fun fieldReservedSlotFontScaled() {
        val s = read("ui/FieldComposition.kt")
        assertTrue(s.contains("reserved slot is one supporting line"))
        assertTrue(s.contains("bodyMedium.lineHeight.toDp()")) // Wave22: supporting slot bodyMedium
        assertFalse(s.contains("height(16.dp)"))
        assertTrue(s.contains("disabledLabelColor"))
    }

    @Test
    fun houseQrImageFillsBox() {
        val s = read("ui/HouseQr.kt")
        assertTrue(s.contains("the image fills the caller's sized box"))
        assertTrue(s.contains("modifier = Modifier.fillMaxSize()"))
    }

    @Test
    fun segmentedSelectedStartsOnScreen() {
        val s = read("ui/SegmentedControl.kt")
        assertTrue(s.contains("selected segment"))
        assertTrue(s.contains("scrollState.animateScrollTo"))
        assertTrue(s.contains("if (!scrollable || target == null"))
    }

    @Test
    fun scanPanelOnePaddingFrameGuard() {
        val s = read("ui/screens/Scan.kt")
        assertTrue(s.contains("one padding, not card padding"))
        assertTrue(s.contains("never a negative frame"))
        assertTrue(s.contains(".coerceAtLeast(0f)"))
    }
}
