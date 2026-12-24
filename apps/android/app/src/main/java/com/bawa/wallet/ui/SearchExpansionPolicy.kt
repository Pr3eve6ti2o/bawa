package com.bawa.wallet.ui

/**
 * DS-7 (MAPPING S21 + S17) — the search field's expansion
 * and hint rotation: the pure decisions.
 *
 * Aceternity's Gooey Input expands its search field with
 * a shared-layout spring when it takes focus
 * (aceternity-CATALOGUE §B). The goo is a web filter and
 * stays behind; what transfers is the emphasis: the field
 * lifts on a spring when focused and settles back on
 * blur. Both shipped search fields (global search, the
 * DApps directory) are already full-width, so the
 * emphasis lands as elevation — there is no width left
 * to grow into, and the field's own focus chrome (DS-3)
 * already recolours its border. The spring is the token
 * system's ([Motion.searchExpandSpec]): critically
 * damped, no overshoot, and reduced motion snaps it.
 *
 * The rotating hint is the other half of the source —
 * Placeholders And Vanish Input's sliding suggestions
 * (aceternity-CATALOGUE §B), the rotation only: the hints
 * are the scopes [GlobalSearchPolicy] already indexes
 * (its own group order), crossfading while the field is
 * empty and untouched. The Vanish half is not mapped —
 * user input in a finance app never vanishes (the
 * mapping's own ruling). Rotation pauses the moment the
 * field is focused or holds text: a hint is an invitation
 * to a user who hasn't started, never a moving label over
 * work in progress.
 */
object SearchExpansionPolicy {

    /** The elevation (dp) the focused field lifts to; resting is 0. */
    const val FOCUSED_ELEVATION_DP = 6

    /** How long one hint rests before the next crossfades in. */
    const val HINT_ROTATE_MS = 3000

    /**
     * The rotating hints: one per scope the global search
     * indexes, in [GlobalSearchPolicy.Group]'s render
     * order. The market group names no hint of its own —
     * it is the token search's second section, and the
     * token hint already promises it.
     */
    val HINTS: List<String> = listOf(
        "Search tokens…",
        "Search activity…",
        "Search contacts…",
        "Search collectibles…",
        "Search dapps…",
        "Search actions…",
    )

    /** The field's elevation for its focus state. */
    fun elevationDp(focused: Boolean): Int = if (focused) FOCUSED_ELEVATION_DP else 0

    /**
     * DEEP-FIX (DL-233): the animated form of [elevationDp] —
     * the composable's interpolation now comes from here too,
     * so the policy is the single source for the elevation
     * number in both its static and animated shapes.
     */
    fun elevationFor(progress: Float): Float = FOCUSED_ELEVATION_DP * progress

    /** The hint at [index], wrapping in both directions. */
    fun hintAt(index: Int): String {
        val wrapped = ((index % HINTS.size) + HINTS.size) % HINTS.size
        return HINTS[wrapped]
    }

    /** The index after [index], wrapping at the list's end. */
    fun nextIndex(index: Int): Int {
        val wrapped = ((index % HINTS.size) + HINTS.size) % HINTS.size
        return (wrapped + 1) % HINTS.size
    }

    /**
     * Whether the hints rotate right now: only on a field
     * that has hints, an empty query, and no focus.
     */
    fun rotates(hintsPresent: Boolean, queryBlank: Boolean, focused: Boolean): Boolean =
        hintsPresent && queryBlank && !focused

    /**
     * Whether the field's label is the rotating hint
     * rather than its resting label: whenever hints exist
     * and the query is empty — focused or not, so the
     * label never swaps mid-gesture; typing the first
     * character is what hands the label back to the
     * field's own name.
     */
    fun useHint(hintsPresent: Boolean, queryBlank: Boolean): Boolean =
        hintsPresent && queryBlank
}
