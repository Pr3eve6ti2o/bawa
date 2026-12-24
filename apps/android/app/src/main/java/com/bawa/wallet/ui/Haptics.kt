package com.bawa.wallet.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * G7 — the haptic map (GPT-06 §7), the single source of truth
 * for touch feedback. Before G7 the whole app had exactly two
 * haptic calls (Send/Swap confirm, both LongPress). Now every
 * haptic in the app routes through [HapticPerformer.perform]
 * with a named [Haptics.Action], and the map below is the only
 * place that decides what an action feels like — pinned by
 * HapticsMapTest.
 *
 * The map (GPT-06 §7, adopted verbatim; ONE amendment):
 * - segment switch, chart scrub tick → TICK
 * - copy, settings toggle, pull-to-refresh trigger, confirm
 *   press, QR scan success, recovery-phrase reveal → CLICK
 * - broadcast success → DOUBLE_TICK (submitted, not settled —
 *   deliberately distinct from both the press and confirmation)
 * - blocked action → HEAVY
 *
 * Amendment UI2-12 (Bawa-approved 7 Dec 2026): REVEAL
 * joins the map — the reveal tap is a consequential act (the
 * phrase becomes visible) and was the only consequential act
 * with no tactile marker. It fires once when the phrase
 * becomes visible, at both reveal sites (the onboarding latch
 * and the Settings reveal — the same act, the same tick),
 * never on hide. The proposal and its reasoning live in
 * audit-2026-12/UI-PASS-PLAN.md (UI2-12); the amended map
 * below is the new pinned state.
 *
 * Never any haptic, by the same map: tab switches, biometric
 * success or failure (the system prompt owns that feedback),
 * seed-word selection, passive price/balance updates, skeleton
 * or scroll rendering, no-op taps, safety *warnings* (they stay
 * sober — heavy is only for a blocked *action*). Those actions
 * simply have no entry here.
 *
 * Implementation: one VibrationEffect waveform path for every
 * effect (minSdk 26 covers createWaveform). Compose's
 * HapticFeedbackType in this Compose version exposes only
 * LongPress/TextHandleMove, which cannot express the map —
 * recorded in the G7 branch file.
 */
object Haptics {

    /** Every action in the app that earns touch feedback. */
    enum class Action {
        SEGMENT, COPY, TOGGLE, SCRUB_TICK, PTR_TRIGGER,
        CONFIRM_PRESS, BROADCAST, BLOCKED, SCAN_SUCCESS,
        // UI2-12 amendment (Bawa, 7 Dec 2026): the
        // recovery-phrase reveal — see the header note.
        REVEAL,
    }

    enum class Effect { TICK, CLICK, DOUBLE_TICK, HEAVY }

    fun effectFor(action: Action): Effect = when (action) {
        Action.SEGMENT, Action.SCRUB_TICK -> Effect.TICK
        Action.COPY, Action.TOGGLE, Action.PTR_TRIGGER,
        Action.CONFIRM_PRESS, Action.SCAN_SUCCESS, Action.REVEAL,
        -> Effect.CLICK
        Action.BROADCAST -> Effect.DOUBLE_TICK
        Action.BLOCKED -> Effect.HEAVY
    }

    /**
     * The waveform for an effect as (timings, amplitudes) for
     * VibrationEffect.createWaveform: alternating off/on
     * segments starting with a 0 ms delay. Pure, so the map's
     * physical shape is JVM-pinned alongside the routing.
     */
    fun waveform(effect: Effect): Pair<LongArray, IntArray> = when (effect) {
        Effect.TICK -> longArrayOf(0, 20) to intArrayOf(0, 90)
        Effect.CLICK -> longArrayOf(0, 35) to intArrayOf(0, 180)
        Effect.DOUBLE_TICK -> longArrayOf(0, 30, 90, 30) to intArrayOf(0, 180, 0, 180)
        Effect.HEAVY -> longArrayOf(0, 90) to intArrayOf(0, 255)
    }
}

/**
 * Performs the map against the device vibrator. A device with
 * no vibrator (or a denied vibration) simply feels nothing —
 * haptics are feedback, never a gate.
 */
class HapticPerformer(private val context: Context) {

    fun perform(action: Haptics.Action) {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)
                    ?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return
            if (!vibrator.hasVibrator()) return
            val (timings, amplitudes) = Haptics.waveform(Haptics.effectFor(action))
            vibrator.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
        }
    }
}

/** The performer for this composition, bound to the app context. */
@Composable
fun rememberHapticPerformer(): HapticPerformer {
    val context = LocalContext.current
    return remember(context) { HapticPerformer(context.applicationContext) }
}
