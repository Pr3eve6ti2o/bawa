package com.bawa.wallet.ui.screens

import com.bawa.wallet.ui.theme.Spacing
import com.bawa.wallet.ui.theme.asMono

import com.bawa.wallet.ui.theme.SizeTokens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import com.bawa.wallet.R
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.send.TxFinalityPolicy
import com.bawa.wallet.send.TxFinalityState
import com.bawa.wallet.send.TxObservation
import com.bawa.wallet.ui.LocalAnimatorScale
import com.bawa.wallet.ui.Motion
import com.bawa.wallet.ui.WalletViewModel
import com.bawa.wallet.ui.icons.AppIcons
import com.bawa.wallet.ui.theme.successColor
import kotlinx.coroutines.delay
import java.math.BigInteger
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * G4 — the shared transaction result screen (GPT-03 §7). One
 * screen whose status changes in place as the wallet learns
 * more; Send, Swap and NFT transfer all end here. The status
 * comes from [TxFinalityPolicy] over real observations — a
 * broadcast acknowledgement shows PENDING with a clock, never
 * a checkmark; the check (animated once, static under reduced
 * motion) and the wallet mark appear only at CONFIRMED.
 *
 * Leaving the screen never cancels tracking: the hash was
 * recorded as pending at broadcast (notePendingHash), and the
 * Activity feed reconciles it from there. Polling here is a
 * presentation convenience with a bounded run; the state after
 * the cap is still honestly PENDING.
 */

/** Poll cadence and bound for the result screen's own reads. */
object TxResultPolling {
    const val POLL_MS = 3_000L
    const val MAX_POLLS = 40
}

/** "14:02:11 UTC" — the result screen's started-time format (GPT-03 §7: UTC). */
fun txStartedText(startedAtMillis: Long): String {
    val format = SimpleDateFormat("HH:mm:ss", Locale.US)
    format.timeZone = TimeZone.getTimeZone("UTC")
    return format.format(Date(startedAtMillis)) + " UTC"
}

/** W2-2: one node of the result screen's transaction-state stepper. */
enum class TxStepStatus { COMPLETE, CURRENT, UPCOMING, TERMINAL }

/** W2-2: one stepper node — a label from the six-state contract
 *  plus how that stage stands for the current state. */
data class TxStepPresentation(
    val labelRes: Int,
    val status: TxStepStatus,
)

/**
 * W2-2: the failure classes the finality state machine can
 * actually distinguish from a [TxObservation]. Guidance copy is
 * written per class — a class the observation does not support
 * is never claimed.
 */
enum class TxFailureClass {
    RECEIPT_FAILED, NOT_SUBMITTED, MISMATCHED, SUBMISSION_UNREACHABLE, UNKNOWN, NONE,
}

/** W2-2: designed guidance for a terminal/uncertain state. */
data class TxFailureGuidance(
    val failureClass: TxFailureClass,
    val headingRes: Int,
    val lines: List<TxGuidanceLine>,
)

/** SA-01 (batch 9): one guidance line — a string resource
 *  (with format args) or raw policy copy fed from outside
 *  this file (RevertedFeePolicy.LINE, still English-only
 *  policy copy for the policy slice). */
sealed interface TxGuidanceLine {
    data class Res(val res: Int, val args: List<Any> = emptyList()) : TxGuidanceLine
    data class Raw(val text: String) : TxGuidanceLine
}

/**
 * W2-2 — presentation of G4's six-state finality contract as a
 * stepper, plus per-class guidance. Pure mapping only: the
 * states, their order and their meanings are TxFinalityPolicy's
 * and are not reinterpreted here. The stepper's third node is
 * the outcome — "Confirmed" while the attempt can still settle,
 * replaced by the terminal branch ("Not verified" / "Failed")
 * once the state machine reaches one.
 */
object TxResultPresentation {

    fun steps(state: TxFinalityState): List<TxStepPresentation> = when (state) {
        TxFinalityState.SUBMITTING -> listOf(
            TxStepPresentation(R.string.result_broadcasting, TxStepStatus.CURRENT),
            TxStepPresentation(R.string.result_confirming, TxStepStatus.UPCOMING),
            TxStepPresentation(R.string.result_confirmed, TxStepStatus.UPCOMING),
        )
        TxFinalityState.CHECKING_SUBMISSION -> listOf(
            TxStepPresentation(R.string.result_broadcasting, TxStepStatus.CURRENT),
            TxStepPresentation(R.string.result_confirming, TxStepStatus.UPCOMING),
            TxStepPresentation(R.string.result_confirmed, TxStepStatus.UPCOMING),
        )
        TxFinalityState.PENDING -> listOf(
            TxStepPresentation(R.string.result_broadcasting, TxStepStatus.COMPLETE),
            TxStepPresentation(R.string.result_confirming, TxStepStatus.CURRENT),
            TxStepPresentation(R.string.result_confirmed, TxStepStatus.UPCOMING),
        )
        TxFinalityState.CONFIRMED -> listOf(
            TxStepPresentation(R.string.result_broadcasting, TxStepStatus.COMPLETE),
            TxStepPresentation(R.string.result_confirming, TxStepStatus.COMPLETE),
            TxStepPresentation(R.string.result_confirmed, TxStepStatus.COMPLETE),
        )
        TxFinalityState.NOT_VERIFIED -> listOf(
            TxStepPresentation(R.string.result_broadcasting, TxStepStatus.COMPLETE),
            TxStepPresentation(R.string.result_confirming, TxStepStatus.COMPLETE),
            TxStepPresentation(R.string.result_not_verified, TxStepStatus.TERMINAL),
        )
        TxFinalityState.FAILED -> listOf(
            TxStepPresentation(R.string.result_broadcasting, TxStepStatus.COMPLETE),
            TxStepPresentation(R.string.result_confirming, TxStepStatus.COMPLETE),
            TxStepPresentation(R.string.result_failed, TxStepStatus.TERMINAL),
        )
    }

