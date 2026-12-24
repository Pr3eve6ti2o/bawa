package com.bawa.wallet.ui.screens
// Wave15: money/trust/identity/completeness full ink bodyMedium.

import com.bawa.wallet.ui.theme.SizeTokens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.bawa.wallet.R
import androidx.compose.ui.platform.testTag
import com.bawa.wallet.WalletApplication
import com.bawa.wallet.nonevm.Base58
import com.bawa.wallet.nonevm.SplHolding
import com.bawa.wallet.nonevm.StakePolicy
import com.bawa.wallet.nonevm.ValidatorPolicy
import com.bawa.wallet.send.ScreenLevel
import com.bawa.wallet.send.SendErrorPresentation
import com.bawa.wallet.swap.JupiterClient
import com.bawa.wallet.swap.JupiterPolicy
import com.bawa.wallet.ui.HouseField
import com.bawa.wallet.ui.WalletViewModel
import com.bawa.wallet.ui.formatTokenAmount
import com.bawa.wallet.ui.WorkingButtonContent
import java.math.BigDecimal
import java.math.BigInteger
import com.bawa.wallet.ui.theme.Spacing

/**
 * The Solana extras that make the SOL page act (G22–G24): the
 * SPL send form, the staking section + flow, and the Jupiter
 * swap surface. Hosted inside NonEvmScreen's SOL detail; the
 * SPL token detail routes here for its send form.
 */

// ---------- G22: SPL send ----------

/** Routes the SPL detail's send mode to the holding's send form. */
@Composable
fun SplSendRoute(
    vm: WalletViewModel,
    item: WalletViewModel.NonEvmUi,
    onDone: () -> Unit,
) {
    val holdings by vm.splHoldings.collectAsState()
    val holding = holdings.firstOrNull { it.account.mint == item.mint }
    if (holding == null) {
        Text(
            stringResource(R.string.solana_token_data_loading),
            style = MaterialTheme.typography.bodyMedium,
        )
        HouseTextButton(label = stringResource(R.string.solana_back), onClick = onDone)
    } else {
        SplSendForm(vm, holding, pinned = true, onDone = onDone)
    }
}

@Composable
fun SplSendForm(
    vm: WalletViewModel,
    holding: SplHolding,
    // D3 (§24): pinned only on the dedicated send route;
    // the inline SOL-detail expansion stays in its scroll.
    // (Declared before onDone so trailing-lambda callers
    // keep binding to onDone unchanged.)
    pinned: Boolean = false,
    onDone: () -> Unit,
) {
    var to by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val rawAmount = remember(amount, holding.account.decimals) {
        runCatching {
            com.bawa.wallet.ui.parseAmount(amount, holding.account.decimals)
        }.getOrNull()
    }
    val formContent: @Composable () -> Unit = {
    HouseSectionLabel(stringResource(R.string.solana_send_symbol, holding.symbol))
    // DS-3 (X6): house chrome; the balance line becomes
    // the amount field's description slot.
    HouseField(
        value = to, onValueChange = { to = it },
        label = stringResource(R.string.solana_recipient_address),
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("spl-recipient"),
    )
    Spacer(Modifier.height(Spacing.sm))
    HouseField(
        value = amount, onValueChange = { amount = it },
        label = stringResource(R.string.solana_amount_symbol, holding.symbol),
        singleLine = true,
        description = stringResource(R.string.solana_spl_balance_note, formatTokenAmount(holding.account.rawAmount, holding.account.decimals, holding.symbol)),
        modifier = Modifier.fillMaxWidth().testTag("spl-amount"),
    )
    message?.let {
        Spacer(Modifier.height(Spacing.sm))
        HouseBanner(text = it, tone = HouseBannerTone.CAUTION)
    }
    }
    val formFooter: @Composable () -> Unit = {
    Spacer(Modifier.height(Spacing.md))
    HousePrimaryButton(label = stringResource(R.string.solana_send_symbol, holding.symbol), enabled = !busy && Base58.isValidPubkey(to.trim()) && rawAmount != null &&
            (rawAmount ?: BigInteger.ZERO).signum() > 0 &&
            (rawAmount ?: BigInteger.ZERO) <= holding.account.rawAmount, working = busy, testTag = "spl-send-confirm", onClick = {
            val raw = rawAmount ?: return@HousePrimaryButton
            busy = true
            message = null
            vm.splSend(holding, to.trim(), raw) { result ->
                busy = false
                result.fold(
                    onSuccess = { sig ->
                        // Earned: splSend returns only after the
                        // signature confirms (awaitSignature).
                        message = context.getString(R.string.solana_confirmed_signature, sig.take(16))
                        to = ""
                        amount = ""
                    },
                    // F-03 / QA-002 family: raw RPC text goes
                    // to the log only — the surface gets the
                    // classified broadcast line, as NonEvm's
                    // SOL send already does.
                    onFailure = {
                        android.util.Log.w("SolanaExtras", "SPL send failed: ${it.javaClass.simpleName}")
                        message = SendErrorPresentation.broadcastLine(it.message, "SOL").resolve(context)
                    },
                )
            }
        })
    HouseTextButton(label = stringResource(R.string.solana_back), onClick = onDone)
    }
    if (pinned) {
        HouseFormScaffold(content = { formContent() }, footer = { formFooter() })
    } else {
        formContent()
        formFooter()
    }
}

