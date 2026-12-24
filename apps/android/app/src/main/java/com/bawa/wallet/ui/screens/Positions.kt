// failed staking error uncapped in Details (REDO)
package com.bawa.wallet.ui.screens
// Wave15: money/trust/identity/completeness full ink bodyMedium.

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.bawa.wallet.R

import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Hex
import com.bawa.wallet.positions.AavePosition
import com.bawa.wallet.positions.ClaimableReward
import com.bawa.wallet.positions.LidoPosition
import com.bawa.wallet.positions.PositionsCodec
import com.bawa.wallet.positions.PositionsDeployments
import com.bawa.wallet.positions.PositionsPolicy
import com.bawa.wallet.positions.PositionsSnapshot
import com.bawa.wallet.positions.ProtocolOutcome
import com.bawa.wallet.positions.UniPositions
import com.bawa.wallet.send.TxIntent
import com.bawa.wallet.tokens.TokenRegistry
import com.bawa.wallet.ui.BalancePrivacy
import com.bawa.wallet.ui.houseSheetPadding
import com.bawa.wallet.ui.HouseSheet
import com.bawa.wallet.ui.FiatDisplay
import com.bawa.wallet.ui.FiatMoney
import com.bawa.wallet.ui.WalletViewModel
import com.bawa.wallet.ui.formatTokenAmount
import com.bawa.wallet.ui.theme.ChainColors
import com.bawa.wallet.ui.theme.chainTextColor
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.BigInteger
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.Spacing
import com.bawa.wallet.ui.theme.asFigures

/**
 * G29 — the scoped DeFi positions screen (gap audit F4;
 * GPT-04 §3 presentation model). Read-only: Aave v3 Core
 * lending, Lido stETH/wstETH and Uniswap v3 liquidity NFTs on
 * Ethereum mainnet, read from the contracts at one block. A
 * failed protocol says "Couldn't check …" in place with a
 * Retry, never $0; the total is a "Partial estimate" whenever
 * a leg is missing and is withheld entirely when Aave
 * couldn't be checked (debt may be missing).
 *
 * VU7 — the declutter pass: the screen is figures-first. The
 * coverage disclosure, the incentives exclusion, the
 * count-once notice and the Lido explainer no longer sit on
 * the surface as paragraphs; the surface carries a Coverage
 * chip (plus a "Counted once" chip when it applies) and the
 * full texts live verbatim in the Coverage sheet, one tap
 * away (PositionsCoverageSheetContent). No fact was removed —
 * each one moved, and the G29 assertions moved with it.
 *
 * DU-7 — the plain-language pass (§5.7): the two chips
 * became one — "What's included" (the "Counted once" chip
 * is deleted as a surface element; the notice is the
 * sheet's own section) — the sheet's title follows, the
 * total's label is "Total", the protocol sections open
 * with the unified row-grammar header, and the footer's
 * read line drops the block number (the sheet's read line
 * keeps it). The sheet's texts are verbatim, untouched.
 *
 * PR-4 — two additions, both ordering/action depth over
 * the same reads: a NEAR/BELOW health line renders ahead
 * of the total (plan 5.2; PositionsPolicy.healthAlertLine),
 * and the claimable-incentives list gains its Claim action
 * (plan 5.4), prepared and executed through the ordinary
 * send pipeline in the AUD-100 revoke shape. The reads,
 * the totals and every disclosure are unchanged.
 */
/**
 * BUGFIX B4b (WB-15): one emergency exit for a known position
 * contract — label, target, exact calldata. Built only from
 * read-proven legs; funds always return to the owner.
 */
data class PositionExit(
    // SA-01: internal English key, never displayed as-is;
    // exitButtonLabel/exitConfirmLabel localise it.
    val labelKey: String,
    val target: String,
    val calldataHex: String,
)

/** The exits a snapshot proves, for [owner]. Pure: unit-pinned. */
fun positionExits(
    snapshot: PositionsSnapshot,
    owner: String,
    deadlineSeconds: Long,
): List<PositionExit> {
    val exits = mutableListOf<PositionExit>()
    (snapshot.aave as? ProtocolOutcome.Ok)?.value?.assets
        ?.filter { it.suppliedRaw.signum() > 0 }
        ?.forEach { asset ->
            exits += PositionExit(
                labelKey = "Withdraw all ${asset.symbol} from Aave",
                target = PositionsDeployments.AAVE_V3_POOL,
                calldataHex = PositionsCodec.aaveWithdrawAllCalldata(
                    asset.contract, owner,
                ),
            )
        }
    (snapshot.lido as? ProtocolOutcome.Ok)?.value?.let { lido ->
        if (lido.wstEthRaw.signum() > 0) {
            exits += PositionExit(
                labelKey = "Unwrap wstETH to stETH",
                target = PositionsDeployments.WSTETH,
                calldataHex = PositionsCodec.wstEthUnwrapCalldata(lido.wstEthRaw),
            )
        }
    }
    (snapshot.uniswap as? ProtocolOutcome.Ok)?.value?.positions
        ?.filter { it.liquidityRaw.signum() > 0 }
        ?.forEach { position ->
            exits += PositionExit(
                labelKey = "Exit Uniswap position #${position.tokenId}",
                target = PositionsDeployments.UNISWAP_V3_NPM,
                calldataHex = PositionsCodec.uniExitCalldata(
                    position.tokenId, position.liquidityRaw, owner,
                    deadlineSeconds,
                ),
            )
        }
    return exits
}

/** D4: short entry-door label for an exit (≤3 words). */
@Composable
private fun exitButtonLabel(exit: PositionExit): String = when {
    exit.labelKey.startsWith("Withdraw all ") -> stringResource(
        R.string.positions_withdraw_symbol,
        exit.labelKey.removePrefix("Withdraw all ").removeSuffix(" from Aave"),
    )
    exit.labelKey == "Unwrap wstETH to stETH" ->
        stringResource(R.string.positions_unwrap_wsteth)
    exit.labelKey.startsWith("Exit Uniswap position #") -> stringResource(
        R.string.positions_exit_position,
        exit.labelKey.removePrefix("Exit Uniswap position #"),
    )
    else -> exit.labelKey
}

/** SA-01: full consequence label for the confirm title,
 *  localised; [positionExits]' labelKey stays the internal
 *  key the mapping parses (never shortened here). */
@Composable
private fun exitConfirmLabel(exit: PositionExit): String = when {
    exit.labelKey.startsWith("Withdraw all ") -> stringResource(
        R.string.positions_withdraw_all_from_aave,
        exit.labelKey.removePrefix("Withdraw all ").removeSuffix(" from Aave"),
    )
    exit.labelKey == "Unwrap wstETH to stETH" ->
        stringResource(R.string.positions_unwrap_wsteth_to_steth)
    exit.labelKey.startsWith("Exit Uniswap position #") -> stringResource(
        R.string.positions_exit_uniswap_position,
        exit.labelKey.removePrefix("Exit Uniswap position #"),
    )
    else -> exit.labelKey
}

