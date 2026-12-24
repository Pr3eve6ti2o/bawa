package com.bawa.wallet.nonevm

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigInteger

/**
 * Native SOL staking (G23) on the Solana stake program:
 * instruction builders, stake-account and vote-account parsing,
 * and the pure policies the UI is built on — the itemised MAX
 * formula, validator ordering, epoch-timing estimates and stake
 * state derivation.
 *
 * House rules (from the staking research, adopted as Muse's
 * design decisions): NO numerical APY is shown anywhere — there
 * is no validated keyless trailing-net feed, so the UI says
 * rewards vary by validator instead of borrowing a headline
 * number; the validator picker has NO preselection (a default
 * would imply an endorsement we cannot justify); rent is always
 * labelled a refundable deposit, never a fee; exit is two
 * explicit transactions (deactivate, then withdraw after the
 * cooldown), never auto-chained.
 */
object StakeInstructions {
    /** Stake accounts are always 200 bytes. */
    const val STAKE_ACCOUNT_SPACE = 200L

    val STAKE_CONFIG: ByteArray = Base58.decode("StakeConfig11111111111111111111111111111111")

    /** System createAccount: fund [newAccount] with [lamports] and assign it to [ownerProgram]. */
    fun createAccount(
        payer: ByteArray,
        newAccount: ByteArray,
        lamports: Long,
        space: Long,
        ownerProgram: ByteArray,
    ): SolanaInstruction = SolanaInstruction(
        programId = SolanaPrograms.SYSTEM,
        accounts = listOf(
            AccountMeta(payer, isSigner = true, isWritable = true),
            AccountMeta(newAccount, isSigner = true, isWritable = true),
        ),
        data = LeWriter.u32(0) + LeWriter.u64(lamports) + LeWriter.u64(space) + ownerProgram,
    )

    /** Stake Initialize with both authorities = [authority] and no lockup. */
    fun initialize(stakeAccount: ByteArray, authority: ByteArray): SolanaInstruction =
        SolanaInstruction(
            programId = SolanaPrograms.STAKE,
            accounts = listOf(
                AccountMeta(stakeAccount, isSigner = false, isWritable = true),
                AccountMeta(SolanaPrograms.SYSVAR_RENT, isSigner = false, isWritable = false),
            ),
            // index 0 ‖ staker ‖ withdrawer ‖ lockup(ts=0, epoch=0, custodian=default)
            data = LeWriter.u32(0) + authority + authority +
                LeWriter.i64(0) + LeWriter.u64(0) + ByteArray(32),
        )

    /** Stake Delegate [stakeAccount] to the validator whose vote account is [voteAccount]. */
    fun delegate(stakeAccount: ByteArray, voteAccount: ByteArray, authority: ByteArray): SolanaInstruction =
        SolanaInstruction(
            programId = SolanaPrograms.STAKE,
            accounts = listOf(
                AccountMeta(stakeAccount, isSigner = false, isWritable = true),
                AccountMeta(voteAccount, isSigner = false, isWritable = false),
                AccountMeta(SolanaPrograms.SYSVAR_CLOCK, isSigner = false, isWritable = false),
                AccountMeta(SolanaPrograms.SYSVAR_STAKE_HISTORY, isSigner = false, isWritable = false),
                AccountMeta(STAKE_CONFIG, isSigner = false, isWritable = false),
                AccountMeta(authority, isSigner = true, isWritable = false),
            ),
            data = LeWriter.u32(2),
        )

    /** Stake Deactivate — begins the cooldown; a separate Withdraw follows it. */
    fun deactivate(stakeAccount: ByteArray, authority: ByteArray): SolanaInstruction =
        SolanaInstruction(
            programId = SolanaPrograms.STAKE,
            accounts = listOf(
                AccountMeta(stakeAccount, isSigner = false, isWritable = true),
                AccountMeta(SolanaPrograms.SYSVAR_CLOCK, isSigner = false, isWritable = false),
                AccountMeta(authority, isSigner = true, isWritable = false),
            ),
            data = LeWriter.u32(5),
        )

