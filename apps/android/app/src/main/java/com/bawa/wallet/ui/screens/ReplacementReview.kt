package com.bawa.wallet.ui.screens

import com.bawa.wallet.ui.theme.Spacing

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.bawa.wallet.R
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.send.ReplacementKind
import com.bawa.wallet.send.ReplacementPrep
import com.bawa.wallet.send.SendBlockedException
import com.bawa.wallet.ui.Haptics
import com.bawa.wallet.ui.WalletViewModel
import com.bawa.wallet.ui.formatTokenAmount
import com.bawa.wallet.ui.rememberHapticPerformer
import com.bawa.wallet.ui.WorkingButtonContent
import com.bawa.wallet.ui.theme.asMono
import kotlinx.coroutines.launch
import java.math.BigInteger

/**
 * W2C1 — the replacement review (design §6, wording verbatim).
 * One component for both entry points (Activity's In progress
 * group and the G4 result screen) and both kinds. A replacement
 * is a new signing action with its own review: the original fee
 * and the replacement fee stand side by side, the race is
 * stated before signing, and the confirm (tap or swipe, VU6
 * terms — one enablement value, one action) signs exactly the
 * intent [com.bawa.wallet.send.SendService.prepareReplacement]
 * built from the original's on-chain record.
 */

/** §6 fee-row fee figure: the worst case (gas limit × max fee
 *  + L1 fee), in the chain's native coin. */
fun replacementFeeText(
    gasLimit: BigInteger,
    maxFeePerGas: BigInteger,
    l1Fee: BigInteger,
    nativeDecimals: Int,
    nativeSymbol: String,
): String = formatTokenAmount(
    gasLimit * maxFeePerGas + l1Fee, nativeDecimals, nativeSymbol,
)

@Composable
private fun replacementHeroStyle(
    text: String,
): androidx.compose.ui.text.TextStyle {
    val stepped = heroFigureStyle(text)
    return if (
        stepped == MaterialTheme.typography.headlineLarge
    ) {
        MaterialTheme.typography.headlineMedium
    } else {
        stepped
    }
}