@Composable
fun PositionsScreen(
    vm: WalletViewModel,
    onBack: (() -> Unit)?,
) {
    val positions by vm.positions.collectAsState()
    // IMPORTEDB8 (R11): the Cosmos staking reads, loaded with
    // the positions load.
    val cosmosStaking by vm.cosmosStaking.collectAsState()
    val hideBalances by vm.hideBalances.collectAsState()
    val fiatDisplay by vm.fiatDisplay.collectAsState()
    val address by vm.address.collectAsState()
    LaunchedEffect(address) { vm.loadPositions() }
    // PR-4: the claim state machine — the Approvals revoke
    // shape (AUD-100) verbatim in structure: the claim is
    // PREPARED when it is asked for, the prepared intent is
    // held here, its fee is what the confirm row shows, and
    // Confirm executes exactly this intent through the
    // ordinary send pipeline (prepare's simulation +
    // screening, execute's post-sign verify, the signing
    // funnel's watch / device-trust refusals via
    // currentSigner). A failed preparation leaves an error
    // in the row and no intent to confirm with.
    val app = vm.services()
    // SA-01: coroutine-assigned user messages resolve here.
    val context = androidx.compose.ui.platform.LocalContext.current
    val watching by vm.watchAccount.collectAsState()
    val scope = rememberCoroutineScope()
    var confirmingReward by remember { mutableStateOf<ClaimableReward?>(null) }
    var preparedIntent by remember { mutableStateOf<TxIntent?>(null) }
    var claimFeeText by remember { mutableStateOf<String?>(null) }
    var claimPreparing by remember { mutableStateOf(false) }
    var claimPrepareError by remember { mutableStateOf<String?>(null) }
    var claimBusy by remember { mutableStateOf(false) }
    var claimMessage by remember { mutableStateOf<String?>(null) }
    // BUGFIX B4b (WB-15): the exit state machine, the claim
    // shape verbatim — prepare (simulation gate) -> fee row +
    // acknowledgement -> execute the prepared intent only.
    var confirmingExit by remember { mutableStateOf<PositionExit?>(null) }
    var exitIntent by remember { mutableStateOf<TxIntent?>(null) }
    var exitFeeText by remember { mutableStateOf<String?>(null) }
    var exitPreparing by remember { mutableStateOf(false) }
    var exitPrepareError by remember { mutableStateOf<String?>(null) }
    var exitBusy by remember { mutableStateOf(false) }
    var exitAck by remember { mutableStateOf(false) }
    // OP-R11-ACTIONS: the Cosmos staking ask behind the sheet.
    var cosmosAsk by remember { mutableStateOf<CosmosStakeAsk?>(null) }

    fun clearExitPrepare() {
        exitIntent = null
        exitFeeText = null
        exitPreparing = false
        exitPrepareError = null
        exitAck = false
    }

    suspend fun prepareExit(exit: PositionExit) {
        exitPreparing = true
        exitPrepareError = null
        exitFeeText = null
        exitIntent = null
        try {
            val owner = address ?: throw IllegalStateException("Wallet locked.")
            val intent = app.sendService.prepare(
                Chain.ETHEREUM, owner, exit.target,
                java.math.BigInteger.ZERO, Hex.hexToBytes(exit.calldataHex),
            )
            if (confirmingExit == exit) {
                exitIntent = intent
                exitFeeText = replacementFeeText(
                    intent.gasLimit, intent.maxFeePerGas, intent.l1FeeOrZero,
                    Chain.ETHEREUM.nativeDecimals, Chain.ETHEREUM.nativeSymbol,
                )
            }
        } catch (e: Exception) {
            if (confirmingExit == exit) {
                exitPrepareError =
                    com.bawa.wallet.send.SendErrorPresentation.prepareLine(
                        e.message, Chain.ETHEREUM.nativeSymbol,
                    ).resolve(context)
            }
        } finally {
            if (confirmingExit == exit) exitPreparing = false
        }
    }

    fun clearClaimPrepare() {
        preparedIntent = null
        claimFeeText = null
        claimPreparing = false
        claimPrepareError = null
    }

    suspend fun prepareClaim(reward: ClaimableReward) {
        claimPreparing = true
        claimPrepareError = null
        claimFeeText = null
        preparedIntent = null
        try {
            val owner = address ?: throw IllegalStateException("Wallet locked.")
            val aave = (positions?.snapshot?.aave as? ProtocolOutcome.Ok)?.value
                ?: throw IllegalStateException("The claimable read is no longer available.")
            val data = Hex.hexToBytes(
                PositionsCodec.claimRewardsCalldata(
                    aave.claimAssets, reward.rawAmount, owner, reward.contract,
                ),
            )
            val intent = app.sendService.prepare(
                Chain.ETHEREUM, owner,
                PositionsDeployments.AAVE_REWARDS_CONTROLLER, BigInteger.ZERO, data,
            )
            // Publish only if this reward is still the one
            // being confirmed — a cancel or a newer ask
            // discards the result.
            if (confirmingReward == reward) {
                preparedIntent = intent
                claimFeeText = replacementFeeText(
                    intent.gasLimit, intent.maxFeePerGas, intent.l1FeeOrZero,
                    Chain.ETHEREUM.nativeDecimals, Chain.ETHEREUM.nativeSymbol,
                )
            }
        } catch (e: Exception) {
            if (confirmingReward == reward) {
                // QA-002 (same family): classified presentation.
                claimPrepareError = com.bawa.wallet.send.SendErrorPresentation.prepareLine(
                    e.message, Chain.ETHEREUM.nativeSymbol,
                ).resolve(context)
            }
        } finally {
            if (confirmingReward == reward) claimPreparing = false
        }
    }

    PositionsContent(
        snapshot = positions?.snapshot,
        stale = positions?.stale == true,
        loading = positions?.loading == true,
        cosmosStaking = cosmosStaking,
        hideBalances = hideBalances,
        fiatDisplay = fiatDisplay,
        onBack = onBack,
        onRetry = { vm.loadPositions() },
        watchOnly = watching != null,
        confirmingReward = confirmingReward,
        claimFeeText = claimFeeText,
        claimPreparing = claimPreparing,
        claimPrepareError = claimPrepareError,
        claimBusy = claimBusy,
        claimMessage = claimMessage,
        onAskClaim = { reward ->
            clearClaimPrepare()
            claimMessage = null
            confirmingReward = reward
            scope.launch { prepareClaim(reward) }
        },
        onCancelClaim = { confirmingReward = null; clearClaimPrepare() },
        onRetryClaimPrepare = { reward -> scope.launch { prepareClaim(reward) } },
        exits = if (watching == null && positions?.stale != true) {
            val owner = address
            val snapshot = positions?.snapshot
            if (owner != null && snapshot != null) {
                positionExits(
                    snapshot, owner,
                    System.currentTimeMillis() / 1000 + 1200,
                )
            } else {
                emptyList()
            }
        } else {
            emptyList()
        },
        confirmingExit = confirmingExit,
        exitFeeText = exitFeeText,
        exitPreparing = exitPreparing,
        exitPrepareError = exitPrepareError,
        exitBusy = exitBusy,
        exitAck = exitAck,
        onAskExit = { exit ->
            clearExitPrepare()
            claimMessage = null
            confirmingExit = exit
            scope.launch { prepareExit(exit) }
        },
        onCancelExit = { confirmingExit = null; clearExitPrepare() },
        onExitAck = { exitAck = it },
        onConfirmExit = { exit ->
            val intent = exitIntent
            if (intent != null && exitAck) {
                exitBusy = true
                scope.launch {
                    try {
                        val hash = app.sendService.execute(
                            Chain.ETHEREUM, intent, vm.currentSigner(),
                        )
                        vm.notePendingHash(Chain.ETHEREUM.chainId, hash)
                        claimMessage = context.getString(
                            R.string.positions_exit_sent, hash,
                        )
                        confirmingExit = null
                        clearExitPrepare()
                        vm.loadPositions()
                    } catch (e: Exception) {
                        android.util.Log.w(
                            "Positions",
                            "exit execute failed: ${e.javaClass.simpleName}",
                        )
                        claimMessage =
                            com.bawa.wallet.send.SendErrorPresentation
                                .broadcastLine(e.message, Chain.ETHEREUM.nativeSymbol).resolve(context)
                    } finally {
                        exitBusy = false
                    }
                }
            }
        },
        onConfirmClaim = { reward ->
            // Confirm is enabled only with a prepared intent
            // (PositionsPolicy.claimConfirmEnabled); without
            // one there is nothing to sign — never prepare
            // blind at confirm time.
            val intent = preparedIntent
            if (intent != null) {
                claimBusy = true
                scope.launch {
                    try {
                        val hash = app.sendService.execute(
                            Chain.ETHEREUM, intent, vm.currentSigner(),
                        )
                        vm.notePendingHash(Chain.ETHEREUM.chainId, hash)
                        claimMessage = context.getString(
                            R.string.positions_claim_sent, reward.symbol, hash,
                        )
                        confirmingReward = null
                        clearClaimPrepare()
                        vm.loadPositions()
                    } catch (e: Exception) {
                        // F-03 / QA-002 family: the execute leg
                        // speaks through the same classified
                        // presentation as this screen's prepare
                        // leg above — raw node text to the log.
                        android.util.Log.w("Positions", "claim execute failed: ${e.javaClass.simpleName}")
                        claimMessage = com.bawa.wallet.send.SendErrorPresentation.broadcastLine(
                            e.message, Chain.ETHEREUM.nativeSymbol,
                        ).resolve(context)
                    } finally {
                        claimBusy = false
                    }
                }
            }
        },
        cosmosActionsEnabled = watching == null,
        onCosmosStake = { chain ->
            cosmosAsk = CosmosStakeAsk(
                chain.kind, chain.name, chain.symbol, chain.decimals,
                com.bawa.wallet.nonevm.CosmosStakeAction.DELEGATE,
            )
        },
        onCosmosClaim = { chain ->
            cosmosAsk = CosmosStakeAsk(
                chain.kind, chain.name, chain.symbol, chain.decimals,
                com.bawa.wallet.nonevm.CosmosStakeAction.CLAIM_REWARDS,
            )
        },
        onCosmosUnstake = { chain, delegation ->
            cosmosAsk = CosmosStakeAsk(
                chain.kind, chain.name, chain.symbol, chain.decimals,
                com.bawa.wallet.nonevm.CosmosStakeAction.UNDELEGATE,
                sourceValidator = delegation.validatorAddress,
                bondedRaw = delegation.rawAmount,
            )
        },
        onCosmosMove = { chain, delegation ->
            cosmosAsk = CosmosStakeAsk(
                chain.kind, chain.name, chain.symbol, chain.decimals,
                com.bawa.wallet.nonevm.CosmosStakeAction.REDELEGATE,
                sourceValidator = delegation.validatorAddress,
                bondedRaw = delegation.rawAmount,
            )
        },
    )
    cosmosAsk?.let { ask ->
        HouseSheet(onDismissRequest = { cosmosAsk = null }) {
            CosmosStakeSheet(vm, ask) { cosmosAsk = null }
        }
    }
}

/** Display names for the tracked wrapper contracts, resolved once per snapshot. */
private fun countOnceNames(snapshot: PositionsSnapshot): List<String> =
    snapshot.trackedWrappers.map { contract ->
        PositionsDeployments.WRAPPER_SYMBOLS[contract]
            ?: TokenRegistry.find(1, contract)?.symbol ?: contract
    }

/** The whole screen body, extracted so every state is capture-testable. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PositionsContent(
    snapshot: PositionsSnapshot?,
    loading: Boolean,
    stale: Boolean = false,
    hideBalances: Boolean,
    fiatDisplay: FiatDisplay,
    onBack: (() -> Unit)?,
    onRetry: () -> Unit,
    // IMPORTEDB8 (R11): the Cosmos staking section's state.
    // Defaulted null — fixtures and the watch surface render
    // exactly the pre-IMPORTEDB8 screen.
    cosmosStaking: com.bawa.wallet.ui.CosmosStakingUi? = null,
    // PR-4: the claim state, hoisted by PositionsScreen (the
    // ApprovalsScreen pattern). All defaulted: fixtures and
    // capture harnesses that never claim render exactly the
    // pre-PR-4 surface — no claim control is offered without
    // a host behind it (the asset set itself rides on the
    // Aave position, where the read put it).
    watchOnly: Boolean = false,
    confirmingReward: ClaimableReward? = null,
    claimFeeText: String? = null,
    claimPreparing: Boolean = false,
    claimPrepareError: String? = null,
    claimBusy: Boolean = false,
    claimMessage: String? = null,
    onAskClaim: (ClaimableReward) -> Unit = {},
    onCancelClaim: () -> Unit = {},
    onRetryClaimPrepare: (ClaimableReward) -> Unit = {},
    onConfirmClaim: (ClaimableReward) -> Unit = {},
    // BUGFIX B4b (WB-15): emergency exits, defaulted empty so
    // fixtures render exactly the pre-B4b surface.
    exits: List<PositionExit> = emptyList(),
    confirmingExit: PositionExit? = null,
    exitFeeText: String? = null,
    exitPreparing: Boolean = false,
    exitPrepareError: String? = null,
    exitBusy: Boolean = false,
    exitAck: Boolean = false,
    onAskExit: (PositionExit) -> Unit = {},
    onCancelExit: () -> Unit = {},
    onExitAck: (Boolean) -> Unit = {},
    onConfirmExit: (PositionExit) -> Unit = {},
    // OP-R11-ACTIONS: Cosmos staking actions. Defaulted off —
    // fixtures and the watch surface render the read-only
    // section exactly as before.
    cosmosActionsEnabled: Boolean = false,
    onCosmosStake: (com.bawa.wallet.ui.CosmosStakingChainUi) -> Unit = {},
    onCosmosClaim: (com.bawa.wallet.ui.CosmosStakingChainUi) -> Unit = {},
    onCosmosUnstake: (
        com.bawa.wallet.ui.CosmosStakingChainUi,
        com.bawa.wallet.nonevm.CosmosDelegation,
    ) -> Unit = { _, _ -> },
    onCosmosMove: (
        com.bawa.wallet.ui.CosmosStakingChainUi,
        com.bawa.wallet.nonevm.CosmosDelegation,
    ) -> Unit = { _, _ -> },
) {
    var showCoverage by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier.fillMaxSize().padding(Spacing.lg)
            .verticalScroll(rememberScrollState())
            .testTag("positions-screen"),
    ) {
        // B3 (§19): one header species; Refresh is the one
        // header action, labelled for a11y, verdict below it.
        HouseTopBar(
            title = stringResource(R.string.common_positions),
            onBack = onBack,
        ) {
            HouseIconButton(
                icon = com.bawa.wallet.ui.icons.AppIcons.RefreshOutline,
                contentDescription = stringResource(R.string.common_refresh),
                enabled = !loading,
                testTag = "positions-refresh",
                onClick = onRetry,
            )
        }
        // B4 verdict first: empty and error never contradict.
        if (snapshot != null) {
            val failedCount = listOf(snapshot.aave, snapshot.lido, snapshot.uniswap)
                .count { it is ProtocolOutcome.Failed } +
                (cosmosStaking?.chains?.count { it.failed } ?: 0)
            // Round 3: the populated verdict duplicated the
            // "Positions" title ("Your positions" under it).
            // Title + Total hero carry that state; the
            // verdict line remains where it carries facts
            // (failed / partial / empty).
            // FIX-ALL BH-511/217: one verdict decision —
            // failed legs (incl. Cosmos) outrank the
            // Ethereum-only empty state, never contradict it.
            val verdict = when (
                PositionsPolicy.verdict(failedCount, snapshot.allEmpty)
            ) {
                PositionsPolicy.Verdict.COULDNT_CHECK ->
                    stringResource(R.string.positions_couldnt_check_everything)
                PositionsPolicy.Verdict.NO_POSITIONS,
                PositionsPolicy.Verdict.NONE -> null
            }
            if (verdict != null) {
                Spacer(Modifier.height(Spacing.sm))
                // VA-38: status line, not headline.
                // Wave9: a failed/partial verdict is a status
                // heading, not metadata — full ink.
                Text(
                    verdict,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() }.testTag("positions-verdict"),
                )
            }
        }
        if (stale && snapshot != null) {
            Spacer(Modifier.height(Spacing.xs))
            Text(
                stringResource(
                    if (loading) {
                        R.string.positions_last_known_checking
                    } else {
                        R.string.positions_last_known_couldnt
                    },
                    SimpleDateFormat("d MMM HH:mm", Locale.US)
                        .format(Date(snapshot.readAtMillis)),
                ),
                // Wave9: staleness decides whether figures
                // can be trusted — bodyMedium, full ink.
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("positions-stale-label"),
            )
        }
        Spacer(Modifier.height(Spacing.lg))
        if (claimMessage != null) {
            HouseBanner(text = claimMessage)
            Spacer(Modifier.height(Spacing.lg))
        }
        when {
            snapshot == null && loading -> {
                val loadingLabel = stringResource(R.string.positions_loading)
                Column(modifier = Modifier.semantics { contentDescription = loadingLabel }) {
                    SkeletonPositionCards()
                }
            }
            snapshot == null -> {
                // R3 (gap #4/#6): error is its own state with
                // art and one action; heading/tag preserved.
                HouseStateBlock(
                    heading = stringResource(R.string.positions_couldn_t_check_positions),
                    detail = stringResource(R.string.positions_check_connection),
                    actionLabel = stringResource(R.string.common_retry),
                    actionTestTag = "positions-retry-all",
                    onAction = onRetry,
                    art = { EmptyStateArt(EmptyScene.ERROR) },
                )
            }
            else -> PositionsSnapshotContent(
                failedCount = listOf(
                    snapshot.aave, snapshot.lido, snapshot.uniswap,
                ).count { it is ProtocolOutcome.Failed } +
                    (cosmosStaking?.chains?.count { it.failed } ?: 0),
                snapshot = snapshot,
                hideBalances = hideBalances,
                fiatDisplay = fiatDisplay,
                onRetry = onRetry,
                onOpenCoverage = { showCoverage = true },
                // Stale snapshot never enables a claim.
                watchOnly = watchOnly || stale,
                confirmingReward = confirmingReward,
                claimFeeText = claimFeeText,
                claimPreparing = claimPreparing,
                claimPrepareError = claimPrepareError,
                claimBusy = claimBusy,
                onAskClaim = onAskClaim,
                onCancelClaim = onCancelClaim,
                onRetryClaimPrepare = onRetryClaimPrepare,
                onConfirmClaim = onConfirmClaim,
                exits = exits,
                confirmingExit = confirmingExit,
                exitFeeText = exitFeeText,
                exitPreparing = exitPreparing,
                exitPrepareError = exitPrepareError,
                exitBusy = exitBusy,
                exitAck = exitAck,
                onAskExit = onAskExit,
                onCancelExit = onCancelExit,
                onExitAck = onExitAck,
                onConfirmExit = onConfirmExit,
            )
        }
        // IMPORTEDB8 (R11): Cosmos staking — below the EVM
        // protocols, and rendered even when the EVM snapshot
        // failed (the reads are independent).
        if (cosmosStaking != null) {
            Spacer(Modifier.height(Spacing.xl))
            // C3 item 11: same card species as EVM protocols.
            HouseGroupCard {
            CosmosStakingSection(
                cosmosStaking, hideBalances,
                actionsEnabled = cosmosActionsEnabled,
                onStake = onCosmosStake,
                onClaim = onCosmosClaim,
                onUnstake = onCosmosUnstake,
                onMove = onCosmosMove,
            )
            }
        }
    }
    if (showCoverage && snapshot != null) {
        // DS-2: the house sheet container owns the rung-2
        // ground (G6's rule), scrim and detents.
        HouseSheet(onDismissRequest = { showCoverage = false }) {
            PositionsCoverageSheetContent(
                snapshot = snapshot,
                countOnceNames = countOnceNames(snapshot),
                cosmosStaking = cosmosStaking,
            )
        }
    }
}

/**
 * VU7: the Coverage sheet — every disclosure that used to be
 * a paragraph on the Positions surface, verbatim, one tap
 * from the Coverage chip: the coverage line itself, the
 * per-protocol read states, the incentives exclusion (when
 * Aave was read), the count-once notice (when wrappers are
 * held as tokens) and the Lido accrual explainer (when Lido
 * was read). Extracted so the exact texts are fixture-testable
 * (the DataDetailsContent precedent).
 *
 * DU-7: the sheet's title is "What's included" (the surface
 * word); everything under it — the coverage line, the
 * sections, the read line with its block number — is the
 * VU7 sheet, verbatim.
 */
