package com.bawa.wallet.nonevm

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/** G23 pins: MAX formula, stake parsing/state, validator order, epoch timing, instruction shapes. */
class SolanaStakeTest {

    private val authority = "3Cy3YNTFywCmxoxt8n7UH6hg6dLo5uACowX3CFceaSnx"

    @Test
    fun maxFormula_itemisedAndFailClosed() {
        // 1 SOL − 10,000 fee − 2,282,880 rent − 1,000,000 buffer.
        assertEquals(
            996_707_120L,
            StakePolicy.maxStakeableLamports(1_000_000_000L, 10_000L, 2_282_880L),
        )
        // Unknown costs block: never estimated.
        assertNull(StakePolicy.maxStakeableLamports(1_000_000_000L, null, 2_282_880L))
        assertNull(StakePolicy.maxStakeableLamports(1_000_000_000L, 10_000L, null))
        // A balance below the reserves stakes nothing, not a negative.
        assertEquals(0L, StakePolicy.maxStakeableLamports(500_000L, 10_000L, 2_282_880L))
    }

    private fun stakeAccountJson(deactivation: String, activation: String = "100"): String = """
    {"lamports":3002282880,"owner":"Stake11111111111111111111111111111111111111",
     "data":{"program":"stake","parsed":{"info":{
       "meta":{"authorized":{"staker":"$authority","withdrawer":"$authority"},
               "lockup":{"custodian":"11111111111111111111111111111111","epoch":0,"unixTimestamp":0},
               "rentExemptReserve":"2282880"},
       "stake":{"creditsObserved":12345,
                "delegation":{"activationEpoch":"$activation","deactivationEpoch":"$deactivation",
                              "stake":"3000000000","voter":"VoteAccount111111111111111111111111111111",
                              "warmupCooldownRate":0.25}},
       "type":"delegated"}},"space":200},"executable":false,"rentEpoch":0}
    """.trimIndent()

    @Test
    fun parseAndState_epochTransitions() {
        val active = StakePolicy.parseStakeAccount(
            "StakeAcct1111111111111111111111111111111111",
            Json.parseToJsonElement(stakeAccountJson("18446744073709551615")),
        )!!
        assertEquals(3_000_000_000L, active.delegatedStake)
        assertEquals(2_282_880L, active.rentExemptReserve)
        assertNull(active.deactivationEpoch) // u64 max = not deactivating
        assertEquals(StakeState.ACTIVE, StakePolicy.stateOf(active, 105))
        assertEquals(StakeState.ACTIVATING, StakePolicy.stateOf(active, 100))

        val deactivating = StakePolicy.parseStakeAccount(
            "StakeAcct1111111111111111111111111111111111",
            Json.parseToJsonElement(stakeAccountJson("110")),
        )!!
        assertEquals(StakeState.DEACTIVATING, StakePolicy.stateOf(deactivating, 110))
        assertEquals(StakeState.INACTIVE, StakePolicy.stateOf(deactivating, 111))
        assertFalse(StakePolicy.isLocked(deactivating, 1_700_000_000L, 111))
    }

    @Test
    fun validatorOrder_commissionThenStake_delinquentLast_noPreselectionImplied() {
        fun v(vote: String, commission: Int, stake: Long, delinquent: Boolean = false) =
            ValidatorInfo(vote, "node-$vote", commission, BigInteger.valueOf(stake), delinquent)
        val ordered = ValidatorPolicy.pickerOrder(
            listOf(
                v("VoteB", 10, 5_000),
                v("VoteA", 5, 100),
                v("VoteC", 5, 900),
                v("VoteD", 0, 999_999, delinquent = true),
            ),
        )
        // Commission asc first (5,5,10), stake desc breaks the tie, delinquent last despite 0%.
        assertEquals(listOf("VoteC", "VoteA", "VoteB", "VoteD"), ordered.map { it.votePubkey })
        assertEquals(
            listOf("VoteA"),
            ValidatorPolicy.search(ordered, "votea").map { it.votePubkey },
        )
        assertEquals(4, ValidatorPolicy.search(ordered, "").size)
    }

    @Test
    fun parseVoteAccounts_currentAndDelinquent() {
        val json = """
        {"current":[{"activatedStake":1000,"commission":5,"epochCredits":[[100,1,0]],
                     "epochVoteAccount":true,"nodePubkey":"NodeA","lastVote":1,"votePubkey":"VoteA"}],
         "delinquent":[{"activatedStake":0,"commission":100,"epochCredits":[],
                        "epochVoteAccount":false,"nodePubkey":"NodeB","lastVote":0,"votePubkey":"VoteB"}]}
        """.trimIndent()
        val parsed = ValidatorPolicy.parseVoteAccounts(Json.parseToJsonElement(json))
        assertEquals(2, parsed.size)
        assertFalse(parsed[0].delinquent)
        assertTrue(parsed[1].delinquent)
        assertEquals(5, parsed[0].commissionPercent)
    }

    @Test
    fun epochTiming_medianAndRoundedUpDays() {
        // Samples: 100 slots/40 s = 0.4, 200/82 ≈ 0.41 → median 0.405.
        val median = EpochTimingPolicy.medianSecondsPerSlot(listOf(100 to 40, 200 to 82))
        assertEquals(0.405, median, 0.0001)
        assertEquals(EpochTimingPolicy.FALLBACK_SECONDS_PER_SLOT,
            EpochTimingPolicy.medianSecondsPerSlot(emptyList()), 0.0)
        // A full epoch (432,000 slots) at 0.4 s/slot = exactly 2.0 days.
        assertEquals(2.0, EpochTimingPolicy.daysForSlots(432_000, 0.4), 0.0001)
        // 100,000 slots at 0.4 = 0.4629… days → rounds UP to 0.5.
        assertEquals(0.5, EpochTimingPolicy.daysForSlots(100_000, 0.4), 0.0001)
        assertEquals("about 2 days", EpochTimingPolicy.formatDays(2.0))
        assertEquals("about 0.5 days", EpochTimingPolicy.formatDays(0.5))
    }

    @Test
    fun instructionData_shapes() {
        val account = ByteArray(32) { 3 }
        val authorityBytes = Base58.decode(authority)
        val initialize = StakeInstructions.initialize(account, authorityBytes)
        // 4 (index) + 32 (staker) + 32 (withdrawer) + 8 + 8 + 32 (lockup) = 116.
        assertEquals(116, initialize.data.size)
        assertEquals(0, initialize.data[0].toInt())
        val delegate = StakeInstructions.delegate(account, ByteArray(32) { 4 }, authorityBytes)
        assertTrue(byteArrayOf(2, 0, 0, 0).contentEquals(delegate.data))
        assertEquals(6, delegate.accounts.size)
        val deactivate = StakeInstructions.deactivate(account, authorityBytes)
        assertTrue(byteArrayOf(5, 0, 0, 0).contentEquals(deactivate.data))
        val withdraw = StakeInstructions.withdraw(account, authorityBytes, authorityBytes, 123L)
        assertEquals(12, withdraw.data.size)
        assertEquals(4, withdraw.data[0].toInt())
        assertEquals(123, withdraw.data[4].toInt())
        val create = StakeInstructions.createAccount(
            authorityBytes, account, 5_000L, StakeInstructions.STAKE_ACCOUNT_SPACE,
            SolanaPrograms.STAKE,
        )
        // 4 (index) + 8 (lamports) + 8 (space) + 32 (owner) = 52.
        assertEquals(52, create.data.size)
        assertTrue(create.accounts[1].isSigner) // the new stake account co-signs its creation
    }
}