// ---------- Sections on the SOL detail ----------

@Composable
fun SolanaSections(vm: WalletViewModel, solItem: WalletViewModel.NonEvmUi) {
    val holdings by vm.splHoldings.collectAsState()
    var splFocus by remember { mutableStateOf<SplHolding?>(null) }
    var showStake by remember { mutableStateOf(false) }
    var showSwap by remember { mutableStateOf(false) }

    val held = holdings.filter { it.account.rawAmount.signum() > 0 }
    if (held.isNotEmpty()) {
        Spacer(Modifier.height(Spacing.xl))
        HouseSectionLabel(stringResource(R.string.solana_tokens))
        Spacer(Modifier.height(Spacing.sm))
        // Makeover IV B5: token rows in one filled group.
        HouseGroupCard {
        held.forEach { holding ->
            // B5: one row grammar; Send/Close is the value.
            HouseRow(
                title = holding.name,
                subtitle = formatTokenAmount(
                    holding.account.rawAmount, holding.account.decimals, holding.symbol,
                ),
                // Wave7: held balance is a figure, not metadata.
                subtitleStrong = true,
                value = if (splFocus?.account?.mint == holding.account.mint) {
                    stringResource(R.string.solana_close)
                } else {
                    stringResource(R.string.solana_send)
                },
                leading = { TokenIconWithBadge(holding.symbol, -3L, holding.account.mint) },
                showDivider = true,
                testTag = "spl-row-${holding.symbol}",
                onClick = {
                    splFocus = if (splFocus?.account?.mint == holding.account.mint) {
                        null
                    } else {
                        holding
                    }
                },
            )
        }
        }
        splFocus?.let { holding ->
            Spacer(Modifier.height(Spacing.sm))
            // PR-2: the mint's authority signals — the SPL
            // token's security section, on its detail surface
            // (the expanded holding; see the PR-2 branch
            // file's recorded deviation). Above the send form:
            // the checks describe the token being sent.
            SplSecurityBlock(vm, holding.account.mint)
            Spacer(Modifier.height(Spacing.lg))
            SplSendForm(vm, holding) { splFocus = null }
        }
    }

    Spacer(Modifier.height(Spacing.xl))
    HouseSectionLabel(stringResource(R.string.solana_staking), Modifier.testTag("sol-staking-section"))
    Spacer(Modifier.height(Spacing.sm))
    StakeSection(vm, solItem, expanded = showStake) { showStake = !showStake }
    Spacer(Modifier.height(Spacing.lg))
    HouseSectionLabel(stringResource(R.string.solana_swap))
    Spacer(Modifier.height(Spacing.sm))
    if (!showSwap) {
        HouseSecondaryButton(label = stringResource(R.string.solana_swap_tokens), modifier = Modifier.fillMaxWidth(), testTag = "sol-swap-open", onClick = { showSwap = true })
    } else {
        SolanaSwapContent(vm, solItem) { showSwap = false }
    }
}

/**
 * PR-2: the SPL mint's security signals (TokenSecurityPolicy's
 * Solana set — mint/freeze authority read exactly from the
 * mint account; holder signals as chips, the app's Solana
 * reads carry no holder source). Renders nothing until the
 * VM's per-mint state exists for THIS mint, so a stale mint's
 * signals can never stand under another token's name.
 */
@Composable
private fun SplSecurityBlock(vm: WalletViewModel, mint: String) {
    val security by vm.splSecurity.collectAsState()
    LaunchedEffect(mint) { vm.loadSplSecurity(mint) }
    val ui = security?.takeIf { it.assetKey == mint } ?: return
    TokenSecuritySection(security = ui, label = stringResource(R.string.solana_token_checks), sectionTag = "spl-security")
}

// ---------- G23: staking ----------