@Composable
fun PositionsCoverageSheetContent(
    snapshot: PositionsSnapshot,
    countOnceNames: List<String>,
    cosmosStaking: com.bawa.wallet.ui.CosmosStakingUi? = null,
) {
    val statePosition = stringResource(R.string.positions_state_position)
    val stateNoPosition = stringResource(R.string.positions_state_no_position)
    val stateCouldntCheck = stringResource(R.string.positions_state_couldnt_check)
    fun stateWord(outcome: ProtocolOutcome<*>): String = when (outcome) {
        is ProtocolOutcome.Ok -> statePosition
        is ProtocolOutcome.Empty -> stateNoPosition
        is ProtocolOutcome.Failed -> stateCouldntCheck
    }
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .houseSheetPadding()
            .testTag("positions-coverage-sheet"),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        HouseSheetTitle(stringResource(R.string.positions_what_s_included))
        Text(
            PositionsPolicy.COVERAGE_LINE,
// Wave25: explicit full ink.
            color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.bodyMedium,
        )
        HouseSectionLabel(stringResource(R.string.positions_protocols))
        HouseGroupCard {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                HouseInfoRow(PositionsDeployments.AAVE_NAME, stateWord(snapshot.aave), /* Wave26: fitted whole */ reflow = true)
                HouseInfoRow(PositionsDeployments.LIDO_NAME, stateWord(snapshot.lido), /* Wave26: fitted whole */ reflow = true)
                HouseInfoRow(PositionsDeployments.UNISWAP_NAME, stateWord(snapshot.uniswap), /* Wave26: fitted whole */ reflow = true)
                // FIX-ALL BH-217/511: Cosmos staking shown on
                // the main screen is named here too.
                cosmosStaking?.chains?.forEach { chain ->
                    HouseInfoRow(
                        chain.name,
                        when {
                            chain.failed -> stateCouldntCheck
                            chain.delegations.isNotEmpty() -> statePosition
                            else -> stateNoPosition
                        },
                        reflow = true,
                    )
                }
            }
        }
        if (snapshot.aave is ProtocolOutcome.Ok) {
            HouseSectionLabel(stringResource(R.string.positions_not_in_the_total))
            Text(
                PositionsPolicy.INCENTIVES_EXCLUSION_LINE,
// Wave25: explicit full ink.
                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (countOnceNames.isNotEmpty()) {
            HouseSectionLabel(stringResource(R.string.positions_counted_once))
            Text(
                PositionsPolicy.countOnceNotice(countOnceNames),
// Wave25: explicit full ink.
                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (snapshot.lido is ProtocolOutcome.Ok) {
            HouseSectionLabel(stringResource(R.string.positions_about_lido))
            Text(
                PositionsPolicy.LIDO_EXPLAINER,
// Wave25: explicit full ink.
                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodyMedium,
            )
        }
        ReadLine(snapshot)
        Spacer(Modifier.height(Spacing.sm))
    }
}

@Composable
private fun PositionsSnapshotContent(
    snapshot: PositionsSnapshot,
    failedCount: Int = 0,
    hideBalances: Boolean,
    fiatDisplay: FiatDisplay,
    onRetry: () -> Unit,
    onOpenCoverage: () -> Unit,
    // PR-4: claim state, forwarded to the Aave section.
    watchOnly: Boolean = false,
    confirmingReward: ClaimableReward? = null,
    claimFeeText: String? = null,
    claimPreparing: Boolean = false,
    claimPrepareError: String? = null,
    claimBusy: Boolean = false,
    onAskClaim: (ClaimableReward) -> Unit = {},
    onCancelClaim: () -> Unit = {},
    onRetryClaimPrepare: (ClaimableReward) -> Unit = {},
    onConfirmClaim: (ClaimableReward) -> Unit = {},
    exits: List<PositionExit> = emptyList(),
    confirmingExit: PositionExit? = null,
    exitFeeText: String? = null,
    exitPreparing: Boolean = false,
    exitPrepareError: String? = null,
    exitBusy: Boolean = false,
    exitAck: Boolean = false,
    onAskExit: (PositionExit) -> Unit = {},
    onCancelExit: () -> Unit = {},
    onExitAck: (Boolean) -> Unit = {},
    onConfirmExit: (PositionExit) -> Unit = {},
) {
    fun fiat(usd: BigDecimal?): String? = usd?.let {
        BalancePrivacy.mask(
            FiatMoney.formatAmount(it, fiatDisplay.currency, fiatDisplay.rate),
            hideBalances,
        )
    }

    val aaveOk = (snapshot.aave as? ProtocolOutcome.Ok)?.value
    val lidoOk = (snapshot.lido as? ProtocolOutcome.Ok)?.value
    val uniOk = (snapshot.uniswap as? ProtocolOutcome.Ok)?.value
    val anyFailed = snapshot.aave is ProtocolOutcome.Failed ||
        snapshot.lido is ProtocolOutcome.Failed ||
        snapshot.uniswap is ProtocolOutcome.Failed
    val totals = PositionsPolicy.totals(
        aaveFailed = snapshot.aave is ProtocolOutcome.Failed,
        aaveNetUsd = aaveOk?.netUsd,
        lidoUsd = lidoOk?.valueUsd,
        lidoUnpriced = lidoOk?.unpriced == true,
        uniswapUsd = uniOk?.positions?.takeIf { it.isNotEmpty() }
            ?.sumOf { it.usdValue ?: BigDecimal.ZERO },
        uniswapUnpriced = uniOk?.positions?.any { it.unpriced } == true,
        anyProtocolFailed = anyFailed,
    )

    // DU-7: the one disclosure chip — "What's included" —
    // sits at the spec's place (§5.7): after the protocol
    // blocks, above the read line (in the empty state,
    // directly under the empty line). The VU7 "Counted
    // once" chip is deleted as a surface element: the
    // notice is the sheet's own "Counted once" section,
    // and the chip only duplicated its table of contents.
    val chip = PositionsPolicy.coverageChip(anyFailed, totals.partial)

    if (snapshot.allEmpty) {
        // MK-2: the bespoke empty-positions scene (the line
        // itself is the policy's, unchanged).
        // C3 item 11: compact empty — one line, no art gap
        // pushing Refresh/Cosmos below the fold.
        HouseGroupCard {
            Column(
                modifier = Modifier.fillMaxWidth()
                    .padding(vertical = Spacing.md),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Text(
                    // FIX-ALL BH-511: scoped when a leg failed.
                    PositionsPolicy.emptyHeading(failedCount),
// Wave25: explicit full ink.
                    color = MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() }
                        .testTag("positions-empty-label"),
                )
                Text(
                    PositionsPolicy.EMPTY_LINE,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = Int.MAX_VALUE,
                )
            }
        }
        Spacer(Modifier.height(Spacing.md))
        IncludedChipRow(chip, onOpenCoverage)
        Spacer(Modifier.height(Spacing.xs))
        ReadLine(snapshot, showBlock = false)
        // FIX-ALL BH-217: one Refresh only — the header's.
        // The duplicate empty-state Refresh is removed.
        return
    }

    // PR-4 (plan 5.2): health first. When any debt position
    // is NEAR or BELOW its liquidation threshold, the health
    // line — the policy's own line, verbatim — renders ahead
    // of the total: the riskiest figure on the screen
    // outranks the combined one. The Aave section below
    // keeps its own health row; this is the same fact at the
    // top of the screen, not a second calculation.
    val healthAlertBand = aaveOk?.let {
        PositionsPolicy.healthAlertBand(it.healthFactorRaw, it.hasDebt)
    }
    val healthAlertLine = aaveOk?.let {
        PositionsPolicy.healthAlertLine(it.healthFactorRaw, it.hasDebt)
    }
    if (healthAlertBand != null && healthAlertLine != null) {
        HouseBanner(
            text = healthAlertLine,
            tone = if (healthAlertBand == PositionsPolicy.HealthBand.BELOW) {
                HouseBannerTone.DANGER
            } else {
                HouseBannerTone.CAUTION
            },
            testTag = "positions-health-alert",
        )
        Spacer(Modifier.height(Spacing.lg))
    }

    // ----- total -----
    // Makeover IV B3 (§19): total/verdict hero — brand
    // gradient panel, figure first, APY/partial as chips.
    // A withheld total never wears the hero: sober panel.
    if (snapshot.anyPosition || totals.withheld) {
        Box(
            modifier = Modifier.fillMaxWidth()
                .clip(MaterialTheme.shapes.large)
                .then(
                    if (totals.withheld) Modifier.background(MaterialTheme.colorScheme.surfaceVariant)
                    else Modifier.background(heroGradientBrush()),
                )
                .padding(horizontal = Spacing.lg, vertical = Spacing.xl),
        ) {
        // Wave30: Box ground content ink explicit.
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides if (totals.withheld) MaterialTheme.colorScheme.onSurface else com.bawa.wallet.ui.theme.OverlayColors.OnBrand,
        ) {
        Column {
        Text(
            stringResource(R.string.common_total),
            style = MaterialTheme.typography.titleMedium,
            // Wave16: withheld Total label full ink.
            color = if (totals.withheld) {
                MaterialTheme.colorScheme.onSurface
            } else {
                com.bawa.wallet.ui.theme.OverlayColors.OnBrand
            },
        )
        Spacer(Modifier.height(Spacing.xs))
        if (totals.withheld) {
            Text(stringResource(R.string.positions_total_unavailable_aave_v3_couldn_t_be_checked_so_debt_may_be),
// Wave25: explicit full ink.
                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag("positions-total"),
            )
        } else {
            HouseMonoFigure(
                // DL-259: the house null-fiat treatment (the
                // no-figure mark), never an empty headline.
                // Step 3: hero figure grouped ($11,750.00,
                // not $11750.00) — formatGrouped is the
                // hero shape; rows keep plain formatAmount.
                totals.netUsd?.let {
                    BalancePrivacy.mask(
                        FiatMoney.formatGrouped(it, fiatDisplay.currency, fiatDisplay.rate),
                        hideBalances,
                    )
                } ?: "—",
                style = MaterialTheme.typography.headlineLarge,
                color = com.bawa.wallet.ui.theme.OverlayColors.OnBrand,
                modifier = Modifier.testTag("positions-total"),
            )
            // C3 item 11: figures first — supplied/borrowed
            // ride in the hero when Aave was read.
            if (aaveOk != null) {
                Spacer(Modifier.height(Spacing.sm))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
                    modifier = Modifier.testTag("positions-hero-figures"),
                ) {
                    Text(
                        stringResource(R.string.positions_supplied) + " " +
                            BalancePrivacy.mask(
                                FiatMoney.formatGrouped(
                                    aaveOk.collateralUsd,
                                    fiatDisplay.currency, fiatDisplay.rate,
                                ),
                                hideBalances,
                            ),
                        style = MaterialTheme.typography.titleMedium
                            .asFigures(),
                        color = com.bawa.wallet.ui.theme
                            .OverlayColors.OnBrand,
                    )
                    Text(
                        stringResource(R.string.positions_borrowed) + " " +
                            BalancePrivacy.mask(
                                FiatMoney.formatGrouped(
                                    aaveOk.debtUsd,
                                    fiatDisplay.currency, fiatDisplay.rate,
                                ),
                                hideBalances,
                            ),
                        style = MaterialTheme.typography.titleMedium
                            .asFigures(),
                        color = com.bawa.wallet.ui.theme
                            .OverlayColors.OnBrand,
                    )
                }
            }
            // REDO C7 Partial pill deleted; What's included chip is the door
            // BUGFIX B4b (RSRCH-308): blended APY, labelled
            // with its source; withheld when a leg is unpriced.
            val blended = aaveOk?.let {
                PositionsPolicy.blendedApy(
                    it.assets,
                    otherPositionsHeld = lidoOk != null || uniOk != null,
                )
            }
            if (blended != null) {
                Spacer(Modifier.height(Spacing.sm))
                // B3: APY is a figure with its source — pill,
                // not a sentence under the total.
                Text(
                    (if (blended.partial) {
                        PositionsPolicy.BLENDED_APY_PARTIAL_LABEL
                    } else {
                        PositionsPolicy.BLENDED_APY_LABEL
                    }) + ": " + blended.percentText,
                    style = MaterialTheme.typography.titleMedium,
                    color = com.bawa.wallet.ui.theme.OverlayColors.OnBrand,
                    modifier = Modifier.testTag("positions-blended-apy"),
                )
            }
        }
        }
        }
        }
        Spacer(Modifier.height(Spacing.lg))
    }

    // ----- Aave -----
    if (snapshot.aave !is ProtocolOutcome.Empty) {
    // DEEP POLISH / DP-A: the protocol's header + figures
    // sit in a GroupCard (the home/token group-card system);
    // every row, figure, gate and the claim flow inside are
    // byte-identical - only the ground changes.
    HouseGroupCard {
        ProtocolHeader(PositionsDeployments.AAVE_NAME, com.bawa.wallet.ui.theme.HubTint.INDIGO)
        Spacer(Modifier.height(Spacing.md))
    when (val aave = snapshot.aave) {
        is ProtocolOutcome.Failed -> CouldntCheck(PositionsDeployments.AAVE_NAME, "positions-retry-aave", onRetry)
        is ProtocolOutcome.Empty -> NoPositionLine(PositionsDeployments.AAVE_NAME)
        is ProtocolOutcome.Ok -> AaveSection(
            aave.value, hideBalances, fiatDisplay,
            watchOnly = watchOnly,
            confirmingReward = confirmingReward,
            claimFeeText = claimFeeText,
            claimPreparing = claimPreparing,
            claimPrepareError = claimPrepareError,
            claimBusy = claimBusy,
            onAskClaim = onAskClaim,
            onCancelClaim = onCancelClaim,
            onRetryClaimPrepare = onRetryClaimPrepare,
            onConfirmClaim = onConfirmClaim,
        )
    }
    }
    }
    Spacer(Modifier.height(Spacing.lg))

    // ----- Lido -----
    if (snapshot.lido !is ProtocolOutcome.Empty) {
    HouseGroupCard {
        ProtocolHeader(PositionsDeployments.LIDO_NAME, com.bawa.wallet.ui.theme.HubTint.TEAL)
        Spacer(Modifier.height(Spacing.md))
    when (val lido = snapshot.lido) {
        is ProtocolOutcome.Failed -> CouldntCheck(PositionsDeployments.LIDO_NAME, "positions-retry-lido", onRetry)
        is ProtocolOutcome.Empty -> NoPositionLine(PositionsDeployments.LIDO_NAME)
        is ProtocolOutcome.Ok -> LidoSection(lido.value, hideBalances, fiatDisplay)
    }
    }
    }
    Spacer(Modifier.height(Spacing.lg))

    // ----- Uniswap v3 -----
    if (snapshot.uniswap !is ProtocolOutcome.Empty) {
    HouseGroupCard {
        ProtocolHeader(PositionsDeployments.UNISWAP_NAME, com.bawa.wallet.ui.theme.HubTint.VIOLET)
        Spacer(Modifier.height(Spacing.md))
    when (val uni = snapshot.uniswap) {
        is ProtocolOutcome.Failed -> CouldntCheck(PositionsDeployments.UNISWAP_NAME, "positions-retry-uniswap", onRetry)
        is ProtocolOutcome.Empty -> NoPositionLine(PositionsDeployments.UNISWAP_NAME)
        is ProtocolOutcome.Ok -> UniswapSection(uni.value, hideBalances, fiatDisplay)
    }
    }
    }
    // C3 item 11: empty protocols collapse to one row —
    // no three "No position" cards. Failed/held keep cards.
    val emptyProtocols = buildList {
        if (snapshot.aave is ProtocolOutcome.Empty) {
            add(PositionsDeployments.AAVE_NAME)
        }
        if (snapshot.lido is ProtocolOutcome.Empty) {
            add(PositionsDeployments.LIDO_NAME)
        }
        if (snapshot.uniswap is ProtocolOutcome.Empty) {
            add(PositionsDeployments.UNISWAP_NAME)
        }
    }
    if (emptyProtocols.isNotEmpty()) {
        Spacer(Modifier.height(Spacing.lg))
        HouseGroupCard(
            contentPadding = androidx.compose.foundation.layout
                .PaddingValues(
                    horizontal = Spacing.lg, vertical = Spacing.xs,
                ),
        ) {
            HouseRow(
                title = stringResource(
                    R.string.positions_no_positions_protocols,
                    emptyProtocols.joinToString(" · "),
                ),
                titleMaxLines = Int.MAX_VALUE,
                minHeight = SizeTokens.TouchTarget,
                verticalPadding = Spacing.xs,
                testTag = "positions-empty-protocols",
            )
        }
    }
    Spacer(Modifier.height(Spacing.lg))

    // BUGFIX B4b (WB-15): emergency exit for known positions.
    if (exits.isNotEmpty()) {
        HouseSectionLabel(PositionsPolicy.EXIT_SECTION_LABEL)
        Spacer(Modifier.height(Spacing.xs))
        // Wave9: emergency-exit consequence, not metadata.
        Text(
            PositionsPolicy.EXIT_LINE,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(Spacing.sm))
        exits.forEach { exit ->
            if (confirmingExit == exit) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Text(exitConfirmLabel(exit), color = MaterialTheme.colorScheme.onSurface, /* Wave25 explicit full ink */ style = MaterialTheme.typography.titleMedium)
                    when {
                        exitPreparing -> Text(stringResource(R.string.common_checking),
// Wave25: explicit full ink.
                            color = MaterialTheme.colorScheme.onSurface,
                                                        style = MaterialTheme.typography.bodyMedium,
                        )
                        exitPrepareError != null -> Text(
                            exitPrepareError,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("positions-exit-error"),
                        )
                        exitFeeText != null -> Text(
                            stringResource(R.string.positions_network_fee_amount, exitFeeText),
// Wave25: explicit full ink.
                            color = MaterialTheme.colorScheme.onSurface,
                                                        style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.testTag("positions-exit-fee"),
                        )
                    }
                    HouseAckRow(
                        text = PositionsPolicy.EXIT_ACK_LABEL,
                        checked = exitAck,
                        onCheckedChange = onExitAck,
                        testTag = "positions-exit-ack",
                    )
                    HousePrimaryButton(
                        label = stringResource(R.string.positions_confirm_exit),
                        blockerLabel = if (!exitAck) stringResource(R.string.positions_tick_to_continue) else stringResource(R.string.positions_checking_fee),
                        enabled = exitAck && !exitBusy && !exitPreparing &&
                            exitPrepareError == null && exitFeeText != null,
                        working = exitPreparing || exitBusy,
                        testTag = "positions-exit-confirm",
                        onClick = { onConfirmExit(exit) },
                    )
                    HouseTextButton(
                        label = stringResource(R.string.common_cancel),
                        onClick = onCancelExit,
                    )
                }
            } else {
                HouseSecondaryButton(
                    // D4: entry door ≤3 words; the full
                    // consequence label stays the confirm
                    // title above (never shortened there).
                    label = exitButtonLabel(exit),
                    enabled = !exitBusy,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "positions-exit-ask",
                    onClick = { onAskExit(exit) },
                )
            }
            Spacer(Modifier.height(Spacing.sm))
        }
        Spacer(Modifier.height(Spacing.lg))
    }

    IncludedChipRow(chip, onOpenCoverage)
    Spacer(Modifier.height(Spacing.xs))
    ReadLine(snapshot, showBlock = false)
}