    /** Stake Withdraw [lamports] (the full balance incl. rent, for a fully inactive account). */
    fun withdraw(
        stakeAccount: ByteArray,
        destination: ByteArray,
        authority: ByteArray,
        lamports: Long,
    ): SolanaInstruction = SolanaInstruction(
        programId = SolanaPrograms.STAKE,
        accounts = listOf(
            AccountMeta(stakeAccount, isSigner = false, isWritable = true),
            AccountMeta(destination, isSigner = false, isWritable = true),
            AccountMeta(SolanaPrograms.SYSVAR_CLOCK, isSigner = false, isWritable = false),
            AccountMeta(SolanaPrograms.SYSVAR_STAKE_HISTORY, isSigner = false, isWritable = false),
            AccountMeta(authority, isSigner = true, isWritable = false),
        ),
        data = LeWriter.u32(4) + LeWriter.u64(lamports),
    )
}

/** One stake account, parsed from a jsonParsed account read. */
data class StakeAccountInfo(
    val address: String,
    /** Total lamports in the account (stake + rent reserve). */
    val lamports: Long,
    val rentExemptReserve: Long,
    val staker: String,
    val withdrawer: String,
    val lockupEpoch: Long,
    val lockupUnixTimestamp: Long,
    /** Null when the account is initialized but never delegated. */
    val voter: String?,
    /** Delegated stake in lamports (excludes the rent reserve). */
    val delegatedStake: Long,
    val activationEpoch: Long?,
    /** u64 max (or null) when not deactivating. */
    val deactivationEpoch: Long?,
)

enum class StakeState { INACTIVE, ACTIVATING, ACTIVE, DEACTIVATING }

object StakePolicy {
    /** Lamports kept liquid at stake creation for the future exit fee (0.001 SOL). */
    const val EXIT_BUFFER_LAMPORTS = 1_000_000L

    const val U64_MAX_TEXT = "18446744073709551615"

    /**
     * The itemised MAX: balance − network fee − stake-account
     * rent − exit buffer. Any unknown cost blocks staking
     * entirely (null) — costs are never estimated.
     */
    fun maxStakeableLamports(balance: Long, feeLamports: Long?, rentLamports: Long?): Long? {
        if (feeLamports == null || rentLamports == null) return null
        val max = balance - feeLamports - rentLamports - EXIT_BUFFER_LAMPORTS
        return maxOf(0L, max)
    }

