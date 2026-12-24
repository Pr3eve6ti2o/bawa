package com.bawa.wallet.swap

/**
 * B18 — quote freshness state machine (extends B15's 30 s window with
 * Tonkeeper's pre-expiry buffer and Edge's auto re-quote behaviour).
 *
 *   age < 27 s            → FRESH   (Confirm enabled)
 *   27 s ≤ age < 30 s     → BUFFER  (Confirm disabled; expiry imminent)
 *   age ≥ 30 s            → EXPIRED (Confirm disabled; auto re-quote)
 *
 * Pure and clock-free so the boundaries are unit-testable.
 */
object QuoteFreshness {
    const val WINDOW_MS = 30_000L
    const val BUFFER_MS = 3_000L

    enum class State { FRESH, BUFFER, EXPIRED }

    fun state(ageMs: Long): State = when {
        ageMs < 0 -> State.FRESH // clock skew must not brick a fresh quote
        ageMs < WINDOW_MS - BUFFER_MS -> State.FRESH
        ageMs < WINDOW_MS -> State.BUFFER
        else -> State.EXPIRED
    }

    // DEEP-FIX (DL-204): the figure can never exceed the
    // window (clock skew reported "90 seconds left" on a
    // 30 s window), and the final partial second rounds UP
    // (truncation showed 0 s left for the last 999 ms of the
    // BUFFER state, while the quote was still usable).
    fun secondsLeft(ageMs: Long): Int {
        val remainingMs = WINDOW_MS - ageMs
        if (remainingMs <= 0) return 0
        val seconds = (remainingMs + 999) / 1000
        return seconds.toInt().coerceAtMost((WINDOW_MS / 1000).toInt())
    }
}
