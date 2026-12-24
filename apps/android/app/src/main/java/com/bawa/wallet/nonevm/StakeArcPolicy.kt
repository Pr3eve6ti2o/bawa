package com.bawa.wallet.nonevm

/**
 * DS-6 (mapping S27): the Solana stake arc's shape — Magic
 * UI's Animated Circular Progress Bar translated beside the
 * stake state word. The arc visualises the stake program's
 * OWN accounting ([StakeActivation], computed by
 * [StakeActivationPolicy] from the StakeHistory sysvar): it
 * adds no stake math of its own, only the segment mapping —
 *
 *  - ACTIVATING: the warmed-up share of the delegation,
 *    effective ÷ delegated — the arc fills as the stake
 *    comes online.
 *  - DEACTIVATING: the released share, inactive ÷ delegated
 *    — the arc fills as the cooldown lets go.
 *
 * Only the two in-progress states earn an arc. ACTIVE and
 * INACTIVE are resting states (no progress to show), and a
 * state whose activation picture could not be read
 * ([StakeActivation] null) renders NO arc — never a guessed
 * fraction, the mapping's own rule.
 */
object StakeArcPolicy {

    enum class ArcKind { WARMING, COOLING }

    /** One drawable arc: its kind (the segment it sweeps) and its 0..1 sweep. */
    data class Arc(val kind: ArcKind, val fraction: Float)

    fun arc(
        state: StakeState,
        activation: StakeActivation?,
        delegatedStake: Long,
    ): Arc? {
        if (activation == null || delegatedStake <= 0L) return null
        return when (state) {
            StakeState.ACTIVATING -> Arc(
                kind = ArcKind.WARMING,
                fraction = (activation.effective.toDouble() / delegatedStake.toDouble())
                    .coerceIn(0.0, 1.0).toFloat(),
            )
            StakeState.DEACTIVATING -> Arc(
                kind = ArcKind.COOLING,
                fraction = (activation.inactive.toDouble() / delegatedStake.toDouble())
                    .coerceIn(0.0, 1.0).toFloat(),
            )
            StakeState.ACTIVE, StakeState.INACTIVE -> null
        }
    }
}