    /** Pure parse of one jsonParsed stake account (getAccountInfo / getProgramAccounts shape). */
    fun parseStakeAccount(pubkey: String, account: JsonElement): StakeAccountInfo? = runCatching {
        val obj = account.jsonObject
        val lamports = obj["lamports"]?.jsonPrimitive?.content?.toLongOrNull() ?: return null
        val info = obj["data"]?.jsonObject?.get("parsed")?.jsonObject
            ?.get("info")?.jsonObject ?: return null
        val meta = info["meta"]?.jsonObject ?: return null
        val authorized = meta["authorized"]?.jsonObject
        val lockup = meta["lockup"]?.jsonObject
        val delegation = info["stake"]?.jsonObject?.get("delegation")?.jsonObject
        StakeAccountInfo(
            address = pubkey,
            lamports = lamports,
            rentExemptReserve = meta["rentExemptReserve"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L,
            staker = authorized?.get("staker")?.jsonPrimitive?.content ?: return null,
            withdrawer = authorized?.get("withdrawer")?.jsonPrimitive?.content ?: return null,
            lockupEpoch = lockup?.get("epoch")?.jsonPrimitive?.content?.toLongOrNull() ?: 0L,
            lockupUnixTimestamp = lockup?.get("unixTimestamp")?.jsonPrimitive?.content?.toLongOrNull() ?: 0L,
            voter = delegation?.get("voter")?.jsonPrimitive?.content,
            delegatedStake = delegation?.get("stake")?.jsonPrimitive?.content?.toLongOrNull() ?: 0L,
            activationEpoch = delegation?.get("activationEpoch")?.jsonPrimitive?.content?.toLongOrNull(),
            deactivationEpoch = delegation?.get("deactivationEpoch")?.jsonPrimitive?.content
                ?.let { text -> if (text == U64_MAX_TEXT) null else text.toLongOrNull() },
        )
    }.getOrNull()

    /**
     * Coarse state from epoch fields alone. Kept as the fallback for
     * when the stake-history read is unavailable; wherever the
     * history IS available, the [StakeActivation]-based [stateOf]
     * and [withdrawableLamports] govern — this epoch-only rule calls
     * a deactivated account INACTIVE one epoch after deactivation
     * even while most of its stake is still cooling down, which is
     * exactly the gap the history-aware path fixes.
     */
    fun stateOf(info: StakeAccountInfo, currentEpoch: Long): StakeState {
        if (info.voter == null || info.activationEpoch == null) return StakeState.INACTIVE
        val deactivation = info.deactivationEpoch
        if (deactivation != null) {
            return if (currentEpoch > deactivation) StakeState.INACTIVE else StakeState.DEACTIVATING
        }
        return if (info.activationEpoch >= currentEpoch) StakeState.ACTIVATING else StakeState.ACTIVE
    }

    /**
     * The account's activation picture at [currentEpoch] under the
     * stake program's own accounting, or null when the picture
     * cannot be computed (a delegated account whose activation epoch
     * the parser could not read — never one of ours; fail closed).
     * An account that was never delegated is fully inactive.
     */
    fun activation(
        info: StakeAccountInfo,
        currentEpoch: Long,
        history: Map<Long, StakeHistoryEntry>,
        newRateActivationEpoch: Long?,
    ): StakeActivation? {
        if (info.voter == null) return StakeActivation(0, 0, 0, 0)
        val activationEpoch = info.activationEpoch ?: return null
        return StakeActivationPolicy.activation(
            delegatedStake = info.delegatedStake,
            activationEpoch = activationEpoch,
            deactivationEpoch = info.deactivationEpoch,
            targetEpoch = currentEpoch,
            history = history,
            newRateActivationEpoch = newRateActivationEpoch,
        )
    }

    /**
     * Display state derived from the program's accounting instead of
     * the bare epoch comparison in [stateOf]: a deactivated account
     * is DEACTIVATING for exactly as long as some of its stake still
     * counts as effective, and INACTIVE only once none does — which
     * is also the moment the full balance becomes withdrawable.
     */
    fun stateOf(info: StakeAccountInfo, activation: StakeActivation): StakeState = when {
        info.voter == null -> StakeState.INACTIVE
        info.deactivationEpoch != null ->
            if (activation.effective == 0L) StakeState.INACTIVE else StakeState.DEACTIVATING
        activation.activating > 0 -> StakeState.ACTIVATING
        else -> StakeState.ACTIVE
    }

    /**
     * The exact lamports a Withdraw instruction may take right now,
     * implementing `process_withdraw`'s rule:
     *
     *  - the program counts `staked = activation.effective` (for a
     *    not-yet-deactivated account, the full delegation) plus the
     *    rent-exempt reserve as untouchable;
     *  - a partial withdraw must satisfy
     *    `amount + staked + reserve <= balance`;
     *  - a full-balance withdraw (which closes the account, rent
     *    included) is allowed ONLY when nothing counts as staked.
     *
     * So: nothing staked → the full balance; otherwise
     * `balance − effective − reserve`, floored at 0. Null when the
     * activation picture is unavailable — an unknown amount is never
     * offered. (The ViewModel additionally gates the final amount
     * behind an exact simulation of the withdraw transaction.)
     */
    fun withdrawableLamports(
        info: StakeAccountInfo,
        currentEpoch: Long,
        history: Map<Long, StakeHistoryEntry>,
        newRateActivationEpoch: Long?,
    ): Long? {
        if (info.voter == null) return info.lamports
        val activation = activation(info, currentEpoch, history, newRateActivationEpoch)
            ?: return null
        val staked = if (info.deactivationEpoch == null ||
            currentEpoch < info.deactivationEpoch
        ) {
            // Not (yet) deactivated: the program exposes the full
            // delegation as staked (warmup can only add to it).
            info.delegatedStake
        } else {
            activation.effective
        }
        if (staked == 0L) return info.lamports
        return maxOf(0L, info.lamports - staked - info.rentExemptReserve)
    }

    /** A locked stake account (lockup in force) cannot be withdrawn or deactivated by us. */
    fun isLocked(info: StakeAccountInfo, nowUnixSeconds: Long, currentEpoch: Long): Boolean =
        (info.lockupUnixTimestamp > nowUnixSeconds) || (info.lockupEpoch > currentEpoch)
}

/**
 * One entry of the StakeHistory sysvar: cluster-wide stake totals
 * for one epoch, as the stake program itself reads them. The entry
 * for epoch E is written at the start of epoch E+1 and describes the
 * network's delegations as they stood during epoch E.
 */
data class StakeHistoryEntry(
    val effective: Long,
    val activating: Long,
    val deactivating: Long,
)

/**
 * The stake program's warmup/cooldown accounting, mirrored from the
 * program source (solana-program/stake `Delegation` +
 * solana-sdk `stake_history` / `feature_set`).
 *
 * Warming up and cooling down are the same walk in opposite
 * directions: in each epoch, the amount of stake that changes state
 * cluster-wide is capped at [rate] x the cluster's effective stake
 * for that epoch, and each delegation takes its pro-rata share of
 * that cap (its remaining amount / the cluster's total in the same
 * state), with at least 1 lamport of progress per epoch. The rate is
 * 25% for epochs before the `reduce_stake_warmup_cooldown` feature
 * activated and 9% from that epoch on — the feature's activation
 * epoch is read from chain state, never assumed.
 *
 * This is the accounting the Withdraw instruction enforces: it is
 * why "deactivation epoch has passed" does NOT mean "withdrawable".
 */
object StakeHistoryPolicy {
    const val MAX_ENTRIES = 512
    const val DEFAULT_RATE = 0.25
    const val NEW_RATE = 0.09