@Composable
fun ReplacementReviewContent(
    kind: ReplacementKind,
    chainName: String,
    nativeSymbol: String,
    currentFeeText: String,
    newFeeText: String,
    sufficiencyError: String?,
    requoteNote: Boolean,
    busy: Boolean,
    onConfirm: () -> Unit,
    onBack: () -> Unit,
    // S6-2 (defaulted so existing harnesses compile): the
    // device-trust signing banner; null = OK verdict.
    deviceTrustBanner: String? = null,
    deviceTrustBlocked: Boolean = false,
) {
    val haptics = rememberHapticPerformer()
    // B5 loop 2: scroll body + pinned thumb actions;
    // top bar says Review, headline carries the verb once.
    Column(
        modifier = Modifier.fillMaxSize().padding(Spacing.lg)
            .testTag("replacement-review"),
    ) {
      Column(
        modifier = Modifier.weight(1f)
            .verticalScroll(rememberScrollState()),
      ) {
        HouseTopBar(title = stringResource(R.string.replacement_review), onBack = onBack)
        if (deviceTrustBanner != null) {
            DeviceTrustBanner(deviceTrustBanner, deviceTrustBlocked)
            Spacer(Modifier.height(Spacing.md))
        }
        when (kind) {
            ReplacementKind.SPEED_UP -> {
                Text(
                    stringResource(R.string.replacement_speed_up_heading),
// Wave25: explicit full ink.
                    color = MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.headlineSmall,
                    // Wave44: replacement speed heading safety uncapped.
                    maxLines = Int.MAX_VALUE,
                )
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    stringResource(R.string.replacement_speed_up_body),
// Wave25: explicit full ink.
                    color = MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.bodyMedium,
                    // Wave44: replacement speed body safety uncapped.
                    maxLines = Int.MAX_VALUE,
                )
                Spacer(Modifier.height(Spacing.lg))
                // Makeover IV B5: fee-bump hero panel — new
                // fee figure first, current muted above it,
                // network as fact. Copy verbatim.
                HouseGroupCard {
                    Text(
                        stringResource(R.string.replacement_new_fee_up_to),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        // Wave44: replacement new-fee label money uncapped.
                        maxLines = Int.MAX_VALUE,
                    )
                    Text(
                        newFeeText,
                        // Wave6: hero figure steps down by
                        // length x fontScale (house ladder),
                        // capped at the shipped headlineMedium
                        // so short fees keep their anatomy.
// Wave25: explicit full ink.
                        color = MaterialTheme.colorScheme.onSurface,
                                                style = replacementHeroStyle(newFeeText),
                        // Wave20: replacement fee money uncapped.
                        maxLines = Int.MAX_VALUE,
                        modifier = Modifier.testTag("replacement-new-fee-hero"),
                    )
                    Spacer(Modifier.height(Spacing.sm))
                    HouseInfoRow(stringResource(R.string.replacement_current_fee_up_to), currentFeeText, valueMono = true, /* Wave26: fitted whole */ reflow = true)
                    HouseInfoRow(stringResource(R.string.replacement_network), chainName, /* Wave26: fitted whole */ reflow = true)
                }
            }
            ReplacementKind.CANCEL -> {
                Text(
                    stringResource(R.string.replacement_cancel_heading),
// Wave25: explicit full ink.
                    color = MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.headlineSmall,
                    // Wave44: replacement cancel heading safety uncapped.
                    maxLines = Int.MAX_VALUE,
                )
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    stringResource(R.string.replacement_cancel_body, nativeSymbol),
// Wave25: explicit full ink.
                    color = MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.bodyMedium,
                    // Wave44: replacement cancel body safety uncapped.
                    maxLines = Int.MAX_VALUE,
                )
                Spacer(Modifier.height(Spacing.lg))
                // Makeover IV B5: cancellation fee hero panel.
                HouseGroupCard {
                    Text(
                        stringResource(R.string.replacement_cancellation_fee_up_to),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        // Wave44: replacement cancel-fee label money uncapped.
                        maxLines = Int.MAX_VALUE,
                    )
                    Text(
                        newFeeText,
                        // Wave6: hero figure steps down by
                        // length x fontScale (house ladder),
                        // capped at the shipped headlineMedium
                        // so short fees keep their anatomy.
// Wave25: explicit full ink.
                        color = MaterialTheme.colorScheme.onSurface,
                                                style = replacementHeroStyle(newFeeText),
                        // Wave20: replacement fee money uncapped.
                        maxLines = Int.MAX_VALUE,
                        modifier = Modifier.testTag("replacement-new-fee-hero"),
                    )
                    Spacer(Modifier.height(Spacing.sm))
                    HouseInfoRow(stringResource(R.string.replacement_network), chainName, /* Wave26: fitted whole */ reflow = true)
                }
            }
        }
        if (requoteNote) {
            Spacer(Modifier.height(Spacing.md))
            HouseBanner(
                text = stringResource(R.string.replacement_requote_note),
                tone = HouseBannerTone.CAUTION,
            )
        }
        if (sufficiencyError != null) {
            Spacer(Modifier.height(Spacing.md))
            HouseBanner(
                text = sufficiencyError,
                tone = HouseBannerTone.DANGER,
                modifier = Modifier.testTag("replacement-sufficiency-error"),
            )
        }
      }
        Spacer(Modifier.height(Spacing.md))
        // VU6: tap and swipe read ONE enablement value and run
        // ONE action — they can never disagree.
        val confirmEnabled = !busy && sufficiencyError == null
        val confirmLabel = when (kind) {
            ReplacementKind.SPEED_UP -> stringResource(R.string.replacement_speed_up)
            ReplacementKind.CANCEL -> stringResource(R.string.replacement_attempt_cancellation)
        }
        HousePrimaryButton(label = confirmLabel, enabled = confirmEnabled, working = busy, testTag = "replacement-confirm", onClick = {
                haptics.perform(Haptics.Action.CONFIRM_PRESS)
                onConfirm()
            })
        Spacer(Modifier.height(Spacing.sm))
        SwipeToConfirm(
            label = when {
                busy -> stringResource(R.string.replacement_submitting)
                kind == ReplacementKind.SPEED_UP ->
                    stringResource(R.string.replacement_swipe_speed_up)
                else -> stringResource(R.string.replacement_swipe_cancel)
            },
            armed = confirmEnabled,
            onDragStart = { haptics.perform(Haptics.Action.CONFIRM_PRESS) },
            onConfirm = onConfirm,
            testTagPrefix = "replacement-swipe-confirm",
        )
    }
}