/**
 * DU-7 (§5.7): the unified protocol header — icon disc +
 * titleMedium name, the §4.2 row grammar — retiring the
 * caps SectionLabels the sections opened with. The disc
 * carries the protocol's initial (the initials-tile
 * precedent of the Discover directory): the app bundles
 * no protocol logo set, and none is fetched or invented.
 */
@Composable
private fun ProtocolHeader(
    name: String,
    tint: com.bawa.wallet.ui.theme.HubTint =
        com.bawa.wallet.ui.theme.HubTint.INDIGO,
) {
    // Makeover IV B3 (§19): each protocol carries its own
    // hub-tint identity (measured glyph variants, HubTintTest)
    // instead of one Ethereum tint for all three. DU-7's
    // rule stands: initial only, no invented logo set.
    // Wave38: protocol disc aligns with the first name line.
    Row(verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically) {
        Box(
            // Step 4 round 2: solid identity disc (DiscColors),
            // not the pale tint wash.
            modifier = Modifier.size(SizeTokens.IconDisc).clip(CircleShape)
                .background(
                    com.bawa.wallet.ui.theme.HubTintColors.solidFor(tint),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                name.take(1),
                style = MaterialTheme.typography.titleMedium,
                color = com.bawa.wallet.ui.theme.DiscColors.onDisc(
                    com.bawa.wallet.ui.theme.HubTintColors.solidFor(tint),
                ),
            )
        }
        Spacer(Modifier.width(Spacing.md))
        Text(name, color = MaterialTheme.colorScheme.onSurface, /* Wave25 explicit full ink */ style = MaterialTheme.typography.titleMedium, /* Wave38: protocol name identity uncapped, weighted */ maxLines = Int.MAX_VALUE, modifier = Modifier.weight(1f).semantics { heading() })
    }
}

