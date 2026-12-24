package com.bawa.wallet.nonevm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * G23 withdraw fix pins: the stake-history-aware withdrawable
 * computation, ported from the stake program's own accounting
 * (`Delegation::stake_activating_and_deactivating` + the
 * `process_withdraw` reserve rule). Every expected number below is
 * computed by hand from that algorithm in the fixture comments —
 * the walk releases, per epoch, min(remaining, weight x cluster
 * effective x rate) where weight = this delegation's remaining /
 * the cluster's total in the same state, with at least 1 lamport of
 * progress per epoch.
 */
class StakeWithdrawPolicyTest {

    private val rent = 2_282_880L
    private val stake = 1_500_000_000L // 1.5 SOL — the verification amount
    private val balance = stake + rent // 1,502,282,880

    private fun info(
        deactivationEpoch: Long? = 10L,
        activationEpoch: Long? = 2L,
        lamports: Long = balance,
        delegated: Long = stake,
        voter: String? = "Vote111111111111111111111111111111111111111",
    ) = StakeAccountInfo(
        address = "StakeAcct1111111111111111111111111111111111",
        lamports = lamports,
        rentExemptReserve = rent,
        staker = "3Cy3YNTFywCmxoxt8n7UH6hg6dLo5uACowX3CFceaSnx",
        withdrawer = "3Cy3YNTFywCmxoxt8n7UH6hg6dLo5uACowX3CFceaSnx",
        lockupEpoch = 0,
        lockupUnixTimestamp = 0,
        voter = voter,
        delegatedStake = delegated,
        activationEpoch = activationEpoch,
        deactivationEpoch = deactivationEpoch,
    )

    private fun entry(effective: Long, activating: Long, deactivating: Long) =
        StakeHistoryEntry(effective, activating, deactivating)

    /**
     * A small-cluster history (cluster effective 3 SOL, ours the
     * only stake changing state) in which our 1.5 SOL warms up at
     * 270,000,000 lamports per epoch under the 9% rate:
     * each warmup step's weight is 1.0 (we are the only activator,
     * so remaining == cluster activating) and the per-epoch cap is
     * 3,000,000,000 x 0.09 = 270,000,000.
     */
    private fun smallClusterHistory(): Map<Long, StakeHistoryEntry> = mapOf(
        2L to entry(3_000_000_000, 1_500_000_000, 0),
        3L to entry(3_000_000_000, 1_230_000_000, 0),
        4L to entry(3_000_000_000, 960_000_000, 0),
        5L to entry(3_000_000_000, 690_000_000, 0),
        6L to entry(3_000_000_000, 420_000_000, 0),
        7L to entry(3_000_000_000, 150_000_000, 0),
        // Deactivation at epoch 10; the same 270,000,000-per-epoch
        // release now runs in reverse.
        10L to entry(3_000_000_000, 0, 1_500_000_000),
        11L to entry(3_000_000_000, 0, 1_230_000_000),
        12L to entry(3_000_000_000, 0, 960_000_000),
        13L to entry(3_000_000_000, 0, 690_000_000),
        14L to entry(3_000_000_000, 0, 420_000_000),
        15L to entry(3_000_000_000, 0, 150_000_000),
    )