/** A §5 outcome state: one verbatim message and a way back. */
@Composable
fun ReplacementMessageContent(
    text: String,
    onDone: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(Spacing.lg)
            .verticalScroll(rememberScrollState())
            .testTag("replacement-message"),
    ) {
        HouseTopBar(title = stringResource(R.string.replacement_title), onBack = onDone)
        Text(text, color = MaterialTheme.colorScheme.onSurface, /* Wave25 explicit full ink */ style = MaterialTheme.typography.bodyLarge, /* Wave44: replacement message safety uncapped */ maxLines = Int.MAX_VALUE)
        Spacer(Modifier.height(Spacing.xl))
        HousePrimaryButton(label = stringResource(R.string.replacement_done), onClick = onDone)
    }
}

/**
 * §7's composed outcome for a winning cancel link — rendered
 * by the result layer from the link kind, never by teaching
 * TxFinalityPolicy a seventh state.
 */
@Composable
fun ReplacementCancelledContent(
    winnerHash: String,
    networkText: String,
    explorerUrl: String?,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    val openExplorer = com.bawa.wallet.ui.rememberExplorerOpener()
    Column(
        modifier = Modifier.fillMaxSize().padding(Spacing.lg)
            .verticalScroll(rememberScrollState())
            .testTag("replacement-cancelled"),
        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(Spacing.xl))
        // Makeover IV B5: composed verdict — medallion,
        // headline, one line, facts, one primary.
        androidx.compose.material3.Surface(
            shape = androidx.compose.foundation.shape.CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            // Wave29: medallion surface content ink explicit.
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(
                com.bawa.wallet.ui.theme.SizeTokens.ThumbRowHeight,
            ),
        ) {
            androidx.compose.foundation.layout.Box(
                contentAlignment = androidx.compose.ui.Alignment.Center,
            ) {
                // Wave27: cancelled medallion glyph
                // explicit full ink.
                androidx.compose.material3.Icon(
                    com.bawa.wallet.ui.icons.AppIcons.CheckOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(Spacing.xxl),
                )
            }
        }
        Spacer(Modifier.height(Spacing.lg))
        Text(
            stringResource(R.string.replacement_payment_cancelled),
// Wave25: explicit full ink.
            color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.titleLarge,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.testTag("replacement-cancelled-headline"),
            // Wave44: replacement cancelled verdict uncapped.
            maxLines = Int.MAX_VALUE,
        )
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.replacement_cancelled_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            // Wave44: replacement cancelled body safety uncapped.
            maxLines = Int.MAX_VALUE,
        )
        Spacer(Modifier.height(Spacing.xl))
        HouseGroupCard {
            HouseInfoRow(stringResource(R.string.replacement_network), networkText, /* Wave26: fitted whole */ reflow = true)
            // Makeover IV B5: long hash stacks label-over-
            // mono (Result grammar), never right-wrap wall.
            Text(
                stringResource(R.string.replacement_transaction_id),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                // Wave44: replacement tx-id label identity uncapped.
                maxLines = Int.MAX_VALUE,
            )
            Text(
                winnerHash,
                // Wave15: winner hash identity body strength.
// Wave25: explicit full ink.
                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodyMedium
                    .asMono(),
                // Wave44: replacement winner-hash identity uncapped.
                maxLines = Int.MAX_VALUE,
            )
        }
        Spacer(Modifier.height(Spacing.xl))
        if (explorerUrl != null) {
            HouseSecondaryButton(label = stringResource(R.string.replacement_view_in_explorer), modifier = Modifier.fillMaxWidth(), onClick = {
                    openExplorer(explorerUrl)
                })
            Spacer(Modifier.height(Spacing.sm))
        }
        HousePrimaryButton(label = stringResource(R.string.replacement_done), testTag = "replacement-cancelled-done", onClick = onDone)
    }
}