    /** The failure class an observation supports, in the state
     *  machine's own precedence (proof of non-submission, then
     *  the receipt, then the reviewed-payment match, then the
     *  broadcast timeout). */
    fun failureClass(observation: TxObservation?): TxFailureClass = when {
        observation == null -> TxFailureClass.UNKNOWN
        observation.provenNotSubmitted -> TxFailureClass.NOT_SUBMITTED
        observation.receiptStatusOk == false -> TxFailureClass.RECEIPT_FAILED
        observation.receiptStatusOk == true && observation.paymentMatches == false ->
            TxFailureClass.MISMATCHED
        observation.broadcastTimedOut && observation.hash == null ->
            TxFailureClass.SUBMISSION_UNREACHABLE
        else -> TxFailureClass.NONE
    }

    /**
     * GP-B (§3.12): whether the result surface offers its one
     * retry action, "Review and try again". True only for a
     * FAILED state whose failure class PROVES the attempt
     * cannot settle — a failed receipt, or a proven
     * non-submission. Every other state gets none, by
     * construction: PENDING and CHECKING_SUBMISSION may still
     * settle, NOT_VERIFIED may have settled as something else,
     * and a FAILED the observation cannot classify might have
     * settled too — a retry in any of those could double-pay.
     * The action returns to the host flow's form with its
     * draft preserved; re-review always prepares fresh, so a
     * signed payload is never reused.
     */
    fun showsRetry(state: TxFinalityState, observation: TxObservation?): Boolean =
        state == TxFinalityState.FAILED && when (failureClass(observation)) {
            TxFailureClass.RECEIPT_FAILED, TxFailureClass.NOT_SUBMITTED -> true
            else -> false
        }

    /**
     * Guidance for the states that need more than a status word:
     * FAILED, NOT_VERIFIED and CHECKING_SUBMISSION. Every line is
     * factual about the class the observation supports; states
     * with nothing to explain return null.
     */
    fun guidance(
        state: TxFinalityState,
        observation: TxObservation?,
        networkName: String,
    ): TxFailureGuidance? = when (state) {
        TxFinalityState.FAILED -> when (failureClass(observation)) {
            TxFailureClass.RECEIPT_FAILED -> TxFailureGuidance(
                TxFailureClass.RECEIPT_FAILED,
                R.string.result_guidance_what_happened,
                listOf(
                    TxGuidanceLine.Res(R.string.result_guidance_receipt_failed),
                    // PR-6 (plan 4.2): the fee-charged fact,
                    // stated definitively and shared verbatim
                    // with the Activity detail — a failed
                    // receipt is chain proof the fee was taken,
                    // so the pre-PR-6 hedge ("a network fee can
                    // still be charged") understated the class.
                    TxGuidanceLine.Raw(com.bawa.wallet.history.RevertedFeePolicy.LINE),
                    TxGuidanceLine.Res(R.string.result_guidance_open_explorer_before_retry, listOf(networkName)),
                ),
            )
            TxFailureClass.NOT_SUBMITTED -> TxFailureGuidance(
                TxFailureClass.NOT_SUBMITTED,
                R.string.result_guidance_what_happened,
                listOf(
                    TxGuidanceLine.Res(R.string.result_guidance_not_submitted),
                    TxGuidanceLine.Res(R.string.result_guidance_check_details_try_again),
                ),
            )
            else -> TxFailureGuidance(
                TxFailureClass.UNKNOWN,
                R.string.result_guidance_what_to_check,
                listOf(
                    TxGuidanceLine.Res(R.string.result_guidance_open_explorer, listOf(networkName)),
                ),
            )
        }
        TxFinalityState.NOT_VERIFIED -> TxFailureGuidance(
            TxFailureClass.MISMATCHED,
            R.string.result_guidance_why_not_verified,
            listOf(
                TxGuidanceLine.Res(R.string.result_guidance_mismatched_receipt),
                TxGuidanceLine.Res(R.string.result_guidance_dont_send_again_compare),
            ),
        )
        TxFinalityState.CHECKING_SUBMISSION -> TxFailureGuidance(
            TxFailureClass.SUBMISSION_UNREACHABLE,
            R.string.result_guidance_what_to_check,
            listOf(
                TxGuidanceLine.Res(R.string.result_guidance_broadcast_timed_out, listOf(networkName)),
                TxGuidanceLine.Res(R.string.result_guidance_dont_send_again_wait),
            ),
        )
        else -> null
    }
}