    @Test
    fun verificationScenario_deactivatedPlusOneEpoch_partialWithdrawable() {
        // THE scenario the VM verification hit: 1.5 SOL staked,
        // deactivated at epoch 10, read back at epoch 11 on a
        // cluster using the 9% rate (rate epoch 0). The old rule
        // offered the full 1,502,282,880 and the program refused it
        // (InsufficientFunds). The accounting releases exactly
        // 270,000,000 in the first cooldown epoch:
        //   weight = 1,500,000,000 / 1,500,000,000 = 1
        //   released = 1 x 3,000,000,000 x 0.09 = 270,000,000
        //   still effective = 1,230,000,000
        //   withdrawable = 1,502,282,880 − 1,230,000,000 − 2,282,880
        val history = smallClusterHistory()
        val activation = StakePolicy.activation(info(), 11L, history, 0L)!!
        assertEquals(1_230_000_000L, activation.effective)
        assertEquals(1_230_000_000L, activation.deactivating)
        assertEquals(270_000_000L, activation.inactive)
        assertEquals(StakeState.DEACTIVATING, StakePolicy.stateOf(info(), activation))
        assertEquals(
            270_000_000L,
            StakePolicy.withdrawableLamports(info(), 11L, history, 0L),
        )
        // And the full balance is provably NOT withdrawable here.
        assertTrue(
            StakePolicy.withdrawableLamports(info(), 11L, history, 0L)!! < balance,
        )
    }

    @Test
    fun deactivationEpochItself_releasesNothing() {
        // At the deactivation epoch the whole effective stake counts
        // as deactivating but none has been released yet.
        val history = smallClusterHistory()
        val activation = StakePolicy.activation(info(), 10L, history, 0L)!!
        assertEquals(stake, activation.effective)
        assertEquals(stake, activation.deactivating)
        assertEquals(0L, activation.inactive)
        assertEquals(0L, StakePolicy.withdrawableLamports(info(), 10L, history, 0L))
    }

    @Test
    fun cooldownContinuesPerEpoch_untilFullBalanceUnlocks() {
        val history = smallClusterHistory()
        // +2 epochs: another 270,000,000 released.
        assertEquals(
            540_000_000L,
            StakePolicy.withdrawableLamports(info(), 12L, history, 0L),
        )
        // Steps of 270,000,000: 1.5e9 → 1.23e9 → 0.96e9 → 0.69e9 →
        // 0.42e9 → 0.15e9 → 0 at epoch 16. Only then does the FULL
        // balance (rent included) become withdrawable — the
        // program's closing-withdraw path.
        val done = StakePolicy.activation(info(), 16L, history, 0L)!!
        assertEquals(0L, done.effective)
        assertEquals(StakeState.INACTIVE, StakePolicy.stateOf(info(), done))
        assertEquals(
            balance,
            StakePolicy.withdrawableLamports(info(), 16L, history, 0L),
        )
    }

    @Test
    fun oldRate_releasesAtTwentyFivePercent() {
        // Same deactivation, but the feature never activated
        // (rate epoch null → 0.25 everywhere). Warmup completes in
        // one step against a deep cluster; the cooldown step into
        // epoch 11 releases 3,000,000,000 x 0.25 = 750,000,000.
        val history = mapOf(
            2L to entry(100_000_000_000, 1_500_000_000, 0),
            10L to entry(3_000_000_000, 0, 1_500_000_000),
        )
        assertEquals(
            750_000_000L,
            StakePolicy.withdrawableLamports(info(), 11L, history, null),
        )
    }

    @Test
    fun rateBoundary_stepsUseTheRateOfTheEpochTheyEnter() {
        // Rate epoch 11: the step into epoch 10 uses 0.25, the step
        // into epoch 11 uses 0.09.
        //   into 10: released = 3,000,000,000 x 0.25 = 750,000,000
        //   into 11: weight = 750,000,000 / 750,000,000 = 1,
        //            released = 3,000,000,000 x 0.09 = 270,000,000
        //   remaining effective = 1,500,000,000 − 750,000,000 − 270,000,000
        val history = mapOf(
            2L to entry(100_000_000_000, 1_500_000_000, 0),
            9L to entry(3_000_000_000, 0, 1_500_000_000),
            10L to entry(3_000_000_000, 0, 750_000_000),
        )
        val activation = StakePolicy.activation(
            info(deactivationEpoch = 9L), 11L, history, 11L,
        )!!
        assertEquals(480_000_000L, activation.effective)
        assertEquals(
            1_020_000_000L,
            StakePolicy.withdrawableLamports(
                info(deactivationEpoch = 9L), 11L, history, 11L,
            ),
        )
    }

