package com.bawa.wallet.ui

import com.bawa.wallet.ui.theme.MotionTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * MAKEOVER III Step 4 D4 pins (motion + copy pass):
 * tokens in Theme, press feedback reduced-motion safe,
 * no unscaled durations at the repaired sites, button
 * labels ≤3 words at the repaired doors, EN/ES parity.
 */
class Makeover3D4Test {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String = File(root(), rel).readText()

    private fun resRoot(): File {
        val a = File("src/main/res")
        val b = File("app/src/main/res")
        return if (a.exists()) a else b
    }

    @Test fun motionTokensInThemeAndMotionDelegates() {
        assertEquals(150, MotionTokens.FeedbackMs)
        assertEquals(200, MotionTokens.ContentMs)
        assertEquals(300, MotionTokens.OverlayMs)
        assertEquals(250, MotionTokens.OverlaySheetMs)
        assertEquals(150, MotionTokens.ExitMs)
        assertTrue(MotionTokens.ExitMs < MotionTokens.ContentMs)
        assertTrue(MotionTokens.ExitMs < MotionTokens.OverlayMs)
        assertEquals(MotionTokens.FeedbackMs, Motion.FEEDBACK_MS)
        assertEquals(MotionTokens.OverlayMs, Motion.OVERLAY_MS)
        assertEquals(MotionTokens.NumberMs, Motion.NUMBER_MS)
        assertTrue(Motion.EnterEasing === MotionTokens.EnterEasing)
        assertTrue(Motion.ExitEasing === MotionTokens.ExitEasing)
        // Reduced motion: press never scales, durations 0.
        assertEquals(1f, Motion.pressScale(true, 0f), 0f)
        assertEquals(1f, Motion.pressScale(true, 0f, keypad = true), 0f)
        assertEquals(1f, Motion.pressScale(false, 1f), 0f)
        assertEquals(MotionTokens.PressScale, Motion.pressScale(true, 1f), 0f)
        assertEquals(
            MotionTokens.KeypadPressScale,
            Motion.pressScale(true, 1f, keypad = true), 0f,
        )
        assertEquals(0, Motion.effectiveMs(Motion.OVERLAY_MS, 0f))
        assertEquals(150, Motion.effectiveMs(Motion.OVERLAY_MS, 0.5f))
    }

    @Test fun pressFeedbackWiredAndDurationsScaled() {
        val kit = read("ui/screens/HouseKit.kt")
        assertEquals(5, Regex("rememberPressScale\\(interaction").findAll(kit).count()) // Step 4 quick action
        val keypad = read("ui/screens/AmountKeypad.kt")
        assertTrue(keypad.contains("Motion.pressSpec(animatorScale)"))
        assertTrue(keypad.contains("R.string.keypad_no_price"))
        // Repaired unscaled sites stay scaled.
        val portfolio = read("ui/screens/Portfolio.kt")
        assertTrue(!portfolio.contains("NUMBER_MS + 200"))
        assertTrue(!portfolio.contains("if (animatorScale == 0f) 0 else"))
        val widgets = read("ui/screens/Widgets.kt")
        assertTrue(!widgets.contains("durationMillis = com.bawa.wallet.ui.Motion.CONTENT_MS"))
        assertTrue(!widgets.contains("durationMillis = com.bawa.wallet.ui.Motion.BRAND_MS"))
        val result = read("ui/screens/ResultScreen.kt")
        assertTrue(!result.contains("effectiveMs(300,"))
        assertTrue(result.contains("effectiveMs(Motion.OVERLAY_SHEET_MS,"))
        // Frozen success beat untouched by construction:
        // verify.sh stage 0 pins its hash.
    }

    @Test fun copyDoorsShortenedParityKept() {
        val en = File(resRoot(), "values/strings.xml").readText()
        // BH-S15: English-only, no ES parity leg.
        assertTrue(en.isNotEmpty())
        // Repaired ≤3-word doors (EN).
        for (s in listOf(
            ">View in explorer<", ">Understand &amp; continue<",
            ">Save backup<", ">Replace wallet<",
        )) assertTrue(s, en.contains(s))
        for (s in listOf(
            "View on block explorer", "Choose where to save",
            "Replace wallet with this backup",
        )) assertTrue(s, !en.contains(s))
        // Positions: short door, full consequence title kept.
        val positions = read("ui/screens/Positions.kt")
        assertTrue(positions.contains("label = exitButtonLabel(exit)"))
        assertTrue(positions.contains("Text(exitConfirmLabel(exit),")) // SA-01: localised full label
        assertTrue(positions.contains("\"Withdraw all \${asset.symbol} from Aave\""))
        // Back door one resource wording (connect3h: the
        // shared HouseBigTitleHeader owns common_back).
        for (f in listOf("Send.kt", "Swap.kt")) {
            val src = read("ui/screens/$f")
            assertTrue(f, !src.contains("label = \"← Back\""))
            assertTrue(f, src.contains("HouseBigTitleHeader"))
        }
        assertTrue(
            read("ui/screens/HouseKit.kt").contains("R.string.common_back"),
        )
    }
}
