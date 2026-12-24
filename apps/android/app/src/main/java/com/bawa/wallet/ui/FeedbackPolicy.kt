package com.bawa.wallet.ui

/**
 * R4 (study gap #8): motion + sound feedback choices.
 *
 * Success sound: the chime shipped always-on (respecting the
 * device's silent/vibrate policy through its notification
 * usage). R4 makes it toggleable and records the default:
 * ON, preserving shipped behaviour — a confirmation sound
 * the user already hears must not silently vanish in an
 * update; turning it off is one tap in Appearance. The
 * device silent policy still wins over the toggle.
 *
 * Reduce motion: the system animator scale was already
 * honoured everywhere (Motion). R4 adds the in-app choice
 * reference/reference expose: when on, the effective animator
 * scale is 0 regardless of the system setting; when off,
 * the system scale passes through unchanged (including a
 * system-wide animations-off, which the toggle can never
 * override back on).
 */
object FeedbackPolicy {
    const val SOUND_PREF_KEY = "feedback_success_sound"
    const val REDUCE_MOTION_PREF_KEY = "feedback_reduce_motion"

    /** Shipped behaviour preserved: sound on until opted out. */
    const val SOUND_DEFAULT = true

    /** In-app reduce motion is opt-in; system setting rules. */
    const val REDUCE_MOTION_DEFAULT = false

    fun shouldPlaySuccessSound(enabled: Boolean): Boolean = enabled

    /** Effective animator scale for Motion/LocalAnimatorScale. */
    fun effectiveAnimatorScale(systemScale: Float, reduceMotion: Boolean): Float =
        if (reduceMotion) 0f else systemScale
}