/** DU-7: the surface's one disclosure chip (see above). */
@Composable
private fun IncludedChipRow(
    chip: PositionsPolicy.CoverageChip,
    onOpenCoverage: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        HouseStatusPill(
            text = PositionsPolicy.coverageChipLabel(chip),
            tone = when (chip) {
                PositionsPolicy.CoverageChip.COMPLETE -> ChipTone.NEUTRAL
                // FIX-ALL BH-S04: no yellow partial; the
                // label words carry the state.
                PositionsPolicy.CoverageChip.PARTIAL -> ChipTone.NEUTRAL
                PositionsPolicy.CoverageChip.INCOMPLETE -> ChipTone.FAILED
            },
            modifier = Modifier.testTag("positions-coverage-chip"),
            wrapLabel = true,
            onClick = onOpenCoverage,
        )
    }
}

@Composable
private fun ReadLine(snapshot: PositionsSnapshot, showBlock: Boolean = true) {
    val time = SimpleDateFormat("HH:mm", Locale.US).format(Date(snapshot.readAtMillis))
    // DU-7 (§5.7, glossary §4.4): the surface footer is the
    // time alone; the block number lives in the Coverage
    // sheet's read line (showBlock stays true there).
    Text(
        if (showBlock && snapshot.blockNumber > 0) {
            stringResource(
                R.string.positions_updated_block, time, snapshot.blockNumber,
            )
        } else {
            stringResource(R.string.positions_updated, time)
        },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
        // Wave38: read line uncapped explicit.
        maxLines = Int.MAX_VALUE,
    )
}

@Composable
private fun CouldntCheck(protocolName: String, retryTag: String, onRetry: () -> Unit) {
    // B3: failed read = one line + Retry, never a card of
    // its own dominating the protocol section.
    // Wave9: gap so the line never touches Retry at
    // 320dp/font2; top-aligned when it wraps.
    Row(verticalAlignment = Alignment.Top) {
        Text(
            PositionsPolicy.couldntCheckLine(protocolName),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(Spacing.sm))
        HouseSecondaryButton(
            label = stringResource(R.string.common_retry),
            testTag = retryTag,
            onClick = onRetry,
        )
    }
}

@Composable
private fun NoPositionLine(protocolName: String) {
    Text(
        stringResource(R.string.positions_no_position_protocol, protocolName),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
        // Wave38: no-position verdict uncapped explicit.
        maxLines = Int.MAX_VALUE,
    )
}

@Composable
private fun AaveSection(
    position: AavePosition,
    hideBalances: Boolean,
    fiatDisplay: FiatDisplay,
    // PR-4: claim state (see PositionsContent). Defaulted so
    // the section renders its pre-PR-4 form — figures only —
    // whenever no host wires the claim.
    watchOnly: Boolean = false,
    confirmingReward: ClaimableReward? = null,
    claimFeeText: String? = null,
    claimPreparing: Boolean = false,
    claimPrepareError: String? = null,
    claimBusy: Boolean = false,
    onAskClaim: (ClaimableReward) -> Unit = {},
    onCancelClaim: () -> Unit = {},
    onRetryClaimPrepare: (ClaimableReward) -> Unit = {},
    onConfirmClaim: (ClaimableReward) -> Unit = {},
) {
    fun fiat(usd: BigDecimal): String = BalancePrivacy.mask(
        FiatMoney.formatAmount(usd, fiatDisplay.currency, fiatDisplay.rate),
        hideBalances,
    )
    // MK-4: money rows take the mono role (the token page's
    // position figures have since MK-1); rates and the health
    // factor are ratios, not money, and stay Inter below.
    HouseInfoRow(stringResource(R.string.positions_supplied), fiat(position.collateralUsd), valueMono = true, reflow = true)
    HouseInfoRow(
        stringResource(R.string.positions_borrowed),
        if (position.debtUsd.signum() == 0) fiat(position.debtUsd)
        else "−" + fiat(position.debtUsd),
        valueMono = true, reflow = true,
    )
    HouseInfoRow(stringResource(R.string.positions_net), fiat(position.netUsd), valueStrong = true, valueMono = true, reflow = true)
    // DS-6 (mapping S16): the health gauge beside the worded
    // line — Magic's circular progress + COSS's Meter as shape
    // only. The words stay primary (the line above is
    // unchanged, verbatim); the arc's sweep and band come from
    // HealthGaugePolicy over the same raw factor, and NO_DEBT
    // (no number exists) earns no gauge.
    val healthGauge = com.bawa.wallet.positions.HealthGaugePolicy.gauge(
        position.healthFactorRaw, position.hasDebt,
    )
    // Wave38: health arc aligns with the first health line.
    Row(verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            // Step 3: number on the row, verdict under it —
            // the one-line form wrapped end-aligned into
            // three ragged lines. Same words, split at
            // the policy's own separator.
            val healthNumber = PositionsPolicy.healthDisplay(
                position.healthFactorRaw, position.hasDebt,
            )
            HouseInfoRow(
                stringResource(R.string.positions_health_factor),
                healthNumber ?: PositionsPolicy.healthLine(
                    position.healthFactorRaw, position.hasDebt,
                ),
                reflow = true,
            )
            if (healthNumber != null) {
                Text(
                    PositionsPolicy.healthWords(
                        PositionsPolicy.healthBand(
                            position.healthFactorRaw, position.hasDebt,
                        ),
                    ),
                    // Wave9: liquidation verdict words are
                    // the safety fact — bodyMedium, full ink.
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    // Wave38: health verdict words uncapped.
                    maxLines = Int.MAX_VALUE,
                )
            }
        }
        if (healthGauge != null) {
            Spacer(Modifier.width(Spacing.md))
            com.bawa.wallet.ui.SweepArc(
                fraction = healthGauge.fraction,
                color = when (healthGauge.band) {
                    com.bawa.wallet.positions.PositionsPolicy.HealthBand.BELOW ->
                        MaterialTheme.colorScheme.error
                    com.bawa.wallet.positions.PositionsPolicy.HealthBand.NEAR ->
                        com.bawa.wallet.ui.theme.SemanticColors.Warning
                    else -> com.bawa.wallet.ui.theme.successColor()
                },
                modifier = Modifier.testTag("positions-health-gauge"),
            )
        }
    }
    if (!position.assetsKnown) {
        Spacer(Modifier.height(Spacing.xs))
        Text(stringResource(R.string.positions_per_asset_detail_couldn_t_be_read),
            // Wave9: partial-read warning, not metadata.
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
    position.assets.forEach { asset ->
        Spacer(Modifier.height(Spacing.md))
        androidx.compose.material3.HorizontalDivider(
                // Wave34: divider thickness house hairline.
                thickness = Spacing.hairline,color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.height(Spacing.md))
        // Wave9: symbol and state never collide; collateral
        // is a state, so it wears the house status pill.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            // Wave38: collateral pill aligns with the first asset line.
            verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically,
        ) {
            // Wave21 capture: asset identity titleMedium,
            // fitted whole (long symbol broke mid-token
            // at 320dp/font2.0 as plain Text).
            HouseFittedToken(
                text = asset.symbol,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f).padding(end = Spacing.sm),
            )
            if (asset.collateral == true) {
                HouseStatusPill(
                    text = stringResource(R.string.positions_collateral),
                    tone = ChipTone.NEUTRAL,
                    wrapLabel = true,
                )
            }
        }
        if (asset.suppliedRaw.signum() > 0) {
            HouseInfoRow(
                stringResource(R.string.positions_supplied),
                BalancePrivacy.mask(
                    formatTokenAmount(asset.suppliedRaw, asset.decimals, asset.symbol) +
                        (asset.suppliedUsd?.let {
                            " · " + FiatMoney.formatAmount(it, fiatDisplay.currency, fiatDisplay.rate)
                        } ?: stringResource(R.string.positions_unpriced_suffix)),
                    hideBalances,
                ),
                valueMono = true, reflow = true,
            )
            HouseInfoRow(stringResource(R.string.positions_supply_rate), PositionsPolicy.ratePercent(asset.supplyRateRay), /* Wave26: fitted whole */ reflow = true)
        }
        if (asset.borrowedRaw.signum() > 0) {
            HouseInfoRow(
                stringResource(R.string.positions_borrowed),
                BalancePrivacy.mask(
                    formatTokenAmount(asset.borrowedRaw, asset.decimals, asset.symbol) +
                        (asset.borrowedUsd?.let {
                            " · " + FiatMoney.formatAmount(it, fiatDisplay.currency, fiatDisplay.rate)
                        } ?: stringResource(R.string.positions_unpriced_suffix)),
                    hideBalances,
                ),
                valueMono = true, reflow = true,
            )
            HouseInfoRow(stringResource(R.string.positions_borrow_rate), PositionsPolicy.ratePercent(asset.borrowRateRay), /* Wave26: fitted whole */ reflow = true)
        }
    }
    if (position.claimable.isNotEmpty()) {
        Spacer(Modifier.height(Spacing.md))
        // Wave21: claimable heading titleMedium.
        Text(stringResource(R.string.positions_claimable_incentives), color = MaterialTheme.colorScheme.onSurface, /* Wave25 explicit full ink */ style = MaterialTheme.typography.titleMedium, /* Wave38: claimable heading uncapped */ maxLines = Int.MAX_VALUE)
        position.claimable.forEach { reward ->
            HouseInfoRow(
                reward.symbol,
                BalancePrivacy.mask(
                    // P-2: a reward whose token metadata missed
                    // in both sources has no honest denomination
                    // — the amount is withheld in words, never
                    // rendered with the fallback's fabricated
                    // decimals. The Claim action below is
                    // unaffected: its calldata carries the raw
                    // read amount, not this display figure.
                    if (reward.decimalsKnown) {
                        formatTokenAmount(reward.rawAmount, reward.decimals, reward.symbol)
                    } else {
                        PositionsPolicy.UNKNOWN_AMOUNT_LINE
                    },
                    hideBalances,
                ),
                valueMono = true, reflow = true,
            )
            // PR-4 (plan 5.4): the claim action the list was
            // missing. Offered per PositionsPolicy.claimOffered
            // — a proved positive amount, the retained asset
            // set, and an account that can sign. Asking
            // prepares the transaction (the host's state
            // machine); the confirm row below is the review:
            // the prepared fee stands before Confirm can
            // enable, exactly the AUD-100 revoke grammar.
            if (PositionsPolicy.claimOffered(reward, position.claimAssets, watchOnly)) {
                if (confirmingReward == reward) {
                    if (claimFeeText != null) {
                        HouseInfoRow(stringResource(R.string.positions_network_fee_up_to), claimFeeText, valueMono = true, /* Wave26: fitted whole */ reflow = true)
                    }
                    if (claimPrepareError != null) {
                        // Honest failure state: the
                        // preparation's own reason, in the
                        // row, with a way to retry — Confirm
                        // stays disabled, so the claim cannot
                        // be signed blind.
                        Text(
                            claimPrepareError,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            // Wave43: claim error uncapped.
                            maxLines = Int.MAX_VALUE,
                        )
                    }
                    HousePrimaryButton(
                        label = stringResource(R.string.positions_confirm_claim),
                        enabled = PositionsPolicy.claimConfirmEnabled(
                            claimPreparing, claimFeeText, claimPrepareError, claimBusy,
                        ),
                        working = claimPreparing || claimBusy,
                        testTag = "positions-claim-confirm",
                        onClick = { onConfirmClaim(reward) },
                    )
                    // Wave43: claim retry row align.
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically) {
                        if (claimPrepareError != null) {
                            HouseSecondaryButton(
                                label = stringResource(R.string.common_try_again),
                                enabled = !claimBusy,
                                testTag = "positions-claim-retry",
                                onClick = { onRetryClaimPrepare(reward) },
                            )
                        }
                        HouseTextButton(
                            label = stringResource(R.string.common_cancel),
                            enabled = !claimBusy,
                            onClick = onCancelClaim,
                        )
                    }
                } else {
                    HouseSecondaryButton(
                        label = stringResource(R.string.positions_claim),
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "positions-claim-${reward.symbol}",
                        onClick = { onAskClaim(reward) },
                    )
                }
            }
        }
    }
}

