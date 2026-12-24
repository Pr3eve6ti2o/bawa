package com.bawa.wallet.ui

import com.bawa.wallet.engine.SeedMaterial

import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.WalletApplication
import com.bawa.wallet.engine.KeyEngine
import com.bawa.wallet.nonevm.Base58
import com.bawa.wallet.nonevm.SolService
import com.bawa.wallet.nonevm.SolanaInstruction
import com.bawa.wallet.nonevm.SolanaKeys
import com.bawa.wallet.nonevm.SolanaMessageCompiler
import com.bawa.wallet.nonevm.SolanaPrograms
import com.bawa.wallet.nonevm.StakeInstructions
import com.bawa.wallet.nonevm.StakePolicy
import com.bawa.wallet.nonevm.StakeState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.math.BigInteger

/**
 * G23: native SOL staking on the local Agave validator,
 * through the production instruction builders and discovery:
 * create + initialize + delegate in one transaction → the
 * account appears via getProgramAccounts → deactivate →
 * (small-epoch validators only) withdraw after cooldown.
 *
 * The withdraw leg needs epoch advancement: run the validator
 * with a small epoch (`solana-test-validator
 * --slots-per-epoch 128`) for it; on a default-epoch validator
 * the leg reports itself skipped via JUnit Assume rather than
 * passing silently or failing spuriously.
 *
 * Withdraw-fix coverage: at deactivation+1 epoch the leg proves
 * the stake program's stake-history accounting both ways — the
 * OLD full-balance withdraw is refused (asserted via simulation,
 * the production gate, so no failed transaction poisons the
 * account), while exactly the amount
 * [StakePolicy.withdrawableLamports] computes succeeds, moves
 * exactly that many lamports, and leaves the remainder locked;
 * the account is then drained epoch by epoch until the final
 * full-balance withdraw closes it.
 *
 * Shaped-cluster adaptations (recorded in
 * branches/G23-sol-staking.md): on a small-epoch validator the
 * leg (1) waits for the delegation to become fully effective
 * before deactivating, and (2) first creates a giant
 * co-deactivating stake (600,000 SOL) that deactivates in the
 * same epoch as the test delegation. On the stock test
 * validator the bootstrap validator's ~1,000,000 SOL of
 * effective stake makes the per-epoch release cap so large
 * that a 1.5 SOL delegation always cools in a single epoch
 * (no partial window exists); the giant stake shares the
 * cooldown cap pro-rata and shrinks this delegation's
 * per-epoch release below its balance, opening the window
 * the leg drives. The leg's assertions are unchanged.
 * (3) Stake instructions are retried verbatim while the
 * stake program answers EpochRewardsActive (StakeError 16):
 * the rewards distribution at each epoch boundary refuses
 * them, and this leg's waits end exactly on boundaries.
 */
class G23SolStakingTest {

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"
    private val rpc = SolService("http://10.0.2.2:8899")

    /** Shaped-cluster co-deactivator (see the class KDoc). */
    private class Giant(
        val owner: String,
        val ownerSeed: ByteArray,
        val stakePubkey: ByteArray,
        val stakeAddress: String,
    )

    private fun sendAndConfirm(
        feePayer: String,
        instructions: List<SolanaInstruction>,
        seedsByPubkey: Map<String, ByteArray>,
    ): String = runBlocking {
        val compiled = SolanaMessageCompiler.compile(
            feePayer = Base58.decode(feePayer),
            instructions = instructions,
            recentBlockhash = Base58.decode(rpc.latestBlockhash()),
        )
        val tx = SolanaMessageCompiler.signTransaction(compiled, seedsByPubkey)
        val signature = rpc.sendTransaction(
            android.util.Base64.encodeToString(tx, android.util.Base64.NO_WRAP),
        )
        assertTrue("transaction did not confirm: $signature", rpc.awaitSignature(signature, 90_000))
        signature
    }

    /** Compiles and simulates a withdraw of [amount] from the stake account. */
    private fun simulateFullWithdraw(
        ownerBytes: ByteArray,
        stakePubkey: ByteArray,
        amount: Long,
    ): SolService.SimulationOutcome = runBlocking {
        val compiled = SolanaMessageCompiler.compile(
            feePayer = ownerBytes,
            instructions = listOf(
                StakeInstructions.withdraw(stakePubkey, ownerBytes, ownerBytes, amount),
            ),
            recentBlockhash = Base58.decode(rpc.latestBlockhash()),
        )
        val unsigned = com.bawa.wallet.nonevm.Shortvec.encode(compiled.signerCount) +
            ByteArray(compiled.signerCount * 64) + compiled.bytes
        rpc.simulateTransaction(
            android.util.Base64.encodeToString(unsigned, android.util.Base64.NO_WRAP),
        )
    }