    /** The feature account whose activation switched the rate. */
    const val NEW_RATE_FEATURE_B58 = "GwtDQBghCTBgmX2cpEGNPxTEBUTQRaDMGTr5qychdGMj"

    fun rateForEpoch(epoch: Long, newRateActivationEpoch: Long?): Double =
        if (newRateActivationEpoch != null && epoch >= newRateActivationEpoch) {
            NEW_RATE
        } else {
            DEFAULT_RATE
        }

    /**
     * Parses the StakeHistory sysvar account bytes: a bincode
     * `Vec<(epoch, entry)>` — u64 LE entry count, then per entry
     * epoch/effective/activating/deactivating as u64 LE (32 bytes).
     * Null on any inconsistency; a truncated or absurd sysvar must
     * never be guessed from.
     */
    fun parseSysvar(data: ByteArray): Map<Long, StakeHistoryEntry>? {
        if (data.size < 8) return null
        fun u64(offset: Int): Long {
            var value = 0L
            for (i in 0 until 8) {
                value = value or ((data[offset + i].toLong() and 0xFF) shl (8 * i))
            }
            return value
        }
        val count = u64(0)
        if (count < 0 || count > MAX_ENTRIES) return null
        if (data.size < 8 + count * 32) return null
        val out = LinkedHashMap<Long, StakeHistoryEntry>()
        var offset = 8
        repeat(count.toInt()) {
            out[u64(offset)] = StakeHistoryEntry(
                effective = u64(offset + 8),
                activating = u64(offset + 16),
                deactivating = u64(offset + 24),
            )
            offset += 32
        }
        return out
    }

    /**
     * Parses the feature account that switched the warmup/cooldown
     * rate: bincode `Feature { activated_at: Option<Slot> }` — one
     * tag byte (0 = not activated, 1 = activated) then the 8-byte LE
     * activation slot. Returns the activation slot, or null when the
     * feature is not active (account missing or not yet activated).
     * Malformed data is a read failure (throws), never "inactive".
     */
    fun parseFeatureActivationSlot(data: ByteArray?): Long? {
        if (data == null) return null
        if (data.isEmpty()) throw IllegalStateException("empty feature account data")
        return when (data[0].toInt()) {
            0 -> null
            1 -> {
                if (data.size < 9) {
                    throw IllegalStateException("truncated feature account data")
                }
                var slot = 0L
                for (i in 0 until 8) {
                    slot = slot or ((data[1 + i].toLong() and 0xFF) shl (8 * i))
                }
                slot
            }
            else -> throw IllegalStateException("unknown feature account tag ${data[0]}")
        }
    }
}

/**
 * How one delegation's stake is distributed at one epoch, in the
 * stake program's own terms. [effective] is the only part the
 * program still counts as staked — and therefore the only part a
 * Withdraw cannot touch (beyond the rent reserve).
 */
data class StakeActivation(
    /** Still-active stake: earns rewards, NOT withdrawable. */
    val effective: Long,
    /** Warming up: NOT withdrawable. */
    val activating: Long,
    /** Cooling down but not yet released: NOT withdrawable. */
    val deactivating: Long,
    /** Released (or never-activated) stake: withdrawable. */
    val inactive: Long,
)

/**
 * A faithful port of the stake program's
 * `Delegation::stake_activating_and_deactivating` (the float
 * accounting Agave 2.x enforces in `process_withdraw`). The walks
 * mirror the source loop for loop, including its fallbacks: a
 * missing history entry at the activation epoch means "assume fully
 * effective", and a missing entry at the deactivation epoch means
 * "assume fully deactivated" — those are the program's own rules,
 * applied to data read from the sysvar, not guesses of ours.
 */
object StakeActivationPolicy {