@Composable
private fun LidoSection(
    position: LidoPosition,
    hideBalances: Boolean,
    fiatDisplay: FiatDisplay,
) {
    val unpriced = stringResource(R.string.positions_unpriced)
    fun fiat(usd: BigDecimal?): String = usd?.let {
        FiatMoney.formatAmount(it, fiatDisplay.currency, fiatDisplay.rate)
    } ?: unpriced
    if (position.stEthRaw.signum() > 0) {
        HouseInfoRow(
            "stETH",
            BalancePrivacy.mask(
                formatTokenAmount(position.stEthRaw, 18, "stETH") + " · " + fiat(position.stEthUsd),
                hideBalances,
            ),
            valueMono = true, reflow = true,
        )
    }
    if (position.wstEthRaw.signum() > 0) {
        HouseInfoRow(
            "wstETH",
            BalancePrivacy.mask(
                formatTokenAmount(position.wstEthRaw, 18, "wstETH") + " · " + fiat(position.wstEthUsd),
                hideBalances,
            ),
            valueMono = true, reflow = true,
        )
        position.stEthPerWstEthRaw?.let { perToken ->
            val wstUnits = BigDecimal(position.wstEthRaw).movePointLeft(18)
            val equivalent = wstUnits * BigDecimal(perToken).movePointLeft(18)
            HouseInfoRow(
                stringResource(R.string.positions_in_steth),
                BalancePrivacy.mask(
                    stringResource(
                        R.string.positions_amount_steth,
                        equivalent.setScale(6, java.math.RoundingMode.DOWN)
                            .stripTrailingZeros().toPlainString(),
                    ),
                    hideBalances,
                ),
                valueMono = true, reflow = true,
            )
        }
    }
    // VU7: the accrual explainer that stood here moved to the
    // Coverage sheet (PositionsPolicy.LIDO_EXPLAINER, verbatim).
}

