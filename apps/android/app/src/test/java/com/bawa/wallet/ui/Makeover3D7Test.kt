package com.bawa.wallet.ui

import com.bawa.wallet.ui.theme.SizeTokens
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MAKEOVER III Step 4 D7: dark + large-font + small-screen
 * pins. Each asserts the mechanism that carries a D7 fix,
 * so a refactor that drops it fails here instead of
 * silently re-clipping a money/settings surface.
 */
class Makeover3D7Test {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String = File(root(), rel).readText()

    @Test fun keypadKeysAtTouchFloorNotAbove() {
        // D7: 52dp keys clipped Swap tolerance (font 1.3)
        // and Send fee (320dp) behind the pinned CTA. Keys
        // sit exactly on the 48dp floor — never below it.
        assertEquals(SizeTokens.TouchTarget, SizeTokens.KeypadKeyHeight)
    }

    @Test fun selectorValueWrapsInsteadOfTruncating() {
        val kit = read("ui/screens/HouseKit.kt")
        val selector = kit.substringAfter("fun HouseSelectorRow")
            .substringBefore("fun HousePickerField")
        // Receive's network-safety value must wrap at large
        // font, not ellipsise ("Send on Ethereu…").
        // Wave20: selector label uncapped too.
        assertTrue(selector.contains("selector identity uncapped"))
        assertTrue(selector.contains("maxLines = Int.MAX_VALUE"))
    }

    @Test fun edgeAlignedButtonNeverFillsRow() {
        val kit = read("ui/screens/HouseKit.kt")
        val button = kit.substringAfter("fun HouseTextButton")
            .substringBefore("fun HouseIconButton")
        // fillMaxWidth on the label claimed the whole home
        // header row and pushed Add token offscreen (D7).
        assertTrue(!button.contains("Modifier.fillMaxWidth()"))
        assertTrue(button.contains("edgeAlignEnd"))
    }

    @Test fun hubBrandFooterInsideScrollTail() {
        // VA-16 (batch 5) supersedes D7: no footer, no
        // weight void, no min-height wrapper — nothing in
        // the scroll tail can slice the App group; Lock
        // stays pinned after the last hub row.
        val settings = read("ui/screens/Settings.kt")
        val hub = settings.substringAfter("settings-hub-advanced")
        assertTrue(!hub.contains("settings-hub-brand-footer"))
        assertTrue(hub.indexOf("settings-lock") > 0)
        assertTrue(!settings.contains("heightIn(min = hubViewport)"))
    }
}
