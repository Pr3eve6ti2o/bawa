package com.bawa.wallet.ui.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * ADJ / QA-022: the heading role, pinned. Inter's `tnum`
 * feature substitutes U+002D with the tabular hyphen glyph
 * (advance 0.648 em vs the plain hyphen's 0.462 em in Inter
 * Medium — HarfBuzz-shaped and hmtx-verified in the ADJ
 * batch), which is why compound headings on the tnum-carrying
 * title scale read as if spaced ("Price - impact ceiling").
 * [asHeading] drops exactly that feature and nothing else:
 * the copy is never rewritten, and the title scale keeps
 * tnum for its stat values.
 */
class HeadingStyleTest {

    // The bundled Inter family is private to Theme.kt; the
    // default family serves here — the role change under
    // test is the feature string, not the face.
    private val tabularTitle = TextStyle(
        fontFeatureSettings = "tnum",
        fontSize = 16.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Medium,
    )

    @Test
    fun headingRoleDropsTheTabularFeature() {
        assertEquals("", tabularTitle.asHeading().fontFeatureSettings)
    }

    @Test
    fun headingRolePreservesEverythingElse() {
        val heading = tabularTitle.asHeading()
        assertEquals(tabularTitle.fontFamily, heading.fontFamily)
        assertEquals(tabularTitle.fontSize, heading.fontSize)
        assertEquals(tabularTitle.lineHeight, heading.lineHeight)
        assertEquals(tabularTitle.fontWeight, heading.fontWeight)
    }

    @Test
    fun headingRoleLeavesAFeaturelessStyleUntouched() {
        val plain = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium)
        assertEquals(plain.fontFeatureSettings, plain.asHeading().fontFeatureSettings)
        assertEquals(plain.fontSize, plain.asHeading().fontSize)
    }
}
