package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * G7: the haptic map (GPT-06 §7) is the single source of truth
 * for touch feedback. These pins keep the routing and the
 * physical waveforms from drifting: confirm is a CLICK at the
 * press (the shipped LongPress is gone), the broadcast earns
 * the DOUBLE_TICK, a blocked action the HEAVY — and the action
 * list is closed: tab switches, biometrics and seed-word
 * selection have no entry, so they can never acquire feedback
 * by accident.
 *
 * UI2-12 amendment (Bawa-approved 7 Dec 2026): REVEAL is
 * the tenth action — the recovery-phrase reveal, CLICK, fired
 * when the phrase becomes visible. The pins below are the
 * amended map's new pinned state; no other row moved.
 */
class HapticsMapTest {

    @Test
    fun routingMatchesTheAdoptedMap() {
        assertEquals(Haptics.Effect.TICK, Haptics.effectFor(Haptics.Action.SEGMENT))
        assertEquals(Haptics.Effect.TICK, Haptics.effectFor(Haptics.Action.SCRUB_TICK))
        assertEquals(Haptics.Effect.CLICK, Haptics.effectFor(Haptics.Action.COPY))
        assertEquals(Haptics.Effect.CLICK, Haptics.effectFor(Haptics.Action.TOGGLE))
        assertEquals(Haptics.Effect.CLICK, Haptics.effectFor(Haptics.Action.PTR_TRIGGER))
        assertEquals(Haptics.Effect.CLICK, Haptics.effectFor(Haptics.Action.CONFIRM_PRESS))
        assertEquals(Haptics.Effect.CLICK, Haptics.effectFor(Haptics.Action.SCAN_SUCCESS))
        // UI2-12: the reveal joins the CLICK group.
        assertEquals(Haptics.Effect.CLICK, Haptics.effectFor(Haptics.Action.REVEAL))
        assertEquals(Haptics.Effect.DOUBLE_TICK, Haptics.effectFor(Haptics.Action.BROADCAST))
        assertEquals(Haptics.Effect.HEAVY, Haptics.effectFor(Haptics.Action.BLOCKED))
    }

    @Test
    fun theActionListIsClosed() {
        // Exactly the ten mapped actions (nine from G7 plus
        // UI2-12's REVEAL) — nothing for tab switches,
        // biometrics, seed words or passive updates.
        assertEquals(10, Haptics.Action.entries.size)
    }

    @Test
    fun waveformsArePhysicallyDistinct() {
        val tick = Haptics.waveform(Haptics.Effect.TICK)
        val click = Haptics.waveform(Haptics.Effect.CLICK)
        val doubleTick = Haptics.waveform(Haptics.Effect.DOUBLE_TICK)
        val heavy = Haptics.waveform(Haptics.Effect.HEAVY)
        // The double-tick is the only two-pulse shape.
        assertEquals(4, doubleTick.first.size)
        assertEquals(2, tick.first.size)
        assertEquals(2, click.first.size)
        assertEquals(2, heavy.first.size)
        // Heavy is the longest and strongest single pulse.
        assertTrue(heavy.first[1] > click.first[1])
        assertTrue(heavy.second[1] > click.second[1])
        // Every waveform starts with the 0 ms delay segment and
        // alternates off/on.
        for ((timings, amplitudes) in listOf(tick, click, doubleTick, heavy)) {
            assertEquals(0L, timings.first())
            assertEquals(0, amplitudes.first())
            assertEquals(timings.size, amplitudes.size)
        }
    }
}
