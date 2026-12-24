package com.bawa.wallet.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.bawa.wallet.R
import com.bawa.wallet.send.TxFinalityState

/**
 * MK-1 (Scallop teardown move 3): the success beat — a short
 * bundled chime fired exactly once at the CONFIRMED transition
 * of the result screen. Recorded correction to the brief's
 * premise: the G7 haptics map has NO confirm haptic (its nine
 * actions are a closed list pinned by HapticsMapTest; BROADCAST
 * fires at broadcast, and nothing fires at CONFIRMED today).
 * MK adds the SOUND only and does not extend the closed map.
 *
 * The transition rule is pure ([SuccessBeatPolicy]) so the JVM
 * suite pins it: fire on entering CONFIRMED from anything else,
 * never on PENDING, never on failure, never twice for the same
 * confirmation (a recomposition or a re-poll that stays
 * CONFIRMED is not a transition).
 *
 * Sound policy choice, recorded: the chime is bundled
 * (res/raw/success_chime.wav — synthesised for this app, no
 * third-party audio, SHA-256 in the MK-1 branch file) and played
 * through SoundPool with USAGE_NOTIFICATION_EVENT /
 * CONTENT_TYPE_SONIFICATION. That usage follows the device's
 * notification/ringer policy — silent or vibrate-only modes stay
 * silent, which is the right behaviour for a wallet: a payment
 * confirmation must never make noise the user has turned off.
 * No audio permission is needed for playback.
 */
object SuccessBeatPolicy {

    fun shouldFire(previous: TxFinalityState?, current: TxFinalityState): Boolean =
        current == TxFinalityState.CONFIRMED && previous != TxFinalityState.CONFIRMED
}

/** Plays the bundled chime once per [play] call. */
class SuccessChime(context: Context) {

    private val pool: SoundPool = SoundPool.Builder()
        .setMaxStreams(1)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()

    private val soundId: Int = pool.load(context, R.raw.success_chime, 1)

    fun play() {
        pool.play(soundId, 1f, 1f, 1, 0, 1f)
    }

    fun release() {
        pool.release()
    }
}
