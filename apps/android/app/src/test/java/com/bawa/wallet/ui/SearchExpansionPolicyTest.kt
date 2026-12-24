package com.bawa.wallet.ui

import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DS-7 (S21 + S17): the search field's expansion state —
 * the elevation targets, the hint set and its rotation
 * rules, and the expansion spring's shape
 * (ui/SearchExpansionPolicy.kt + Motion.searchExpandSpec).
 * The rotation state is pinned explicitly: hints turn
 * only on an untouched, empty field, and the hint is the
 * label whenever the query is empty.
 */
class SearchExpansionPolicyTest {

    @Test
    fun elevationIsZeroAtRestAndSixFocused() {
        assertEquals(6, SearchExpansionPolicy.FOCUSED_ELEVATION_DP)
        assertEquals(0, SearchExpansionPolicy.elevationDp(focused = false))
        assertEquals(6, SearchExpansionPolicy.elevationDp(focused = true))
    }

    @Test
    fun hintsCoverTheIndexedScopesInGroupOrder() {
        assertEquals(
            listOf(
                "Search tokens…",
                "Search activity…",
                "Search contacts…",
                "Search collectibles…",
                "Search dapps…",
                "Search actions…",
            ),
            SearchExpansionPolicy.HINTS,
        )
    }

    @Test
    fun hintAtWrapsForward() {
        assertEquals(SearchExpansionPolicy.HINTS[0], SearchExpansionPolicy.hintAt(0))
        assertEquals(SearchExpansionPolicy.HINTS[0], SearchExpansionPolicy.hintAt(6))
        assertEquals(SearchExpansionPolicy.HINTS[1], SearchExpansionPolicy.hintAt(7))
    }

    @Test
    fun hintAtWrapsBackward() {
        assertEquals(SearchExpansionPolicy.HINTS[5], SearchExpansionPolicy.hintAt(-1))
    }

    @Test
    fun nextIndexAdvancesAndWraps() {
        assertEquals(1, SearchExpansionPolicy.nextIndex(0))
        assertEquals(0, SearchExpansionPolicy.nextIndex(5))
        assertEquals(0, SearchExpansionPolicy.nextIndex(-1))
    }

    @Test
    fun rotationNeedsHintsBlankQueryAndNoFocus() {
        assertTrue(
            SearchExpansionPolicy.rotates(
                hintsPresent = true, queryBlank = true, focused = false,
            ),
        )
        assertFalse(
            SearchExpansionPolicy.rotates(
                hintsPresent = true, queryBlank = true, focused = true,
            ),
        )
        assertFalse(
            SearchExpansionPolicy.rotates(
                hintsPresent = true, queryBlank = false, focused = false,
            ),
        )
        assertFalse(
            SearchExpansionPolicy.rotates(
                hintsPresent = false, queryBlank = true, focused = false,
            ),
        )
    }

    @Test
    fun hintShowsWheneverHintsExistAndQueryIsBlank() {
        assertTrue(SearchExpansionPolicy.useHint(hintsPresent = true, queryBlank = true))
        assertFalse(SearchExpansionPolicy.useHint(hintsPresent = true, queryBlank = false))
        assertFalse(SearchExpansionPolicy.useHint(hintsPresent = false, queryBlank = true))
    }

    @Test
    fun expandSpecIsCriticallyDampedAtEveryScale() {
        // The V2 rule as a spring: dampingRatio exactly 1.0 —
        // the field's elevation never overshoots its target.
        listOf(1f, 0.5f, 2f).forEach { scale ->
            val spec = Motion.searchExpandSpec(scale) as SpringSpec<Float>
            assertEquals(1.0f, spec.dampingRatio, 0.0f)
        }
    }

    @Test
    fun expandSpecStiffnessScalesWithAnimatorScale() {
        assertEquals(
            Motion.NUMBER_SPRING_STIFFNESS,
            (Motion.searchExpandSpec(1f) as SpringSpec<Float>).stiffness,
            0.0f,
        )
        assertEquals(
            Motion.NUMBER_SPRING_STIFFNESS / 4f,
            (Motion.searchExpandSpec(2f) as SpringSpec<Float>).stiffness,
            0.0f,
        )
    }

    @Test
    fun expandSpecSnapsUnderReducedMotion() {
        assertTrue(Motion.searchExpandSpec(0f) is SnapSpec<Float>)
    }
}