/** The reviewed payment a chain hash is matched against. */
private data class ExpectedPayment(
    val to: String,
    val value: BigInteger,
    val dataHex: String,
)

@Composable
fun TxResultScreen(
    vm: WalletViewModel,
    chain: Chain,
    hash: String,
    amountLabel: String,
    amountText: String,
    recipientLabel: String,
    recipientText: String,
    feeText: String?,
    expectedTo: String,
    expectedValue: BigInteger,
    expectedDataHex: String,
    startedAtMillis: Long,
    onDone: () -> Unit,
    onAddNote: (() -> Unit)? = null,
    // GP-B (§3.12): the host flow's return-to-form for the
    // proven-failed retry. Defaulted null — hosts that pass
    // nothing render the pre-GP-B surface.
    onRetry: (() -> Unit)? = null,
    onConfirmed: () -> Unit = {},
    // W2C1 (Q2/Q4): sends and NFT transfers offer speed-up /
    // attempt-cancel while PENDING; swaps pass false (design §8).
    allowReplacement: Boolean = false,
    // RECHECK F3 (CORE-050/146): LI.FI's own status line for a
    // swap, from the ViewModel's poll. Null for sends/NFTs and
    // until LI.FI answers — the row is absent, never a guess.
    swapStatusText: String? = null,
    // Wave3 two-leg cross-chain result: destination facts +
    // LI.FI status object. Origin receipt alone never
    // renders complete (CrossResultPolicy).
    crossDestinationName: String? = null,
    crossMinText: String? = null,
    crossStatus: com.bawa.wallet.swap.LifiStatus.Status? = null,
    crossProvider: String =
        com.bawa.wallet.swap.SwapQuote.SOURCE_LIFI,
) {
    // W2C1: the screen tracks the intent, not one hash. A
    // replacement broadcast from here switches the tracked hash
    // to the new attempt; the poll also reads the rest of the
    // supersession chain and composes the intent's outcome
    // (ReplacementPolicy.compose) — TxFinalityPolicy itself
    // stays per-hash and untouched.
    var trackedHash by remember(hash) { mutableStateOf(hash) }
    var observation by remember(hash) { mutableStateOf(TxObservation(hash = hash)) }
    var presentation by remember(hash) {
        mutableStateOf(com.bawa.wallet.send.ReplacementPolicy.IntentPresentation.TRACK_OWN)
    }
    var winnerHash by remember(hash) { mutableStateOf<String?>(null) }
    var winnerObservation by remember(hash) { mutableStateOf<TxObservation?>(null) }
    var replacementKind by remember(hash) {
        mutableStateOf<com.bawa.wallet.send.ReplacementKind?>(null)
    }

    fun expectedFor(h: String): ExpectedPayment {
        val links = vm.supersedeLinks(chain.chainId)
        return if (
            com.bawa.wallet.send.SupersedeLinks.kindOf(links, h) ==
            com.bawa.wallet.send.ReplacementKind.CANCEL
        ) {
            ExpectedPayment(vm.address.value ?: "", BigInteger.ZERO, "0x")
        } else {
            ExpectedPayment(expectedTo, expectedValue, expectedDataHex)
        }
    }

    LaunchedEffect(trackedHash) {
        var current = observation
        var polls = 0
        var composed = com.bawa.wallet.send.ReplacementPolicy.IntentPresentation.TRACK_OWN
        while (composed == com.bawa.wallet.send.ReplacementPolicy.IntentPresentation.TRACK_OWN &&
            !TxFinalityPolicy.isTerminal(TxFinalityPolicy.decide(current)) &&
            polls < TxResultPolling.MAX_POLLS
        ) {
            delay(TxResultPolling.POLL_MS)
            val exp = expectedFor(trackedHash)
            current = vm.readTxFinality(chain, trackedHash, exp.to, exp.value, exp.dataHex)
            observation = current
            val links = vm.supersedeLinks(chain.chainId)
            if (links.isNotEmpty()) {
                val root = com.bawa.wallet.send.SupersedeLinks.rootOf(links, trackedHash)
                val chainHashes = com.bawa.wallet.send.SupersedeLinks.chainHashes(links, root)
                if (chainHashes.size > 1) {
                    val states = mutableMapOf<String, TxFinalityState>()
                    states[trackedHash.lowercase()] = TxFinalityPolicy.decide(current)
                    var winObs: TxObservation? = null
                    for (other in chainHashes) {
                        if (other.equals(trackedHash, ignoreCase = true)) continue
                        val otherExp = expectedFor(other)
                        val otherObs = vm.readTxFinality(
                            chain, other, otherExp.to, otherExp.value, otherExp.dataHex,
                        )
                        val otherState = TxFinalityPolicy.decide(otherObs)
                        states[other.lowercase()] = otherState
                        if (otherState == TxFinalityState.CONFIRMED) winObs = otherObs
                    }
                    val (pres, winner) = com.bawa.wallet.send.ReplacementPolicy
                        .compose(trackedHash, links, states)
                    if (pres != com.bawa.wallet.send.ReplacementPolicy.IntentPresentation.TRACK_OWN &&
                        winner != null
                    ) {
                        composed = pres
                        presentation = pres
                        winnerHash = winner
                        winnerObservation = if (winner.equals(trackedHash, ignoreCase = true)) {
                            current
                        } else {
                            winObs
                        }
                    }
                }
            }
            polls++
        }
    }

    replacementKind?.let { kind ->
        val links = vm.supersedeLinks(chain.chainId)
        val live = com.bawa.wallet.send.SupersedeLinks.liveAttempt(
            links,
            com.bawa.wallet.send.SupersedeLinks.rootOf(links, trackedHash),
        )
        ReplacementReviewScreen(
            vm = vm,
            chain = chain,
            originalHash = live,
            kind = kind,
            onBack = { replacementKind = null },
            onBroadcast = { newHash ->
                replacementKind = null
                presentation = com.bawa.wallet.send.ReplacementPolicy
                    .IntentPresentation.TRACK_OWN
                winnerHash = null
                winnerObservation = null
                observation = TxObservation(hash = newHash)
                trackedHash = newHash
            },
        )
        return
    }

    // SA-06: snapshot delegated state for smart-cast.
    val cancelledWinner = winnerHash
    if (presentation == com.bawa.wallet.send.ReplacementPolicy.IntentPresentation.CANCELLED &&
        cancelledWinner != null
    ) {
        ReplacementCancelledContent(
            winnerHash = cancelledWinner,
            networkText = chain.name,
            explorerUrl = chain.explorerBase.takeIf { it.isNotBlank() }
                ?.let { "$it/tx/$cancelledWinner" },
            onDone = onDone,
        )
        return
    }

    val effectiveObservation = winnerObservation ?: observation
    val state = TxFinalityPolicy.decide(effectiveObservation)
    LaunchedEffect(state) {
        if (state == TxFinalityState.CONFIRMED) onConfirmed()
    }
    // MK-1: the success chime — exactly once per CONFIRMED
    // transition (SuccessBeatPolicy), never on PENDING or
    // failure. The player lives and dies with this screen.
    val chimeContext = LocalContext.current
    val successChime = remember { com.bawa.wallet.ui.SuccessChime(chimeContext) }
    androidx.compose.runtime.DisposableEffect(successChime) {
        onDispose { successChime.release() }
    }
    var beatPrevious by remember(hash) { mutableStateOf<TxFinalityState?>(null) }
    // R4 (gap #8): the chime is toggleable in Appearance
    // (default on, shipped behaviour; device silent policy
    // still wins inside SuccessChime's audio usage).
    val successSound by vm.successSound.collectAsState()
    LaunchedEffect(state) {
        if (com.bawa.wallet.ui.SuccessBeatPolicy.shouldFire(beatPrevious, state) &&
            com.bawa.wallet.ui.FeedbackPolicy.shouldPlaySuccessSound(successSound)
        ) {
            successChime.play()
        }
        beatPrevious = state
    }
    val noticeText = if (
        presentation == com.bawa.wallet.send.ReplacementPolicy
            .IntentPresentation.ORIGINAL_FIRST
    ) {
        stringResource(
            when (
                com.bawa.wallet.send.SupersedeLinks.kindOf(
                    vm.supersedeLinks(chain.chainId), trackedHash,
                )
            ) {
                com.bawa.wallet.send.ReplacementKind.SPEED_UP ->
                    R.string.result_original_first_speed_up
                com.bawa.wallet.send.ReplacementKind.CANCEL ->
                    R.string.result_original_first_cancellation
                null -> R.string.result_original_first_replacement
            },
        )
    } else {
        null
    }
    TxResultContent(
        state = state,
        observation = effectiveObservation,
        confirmations = effectiveObservation.confirmations,
        amountLabel = amountLabel,
        amountText = amountText,
        recipientLabel = recipientLabel,
        recipientText = recipientText,
        networkText = chain.name,
        feeText = feeText,
        txHash = winnerHash ?: trackedHash,
        explorerUrl = chain.explorerBase.takeIf { it.isNotBlank() }
            ?.let { "$it/tx/${winnerHash ?: trackedHash}" },
        startedText = txStartedText(startedAtMillis),
        onDone = onDone,
        onAddNote = onAddNote,
        onRetry = onRetry,
        noticeText = noticeText,
        swapStatusText = swapStatusText,
        crossDestinationName = crossDestinationName,
        crossMinText = crossMinText,
        crossStatus = crossStatus,
        crossProvider = crossProvider,
        replacementActions = if (
            allowReplacement && state == TxFinalityState.PENDING &&
            presentation == com.bawa.wallet.send.ReplacementPolicy
                .IntentPresentation.TRACK_OWN
        ) {
            {
                HouseSecondaryButton(label = stringResource(R.string.result_speed_up), modifier = Modifier.fillMaxWidth(), testTag = "tx-result-speed-up", onClick = {
                        replacementKind = com.bawa.wallet.send.ReplacementKind.SPEED_UP
                    })
                Spacer(Modifier.height(Spacing.sm))
                HouseSecondaryButton(label = stringResource(R.string.result_attempt_cancel), modifier = Modifier.fillMaxWidth(), testTag = "tx-result-attempt-cancel", onClick = {
                        replacementKind = com.bawa.wallet.send.ReplacementKind.CANCEL
                    })
            }
        } else {
            null
        },
    )
}

