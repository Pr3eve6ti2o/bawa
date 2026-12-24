package com.bawa.wallet.ui.screens
// Wave15: money/trust/identity/completeness full ink bodyMedium.

import com.bawa.wallet.ui.theme.Spacing
import com.bawa.wallet.ui.theme.asMono

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.bawa.wallet.R
import androidx.compose.ui.platform.testTag
import com.bawa.wallet.nonevm.HistoryUnavailable
import com.bawa.wallet.nonevm.JettonBalance
import com.bawa.wallet.nonevm.NonEvmHistory
import com.bawa.wallet.nonevm.NonEvmHistoryItem
import com.bawa.wallet.nonevm.TonJettons
import com.bawa.wallet.ui.LoadDeadlinePolicy
import com.bawa.wallet.ui.houseSheetPadding
import com.bawa.wallet.ui.WalletViewModel
import com.bawa.wallet.ui.formatTokenAmount
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * RECHECK F2: the non-EVM detail's History section (and
 * TON's Jettons section). Reads are deadline-bounded
 * ([LoadDeadlinePolicy], the F1 rule): a read that cannot
 * settle in time renders a named error with Retry — never
 * a spinner forever and never an empty list dressed as
 * "no transactions". Empty is only the provider's own
 * attestation. Rows are title-first; the subtitle carries
 * date/status state the user needs at a glance.
 */
@Composable
fun NonEvmHistorySection(
    item: WalletViewModel.NonEvmUi,
    // PB-R4: the Sui sign entry needs the ViewModel; null
    // (fixtures) renders history exactly as before.
    vm: WalletViewModel? = null,
) {
    if (item.kind !in NonEvmHistory.KINDS) return
    val context = LocalContext.current
    SuiSignSection(item, vm)
    var reload by remember(item.kind, item.address) { mutableStateOf(0) }
    var state by remember(item.kind, item.address) {
        mutableStateOf<HistoryUiState>(HistoryUiState.Loading)
    }
    LaunchedEffect(item.kind, item.address, reload) {
        state = HistoryUiState.Loading
        val result = LoadDeadlinePolicy.bounded(LoadDeadlinePolicy.HISTORY_MS) {
            NonEvmHistory.history(item.kind, item.address)
        }
        state = result.fold(
            onSuccess = { HistoryUiState.Loaded(it) },
            onFailure = { e ->
                if (e is HistoryUnavailable) {
                    HistoryUiState.Unavailable(context.getString(R.string.history_unavailable))
                } else {
                    HistoryUiState.Failed(
                        com.bawa.wallet.ui.CleanErrors.line(
                            e, com.bawa.wallet.ui.CleanErrors.Context.LOAD, context.getString(R.string.clean_subject_history),
                        ).resolve(context),
                    )
                }
            },
        )
    }
    Spacer(Modifier.height(Spacing.xl))
    HouseSectionLabel(stringResource(R.string.history_title), Modifier.testTag("nonevm-history-section"))
    Spacer(Modifier.height(Spacing.sm))
    when (val s = state) {
        // B5: one state grammar (HouseStateBlock), honest
        // loading/empty/error distinct, tags preserved.
        HistoryUiState.Loading -> HouseStateBlock(
            heading = stringResource(R.string.history_loading), compact = true,
            headingTestTag = "nonevm-history-loading",
        )
        is HistoryUiState.Unavailable -> HouseStateBlock(
            heading = s.message, compact = true,
            headingTestTag = "nonevm-history-unavailable",
        )
        is HistoryUiState.Failed -> HouseStateBlock(
            heading = stringResource(R.string.history_load_failed), compact = true,
            headingTestTag = "nonevm-history-error",
            detail = s.message,
            actionLabel = stringResource(R.string.history_retry), actionTestTag = "nonevm-history-retry",
            onAction = { reload += 1 },
        )
        is HistoryUiState.Loaded -> {
            if (s.items.isEmpty()) {
                HouseStateBlock(
                    heading = stringResource(R.string.history_no_transactions),
                    compact = true, headingTestTag = "nonevm-history-empty",
                )
            } else {
                // Makeover IV B5: Activity grammar — rows in
                // one filled group, internal hairlines only.
                HouseGroupCard(modifier = Modifier.testTag("nonevm-history-list")) {
                    s.items.forEach { entry ->
                        HistoryRow(entry, item)
                    }
                }
            }
        }
    }
}

private sealed interface HistoryUiState {
    data object Loading : HistoryUiState
    data class Loaded(val items: List<NonEvmHistoryItem>) : HistoryUiState
    data class Failed(val message: String) : HistoryUiState
    data class Unavailable(val message: String) : HistoryUiState
}

