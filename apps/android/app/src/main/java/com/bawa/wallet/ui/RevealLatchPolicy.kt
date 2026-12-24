package com.bawa.wallet.ui

/**
 * RP1F (RP1-1, RP1-9): the latched seed-reveal policy — the
 * replacement for G31b's hold-to-reveal (HoldToRevealPolicy,
 * retired with this branch). A deliberate tap reveals the
 * phrase and it STAYS revealed while the user copies it; the
 * latch re-covers when the user taps Hide, navigates away
 * from the step, or [RELOCK_MS] elapses since the reveal.
 *
 * Why the model changed (RP1-create-flow.md): the hold made
 * the phrase exist only while a finger stayed pressed, so
 * transcribing 24 words meant holding with one hand and
 * writing with the other — or paying a fresh 1.5 s dwell per
 * re-look — and natural thumb drift silently cancelled the
 * hold inside the screen's scroll parent. The latch is the
 * model the Settings reveal already ships (deliberate act →
 * visible while needed → explicit or automatic re-cover),
 * and the model B16 originally shipped. What the latch keeps
 * from the hold era: concealed by default, the seen-once rule
 * for Continue (a genuine reveal is still required), the
 * screenshot warning while visible, FLAG_SECURE, and no
 * clipboard path. The exposure window is now "while the user
 * is actively copying" — the window the task itself requires —
 * bounded by the auto-relock below.
 *
 * The relock is a security timing, not an animation: it is
 * deliberately NOT scaled by the system animator-duration
 * scale.
 */
object RevealLatchPolicy {

    /** Time a latched reveal stays visible before it re-covers itself. */
    const val RELOCK_MS: Long = 60_000L

    /**
     * True when a reveal that happened [elapsedMs] ago has
     * reached the auto-relock boundary. A negative elapsed
     * time (clock skew) never counts as expired.
     */
    fun isExpired(elapsedMs: Long): Boolean = elapsedMs >= RELOCK_MS
}