    /**
     * [sendAndConfirm] with a retry for StakeError 16
     * (EpochRewardsActive): the stake program refuses stake
     * instructions while the epoch-rewards distribution runs
     * (the first slots of an epoch), and this leg's waits end
     * exactly on epoch boundaries, so its transactions land in
     * that window by construction. The SAME instruction set is
     * retried verbatim after a pause; any other failure is
     * rethrown immediately.
     */
    private fun sendAndConfirmRetryingEpochRewards(
        feePayer: String,
        instructions: List<SolanaInstruction>,
        seedsByPubkey: Map<String, ByteArray>,
    ): String {
        var lastError: IllegalStateException? = null
        repeat(15) {
            try {
                return sendAndConfirm(feePayer, instructions, seedsByPubkey)
            } catch (e: IllegalStateException) {
                if (e.message?.contains("custom program error: 0x10") != true) throw e
                lastError = e
                Thread.sleep(10_000)
            }
        }
        throw lastError!!
    }

    /**
     * Mirrors the production withdraw gate (WalletViewModel):
     * simulate the exact unsigned transaction first, and sign the
     * SAME compiled message only when simulation accepts it.
     * A simulation refused only by EpochRewardsActive (StakeError
     * 16 — see above) is retried after a pause with a fresh
     * blockhash; any other refusal fails the test.
     */
    private fun simulateThenSendWithdraw(
        owner: String,
        ownerSeed: ByteArray,
        stakePubkey: ByteArray,
        amount: Long,
    ): String = runBlocking {
        val ownerBytes = Base58.decode(owner)
        var signature: String? = null
        var attempts = 0
        while (signature == null) {
            attempts++
            val compiled = SolanaMessageCompiler.compile(
                feePayer = ownerBytes,
                instructions = listOf(
                    StakeInstructions.withdraw(stakePubkey, ownerBytes, ownerBytes, amount),
                ),
                recentBlockhash = Base58.decode(rpc.latestBlockhash()),
            )
            val unsigned = com.bawa.wallet.nonevm.Shortvec.encode(compiled.signerCount) +
                ByteArray(compiled.signerCount * 64) + compiled.bytes
            val simulation = rpc.simulateTransaction(
                android.util.Base64.encodeToString(unsigned, android.util.Base64.NO_WRAP),
            )
            val rewardsActive = simulation.error?.contains("\"Custom\":16") == true ||
                simulation.logs.any { it.contains("custom program error: 0x10") }
            if (rewardsActive && attempts < 15) {
                Thread.sleep(10_000)
                continue
            }
            assertTrue(
                "withdraw simulation refused $amount lamports: ${simulation.error}",
                simulation.error == null,
            )
            val tx = SolanaMessageCompiler.signTransaction(compiled, mapOf(owner to ownerSeed))
            val sig = rpc.sendTransaction(
                android.util.Base64.encodeToString(tx, android.util.Base64.NO_WRAP),
            )
            assertTrue("withdraw did not confirm: $sig", rpc.awaitSignature(sig, 90_000))
            signature = sig
        }
        signature!!
    }