@Composable
private fun HistoryRow(entry: NonEvmHistoryItem, item: WalletViewModel.NonEvmUi) {
    val amount = entry.amountRaw
    val title = when {
        amount == null -> stringResource(R.string.history_transaction)
        amount.signum() > 0 -> stringResource(
            R.string.history_received,
            formatTokenAmount(amount, item.decimals, item.symbol),
        )
        amount.signum() < 0 -> stringResource(
            R.string.history_sent,
            formatTokenAmount(amount.abs(), item.decimals, item.symbol),
        )
        else -> stringResource(R.string.history_self_transfer)
    }
    val date = entry.timestampMillis?.let {
        SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(Date(it))
    }
    val subtitle = listOfNotNull(
        date,
        entry.status?.takeIf { it != "Confirmed" },
        entry.counterparty?.let { "· ${shortenMiddle(it)}" },
    ).joinToString(" ")
    // Makeover IV B5: direction disc (colour + title word,
    // never colour alone) + signed figure right, Activity
    // grammar. Subtitle keeps date/status/counterparty/hash.
    val incoming = amount != null && amount.signum() > 0
    HouseRow(
        title = title,
        subtitle = listOf(subtitle, shortenMiddle(entry.hash))
            .filter { it.isNotBlank() }.joinToString(" · "),
            // Wave17: chain/hash identity subtitle body strength.
            subtitleStrong = true,
        value = amount?.let {
            (if (it.signum() > 0) "+" else if (it.signum() < 0) "−" else "") +
                formatTokenAmount(it.abs(), item.decimals, item.symbol)
        },
        valueMono = true,
        leading = {
            androidx.compose.material3.Surface(
                shape = androidx.compose.foundation.shape.CircleShape,
                color = if (incoming) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                // Wave7: identity disc species is 40dp
                // (Activity rows), not the 48dp touch target.
                modifier = Modifier.size(
                    com.bawa.wallet.ui.theme.SizeTokens.IconDisc,
                ),
            ) {
                androidx.compose.foundation.layout.Box(
                    contentAlignment = androidx.compose.ui.Alignment.Center,
                ) {
                    androidx.compose.material3.Icon(
                        if (incoming) {
                            com.bawa.wallet.ui.icons.AppIcons.ReceiveOutline
                        } else {
                            com.bawa.wallet.ui.icons.AppIcons.SendOutline
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(
                            com.bawa.wallet.ui.theme.SizeTokens.GlyphSmall,
                        ),
                    )
                }
            }
        },
        showDivider = true,
    )
}

internal fun shortenMiddle(text: String): String =
    if (text.length <= 20) text else text.take(10) + "…" + text.takeLast(8)

/**
 * RECHECK F2: TON Jetton balances. Same deadline/error
 * discipline as History. PB-R2: with a ViewModel wired, a
 * row tap opens the send sheet; without one (fixtures) the
 * section is read-only and says so plainly.
 */
@Composable
fun TonJettonsSection(
    item: WalletViewModel.NonEvmUi,
    vm: WalletViewModel? = null,
) {
    val context = LocalContext.current
    if (item.kind != "TON") return
    var sending by remember(item.address) { mutableStateOf<JettonBalance?>(null) }
    var swapping by remember(item.address) { mutableStateOf(false) }
    var reload by remember(item.address) { mutableStateOf(0) }
    var state by remember(item.address) {
        mutableStateOf<JettonsUiState>(JettonsUiState.Loading)
    }
    LaunchedEffect(item.address, reload) {
        state = JettonsUiState.Loading
        val result = LoadDeadlinePolicy.bounded(LoadDeadlinePolicy.HISTORY_MS) {
            TonJettons.balances(item.address)
        }
        state = result.fold(
            onSuccess = { JettonsUiState.Loaded(it) },
            onFailure = { JettonsUiState.Failed(com.bawa.wallet.ui.CleanErrors.line(it, com.bawa.wallet.ui.CleanErrors.Context.LOAD, context.getString(R.string.clean_subject_jettons)).resolve(context)) },
        )
    }
    Spacer(Modifier.height(Spacing.xl))
    HouseSectionLabel(stringResource(R.string.history_jettons))
    Spacer(Modifier.height(Spacing.sm))
    when (val s = state) {
        JettonsUiState.Loading -> HouseStateBlock(
            heading = stringResource(R.string.history_loading_jettons), compact = true,
            headingTestTag = "ton-jettons-loading",
        )
        is JettonsUiState.Failed -> HouseStateBlock(
            heading = stringResource(R.string.history_jettons_load_failed), compact = true,
            headingTestTag = "ton-jettons-error", detail = s.message,
            actionLabel = stringResource(R.string.history_retry), actionTestTag = "ton-jettons-retry",
            onAction = { reload += 1 },
        )
        is JettonsUiState.Loaded -> {
            if (s.items.isEmpty()) {
                HouseStateBlock(
                    heading = stringResource(R.string.history_no_jettons),
                    compact = true, headingTestTag = "ton-jettons-empty",
                )
            } else {
                HouseGroupCard(modifier = Modifier.testTag("ton-jettons-list")) {
                    s.items.forEach { jetton ->
                        JettonRow(
                            jetton,
                            onClick = if (vm != null) {
                                { sending = jetton }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
            if (vm != null) {
                Spacer(Modifier.height(Spacing.sm))
                HouseSecondaryButton(
                    label = stringResource(R.string.ton_swap),
                    modifier = Modifier.fillMaxWidth()
                        .testTag("ton-swap-open"),
                    onClick = { swapping = true },
                )
            }
            if (vm == null) {
                Text(
                    stringResource(R.string.history_jettons_read_only),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = Spacing.sm),
                )
            }
        }
    }
    if (vm != null && swapping) {
        val loadedJettons = (state as? JettonsUiState.Loaded)
            ?.items ?: emptyList()
        com.bawa.wallet.ui.HouseSheet(
            onDismissRequest = { swapping = false },
        ) {
            TonSwapSheet(vm, item, loadedJettons) { swapping = false }
        }
    }
    val sendJetton = sending
    if (vm != null && sendJetton != null) {
        com.bawa.wallet.ui.HouseSheet(
            onDismissRequest = { sending = null },
        ) {
            JettonSendSheet(vm, item, sendJetton) { sending = null }
        }
    }
}

private sealed interface JettonsUiState {
    data object Loading : JettonsUiState
    data class Loaded(val items: List<JettonBalance>) : JettonsUiState
    data class Failed(val message: String) : JettonsUiState
}

@Composable
private fun JettonRow(
    jetton: JettonBalance,
    onClick: (() -> Unit)? = null,
) {
    // B5: one row grammar; chevron only when it opens send.
    HouseRow(
        title = jetton.symbol,
        subtitle = if (jetton.verified) {
            formatTokenAmount(jetton.balanceRaw, jetton.decimals, jetton.symbol)
        } else {
            stringResource(
                R.string.history_jetton_unverified,
                formatTokenAmount(jetton.balanceRaw, jetton.decimals, jetton.symbol),
            )
        },
        // Wave7: the balance is the row's figure, not
        // metadata — value strength, never ellipsised.
        subtitleStrong = true,
        chevron = onClick != null,
        showDivider = true,
        testTag = "ton-jetton-row-${jetton.symbol}",
        onClick = onClick,
    )
}

/**
 * PB-R2: the Jetton send sheet — recipient + amount, prepare
 * (fresh balances judged by TonJettonSendPolicy in the
 * ViewModel), review with the attached TON shown as
 * refundable excess (never a fee), then a fully-gated swipe
 * with its tap alternative broadcasts. Errors are plain
 * first, raw behind Details. Confirmations poll the
 * OP-TON-CONF reader through the ViewModel.
 */
@Composable
private fun JettonSendSheet(
    vm: WalletViewModel,
    item: WalletViewModel.NonEvmUi,
    jetton: JettonBalance,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var to by remember(jetton.masterAddress) { mutableStateOf("") }
    var amountText by remember(jetton.masterAddress) { mutableStateOf("") }
    var review by remember(jetton.masterAddress) {
        mutableStateOf<WalletViewModel.TonJettonReviewUi?>(null)
    }
    var preparing by remember(jetton.masterAddress) { mutableStateOf(false) }
    var busy by remember(jetton.masterAddress) { mutableStateOf(false) }
    var error by remember(jetton.masterAddress) { mutableStateOf<String?>(null) }
    var errorRaw by remember(jetton.masterAddress) { mutableStateOf<String?>(null) }
    var showDetails by remember(jetton.masterAddress) { mutableStateOf(false) }
    var broadcastHash by remember(jetton.masterAddress) {
        mutableStateOf<String?>(null)
    }
    var confirmations by remember(jetton.masterAddress) {
        mutableStateOf<Long?>(null)
    }
    LaunchedEffect(broadcastHash) {
        val hash = broadcastHash ?: return@LaunchedEffect
        var polls = 0
        while (polls < 40) {
            val count = runCatching {
                vm.tonConfirmations("TON", hash)
            }.getOrNull()
            if (count != null) confirmations = count
            if (count != null && count >= 1L) break
            polls++
            kotlinx.coroutines.delay(5_000)
        }
    }
    val amountRaw = remember(amountText, jetton.decimals) {
        com.bawa.wallet.ui.parseAmount(amountText, jetton.decimals)
    }
    val canPrepare = !preparing && !busy && broadcastHash == null &&
        com.bawa.wallet.nonevm.TonAddress.isValid(to.trim()) &&
        amountRaw != null && amountRaw.signum() > 0 &&
        amountRaw <= jetton.balanceRaw
    val canBroadcast = review != null && !busy && broadcastHash == null

    fun broadcast() {
        val prepared = review ?: return
        if (!canBroadcast) return
        busy = true
        error = null
        errorRaw = null
        vm.tonJettonBroadcast(prepared) { result ->
            busy = false
            result.fold(
                onSuccess = { broadcastHash = it },
                onFailure = {
                    error = context.getString(R.string.history_couldnt_send)
                    errorRaw = it.message
                    review = null
                },
            )
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().houseSheetPadding()
            .testTag("ton-jetton-send-sheet"),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Text(
            stringResource(R.string.history_send_symbol, jetton.symbol),
            style = MaterialTheme.typography.titleLarge,
        )
        val broadcastHashNow = broadcastHash
        if (broadcastHashNow != null) {
            Text(
                stringResource(R.string.history_sent_transaction, broadcastHashNow),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag("ton-jetton-sent"),
            )
            confirmations?.let { count ->
                Text(
                    if (count >= 1L) stringResource(R.string.history_confirmed) else stringResource(R.string.history_confirming),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("ton-jetton-confirmations"),
                )
            }
            HousePrimaryButton(label = stringResource(R.string.history_done), onClick = onDismiss)
            return@Column
        }
        val prepared = review
        if (prepared == null) {
            if (!jetton.verified) {
                HouseBanner(text = stringResource(R.string.history_unverified_jetton), tone = HouseBannerTone.NEUTRAL)
            }
            com.bawa.wallet.ui.HouseField(
                value = to,
                onValueChange = { to = it },
                label = stringResource(R.string.history_recipient_ton),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
                    .testTag("ton-jetton-recipient"),
            )
            com.bawa.wallet.ui.HouseField(
                value = amountText,
                onValueChange = { amountText = it },
                label = stringResource(R.string.history_amount_symbol, jetton.symbol),
                singleLine = true,
                description = stringResource(
                    R.string.history_balance,
                    formatTokenAmount(
                        jetton.balanceRaw, jetton.decimals, jetton.symbol,
                    ),
                ),
                modifier = Modifier.fillMaxWidth()
                    .testTag("ton-jetton-amount"),
            )
            if (amountRaw != null && amountRaw > jetton.balanceRaw) {
                Text(
                    stringResource(R.string.history_amount_exceeds, jetton.symbol),
                    // Wave15: exceeds-amount error body strength.
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            error?.let { line ->
                Text(
                    line,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("ton-jetton-error"),
                )
            }
            if (errorRaw != null) {
                HouseTextButton(label = stringResource(R.string.history_details), onClick = { showDetails = !showDetails })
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
            HousePrimaryButton(label = stringResource(R.string.history_review), enabled = canPrepare, working = preparing, testTag = "ton-jetton-review", onClick = {
                    // SA-06: capture the amount at tap time; a
                    // cleared field must not crash prepare.
                    val rawAmount = amountRaw ?: return@HousePrimaryButton
                    preparing = true
                    error = null
                    errorRaw = null
                    scope.launch {
                        runCatching {
                            vm.tonJettonPrepare(
                                item.address, jetton, to.trim(), rawAmount,
                            )
                        }.fold(
                            onSuccess = { review = it },
                            onFailure = {
                                if (it is com.bawa.wallet.ui
                                        .StepUpRequiredException
                                ) {
                                    error = com.bawa.wallet.ui
                                        .StepUpPolicy.REQUIRED_MESSAGE
                                } else {
                                    error = context.getString(R.string.history_couldnt_prepare)
                                    errorRaw = it.message
                                }
                            },
                        )
                        preparing = false
                    }
                })
            HouseTextButton(label = stringResource(R.string.history_cancel), onClick = onDismiss)
        } else {
            HouseGroupCard {
            HouseInfoRow(
                stringResource(R.string.history_amount),
                formatTokenAmount(
                    prepared.amountRaw, prepared.decimals, prepared.symbol,
                ),
                valueMono = true,
            )
            HouseInfoRow(stringResource(R.string.history_to), shortenMiddle(prepared.toOwner), valueMono = true)
            HouseInfoRow(
                stringResource(R.string.history_attached),
                formatTokenAmount(
                    java.math.BigInteger.valueOf(prepared.attachedNano),
                    9, "TON",
                ),
                valueMono = true,
            )
            }
            Text(
                stringResource(R.string.history_attached_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            error?.let { line ->
                Text(
                    line,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("ton-jetton-error"),
                )
            }
            if (errorRaw != null) {
                HouseTextButton(label = stringResource(R.string.history_details), onClick = { showDetails = !showDetails })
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
            HousePrimaryButton(label = stringResource(R.string.history_send), enabled = canBroadcast, working = busy, testTag = "ton-jetton-confirm", onClick = { broadcast() })
            SwipeToConfirm(
                label = stringResource(R.string.history_swipe_to_send),
                armed = canBroadcast,
                onConfirm = { broadcast() },
                testTagPrefix = "ton-jetton-swipe",
            )
            HouseTextButton(label = stringResource(R.string.history_change), enabled = !busy, onClick = { review = null })
        }
    }
}

/**
 * PB-R4: Sui message signing — entry on the SUI detail, a
 * review sheet showing the exact message, signing behind
 * the ViewModel's step-up gate. The signature is shown in
 * full with a copy action; nothing is broadcast.
 */
@Composable
fun SuiSignSection(
    item: WalletViewModel.NonEvmUi,
    vm: WalletViewModel?,
) {
    if (item.kind != "SUI" || vm == null) return
    var open by remember(item.address) { mutableStateOf(false) }
    Spacer(Modifier.height(Spacing.xl))
    HouseSectionLabel(stringResource(R.string.history_sign_message))
    Spacer(Modifier.height(Spacing.sm))
    HouseSecondaryButton(label = stringResource(R.string.history_sign_a_message), modifier = Modifier.fillMaxWidth(), testTag = "sui-sign-open", onClick = { open = true })
    if (open) {
        com.bawa.wallet.ui.HouseSheet(
            onDismissRequest = { open = false },
        ) {
            SuiSignSheet(vm) { open = false }
        }
    }
}

@Composable
private fun SuiSignSheet(
    vm: WalletViewModel,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    var message by remember { mutableStateOf("") }
    var reviewing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var signed by remember {
        mutableStateOf<com.bawa.wallet.nonevm.SuiMessageSigner
            .SignedMessage?>(null)
    }
    var copied by remember { mutableStateOf(false) }
    val canSign = reviewing && message.isNotEmpty() && !busy && signed == null

    fun sign() {
        if (!canSign) return
        busy = true
        error = null
        scope.launch {
            runCatching { vm.suiSignMessage(message) }.fold(
                onSuccess = { signed = it },
                onFailure = {
                    error = context.getString(R.string.history_couldnt_sign)
                },
            )
            busy = false
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().houseSheetPadding()
            .testTag("sui-sign-sheet"),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        HouseSheetTitle(stringResource(R.string.history_sign_message))
        val result = signed
        if (result != null) {
            HouseSectionLabel(stringResource(R.string.history_signature))
            androidx.compose.foundation.text.selection.SelectionContainer {
                Text(
                    result.signatureBase64,
                    // Wave7: a signature the user copies and
                    // compares takes body mono, not small print.
                    style = MaterialTheme.typography.bodyMedium.asMono(),
                    modifier = Modifier.testTag("sui-sign-signature"),
                )
            }
            HouseInfoRow(stringResource(R.string.history_address), shortenMiddle(result.address), valueMono = true)
            HousePrimaryButton(label = if (copied) stringResource(R.string.history_copied) else stringResource(R.string.history_copy_signature), onClick = {
                    com.bawa.wallet.ui.ClipboardGuard.copySensitive(
                        context, context.getString(R.string.history_signature_clip_label), result.signatureBase64,
                    )
                    copied = true
                })
            HouseTextButton(label = stringResource(R.string.history_done), onClick = onDismiss)
            return@Column
        }
        if (!reviewing) {
            com.bawa.wallet.ui.HouseField(
                value = message,
                onValueChange = { message = it },
                label = stringResource(R.string.history_message),
                minLines = 3,
                modifier = Modifier.fillMaxWidth()
                    .testTag("sui-sign-message"),
            )
            HousePrimaryButton(label = stringResource(R.string.history_review), enabled = message.isNotEmpty(), testTag = "sui-sign-review", onClick = { reviewing = true })
            HouseTextButton(label = stringResource(R.string.history_cancel), onClick = onDismiss)
        } else {
            HouseSectionLabel(stringResource(R.string.history_exact_message))
            androidx.compose.foundation.text.selection.SelectionContainer {
                Text(
                    message,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("sui-sign-exact"),
                )
            }
            error?.let { line ->
                Text(
                    line,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("sui-sign-error"),
                )
            }
            HousePrimaryButton(label = stringResource(R.string.history_sign), enabled = canSign, working = busy, testTag = "sui-sign-confirm", onClick = { sign() })
            SwipeToConfirm(
                label = stringResource(R.string.history_swipe_to_sign),
                armed = canSign,
                onConfirm = { sign() },
                testTagPrefix = "sui-sign-swipe",
            )
            HouseTextButton(label = stringResource(R.string.history_change), enabled = !busy, onClick = { reviewing = false })
        }
    }
}

/**
 * Executable-autoroutes: STON.fi TON swap sheet. Quote →
 * review (receive/minimum/fee/gas/impact/refund) → impact
 * gates → prepare (step-up + locally built payload +
 * decode-back in ViewModel) → tap/swipe broadcast →
 * confirmations + STON.fi status. One primary action at
 * each stage; safety copy stays on the surface.
 */
/** BH-101: direct entry to the TON swap sheet from the
 *  Swap tab picker / token-page Swap action. */
@Composable
internal fun TonSwapSection(
    vm: WalletViewModel,
    item: WalletViewModel.NonEvmUi,
    onClose: () -> Unit,
) {
    com.bawa.wallet.ui.HouseSheet(onDismissRequest = onClose) {
        TonSwapSheet(vm, item, emptyList(), onClose)
    }
}

@Composable
private fun TonSwapSheet(
    vm: WalletViewModel,
    item: WalletViewModel.NonEvmUi,
    jettons: List<JettonBalance>,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val usdtMaster = "EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs"
    var popular by remember { mutableStateOf<List<WalletViewModel.TonSwapAssetUi>>(emptyList()) }
    LaunchedEffect(Unit) {
        // REDO C3 TON: STON popular rest (probe); free-text search absent upstream
        popular = com.bawa.wallet.swap.SwapCatalogueService.tonPopular()
            ?.mapNotNull { o -> o.key.contract?.let {
                WalletViewModel.TonSwapAssetUi(o.symbol, o.decimals, it, o.sourceVerified, null) } }
            ?: emptyList()
    }
    val assets = remember(jettons, item.balanceRaw, popular) {
        buildList {
            add(
                WalletViewModel.TonSwapAssetUi(
                    "TON", 9, null, true, item.balanceRaw,
                ),
            )
            jettons.forEach { jetton ->
                add(
                    WalletViewModel.TonSwapAssetUi(
                        jetton.symbol, jetton.decimals,
                        jetton.masterAddress, jetton.verified,
                        jetton.balanceRaw,
                    ),
                )
            }
            popular.forEach { p ->
                if (none { it.masterAddress?.equals(p.masterAddress, true) == true }) add(p)
            }
            if (jettons.none {
                    it.masterAddress.equals(usdtMaster, ignoreCase = true)
                }
            ) {
                add(
                    WalletViewModel.TonSwapAssetUi(
                        "USDT", 6, usdtMaster, true, null,
                    ),
                )
            }
        }
    }
    var offer by remember { mutableStateOf(assets.first()) }
    var ask by remember {
        mutableStateOf(assets.firstOrNull { it.symbol == "USDT" } ?: assets.last())
    }
    var amountText by remember { mutableStateOf("") }
    var slippageBps by remember { mutableStateOf(100) }
    var quote by remember {
        mutableStateOf<com.bawa.wallet.swap.StonFiClient.Quote?>(null)
    }
    var review by remember {
        mutableStateOf<WalletViewModel.TonSwapReviewUi?>(null)
    }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var ackSevere by remember { mutableStateOf(false) }
    var broadcastHash by remember { mutableStateOf<String?>(null) }
    var swapStatus by remember {
        mutableStateOf<com.bawa.wallet.swap.StonFiClient.SwapStatus?>(null)
    }
    val amountRaw = remember(amountText, offer.decimals) {
        com.bawa.wallet.ui.parseAmount(amountText, offer.decimals)
    }
    val impactPct = quote?.priceImpact?.abs()
        ?.multiply(java.math.BigDecimal(100))
    val impactLevel = com.bawa.wallet.swap.SwapService
        .impactLevel(impactPct)
    val impactUnknown = quote != null && quote?.priceImpact == null
    val canQuote = !busy && broadcastHash == null &&
        amountRaw != null && amountRaw.signum() > 0 &&
        offer.stonAddress != ask.stonAddress
    val canPrepare = canQuote && quote?.executable == true &&
        review == null && !impactUnknown &&
        impactLevel != com.bawa.wallet.swap.ImpactLevel.FORBIDDEN &&
        (impactLevel != com.bawa.wallet.swap.ImpactLevel.SEVERE ||
            ackSevere)
    val canBroadcast = review != null && !busy && broadcastHash == null

    LaunchedEffect(broadcastHash) {
        val hash = broadcastHash ?: return@LaunchedEffect
        val prepared = review ?: return@LaunchedEffect
        var polls = 0
        while (polls < 60) {
            val status = runCatching { vm.tonSwapStatus(prepared) }
                .getOrNull()
            if (status != null) swapStatus = status
            if (status == com.bawa.wallet.swap.StonFiClient
                    .SwapStatus.DONE ||
                status == com.bawa.wallet.swap.StonFiClient
                    .SwapStatus.FAILED
            ) break
            polls++
            kotlinx.coroutines.delay(5_000)
        }
    }

    fun broadcast() {
        val prepared = review ?: return
        if (!canBroadcast) return
        busy = true
        error = null
        vm.tonSwapBroadcast(prepared) { result ->
            busy = false
            result.fold(
                onSuccess = { broadcastHash = it },
                onFailure = {
                    // BH-S01: clean line, never raw exception.
                    error = com.bawa.wallet.ui.CleanErrors.line(
                        it,
                        com.bawa.wallet.ui.CleanErrors.Context.ACTION,
                        "STON.fi",
                    ).resolve(context)
                    review = null
                },
            )
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().houseSheetPadding()
            .testTag("ton-swap-sheet"),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Text(
            stringResource(R.string.ton_swap_title),
            style = MaterialTheme.typography.titleLarge,
        )
        val sentHash = broadcastHash
        if (sentHash != null) {
            Text(
                stringResource(R.string.ton_swap_sent, shortenMiddle(sentHash)),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag("ton-swap-sent"),
            )
            Text(
                stringResource(
                    when (swapStatus) {
                        com.bawa.wallet.swap.StonFiClient
                            .SwapStatus.DONE -> R.string.ton_swap_received
                        com.bawa.wallet.swap.StonFiClient
                            .SwapStatus.FAILED -> R.string.ton_swap_failed
                        else -> R.string.ton_swap_in_transit
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag("ton-swap-status"),
            )
            HousePrimaryButton(
                label = stringResource(R.string.history_done),
                onClick = onDismiss,
            )
            return@Column
        }
        val prepared = review
        if (prepared == null) {
            HouseSectionLabel(stringResource(R.string.ton_swap_from))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                assets.forEach { asset ->
                    HouseSecondaryButton(
                        label = asset.symbol,
                        modifier = Modifier.testTag(
                            "ton-swap-offer-${asset.symbol}",
                        ),
                        onClick = {
                            offer = asset
                            if (ask.stonAddress == asset.stonAddress) {
                                ask = assets.first {
                                    it.stonAddress != asset.stonAddress
                                }
                            }
                            quote = null
                        },
                    )
                }
            }
            HouseSectionLabel(stringResource(R.string.ton_swap_to))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                assets.filter { it.stonAddress != offer.stonAddress }
                    .forEach { asset ->
                        HouseSecondaryButton(
                            label = asset.symbol,
                            modifier = Modifier.testTag(
                                "ton-swap-ask-${asset.symbol}",
                            ),
                            onClick = { ask = asset; quote = null },
                        )
                    }
            }
            if (!offer.verified || !ask.verified) {
                HouseBanner(
                    text = stringResource(R.string.ton_swap_unverified),
                    tone = HouseBannerTone.NEUTRAL,
                )
            }
            com.bawa.wallet.ui.HouseField(
                value = amountText,
                onValueChange = { amountText = it; quote = null },
                label = stringResource(
                    R.string.history_amount_symbol, offer.symbol,
                ),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
                    .testTag("ton-swap-amount"),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                listOf(50 to "0.5%", 100 to "1%", 300 to "3%")
                    .forEach { (bps, label) ->
                        HouseSecondaryButton(
                            label = label,
                            modifier = Modifier.testTag("ton-swap-slip-$bps"),
                            onClick = { slippageBps = bps; quote = null },
                        )
                    }
            }
            quote?.let { q ->
                HouseGroupCard {
                    HouseInfoRow(
                        stringResource(R.string.ton_swap_to),
                        formatTokenAmount(
                            q.cross.toAmount, ask.decimals, ask.symbol,
                        ),
                        valueMono = true,
                    )
                    q.cross.toAmountMin?.let { min ->
                        HouseInfoRow(
                            stringResource(R.string.swap_minimum_received),
                            formatTokenAmount(min, ask.decimals, ask.symbol),
                            valueMono = true,
                        )
                    }
                    q.feePercent?.let { fee ->
                        HouseInfoRow(
                            stringResource(R.string.swap_fees),
                            fee.multiply(java.math.BigDecimal(100))
                                .setScale(2, java.math.RoundingMode.HALF_UP)
                                .toPlainString() + "% · included",
                            valueMono = true,
                        )
                    }
                    q.estimatedGasNano?.let { gas ->
                        HouseInfoRow(
                            stringResource(R.string.swap_fees_and_route),
                            formatTokenAmount(gas, 9, "TON") +
                                " · excess refunded",
                            valueMono = true,
                        )
                    }
                }
                if (impactUnknown) {
                    HouseBanner(
                        text = stringResource(
                            R.string.ton_swap_impact_unknown,
                        ),
                        tone = HouseBannerTone.NEUTRAL,
                    )
                } else if (impactPct != null &&
                    impactLevel != com.bawa.wallet.swap.ImpactLevel.NONE
                ) {
                    HouseBanner(
                        text = stringResource(
                            R.string.ton_swap_impact,
                            impactPct.setScale(
                                1, java.math.RoundingMode.HALF_UP,
                            ).toPlainString(),
                        ),
                        tone = HouseBannerTone.NEUTRAL,
                    )
                    if (impactLevel ==
                        com.bawa.wallet.swap.ImpactLevel.SEVERE
                    ) {
                        HouseAckRow(
                            text = stringResource(
                                R.string.ton_swap_severe_ack,
                            ),
                            checked = ackSevere,
                            onCheckedChange = { ackSevere = it },
                            testTag = "ton-swap-severe-ack",
                        )
                    }
                }
                q.cross.limitation?.let { limitation ->
                    Text(
                        limitation,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("ton-swap-limitation"),
                    )
                }
                Text(
                    stringResource(R.string.ton_swap_refund_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            error?.let { line ->
                Text(
                    line,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("ton-swap-error"),
                )
            }
            if (quote == null) {
                HousePrimaryButton(
                    label = stringResource(R.string.ton_swap_get_quote),
                    enabled = canQuote, working = busy,
                    testTag = "ton-swap-quote",
                    onClick = {
                        val rawAmount = amountRaw
                            ?: return@HousePrimaryButton
                        busy = true
                        error = null
                        ackSevere = false
                        scope.launch {
                            runCatching {
                                vm.tonSwapQuote(
                                    offer, ask, rawAmount, slippageBps,
                                )
                            }.fold(
                                onSuccess = { quote = it },
                                onFailure = {
                                    error = com.bawa.wallet.ui
                                        .CleanErrors.line(
                                            it,
                                            com.bawa.wallet.ui
                                                .CleanErrors.Context.LOAD,
                                            "STON.fi",
                                        ).resolve(context)
                                },
                            )
                            busy = false
                        }
                    },
                )
            } else {
                HousePrimaryButton(
                    label = stringResource(R.string.ton_swap_review),
                    enabled = canPrepare, working = busy,
                    testTag = "ton-swap-prepare",
                    onClick = {
                        val heldQuote = quote
                            ?: return@HousePrimaryButton
                        busy = true
                        error = null
                        scope.launch {
                            runCatching {
                                vm.tonSwapPrepare(
                                    item.address, offer, ask, heldQuote,
                                )
                            }.fold(
                                onSuccess = { review = it },
                                onFailure = {
                                    // BH-S01: clean line only.
                                    error = com.bawa.wallet.ui.CleanErrors.line(
                                        it,
                                        com.bawa.wallet.ui.CleanErrors.Context.ACTION,
                                        "STON.fi",
                                    ).resolve(context)
                                },
                            )
                            busy = false
                        }
                    },
                )
                HouseTextButton(
                    label = stringResource(R.string.swap_new_quote),
                    enabled = !busy,
                    onClick = { quote = null },
                )
            }
            HouseTextButton(
                label = stringResource(R.string.history_cancel),
                onClick = onDismiss,
            )
        } else {
            HouseGroupCard {
                HouseInfoRow(
                    stringResource(R.string.ton_swap_from),
                    formatTokenAmount(
                        prepared.quote.cross.fromAmount,
                        prepared.offer.decimals, prepared.offer.symbol,
                    ),
                    valueMono = true,
                )
                HouseInfoRow(
                    stringResource(R.string.ton_swap_to),
                    formatTokenAmount(
                        prepared.quote.cross.toAmount,
                        prepared.ask.decimals, prepared.ask.symbol,
                    ),
                    valueMono = true,
                )
                prepared.quote.cross.toAmountMin?.let { min ->
                    HouseInfoRow(
                        stringResource(R.string.swap_minimum_received),
                        formatTokenAmount(
                            min, prepared.ask.decimals, prepared.ask.symbol,
                        ),
                        valueMono = true,
                    )
                }
                HouseInfoRow(
                    stringResource(R.string.history_attached),
                    formatTokenAmount(prepared.attachedNano, 9, "TON"),
                    valueMono = true,
                )
            }
            Text(
                stringResource(R.string.ton_swap_refund_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            error?.let { line ->
                Text(
                    line,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("ton-swap-error"),
                )
            }
            HousePrimaryButton(
                label = stringResource(R.string.ton_swap_confirm),
                enabled = canBroadcast, working = busy,
                testTag = "ton-swap-confirm",
                onClick = { broadcast() },
            )
            SwipeToConfirm(
                label = stringResource(R.string.ton_swap_swipe),
                armed = canBroadcast,
                onConfirm = { broadcast() },
                testTagPrefix = "ton-swap-swipe",
            )
            HouseTextButton(
                label = stringResource(R.string.history_change),
                enabled = !busy,
                onClick = { review = null },
            )
        }
    }
}