@Composable
private fun StakeSection(
    vm: WalletViewModel,
    solItem: WalletViewModel.NonEvmUi,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val stakeAccounts by vm.stakeAccounts.collectAsState()
    LaunchedEffect(solItem.address) {
        vm.refreshStaking()
        vm.loadValidators()
    }
    if (stakeAccounts.isNotEmpty()) {
        stakeAccounts.forEach { stake ->
            StakeAccountRow(vm, stake)
            Spacer(Modifier.height(Spacing.sm))
        }
    }
    // UI2-9: the native block leads the section — its note
    // above its button, so the working action explains itself
    // before it asks for the tap. (The note used to sit below
    // the button, under a headline for the unavailable
    // product, leaving what Stake SOL stakes through unclear.)
    if (!expanded) {
        // Makeover IV B5: staking as a position panel —
        // honest note verbatim, action inside the panel.
        HouseGroupCard {
            Text(
                stringResource(R.string.solana_native_staking_note),
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(Spacing.sm))
            HousePrimaryButton(label = stringResource(R.string.solana_stake_sol), testTag = "sol-stake-open", onClick = onToggle)
        }
    } else {
        StakeFlow(vm, solItem, onToggle)
    }
    // Liquid staking exists in the choice architecture so the
    // absence is honest (research decision D1): shown, disabled
    // — a muted row under the native block carrying its own
    // not-available marker, not the section's headline (UI2-9).
    Spacer(Modifier.height(Spacing.lg))
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            // Wave7: row species — titleMedium title,
            // metadata note (was bodyLarge/bodyMedium full
            // ink, outranking the working staking panel).
            Text(
                stringResource(R.string.solana_liquid_staking_marinade),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                stringResource(R.string.solana_liquid_staking_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(Modifier.width(Spacing.md))
        HouseStatusPill(
            text = stringResource(R.string.solana_not_available_yet),
            tone = ChipTone.NEUTRAL,
            wrapLabel = true,
        )
    }
}

@Composable
private fun StakeAccountRow(vm: WalletViewModel, stake: WalletViewModel.StakeUi) {
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmDeactivate by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val info = stake.info
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.solana_staked_amount, formatTokenAmount(BigInteger.valueOf(info.delegatedStake), 9, "SOL")),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    stringResource(
                        R.string.solana_validator_state,
                        // Wave7: a truncated voter says so.
                        info.voter?.let { it.take(8) + "…" } ?: "—",
                        when (stake.state) {
                            com.bawa.wallet.nonevm.StakeState.ACTIVE ->
                                stringResource(R.string.solana_state_active)
                            com.bawa.wallet.nonevm.StakeState.ACTIVATING ->
                                stringResource(R.string.solana_state_activating)
                            com.bawa.wallet.nonevm.StakeState.DEACTIVATING ->
                                stringResource(R.string.solana_state_deactivating)
                            com.bawa.wallet.nonevm.StakeState.INACTIVE ->
                                stringResource(R.string.solana_state_inactive)
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            // DS-6 (mapping S27): the stake arc beside the state
            // word — Magic's circular progress over the stake
            // program's own activation accounting
            // (StakeArcPolicy: warmed-up share while activating,
            // released share while deactivating). The word stays
            // primary; a state whose picture couldn't be read
            // renders no arc, never a guessed fraction.
            com.bawa.wallet.nonevm.StakeArcPolicy.arc(
                stake.state, stake.activation, info.delegatedStake,
            )?.let { arc ->
                Spacer(Modifier.width(Spacing.md))
                com.bawa.wallet.ui.SweepArc(
                    fraction = arc.fraction,
                    color = MaterialTheme.colorScheme.primary,
                    arcSize = SizeTokens.ArcSmall,
                    strokeWidth = SizeTokens.ArcStroke,
                    modifier = Modifier.testTag("stake-state-arc"),
                )
            }
        }
        // Wave7: the action block never sits flush under
        // the title/state lines.
        Spacer(Modifier.height(Spacing.sm))
        when {
            stake.locked -> Text(
                stringResource(R.string.solana_stake_locked),
                style = MaterialTheme.typography.bodyMedium,
            )
            stake.state == com.bawa.wallet.nonevm.StakeState.ACTIVE ||
                stake.state == com.bawa.wallet.nonevm.StakeState.ACTIVATING -> {
                if (!confirmDeactivate) {
                    HouseSecondaryButton(label = stringResource(R.string.solana_deactivate_stake), enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = { confirmDeactivate = true })
                } else {
                    Text(
                        stringResource(R.string.solana_deactivate_note),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    HousePrimaryButton(label = stringResource(R.string.solana_confirm_deactivation), enabled = !busy, working = busy, testTag = "stake-deactivate-confirm", onClick = {
                            busy = true
                            vm.deactivateStake(info.address) { result ->
                                busy = false
                                confirmDeactivate = false
                                message = result.fold(
                                    onSuccess = { context.getString(R.string.solana_deactivation_started) },
                                    onFailure = {
                                        android.util.Log.w("SolanaExtras", "stake deactivation failed: ${it.javaClass.simpleName}")
                                        SendErrorPresentation.broadcastLine(it.message, "SOL").resolve(context)
                                    },
                                )
                            }
                        })
                }
            }
            stake.state == com.bawa.wallet.nonevm.StakeState.DEACTIVATING -> {
                // Cooldown is gradual (stake-history accounting): show
                // exactly what the program will release now and what
                // is still cooling — never the bare balance.
                val activation = stake.activation
                val withdrawable = stake.withdrawableLamports
                if (activation == null || withdrawable == null) {
                    Text(
                        stringResource(R.string.solana_deactivation_unreadable),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    Text(
                        stringResource(R.string.solana_withdrawable_now, formatTokenAmount(BigInteger.valueOf(withdrawable), 9, "SOL")),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        stringResource(
                            R.string.solana_still_cooling,
                            formatTokenAmount(
                                BigInteger.valueOf(activation.effective), 9, "SOL",
                            ),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        stringResource(R.string.solana_cooling_note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (withdrawable > 0) {
                        StakeWithdrawAction(vm, stake, withdrawable) { message = it }
                    }
                }
            }
            stake.state == com.bawa.wallet.nonevm.StakeState.INACTIVE &&
                info.lamports > 0 -> {
                val withdrawable = stake.withdrawableLamports
                if (withdrawable == null) {
                    Text(
                        stringResource(R.string.solana_withdraw_unreadable),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else if (withdrawable > 0) {
                    StakeWithdrawAction(vm, stake, withdrawable) { message = it }
                }
            }
        }
        message?.let {
            Spacer(Modifier.height(Spacing.xs))
            Text(it, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/**
 * The withdraw action for exactly [withdrawable] lamports — the
 * amount the stake program's accounting (and, at action time, an
 * exact simulation) proves releasable. A full-balance withdraw
 * closes the account and returns the rent deposit; a partial one
 * says plainly what stays behind and why.
 */
@Composable
private fun StakeWithdrawAction(
    vm: WalletViewModel,
    stake: WalletViewModel.StakeUi,
    withdrawable: Long,
    onMessage: (String) -> Unit,
) {
    var busy by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val info = stake.info
    if (!confirming) {
        HouseSecondaryButton(label = stringResource(R.string.solana_withdraw_sol), enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = { confirming = true })
    } else {
        Text(
            if (withdrawable >= info.lamports) {
                stringResource(
                    R.string.solana_withdraw_full,
                    formatTokenAmount(BigInteger.valueOf(info.lamports), 9, "SOL"),
                )
            } else {
                stringResource(
                    R.string.solana_withdraw_partial,
                    formatTokenAmount(BigInteger.valueOf(withdrawable), 9, "SOL"),
                )
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        HousePrimaryButton(label = stringResource(R.string.solana_confirm_withdrawal), enabled = !busy, working = busy, testTag = "stake-withdraw-confirm", onClick = {
                busy = true
                vm.withdrawStake(info.address) { result ->
                    busy = false
                    confirming = false
                    onMessage(
                        result.fold(
                            onSuccess = { context.getString(R.string.solana_sol_withdrawn) },
                            onFailure = {
                                android.util.Log.w("SolanaExtras", "stake withdraw failed: ${it.javaClass.simpleName}")
                                SendErrorPresentation.broadcastLine(it.message, "SOL").resolve(context)
                            },
                        ),
                    )
                }
            })
    }
}

@Composable
private fun StakeFlow(
    vm: WalletViewModel,
    solItem: WalletViewModel.NonEvmUi,
    onClose: () -> Unit,
) {
    val validators by vm.validators.collectAsState()
    var query by remember { mutableStateOf("") }
    var selectedVote by remember { mutableStateOf<String?>(null) }
    var amount by remember { mutableStateOf("") }
    var costs by remember { mutableStateOf<Triple<Long?, Long, Long>?>(null) }
    var review by remember { mutableStateOf<WalletViewModel.StakeReviewUi?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    LaunchedEffect(Unit) { vm.solStakeCosts { costs = it.getOrNull() } }

    val balanceLamports = solItem.balanceRaw.toLong()
    val zeroBalance = balanceLamports <= 0L
    val fee = costs?.first
    val rent = costs?.second
    val minimum = costs?.third ?: 0L
    val maxLamports = StakePolicy.maxStakeableLamports(balanceLamports, fee, rent)
    val amountLamports = remember(amount) {
        com.bawa.wallet.ui.parseAmount(amount, 9)?.let { runCatching { com.bawa.wallet.chains.Hex.exactLong(it) }.getOrNull() }
    }

    // SA-06: snapshot delegated state; the review branch
    // smart-casts the local instead of force-unwrapping.
    val currentReview = review
    if (currentReview == null) {
        HouseSectionLabel(stringResource(R.string.solana_choose_validator))
        HouseField(
            value = query, onValueChange = { query = it },
            label = stringResource(R.string.solana_search_validators),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("stake-validator-search"),
        )
        Spacer(Modifier.height(Spacing.sm))
        val shown = ValidatorPolicy.search(validators, query).take(25)
        if (validators.isEmpty()) {
            // DL-263: the V7 rule — loading surfaces show
            // skeleton shapes, never a visible "Loading …"
            // text. (This was the last such text on a data
            // surface.)
            SkeletonLines(count = 3)
        }
        shown.forEach { validator ->
            // B5: HouseRow + Selected pill; delinquent stays
            // unselectable and says so in the subtitle.
            HouseRow(
                title = validator.votePubkey.take(16) + "…",
                subtitle = if (validator.delinquent) {
                    stringResource(
                        R.string.solana_validator_commission_delinquent,
                        validator.commissionPercent,
                        formatTokenAmount(validator.activatedStake, 9, "SOL"),
                    )
                } else {
                    stringResource(
                        R.string.solana_validator_commission,
                        validator.commissionPercent,
                        formatTokenAmount(validator.activatedStake, 9, "SOL"),
                    )
                },
                value = if (selectedVote == validator.votePubkey) stringResource(R.string.solana_selected) else null,
                enabled = !validator.delinquent,
                // Wave17: commission/stake subtitle body strength.
                subtitleStrong = true,
                showDivider = true,
                onClick = { selectedVote = validator.votePubkey },
            )
        }
        if (validators.size > shown.size) {
            Text(
                stringResource(R.string.solana_showing_first_validators, shown.size),
                // Wave7: a count note is metadata.
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = Spacing.sm),
            )
        }
        Spacer(Modifier.height(Spacing.md))
        HouseSectionLabel(stringResource(R.string.solana_stake_amount))
        // DS-3 (X6): the first line under the field — the
        // available figure, or the costs failure in error
        // colour — becomes the field's description slot
        // (a load failure is not the field's own error, so
        // the slot carries it as a description, never as
        // isError). The MAX and minimum lines are form
        // explanation and stay below, in the same order.
        HouseField(
            value = amount, onValueChange = { amount = it },
            label = stringResource(R.string.solana_amount_symbol, "SOL"),
            singleLine = true,
            description = when {
                // DL-264: the zero-balance explanation, in
                // the flow (the entry is never disabled).
                zeroBalance -> stringResource(R.string.solana_no_sol_to_stake)
                fee == null || rent == null -> stringResource(R.string.solana_staking_costs_failed)
                maxLamports != null -> stringResource(
                    R.string.solana_available_to_stake,
                    formatTokenAmount(BigInteger.valueOf(maxLamports), 9, "SOL"),
                )
                else -> null
            },
            descriptionIsError = fee == null || rent == null,
            modifier = Modifier.fillMaxWidth().testTag("stake-amount"),
        )
        when {
            fee != null && rent != null && maxLamports != null -> {
                Text(
                    stringResource(
                        R.string.solana_max_note,
                        formatTokenAmount(BigInteger.valueOf(fee), 9, "SOL"),
                        formatTokenAmount(BigInteger.valueOf(rent), 9, "SOL"),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    stringResource(
                        R.string.solana_minimum_stake,
                        formatTokenAmount(BigInteger.valueOf(minimum), 9, "SOL"),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        Text(
            stringResource(R.string.solana_deactivate_wait_note),
            style = MaterialTheme.typography.bodyMedium,
        )
        message?.let {
            Spacer(Modifier.height(Spacing.sm))
            HouseBanner(text = it, tone = HouseBannerTone.CAUTION)
        }
        Spacer(Modifier.height(Spacing.md))
        HousePrimaryButton(label = stringResource(R.string.solana_review_stake), enabled = !busy && selectedVote != null && amountLamports != null &&
                (amountLamports ?: 0L) >= minimum && maxLamports != null &&
                (amountLamports ?: Long.MAX_VALUE) <= (maxLamports ?: 0L), working = busy, testTag = "stake-review-open", onClick = {
                val vote = selectedVote ?: return@HousePrimaryButton
                val lamports = amountLamports ?: return@HousePrimaryButton
                busy = true
                message = null
                vm.prepareSolStake(vote, lamports) { result ->
                    busy = false
                    result.fold(
                        onSuccess = { review = it },
                        onFailure = {
                            android.util.Log.w("SolanaExtras", "stake prepare failed: ${it.javaClass.simpleName}")
                            message = SendErrorPresentation.prepareLine(it.message, "SOL").resolve(context)
                        },
                    )
                }
            })
        HouseTextButton(label = stringResource(R.string.solana_cancel), onClick = onClose)
    } else {
        val r = currentReview
        HouseSectionLabel(stringResource(R.string.solana_review_stake))
        HouseGroupCard {
        // MK-4: the review's address + money rows take the
        // mono role, like the EVM send review (MK-1); the
        // commission percent and the prose rows stay Inter.
        HouseInfoRow(stringResource(R.string.solana_validator), r.validatorVote, valueMono = true)
        HouseInfoRow(stringResource(R.string.solana_stake_amount), formatTokenAmount(BigInteger.valueOf(r.amountLamports), 9, "SOL"), valueMono = true)
        HouseInfoRow(
            stringResource(R.string.solana_commission),
            stringResource(
                R.string.solana_percent,
                validators.firstOrNull { it.votePubkey == r.validatorVote }
                    ?.commissionPercent?.toString() ?: "—",
            ),
        )
        HouseInfoRow(stringResource(R.string.solana_network_fee), formatTokenAmount(BigInteger.valueOf(r.feeLamports), 9, "SOL"), valueMono = true)
        HouseInfoRow(stringResource(R.string.solana_refundable_rent), formatTokenAmount(BigInteger.valueOf(r.rentLamports), 9, "SOL"), valueMono = true)
        HouseInfoRow(stringResource(R.string.solana_total_debit), formatTokenAmount(BigInteger.valueOf(r.totalDebit), 9, "SOL"), valueMono = true)
        HouseInfoRow(stringResource(R.string.solana_activation), r.activationText)
        HouseInfoRow(stringResource(R.string.solana_unstake_cooldown), r.cooldownText)
        }
        message?.let {
            Spacer(Modifier.height(Spacing.sm))
            HouseBanner(text = it, tone = HouseBannerTone.CAUTION)
        }
        Spacer(Modifier.height(Spacing.md))
        HousePrimaryButton(label = stringResource(R.string.solana_confirm_stake), enabled = !busy, working = busy, testTag = "stake-confirm", onClick = {
                busy = true
                message = null
                vm.executeSolStake { result ->
                    busy = false
                    result.fold(
                        onSuccess = {
                            message = context.getString(R.string.solana_stake_delegated, it.take(16))
                            review = null
                        },
                        onFailure = {
                            android.util.Log.w("SolanaExtras", "stake execute failed: ${it.javaClass.simpleName}")
                            message = SendErrorPresentation.broadcastLine(it.message, "SOL").resolve(context)
                        },
                    )
                }
            })
        HouseTextButton(label = stringResource(R.string.solana_back), onClick = { review = null })
    }
}

// ---------- G24: Jupiter swap ----------

private data class SolSwapOption(
    val mint: String,
    val symbol: String,
    val decimals: Int,
    val availableRaw: BigInteger,
)

private const val WSOL_MINT = "So11111111111111111111111111111111111111112"

/** BH-101: direct entry to the SOL swap surface from the
 *  Swap tab picker / token-page Swap action. */
@Composable
internal fun SolanaSwapSection(
    vm: WalletViewModel,
    solItem: WalletViewModel.NonEvmUi,
    onClose: () -> Unit,
) {
    SolanaSwapContent(vm, solItem, onClose)
}

@Composable
private fun SolanaSwapContent(
    vm: WalletViewModel,
    solItem: WalletViewModel.NonEvmUi,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as WalletApplication
    val holdings by vm.splHoldings.collectAsState()
    val ceilingPct = app.prefs.getInt(
        com.bawa.wallet.send.DefenseSettings.KEY_IMPACT_CEILING,
        com.bawa.wallet.send.DefenseSettings.DEFAULT_IMPACT_CEILING,
    )
    var gatePassed by remember {
        mutableStateOf(
            app.prefs.getBoolean(com.bawa.wallet.send.DefenseSettings.KEY_GATE_SWAP, false),
        )
    }
    if (!gatePassed) {
        // B17's first-use gate, shared with the EVM swap surface:
        // once-ever across both (same prefs key, same copy).
        ScamGateContent("swap") {
            app.prefs.edit()
                .putBoolean(com.bawa.wallet.send.DefenseSettings.KEY_GATE_SWAP, true).apply()
            gatePassed = true
        }
        HouseTextButton(label = stringResource(R.string.solana_cancel), onClick = onClose)
        return
    }
    // (The gate branch returns before the form's remember calls;
    // the gate only ever flips false → true, so the form's slots
    // are appended at the tail on that one recomposition and the
    // order is stable from then on.)

    var trending by remember { mutableStateOf<List<SolSwapOption>>(emptyList()) }
    LaunchedEffect(Unit) {
        // REDO C3 SOL: Jupiter Tokens v2 trending (probe-proven), search via picker policy
        trending = com.bawa.wallet.swap.SwapCatalogueService.solanaTrending()
            ?.mapNotNull { o -> o.key.contract?.let { SolSwapOption(it, o.symbol, o.decimals, BigInteger.ZERO) } }
            ?: emptyList()
    }
    val options = remember(holdings, solItem.balanceRaw, trending) {
        val list = mutableListOf(
            SolSwapOption(WSOL_MINT, "SOL", 9, solItem.balanceRaw),
        )
        holdings.filter { it.account.rawAmount.signum() > 0 }.forEach { holding ->
            list += SolSwapOption(
                holding.account.mint, holding.symbol, holding.account.decimals,
                holding.account.rawAmount,
            )
        }
        for ((mint, identity) in com.bawa.wallet.nonevm.SplTokens.KNOWN_MINTS) {
            if (mint == WSOL_MINT) continue
            if (list.none { it.mint == mint } &&
                (identity.first == "USDC" || identity.first == "USDT")
            ) {
                // DL-262: both admitted symbols (USDC, USDT) use 6
                // decimals — the former ternary's branches were both 6.
                list += SolSwapOption(mint, identity.first, 6, BigInteger.ZERO)
            }
        }
        trending.forEach { t -> if (list.none { it.mint == t.mint }) list += t }
        list
    }
    // BH-004 residual: pair + amount draft restored from
    // in-memory VM state after a lock; quote/prepared/
    // ack are never restored (fresh quote, gates re-run).
    var fromMint by remember {
        mutableStateOf(vm.preservedSolSwapFromMint ?: WSOL_MINT)
    }
    var toMint by remember {
        mutableStateOf(
            vm.preservedSolSwapToMint
                ?: "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
        )
    }
    var amount by remember {
        mutableStateOf(vm.preservedSolSwapAmount)
    }
    LaunchedEffect(amount, fromMint, toMint) {
        vm.preservedSolSwapAmount = amount
        vm.preservedSolSwapFromMint = fromMint
        vm.preservedSolSwapToMint = toMint
    }
    var slippageBps by remember { mutableStateOf(JupiterPolicy.DEFAULT_SLIPPAGE_BPS) }
    var quote by remember { mutableStateOf<JupiterClient.Quote?>(null) }
    var prepared by remember { mutableStateOf<WalletViewModel.JupiterPreparedUi?>(null) }
    var ackSevere by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    val from = options.firstOrNull { it.mint == fromMint } ?: options.first()
    val to = options.firstOrNull { it.mint == toMint } ?: options.last()
    val amountRaw = remember(amount, from.decimals) {
        runCatching { com.bawa.wallet.ui.parseAmount(amount, from.decimals) }
            .getOrNull()
    }
    fun invalidate() {
        quote = null
        prepared = null
        ackSevere = false
    }

    HouseSectionLabel(stringResource(R.string.solana_from))
    SwapOptionChips(options, fromMint) { fromMint = it; invalidate() }
    // DS-3 (X6): house chrome; the available line
    // becomes the field's description slot.
    HouseField(
        value = amount, onValueChange = { amount = it; invalidate() },
        label = stringResource(R.string.solana_amount_symbol, from.symbol),
        singleLine = true,
        description = stringResource(R.string.solana_available, formatTokenAmount(from.availableRaw, from.decimals, from.symbol)),
        modifier = Modifier.fillMaxWidth().testTag("jupiter-amount"),
    )
    Spacer(Modifier.height(Spacing.sm))
    HouseSectionLabel(stringResource(R.string.solana_to))
    SwapOptionChips(options.filter { it.mint != fromMint }, toMint) { toMint = it; invalidate() }
    Spacer(Modifier.height(Spacing.sm))
    HouseSectionLabel(stringResource(R.string.solana_slippage))
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        for (bps in listOf(10, 50, 100)) {
            // B5: one selection-chip species (B3/B4 grammar).
            HouseSelectChip(
                label = stringResource(R.string.solana_percent, bps / 100.0),
                selected = slippageBps == bps,
                onClick = { slippageBps = bps; invalidate() },
            )
        }
    }
    message?.let {
        Spacer(Modifier.height(Spacing.sm))
        HouseBanner(text = it, tone = HouseBannerTone.CAUTION)
    }
    Spacer(Modifier.height(Spacing.md))
    // SA-06: snapshot delegated state (see StakeFlow).
    val currentQuote = quote
    if (currentQuote == null) {
        HousePrimaryButton(label = stringResource(R.string.solana_get_quote), enabled = !busy && amountRaw != null && (amountRaw ?: BigInteger.ZERO).signum() > 0 &&
                (amountRaw ?: BigInteger.ZERO) <= from.availableRaw && fromMint != toMint, working = busy, testTag = "jupiter-quote-open", onClick = {
                val raw = amountRaw ?: return@HousePrimaryButton
                busy = true
                message = null
                vm.jupiterQuote(from.mint, to.mint, raw, slippageBps) { result ->
                    busy = false
                    result.fold(
                        onSuccess = { quote = it },
                        onFailure = {
                            android.util.Log.w("SolanaExtras", "Jupiter quote failed: ${it.javaClass.simpleName}")
                            message = SendErrorPresentation.prepareLine(it.message, "SOL").resolve(context)
                        },
                    )
                }
            })
    } else {
        val q = currentQuote
        val impact = q.priceImpactPct
        val level = JupiterPolicy.impactLevel(q)
        val ceilingBlocked = level != com.bawa.wallet.swap.ImpactLevel.FORBIDDEN &&
            JupiterPolicy.exceedsUserCeiling(q, ceilingPct)
        HouseSectionLabel(stringResource(R.string.solana_quote_jupiter))
        HouseGroupCard {
        // MK-4: quote figures take the mono role, like the
        // EVM swap quote's receive line (MK-1).
        HouseInfoRow(
            stringResource(R.string.solana_you_receive),
            formatTokenAmount(q.outAmount, to.decimals, to.symbol),
            valueMono = true,
        )
        HouseInfoRow(
            stringResource(R.string.solana_minimum_received),
            formatTokenAmount(q.minReceived, to.decimals, to.symbol),
            valueMono = true,
        )
        // Batch 3 (minor12h item 3): route path + venues
        // with split shares (never a fake sequential path),
        // rate and impact always, hop/pool detail rows.
        HouseInfoRow(
            stringResource(R.string.solana_route),
            from.symbol + " → " + to.symbol + " · Solana",
        )
        com.bawa.wallet.swap.RouteDisplayPolicy
            .jupiterViaLine(q.routeSteps)?.let { via ->
                val hops = com.bawa.wallet.swap.RouteDisplayPolicy
                    .jupiterHopCountText(q.routeSteps)
                HouseInfoRow(
                    stringResource(R.string.solana_via),
                    com.bawa.wallet.ui.TokenText.sanitize(via) +
                        " (Jupiter)" + (hops?.let { " · $it" } ?: ""),
                )
            }
        q.routeSteps.forEachIndexed { index, hop ->
            val pool = hop.ammKey?.let {
                "Pool " + com.bawa.wallet.ui.AddressFormat.preview(it)
            }
            val share = hop.percent?.takeIf {
                q.routeSteps.size > 1 && it < java.math.BigDecimal(100)
            }?.let {
                com.bawa.wallet.swap.RouteDisplayPolicy.percentText(it)
            }
            val detail = listOfNotNull(share, pool).joinToString(" · ")
            if (detail.isNotEmpty() && q.routeSteps.size > 1) {
                HouseInfoRow(
                    "Hop ${index + 1} · " + com.bawa.wallet.ui
                        .TokenText.sanitize(hop.label),
                    detail,
                )
            }
        }
        run {
            val fromUnits = java.math.BigDecimal(q.inAmount)
                .divide(java.math.BigDecimal.TEN.pow(from.decimals))
            val toUnits = java.math.BigDecimal(q.outAmount)
                .divide(java.math.BigDecimal.TEN.pow(to.decimals))
            if (fromUnits.signum() > 0) {
                val rate = toUnits.divide(
                    fromUnits, 6, java.math.RoundingMode.DOWN,
                ).stripTrailingZeros()
                HouseInfoRow(
                    stringResource(R.string.solana_rate),
                    "1 " + from.symbol + " ≈ " + rate.toPlainString() +
                        " " + to.symbol,
                )
            }
        }
        HouseInfoRow(
            stringResource(R.string.solana_price_impact),
            q.priceImpactPct?.let {
                it.setScale(2, java.math.RoundingMode.HALF_UP)
                    .stripTrailingZeros().toPlainString() + "%"
            } ?: "Unknown",
        )
        HouseInfoRow(stringResource(R.string.solana_slippage), stringResource(R.string.solana_percent, q.slippageBps / 100.0))
        if (prepared == null) {
            HouseInfoRow(
                stringResource(R.string.solana_network_fee),
                stringResource(R.string.solana_fee_after_review),
            )
        }
        }
        // AUD-003: Jupiter reported no priceImpactPct → the
        // impact is UNKNOWN, not NONE, and the quote is not
        // confirmable (ImpactPolicy fails closed, exactly as
        // on the LI.FI path). No override; a fresh quote is
        // the remedy.
        if (impact == null) {
            HouseBanner(text = stringResource(com.bawa.wallet.swap.ImpactPolicy.UNKNOWN_BANNER_RES), tone = HouseBannerTone.DANGER)
        }
        when (level) {
            com.bawa.wallet.swap.ImpactLevel.FORBIDDEN -> HouseBanner(text = stringResource(R.string.solana_impact_blocked, impact.toString()), tone = HouseBannerTone.DANGER)
            com.bawa.wallet.swap.ImpactLevel.SEVERE -> {
                HouseBanner(text = stringResource(R.string.solana_impact_severe, impact.toString()), tone = HouseBannerTone.DANGER)
                HouseAckRow(
                    text = stringResource(R.string.solana_impact_severe_ack, impact.toString()),
                    checked = ackSevere,
                    onCheckedChange = { ackSevere = it },
                    testTag = "jupiter-severe-ack",
                )
            }
            com.bawa.wallet.swap.ImpactLevel.WARN -> HouseBanner(text = stringResource(R.string.solana_impact_warn, impact.toString()), tone = HouseBannerTone.CAUTION)
            com.bawa.wallet.swap.ImpactLevel.NONE -> {
                if (impact != null) {
                    Text(
                        stringResource(R.string.solana_price_impact_approx, impact.toString()),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
        if (ceilingBlocked) {
            HouseBanner(text = stringResource(R.string.solana_impact_ceiling, impact.toString(), ceilingPct), tone = HouseBannerTone.DANGER)
        }
        val preparedNow = prepared
        if (preparedNow != null) {
            HouseInfoRow(
                stringResource(R.string.solana_priority_fee),
                formatTokenAmount(
                    BigInteger.valueOf(preparedNow.prioritizationFeeLamports ?: 0L), 9, "SOL",
                ),
                valueMono = true,
            )
        }
        Spacer(Modifier.height(Spacing.md))
        if (preparedNow == null) {
            HousePrimaryButton(label = stringResource(R.string.solana_review_swap), enabled = !busy &&
                    // AUD-003: UNKNOWN impact blocks the path
                    // before a transaction is even built.
                    impact != null &&
                    level != com.bawa.wallet.swap.ImpactLevel.FORBIDDEN &&
                    !ceilingBlocked &&
                    (level != com.bawa.wallet.swap.ImpactLevel.SEVERE || ackSevere), working = busy, testTag = "jupiter-review-open", onClick = {
                    busy = true
                    message = null
                    vm.jupiterPrepare(q) { result ->
                        busy = false
                        result.fold(
                            onSuccess = { prepared = it },
                            onFailure = {
                                android.util.Log.w("SolanaExtras", "Jupiter build failed: ${it.javaClass.simpleName}")
                                message = SendErrorPresentation.prepareLine(it.message, "SOL").resolve(context)
                            },
                        )
                    }
                })
        } else {
            // Executable-autoroutes: tap + swipe share one
            // enablement and one action, fully gated above
            // (impact/ceiling/severe ack at review).
            val confirmEnabled = !busy
            val confirmSwap: () -> Unit = {
                if (confirmEnabled) {
                    busy = true
                    message = null
                    vm.jupiterSendPrepared(preparedNow, quote) { result ->
                        busy = false
                        result.fold(
                            onSuccess = { sig ->
                                message = context.getString(R.string.solana_confirmed_signature, sig.take(16))
                                invalidate()
                                amount = ""
                            },
                            onFailure = {
                                android.util.Log.w("SolanaExtras", "Jupiter swap failed: ${it.javaClass.simpleName}")
                                message = SendErrorPresentation.broadcastLine(it.message, "SOL").resolve(context)
                            },
                        )
                    }
                }
            }
            HousePrimaryButton(
                label = stringResource(R.string.solana_confirm_swap),
                enabled = confirmEnabled, working = busy,
                testTag = "jupiter-confirm", onClick = confirmSwap,
            )
            Spacer(Modifier.height(Spacing.sm))
            SwipeToConfirm(
                label = stringResource(R.string.solana_swipe_confirm_swap),
                armed = confirmEnabled,
                onConfirm = confirmSwap,
                testTagPrefix = "jupiter-swipe-confirm",
            )
        }
        HouseTextButton(label = stringResource(R.string.solana_new_quote), onClick = { invalidate() })
    }
    HouseTextButton(label = stringResource(R.string.solana_close), onClick = onClose)
}

@Composable
private fun SwapOptionChips(
    options: List<SolSwapOption>,
    selectedMint: String,
    onSelect: (String) -> Unit,
) {
    // AUD-033: ALL options render in a horizontally scrollable
    // row — the old take(6) in a fixed Row silently made every
    // holding past the fifth unselectable on this surface, with
    // no indication anything was missing.
    Row(
        modifier = Modifier.fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        options.forEach { option ->
            HouseSelectChip(
                label = option.symbol,
                selected = option.mint == selectedMint,
                onClick = { onSelect(option.mint) },
            )
        }
    }
}