    @Test
    fun stake_delegateDeactivateWithdraw_localValidator() = runBlocking {
        val owner = KeyEngine.solAddress(SeedMaterial(mnemonic), 0)
        val ownerBytes = Base58.decode(owner)
        val ownerSeed = KeyEngine.solPrivateKeyBytes(SeedMaterial(mnemonic), 0)

        if (rpc.balanceLamports(owner) < BigInteger.valueOf(1_700_000_000L)) {
            var funded = false
            repeat(4) {
                if (!funded) {
                    funded = runCatching { com.bawa.wallet.nonevm.SolTestAirdrop.requestAirdrop("http://10.0.2.2:8899", owner, 2_000_000_000L) }.isSuccess
                    if (!funded) Thread.sleep(5000)
                }
            }
            assertTrue("validator airdrop did not land", funded)
            // Wait for the credit to become visible before sending
            // against it (B24/G22 pattern — RPC acceptance races the
            // first transaction's simulation otherwise).
            var visible = false
            repeat(15) {
                if (!visible) {
                    Thread.sleep(2000)
                    visible = rpc.balanceLamports(owner) >= BigInteger.valueOf(1_700_000_000L)
                }
            }
            assertTrue("validator airdrop never became visible", visible)
        }

        val validators = rpc.voteAccounts().filter { !it.delinquent }
        assumeTrue(
            "local validator reports no current vote accounts — is it running?",
            validators.isNotEmpty(),
        )
        val votePubkey = validators.first().votePubkey

        // Shaped-cluster setup (adaptation 2, see the class
        // KDoc): on a small-epoch validator, stand up the giant
        // co-deactivating stake FIRST and wait for it to become
        // fully effective, so the test delegation's own warmup
        // is the only activating stake afterwards (weight 1,
        // one epoch) and the cooldown cap at deactivation is
        // shared with the giant.
        var giant: Giant? = null
        if (rpc.epochInfo().slotsInEpoch < 432_000L) {
            val gOwnerSeed = ByteArray(32) { (it * 11 + 41).toByte() }
            val gOwner = Base58.encode(SolanaKeys.publicKey(gOwnerSeed))
            val gOwnerBytes = Base58.decode(gOwner)
            val gStakeSeed = ByteArray(32) { (it * 17 + 29).toByte() }
            val gStakePubkey = SolanaKeys.publicKey(gStakeSeed)
            val gStakeAddress = Base58.encode(gStakePubkey)
            val giantStake = 600_000_000_000_000L
            val gRent = rpc.minimumBalanceForRentExemption(StakeInstructions.STAKE_ACCOUNT_SPACE)
            val gNeed = BigInteger.valueOf(giantStake + gRent + 10_000_000L)
            if (rpc.balanceLamports(gOwner) < gNeed) {
                var gFunded = false
                repeat(4) {
                    if (!gFunded) {
                        gFunded = runCatching {
                            com.bawa.wallet.nonevm.SolTestAirdrop.requestAirdrop("http://10.0.2.2:8899", gOwner, giantStake + gRent + 10_000_000_000L)
                        }.isSuccess
                        if (!gFunded) Thread.sleep(5000)
                    }
                }
                assertTrue("giant owner airdrop did not land", gFunded)
                var gVisible = false
                repeat(30) {
                    if (!gVisible) {
                        Thread.sleep(2000)
                        gVisible = rpc.balanceLamports(gOwner) >= gNeed
                    }
                }
                assertTrue("giant owner airdrop never became visible", gVisible)
            }
            val gExisting = rpc.stakeAccounts(gOwner)
                .firstOrNull { it.address == gStakeAddress }
            if (gExisting == null) {
                sendAndConfirmRetryingEpochRewards(
                    feePayer = gOwner,
                    instructions = listOf(
                        StakeInstructions.createAccount(
                            gOwnerBytes, gStakePubkey, giantStake + gRent,
                            StakeInstructions.STAKE_ACCOUNT_SPACE, SolanaPrograms.STAKE,
                        ),
                        StakeInstructions.initialize(gStakePubkey, gOwnerBytes),
                        StakeInstructions.delegate(
                            gStakePubkey, Base58.decode(votePubkey), gOwnerBytes,
                        ),
                    ),
                    seedsByPubkey = mapOf(gOwner to gOwnerSeed, gStakeAddress to gStakeSeed),
                )
            }
            var gEffective = false
            repeat(200) {
                if (!gEffective) {
                    Thread.sleep(4000)
                    val fresh = rpc.stakeAccounts(gOwner)
                        .firstOrNull { it.address == gStakeAddress }
                    val hist = rpc.stakeHistory()
                    gEffective = fresh != null && hist != null &&
                        StakePolicy.activation(
                            fresh, rpc.epochInfo().epoch, hist,
                            rpc.newWarmupCooldownRateEpoch(),
                        )?.effective == fresh.delegatedStake
                }
            }
            assertTrue("giant stake never became fully effective", gEffective)
            giant = Giant(gOwner, gOwnerSeed, gStakePubkey, gStakeAddress)
        }

        // Deterministic stake account per run (re-created fresh
        // each run only if absent; a leftover from a failed run
        // is withdrawn by the withdraw leg or skipped past).
        val stakeSeed = ByteArray(32) { (it * 13 + 5).toByte() }
        val stakePubkey = SolanaKeys.publicKey(stakeSeed)
        val stakeAddress = Base58.encode(stakePubkey)
        // 1.5 SOL: the local cluster's getStakeMinimumDelegation is
        // 1 SOL (measured on Agave 2.1.21), so the delegation must
        // clear it — 0.5 SOL was rejected by Delegate (error 0xc).
        val stakeAmount = 1_500_000_000L
        val rent = rpc.minimumBalanceForRentExemption(StakeInstructions.STAKE_ACCOUNT_SPACE)

        val existing = rpc.stakeAccounts(owner).firstOrNull { it.address == stakeAddress }
        val createdThisRun = existing == null
        if (existing == null) {
            sendAndConfirmRetryingEpochRewards(
                feePayer = owner,
                instructions = listOf(
                    StakeInstructions.createAccount(
                        ownerBytes, stakePubkey, stakeAmount + rent,
                        StakeInstructions.STAKE_ACCOUNT_SPACE, SolanaPrograms.STAKE,
                    ),
                    StakeInstructions.initialize(stakePubkey, ownerBytes),
                    StakeInstructions.delegate(stakePubkey, Base58.decode(votePubkey), ownerBytes),
                ),
                seedsByPubkey = mapOf(owner to ownerSeed, stakeAddress to stakeSeed),
            )
        }

        // Discovery: the account shows with the exact delegation.
        var info = rpc.stakeAccounts(owner).firstOrNull { it.address == stakeAddress }
        repeat(15) {
            if (info == null) {
                Thread.sleep(1500)
                info = rpc.stakeAccounts(owner).firstOrNull { it.address == stakeAddress }
            }
        }
        assertTrue("stake account not discovered", info != null)
        if (createdThisRun) {
            assertEquals(stakeAmount, info!!.delegatedStake)
        } else {
            // Reused account from an earlier run on this ledger:
            // the program grows delegation.stake with epoch
            // rewards (observed +177,498 lamports over a few
            // epochs — recorded in the branch file), so exact
            // equality only holds before the first reward lands.
            assertTrue(
                "reused delegation must be at least the stake: ${info!!.delegatedStake}",
                info!!.delegatedStake >= stakeAmount,
            )
        }
        assertEquals(votePubkey, info!!.voter)
        val epoch = rpc.epochInfo().epoch
        val state = StakePolicy.stateOf(info!!, epoch)
        assertTrue(
            "freshly delegated stake must be ACTIVATING or ACTIVE, was $state",
            state == StakeState.ACTIVATING || state == StakeState.ACTIVE,
        )

        // Shaped-cluster adaptation (recorded in
        // branches/G23-sol-staking.md): on a small-epoch
        // validator, wait until the delegation is FULLY
        // effective before deactivating. On a cluster whose
        // effective stake is dominated by a large bootstrap
        // validator the warmup completes within an epoch or
        // two anyway; on the deliberately shaped closure
        // cluster (bootstrap stake comparable to this
        // delegation) warmup is pro-rata over several epochs,
        // and deactivating a barely-warmed delegation would
        // leave almost nothing in the cooldown window this
        // leg exists to drive.
        if (rpc.epochInfo().slotsInEpoch < 432_000L) {
            var fullyEffective = false
            repeat(150) {
                if (!fullyEffective) {
                    Thread.sleep(4000)
                    val fresh = rpc.stakeAccounts(owner)
                        .firstOrNull { it.address == stakeAddress }
                    val hist = rpc.stakeHistory()
                    fullyEffective = fresh != null && hist != null &&
                        StakePolicy.activation(
                            fresh, rpc.epochInfo().epoch, hist,
                            rpc.newWarmupCooldownRateEpoch(),
                        )?.effective == fresh.delegatedStake
                }
            }
            assertTrue("delegation never became fully effective", fullyEffective)
            info = rpc.stakeAccounts(owner).firstOrNull { it.address == stakeAddress }
        }

        // Shaped-cluster adaptation 2 (continued): the giant
        // deactivates FIRST, immediately before the test
        // delegation, so both deactivations land in the same
        // epoch and share that epoch's cooldown cap.
        if (giant != null) {
            val gInfo = rpc.stakeAccounts(giant.owner)
                .firstOrNull { it.address == giant.stakeAddress }
            if (gInfo?.deactivationEpoch == null) {
                sendAndConfirmRetryingEpochRewards(
                    feePayer = giant.owner,
                    instructions = listOf(
                        StakeInstructions.deactivate(
                            giant.stakePubkey, Base58.decode(giant.owner),
                        ),
                    ),
                    seedsByPubkey = mapOf(giant.owner to giant.ownerSeed),
                )
            }
        }

        // Deactivate → DEACTIVATING in the current epoch.
        if (info!!.deactivationEpoch == null) {
            sendAndConfirmRetryingEpochRewards(
                feePayer = owner,
                instructions = listOf(StakeInstructions.deactivate(stakePubkey, ownerBytes)),
                seedsByPubkey = mapOf(owner to ownerSeed),
            )
        }
        var deactivated = rpc.stakeAccounts(owner).firstOrNull { it.address == stakeAddress }
        repeat(15) {
            if (deactivated?.deactivationEpoch == null) {
                Thread.sleep(1500)
                deactivated = rpc.stakeAccounts(owner).firstOrNull { it.address == stakeAddress }
            }
        }
        assertTrue("deactivation not visible", deactivated?.deactivationEpoch != null)
        assertEquals(
            StakeState.DEACTIVATING,
            StakePolicy.stateOf(deactivated!!, rpc.epochInfo().epoch),
        )

        // Withdraw leg: only meaningful when epochs advance
        // inside a test's patience (small-epoch validator).
        val slotsInEpoch = rpc.epochInfo().slotsInEpoch
        assumeTrue(
            "withdraw leg needs a small-epoch validator (slotsInEpoch=$slotsInEpoch); " +
                "restart with --slots-per-epoch 128 to cover it",
            slotsInEpoch < 432_000L,
        )
        val deactivationEpoch = deactivated!!.deactivationEpoch!!
        var cooled = false
        repeat(60) {
            if (!cooled) {
                Thread.sleep(4000)
                cooled = rpc.epochInfo().epoch > deactivationEpoch
            }
        }
        assertTrue("epoch did not advance past deactivation", cooled)

        // The withdrawable amount is whatever the stake program's
        // stake-history accounting has released — NOT the balance.
        // (The pre-fix rule offered the full balance at exactly this
        // point and the program refused it with InsufficientFunds:
        // one epoch after deactivation, most of the delegation is
        // still cooling down.) Compute it through the production
        // policy from fresh reads, the way the ViewModel does.
        var current = rpc.stakeAccounts(owner).first { it.address == stakeAddress }
        val nowEpoch = rpc.epochInfo().epoch
        val history = checkNotNull(rpc.stakeHistory()) { "stake history sysvar unreadable" }
        val rateEpoch = rpc.newWarmupCooldownRateEpoch()
        val firstWithdraw = checkNotNull(
            StakePolicy.withdrawableLamports(current, nowEpoch, history, rateEpoch),
        ) { "withdrawable amount unknown at deactivation+1" }
        assertTrue(
            "first cooldown epoch must release something: withdrawable=$firstWithdraw",
            firstWithdraw > 0L,
        )
        assertTrue(
            "first cooldown epoch must NOT release the full balance on this " +
                "validator (the pre-fix failure): withdrawable=$firstWithdraw " +
                "of ${current.lamports}",
            firstWithdraw < current.lamports,
        )
        // The history-aware state agrees: still DEACTIVATING.
        val activation = checkNotNull(
            StakePolicy.activation(current, nowEpoch, history, rateEpoch),
        ) { "activation picture unavailable" }
        assertEquals(StakeState.DEACTIVATING, StakePolicy.stateOf(current, activation))
        assertTrue(
            "some stake must still be cooling: effective=${activation.effective}",
            activation.effective > 0L,
        )

        // Negative proof: the OLD full-balance amount is refused.
        // Asserted through simulation — the same gate the production
        // withdraw flow uses — so no failed transaction lands. A
        // refusal caused only by EpochRewardsActive (StakeError 16)
        // is waited out and re-simulated, so the refusal observed
        // here is the stake-history one, not the rewards window.
        var fullSimulation = simulateFullWithdraw(ownerBytes, stakePubkey, current.lamports)
        var simAttempts = 0
        while (
            (fullSimulation.error?.contains("\"Custom\":16") == true ||
                fullSimulation.logs.any { it.contains("custom program error: 0x10") }) &&
            simAttempts < 15
        ) {
            simAttempts++
            Thread.sleep(10_000)
            fullSimulation = simulateFullWithdraw(ownerBytes, stakePubkey, current.lamports)
        }
        assertTrue(
            "full-balance withdraw must be refused at deactivation+1, " +
                "simulation error was: ${fullSimulation.error}",
            fullSimulation.error != null,
        )

        // Positive proof: exactly the computed amount succeeds,
        // moves exactly that many lamports (owner delta = amount
        // minus the one-signature fee), and the account survives
        // with the remainder still locked.
        val ownerBefore = rpc.balanceLamports(owner)
        val accountBefore = current.lamports
        simulateThenSendWithdraw(owner, ownerSeed, stakePubkey, firstWithdraw)
        var totalWithdrawn = firstWithdraw
        var afterFirst = rpc.stakeAccounts(owner).firstOrNull { it.address == stakeAddress }
        repeat(15) {
            if (afterFirst?.lamports != accountBefore - firstWithdraw) {
                Thread.sleep(1500)
                afterFirst = rpc.stakeAccounts(owner).firstOrNull { it.address == stakeAddress }
            }
        }
        assertTrue("stake account must survive a partial withdraw", afterFirst != null)
        assertEquals(accountBefore - firstWithdraw, afterFirst!!.lamports)
        assertEquals(
            "owner gains the withdrawn amount minus one fee",
            BigInteger.valueOf(firstWithdraw - 5_000L),
            rpc.balanceLamports(owner) - ownerBefore,
        )
        val remainderWithdrawable = checkNotNull(
            StakePolicy.withdrawableLamports(
                afterFirst!!, rpc.epochInfo().epoch,
                checkNotNull(rpc.stakeHistory()) { "stake history unreadable" },
                rpc.newWarmupCooldownRateEpoch(),
            ),
        ) { "withdrawable unknown after partial withdraw" }
        assertTrue(
            "the remainder must stay locked after the partial withdraw: " +
                "withdrawable=$remainderWithdrawable of ${afterFirst!!.lamports}",
            remainderWithdrawable < afterFirst!!.lamports,
        )

        // Drain: at each new epoch more unlocks. Withdraw whatever
        // the policy computes (always simulation-gated) until the
        // final full-balance withdraw closes the account.
        var closed = false
        var rounds = 0
        while (!closed && rounds < 60) {
            rounds++
            val acct = rpc.stakeAccounts(owner).firstOrNull { it.address == stakeAddress }
            if (acct == null) {
                closed = true
                break
            }
            val hist = rpc.stakeHistory()
            val amount = if (hist != null) {
                StakePolicy.withdrawableLamports(
                    acct, rpc.epochInfo().epoch, hist, rpc.newWarmupCooldownRateEpoch(),
                )
            } else {
                null
            }
            var waitForNextEpoch = amount == null || amount <= 0L
            if (amount != null && amount > 0L) {
                simulateThenSendWithdraw(owner, ownerSeed, stakePubkey, amount)
                totalWithdrawn += amount
                if (amount >= acct.lamports) {
                    var gone = false
                    repeat(15) {
                        if (!gone) {
                            Thread.sleep(1500)
                            gone = rpc.stakeAccounts(owner)
                                .none { it.address == stakeAddress }
                        }
                    }
                    assertTrue("closing withdraw must close the account", gone)
                    closed = true
                } else {
                    // A partial withdraw takes everything this epoch
                    // released; more can only unlock at the next
                    // epoch boundary.
                    waitForNextEpoch = true
                }
            }
            if (!closed && waitForNextEpoch) {
                val epochAtWait = rpc.epochInfo().epoch
                var advanced = false
                repeat(30) {
                    if (!advanced) {
                        Thread.sleep(4000)
                        advanced = rpc.epochInfo().epoch > epochAtWait
                    }
                }
                assertTrue("epoch stopped advancing during drain", advanced)
            }
        }
        assertTrue("stake account never fully cooled and closed", closed)
        assertTrue(
            "everything staked (+ rent) must come back: withdrawn=$totalWithdrawn",
            totalWithdrawn >= stakeAmount,
        )
    }
}