    fun activation(
        delegatedStake: Long,
        activationEpoch: Long,
        deactivationEpoch: Long?,
        targetEpoch: Long,
        history: Map<Long, StakeHistoryEntry>,
        newRateActivationEpoch: Long?,
    ): StakeActivation {
        val (effective, activating) = stakeAndActivating(
            delegatedStake, activationEpoch, deactivationEpoch,
            targetEpoch, history, newRateActivationEpoch,
        )
        return when {
            deactivationEpoch == null || targetEpoch < deactivationEpoch ->
                StakeActivation(
                    effective = effective,
                    activating = activating,
                    deactivating = 0,
                    inactive = delegatedStake - effective - activating,
                )
            targetEpoch == deactivationEpoch ->
                // Can only deactivate what's activated: the whole
                // effective part counts as deactivating this epoch;
                // the never-activated remainder is already inactive.
                StakeActivation(
                    effective = effective,
                    activating = 0,
                    deactivating = effective,
                    inactive = delegatedStake - effective,
                )
            else -> {
                val deactivation = checkNotNull(deactivationEpoch)
                val start = history[deactivation]
                    // The program's rule: no entry at the deactivation
                    // epoch means the stake reads as fully deactivated.
                    ?: return StakeActivation(0, 0, 0, delegatedStake)
                val remaining = cooldownRemaining(
                    effective, deactivation, start, targetEpoch,
                    history, newRateActivationEpoch,
                )
                StakeActivation(
                    effective = remaining,
                    activating = 0,
                    deactivating = remaining,
                    inactive = delegatedStake - remaining,
                )
            }
        }
    }

    /** (effective, activating) — the warmup walk. */
    private fun stakeAndActivating(
        delegatedStake: Long,
        activationEpoch: Long,
        deactivationEpoch: Long?,
        targetEpoch: Long,
        history: Map<Long, StakeHistoryEntry>,
        newRateActivationEpoch: Long?,
    ): Pair<Long, Long> {
        // Bootstrap stake is fully effective by definition. (Our own
        // accounts are never bootstrap stakes — their activation
        // epoch is a real epoch — so this branch only keeps the
        // program's rule complete.)
        if (activationEpoch == Long.MAX_VALUE) return delegatedStake to 0L
        // Activated but instantly deactivated.
        if (deactivationEpoch != null && activationEpoch == deactivationEpoch) {
            return 0L to 0L
        }
        if (targetEpoch == activationEpoch) return 0L to delegatedStake
        if (targetEpoch < activationEpoch) return 0L to 0L
        var prevEpoch = activationEpoch
        var prevCluster = history[activationEpoch]
            // No entry for the activation epoch: the program assumes
            // the stake warmed up in full.
            ?: return delegatedStake to 0L
        var currentEffective = 0L
        while (true) {
            val currentEpoch = prevEpoch + 1
            if (prevCluster.activating == 0L) break
            val remaining = delegatedStake - currentEffective
            val weight = remaining.toDouble() / prevCluster.activating.toDouble()
            val newlyEffectiveCluster =
                prevCluster.effective.toDouble() *
                    StakeHistoryPolicy.rateForEpoch(currentEpoch, newRateActivationEpoch)
            // The program truncates the f64 product to u64 and clamps
            // progress to at least 1 lamport per epoch.
            val newlyEffective = maxOf((weight * newlyEffectiveCluster).toLong(), 1L)
            currentEffective += newlyEffective
            if (currentEffective >= delegatedStake) {
                currentEffective = delegatedStake
                break
            }
            if (currentEpoch >= targetEpoch ||
                (deactivationEpoch != null && currentEpoch >= deactivationEpoch)
            ) {
                break
            }
            val next = history[currentEpoch] ?: break
            prevEpoch = currentEpoch
            prevCluster = next
        }
        return currentEffective to (delegatedStake - currentEffective)
    }

