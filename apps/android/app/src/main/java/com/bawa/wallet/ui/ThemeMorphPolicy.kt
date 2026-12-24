package com.bawa.wallet.ui

import kotlin.math.sqrt

/**
 * DS-8 (S23): the theme toggler's morph geometry — Magic
 * UI's Animated Theme Toggler (magicui-CATALOGUE §B: the
 * theme-switch morph) translated to a pure decision set.
 * One progress value, 0 = sun, 1 = moon, and every drawn
 * quantity derived from it, so the glyph's two settled
 * states and the travel between them are JVM-pinned and
 * the composable (Settings.kt's ThemeMorphIcon) only draws.
 *
 * The shape: a disc with eight rays at the sun end; as
 * progress rises the rays fade and shrink while a bite
 * circle (radius [BITE_RADIUS_FRACTION] of the disc's)
 * travels in from clear of the disc to overlap it, carving
 * the crescent. At progress 0 the bite's centre sits
 * farther out than the two radii summed — no overlap, a
 * whole disc — and at progress 1 it sits strictly between
 * the radii difference and sum, so the difference path is
 * a crescent, never a ring or a full eclipse.
 *
 * The glyph only *reports* the effective scheme
 * ([Appearance.resolveDark] over the user's mode and the
 * system setting, computed at the call site). It is not a
 * control and holds no state of its own; the scheme change
 * itself stays instant, per the mapping — a wallet does
 * not crossfade its whole UI, only this icon morphs, on
 * [Motion.themeMorphSpec] (FEEDBACK_MS; reduced motion
 * snaps it).
 */
object ThemeMorphPolicy {

    /** Sun rays around the disc. */
    const val RAY_COUNT = 8

    /** The bite circle's radius, as a fraction of the disc's. */
    const val BITE_RADIUS_FRACTION = 0.92f

    // The bite centre's travel, in disc radii: from clear
    // of the disc (2.2, -1.5) to the crescent overlap
    // (0.55, -0.38) — one fixed direction (up and right),
    // travelled linearly.
    private const val BITE_X_SUN = 2.2f
    private const val BITE_Y_SUN = -1.5f
    private const val BITE_X_MOON = 0.55f
    private const val BITE_Y_MOON = -0.38f

    /** Progress is a closed unit interval; anything outside clamps. */
    fun clampProgress(progress: Float): Float = progress.coerceIn(0f, 1f)

    /** The settled progress for a scheme: light is the sun, dark the moon. */
    fun progress(effectiveDark: Boolean): Float = if (effectiveDark) 1f else 0f

    /** Rays are fully drawn at the sun and gone at the moon. */
    fun rayAlpha(progress: Float): Float = 1f - clampProgress(progress)

    /** Rays shrink to half length as they fade. */
    fun rayLengthFraction(progress: Float): Float =
        1f - 0.5f * clampProgress(progress)

    /** The bite centre's x, in disc radii from the disc's centre. */
    fun biteOffsetXFraction(progress: Float): Float =
        BITE_X_SUN + (BITE_X_MOON - BITE_X_SUN) * clampProgress(progress)

    /** The bite centre's y, in disc radii from the disc's centre. */
    fun biteOffsetYFraction(progress: Float): Float =
        BITE_Y_SUN + (BITE_Y_MOON - BITE_Y_SUN) * clampProgress(progress)

    /** The bite centre's distance from the disc's centre, in disc radii. */
    fun biteDistanceFraction(progress: Float): Float {
        val x = biteOffsetXFraction(progress)
        val y = biteOffsetYFraction(progress)
        return sqrt(x * x + y * y)
    }
}