/**
 * B13-02: the result card's recipient/hash take the house
 * address grammar (grouped chunks, mono) like review and
 * receive — AddressFormat names result surfaces explicitly.
 * A short or dotted value (a name, never an address) stays
 * verbatim: grouping is for machine strings only.
 */
internal fun resultMachineText(value: String): String =
    if (value.length >= 26 && !value.contains(' ') && !value.contains('.')) {
        com.bawa.wallet.ui.AddressFormat.grouped(value)
    } else {
        value
    }

@Composable
fun TxResultContent(
    state: TxFinalityState,
    confirmations: Long,
    observation: TxObservation? = null,
    amountLabel: String,
    amountText: String,
    recipientLabel: String,
    recipientText: String,
    networkText: String,
    feeText: String?,
    txHash: String?,
    explorerUrl: String?,
    startedText: String,
    onDone: () -> Unit,
    onAddNote: (() -> Unit)? = null,
    // GP-B (§3.12): return-to-form for the proven-failed
    // retry; rendered only when TxResultPresentation.showsRetry
    // proves the attempt cannot settle.
    onRetry: (() -> Unit)? = null,
    // W2C1: a composed-outcome notice under the supporting line
    // (the original confirmed first), and the speed-up /
    // attempt-cancel actions the screen offers while PENDING.
    noticeText: String? = null,
    replacementActions: (@Composable () -> Unit)? = null,
    swapStatusText: String? = null,
    crossDestinationName: String? = null,
    crossMinText: String? = null,
    crossStatus: com.bawa.wallet.swap.LifiStatus.Status? = null,
    crossProvider: String =
        com.bawa.wallet.swap.SwapQuote.SOURCE_LIFI,
) {
    val context = LocalContext.current
    val openExplorer = com.bawa.wallet.ui.rememberExplorerOpener()
    Column(
        modifier = Modifier.fillMaxSize().padding(Spacing.lg)
            .verticalScroll(rememberScrollState())
            .testTag("tx-result"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(Spacing.xl))
        val crossOrigin = when (state) {
            TxFinalityState.CONFIRMED ->
                com.bawa.wallet.swap.CrossResultPolicy.OriginLeg.CONFIRMED
            TxFinalityState.FAILED ->
                com.bawa.wallet.swap.CrossResultPolicy.OriginLeg.FAILED
            else -> com.bawa.wallet.swap.CrossResultPolicy.OriginLeg.PENDING
        }
        val crossPhase = crossDestinationName?.let {
            com.bawa.wallet.swap.CrossResultPolicy.phase(crossOrigin, crossStatus)
        }
        val crossDelivered = crossPhase ==
            com.bawa.wallet.swap.CrossResultPolicy.Phase.DESTINATION_CONFIRMED
        if (state == TxFinalityState.CONFIRMED &&
            (crossDestinationName == null || crossDelivered)
        ) {
            // MK-2: the animated wallet-mark moment at CONFIRMED
            // (entrance + idle bob; static under reduced motion).
            // VR-6 (visual redesign spec sections 2.4 and
            // 3.7): the beat sits on the hero gradient — the
            // gradient-backed medallion. CONFIRMED is the one
            // result state that gets the brand backing;
            // PENDING and FAILED compose no backing at all
            // and stay flat, exactly as shipped. The success
            // chime above is untouched: it is audio, fired by
            // SuccessBeatPolicy at this same transition, on
            // MK-1's timing as re-timed by MK-3.
            GradientBackedMascot(SizeTokens.EmptyArtSmall)
            Spacer(Modifier.height(Spacing.lg))
        }
        when {
            crossDestinationName != null && crossDelivered -> ConfirmedCheck()
            crossDestinationName != null -> StatusMedallion {
                // Wave27: status medallion glyph
                // explicit full ink.
                Icon(
                    AppIcons.Clock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(Spacing.xxl),
                )
            }
            state == TxFinalityState.CONFIRMED -> ConfirmedCheck()
            state == TxFinalityState.FAILED -> StatusMedallion {
                // Wave27: status medallion glyph
                // explicit full ink.
                Icon(
                    AppIcons.AlertOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(Spacing.xxl),
                )
            }
            else -> StatusMedallion {
                Icon(
                    // MK-4: the pending medallion takes the
                    // MK-3 set's Clock (was Material Schedule) —
                    // the same glyph Defense's history row wears.
                    AppIcons.Clock,
                    contentDescription = null,
                    // Wave27: status medallion glyph
                    // explicit full ink.
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(Spacing.xxl),
                )
            }
        }
        Spacer(Modifier.height(Spacing.lg))
        Text(
            crossDestinationName?.let { dest ->
                com.bawa.wallet.swap.CrossResultPolicy
                    .headline(crossOrigin, crossStatus, dest)
            } ?: TxFinalityPolicy.headline(state),
            // Makeover IV B5: verdict headline one step up.
// Wave25: explicit full ink.
            color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.testTag("tx-result-headline"),
        )
        Spacer(Modifier.height(Spacing.sm))
        Text(
            crossDestinationName?.let { dest ->
                com.bawa.wallet.swap.CrossResultPolicy
                    .supporting(crossOrigin, crossStatus, networkText, dest)
            } ?: TxFinalityPolicy.supportingLine(state, networkText),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        // Makeover IV B5: amount figure hero — the money
        // fact at a glance, facts card below keeps labels.
        Spacer(Modifier.height(Spacing.md))
        Text(
            amountText,
            // Wave13: hero step-down like Home/token price
            // (heroFigureStyle) — fixed headlineMedium broke
            // long amounts mid-figure at 320dp/font1.3.
// Wave25: explicit full ink.
            color = MaterialTheme.colorScheme.onSurface,
                        style = heroFigureStyle(amountText),
            // Wave20: result amount money uncapped.
            maxLines = Int.MAX_VALUE,
            textAlign = TextAlign.Center,
            modifier = Modifier.testTag("tx-result-amount-hero"),
        )
        if (state == TxFinalityState.PENDING && confirmations > 0) {
            Spacer(Modifier.height(Spacing.xs))
            Text(
                pluralStringResource(R.plurals.result_included_confirmations, confirmations.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), confirmations),
                // Wave13: confirmation count is a finality
                // fact — full ink, not grey small print.
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
        }
        // AUD-104: a caller-supplied failureReason line used
        // to render here — no production caller ever supplied
        // it (failure guidance is TxResultPresentation's
        // per-class panel below), so the parameter and this
        // branch were dead. Removed; the guidance panel is
        // the one failure surface.
        if (noticeText != null) {
            Spacer(Modifier.height(Spacing.xs))
            Text(
                noticeText,
// Wave25: explicit full ink.
                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("tx-result-notice"),
            )
        }
        Spacer(Modifier.height(Spacing.xl))
        TxStateStepper(state)
        val guidance = TxResultPresentation.guidance(state, observation, networkText)
        if (guidance != null) {
            Spacer(Modifier.height(Spacing.lg))
            TxGuidancePanel(guidance)
        }
        Spacer(Modifier.height(Spacing.xl))
        // B5: facts grouped in one card (B3 Tx-detail grammar).
        HouseGroupCard {
            // GPT-03 §7: the amount is the "Payment amount" only
            // once confirmed; before that it is what was
            // intended. Callers pass the unconfirmed label.
            // MK-1: the amount and the hash are money data — mono role.
            HouseInfoRow(
                if (state == TxFinalityState.CONFIRMED &&
                    (amountLabel == stringResource(R.string.send_intended_amount) ||
                        amountLabel == stringResource(R.string.swap_intended_amount))
                ) {
                    stringResource(R.string.result_payment_amount)
                } else {
                    amountLabel
                },
                // Wave13 batch2 (capture-found): reflow —
                // the value column broke the figure
                // mid-number ("8901/23", "VERYLON/GME…")
                // at Nord and 320dp/font1.3; stacked
                // label-over-value keeps it whole.
                amountText,
                valueMono = true,
                reflow = true,
            )
            // B5 loop 2: long values stack label-over-mono
            // (B3 hash grammar) instead of right-wrap walls.
            // Integration2 OSV: fact labels take HouseInfoRow
            // label ink (onSurface), not metadata grey.
            Text(recipientLabel, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface)
            Text(resultMachineText(recipientText), color = MaterialTheme.colorScheme.onSurface, /* Wave25 explicit full ink */ style = MaterialTheme.typography.bodyMedium.asMono())
            HouseInfoRow(stringResource(R.string.result_network), networkText, /* Wave26: fitted whole */ reflow = true)
            if (feeText != null) {
                // §7: the fee is labelled Estimated until the
                // actual is known — this screen never reads an
                // actual fee, so the label always says so.
                HouseInfoRow(
                    stringResource(R.string.result_estimated_network_fee),
                    // Wave13 batch2: figure+unit NBSP —
                    // "0.00042 / ETH" orphaned the unit.
                    feeText.replace(' ', '\u00A0'),
                    valueMono = true,
                    reflow = true,
                )
            }
            if (txHash != null) {
                Text(stringResource(R.string.result_transaction_id), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface)
                Text(resultMachineText(txHash), color = MaterialTheme.colorScheme.onSurface, /* Wave25 explicit full ink */ style = MaterialTheme.typography.bodyMedium.asMono())
            }
            if (crossDestinationName != null) {
                // Two legs, named separately: origin network
                // above, destination + minimum + LI.FI leg here.
                HouseInfoRow(
                    stringResource(R.string.swap_destination_label),
                    listOfNotNull(crossMinText, crossDestinationName)
                        .joinToString(" on "),
                
            /* Wave26: fitted whole */ reflow = true,
)
                HouseInfoRow(
                    stringResource(R.string.result_swap_status),
                    com.bawa.wallet.swap.CrossResultPolicy
                        .statusLabel(
                            crossStatus, crossDestinationName,
                            crossProvider,
                        ),
                
            /* Wave26: fitted whole */ reflow = true,
)
                crossStatus?.receivingTxHash?.let { receiving ->
                    // Wave13: fact label full ink like the
                    // recipient/transaction-id labels above.
                    Text(
                        "Destination transaction",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        resultMachineText(receiving),
// Wave25: explicit full ink.
                        color = MaterialTheme.colorScheme.onSurface,
                                                style = MaterialTheme.typography.bodyMedium.asMono(),
                    )
                }
            } else if (swapStatusText != null) {
                HouseInfoRow(stringResource(R.string.result_swap_status), swapStatusText, /* Wave26: fitted whole */ reflow = true)
            }
            HouseInfoRow(stringResource(R.string.result_started), startedText, /* Wave26: fitted whole */ reflow = true)
        }
        Spacer(Modifier.height(Spacing.xl))
        if (onRetry != null && TxResultPresentation.showsRetry(state, observation)) {
            // GP-B (§3.12): the guidance above promises a try
            // again for exactly this class — the surface now
            // keeps the promise. The host returns to its form
            // with the draft preserved and prepares fresh on
            // re-review; nothing signed is reused.
            HouseSecondaryButton(label = stringResource(R.string.result_review_again), modifier = Modifier.fillMaxWidth(), testTag = "tx-result-retry", onClick = onRetry)
            Spacer(Modifier.height(Spacing.sm))
        }
        if (explorerUrl != null && txHash != null) {
            HouseSecondaryButton(label = stringResource(R.string.result_view_in_explorer), modifier = Modifier.fillMaxWidth(), testTag = "tx-result-explorer", onClick = {
                    openExplorer(explorerUrl)
                })
            Spacer(Modifier.height(Spacing.sm))
        }
        // B5: while pending, speed-up/cancel are the
        // actionable choices — they stand before Done,
        // never buried under it.
        if (replacementActions != null) {
            replacementActions()
            Spacer(Modifier.height(Spacing.sm))
        }
        HousePrimaryButton(label = stringResource(R.string.result_done), testTag = "tx-result-done", onClick = onDone)
        if (onAddNote != null) {
            HouseTextButton(label = stringResource(R.string.result_add_note), onClick = onAddNote)
        }
    }
}

/**
 * W2-2 — the horizontal transaction-state stepper. Presentation
 * of [TxResultPresentation]'s mapping only. The one animation
 * (the current node's fade-in) runs on V1's feedback token via
 * [Motion.effectiveMs], so reduced motion (animator scale 0)
 * renders the settled state immediately.
 */
@Composable
private fun TxStateStepper(state: TxFinalityState) {
    val steps = TxResultPresentation.steps(state)
    // Wave13 batch5: measured label widths share the row
    // at large font (length share starved "Confirmed").
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val largeFont = androidx.compose.ui.platform.LocalDensity
        .current.fontScale > 1.15f
    // Wave16: step label body strength at normal font.
    val labelStyle = if (largeFont) {
        MaterialTheme.typography.labelSmall
    } else {
        MaterialTheme.typography.bodyMedium
    }
    Row(
        modifier = Modifier.fillMaxWidth().testTag("tx-result-stepper"),
        verticalAlignment = Alignment.Top,
    ) {
        steps.forEachIndexed { index, step ->
            if (index > 0) {
                Box(
                    // Wave13 batch3 (recapture): connector
                        // yields width at large font so step
                        // words stay whole ("Broadcas/ting").
                        modifier = Modifier.weight(
                            if (largeFont) 18f else 0.6f,
                        ).padding(top = Spacing.lg)
                            .height(SizeTokens.RingStroke)
                        .background(
                            if (steps[index - 1].status == TxStepStatus.COMPLETE) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            },
                        ),
                )
            }
            val statusWord = stringResource(
                when (step.status) {
                    TxStepStatus.COMPLETE -> R.string.result_status_completed
                    TxStepStatus.CURRENT -> R.string.result_status_in_progress
                    TxStepStatus.UPCOMING -> R.string.result_status_waiting
                    TxStepStatus.TERMINAL -> R.string.result_status_ended_here
                },
            )
            val stepLabel = stringResource(step.labelRes)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.weight(
                    if (largeFont) {
                        measurer.measure(stepLabel, labelStyle)
                            .size.width.toFloat()
                    } else {
                        1.4f
                    },
                )
                    .semantics { contentDescription = "$stepLabel: $statusWord" }
                    .testTag("tx-step-$index"),
            ) {
                TxStepNode(step.status)
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    stepLabel,
                    // Wave13 batch2 (capture-found): one
                    // step down at large font — "Broadca/
                    // sting" broke mid-word 320dp/font1.3.
                    style = labelStyle,
                    // Wave26: step identity explicit ink.
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Text(
                    statusWord,
                    // Wave13: the status word is the stepper's
                    // fact (Completed/Waiting) — labelMedium
                    // full ink, not labelSmall grey.
                    style = if (
                        androidx.compose.ui.platform.LocalDensity
                            .current.fontScale > 1.15f
                    ) {
                        MaterialTheme.typography.labelSmall
                    } else {
                        MaterialTheme.typography.labelMedium
                    },
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun TxStepNode(status: TxStepStatus) {
    val animatorScale = LocalAnimatorScale.current
    val reduced = Motion.isReduced(animatorScale)
    val fade = remember(status) { Animatable(if (reduced || status != TxStepStatus.CURRENT) 1f else 0.45f) }
    LaunchedEffect(status) {
        if (!reduced && status == TxStepStatus.CURRENT) {
            fade.animateTo(
                1f,
                tween(
                    durationMillis = Motion.effectiveMs(Motion.FEEDBACK_MS, animatorScale),
                    easing = Motion.EnterEasing,
                ),
            )
        }
    }
    val container = when (status) {
        TxStepStatus.COMPLETE -> MaterialTheme.colorScheme.primary
        TxStepStatus.CURRENT -> MaterialTheme.colorScheme.primaryContainer
        TxStepStatus.TERMINAL -> MaterialTheme.colorScheme.errorContainer
        TxStepStatus.UPCOMING -> MaterialTheme.colorScheme.surfaceVariant
    }
    val content = when (status) {
        TxStepStatus.COMPLETE -> MaterialTheme.colorScheme.onPrimary
        TxStepStatus.CURRENT -> MaterialTheme.colorScheme.primary
        TxStepStatus.TERMINAL -> MaterialTheme.colorScheme.error
        TxStepStatus.UPCOMING -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = CircleShape,
        color = container.copy(alpha = fade.value),
        // Wave29: step node surface content ink explicit.
        contentColor = content,
        modifier = Modifier.size(SizeTokens.StepNode),
    ) {
        Box(contentAlignment = Alignment.Center) {
            when (status) {
                TxStepStatus.COMPLETE -> Icon(
                    AppIcons.CheckOutline,
                    contentDescription = null,
                    modifier = Modifier.size(Spacing.lg),
                    tint = content,
                )
                TxStepStatus.TERMINAL -> Icon(
                    AppIcons.AlertOutline,
                    contentDescription = null,
                    modifier = Modifier.size(Spacing.lg),
                    tint = content,
                )
                else -> Box(
                    modifier = Modifier.size(Spacing.md).background(content, CircleShape),
                )
            }
        }
    }
}

/** W2-2 — the guidance panel under the stepper (FAILED /
 *  NOT_VERIFIED / CHECKING_SUBMISSION only). */
@Composable
private fun TxGuidancePanel(guidance: TxFailureGuidance) {
    // B5: plain error + next step in a raised group card,
    // not a grey slab; heading first, lines verbatim.
    HouseGroupCard(modifier = Modifier.testTag("tx-result-guidance")) {
        Text(stringResource(guidance.headingRes), color = MaterialTheme.colorScheme.onSurface, /* Wave25 explicit full ink */ style = MaterialTheme.typography.titleMedium)
        val guidanceContext = LocalContext.current
        guidance.lines.forEach { line ->
            Spacer(Modifier.height(Spacing.sm))
            Text(
                when (line) {
                    is TxGuidanceLine.Res ->
                        guidanceContext.getString(line.res, *line.args.toTypedArray())
                    is TxGuidanceLine.Raw -> line.text
                },
// Wave25: explicit full ink.
                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** The 64 dp static medallion for non-confirmed states (GPT-03 §7). */
@Composable
private fun StatusMedallion(content: @Composable () -> Unit) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        // Wave29: medallion surface content ink explicit.
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.size(SizeTokens.ThumbRowHeight),
    ) {
        androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}

/**
 * The confirmed check, drawn once over ~300 ms (GPT-03 §7's
 * motion note). Reduced motion (animator scale 0) renders the
 * final state immediately — no exceptions.
 */
@Composable
private fun ConfirmedCheck() {
    val confirmedCd = stringResource(R.string.result_confirmed)
    val animatorScale = LocalAnimatorScale.current
    val reduced = Motion.isReduced(animatorScale)
    val progress = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reduced) {
            progress.animateTo(
                1f,
                tween(
                    durationMillis = Motion.effectiveMs(Motion.OVERLAY_SHEET_MS, animatorScale),
                    easing = Motion.EnterEasing,
                ),
            )
        }
    }
    val color = successColor() // MK-3: muted success token
    Canvas(
        Modifier.size(SizeTokens.ThumbRowHeight).testTag("tx-result-check")
            .semantics { contentDescription = confirmedCd },
    ) {
        val p1 = Offset(size.width * 0.28f, size.height * 0.52f)
        val p2 = Offset(size.width * 0.44f, size.height * 0.68f)
        val p3 = Offset(size.width * 0.74f, size.height * 0.30f)
        val stroke = SizeTokens.ResultCheckStroke.toPx()
        val firstLeg = 0.4f
        fun lerp(a: Offset, b: Offset, t: Float) =
            Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
        if (progress.value <= firstLeg) {
            drawLine(
                color, p1, lerp(p1, p2, progress.value / firstLeg),
                strokeWidth = stroke, cap = StrokeCap.Round,
            )
        } else {
            drawLine(color, p1, p2, strokeWidth = stroke, cap = StrokeCap.Round)
            drawLine(
                color, p2, lerp(p2, p3, (progress.value - firstLeg) / (1f - firstLeg)),
                strokeWidth = stroke, cap = StrokeCap.Round,
            )
        }
    }
}