    @Test
    fun cooldownIsProRataAcrossDeactivatingStakes() {
        // Another equal stake deactivates alongside ours, so the
        // cluster's deactivating total is 3 SOL and our weight is
        // 0.5: released = 0.5 x 3,000,000,000 x 0.09 = 135,000,000.
        val history = mapOf(
            2L to entry(100_000_000_000, 1_500_000_000, 0),
            10L to entry(3_000_000_000, 0, 3_000_000_000),
        )
        assertEquals(
            135_000_000L,
            StakePolicy.withdrawableLamports(info(), 11L, history, 0L),
        )
    }

    @Test
    fun deactivatedBeforeWarmupFinished_neverActivatedPartIsNotLocked() {
        // Delegated at epoch 8, deactivated at epoch 9 with only
        // 270,000,000 warmed up. The 1,230,000,000 that never
        // activated needs no cooldown at all.
        val history = mapOf(
            8L to entry(3_000_000_000, 1_500_000_000, 0),
            9L to entry(3_000_000_000, 1_230_000_000, 270_000_000),
        )
        val account = info(deactivationEpoch = 9L, activationEpoch = 8L)
        // During the deactivation epoch: only the 270,000,000 that
        // actually activated is untouchable.
        val atDeactivation = StakePolicy.activation(account, 9L, history, 0L)!!
        assertEquals(270_000_000L, atDeactivation.effective)
        assertEquals(1_230_000_000L, atDeactivation.inactive)
        assertEquals(
            1_230_000_000L,
            StakePolicy.withdrawableLamports(account, 9L, history, 0L),
        )
        // One epoch later the 270,000,000 has cooled too (it was the
        // only deactivating stake; the cap covers it in full), so
        // the whole balance is withdrawable.
        assertEquals(
            balance,
            StakePolicy.withdrawableLamports(account, 10L, history, 0L),
        )
    }

    @Test
    fun neverDeactivated_onlyExcessAboveStakeAndRentIsWithdrawable() {
        val history = smallClusterHistory()
        val active = info(deactivationEpoch = null)
        // Balance == stake + rent: nothing spare.
        assertEquals(0L, StakePolicy.withdrawableLamports(active, 11L, history, 0L))
        // A top-up of 50,000,000 lamports above stake + rent is
        // spare and withdrawable even while the stake stays active.
        val toppedUp = info(deactivationEpoch = null, lamports = balance + 50_000_000L)
        assertEquals(
            50_000_000L,
            StakePolicy.withdrawableLamports(toppedUp, 11L, history, 0L),
        )
    }

    @Test
    fun programFallbacks_missingHistoryEntries() {
        // No entry at the DEACTIVATION epoch: the program assumes
        // the stake fully deactivated → full balance withdrawable.
        val noDeactivationEntry = mapOf(
            2L to entry(100_000_000_000, 1_500_000_000, 0),
        )
        assertEquals(
            balance,
            StakePolicy.withdrawableLamports(info(), 11L, noDeactivationEntry, 0L),
        )
        // No entry at the ACTIVATION epoch: the program assumes the
        // stake warmed up in full.
        val warming = StakePolicy.activation(
            info(deactivationEpoch = null), 5L, emptyMap(), 0L,
        )!!
        assertEquals(stake, warming.effective)
        assertEquals(0L, warming.activating)
        // Activated and deactivated in the same epoch: nothing ever
        // became effective.
        val instant = StakePolicy.activation(
            info(deactivationEpoch = 2L), 5L, emptyMap(), 0L,
        )!!
        assertEquals(0L, instant.effective)
        assertEquals(stake, instant.inactive)
    }