    /** The still-effective remainder after the cooldown walk. */
    private fun cooldownRemaining(
        effectiveAtDeactivation: Long,
        deactivationEpoch: Long,
        deactivationEntry: StakeHistoryEntry,
        targetEpoch: Long,
        history: Map<Long, StakeHistoryEntry>,
        newRateActivationEpoch: Long?,
    ): Long {
        var prevEpoch = deactivationEpoch
        var prevCluster = deactivationEntry
        var currentEffective = effectiveAtDeactivation
        while (true) {
            val currentEpoch = prevEpoch + 1
            if (prevCluster.deactivating == 0L) break
            val weight = currentEffective.toDouble() / prevCluster.deactivating.toDouble()
            val newlyNotEffectiveCluster =
                prevCluster.effective.toDouble() *
                    StakeHistoryPolicy.rateForEpoch(currentEpoch, newRateActivationEpoch)
            val newlyNotEffective = maxOf((weight * newlyNotEffectiveCluster).toLong(), 1L)
            currentEffective = maxOf(0L, currentEffective - newlyNotEffective)
            if (currentEffective == 0L) break
            if (currentEpoch >= targetEpoch) break
            val next = history[currentEpoch] ?: break
            prevEpoch = currentEpoch
            prevCluster = next
        }
        return currentEffective
    }
}

/** One validator from getVoteAccounts. Names are NOT available keylessly — vote key only. */
data class ValidatorInfo(
    val votePubkey: String,
    val nodePubkey: String,
    val commissionPercent: Int,
    val activatedStake: BigInteger,
    val delinquent: Boolean,
)

object ValidatorPolicy {
    /** Pure parse of a getVoteAccounts result (current + delinquent lists). */
    fun parseVoteAccounts(result: JsonElement): List<ValidatorInfo> {
        val root = result.jsonObject
        fun parseList(key: String, delinquent: Boolean): List<ValidatorInfo> =
            root[key]?.jsonArray?.mapNotNull { entry ->
                runCatching {
                    val obj = entry.jsonObject
                    ValidatorInfo(
                        votePubkey = obj["votePubkey"]?.jsonPrimitive?.content ?: return@mapNotNull null,
                        nodePubkey = obj["nodePubkey"]?.jsonPrimitive?.content ?: "",
                        commissionPercent = obj["commission"]?.jsonPrimitive?.content?.toIntOrNull()
                            ?: return@mapNotNull null,
                        activatedStake = obj["activatedStake"]?.jsonPrimitive?.content
                            ?.toBigIntegerOrNull() ?: BigInteger.ZERO,
                        delinquent = delinquent,
                    )
                }.getOrNull()
            } ?: emptyList()
        return parseList("current", false) + parseList("delinquent", true)
    }

    /**
     * Picker order: current before delinquent, commission
     * ascending, active stake descending, vote key as the final
     * tie-break. NO entry is preselected anywhere in the UI.
     */
    fun pickerOrder(validators: List<ValidatorInfo>): List<ValidatorInfo> =
        validators.sortedWith(
            compareBy<ValidatorInfo> { it.delinquent }
                .thenBy { it.commissionPercent }
                .thenByDescending { it.activatedStake }
                .thenBy { it.votePubkey },
        )

    fun search(validators: List<ValidatorInfo>, query: String): List<ValidatorInfo> {
        val needle = query.trim()
        if (needle.isEmpty()) return validators
        return validators.filter {
            it.votePubkey.contains(needle, ignoreCase = true) ||
                it.nodePubkey.contains(needle, ignoreCase = true)
        }
    }
}

/**
 * Epoch timing as ranges, never date promises: day estimates are
 * computed from the median seconds-per-slot over recent
 * performance samples (0.4 s/slot fallback) and always phrased
 * "about". Null when no epoch data exists at all.
 */
object EpochTimingPolicy {
    const val FALLBACK_SECONDS_PER_SLOT = 0.4

    fun medianSecondsPerSlot(samples: List<Pair<Int, Int>>): Double {
        // samples: (numSlots, samplePeriodSecs)
        val rates = samples.filter { it.first > 0 && it.second > 0 }
            .map { it.second.toDouble() / it.first }
            .sorted()
        if (rates.isEmpty()) return FALLBACK_SECONDS_PER_SLOT
        val mid = rates.size / 2
        return if (rates.size % 2 == 1) rates[mid] else (rates[mid - 1] + rates[mid]) / 2.0
    }

    /** Days for [slots] at [secondsPerSlot], rounded UP to a tenth — estimates err long. */
    fun daysForSlots(slots: Long, secondsPerSlot: Double): Double {
        val days = slots * secondsPerSlot / 86_400.0
        return kotlin.math.ceil(days * 10) / 10.0
    }

    fun formatDays(days: Double): String =
        if (days == kotlin.math.floor(days)) "about ${days.toInt()} days"
        else "about $days days"
}