private sealed interface ReplacementUiState {
    data object Loading : ReplacementUiState
    data class Ready(
        val prep: ReplacementPrep.Ready,
        val requoteNote: Boolean,
    ) : ReplacementUiState
    data object NotFound : ReplacementUiState
    data object NonceConsumed : ReplacementUiState
    data class Notice(val text: String) : ReplacementUiState
}

/**
 * The review's host: prepares the replacement from the
 * original's record at open, executes through the shipped
 * sign → verify → broadcast funnel, and records the
 * supersession link at broadcast. [originalHash] is the intent
 * chain's LIVE attempt (the record the node compares against,
 * §5.6).
 */
@Composable
fun ReplacementReviewScreen(
    vm: WalletViewModel,
    chain: Chain,
    originalHash: String,
    kind: ReplacementKind,
    onBack: () -> Unit,
    onBroadcast: (newHash: String) -> Unit,
) {
    val app = vm.services()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val deviceTrustState by vm.deviceTrust.collectAsState()
    val haptics = rememberHapticPerformer()
    var state by remember(originalHash, kind) {
        mutableStateOf<ReplacementUiState>(ReplacementUiState.Loading)
    }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var requoteCount by remember(originalHash, kind) { mutableStateOf(0) }

    LaunchedEffect(originalHash, kind, requoteCount) {
        val from = vm.address.value
        if (from == null) {
            onBack()
            return@LaunchedEffect
        }
        val previous = state as? ReplacementUiState.Ready
        state = ReplacementUiState.Loading
        when (val prep = app.sendService.prepareReplacement(chain, originalHash, kind, from)) {
            is ReplacementPrep.Ready -> state = ReplacementUiState.Ready(
                prep,
                requoteNote = requoteCount > 0 && previous != null,
            )
            ReplacementPrep.NotFound -> state = ReplacementUiState.NotFound
            ReplacementPrep.NonceConsumed -> state = ReplacementUiState.NonceConsumed
            // §5.5: fail closed — the action is withdrawn with
            // no explanation surface beyond its absence.
            ReplacementPrep.NotEligible -> onBack()
        }
    }

    when (val s = state) {
        ReplacementUiState.Loading -> Column(
            modifier = Modifier.fillMaxSize().padding(Spacing.lg),
        ) {
            HouseTopBar(title = stringResource(R.string.replacement_title), onBack = onBack)
            Text(stringResource(R.string.replacement_reading_current), color = MaterialTheme.colorScheme.onSurface, /* Wave25 explicit full ink */ style = MaterialTheme.typography.bodyMedium, /* Wave44: replacement reading safety uncapped */ maxLines = Int.MAX_VALUE)
        }
        ReplacementUiState.NotFound -> ReplacementMessageContent(
            text = stringResource(R.string.replacement_not_found),
            onDone = onBack,
        )
        ReplacementUiState.NonceConsumed -> ReplacementMessageContent(
            text = stringResource(R.string.replacement_nonce_consumed),
            onDone = onBack,
        )
        is ReplacementUiState.Notice -> ReplacementMessageContent(s.text, onDone = onBack)
        is ReplacementUiState.Ready -> {
            val currentFeeText = replacementFeeText(
                s.prep.original.gasLimit, s.prep.original.maxFeePerGas,
                // AUD-015: the original's real L1 fee — the old
                // hardcoded ZERO understated the current
                // attempt's fee on Base/Optimism by exactly
                // that component. AUD-063: the estimate is
                // nullable now; an unknown fee contributes
                // nothing to this comparison figure (the
                // residual is recorded in UI2-3's branch file).
                s.prep.originalL1Fee ?: BigInteger.ZERO,
                chain.nativeDecimals, chain.nativeSymbol,
            )
            val newFeeText = replacementFeeText(
                s.prep.intent.gasLimit, s.prep.intent.maxFeePerGas,
                s.prep.intent.l1FeeOrZero, chain.nativeDecimals, chain.nativeSymbol,
            )
            val couldNotSubmitText = stringResource(R.string.replacement_could_not_submit)
            val originalWonText = when (kind) {
                ReplacementKind.SPEED_UP ->
                    stringResource(R.string.replacement_original_won_speed_up)
                ReplacementKind.CANCEL ->
                    stringResource(R.string.replacement_original_won_cancellation)
            }
            Column {
                error?.let {
                    Text(
                        it,
                        // Wave25: bare error bodyMedium.
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = Spacing.lg),
                        // Wave44: replacement error safety uncapped.
                        maxLines = Int.MAX_VALUE,
                    )
                }
                ReplacementReviewContent(
                    kind = kind,
                    chainName = chain.name,
                    nativeSymbol = chain.nativeSymbol,
                    currentFeeText = currentFeeText,
                    newFeeText = newFeeText,
                    sufficiencyError = s.prep.sufficiencyError,
                    requoteNote = s.requoteNote,
                    busy = busy,
                    // S6-2: the device-trust signing banner.
                    deviceTrustBanner = com.bawa.wallet.ui.DeviceTrustPolicy.signingBannerText(deviceTrustState),
                    deviceTrustBlocked = deviceTrustState.verdict == com.bawa.wallet.ui.DeviceTrustVerdict.BLOCK_SIGNING,
                    onConfirm = {
                        busy = true; error = null
                        scope.launch {
                            try {
                                val hash = app.sendService.execute(
                                    chain, s.prep.intent, vm.currentSigner(),
                                )
                                vm.noteSupersedeLink(chain.chainId, originalHash, hash, kind)
                                haptics.perform(Haptics.Action.BROADCAST)
                                onBroadcast(hash)
                            } catch (e: Exception) {
                                val message = e.message ?: couldNotSubmitText
                                when {
                                    // §5.2: re-quote from a fresh
                                    // review — never silently raise
                                    // the fee and re-broadcast.
                                    message.contains("replacement underpriced", ignoreCase = true) -> {
                                        requoteCount++
                                    }
                                    // §5.3: the original won the race
                                    // while this review was open.
                                    message.contains("nonce too low", ignoreCase = true) -> {
                                        state = ReplacementUiState.Notice(originalWonText)
                                    }
                                    else -> {
                                        if (e is SendBlockedException) {
                                            haptics.perform(Haptics.Action.BLOCKED)
                                        }
                                        // F-03 / QA-002 family: the
                                        // raw message above stays the
                                        // F-14 classification input
                                        // (internal only); the surface
                                        // gets the classified broadcast
                                        // line — raw node text to the
                                        // log. Wallet-authored refusals
                                        // (SendBlockedException) pass
                                        // through the classifier
                                        // verbatim, as on Send.
                                        android.util.Log.w(
                                            "ReplacementReview",
                                            "replacement execute failed: ${e.javaClass.simpleName}",
                                        )
                                        error = com.bawa.wallet.send.SendErrorPresentation
                                            .broadcastLine(message, chain.nativeSymbol).resolve(context)
                                    }
                                }
                            } finally {
                                busy = false
                            }
                        }
                    },
                    onBack = onBack,
                )
            }
        }
    }
}