    @Test
    fun unknownAmounts_areNullNeverGuessed() {
        // A delegated account whose activation epoch could not be
        // parsed: the picture is unavailable, so no amount is offered.
        val unparseable = info(activationEpoch = null)
        assertNull(StakePolicy.activation(unparseable, 11L, emptyMap(), 0L))
        assertNull(StakePolicy.withdrawableLamports(unparseable, 11L, emptyMap(), 0L))
        // A never-delegated account: the whole balance is the owner's.
        val plain = info(voter = null, delegated = 0L)
        assertEquals(balance, StakePolicy.withdrawableLamports(plain, 11L, emptyMap(), 0L))
    }

    @Test
    fun sysvarParsing_bincodeLayoutAndRejection() {
        fun le(value: Long): ByteArray =
            ByteArray(8) { i -> (value ushr (8 * i)).toByte() }
        val bytes = le(2) +
            le(10) + le(3_000_000_000) + le(0) + le(1_500_000_000) +
            le(11) + le(3_000_000_000) + le(0) + le(1_230_000_000)
        val parsed = StakeHistoryPolicy.parseSysvar(bytes)!!
        assertEquals(2, parsed.size)
        assertEquals(1_500_000_000L, parsed.getValue(10L).deactivating)
        assertEquals(1_230_000_000L, parsed.getValue(11L).deactivating)
        assertEquals(3_000_000_000L, parsed.getValue(11L).effective)
        // Truncated, empty and absurd inputs are rejected, not guessed.
        assertNull(StakeHistoryPolicy.parseSysvar(bytes.copyOf(40)))
        assertNull(StakeHistoryPolicy.parseSysvar(ByteArray(0)))
        assertNull(StakeHistoryPolicy.parseSysvar(le(513) + ByteArray(513 * 32)))
    }

    @Test
    fun featureParsing_andSlotToEpochConversion() {
        fun le(value: Long): ByteArray =
            ByteArray(8) { i -> (value ushr (8 * i)).toByte() }
        assertNull(StakeHistoryPolicy.parseFeatureActivationSlot(null))
        assertNull(StakeHistoryPolicy.parseFeatureActivationSlot(byteArrayOf(0)))
        // Mainnet's real activation slot for the reduced rate.
        assertEquals(
            244_080_000L,
            StakeHistoryPolicy.parseFeatureActivationSlot(byteArrayOf(1) + le(244_080_000L)),
        )
        assertThrows(IllegalStateException::class.java) {
            StakeHistoryPolicy.parseFeatureActivationSlot(byteArrayOf(1, 2, 3))
        }
        // Mainnet-shaped schedule: 244,080,000 / 432,000 = epoch 565.
        val mainnet = SolService.EpochScheduleData(
            slotsPerEpoch = 432_000, leaderScheduleSlotOffset = 432_000,
            warmup = false, firstNormalEpoch = 0, firstNormalSlot = 0,
        )
        assertEquals(565L, mainnet.epochForSlot(244_080_000L))
        assertEquals(0L, mainnet.epochForSlot(0L))
        // A warmup schedule (test-validator shape): epochs of 32,
        // then 64 slots, then the full 128 from slot 96.
        val warmup = SolService.EpochScheduleData(
            slotsPerEpoch = 128, leaderScheduleSlotOffset = 128,
            warmup = true, firstNormalEpoch = 2, firstNormalSlot = 96,
        )
        assertEquals(0L, warmup.epochForSlot(0L))
        assertEquals(0L, warmup.epochForSlot(31L))
        assertEquals(1L, warmup.epochForSlot(32L))
        assertEquals(1L, warmup.epochForSlot(95L))
        assertEquals(2L, warmup.epochForSlot(96L))
        assertEquals(3L, warmup.epochForSlot(96L + 128L))
        // Rate selection: before the feature epoch 0.25, from it 0.09.
        assertEquals(0.25, StakeHistoryPolicy.rateForEpoch(564L, 565L), 0.0)
        assertEquals(0.09, StakeHistoryPolicy.rateForEpoch(565L, 565L), 0.0)
        assertEquals(0.25, StakeHistoryPolicy.rateForEpoch(10_000L, null), 0.0)
    }
}