@Composable
private fun UniswapSection(
    positions: UniPositions,
    hideBalances: Boolean,
    fiatDisplay: FiatDisplay,
) {
    if (positions.truncated) {
        Text(
            stringResource(
                R.string.positions_showing_first,
                com.bawa.wallet.positions.PositionsService.MAX_UNI_POSITIONS,
            ),
            // Wave9: truncation notice is a completeness
            // fact — bodyMedium, full ink.
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(Spacing.sm))
    }
    positions.positions.forEach { position ->
        Column(modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.sm)) {
            // VU7: the position's state is a chip beside its
            // title, not a paragraph line under it.
            val (state, stateTone) = when {
                !position.hasLiquidity ->
                    stringResource(R.string.positions_no_active_liquidity) to ChipTone.NEUTRAL
                position.inRange == null ->
                    stringResource(R.string.positions_pool_state_unread) to ChipTone.FAILED
                position.inRange == true ->
                    stringResource(R.string.positions_in_range) to ChipTone.OK
                else -> stringResource(R.string.positions_out_of_range) to ChipTone.WARNING
            }
            HouseValuePair(
                leading = {
                    Text(
                        stringResource(
                            R.string.positions_uni_title,
                            position.tokenId.toString(),
                            position.token0Symbol,
                            position.token1Symbol,
                            position.feeText,
                        ),
                        // Wave21: position identity titleMedium.
// Wave25: explicit full ink.
                        color = MaterialTheme.colorScheme.onSurface,
                                                style = MaterialTheme.typography.titleMedium,
                    )
                },
                trailing = { HouseStatusPill(text = state, tone = stateTone, wrapLabel = true) },
            )
            Spacer(Modifier.height(Spacing.xs))
            if (position.hasLiquidity && position.inRange == false) {
                Text(stringResource(R.string.positions_not_earning_new_swap_fees),
                    // Wave9: earning consequence, not metadata.
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (position.amount0Units != null && position.amount1Units != null) {
                val amounts = unitsText(position.amount0Units, position.token0Symbol) +
                    " · " + unitsText(position.amount1Units, position.token1Symbol)
                val value = position.usdValue?.let {
                    " · " + FiatMoney.formatAmount(it, fiatDisplay.currency, fiatDisplay.rate)
                } ?: if (position.unpriced) stringResource(R.string.positions_unpriced_suffix) else ""
                HouseInfoRow(stringResource(R.string.positions_liquidity), BalancePrivacy.mask(amounts + value, hideBalances), valueMono = true, reflow = true)
            }
            // P-2: the owed row is gated on amountsKnown — on a
            // metadata double miss the owed legs were computed
            // with fabricated decimals and are withheld with the
            // position's other amounts (the Liquidity row above
            // is already withheld by its null amounts).
            if (position.amountsKnown &&
                (position.owed0Units.signum() > 0 || position.owed1Units.signum() > 0)
            ) {
                val parts = mutableListOf<String>()
                if (position.owed0Units.signum() > 0) {
                    parts.add(unitsText(position.owed0Units, position.token0Symbol))
                }
                if (position.owed1Units.signum() > 0) {
                    parts.add(unitsText(position.owed1Units, position.token1Symbol))
                }
                HouseInfoRow(
                    stringResource(R.string.positions_owed_tokens),
                    BalancePrivacy.mask(parts.joinToString(" · "), hideBalances),
                    valueMono = true, reflow = true,
                )
            }
        }
    }
}

private fun unitsText(units: BigDecimal, symbol: String): String =
    units.setScale(6, java.math.RoundingMode.DOWN).stripTrailingZeros().toPlainString() +
        " " + symbol

/**
 * IMPORTEDB8 (R11): the Cosmos staking section — delegations and
 * claimable rewards per chain, read-only. Title-only rows:
 * the chain and its total delegated; the per-validator
 * breakdown and the rewards line sit under it. A chain
 * whose read failed is named as failed (never rendered as
 * empty). Figures mask under hide-balances exactly as
 * the protocol cards do. OP-R11-ACTIONS: supported chains
 * carry Stake / Claim / Unstake / Move affordances when a
 * host wires them; unsupported kinds never do.
 */
@Composable
private fun CosmosStakingSection(
    state: com.bawa.wallet.ui.CosmosStakingUi,
    hideBalances: Boolean,
    actionsEnabled: Boolean = false,
    onStake: (com.bawa.wallet.ui.CosmosStakingChainUi) -> Unit = {},
    onClaim: (com.bawa.wallet.ui.CosmosStakingChainUi) -> Unit = {},
    onUnstake: (
        com.bawa.wallet.ui.CosmosStakingChainUi,
        com.bawa.wallet.nonevm.CosmosDelegation,
    ) -> Unit = { _, _ -> },
    onMove: (
        com.bawa.wallet.ui.CosmosStakingChainUi,
        com.bawa.wallet.nonevm.CosmosDelegation,
    ) -> Unit = { _, _ -> },
) {
    Column(
        modifier = Modifier.fillMaxWidth().testTag("positions-cosmos-staking"),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        HouseSectionLabel(stringResource(R.string.positions_cosmos_staking))
        if (state.loading && state.chains.isEmpty()) {
            Text(stringResource(R.string.common_checking),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            return@Column
        }
        val failed = state.chains.filter { it.failed }
        // OP-R11-ACTIONS: with actions on, every supported
        // chain is listed (staking starts from zero); without
        // them the section is the read-only held list it was.
        // Unsupported kinds (RUNE/CACAO/NOBLE) never carry an
        // action affordance — held rows stay read-only.
        val shown = state.chains.filter { chain ->
            !chain.failed && (
                chain.delegations.isNotEmpty() ||
                    chain.unbonding.isNotEmpty() ||
                    (actionsEnabled &&
                        chain.kind in com.bawa.wallet.nonevm
                            .CosmosStakingPolicy.SUPPORTED_KINDS)
                )
        }
        shown.forEachIndexed { chainIndex, chain ->
            val supported = chain.kind in com.bawa.wallet.nonevm
                .CosmosStakingPolicy.SUPPORTED_KINDS
            val totalRaw = chain.delegations.fold(java.math.BigInteger.ZERO) { acc, d ->
                acc + d.rawAmount
            }
            // D11: one row grammar — identity disc, title,
            // figure, action trailing on the same line.
            // Before: title alone, then "Stake" indented on
            // its own line under a void (D9 capture), five
            // chains of sparse stacked text.
            Row(
                modifier = Modifier.fillMaxWidth(),
                // Wave38: avatar/Stake align with the first chain line.
                verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically,
            ) {
                TokenAvatar(chain.symbol, 0L, avatarSize = SizeTokens.IconDisc)
                Spacer(Modifier.width(Spacing.md))
                HouseValuePair(
                    modifier = Modifier.weight(1f),
                    leading = { Text(chain.name, color = MaterialTheme.colorScheme.onSurface, /* Wave25 explicit full ink */ style = MaterialTheme.typography.titleMedium, /* Wave38: chain name identity uncapped */ maxLines = Int.MAX_VALUE) },
                    trailing = {
                        if (chain.delegations.isNotEmpty()) {
                            Text(
                                BalancePrivacy.mask(
                                    formatTokenAmount(totalRaw, chain.decimals, chain.symbol),
                                    hideBalances,
                                ),
                                // Wave9: delegated total is a
                                // figure — tabular digits.
// Wave25: explicit full ink.
                                color = MaterialTheme.colorScheme.onSurface,
                                                                style = MaterialTheme.typography
                                    .bodyMedium.asFigures(),
                            )
                        }
                    },
                )
                if (actionsEnabled && supported) {
                    Spacer(Modifier.width(Spacing.sm))
                    HouseSecondaryButton(
                        label = stringResource(R.string.positions_stake),
                        testTag = "cosmos-stake-${chain.kind}",
                        onClick = { onStake(chain) },
                    )
                }
            }
            chain.delegations.forEach { delegation ->
                HouseInfoRow(
                    "${delegation.validatorAddress.take(16)}…${delegation.validatorAddress.takeLast(6)}",
                    BalancePrivacy.mask(
                        formatTokenAmount(
                            delegation.rawAmount, chain.decimals, chain.symbol,
                        ),
                        hideBalances,
                    ),
                    modifier = Modifier.padding(start = Spacing.lg),
                    valueMono = true, reflow = true,
                )
                if (actionsEnabled && supported) {
                    HouseChipRow(modifier = Modifier.padding(start = Spacing.lg)) {
                        HouseSecondaryButton(
                            label = stringResource(R.string.positions_unstake),
                            testTag = "cosmos-unstake-${chain.kind}-" +
                                delegation.validatorAddress.takeLast(6),
                            onClick = { onUnstake(chain, delegation) },
                        )
                        HouseSecondaryButton(
                            label = stringResource(R.string.positions_move),
                            testTag = "cosmos-move-${chain.kind}-" +
                                delegation.validatorAddress.takeLast(6),
                            onClick = { onMove(chain, delegation) },
                        )
                    }
                }
            }
            chain.unbonding.forEach { entry ->
                HouseInfoRow(
                    stringResource(
                        R.string.positions_unbonding_until,
                        entry.completionTime.take(10),
                    ),
                    BalancePrivacy.mask(
                        formatTokenAmount(
                            entry.rawAmount, chain.decimals, chain.symbol,
                        ),
                        hideBalances,
                    ),
                    modifier = Modifier.padding(start = Spacing.lg),
                    valueMono = true, reflow = true,
                )
            }
            if (chain.rewardsRaw.signum() > 0) {
                val rewardsText = chain.rewardsRaw
                    .movePointLeft(chain.decimals)
                    .setScale(6, java.math.RoundingMode.DOWN)
                    .stripTrailingZeros().toPlainString() + " " + chain.symbol
                HouseInfoRow(
                    stringResource(R.string.positions_claimable_rewards),
                    BalancePrivacy.mask(rewardsText, hideBalances),
                    modifier = Modifier.padding(start = Spacing.lg),
                    valueMono = true, reflow = true,
                )
            }
            if (actionsEnabled && supported && chain.rewardsRaw.signum() > 0) {
                // Wave9: align with the indented reward row.
                Row(modifier = Modifier.padding(start = Spacing.lg)) {
                    HouseSecondaryButton(
                        label = stringResource(R.string.positions_claim_rewards),
                        testTag = "cosmos-claim-${chain.kind}",
                        onClick = { onClaim(chain) },
                    )
                }
            }
            // Wave9: dividers between chains only, never a
            // trailing rule under the last chain.
            if (chainIndex < shown.lastIndex) {
                androidx.compose.material3.HorizontalDivider(
                // Wave34: divider thickness house hairline.
                thickness = Spacing.hairline,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
        }
        if (failed.isNotEmpty()) {
            Text(
                stringResource(R.string.positions_couldnt_check_everything), // names in Details
                // Wave9: failed staking read is an error
                // fact — bodyMedium, not metadata size.
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                // REDO C7 neutral
                maxLines = Int.MAX_VALUE,
            )
        }
    }
}

/**
 * OP-R11-ACTIONS: one staking ask from the section rows.
 * [sourceValidator] is the undelegate/redelegate source;
 * [bondedRaw] its bonded figure at ask time (the prepare
 * re-reads it fresh — this only bounds the form).
 */
data class CosmosStakeAsk(
    val kind: String,
    val name: String,
    val symbol: String,
    val decimals: Int,
    val action: com.bawa.wallet.nonevm.CosmosStakeAction,
    val sourceValidator: String? = null,
    val bondedRaw: BigInteger? = null,
)

/** The plain verb for a staking action (review + swipe label). */
@Composable
internal fun cosmosStakeVerb(
    action: com.bawa.wallet.nonevm.CosmosStakeAction,
): String = when (action) {
    com.bawa.wallet.nonevm.CosmosStakeAction.DELEGATE ->
        stringResource(R.string.positions_stake)
    com.bawa.wallet.nonevm.CosmosStakeAction.UNDELEGATE ->
        stringResource(R.string.positions_unstake)
    com.bawa.wallet.nonevm.CosmosStakeAction.REDELEGATE ->
        stringResource(R.string.positions_move_stake)
    com.bawa.wallet.nonevm.CosmosStakeAction.CLAIM_REWARDS ->
        stringResource(R.string.positions_claim_rewards)
}

/** SA-01: swipe label per action (grammar is locale-owned,
 *  never "Swipe to " + a lowercased English verb). */
@Composable
private fun cosmosStakeSwipeLabel(
    action: com.bawa.wallet.nonevm.CosmosStakeAction,
): String = when (action) {
    com.bawa.wallet.nonevm.CosmosStakeAction.DELEGATE ->
        stringResource(R.string.positions_swipe_stake)
    com.bawa.wallet.nonevm.CosmosStakeAction.UNDELEGATE ->
        stringResource(R.string.positions_swipe_unstake)
    com.bawa.wallet.nonevm.CosmosStakeAction.REDELEGATE ->
        stringResource(R.string.positions_swipe_move_stake)
    com.bawa.wallet.nonevm.CosmosStakeAction.CLAIM_REWARDS ->
        stringResource(R.string.positions_swipe_claim_rewards)
}

/** SA-06: build a Cosmos stake request only when every
 *  input its action needs is present. A selection/amount
 *  cleared between the tap and prepare (or a claim list
 *  that emptied) yields null — the sheet shows its plain
 *  couldn't-prepare line — instead of a force-unwrap crash
 *  on a money screen. Pure, so the null cases are pinned
 *  by ContinuationBatch6HygieneTest. */
internal fun cosmosStakeRequestOrNull(
    action: com.bawa.wallet.nonevm.CosmosStakeAction,
    selectedValidator: String?,
    sourceValidator: String?,
    amountRaw: BigInteger?,
    claimValidators: List<String>?,
): com.bawa.wallet.nonevm.CosmosStakeRequest? = when (action) {
    com.bawa.wallet.nonevm.CosmosStakeAction.DELEGATE ->
        if (selectedValidator != null && amountRaw != null) {
            com.bawa.wallet.nonevm.CosmosStakeRequest.delegate(
                selectedValidator, amountRaw,
            )
        } else {
            null
        }
    com.bawa.wallet.nonevm.CosmosStakeAction.UNDELEGATE ->
        if (sourceValidator != null && amountRaw != null) {
            com.bawa.wallet.nonevm.CosmosStakeRequest.undelegate(
                sourceValidator, amountRaw,
            )
        } else {
            null
        }
    com.bawa.wallet.nonevm.CosmosStakeAction.REDELEGATE ->
        if (sourceValidator != null && selectedValidator != null &&
            amountRaw != null
        ) {
            com.bawa.wallet.nonevm.CosmosStakeRequest.redelegate(
                sourceValidator, selectedValidator, amountRaw,
            )
        } else {
            null
        }
    com.bawa.wallet.nonevm.CosmosStakeAction.CLAIM_REWARDS ->
        claimValidators?.takeIf { it.isNotEmpty() }?.let {
            com.bawa.wallet.nonevm.CosmosStakeRequest.claimRewards(it)
        }
}

/**
 * OP-R11-ACTIONS: the staking sheet — pick a validator (no
 * preselection, the SolanaStake house rule), enter an amount
 * or read the claim list, prepare, then review action /
 * validator / amount / fee before a fully-gated swipe (tap
 * alternative beside it) broadcasts. Errors are plain first;
 * the node's raw wording sits behind Details. After
 * broadcast the sheet polls confirmations and refreshes the
 * section once the transaction lands.
 */
@Composable
private fun CosmosStakeSheet(
    vm: WalletViewModel,
    ask: CosmosStakeAsk,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    // SA-01: callback-assigned user errors resolve here.
    val context = androidx.compose.ui.platform.LocalContext.current
    val needsPicker = ask.action ==
        com.bawa.wallet.nonevm.CosmosStakeAction.DELEGATE ||
        ask.action ==
        com.bawa.wallet.nonevm.CosmosStakeAction.REDELEGATE
    val isClaim = ask.action ==
        com.bawa.wallet.nonevm.CosmosStakeAction.CLAIM_REWARDS
    var validators by remember(ask) {
        mutableStateOf<List<com.bawa.wallet.nonevm.CosmosValidator>?>(null)
    }
    var validatorsFailed by remember(ask) { mutableStateOf(false) }
    var validatorReload by remember(ask) { mutableStateOf(0) }
    var query by remember(ask) { mutableStateOf("") }
    var selected by remember(ask) {
        mutableStateOf<com.bawa.wallet.nonevm.CosmosValidator?>(null)
    }
    var claimRewards by remember(ask) {
        mutableStateOf<List<com.bawa.wallet.nonevm.CosmosValidatorReward>?>(null)
    }
    var claimFailed by remember(ask) { mutableStateOf(false) }
    var claimReload by remember(ask) { mutableStateOf(0) }
    var amountText by remember(ask) { mutableStateOf("") }
    var review by remember(ask) {
        mutableStateOf<WalletViewModel.CosmosStakeReviewUi?>(null)
    }
    var preparing by remember(ask) { mutableStateOf(false) }
    var busy by remember(ask) { mutableStateOf(false) }
    var ack by remember(ask) { mutableStateOf(false) }
    var error by remember(ask) { mutableStateOf<String?>(null) }
    var errorRaw by remember(ask) { mutableStateOf<String?>(null) }
    var showDetails by remember(ask) { mutableStateOf(false) }
    var broadcastHash by remember(ask) { mutableStateOf<String?>(null) }
    var confirmations by remember(ask) { mutableStateOf<Long?>(null) }

    LaunchedEffect(ask, validatorReload) {
        if (!needsPicker) return@LaunchedEffect
        validatorsFailed = false
        runCatching { vm.cosmosValidators(ask.kind) }.fold(
            onSuccess = { validators = it },
            onFailure = { validatorsFailed = true },
        )
    }
    LaunchedEffect(ask, claimReload) {
        if (!isClaim) return@LaunchedEffect
        claimFailed = false
        runCatching { vm.cosmosRewardsByValidator(ask.kind) }.fold(
            onSuccess = { claimRewards = it },
            onFailure = { claimFailed = true },
        )
    }
    LaunchedEffect(broadcastHash) {
        val hash = broadcastHash ?: return@LaunchedEffect
        var polls = 0
        while (polls < 40) {
            val count = runCatching {
                vm.cosmosConfirmations(ask.kind, hash)
            }.getOrNull()
            if (count != null) confirmations = count
            if (count != null && count >= 1L) {
                vm.refreshCosmosStaking()
                break
            }
            polls++
            kotlinx.coroutines.delay(5_000)
        }
    }

    val amountRaw = remember(amountText, ask.decimals) {
        com.bawa.wallet.ui.parseAmount(amountText, ask.decimals)
    }
    val claimSelection = claimRewards?.let {
        com.bawa.wallet.ui.cosmosClaimSelection(it)
    }
    val canPrepare = !preparing && !busy && broadcastHash == null &&
        when {
            isClaim -> claimSelection?.first?.isNotEmpty() == true
            needsPicker -> selected != null &&
                amountRaw != null && amountRaw.signum() > 0
            else -> amountRaw != null && amountRaw.signum() > 0
        }
    val needsAck = ask.action ==
        com.bawa.wallet.nonevm.CosmosStakeAction.UNDELEGATE
    val canBroadcast = review != null && !busy && broadcastHash == null &&
        (!needsAck || ack)

    fun prepare() {
        // SA-06: snapshot every input once; a missing one
        // surfaces the plain couldn't-prepare line (the
        // canPrepare gate should have prevented the tap,
        // but state can clear between tap and prepare).
        val request = cosmosStakeRequestOrNull(
            action = ask.action,
            selectedValidator = selected?.operatorAddress,
            sourceValidator = ask.sourceValidator,
            amountRaw = amountRaw,
            claimValidators = claimSelection?.first
                ?.map { it.validatorAddress },
        ) ?: run {
            error = context.getString(R.string.positions_couldnt_prepare)
            return
        }
        preparing = true
        error = null
        errorRaw = null
        scope.launch {
            runCatching { vm.cosmosStakePrepare(ask.kind, request) }.fold(
                onSuccess = { review = it },
                onFailure = {
                    // CosmosStakeException copy is wallet-
                    // authored plain copy at every throw site
                    // (verified SA-19); routed through the
                    // scrub anyway so a future raw interpolation
                    // can never reach the primary line. Anything
                    // else keeps its (scrubbed) wording behind
                    // Details under a plain primary line.
                    if (it is com.bawa.wallet.nonevm.CosmosStakeException ||
                        it is com.bawa.wallet.ui.StepUpRequiredException
                    ) {
                        error = com.bawa.wallet.ui.CleanErrors.details(it.message).resolve(context)
                    } else {
                        error = context.getString(R.string.positions_couldnt_prepare)
                        errorRaw = it.message
                    }
                },
            )
            preparing = false
        }
    }

    fun broadcast() {
        val prepared = review ?: return
        if (!canBroadcast) return
        busy = true
        error = null
        errorRaw = null
        vm.cosmosStakeBroadcast(prepared) { result ->
            busy = false
            result.fold(
                onSuccess = { broadcastHash = it },
                onFailure = {
                    val chain = com.bawa.wallet.nonevm.CosmosChains
                        .byKind(ask.kind)
                    error = if (chain != null) {
                        com.bawa.wallet.nonevm.CosmosStakingErrors
                            .plain(chain, it.message ?: "")
                    } else {
                        context.getString(R.string.positions_network_rejected)
                    }
                    errorRaw = it.message
                    review = null
                    ack = false
                },
            )
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().houseSheetPadding()
            .verticalScroll(rememberScrollState())
            .testTag("cosmos-stake-sheet"),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Text(
            "${cosmosStakeVerb(ask.action)} · ${ask.symbol}",
// Wave25: explicit full ink.
            color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.titleLarge,
        )
        if (broadcastHash != null) {
            Text(
                stringResource(R.string.positions_sent_transaction, broadcastHash ?: ""),
// Wave25: explicit full ink.
                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag("cosmos-stake-sent"),
            )
            confirmations?.let { count ->
                    Text(
                        if (count >= 1L) stringResource(R.string.positions_confirmed) else stringResource(R.string.positions_confirming),
// Wave25: explicit full ink.
                        color = MaterialTheme.colorScheme.onSurface,
                                                style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.testTag(
                            "cosmos-stake-confirmations",
                        ),
                    )
                }
            HousePrimaryButton(label = stringResource(R.string.positions_done), onClick = onDismiss)
            return@Column
        }
        val prepared = review
        if (prepared == null) {
            if (needsPicker) {
                HouseSectionLabel(stringResource(R.string.positions_choose_validator))
                com.bawa.wallet.ui.HouseField(
                    value = query,
                    onValueChange = { query = it },
                    label = stringResource(R.string.positions_search_validators),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                        .testTag("cosmos-validator-search"),
                )
                when {
                    validatorsFailed -> Column {
                        Text(
                            stringResource(R.string.positions_couldnt_load_validators),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                        HouseSecondaryButton(
                            label = stringResource(R.string.common_retry),
                            onClick = { validatorReload += 1 },
                        )
                    }
                    validators == null -> Text(
                        stringResource(R.string.positions_loading_validators),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    else -> {
                        // SA-06: orEmpty — a list cleared
                        // mid-composition shows no matches,
                        // never a force-unwrap crash.
                        val shown = validators.orEmpty().filter { v ->
                            query.isBlank() ||
                                v.moniker.contains(query, ignoreCase = true) ||
                                v.operatorAddress.contains(
                                    query, ignoreCase = true,
                                )
                        }.filter {
                            it.operatorAddress.trim().lowercase() !=
                                ask.sourceValidator?.trim()?.lowercase()
                        }
                        // Wave9: the 25-row cap was silent —
                        // a visible ellipsis row says more
                        // validators exist beyond the cap.
                        val capped = shown.take(25)
                        capped.forEach { validator ->
                            val commission = validator.commissionRate?.let {
                                stringResource(
                                    R.string.positions_percent_commission,
                                    it.movePointRight(2)
                                        .setScale(1, java.math.RoundingMode.HALF_UP)
                                        .stripTrailingZeros().toPlainString(),
                                )
                            } ?: stringResource(R.string.positions_commission_unknown)
                            Column(
                                modifier = Modifier.fillMaxWidth()
                                    .heightIn(min = SizeTokens.TouchTarget)
                                    // Wave31: validator selectable
                                    // ripple clipped + paired ink.
                                    .clip(MaterialTheme.shapes.medium)
                                    .selectable(
                                        selected = selected?.operatorAddress ==
                                            validator.operatorAddress,
                                        interactionSource = null,
                                        indication = androidx.compose.material3.ripple(
                                            color = MaterialTheme.colorScheme.onSurface,
                                        ),
                                        enabled = !validator.jailed,
                                        role = androidx.compose.ui.semantics.Role.RadioButton,
                                    ) { selected = validator }
                                    .semantics(mergeDescendants = true) {}
                                    .padding(vertical = Spacing.sm)
                                    .testTag(
                                        "cosmos-validator-" +
                                            validator.operatorAddress.takeLast(6),
                                    ),
                            ) {
                                Text(
                                    validator.moniker.ifBlank {
                                        shortenMiddle(validator.operatorAddress)
                                    },
                                    // Wave21: validator identity titleMedium.
// Wave25: explicit full ink.
                                    color = MaterialTheme.colorScheme.onSurface,
                                                                        style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    if (validator.jailed) {
                                        stringResource(
                                            R.string.positions_validator_staked_jailed,
                                            commission,
                                            formatTokenAmount(
                                                validator.tokensBaseUnits,
                                                ask.decimals, ask.symbol,
                                            ),
                                        )
                                    } else {
                                        stringResource(
                                            R.string.positions_validator_staked,
                                            commission,
                                            formatTokenAmount(
                                                validator.tokensBaseUnits,
                                                ask.decimals, ask.symbol,
                                            ),
                                        )
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme
                                        .onSurface,
                                )
                                if (selected?.operatorAddress ==
                                    validator.operatorAddress
                                ) {
                                    Spacer(Modifier.height(Spacing.xs))
                                    HouseStatusPill(
                                        text = stringResource(R.string.positions_selected),
                                        tone = ChipTone.OK,
                                        wrapLabel = true,
                                    )
                                }
                            }
                        }
                        if (shown.size > capped.size) {
                            Text(
                                "…",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag(
                                    "cosmos-validator-more",
                                ),
                            )
                        }
                        if (shown.isEmpty()) {
                            Text(
                                stringResource(R.string.positions_no_validators_match),
                                style = MaterialTheme.typography.bodyMedium,
                                // Wave15: empty-state fact full ink.
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
            if (isClaim) {
                when {
                    claimFailed -> Column {
                        Text(
                            stringResource(R.string.positions_couldnt_load_rewards),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                        HouseSecondaryButton(
                            label = stringResource(R.string.common_retry),
                            onClick = { claimReload += 1 },
                        )
                    }
                    claimRewards == null -> Text(
                        stringResource(R.string.positions_loading_rewards),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    // SA-06: a null selection reads as the
                    // honest no-rewards line, not a crash.
                    claimSelection?.first.isNullOrEmpty() -> Text(
                        stringResource(R.string.positions_no_rewards_to_claim_yet),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    else -> {
                        claimSelection?.first.orEmpty().forEach { reward ->
                            HouseInfoRow(
                                shortenMiddle(reward.validatorAddress),
                                reward.rawAmount
                                    .movePointLeft(ask.decimals)
                                    .setScale(6, java.math.RoundingMode.DOWN)
                                    .stripTrailingZeros().toPlainString() +
                                    " " + ask.symbol,
                                valueMono = true,
                            
            /* Wave26: fitted whole */ reflow = true,
)
                        }
                        if ((claimSelection?.second ?: 0) > 0) {
                            Text(
                                stringResource(R.string.positions_claim_rest_second),
                                // Wave9: a second claim step is
                                // an action fact, not metadata.
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            } else {
                com.bawa.wallet.ui.HouseField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = stringResource(R.string.positions_amount_symbol, ask.symbol),
                    singleLine = true,
                    description = ask.bondedRaw?.let {
                        stringResource(
                            R.string.positions_staked_here,
                            formatTokenAmount(it, ask.decimals, ask.symbol),
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                        .testTag("cosmos-stake-amount"),
                )
            }
            error?.let { line ->
                Text(
                    line,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("cosmos-stake-error"),
                )
            }
            if (errorRaw != null) {
                HouseSecondaryButton(
                    label = stringResource(R.string.positions_details),
                    onClick = { showDetails = !showDetails },
                )
                if (showDetails) {
                    Text(
                        // SA-19: scrubbed diagnostic only —
                        // never raw exception/HTTP/host text.
                        com.bawa.wallet.ui.CleanErrors.details(errorRaw).resolve(context),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            HousePrimaryButton(
                label = stringResource(R.string.positions_review),
                blockerLabel = when {
                    needsPicker && selected == null ->
                        stringResource(R.string.positions_choose_validator)
                    isClaim -> stringResource(R.string.positions_no_rewards_yet)
                    else -> stringResource(R.string.positions_enter_amount)
                },
                enabled = canPrepare,
                working = preparing,
                testTag = "cosmos-stake-review",
                onClick = { prepare() },
            )
            HouseTextButton(label = stringResource(R.string.common_cancel), onClick = onDismiss)
        } else {
            HouseGroupCard {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            HouseInfoRow(stringResource(R.string.positions_action), cosmosStakeVerb(prepared.action), /* Wave26: fitted whole */ reflow = true)
            prepared.validatorAddress?.let {
                HouseInfoRow(
                    if (prepared.action ==
                        com.bawa.wallet.nonevm.CosmosStakeAction.REDELEGATE
                    ) {
                        stringResource(R.string.positions_from_validator)
                    } else {
                        stringResource(R.string.positions_validator)
                    },
                    selected?.moniker?.takeIf { m -> m.isNotBlank() }
                        ?: shortenMiddle(it),
                
            /* Wave26: fitted whole */ reflow = true,
)
            }
            prepared.destinationValidatorAddress?.let {
                HouseInfoRow(
                    stringResource(R.string.positions_to_validator),
                    selected?.moniker?.takeIf { m -> m.isNotBlank() }
                        ?: shortenMiddle(it),
                
            /* Wave26: fitted whole */ reflow = true,
)
            }
            if (isClaim) {
                HouseInfoRow(stringResource(R.string.positions_validators), prepared.claimValidatorCount.toString(), /* Wave26: fitted whole */ reflow = true)
                prepared.claimableRaw?.let {
                    HouseInfoRow(
                        stringResource(R.string.positions_rewards),
                        it.movePointLeft(ask.decimals)
                            .setScale(6, java.math.RoundingMode.DOWN)
                            .stripTrailingZeros().toPlainString() +
                            " " + ask.symbol,
                        valueMono = true,
                    
            /* Wave26: fitted whole */ reflow = true,
)
                }
            } else {
                prepared.amountBaseUnits?.let {
                    HouseInfoRow(
                        stringResource(R.string.positions_amount),
                        formatTokenAmount(it, ask.decimals, ask.symbol),
                        valueMono = true,
                    
            /* Wave26: fitted whole */ reflow = true,
)
                }
            }
            HouseInfoRow(
                stringResource(R.string.positions_network_fee),
                formatTokenAmount(
                    BigInteger.valueOf(prepared.feeBaseUnits),
                    ask.decimals, ask.symbol,
                ),
                valueMono = true,
            
            /* Wave26: fitted whole */ reflow = true,
)
            }
            }
            if (needsAck) {
                HouseBanner(
                    text = stringResource(R.string.positions_unbonding_locked),
                    tone = HouseBannerTone.CAUTION,
                )
                HouseAckRow(
                    text = stringResource(R.string.positions_ack_funds_locked),
                    checked = ack,
                    onCheckedChange = { ack = it },
                    testTag = "cosmos-stake-ack",
                )
            }
            error?.let { line ->
                Text(
                    line,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("cosmos-stake-error"),
                )
            }
            HousePrimaryButton(
                label = cosmosStakeVerb(prepared.action),
                blockerLabel = stringResource(R.string.positions_tick_to_continue),
                enabled = canBroadcast,
                working = busy,
                testTag = "cosmos-stake-confirm",
                onClick = { broadcast() },
            )
            SwipeToConfirm(
                label = cosmosStakeSwipeLabel(prepared.action),
                armed = canBroadcast,
                onConfirm = { broadcast() },
                testTagPrefix = "cosmos-stake-swipe",
            )
            HouseSecondaryButton(
                label = stringResource(R.string.positions_change),
                enabled = !busy,
                onClick = { review = null; ack = false },
            )
        }
    }
}
