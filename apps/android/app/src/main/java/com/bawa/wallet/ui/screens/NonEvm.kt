package com.bawa.wallet.ui.screens

import androidx.compose.ui.res.stringResource
import com.bawa.wallet.R
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.asFigures

import com.bawa.wallet.ui.icons.AppIcons

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.bawa.wallet.nonevm.UtxoChains
import com.bawa.wallet.send.ScreenLevel
import com.bawa.wallet.ui.Haptics
import com.bawa.wallet.ui.houseSheetPadding
import com.bawa.wallet.ui.HouseField
import com.bawa.wallet.ui.HouseOutlinedField
import com.bawa.wallet.ui.SendFieldLabel
import com.bawa.wallet.ui.WalletViewModel
import com.bawa.wallet.ui.rememberHapticPerformer
import com.bawa.wallet.ui.formatTokenAmount
import com.bawa.wallet.ui.theme.ChainColors
import com.bawa.wallet.ui.rememberAnimatedValue
import com.bawa.wallet.ui.WorkingButtonContent
import com.bawa.wallet.ui.SettleButtonContent
import kotlinx.coroutines.launch
import java.math.BigDecimal
import com.bawa.wallet.ui.theme.Spacing

/**
 * Bitcoin / Solana detail + send (B24). One screen, three modes:
 * detail (balance, receive address + QR), send form, and for BTC a
 * review step showing the planner's fee before broadcast.
 */

/** Per-family network warning (shared: detail + unified Receive). */
@Composable
internal fun nonEvmReceiveWarning(item: WalletViewModel.NonEvmUi): String =
    when (item.kind) {
                    "BTC" ->
                        stringResource(R.string.nonevm_warn_btc)
                    "BCH" ->
                        stringResource(R.string.nonevm_warn_bch)
                    "LTC" ->
                        stringResource(R.string.nonevm_warn_ltc)
                    "DOGE" ->
                        stringResource(R.string.nonevm_warn_doge)
                    "DASH" ->
                        stringResource(R.string.nonevm_warn_dash)
                    "ZEC" ->
                        stringResource(R.string.nonevm_warn_zec)
                    "ATOM" ->
                        stringResource(R.string.nonevm_warn_atom)
                    "OSMO" ->
                        stringResource(R.string.nonevm_warn_osmo)
                    "TIA" ->
                        stringResource(R.string.nonevm_warn_tia)
                    "INJ" ->
                        stringResource(R.string.nonevm_warn_inj)
                    "SEI" ->
                        stringResource(R.string.nonevm_warn_sei)
                    "RUNE" ->
                        stringResource(R.string.nonevm_warn_rune)
                    "CACAO" ->
                        stringResource(R.string.nonevm_warn_cacao)
                    "NOBLE" ->
                        stringResource(R.string.nonevm_warn_noble)
                    "TON" ->
                        stringResource(R.string.nonevm_warn_ton)
                    "TRX" ->
                        stringResource(R.string.nonevm_warn_trx)
                    "SUI" ->
                        stringResource(R.string.nonevm_warn_sui)
                    "APT" ->
                        stringResource(R.string.nonevm_warn_apt)
                    "XRP" ->
                        stringResource(R.string.nonevm_warn_xrp)
                    "NEAR" ->
                        stringResource(R.string.nonevm_warn_near)
                    "XLM" ->
                        stringResource(R.string.nonevm_warn_xlm)
                    "ALGO" ->
                        stringResource(R.string.nonevm_warn_algo)
                    "DOT" ->
                        stringResource(R.string.nonevm_warn_dot)
                    "ADA" ->
                        stringResource(R.string.nonevm_warn_ada)
                    "SPL" ->
                        stringResource(R.string.nonevm_warn_spl, item.symbol)
                    else ->
                        stringResource(R.string.nonevm_warn_sol, item.symbol)
                }

/** BH-001/014: the intent a caller opens this page with —
 *  Send/Receive/Swap must land on that flow, never erase the
 *  intent into the market/detail page. */
enum class NonEvmInitialMode { DETAIL, SEND, RECEIVE, SWAP }

@Composable
fun NonEvmScreen(
    vm: WalletViewModel,
    item: WalletViewModel.NonEvmUi,
    // G15 (GPT-03 §6): a scanned/pasted import pre-fills the send
    // form for this family. Imported fields are locked (read-only)
    // while [importedLocked] holds; the form's "Start manual send"
    // action is the discard path back to editable fields.
    // [initialAmountText] is in the form's own denomination —
    // decimal BTC for the BTC form, decimal SOL for the SOL form.
    // (Declared before onBack so existing trailing-lambda callers
    // keep binding to onBack unchanged.)
    initialRecipient: String? = null,
    initialAmountText: String? = null,
    importedLocked: Boolean = false,
    // RECHECK F3: BIP-21 label/message from the scanned link,
    // shown read-only in the UTXO send form.
    importedLabel: String? = null,
    importedMessage: String? = null,
    initialMode: NonEvmInitialMode = NonEvmInitialMode.DETAIL,
    onBack: () -> Unit,
) {
    // S2: display currency + rate (fallback-resolved by the VM).
    val fiatDisplay by vm.fiatDisplay.collectAsState()
    // B5: QR beam/gradient frame retired (B1 Receive parity).
    var sending by remember {
        mutableStateOf(
            (importedLocked && initialRecipient != null) ||
                initialMode == NonEvmInitialMode.SEND,
        )
    }
    var receiving by remember {
        mutableStateOf(initialMode == NonEvmInitialMode.RECEIVE)
    }
    var swapping by remember {
        mutableStateOf(
            initialMode == NonEvmInitialMode.SWAP &&
                (item.kind == "SOL" || item.kind == "TON"),
        )
    }
    // QA2-002: the detail owns its system-Back behaviour, the
    // QA-019 treatment applied at the screen itself rather than
    // left to each host. The hosts' own handlers (Receive's
    // selectedKey handler, Portfolio's detail handler,
    // AppRoot's overlay handler) each cover some entries and
    // none covers all; a detail that pops via its own onBack
    // wherever it is hosted cannot fall through to finishing
    // the activity. This handler composes after the hosts', so
    // exactly one handler fires per press — the same single
    // pop the host handler would have made.
    androidx.activity.compose.BackHandler {
        when {
            receiving -> receiving = false
            swapping -> swapping = false
            sending && initialMode != NonEvmInitialMode.SEND -> sending = false
            else -> onBack()
        }
    }
    // V2: the detail hero's balance + fiat figures tween
    // between refreshes like every other display surface (the
    // shared helper, subject = this entry's address). The send
    // forms below are untouched — their "Balance:" lines and
    // the BTC review step are form/review figures, not display
    // figures, and stay rock-still. Note the entry arrives as a
    // snapshot from the portfolio, so in practice the tween is
    // seen when a refreshed entry reaches this screen; the
    // wiring is the same either way.
    val animatedRaw = rememberAnimatedValue(
        BigDecimal(item.balanceRaw),
        subjectKey = item.address,
    ) ?: BigDecimal(item.balanceRaw)
    val animatedUsd = rememberAnimatedValue(
        item.usdValue,
        subjectKey = item.address,
    ) ?: item.usdValue
    // VR-4: the family's accent key (the AssetKeys sentinels),
    // computed once — the hero mark and the receive card's
    // gradient frame both read it. R7: the five UTXO chains
    // continue the sentinel run (-4…-8); ChainColors has no
    // measured accent for them yet, so they resolve to the
    // Muted fallback (the Batch 2 initials-fallback precedent
    // — no brand colour is invented without the VR-1
    // measurement procedure).
    val familyChainKey = when (item.kind) {
        "BTC" -> -1L
        "BCH" -> -4L
        "LTC" -> -5L
        "DOGE" -> -6L
        "DASH" -> -7L
        "ZEC" -> -8L
        // R1: the eight Cosmos chains under their own
        // sentinels (-9…-16); Muted initials via
        // ChainColors' fallback, as for the UTXO chains.
        "ATOM", "OSMO", "TIA", "INJ", "SEI", "RUNE", "CACAO", "NOBLE" ->
            com.bawa.wallet.nonevm.CosmosChains.chainIdFor(item.kind)
        // R2/R3: TON (-17) and Tron (-18) under their own
        // sentinels; Muted initials via ChainColors'
        // fallback, as for the UTXO and Cosmos chains.
        "TON" -> com.bawa.wallet.nonevm.TonChains.chainIdFor(item.kind)
        "TRX" -> com.bawa.wallet.nonevm.TronChains.chainIdFor(item.kind)
        // R4/R5: Sui (-19) and Aptos (-20) under their own
        // sentinels; Muted initials via ChainColors'
        // fallback, as for the UTXO and Cosmos chains.
        "SUI" -> com.bawa.wallet.nonevm.SuiChains.chainIdFor(item.kind)
        "APT" -> com.bawa.wallet.nonevm.AptosChains.chainIdFor(item.kind)
        // R6: the six singles (-21…-26) under their own
        // sentinels; Muted initials via ChainColors'
        // fallback, as for the UTXO and Cosmos chains.
        "XRP", "NEAR", "XLM", "ALGO", "DOT", "ADA" ->
            com.bawa.wallet.nonevm.SinglesChains.chainIdFor(item.kind)
        else -> -2L // SOL + SPL (the SPL hero overrides with -3L below)
    }
    // D3 (§24): header + balance hero stay fixed; the
    // detail scrolls beneath them and the send form gets
    // the bounded remaining height so its CTA can pin in
    // thumb reach (HouseFormScaffold) instead of floating
    // mid-screen over a void inside one root scroll.
    Column(
        modifier = Modifier.fillMaxSize().padding(Spacing.lg),
    ) {
        // Wave40: header disc/name align first line at large font.
        // Mega unified token click: EVM token-page header
        // anatomy — back, 48dp disc, name, symbol meta.
        Row(verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) androidx.compose.ui.Alignment.Top else androidx.compose.ui.Alignment.CenterVertically) {
            HouseIconButton(
                icon = com.bawa.wallet.ui.icons.AppIcons.ChevronLeftOutline,
                contentDescription = stringResource(R.string.nonevm_back_portfolio),
                onClick = {
                    when {
                        receiving -> receiving = false
                        swapping -> swapping = false
                        sending && initialMode != NonEvmInitialMode.SEND ->
                            sending = false
                        else -> onBack()
                    }
                },
            )
            Spacer(Modifier.width(Spacing.xs))
            if (item.kind == "SPL") {
                TokenIconWithBadge(item.symbol, -3L, item.mint, iconSize = SizeTokens.TouchTarget)
            } else {
                TokenIcon(item.symbol, familyChainKey, null, iconSize = SizeTokens.TouchTarget)
            }
            Spacer(Modifier.width(Spacing.md))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    item.name,
                    style = MaterialTheme.typography.titleLarge,
                    // Wave35: identity name explicit ink.
                    color = MaterialTheme.colorScheme.onSurface,
                    // Wave20: token identity name uncapped.
                    maxLines = Int.MAX_VALUE,
                )
                Text(
                    item.symbol,
                    // Wave16: symbol identity full ink.
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    // Wave40: symbol identity uncapped.
                    maxLines = Int.MAX_VALUE,
                )
            }
        }
        Spacer(Modifier.height(Spacing.md))
        if (receiving) {
          Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())
                .padding(bottom = Spacing.xxl),
          ) {
            NonEvmReceiveCluster(item)
          }
        } else if (swapping) {
          Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())
                .padding(bottom = Spacing.xxl),
          ) {
            if (item.kind == "SOL") {
                SolanaSwapSection(vm, item) { swapping = false }
            } else {
                TonSwapSection(vm, item) { swapping = false }
            }
          }
        } else if (!sending) {
          Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())
                .padding(bottom = Spacing.xxl),
          ) {
            // Spec 23 Dec unified token page: CELO template
            // order — price/chart, actions, position, market
            // details, receive, history (every token family).
            if (item.kind == "SPL" && item.mint != null) {
                SplMarketSection(vm, item, fiatDisplay, TokenMarketPart.PRICE_CHART)
                Spacer(Modifier.height(Spacing.md))
            }
            if (item.kind != "SPL") {
                NativeMarketSection(vm, item, fiatDisplay, TokenMarketPart.PRICE_CHART)
                Spacer(Modifier.height(Spacing.md))
            }
            // BH-014: actions + position lead; market below.
            // QA-011: the action row leads the page, as on the
            // token detail — Send first, and ALWAYS enabled:
            // the form opens at zero (or unknown) balance and
            // explains itself inside, the EVM send's behaviour.
            // The button used to sit below the receive card,
            // partly cut by the nav bar, hard-disabled at zero
            // so the form could not even be shown. The balance
            // notes that explained the disabling stay, as
            // information under the row.
            // Makeover IV B5: actions in one filled group —
            // discs no longer stranded at the edges over void.
            // Wave43: quick action row align — shorter
            // action top-aligns with wrapped neighbour.
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) androidx.compose.ui.Alignment.Top else androidx.compose.ui.Alignment.CenterVertically) {
                HouseQuickAction(
                    icon = com.bawa.wallet.ui.icons.AppIcons.SendOutline,
                    label = stringResource(R.string.nonevm_send),
                    onClick = { sending = true },
                    enabled = true,
                    modifier = Modifier.weight(1f),
                    testTag = "nonevm-send-open", widePill = true, discSize = SizeTokens.ActionPillHeight,
                    tinted = true,
                )
                if (item.kind == "SOL" || item.kind == "TON") {
                    HouseQuickAction(
                        icon = com.bawa.wallet.ui.icons.AppIcons.SwapOutline,
                        label = stringResource(R.string.nav_swap),
                        onClick = { swapping = true },
                        enabled = true,
                        modifier = Modifier.weight(1f),
                        testTag = "nonevm-swap-open", widePill = true, discSize = SizeTokens.ActionPillHeight,
                        tinted = true,
                    )
                }
                HouseQuickAction(
                    icon = com.bawa.wallet.ui.icons.AppIcons.ReceiveOutline,
                    label = stringResource(R.string.common_receive),
                    // BH-014: Receive opens the receive surface
                    // (QR/address/copy), never a silent copy.
                    onClick = { receiving = true },
                    enabled = true,
                    modifier = Modifier.weight(1f),
                    testTag = "nonevm-receive-open", widePill = true, discSize = SizeTokens.ActionPillHeight,
                    tinted = true,
                )
            }
            if (!item.balanceKnown) {
                // AUD-016: the failed-read state in words — the
                // figure is unknown, not zero.
                Text(
                    stringResource(R.string.nonevm_balance_unavailable),
                    style = MaterialTheme.typography.bodyMedium,
                    // Wave35: status line explicit ink.
                    color = MaterialTheme.colorScheme.onSurface,
                    // Wave40: status disclosure uncapped.
                    maxLines = Int.MAX_VALUE,
                )
            } else if (item.balanceRaw.signum() == 0) {
                Text(
                    stringResource(R.string.nonevm_no_balance_yet),
                    style = MaterialTheme.typography.bodyMedium,
                    // Wave35: status line explicit ink.
                    color = MaterialTheme.colorScheme.onSurface,
                    // Wave40: status disclosure uncapped.
                    maxLines = Int.MAX_VALUE,
                )
            }
            Spacer(Modifier.height(Spacing.md))
            // Mega token-chart: Your position panel after
            // actions — EVM token-page order (identity,
            // price/chart, actions, position, receive,
            // history) on every token family.
            HouseSectionLabel(stringResource(R.string.portfolio_your_position))
            Spacer(Modifier.height(Spacing.sm))
            // Balance hero (U6): the BTC/SOL pages get the token page's
            // type treatment instead of a bare title + line. S6: the
            // bundled brand mark sits beside the name/balance, at the
            // token page's 48 dp icon size.
            // Makeover IV B5: balance hero panel (F0 filled
            // group, Token-page grammar) — figure first, fiat
            // twin under it, chain disc as identity.
            // Mega: disc lives in header; balance card is the
            // position figure only (EVM position-card grammar).
            HouseGroupCard {
            Row(verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) androidx.compose.ui.Alignment.Top else androidx.compose.ui.Alignment.CenterVertically) {
                Column {
                    val balanceText = if (item.balanceKnown) {
                        formatTokenAmount(animatedRaw.toBigInteger(), item.decimals, item.symbol)
                    } else {
                        // AUD-016: an unknown balance headlines as
                        // unavailable — never as "0 BTC / 0 SOL".
                        "—"
                    }
                    Text(
                        balanceText,
                        // Connect3h: hero step-down, never wrap/clip.
                        style = heroFigureStyle(balanceText),
                        // Wave35: hero figure explicit ink.
                        color = MaterialTheme.colorScheme.onSurface,
                        // Wave20: hero money figure uncapped.
                        maxLines = Int.MAX_VALUE,
                    )
                    animatedUsd?.let {
                        Text(
                            "≈ ${formatUsdPrice(it, fiatDisplay.currency, fiatDisplay.rate)}",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            // Wave40: fiat money uncapped.
                            maxLines = Int.MAX_VALUE,
                        )
                    }
                }
            }
            }
            // DEEPTEST D: SPL tokens get the token page's
            // price + live chart (custom / pump.fun mints
            // included) — before this the SPL detail showed
            // a balance value and no unit price or chart.
            if (item.kind == "SPL" && item.mint != null) {
                SplMarketSection(vm, item, fiatDisplay, TokenMarketPart.DETAILS)
                Spacer(Modifier.height(Spacing.md))
            }
            // Batch 1 (audit A): non-EVM natives (BTC/SOL/
            // XRP/DOGE/ADA/...) get the price + live chart
            // section too — before, only SPL had one and a
            // native detail showed balance + receive only.
            // Mega token-chart: every native kind gets the
            // same market anatomy; a kind with no keyless
            // series source (CACAO) shows the honest
            // no-chart state instead of a missing section.
            if (item.kind != "SPL") {
                NativeMarketSection(vm, item, fiatDisplay, TokenMarketPart.DETAILS)
                Spacer(Modifier.height(Spacing.md))
            }
            NonEvmReceiveCluster(item)
            // RECHECK F2: history (and TON Jettons) below the
            // receive cluster — deadline-bounded reads with
            // honest empty/error states. The ViewModel is
            // wired through so Jetton send (TON) and Sui
            // message signing are reachable from here.
            NonEvmHistorySection(item, vm)
            TonJettonsSection(item, vm)
            // QA-011: the Send button and the alert entry that
            // used to stand here — below the receive card,
            // Send hard-disabled at zero balance — moved to
            // the action row at the page's head (above).
            if (item.kind == "SOL") {
                // G22–G24: tokens, staking and swaps live on the
                // SOL page — the assets-act layer of the wallet.
                SolanaSections(vm, item)
            }
          }
        } else {
          Box(modifier = Modifier.weight(1f)) {
        if (item.kind == "SPL") {
            SplSendRoute(vm, item) { sending = false }
        } else if (item.kind == "SOL") {
            SolSendForm(vm, item, initialRecipient, initialAmountText, importedLocked) { sending = false }
        } else if (item.kind == "TON") {
            // R2: TON has its own send form (TonSendForm
            // below) — its fee is estimated per message;
            // confirmations poll vm.tonConfirmations.
            TonSendForm(vm, item, initialRecipient, initialAmountText, importedLocked) { sending = false }
        } else if (item.kind == "TRX") {
            // R3: Tron has its own send form (TronSendForm
            // below) — its fee is computed from the signed
            // transaction's bandwidth.
            TronSendForm(vm, item, initialRecipient, initialAmountText, importedLocked) { sending = false }
        } else if (item.kind == "SUI") {
            // R4: Sui has its own send form (SuiSendForm
            // below) — its fee is the gas-budget cap and it
            // spends the account's SUI Coin objects.
            SuiSendForm(vm, item, initialRecipient, initialAmountText, importedLocked) { sending = false }
        } else if (item.kind == "APT") {
            // R5: Aptos has its own send form
            // (AptosSendForm below) — its fee is the
            // max-gas cap at the live gas-unit price.
            AptosSendForm(vm, item, initialRecipient, initialAmountText, importedLocked) { sending = false }
        } else if (item.kind == "XRP") {
            // R6: XRP has its own send form (XrpSendForm
            // below) — its fee is the live open-ledger
            // fee, and it carries a destination-tag field.
            XrpSendForm(vm, item, initialRecipient, initialAmountText, importedLocked) { sending = false }
        } else if (item.kind == "NEAR") {
            // R6: NEAR has its own send form (NearSendForm
            // below) — its fee is the live gas price ×
            // the transfer gas cap, in yocto (BigInteger).
            NearSendForm(vm, item, initialRecipient, initialAmountText, importedLocked) { sending = false }
        } else if (item.kind == "XLM") {
            // R6: Stellar has its own send form
            // (StellarSendForm below) — its fee is the
            // live base fee, and it carries a memo field.
            StellarSendForm(vm, item, initialRecipient, initialAmountText, importedLocked) { sending = false }
        } else if (item.kind == "ALGO") {
            // R6: Algorand has its own send form
            // (AlgorandSendForm below) — its fee is the
            // live min-fee.
            AlgorandSendForm(vm, item, initialRecipient, initialAmountText, importedLocked) { sending = false }
        } else if (item.kind == "DOT") {
            // R6: Polkadot has its own send form
            // (PolkadotSendForm below) — its fee is
            // priced from the signed extrinsic, and it
            // has no keyless confirmations (see the
            // form's note).
            PolkadotSendForm(vm, item, initialRecipient, initialAmountText, importedLocked) { sending = false }
        } else if (item.kind == "ADA") {
            // R6: Cardano has its own send form
            // (CardanoSendForm below) — its fee comes
            // from the WalletCore plan over the live
            // UTXOs.
            CardanoSendForm(vm, item, initialRecipient, initialAmountText, importedLocked) { sending = false }
        } else if (com.bawa.wallet.nonevm.CosmosChains.isCosmosKind(item.kind)) {
            // R1: the eight Cosmos chains share the Cosmos
            // send form (CosmosSendForm below) — never the
            // UTXO form (their amounts are BigInteger-scale
            // and their signing is WalletCore Cosmos proto).
            CosmosSendForm(vm, item, initialRecipient, initialAmountText, importedLocked) { sending = false }
        } else {
            // R7: BTC + the five UTXO chains share the one
            // generalised send form (UtxoSendForm below).
            UtxoSendForm(vm, item, initialRecipient, initialAmountText, importedLocked, importedLabel, importedMessage) { sending = false }
        }
          }
        }
    }
}

/**
 * DU-5: the network chip on the BTC/SOL QR card — the
 * family's bundled brand mark + name (Bitcoin / Solana),
 * the same top-left corner the EVM card's chip occupies.
 * Display only: this screen's network is the asset's own;
 * there is nothing to switch to from here.
 *
 * VR-4 (visual redesign spec section 3.4): the chip takes
 * the family's colour under the same three tiers as the
 * EVM card's chip (see ReceiveNetworkChip): filled accent
 * where VR-1 approved an on-accent pairing — both families
 * here qualify (ink on BTC orange, white on SOL purple) —
 * the tint tier where no pairing clears the floor, and the
 * shipped neutral form where the accent has no text form.
 * The card is white in both themes, so the tint tier reads
 * the light text variant, as on the EVM card.
 */

/** BH-001/014: the receive cluster (QR + address + copy +
 *  payment link), shared by the detail page and the Receive
 *  mode a caller opens directly. */
@Composable
private fun NonEvmReceiveCluster(item: WalletViewModel.NonEvmUi) {
    val copyContext = androidx.compose.ui.platform.LocalContext.current
    val haptics = rememberHapticPerformer()
    var copied by remember { mutableStateOf(false) }
    var toastMessage by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            kotlinx.coroutines.delay(com.bawa.wallet.ui.CopyToastPolicy.DURATION_MS)
            toastMessage = null
        }
    }
    if (toastMessage != null) {
        androidx.compose.ui.window.Popup(
            alignment = androidx.compose.ui.Alignment.BottomCenter,
            properties = androidx.compose.ui.window.PopupProperties(focusable = false),
        ) {
            com.bawa.wallet.ui.CopyToast(
                toastMessage,
                modifier = Modifier.padding(bottom = Spacing.xxl),
            )
        }
    }
    LaunchedEffect(copied) {
        if (copied) {
            kotlinx.coroutines.delay(com.bawa.wallet.ui.theme.MotionTokens.SettleMs)
            copied = false
        }
    }
    Column {
            Spacer(Modifier.height(Spacing.md))
            // B5 loop 2: flat receive cluster — no card-in-card,
            // no duplicate network chip (title + disc carry it).
            // QR sits on its white plate; grouped address is
            // plain mono below. Renderer/payload/size unchanged.
            // Makeover IV B5: QR hero on the brand gradient
            // ground (B1 Receive parity); shipped renderer,
            // payload and 256dp size untouched inside.
            // ICON-QR unified Receive: same white QR card as
            // EVM Receive (no gradient slab), address inside.
            androidx.compose.material3.Surface(
                shape = MaterialTheme.shapes.large,
                color = com.bawa.wallet.ui.theme.OverlayColors.OnImage,
                // Wave36: QR plate content ink explicit
                // (EVM Receive parity, QrCardColors.Ink).
                contentColor = com.bawa.wallet.ui.theme.QrCardColors.Ink,
                border = androidx.compose.foundation.BorderStroke(
                    SizeTokens.Hairline, MaterialTheme.colorScheme.outlineVariant,
                ),
                shadowElevation = SizeTokens.RingStroke,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.md),
                    horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                ) {
                    QrMatrix(
                        symbol = item.symbol,
                        chainKey = nonEvmChainKey(item.kind),
                        contract = item.mint,
                        payload = if (item.kind in com.bawa.wallet.qr.PaymentLinks.UTXO_KINDS) {
                            com.bawa.wallet.qr.PaymentLinks.build(item.kind, item.address)
                                ?: item.address
                        } else {
                            item.address
                        },
                    )
                    Spacer(Modifier.height(Spacing.xs))
                    AddressBlock(address = item.address, onLightCard = true)
                }
            }

            Spacer(Modifier.height(Spacing.md))
            // G15 (GPT-03 §4): the per-family network-warning
            // banner — persistent, non-dismissible.
            HouseBanner(
                text = nonEvmReceiveWarning(item),
                tone = HouseBannerTone.CAUTION,
                modifier = Modifier.testTag("nonevm-network-warning"),
            )
            Spacer(Modifier.height(Spacing.md))
            HousePrimaryButton(label = stringResource(R.string.common_copy_address), content = { SettleButtonContent(
                    settled = copied,
                    // Wave36: settle verb titleMedium +
                    // paired ink, uncapped centred
                    // (AddressBlock species, was bare).
                    idle = { Text(stringResource(R.string.common_copy_address), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimary, maxLines = Int.MAX_VALUE, textAlign = androidx.compose.ui.text.style.TextAlign.Center) },
                    done = { Text(stringResource(R.string.common_copied), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimary, maxLines = Int.MAX_VALUE, textAlign = androidx.compose.ui.text.style.TextAlign.Center) },
                ) }, onClick = {
                    com.bawa.wallet.ui.ClipboardGuard.copyPublic(copyContext, "address", item.address)
                    haptics.perform(Haptics.Action.COPY)
                    copied = true
                    toastMessage = com.bawa.wallet.ui.CopyToastPolicy.messageFor("address")
                })
            // RECHECK F2 (R13): copy this chain's payment
            // link (scheme URI naming the chain + address).
            // Core receive surface, like the amount request
            // on the EVM Receive — not Widget-gated (see
            // qr/PaymentLinks).
            com.bawa.wallet.qr.PaymentLinks.build(item.kind, item.address)?.let { link ->
                Spacer(Modifier.height(Spacing.sm))
                var linkCopied by remember { mutableStateOf(false) }
                LaunchedEffect(linkCopied) {
                    if (linkCopied) {
                        kotlinx.coroutines.delay(com.bawa.wallet.ui.theme.MotionTokens.SettleMs)
                        linkCopied = false
                    }
                }
                HouseSecondaryButton(label = stringResource(R.string.receive_copy_payment_link), modifier = Modifier.fillMaxWidth(), testTag = "nonevm-copy-payment-link", content = { SettleButtonContent(
                        settled = linkCopied,
                        // Wave36: settle verb titleMedium +
                        // paired ink, uncapped centred.
                        idle = { Text(stringResource(R.string.receive_copy_payment_link), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSecondaryContainer, maxLines = Int.MAX_VALUE, textAlign = androidx.compose.ui.text.style.TextAlign.Center) },
                        done = { Text(stringResource(R.string.common_copied), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSecondaryContainer, maxLines = Int.MAX_VALUE, textAlign = androidx.compose.ui.text.style.TextAlign.Center) },
                    ) }, onClick = {
                        com.bawa.wallet.ui.ClipboardGuard.copyPublic(copyContext, "payment link", link)
                        haptics.perform(Haptics.Action.COPY)
                        linkCopied = true
                        toastMessage = com.bawa.wallet.ui.CopyToastPolicy.messageFor("payment link")
                    })
            }
    }
}

/** Sentinel chain key per non-EVM kind (chip + QR centre). */
internal fun nonEvmChainKey(kind: String): Long = when (kind) {
    "BTC" -> -1L
    "BCH" -> -4L
    "LTC" -> -5L
    "DOGE" -> -6L
    "DASH" -> -7L
    "ZEC" -> -8L
    "ATOM", "OSMO", "TIA", "INJ", "SEI", "RUNE", "CACAO", "NOBLE" ->
        com.bawa.wallet.nonevm.CosmosChains.chainIdFor(kind)
    "TON" -> com.bawa.wallet.nonevm.TonChains.chainIdFor(kind)
    "TRX" -> com.bawa.wallet.nonevm.TronChains.chainIdFor(kind)
    "SUI" -> com.bawa.wallet.nonevm.SuiChains.chainIdFor(kind)
    "APT" -> com.bawa.wallet.nonevm.AptosChains.chainIdFor(kind)
    "XRP", "NEAR", "XLM", "ALGO", "DOT", "ADA" ->
        com.bawa.wallet.nonevm.SinglesChains.chainIdFor(kind)
    else -> -2L
}


/**
 * Mega token-chart: the ONE chart anatomy every token family
 * renders — scrub line/candles with readout + a11y explore
 * (ScrubbableChart, the EVM token page's chart), compact
 * range segment + Line/Candles toggle, reserved skeleton
 * while loading (no pop-in shoving the page), honest
 * too-new/failed/empty states with Retry. SPL and native
 * sections differ only in their price source and tags.
 */
@Composable
private fun TokenChartAnatomy(
    ui: com.bawa.wallet.ui.AssetMarketUi?,
    fiatDisplay: com.bawa.wallet.ui.FiatDisplay,
    tagPrefix: String,
    onRange: (com.bawa.wallet.market.ChartRange) -> Unit,
    onRetry: () -> Unit,
    // False when the price block above already states the
    // no-data verdict (SPL no reliable price) — one state
    // block per page, never two stacked.
    emptyState: Boolean = true,
    // Mega token-chart: scrub drives the price headline,
    // the EVM token page's ScrubPricePolicy behaviour.
    onScrubPrice: ((java.math.BigDecimal?) -> Unit)? = null,
) {
    val range = ui?.range ?: com.bawa.wallet.market.ChartRange.H24
    val points = ui?.points ?: emptyList()
    val candles = ui?.candles ?: emptyList()
    val loading = ui?.loading ?: true
    var candleMode by remember(ui?.assetKey) { mutableStateOf(false) }
    val haptics = rememberHapticPerformer()
    Spacer(Modifier.height(Spacing.sm))
    if (points.size >= 2) {
        ScrubbableChart(
            points = points,
            candles = candles,
            showCandles = candleMode && candles.size >= 2,
            range = range,
            fiatCurrency = fiatDisplay.currency,
            fxRate = fiatDisplay.rate,
            coarseSeries = ui?.chartIsFallback == true,
            onScrubPrice = onScrubPrice,
        )
    } else if (loading) {
        SkeletonChart()
    } else if (emptyState) {
        HouseStateBlock(
            compact = true,
            heading = stringResource(
                when {
                    ui?.chartTooNew == true -> R.string.portfolio_chart_too_new
                    ui?.chartFailed == true -> R.string.nonevm_chart_didnt_load
                    else -> R.string.nonevm_no_chart_data
                },
            ),
            detail = if (ui?.chartTooNew == true) {
                stringResource(R.string.portfolio_chart_too_new_detail)
            } else {
                null
            },
            actionLabel = if (ui?.chartFailed == true) {
                stringResource(R.string.common_retry)
            } else {
                null
            },
            actionTestTag = tagPrefix + "chart-retry",
            onAction = if (ui?.chartFailed == true) onRetry else null,
            modifier = Modifier.testTag(tagPrefix + "chart-empty"),
        )
    }
    if (points.size >= 2 || loading) {
        Spacer(Modifier.height(Spacing.sm))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) androidx.compose.ui.Alignment.Top else androidx.compose.ui.Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            val range24hLabel = stringResource(R.string.portfolio_range_24h)
            val range7dLabel = stringResource(R.string.portfolio_range_7d)
            val range30dLabel = stringResource(R.string.portfolio_range_30d)
            HouseCompactSegment(
                items = listOf(range24hLabel, range7dLabel, range30dLabel),
                selected = when (range) {
                    com.bawa.wallet.market.ChartRange.H24 -> range24hLabel
                    com.bawa.wallet.market.ChartRange.D7 -> range7dLabel
                    com.bawa.wallet.market.ChartRange.D30 -> range30dLabel
                },
                onSelect = { label ->
                    haptics.perform(Haptics.Action.SEGMENT)
                    onRange(
                        when (label) {
                            range7dLabel -> com.bawa.wallet.market.ChartRange.D7
                            range30dLabel -> com.bawa.wallet.market.ChartRange.D30
                            else -> com.bawa.wallet.market.ChartRange.H24
                        },
                    )
                },
                modifier = Modifier.weight(1f),
                equalWeight = true,
                testTag = tagPrefix + "chart-range-segment", // Wave40: segment/mode align
            )
            if (candles.size >= 2) {
                HouseTextButton(
                    label = if (candleMode) {
                        stringResource(R.string.portfolio_chart_line)
                    } else {
                        stringResource(R.string.portfolio_chart_candles)
                    },
                    pill = true,
                    testTag = tagPrefix + "chart-mode-segment",
                    onClick = {
                        haptics.perform(Haptics.Action.SEGMENT)
                        candleMode = !candleMode
                    },
                )
            }
        }
    }
}

/**
 * DEEPTEST D: the SPL detail's market section — unit price
 * (TinyPricePolicy shape for memecoins), 24h change, live
 * chart with range pills, honest no-price / no-chart /
 * failed / stale states. Loads on entry and re-runs the
 * loader every LiveChartPolicy interval while composed;
 * leaving the page stops it. A failed tick keeps the
 * last-good snapshot badged (loadSplMarket).
 */
/** Spec 23 Dec unified token page (CELO template):
 *  price/chart first, actions, position, then market
 *  details — the market section renders in two parts. */
internal enum class TokenMarketPart { PRICE_CHART, DETAILS }

@Suppress("LongMethod") // spec 23 Dec part split; one section, two render parts
@Composable
private fun SplMarketSection(
    vm: WalletViewModel,
    item: WalletViewModel.NonEvmUi,
    fiatDisplay: com.bawa.wallet.ui.FiatDisplay,
    part: TokenMarketPart,
) {
    val mint = item.mint ?: return
    val market by vm.splMarket.collectAsState()
    val ui = market?.takeIf { it.assetKey == "solana:$mint" }
    val range = ui?.range ?: com.bawa.wallet.market.ChartRange.H24
    LaunchedEffect(mint) { if (part == TokenMarketPart.PRICE_CHART) vm.loadSplMarket(mint, fallbackPrice = item.usdPrice) }
    val liveRange by androidx.compose.runtime.rememberUpdatedState(range)
    LaunchedEffect(mint) {
        while (true) {
            kotlinx.coroutines.delay(
                com.bawa.wallet.market.LiveChartPolicy.REFRESH_INTERVAL_MILLIS,
            )
            if (part == TokenMarketPart.PRICE_CHART) vm.loadSplMarket(mint, liveRange, item.usdPrice)
        }
    }
    val stats = ui?.stats
    var scrubPrice by remember(mint, range) {
        mutableStateOf<java.math.BigDecimal?>(null)
    }
    val points = ui?.points ?: emptyList()
    // Batch 3: professional details + supply/security.
    val detailsState by vm.tokenDetails.collectAsState()
    val details = detailsState?.takeIf { it.assetKey == "solana:$mint" }?.details
    val securityState by vm.splSecurity.collectAsState()
    val security = securityState?.takeIf { it.assetKey == mint }
    LaunchedEffect(mint) {
        if (part != TokenMarketPart.PRICE_CHART) return@LaunchedEffect
        vm.loadSplTokenDetails(mint)
        vm.loadSplSecurity(mint)
        vm.loadPumpCurve(mint)
    }
    val pumpCurveState by vm.pumpCurve.collectAsState()
    val pumpCurve = pumpCurveState?.takeIf { it.first == mint }?.second
    var browserPage by remember(mint) {
        mutableStateOf<Pair<String, String>?>(null)
    }
    if (part == TokenMarketPart.DETAILS) browserPage?.let { (title, url) ->
        InAppBrowserScreen(
            title = title, url = url, viewOnlyNote = null,
            onBack = { browserPage = null },
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
    if (part == TokenMarketPart.PRICE_CHART) {
    HouseGroupCard {
        when {
            stats != null -> {
                Row(verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) androidx.compose.ui.Alignment.Top else androidx.compose.ui.Alignment.CenterVertically) {
                    val headline = com.bawa.wallet.ui.ScrubPricePolicy
                        .headlinePrice(scrubPrice, stats.priceUsd)
                        ?: stats.priceUsd
                    val splPriceText = formatTokenUnitPrice(
                        headline, fiatDisplay.currency, fiatDisplay.rate,
                    )
                    Text(
                        splPriceText,
                        style = heroFigureStyle(splPriceText),
                        // Wave35: hero figure explicit ink.
                        color = MaterialTheme.colorScheme.onSurface,
                        // Wave20: hero money figure uncapped.
                        maxLines = Int.MAX_VALUE,
                        modifier = Modifier.weight(1f).testTag("spl-market-price") // Wave40: price/pill align
                            .semantics {
                                contentDescription =
                                    com.bawa.wallet.ui.FiatMoney.spokenPrice(
                                        stats.priceUsd,
                                        fiatDisplay.currency,
                                        fiatDisplay.rate,
                                    )
                            },
                    )
                    // fixall Batch B BH-506: header % follows range.
                    val splRangeChange = com.bawa.wallet.market
                        .RangeStatsPolicy.rangeChangePct(
                            points, range, stats.changeH24,
                        )
                    (splRangeChange ?: stats.changeH24)?.let { change ->
                        ChangePill(change)
                        Spacer(Modifier.width(Spacing.xs))
                        Text(
                            com.bawa.wallet.market.RangeStatsPolicy
                                .rangeChangeLabel(
                                    range, splRangeChange != null,
                                ),
                            // Wave14: range label full ink.
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            // Wave40: range label disclosure uncapped.
                            maxLines = Int.MAX_VALUE,
                        )
                    }
                }
                liveStaleText(
                    ui?.statsAtMillis,
                    com.bawa.wallet.ui.SectionFreshness.Section.PRICE.thresholdMs,
                    lastAttemptFailed = ui?.statsOutcome ==
                        com.bawa.wallet.ui.StatsOutcome.FAILED,
                )?.let { stale ->
                    Text(
                        stale,
                        // Wave14: price freshness full ink.
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("spl-freshness-price-live"),
                    )
                }
                if (ui?.statsOutcome == com.bawa.wallet.ui.StatsOutcome.FAILED) {
                    Text(
                        stringResource(R.string.nonevm_update_failed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("spl-freshness-price"),
                    )
                }
            }
            // Mega token-chart: price skeleton, the EVM
            // page's loading anatomy (was "Loading price…"
            // text that changed height when the price landed).
            ui == null || ui.loading -> Box(
                modifier = Modifier.testTag("spl-market-loading"),
            ) { SkeletonHeroValue() }
            ui.statsOutcome == com.bawa.wallet.ui.StatsOutcome.NO_DATA ->
                HouseStateBlock(
                    compact = true,
                    heading = stringResource(R.string.nonevm_no_reliable_price),
                    modifier = Modifier.testTag("spl-price-no-data"),
                )
            else -> HouseStateBlock(
                compact = true,
                heading = stringResource(R.string.nonevm_price_didnt_load),
                actionLabel = stringResource(R.string.common_retry),
                actionTestTag = "spl-price-retry",
                onAction = { vm.loadSplMarket(mint, range, item.usdPrice) },
                modifier = Modifier.testTag("spl-price-error"),
            )
        }
        TokenChartAnatomy(
            ui = ui,
            fiatDisplay = fiatDisplay,
            tagPrefix = "spl-",
            onRange = { r -> vm.loadSplMarket(mint, r, item.usdPrice) },
            onRetry = { vm.loadSplMarket(mint, range, item.usdPrice) },
            emptyState = stats != null || ui?.chartFailed == true,
            onScrubPrice = { scrubPrice = it },
        )
    }
    // Mega token-chart: bonding-curve progress, the
    // pump.fun platform's own launch figure, read
    // on-chain. Graduated curves say so; absent = no row.
    pumpCurve?.let { curve ->
        HouseGroupCard {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Row(verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) androidx.compose.ui.Alignment.Top else androidx.compose.ui.Alignment.CenterVertically) {
                    // Wave40: bonding label/figure align first line.
                    Text(
                        stringResource(R.string.nonevm_bonding_curve),
                        style = MaterialTheme.typography.bodyLarge,
                        // Wave35: bonding label explicit ink.
                        color = MaterialTheme.colorScheme.onSurface,
                        // Wave40: bonding disclosure uncapped.
                        maxLines = Int.MAX_VALUE,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        if (curve.complete) {
                            stringResource(R.string.nonevm_bonding_complete)
                        } else {
                            com.bawa.wallet.market.PumpCurvePolicy
                                .progressPercent(curve).toString() + "%"
                        },
                        style = MaterialTheme.typography.bodyLarge.asFigures(),
                        // Wave35: bonding figure explicit ink.
                        color = MaterialTheme.colorScheme.onSurface,
                        // Wave40: bonding figure money uncapped.
                        maxLines = Int.MAX_VALUE,
                        modifier = Modifier.testTag("spl-bonding-progress"),
                    )
                }
                androidx.compose.material3.LinearProgressIndicator(
                    progress = {
                        if (curve.complete) 1f
                        else curve.progress.toFloat().coerceIn(0f, 1f)
                    },
                    modifier = Modifier.fillMaxWidth()
                        .testTag("spl-bonding-bar"),
                    // Wave35: bonding bar house colours +
                    // round cap (was bare library defaults;
                    // browser bar species wave28/33).
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme
                        .surfaceVariant,
                    strokeCap = androidx.compose.ui.graphics
                        .StrokeCap.Round,
                )
            }
        }
    }
    }
    if (part == TokenMarketPart.DETAILS) {
    // Batch 3 (audit B §3.2): the fetched PairStats finally
    // render — same Market block as EVM, pool chip Solana.
    if (stats != null) {
        TokenMarketSection(
            stats = stats,
            chainName = "Solana",
            fiatCurrency = fiatDisplay.currency,
            fxRate = fiatDisplay.rate,
            range = range,
            points = points,
            candles = ui?.candles ?: emptyList(),
            details = details,
            tagPrefix = "spl-",
        )
    }
    if (security != null) {
        TokenSecuritySection(
            security = security,
            sectionTag = "spl-security",
            supplyDecimals = security.supplyDecimals ?: item.decimals,
            supplySymbol = item.symbol,
            details = details,
        )
    } else if (details != null) {
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
            modifier = Modifier.testTag("spl-supply"),
        ) {
            HouseSectionLabel(stringResource(R.string.portfolio_supply_holders))
            HouseGroupCard {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                    TokenSupplyRows(
                        details = details, symbol = item.symbol,
                        tagPrefix = "spl-supply",
                    )
                }
            }
        }
    }
    TokenAboutSection(
        contractLabel = stringResource(R.string.portfolio_mint),
        contractAddress = mint,
        poolAddress = stats?.pairAddress,
        explorerUrl = "https://solscan.io/token/$mint",
        stats = stats,
        details = details,
        fiatCurrency = fiatDisplay.currency,
        fxRate = fiatDisplay.rate,
        onOpenUrl = { title, url -> browserPage = title to url },
        tagPrefix = "spl-",
    )
    }
    }
}

/**
 * Batch 1: the non-EVM native detail's market section —
 * unit price + 24h change from the row, live chart
 * (exchange venue failover, CoinGecko rescue) with range
 * pills, honest failed/no-data states with Retry. Loads
 * on entry and re-runs every LiveChartPolicy interval.
 */
@Suppress("LongMethod") // spec 23 Dec part split; one section, two render parts
@Composable
private fun NativeMarketSection(
    vm: WalletViewModel,
    item: WalletViewModel.NonEvmUi,
    fiatDisplay: com.bawa.wallet.ui.FiatDisplay,
    part: TokenMarketPart,
) {
    val market by vm.nativeMarket.collectAsState()
    val ui = market?.takeIf { it.assetKey == "native:${item.kind}" }
    val range = ui?.range ?: com.bawa.wallet.market.ChartRange.H24
    LaunchedEffect(item.kind) {
        if (part == TokenMarketPart.PRICE_CHART) vm.loadNativeMarket(item.kind, fallbackPrice = item.usdPrice)
    }
    val liveRange by androidx.compose.runtime.rememberUpdatedState(range)
    LaunchedEffect(item.kind) {
        while (true) {
            kotlinx.coroutines.delay(
                com.bawa.wallet.market.LiveChartPolicy.REFRESH_INTERVAL_MILLIS,
            )
            if (part == TokenMarketPart.PRICE_CHART) vm.loadNativeMarket(item.kind, liveRange, item.usdPrice)
        }
    }
    val points = ui?.points ?: emptyList()
    var scrubPrice by remember(item.kind, range) {
        mutableStateOf<java.math.BigDecimal?>(null)
    }
    // Batch 3: CoinGecko professional details.
    val detailsState by vm.tokenDetails.collectAsState()
    val details = detailsState
        ?.takeIf { it.assetKey == "native:${item.kind}" }?.details
    LaunchedEffect(item.kind) { if (part == TokenMarketPart.PRICE_CHART) vm.loadNativeTokenDetails(item.kind) }
    var browserPage by remember(item.kind) {
        mutableStateOf<Pair<String, String>?>(null)
    }
    if (part == TokenMarketPart.DETAILS) browserPage?.let { (title, url) ->
        InAppBrowserScreen(
            title = title, url = url, viewOnlyNote = null,
            onBack = { browserPage = null },
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
    if (part == TokenMarketPart.PRICE_CHART) {
    HouseGroupCard {
        if (item.usdPrice != null) {
            Row(verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) androidx.compose.ui.Alignment.Top else androidx.compose.ui.Alignment.CenterVertically) {
                val headline = com.bawa.wallet.ui.ScrubPricePolicy
                    .headlinePrice(scrubPrice, item.usdPrice)
                    ?: item.usdPrice
                val nativePriceText = formatTokenUnitPrice(
                    headline, fiatDisplay.currency, fiatDisplay.rate,
                )
                Text(
                    nativePriceText,
                    style = heroFigureStyle(nativePriceText),
                        // Wave35: hero figure explicit ink.
                        color = MaterialTheme.colorScheme.onSurface,
                    // Wave20: hero money figure uncapped.
                        maxLines = Int.MAX_VALUE,
                    modifier = Modifier.weight(1f).testTag("native-market-price"),
                )
                // fixall Batch B BH-506: header % follows range.
                val nativeRangeChange = com.bawa.wallet.market
                    .RangeStatsPolicy.rangeChangePct(
                        points, range, item.changeH24,
                    )
                (nativeRangeChange ?: item.changeH24)?.let { change ->
                    ChangePill(change)
                    Spacer(Modifier.width(Spacing.xs))
                    Text(
                        com.bawa.wallet.market.RangeStatsPolicy
                            .rangeChangeLabel(
                                range, nativeRangeChange != null,
                            ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        // Wave40: range label disclosure uncapped.
                        maxLines = Int.MAX_VALUE,
                    )
                }
            }
        }
        TokenChartAnatomy(
            ui = ui,
            fiatDisplay = fiatDisplay,
            tagPrefix = "native-",
            onRange = { r -> vm.loadNativeMarket(item.kind, r, item.usdPrice) },
            onRetry = { vm.loadNativeMarket(item.kind, range, item.usdPrice) },
            onScrubPrice = { scrubPrice = it },
        )
    }
    }
    if (part == TokenMarketPart.DETAILS) {
    // for non-EVM natives (CoinGecko, labelled by section).
    if (details != null && !details.isEmpty) {
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
            modifier = Modifier.testTag("native-market-details"),
        ) {
            HouseSectionLabel(stringResource(R.string.portfolio_market))
            HouseGroupCard {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                    details.marketCapUsd?.let {
                        HouseInfoRow(
                            stringResource(R.string.portfolio_market_cap),
                            formatUsdCompactSpec(
                                it, fiatDisplay.currency, fiatDisplay.rate,
                            ),
                        )
                    }
                    details.fdvUsd?.let {
                        HouseInfoRow(
                            stringResource(R.string.portfolio_fdv),
                            formatUsdCompactSpec(
                                it, fiatDisplay.currency, fiatDisplay.rate,
                            ),
                        )
                    }
                    TokenSupplyRows(
                        details = details, symbol = item.symbol,
                        tagPrefix = "native-supply",
                    )
                }
            }
        }
        TokenAboutSection(
            contractLabel = null,
            contractAddress = null,
            poolAddress = null,
            explorerUrl = null,
            stats = null,
            details = details,
            fiatCurrency = fiatDisplay.currency,
            fxRate = fiatDisplay.rate,
            onOpenUrl = { title, url -> browserPage = title to url },
            tagPrefix = "native-",
        )
    }
    }
    }
}

@Composable
internal fun QrMatrix(payload: String, symbol: String, chainKey: Long, contract: String?) {
    // MK-1: the styled QR, same as the EVM receive screen —
    // EC-H encode with the owl centre mark (StyledQrBitmap).
    // UI2-10 (DEEP-UI #7): drawn at 256 dp, the EVM card's
    // shipped size (G15) — the two receive families present
    // the QR at one weight; the 180 dp this Canvas matrix
    // used is retired. The renderer and payload are
    // untouched; only the drawn size changes.
    // VR-4: the renderer is now StyledQr v2 (rounded modules,
    // medallion, per-payload square fallback) — this call
    // site, the size and the payload are exactly as UI2-10
    // left them; the v2 treatment arrives through the shared
    // renderer, as the spec's one-frame-one-renderer rule
    // intends.
    val context = androidx.compose.ui.platform.LocalContext.current
    // Makeover V: centre = asset logo (bundled), not the owl.
    val mark = remember(symbol, chainKey, contract) {
        com.bawa.wallet.ui.QrCentreMarks.bitmap(
            context,
            com.bawa.wallet.ui.QrCentreMarks.resolve(symbol, chainKey, contract),
        )
    }
    var inspectOpen by remember { mutableStateOf(false) }
    // Makeover VI: qrcode-kotlin-built QR (HouseQr), same as EVM Receive.
    // Wave36: QR width-capped to its card (EVM
    // Receive parity); no ripple over QR modules.
    androidx.compose.foundation.layout.BoxWithConstraints {
        // BH-013: cap by height too — landscape must keep
        // address/copy in reach, not QR alone.
        val qrSize = minOf(
            SizeTokens.QrDisplay,
            maxWidth - Spacing.xl,
            (androidx.compose.ui.platform.LocalConfiguration.current
                .screenHeightDp * 0.42f).dp,
        )
    com.bawa.wallet.ui.HouseQr(
        payload = payload,
        mark = mark,
        contentDescription = stringResource(R.string.nonevm_receive_qr_cd),
        modifier = Modifier.size(qrSize)
            .clickable(
                interactionSource = null,
                indication = null,
                role = androidx.compose.ui.semantics.Role.Button,
                onClickLabel = stringResource(R.string.receive_enlarge_qr),
            ) { inspectOpen = true }
            .testTag("nonevm-qr"),
    )
    }
    if (inspectOpen) {
        com.bawa.wallet.ui.HouseSheet(onDismissRequest = { inspectOpen = false }) {
            Column(
                modifier = Modifier.fillMaxWidth().houseSheetPadding()
                    .testTag("nonevm-inspection-sheet"),
                horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
            ) {
                androidx.compose.material3.Surface(
                    shape = MaterialTheme.shapes.large,
                    color = com.bawa.wallet.ui.theme.OverlayColors.OnImage,
                    // Wave36: enlarged plate ink explicit.
                    contentColor = com.bawa.wallet.ui.theme.QrCardColors.Ink,
                ) {
                    // Wave36: enlarged QR width-capped —
                    // fixed 400dp overflowed a 320dp
                    // sheet (EVM Receive parity).
                    androidx.compose.foundation.layout.BoxWithConstraints {
                        val qrSize = minOf(
                            com.bawa.wallet.ui.ReceiveInspectionPolicy.enlargedDp(400).dp,
                            maxWidth - Spacing.xl,
                        )
                    com.bawa.wallet.ui.HouseQr(
                        payload = payload,
                        mark = mark,
                        contentDescription = stringResource(R.string.nonevm_enlarged_qr_cd),
                        modifier = Modifier.padding(Spacing.md).size(qrSize)
                            .testTag("nonevm-qr-enlarged"),
                    )
                    }
                }
                Spacer(Modifier.height(Spacing.md))
                HouseSecondaryButton(label = stringResource(R.string.nonevm_close), modifier = Modifier.fillMaxWidth(), onClick = { inspectOpen = false })
                Spacer(Modifier.height(Spacing.sm))
            }
        }
    }
}


/**
 * Spec 23 Dec smooth Send (image anatomy) for every
 * non-EVM form: centred "Send <SYM>", Address or Domain
 * Name outlined field (Search or Enter + Paste), Amount
 * outlined field (symbol + Max inside). Same species as
 * EVM Send; validation/gates/review untouched.
 */
@Composable
internal fun SendFormTitle(symbol: String) {
    Text(
        stringResource(R.string.send_title_symbol, symbol),
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
            .semantics { heading() },
    )
}

@Composable
internal fun SendRecipientField(
    value: String,
    onValueChange: (String) -> Unit,
    readOnly: Boolean,
    modifier: Modifier = Modifier,
) {
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        SendFieldLabel(stringResource(R.string.send_address_or_domain))
        HouseOutlinedField(
            value = value, onValueChange = onValueChange,
            placeholder = stringResource(R.string.send_search_or_enter),
            readOnly = readOnly,
            trailingIcon = if (readOnly) null else {
                {
                    HouseTextButton(
                        label = stringResource(R.string.send_paste),
                        testTag = "nonevm-paste",
                        onClick = {
                            com.bawa.wallet.ui.PastePolicy
                                .pastedRecipient(clipboard.getText()?.text)
                                ?.let(onValueChange)
                        },
                    )
                }
            },
            modifier = modifier.heightIn(min = SizeTokens.ButtonHeight),
        )
    }
}

@Composable
internal fun SendAmountField(
    value: String,
    onValueChange: (String) -> Unit,
    readOnly: Boolean,
    symbol: String,
    balanceText: String,
    description: String?,
    modifier: Modifier = Modifier,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        SendFieldLabel(stringResource(R.string.send_amount_label))
        HouseOutlinedField(
            value = value, onValueChange = onValueChange,
            placeholder = stringResource(R.string.send_amount_placeholder, symbol),
            readOnly = readOnly,
            description = description,
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        symbol,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!readOnly) {
                        HouseTextButton(
                            label = stringResource(R.string.send_max),
                            testTag = "nonevm-max",
                            onClick = { onValueChange(balanceText) },
                        )
                    }
                }
            },
            modifier = modifier.heightIn(min = SizeTokens.ButtonHeight),
        )
    }
}

/**
 * Makeover IV B5 (§24): the amount figure hero every
 * non-EVM send form mirrors — EVM Send grammar (figure
 * first, unit beside it) without a second input species.
 * Display only: the field below stays the one input, its
 * validation/gates untouched. Blank reads as a muted 0.
 */
@Composable
internal fun NonEvmAmountHero(amountText: String, symbol: String) {
    val shown = amountText.trim().ifBlank { "0" }
    // Wave19 capture: figure + long symbol squeezed
    // mid-figure/ellipsis at 320dp/font2.0 — stack
    // symbol under figure at large font/long symbol.
    val stacked = androidx.compose.ui.platform.LocalDensity
        .current.fontScale > 1.15f && symbol.length > 6
    if (stacked) {
        androidx.compose.foundation.layout.Column(
            modifier = Modifier.padding(vertical = Spacing.sm),
        ) {
            Text(
                shown,
                style = heroFigureStyle(shown),
                // Wave20: amount hero money uncapped.
                maxLines = Int.MAX_VALUE,
                color = if (amountText.isBlank()) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier.testTag("nonevm-amount-hero"),
            )
            HouseFittedToken(
                text = symbol,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        return
    }
    Row(
        verticalAlignment = androidx.compose.ui.Alignment.Bottom,
        modifier = Modifier.padding(vertical = Spacing.sm),
    ) {
        Text(
            shown,
            style = heroFigureStyle(shown),
            // Wave20: amount hero money uncapped.
            maxLines = Int.MAX_VALUE,
            color = if (amountText.isBlank()) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            // Wave19: figure takes the squeeze, symbol
            // identity fitted whole beside it (long
            // symbol + amount, 320dp/font2.0).
            modifier = Modifier.weight(1f, fill = false)
                .testTag("nonevm-amount-hero"),
        )
        Spacer(Modifier.width(Spacing.sm))
        HouseFittedToken(
            text = symbol,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

@Composable
private fun SolSendForm(
    vm: WalletViewModel,
    item: WalletViewModel.NonEvmUi,
    initialRecipient: String? = null,
    initialAmountText: String? = null,
    importedLocked: Boolean = false,
    onDone: () -> Unit,
) {
    // BH-004: draft restored from in-memory VM state
    // after a lock (keyed to this identity only).
    var to by remember {
        mutableStateOf(
            initialRecipient ?: vm.preservedNonEvmRecipientFor(item),
        )
    }
    var amount by remember {
        mutableStateOf(
            initialAmountText ?: vm.preservedNonEvmAmountFor(item),
        )
    }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    // ANATOMYFIX VH-211: SOL was the only send form with no
    // review gate — the first tap broadcast. Review now
    // snapshots recipient+lamports; any edit clears it, and
    // only the review's swipe/tap confirm reaches solSend.
    var review by remember { mutableStateOf<Pair<String, Long>?>(null) }
    // IMPORTEDB8 (R10): SNS names resolve EXPLICITLY, never at
    // send time — the review shows the resolved address, so the
    // user taps Resolve, sees the resolved address land in
    // the field with the name kept as a note, and only then
    // can send. A raw name never enables Send (it is shorter
    // than any address), and .sol answers with the pause.
    var resolvedNote by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    // G15 §6: imported fields stay locked until the import is
    // discarded wholesale ("Start manual send" clears both the
    // lock and the imported values). The amount is locked only
    // when the payload actually supplied one.
    var lockActive by remember { mutableStateOf(importedLocked) }
    // BH-004: keep the in-memory draft current so a lock
    // at any moment re-unlocks onto this same form with
    // recipient + amount intact. A locked scanned import
    // never writes (it is not the user's draft).
    LaunchedEffect(to, amount, lockActive) {
        if (!lockActive) vm.preserveNonEvmDraft(item, to, amount)
    }
    val recipientLocked = lockActive && initialRecipient != null
    val amountLocked = lockActive && initialAmountText != null
    val lamports = remember(amount) {
        com.bawa.wallet.ui.parseAmount(amount, 9)?.let { runCatching { com.bawa.wallet.chains.Hex.exactLong(it) }.getOrNull() }
    }
    // D3 (§24): CTA pinned (HouseFormScaffold).
    HouseFormScaffold(
        content = {
    SendFormTitle(item.symbol)
    if (lockActive && initialRecipient != null) {
        Text(
            stringResource(R.string.nonevm_scanned_locked),
            style = MaterialTheme.typography.bodyMedium,
            // Wave35: status line explicit ink.
            color = MaterialTheme.colorScheme.onSurface,
        )
        HouseTextButton(label = stringResource(R.string.nonevm_start_manual_send), testTag = "nonevm-start-manual", onClick = { lockActive = false; to = ""; amount = ""; review = null })
    }
    // DS-3 (X6): house chrome on both fields; the
    // fee/balance line becomes the amount field's
    // description slot (the COSS description's exact
    // job) instead of a free-floating line under it.
    // The readOnly lock presentation is untouched.
    SendRecipientField(
        value = to, onValueChange = { to = it; resolvedNote = null; review = null },
        readOnly = recipientLocked,
        modifier = Modifier.fillMaxWidth().testTag("nonevm-recipient"),
    )
    if (!recipientLocked &&
        (com.bawa.wallet.send.SnsResolver.isSnsName(to) ||
            com.bawa.wallet.send.SnsResolver.isSolName(to))
    ) {
        Spacer(Modifier.height(Spacing.sm))
        HouseSecondaryButton(label = stringResource(R.string.nonevm_resolve_name), enabled = !busy, modifier = Modifier.fillMaxWidth(), testTag = "nonevm-resolve-name", onClick = {
                val name = to.trim()
                busy = true
                message = null
                scope.launch {
                    try {
                        when (val outcome = com.bawa.wallet.send.SnsResolver
                            .resolve(name, vm.services().solService)) {
                            is com.bawa.wallet.send.SnsResolver.SnsOutcome.Resolved -> {
                                resolvedNote = "$name → ${outcome.address}"
                                to = outcome.address
                            }
                            com.bawa.wallet.send.SnsResolver.SnsOutcome.NotFound ->
                                message = context.getString(R.string.nonevm_no_such_sns)
                            is com.bawa.wallet.send.SnsResolver.SnsOutcome.Paused ->
                                message = context.getString(R.string.nonevm_sns_paused, name)
                            is com.bawa.wallet.send.SnsResolver.SnsOutcome.Unresolvable ->
                                message = outcome.reason
                        }
                    } finally {
                        busy = false
                    }
                }
            })
    }
    resolvedNote?.let {
        Spacer(Modifier.height(Spacing.sm))
        Text(
            it,
            style = MaterialTheme.typography.bodyMedium,
            // Wave35: status line explicit ink.
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag("nonevm-resolved-note"),
        )
    }
    Spacer(Modifier.height(Spacing.sm))
    SendAmountField(
        value = amount, onValueChange = { amount = it; review = null },
        readOnly = amountLocked, symbol = item.symbol,
        balanceText = java.math.BigDecimal(item.balanceRaw).movePointLeft(item.decimals).stripTrailingZeros().toPlainString(),
        description = stringResource(R.string.nonevm_sol_fee_balance, formatTokenAmount(item.balanceRaw, 9, "SOL")),
        modifier = Modifier.fillMaxWidth().testTag("nonevm-amount"),
    )
    message?.let {
        Spacer(Modifier.height(Spacing.sm))
        HouseBanner(text = it, tone = HouseBannerTone.CAUTION)
    }
    // QA-011: the form explains an over-balance amount in
    // place, in the swap form's words — the state the form
    // opens into at zero balance (QA-011's parity ask).
    if (lamports != null && lamports > 0 && lamports > item.balanceRaw.toLong()) {
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.nonevm_insufficient_balance, item.symbol),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("nonevm-over-balance"),
        )
    }
    review?.let { (reviewTo, reviewLamports) ->
        Spacer(Modifier.height(Spacing.md))
        HouseGroupCard {
            HouseInfoRow(
                stringResource(R.string.send_recipient),
                reviewTo, valueMono = true,
            )
            HouseInfoRow(
                stringResource(R.string.nonevm_amount),
                formatTokenAmount(
                    java.math.BigInteger.valueOf(reviewLamports), 9, "SOL",
                ),
                valueMono = true,
            )
            HouseInfoRow(
                stringResource(R.string.nonevm_network_fee),
                "≈ " + formatTokenAmount(
                    java.math.BigInteger.valueOf(5_000L), 9, "SOL",
                ),
                valueMono = true,
            )
            HouseInfoRow(
                stringResource(R.string.nonevm_you_send_total_at_most),
                formatTokenAmount(
                    java.math.BigInteger.valueOf(reviewLamports + 5_000L),
                    9, "SOL",
                ),
                valueMono = true,
            )
        }
    }
        },
        footer = {
    val confirmSend: () -> Unit = {
        val snapshot = review
        if (snapshot != null && !busy) {
            busy = true
            message = null
            vm.solSend(snapshot.first, snapshot.second) { result ->
                busy = false
                result.fold(
                    onSuccess = { sig ->
                        message = context.getString(
                            R.string.nonevm_confirmed_signature, sig.take(16),
                        )
                        to = ""
                        amount = ""
                        review = null
                    },
                    onFailure = {
                        message = com.bawa.wallet.send
                            .SendErrorPresentation
                            .broadcastLine(it.message, item.symbol)
                            .resolve(context)
                    },
                )
            }
        }
    }
    if (review == null) {
    Spacer(Modifier.height(Spacing.md))
    HousePrimaryButton(label = com.bawa.wallet.ui.MoneyScreensPolicy.sendFormCtaLabel(
                recipientBlank = to.isBlank(),
                amountValid = lamports != null,
                readyLabel = stringResource(R.string.send_next),
                recipientInvalid = com.bawa.wallet.ui.RecipientShapePolicy
                        .nonEvmClearlyInvalid(item.kind, to) ||
                        (to.isNotBlank() && lamports != null &&
                        !(to.trim().length >= 32)),
            ), enabled = !busy && to.trim().length >= 32 && lamports != null &&
            (lamports ?: 0L) > 0 && (lamports ?: Long.MAX_VALUE) <= item.balanceRaw.toLong(), working = busy, testTag = "nonevm-review", onClick = {
            val lam = lamports ?: return@HousePrimaryButton
            message = null
            review = to.trim() to lam
        })
    } else {
    Spacer(Modifier.height(Spacing.sm))
    SwipeToConfirm(
        label = stringResource(R.string.nonevm_confirm_broadcast),
        armed = !busy,
        onConfirm = confirmSend,
        testTagPrefix = "nonevm-sol-swipe",
    )
    Spacer(Modifier.height(Spacing.sm))
    HousePrimaryButton(
        label = stringResource(R.string.nonevm_confirm_broadcast),
        enabled = !busy, working = busy,
        testTag = "nonevm-send-confirm", onClick = confirmSend,
    )
    HouseTextButton(
        label = stringResource(R.string.nonevm_change_amount),
        onClick = { review = null },
    )
    }
    HouseTextButton(label = stringResource(R.string.nonevm_back), onClick = onDone)
        },
    )
}

@Composable
private fun UtxoSendForm(
    vm: WalletViewModel,
    item: WalletViewModel.NonEvmUi,
    initialRecipient: String? = null,
    initialAmountText: String? = null,
    importedLocked: Boolean = false,
    importedLabel: String? = null,
    importedMessage: String? = null,
    onDone: () -> Unit,
) {
    // R7: the generalised UTXO send form (BTC + BCH/LTC/DOGE/
    // DASH/ZEC). The BTC behaviour is byte-identical to the old
    // BtcSendForm — same tags, same copy with the symbol
    // substituted, same prepare → review → broadcast shape.
    // A chain with no verified broadcast endpoint (ZEC)
    // explains itself here instead of offering a confirm
    // button (QA-011 parity: the form opens, the reason is
    // inside it).
    val sendEnabled = when (item.kind) {
        "BTC" -> true
        else -> UtxoChains.byKind(item.kind)?.sendEnabled ?: false
    }
    if (!sendEnabled) {
        HouseSectionLabel(stringResource(R.string.nonevm_send_name, item.name))
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.nonevm_sending_unavailable, item.symbol),
            style = MaterialTheme.typography.bodyMedium,
            // Wave35: status line explicit ink.
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(Spacing.md))
        HouseTextButton(label = stringResource(R.string.nonevm_back), onClick = onDone)
        return
    }
    // BH-004: draft restored from in-memory VM state
    // after a lock (keyed to this identity only).
    var to by remember {
        mutableStateOf(
            initialRecipient ?: vm.preservedNonEvmRecipientFor(item),
        )
    }
    var amount by remember {
        mutableStateOf(
            initialAmountText ?: vm.preservedNonEvmAmountFor(item),
        )
    }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var prepared by remember { mutableStateOf<Triple<Long, String, String>?>(null) }
    // PR-6 (plan 4.9): the broadcast outcome's confirmations
    // line (see the effect below). Both clear whenever the
    // form's inputs change — the outcome belongs to the send
    // that produced it, not to the next draft.
    var broadcastTxid by remember { mutableStateOf<String?>(null) }
    var confirmationsLine by remember { mutableStateOf<String?>(null) }
    // DS-6: the same derived count the line words, kept beside
    // it for the bar form (BtcConfirmations.barFraction) — the
    // two clear together at every site the line clears.
    var broadcastConfirmations by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(broadcastTxid) {
        val txid = broadcastTxid ?: return@LaunchedEffect
        // A bounded poll while this form stands: blocks are
        // ~10 minutes apart, so the realistic catches are the
        // mempool state and, on a fast block, the first
        // confirmation. The line appears only when a read
        // derives a count (BtcConfirmations) — a failed read
        // leaves the previous line, or none.
        var polls = 0
        while (polls < 40) {
            val count = runCatching { vm.utxoConfirmations(item.kind, txid) }.getOrNull()
            if (count != null) broadcastConfirmations = count
            com.bawa.wallet.nonevm.BtcConfirmations.line(count)?.let {
                confirmationsLine = it
            }
            if (count != null && count >= 1L) break
            polls++
            kotlinx.coroutines.delay(15_000)
        }
    }
    // G15 §6: same locked-import discipline as the SOL form.
    var lockActive by remember { mutableStateOf(importedLocked) }
    // BH-004: keep the in-memory draft current so a lock
    // at any moment re-unlocks onto this same form with
    // recipient + amount intact. A locked scanned import
    // never writes (it is not the user's draft).
    LaunchedEffect(to, amount, lockActive) {
        if (!lockActive) vm.preserveNonEvmDraft(item, to, amount)
    }
    val recipientLocked = lockActive && initialRecipient != null
    val amountLocked = lockActive && initialAmountText != null
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val sats = remember(amount) {
        com.bawa.wallet.ui.parseAmount(amount, item.decimals)?.let { runCatching { com.bawa.wallet.chains.Hex.exactLong(it) }.getOrNull() }
    }
    val plan = prepared
    // D3 (§24): CTA pinned (HouseFormScaffold);
    // fields + review facts scroll, confirm/back pin.
    HouseFormScaffold(
        content = {
    SendFormTitle(item.symbol)
    if (lockActive && initialRecipient != null) {
        Text(
            stringResource(R.string.nonevm_scanned_locked),
            style = MaterialTheme.typography.bodyMedium,
            // Wave35: status line explicit ink.
            color = MaterialTheme.colorScheme.onSurface,
        )
        // RECHECK F3 (CORE-057/119): the BIP-21 label/message
        // the link carried — read-only context, labelled as
        // the sender's words, never as verified identity.
        if (importedLabel != null || importedMessage != null) {
            Text(
                listOfNotNull(
                    importedLabel?.let { stringResource(R.string.nonevm_imported_label, it) },
                    importedMessage?.let { stringResource(R.string.nonevm_imported_message, it) },
                ).joinToString("\n"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("nonevm-imported-label"),
            )
        }
        HouseTextButton(label = stringResource(R.string.nonevm_start_manual_send), testTag = "nonevm-start-manual", onClick = { lockActive = false; to = ""; amount = ""; prepared = null })
    }
    // DS-3 (X6): as the SOL form above — house chrome,
    // the balance line in the amount field's description
    // slot, the lock presentation untouched.
    SendRecipientField(
        value = to, onValueChange = { to = it; prepared = null; broadcastTxid = null; confirmationsLine = null; broadcastConfirmations = null },
        readOnly = recipientLocked,
        modifier = Modifier.fillMaxWidth().testTag("nonevm-recipient"),
    )
    Spacer(Modifier.height(Spacing.sm))
    SendAmountField(
        value = amount, onValueChange = { amount = it; prepared = null; broadcastTxid = null; confirmationsLine = null; broadcastConfirmations = null },
        readOnly = amountLocked, symbol = item.symbol,
        balanceText = java.math.BigDecimal(item.balanceRaw).movePointLeft(item.decimals).stripTrailingZeros().toPlainString(),
        description = stringResource(R.string.nonevm_balance_line, formatTokenAmount(item.balanceRaw, item.decimals, item.symbol)),
        modifier = Modifier.fillMaxWidth().testTag("nonevm-amount"),
    )
    message?.let {
        Spacer(Modifier.height(Spacing.sm))
        HouseBanner(text = it, tone = HouseBannerTone.CAUTION)
    }
    // QA-011: as the SOL form — an amount that meets or
    // exceeds the balance (the fee needs headroom, so the
    // prepare gate is strict) explains itself in place.
    if (sats != null && sats > 0 && sats >= item.balanceRaw.toLong()) {
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.nonevm_insufficient_balance, item.symbol),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("nonevm-over-balance"),
        )
    }
    if (broadcastTxid != null) {
        confirmationsLine?.let { line ->
            Spacer(Modifier.height(Spacing.sm))
            Text(
                line,
                style = MaterialTheme.typography.bodyMedium,
                // Wave35: status line explicit ink.
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("nonevm-btc-confirmations"),
            )
            // DS-6 (mapping S26): the line's bar form — COSS's
            // Progress under the worded count, filled to the
            // same count against the same ≈6 rule
            // (BtcConfirmations.barFraction). The words stay
            // primary; an unknown count renders no bar.
            com.bawa.wallet.nonevm.BtcConfirmations
                .barFraction(broadcastConfirmations)?.let { fraction ->
                    Spacer(Modifier.height(Spacing.sm))
                    com.bawa.wallet.ui.MeterBar(
                        fraction = fraction,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("nonevm-btc-confirmations-bar"),
                    )
                }
        }
    }
    if (plan != null) {
        Spacer(Modifier.height(Spacing.md))
        // MK-4: review figures take the mono role, like the
        // EVM send review's InfoRows (MK-1).
        // B5: review facts grouped in one card, one grammar
        // for every chain family; figures verbatim.
        HouseGroupCard {
        HouseInfoRow(stringResource(R.string.send_recipient), to.trim(), valueMono = true)
        HouseInfoRow(stringResource(R.string.nonevm_amount), "${formatTokenAmount(java.math.BigInteger.valueOf(sats ?: 0L), item.decimals, item.symbol)}", valueMono = true)
        HouseInfoRow(stringResource(R.string.nonevm_network_fee), stringResource(R.string.nonevm_sats_amount, plan.first), valueMono = true)
        HouseInfoRow(stringResource(R.string.nonevm_you_send_total), stringResource(R.string.nonevm_sats_amount, (sats ?: 0L) + plan.first), valueMono = true)
        }
    }
        },
        footer = {
    if (plan == null) {
        Spacer(Modifier.height(Spacing.md))
        HousePrimaryButton(label = com.bawa.wallet.ui.MoneyScreensPolicy.sendFormCtaLabel(
                    recipientBlank = to.isBlank(),
                    amountValid = sats != null,
                    readyLabel = stringResource(R.string.send_next),
                    recipientInvalid = com.bawa.wallet.ui.RecipientShapePolicy
                            .nonEvmClearlyInvalid(item.kind, to) ||
                            (to.isNotBlank() && sats != null &&
                            !(com.bawa.wallet.nonevm.UtxoAddress.isValid(item.kind, to.trim()))),
                ), enabled = !busy && com.bawa.wallet.nonevm.UtxoAddress.isValid(item.kind, to.trim()) && sats != null &&
                (sats ?: 0L) > 0 && (sats ?: Long.MAX_VALUE) < item.balanceRaw.toLong(), working = busy, onClick = {
                val s = sats ?: return@HousePrimaryButton
                busy = true
                message = null
                scope.launch {
                    runCatching { vm.utxoPrepare(item.kind, item.address, to.trim(), s) }.fold(
                        onSuccess = { prepared = it },
                        // QA-002 family (recorded extension):
                        // the prepare failure speaks through
                        // SendErrorPolicy, never raw error text.
                        onFailure = {
                            message = com.bawa.wallet.send.SendErrorPresentation
                                .prepareLine(it.message, item.symbol).resolve(context)
                        },
                    )
                    busy = false
                }
            })
    } else {        Spacer(Modifier.height(Spacing.sm))
        HousePrimaryButton(label = stringResource(R.string.nonevm_confirm_broadcast), enabled = !busy, working = busy, testTag = "nonevm-send-confirm", onClick = {
                busy = true
                vm.utxoBroadcast(item.kind, plan.second, plan.third) { result ->
                    busy = false
                    result.fold(
                        onSuccess = { txid ->
                            message = context.getString(R.string.nonevm_broadcast_transaction, txid)
                            prepared = null
                            // PR-6: the confirmations poll
                            // (above) starts from this outcome.
                            confirmationsLine = null
                            broadcastConfirmations = null
                            broadcastTxid = txid
                        },
                        // QA-002 family (recorded extension).
                        onFailure = {
                            message = com.bawa.wallet.send.SendErrorPresentation
                                .broadcastLine(it.message, item.symbol).resolve(context)
                        },
                    )
                }
            })
        HouseTextButton(label = stringResource(R.string.nonevm_change_amount), onClick = { prepared = null; broadcastTxid = null; confirmationsLine = null; broadcastConfirmations = null })
        }

    HouseTextButton(label = stringResource(R.string.nonevm_back), onClick = onDone)
        },
    )
}

/** The recipient-field hint per UTXO chain (the address prefix the user should see). */
private fun utxoRecipientHint(kind: String): String = when (kind) {
    "BTC" -> "bc1…"
    "LTC" -> "ltc1…"
    "BCH" -> "bitcoincash:…"
    "DOGE" -> "D…"
    "DASH" -> "X…"
    "ZEC" -> "t1…"
    else -> "…"
}

/**
 * R1: the Cosmos send form (the eight Cosmos chains). The
 * UtxoSendForm's shape — prepare → review → broadcast with
 * the PR-6 confirmations poll — with the Cosmos
 * differences, all explicit:
 * - amounts are BigInteger-scale (INJ has 18 decimals: any
 *   amount above ~9 INJ overflows a Long, so the form, the
 *   prepare and the signer all carry BigInteger);
 * - the recipient validates against the chain's own bech32
 *   hrp (CosmosAddress), never another chain's;
 * - the fee is the chain's fixed pin, shown in the amount
 *   field's description BEFORE prepare (it is known
 *   up-front, unlike a UTXO fee-rate estimate) and again
 *   at review in native units;
 * - a chain with no verified broadcast endpoint explains
 *   itself here instead of offering a confirm button
 *   (QA-011 parity: the form opens, the reason is inside
 *   it).
 */
@Composable
private fun CosmosSendForm(
    vm: WalletViewModel,
    item: WalletViewModel.NonEvmUi,
    initialRecipient: String? = null,
    initialAmountText: String? = null,
    importedLocked: Boolean = false,
    onDone: () -> Unit,
) {
    val chain = com.bawa.wallet.nonevm.CosmosChains.byKind(item.kind)
    if (chain == null || !chain.sendEnabled) {
        HouseSectionLabel(stringResource(R.string.nonevm_send_name, item.name))
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.nonevm_sending_unavailable, item.symbol),
            style = MaterialTheme.typography.bodyMedium,
            // Wave35: status line explicit ink.
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(Spacing.md))
        HouseTextButton(label = stringResource(R.string.nonevm_back), onClick = onDone)
        return
    }
    // BH-004: draft restored from in-memory VM state
    // after a lock (keyed to this identity only).
    var to by remember {
        mutableStateOf(
            initialRecipient ?: vm.preservedNonEvmRecipientFor(item),
        )
    }
    var amount by remember {
        mutableStateOf(
            initialAmountText ?: vm.preservedNonEvmAmountFor(item),
        )
    }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var prepared by remember { mutableStateOf<Triple<Long, String, String>?>(null) }
    // PR-6 (plan 4.9): the broadcast outcome's confirmations
    // line (see the effect below). Both clear whenever the
    // form's inputs change — the outcome belongs to the send
    // that produced it, not to the next draft.
    var broadcastTxid by remember { mutableStateOf<String?>(null) }
    var confirmationsLine by remember { mutableStateOf<String?>(null) }
    var broadcastConfirmations by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(broadcastTxid) {
        val txid = broadcastTxid ?: return@LaunchedEffect
        // A bounded poll while this form stands: Cosmos
        // blocks are seconds apart, so the first confirmation
        // is the realistic catch. The line appears only when
        // a read derives a count (CosmosService) — a failed
        // read leaves the previous line, or none.
        var polls = 0
        while (polls < 40) {
            val count = runCatching { vm.cosmosConfirmations(item.kind, txid) }.getOrNull()
            if (count != null) broadcastConfirmations = count
            com.bawa.wallet.nonevm.BtcConfirmations.line(count)?.let {
                confirmationsLine = it
            }
            if (count != null && count >= 1L) break
            polls++
            kotlinx.coroutines.delay(5_000)
        }
    }
    // G15 §6: same locked-import discipline as the SOL form.
    var lockActive by remember { mutableStateOf(importedLocked) }
    // BH-004: keep the in-memory draft current so a lock
    // at any moment re-unlocks onto this same form with
    // recipient + amount intact. A locked scanned import
    // never writes (it is not the user's draft).
    LaunchedEffect(to, amount, lockActive) {
        if (!lockActive) vm.preserveNonEvmDraft(item, to, amount)
    }
    val recipientLocked = lockActive && initialRecipient != null
    val amountLocked = lockActive && initialAmountText != null
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val amountBase = remember(amount) {
        runCatching {
            com.bawa.wallet.ui.parseAmount(amount, item.decimals)
        }.getOrNull()
    }
    val plan = prepared
    // D3 (§24): CTA pinned (HouseFormScaffold);
    // fields + review facts scroll, confirm/back pin.
    HouseFormScaffold(
        content = {
    SendFormTitle(item.symbol)
    if (lockActive && initialRecipient != null) {
        Text(
            stringResource(R.string.nonevm_scanned_locked),
            style = MaterialTheme.typography.bodyMedium,
            // Wave35: status line explicit ink.
            color = MaterialTheme.colorScheme.onSurface,
        )
        HouseTextButton(label = stringResource(R.string.nonevm_start_manual_send), testTag = "nonevm-start-manual", onClick = { lockActive = false; to = ""; amount = ""; prepared = null })
    }
    SendRecipientField(
        value = to, onValueChange = { to = it; prepared = null; broadcastTxid = null; confirmationsLine = null; broadcastConfirmations = null },
        readOnly = recipientLocked,
        modifier = Modifier.fillMaxWidth().testTag("nonevm-recipient"),
    )
    Spacer(Modifier.height(Spacing.sm))
    SendAmountField(
        value = amount, onValueChange = { amount = it; prepared = null; broadcastTxid = null; confirmationsLine = null; broadcastConfirmations = null },
        readOnly = amountLocked, symbol = item.symbol,
        balanceText = java.math.BigDecimal(item.balanceRaw).movePointLeft(item.decimals).stripTrailingZeros().toPlainString(),
        description = stringResource(R.string.nonevm_cosmos_fee_balance, formatTokenAmount(java.math.BigInteger.valueOf(chain.feeBaseUnits), item.decimals, item.symbol), formatTokenAmount(item.balanceRaw, item.decimals, item.symbol)),
        modifier = Modifier.fillMaxWidth().testTag("nonevm-amount"),
    )
    message?.let {
        Spacer(Modifier.height(Spacing.sm))
        HouseBanner(text = it, tone = HouseBannerTone.CAUTION)
    }
    // QA-011: as the SOL form — an amount that meets or
    // exceeds the balance (the fee needs headroom, so the
    // prepare gate is strict) explains itself in place.
    if (amountBase != null && amountBase.signum() > 0 && amountBase >= item.balanceRaw) {
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.nonevm_insufficient_balance, item.symbol),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("nonevm-over-balance"),
        )
    }
    if (broadcastTxid != null) {
        confirmationsLine?.let { line ->
            Spacer(Modifier.height(Spacing.sm))
            Text(
                line,
                style = MaterialTheme.typography.bodyMedium,
                // Wave35: status line explicit ink.
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("nonevm-cosmos-confirmations"),
            )
            com.bawa.wallet.nonevm.BtcConfirmations
                .barFraction(broadcastConfirmations)?.let { fraction ->
                    Spacer(Modifier.height(Spacing.sm))
                    com.bawa.wallet.ui.MeterBar(
                        fraction = fraction,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("nonevm-cosmos-confirmations-bar"),
                    )
                }
        }
    }
    if (plan != null) {
        Spacer(Modifier.height(Spacing.md))
        // B5: review facts grouped in one card, one grammar
        // for every chain family; figures verbatim.
        HouseGroupCard {
        HouseInfoRow(stringResource(R.string.send_recipient), to.trim(), valueMono = true)
        HouseInfoRow(stringResource(R.string.nonevm_amount), "${formatTokenAmount(amountBase ?: java.math.BigInteger.ZERO, item.decimals, item.symbol)}", valueMono = true)
        HouseInfoRow(stringResource(R.string.nonevm_network_fee), "${formatTokenAmount(java.math.BigInteger.valueOf(plan.first), item.decimals, item.symbol)}", valueMono = true)
        HouseInfoRow(
            stringResource(R.string.nonevm_you_send_total),
            "${formatTokenAmount((amountBase ?: java.math.BigInteger.ZERO) + java.math.BigInteger.valueOf(plan.first), item.decimals, item.symbol)}",
            valueMono = true,
        )
        }
    }
        },
        footer = {
    if (plan == null) {
        Spacer(Modifier.height(Spacing.md))
        HousePrimaryButton(label = com.bawa.wallet.ui.MoneyScreensPolicy.sendFormCtaLabel(
                    recipientBlank = to.isBlank(),
                    amountValid = amountBase != null,
                    readyLabel = stringResource(R.string.send_next),
                    recipientInvalid = com.bawa.wallet.ui.RecipientShapePolicy
                            .nonEvmClearlyInvalid(item.kind, to) ||
                            (to.isNotBlank() && amountBase != null &&
                            !(com.bawa.wallet.nonevm.CosmosAddress.isValid(item.kind, to.trim()))),
                ), enabled = !busy && com.bawa.wallet.nonevm.CosmosAddress.isValid(item.kind, to.trim()) && amountBase != null &&
                (amountBase ?: java.math.BigInteger.ZERO).signum() > 0 &&
                (amountBase ?: item.balanceRaw) < item.balanceRaw, working = busy, onClick = {
                val amt = amountBase ?: return@HousePrimaryButton
                busy = true
                message = null
                scope.launch {
                    runCatching { vm.cosmosPrepare(item.kind, item.address, to.trim(), amt) }.fold(
                        onSuccess = { prepared = it },
                        // QA-002 family (recorded extension):
                        // the prepare failure speaks through
                        // SendErrorPolicy, never raw error text.
                        onFailure = {
                            message = com.bawa.wallet.send.SendErrorPresentation
                                .prepareLine(it.message, item.symbol).resolve(context)
                        },
                    )
                    busy = false
                }
            })
    } else {        Spacer(Modifier.height(Spacing.sm))
        HousePrimaryButton(label = stringResource(R.string.nonevm_confirm_broadcast), enabled = !busy, working = busy, testTag = "nonevm-send-confirm", onClick = {
                busy = true
                vm.cosmosBroadcast(item.kind, plan.second, plan.third) { result ->
                    busy = false
                    result.fold(
                        onSuccess = { txid ->
                            message = context.getString(R.string.nonevm_broadcast_transaction, txid)
                            prepared = null
                            // PR-6: the confirmations poll
                            // (above) starts from this outcome.
                            confirmationsLine = null
                            broadcastConfirmations = null
                            broadcastTxid = txid
                        },
                        // QA-002 family (recorded extension).
                        onFailure = {
                            message = com.bawa.wallet.send.SendErrorPresentation
                                .broadcastLine(it.message, item.symbol).resolve(context)
                        },
                    )
                }
            })
        HouseTextButton(label = stringResource(R.string.nonevm_change_amount), onClick = { prepared = null; broadcastTxid = null; confirmationsLine = null; broadcastConfirmations = null })
        }

    HouseTextButton(label = stringResource(R.string.nonevm_back), onClick = onDone)
        },
    )
}

/** The recipient-field hint per Cosmos chain (the address prefix the user should see). */
private fun cosmosRecipientHint(kind: String): String = when (kind) {
    "ATOM" -> "cosmos1…"
    "OSMO" -> "osmo1…"
    "TIA" -> "celestia1…"
    "INJ" -> "inj1…"
    "SEI" -> "sei1…"
    "RUNE" -> "thor1…"
    "CACAO" -> "maya1…"
    "NOBLE" -> "noble1…"
    else -> "…"
}

/**
 * R2: the TON send form. The CosmosSendForm's shape —
 * prepare → review → broadcast — with the TON
 * differences, all explicit:
 * - the fee is NOT known before prepare: it is the
 *   toncenter estimateFee simulation of the exact signed
 *   message (the amount field says so, and the review
 *   shows the figure the prepare read);
 * - the recipient validates as a UQ…/EQ… user-friendly
 *   address or a raw "0:hex" address (TonAddress), never
 *   another chain's form;
 * - confirmations poll vm.tonConfirmations (inclusion
 *   proof, OP-TON-CONF) after broadcast — the line
 *   appears only when a read derives a count (the PR-6
 *   rule: no line, never a guessed figure).
 */
@Composable
private fun TonSendForm(
    vm: WalletViewModel,
    item: WalletViewModel.NonEvmUi,
    initialRecipient: String? = null,
    initialAmountText: String? = null,
    importedLocked: Boolean = false,
    onDone: () -> Unit,
) {
    // BH-004: draft restored from in-memory VM state
    // after a lock (keyed to this identity only).
    var to by remember {
        mutableStateOf(
            initialRecipient ?: vm.preservedNonEvmRecipientFor(item),
        )
    }
    var amount by remember {
        mutableStateOf(
            initialAmountText ?: vm.preservedNonEvmAmountFor(item),
        )
    }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var prepared by remember { mutableStateOf<Triple<Long, String, String>?>(null) }
    // The broadcast outcome's confirmation state (see the
    // effect below). It clears whenever the
    // form's inputs change — the outcome belongs to the
    // send that produced it, not to the next draft.
    var broadcastTxid by remember { mutableStateOf<String?>(null) }
    var broadcastConfirmations by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(broadcastTxid) {
        val txid = broadcastTxid ?: return@LaunchedEffect
        // A bounded poll while this form stands. The line
        // appears only when a read derives a count
        // (vm.tonConfirmations) — a failed read leaves the
        // previous line, or none.
        var polls = 0
        while (polls < 40) {
            val count = runCatching { vm.tonConfirmations(item.kind, txid) }.getOrNull()
            if (count != null) broadcastConfirmations = count
            if (count != null && count >= 1L) break
            polls++
            kotlinx.coroutines.delay(5_000)
        }
    }
    // G15 §6: same locked-import discipline as the SOL form.
    var lockActive by remember { mutableStateOf(importedLocked) }
    // BH-004: keep the in-memory draft current so a lock
    // at any moment re-unlocks onto this same form with
    // recipient + amount intact. A locked scanned import
    // never writes (it is not the user's draft).
    LaunchedEffect(to, amount, lockActive) {
        if (!lockActive) vm.preserveNonEvmDraft(item, to, amount)
    }
    val recipientLocked = lockActive && initialRecipient != null
    val amountLocked = lockActive && initialAmountText != null
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val amountBase = remember(amount) {
        runCatching {
            com.bawa.wallet.ui.parseAmount(amount, item.decimals)
        }.getOrNull()
    }
    val plan = prepared
    // D3 (§24): CTA pinned (HouseFormScaffold);
    // fields + review facts scroll, confirm/back pin.
    HouseFormScaffold(
        content = {
    SendFormTitle(item.symbol)
    if (lockActive && initialRecipient != null) {
        Text(
            stringResource(R.string.nonevm_scanned_locked),
            style = MaterialTheme.typography.bodyMedium,
            // Wave35: status line explicit ink.
            color = MaterialTheme.colorScheme.onSurface,
        )
        HouseTextButton(label = stringResource(R.string.nonevm_start_manual_send), testTag = "nonevm-start-manual", onClick = { lockActive = false; to = ""; amount = ""; prepared = null })
    }
    SendRecipientField(
        value = to, onValueChange = { to = it; prepared = null; broadcastTxid = null; broadcastConfirmations = null },
        readOnly = recipientLocked,
        modifier = Modifier.fillMaxWidth().testTag("nonevm-recipient"),
    )
    Spacer(Modifier.height(Spacing.sm))
    SendAmountField(
        value = amount, onValueChange = { amount = it; prepared = null; broadcastTxid = null; broadcastConfirmations = null },
        readOnly = amountLocked, symbol = item.symbol,
        balanceText = java.math.BigDecimal(item.balanceRaw).movePointLeft(item.decimals).stripTrailingZeros().toPlainString(),
        description = stringResource(R.string.nonevm_ton_fee_balance, formatTokenAmount(item.balanceRaw, item.decimals, item.symbol)),
        modifier = Modifier.fillMaxWidth().testTag("nonevm-amount"),
    )
    message?.let {
        Spacer(Modifier.height(Spacing.sm))
        HouseBanner(text = it, tone = HouseBannerTone.CAUTION)
    }
    // QA-011: as the SOL form — an amount that meets or
    // exceeds the balance (the fee needs headroom, so the
    // prepare gate is strict) explains itself in place.
    if (amountBase != null && amountBase.signum() > 0 && amountBase >= item.balanceRaw) {
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.nonevm_insufficient_balance, item.symbol),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("nonevm-over-balance"),
        )
    }
    broadcastTxid?.let { txid ->
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.nonevm_broadcast_transaction, txid),
            style = MaterialTheme.typography.bodyMedium,
            // Wave35: status line explicit ink.
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag("nonevm-ton-broadcast"),
        )
        // TON inclusion is final at 1 (no height count) —
        // the Jetton sheet's wording, not the ≈6 line.
        broadcastConfirmations?.let { count ->
            Spacer(Modifier.height(Spacing.sm))
            Text(
                if (count >= 1L) stringResource(R.string.nonevm_confirmed) else stringResource(R.string.nonevm_confirming),
                style = MaterialTheme.typography.bodyMedium,
                // Wave35: status line explicit ink.
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("nonevm-ton-confirmations"),
            )
        }
    }
    if (plan != null) {
        Spacer(Modifier.height(Spacing.md))
        // B5: review facts grouped in one card, one grammar
        // for every chain family; figures verbatim.
        HouseGroupCard {
        HouseInfoRow(stringResource(R.string.send_recipient), to.trim(), valueMono = true)
        HouseInfoRow(stringResource(R.string.nonevm_amount), "${formatTokenAmount(amountBase ?: java.math.BigInteger.ZERO, item.decimals, item.symbol)}", valueMono = true)
        HouseInfoRow(stringResource(R.string.nonevm_network_fee), "${formatTokenAmount(java.math.BigInteger.valueOf(plan.first), item.decimals, item.symbol)}", valueMono = true)
        HouseInfoRow(
            stringResource(R.string.nonevm_you_send_total),
            "${formatTokenAmount((amountBase ?: java.math.BigInteger.ZERO) + java.math.BigInteger.valueOf(plan.first), item.decimals, item.symbol)}",
            valueMono = true,
        )
        }
    }
        },
        footer = {
    if (plan == null) {
        Spacer(Modifier.height(Spacing.md))
        HousePrimaryButton(label = com.bawa.wallet.ui.MoneyScreensPolicy.sendFormCtaLabel(
                    recipientBlank = to.isBlank(),
                    amountValid = amountBase != null,
                    readyLabel = stringResource(R.string.send_next),
                    recipientInvalid = com.bawa.wallet.ui.RecipientShapePolicy
                            .nonEvmClearlyInvalid(item.kind, to) ||
                            (to.isNotBlank() && amountBase != null &&
                            !(com.bawa.wallet.nonevm.TonAddress.isValid(to.trim()))),
                ), enabled = !busy && com.bawa.wallet.nonevm.TonAddress.isValid(to.trim()) && amountBase != null &&
                (amountBase ?: java.math.BigInteger.ZERO).signum() > 0 &&
                (amountBase ?: item.balanceRaw) < item.balanceRaw, working = busy, onClick = {
                val amt = amountBase ?: return@HousePrimaryButton
                busy = true
                message = null
                scope.launch {
                    runCatching { vm.tonPrepare(item.kind, item.address, to.trim(), amt) }.fold(
                        onSuccess = { prepared = it },
                        // QA-002 family (recorded extension):
                        // the prepare failure speaks through
                        // SendErrorPolicy, never raw error text.
                        onFailure = {
                            message = com.bawa.wallet.send.SendErrorPresentation
                                .prepareLine(it.message, item.symbol).resolve(context)
                        },
                    )
                    busy = false
                }
            })
    } else {        Spacer(Modifier.height(Spacing.sm))
        HousePrimaryButton(label = stringResource(R.string.nonevm_confirm_broadcast), enabled = !busy, working = busy, testTag = "nonevm-send-confirm", onClick = {
                busy = true
                vm.tonBroadcast(item.kind, plan.second, plan.third) { result ->
                    busy = false
                    result.fold(
                        onSuccess = { txid ->
                            message = context.getString(R.string.nonevm_broadcast_transaction, txid)
                            prepared = null
                            // The confirmations poll
                            // (above) starts from this outcome.
                            broadcastConfirmations = null
                            broadcastTxid = txid
                        },
                        // QA-002 family (recorded extension).
                        onFailure = {
                            message = com.bawa.wallet.send.SendErrorPresentation
                                .broadcastLine(it.message, item.symbol).resolve(context)
                        },
                    )
                }
            })
        HouseTextButton(label = stringResource(R.string.nonevm_change_amount), onClick = { prepared = null; broadcastTxid = null; broadcastConfirmations = null })
        }

    HouseTextButton(label = stringResource(R.string.nonevm_back), onClick = onDone)
        },
    )
}

/**
 * R3: the Tron send form. The CosmosSendForm's shape —
 * prepare → review → broadcast with the PR-6
 * confirmations poll — with the Tron differences, all
 * explicit:
 * - the fee is NOT known before prepare: it is computed
 *   from the actual signed transaction's bandwidth, the
 *   sender's live resources and the live chain parameters
 *   (the amount field says so, and the review shows the
 *   figure the prepare computed);
 * - a first transfer to a never-used address costs 1 TRX
 *   extra to create the account (the amount field says
 *   so; the prepare's fee includes it);
 * - the recipient validates as a "T…" Base58Check address
 *   (TronAddress), never another chain's form;
 * - confirmations come from gettransactioninfobyid + the
 *   tip block (TronService), polled the same way.
 */
@Composable
private fun TronSendForm(
    vm: WalletViewModel,
    item: WalletViewModel.NonEvmUi,
    initialRecipient: String? = null,
    initialAmountText: String? = null,
    importedLocked: Boolean = false,
    onDone: () -> Unit,
) {
    // BH-004: draft restored from in-memory VM state
    // after a lock (keyed to this identity only).
    var to by remember {
        mutableStateOf(
            initialRecipient ?: vm.preservedNonEvmRecipientFor(item),
        )
    }
    var amount by remember {
        mutableStateOf(
            initialAmountText ?: vm.preservedNonEvmAmountFor(item),
        )
    }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var prepared by remember { mutableStateOf<Triple<Long, String, String>?>(null) }
    // PR-6 (plan 4.9): the broadcast outcome's confirmations
    // line (see the effect below). Both clear whenever the
    // form's inputs change — the outcome belongs to the send
    // that produced it, not to the next draft.
    var broadcastTxid by remember { mutableStateOf<String?>(null) }
    var confirmationsLine by remember { mutableStateOf<String?>(null) }
    var broadcastConfirmations by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(broadcastTxid) {
        val txid = broadcastTxid ?: return@LaunchedEffect
        // A bounded poll while this form stands: Tron blocks
        // are 3 s apart, so the first confirmation is the
        // realistic catch. The line appears only when a read
        // derives a count (TronService) — a failed read
        // leaves the previous line, or none.
        var polls = 0
        while (polls < 40) {
            val count = runCatching { vm.tronConfirmations(item.kind, txid) }.getOrNull()
            if (count != null) broadcastConfirmations = count
            com.bawa.wallet.nonevm.BtcConfirmations.line(count)?.let {
                confirmationsLine = it
            }
            if (count != null && count >= 1L) break
            polls++
            kotlinx.coroutines.delay(5_000)
        }
    }
    // G15 §6: same locked-import discipline as the SOL form.
    var lockActive by remember { mutableStateOf(importedLocked) }
    // BH-004: keep the in-memory draft current so a lock
    // at any moment re-unlocks onto this same form with
    // recipient + amount intact. A locked scanned import
    // never writes (it is not the user's draft).
    LaunchedEffect(to, amount, lockActive) {
        if (!lockActive) vm.preserveNonEvmDraft(item, to, amount)
    }
    val recipientLocked = lockActive && initialRecipient != null
    val amountLocked = lockActive && initialAmountText != null
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val amountBase = remember(amount) {
        runCatching {
            com.bawa.wallet.ui.parseAmount(amount, item.decimals)
        }.getOrNull()
    }
    val plan = prepared
    // D3 (§24): CTA pinned (HouseFormScaffold);
    // fields + review facts scroll, confirm/back pin.
    HouseFormScaffold(
        content = {
    SendFormTitle(item.symbol)
    if (lockActive && initialRecipient != null) {
        Text(
            stringResource(R.string.nonevm_scanned_locked),
            style = MaterialTheme.typography.bodyMedium,
            // Wave35: status line explicit ink.
            color = MaterialTheme.colorScheme.onSurface,
        )
        HouseTextButton(label = stringResource(R.string.nonevm_start_manual_send), testTag = "nonevm-start-manual", onClick = { lockActive = false; to = ""; amount = ""; prepared = null })
    }
    SendRecipientField(
        value = to, onValueChange = { to = it; prepared = null; broadcastTxid = null; confirmationsLine = null; broadcastConfirmations = null },
        readOnly = recipientLocked,
        modifier = Modifier.fillMaxWidth().testTag("nonevm-recipient"),
    )
    Spacer(Modifier.height(Spacing.sm))
    SendAmountField(
        value = amount, onValueChange = { amount = it; prepared = null; broadcastTxid = null; confirmationsLine = null; broadcastConfirmations = null },
        readOnly = amountLocked, symbol = item.symbol,
        balanceText = java.math.BigDecimal(item.balanceRaw).movePointLeft(item.decimals).stripTrailingZeros().toPlainString(),
        description = stringResource(R.string.nonevm_tron_fee_balance, formatTokenAmount(item.balanceRaw, item.decimals, item.symbol)),
        modifier = Modifier.fillMaxWidth().testTag("nonevm-amount"),
    )
    message?.let {
        Spacer(Modifier.height(Spacing.sm))
        HouseBanner(text = it, tone = HouseBannerTone.CAUTION)
    }
    // QA-011: as the SOL form — an amount that meets or
    // exceeds the balance (the fee needs headroom, so the
    // prepare gate is strict) explains itself in place.
    if (amountBase != null && amountBase.signum() > 0 && amountBase >= item.balanceRaw) {
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.nonevm_insufficient_balance, item.symbol),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("nonevm-over-balance"),
        )
    }
    if (broadcastTxid != null) {
        confirmationsLine?.let { line ->
            Spacer(Modifier.height(Spacing.sm))
            Text(
                line,
                style = MaterialTheme.typography.bodyMedium,
                // Wave35: status line explicit ink.
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("nonevm-tron-confirmations"),
            )
            com.bawa.wallet.nonevm.BtcConfirmations
                .barFraction(broadcastConfirmations)?.let { fraction ->
                    Spacer(Modifier.height(Spacing.sm))
                    com.bawa.wallet.ui.MeterBar(
                        fraction = fraction,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("nonevm-tron-confirmations-bar"),
                    )
                }
        }
    }
    if (plan != null) {
        Spacer(Modifier.height(Spacing.md))
        // B5: review facts grouped in one card, one grammar
        // for every chain family; figures verbatim.
        HouseGroupCard {
        HouseInfoRow(stringResource(R.string.send_recipient), to.trim(), valueMono = true)
        HouseInfoRow(stringResource(R.string.nonevm_amount), "${formatTokenAmount(amountBase ?: java.math.BigInteger.ZERO, item.decimals, item.symbol)}", valueMono = true)
        HouseInfoRow(stringResource(R.string.nonevm_network_fee), "${formatTokenAmount(java.math.BigInteger.valueOf(plan.first), item.decimals, item.symbol)}", valueMono = true)
        if (plan.first == 0L) {
            Text(
                stringResource(R.string.nonevm_tron_no_burn),
                style = MaterialTheme.typography.bodyMedium,
                // Wave35: status line explicit ink.
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        HouseInfoRow(
            stringResource(R.string.nonevm_you_send_total),
            "${formatTokenAmount((amountBase ?: java.math.BigInteger.ZERO) + java.math.BigInteger.valueOf(plan.first), item.decimals, item.symbol)}",
            valueMono = true,
        )
        }
    }
        },
        footer = {
    if (plan == null) {
        Spacer(Modifier.height(Spacing.md))
        HousePrimaryButton(label = com.bawa.wallet.ui.MoneyScreensPolicy.sendFormCtaLabel(
                    recipientBlank = to.isBlank(),
                    amountValid = amountBase != null,
                    readyLabel = stringResource(R.string.send_next),
                    recipientInvalid = com.bawa.wallet.ui.RecipientShapePolicy
                            .nonEvmClearlyInvalid(item.kind, to) ||
                            (to.isNotBlank() && amountBase != null &&
                            !(com.bawa.wallet.nonevm.TronAddress.isValid(to.trim()))),
                ), enabled = !busy && com.bawa.wallet.nonevm.TronAddress.isValid(to.trim()) && amountBase != null &&
                (amountBase ?: java.math.BigInteger.ZERO).signum() > 0 &&
                (amountBase ?: item.balanceRaw) < item.balanceRaw, working = busy, onClick = {
                val amt = amountBase ?: return@HousePrimaryButton
                busy = true
                message = null
                scope.launch {
                    runCatching { vm.tronPrepare(item.kind, item.address, to.trim(), amt) }.fold(
                        onSuccess = { prepared = it },
                        // QA-002 family (recorded extension):
                        // the prepare failure speaks through
                        // SendErrorPolicy, never raw error text.
                        onFailure = {
                            message = com.bawa.wallet.send.SendErrorPresentation
                                .prepareLine(it.message, item.symbol).resolve(context)
                        },
                    )
                    busy = false
                }
            })
    } else {        Spacer(Modifier.height(Spacing.sm))
        HousePrimaryButton(label = stringResource(R.string.nonevm_confirm_broadcast), enabled = !busy, working = busy, testTag = "nonevm-send-confirm", onClick = {
                busy = true
                vm.tronBroadcast(item.kind, plan.second, plan.third) { result ->
                    busy = false
                    result.fold(
                        onSuccess = { txid ->
                            message = context.getString(R.string.nonevm_broadcast_transaction, txid)
                            prepared = null
                            // PR-6: the confirmations poll
                            // (above) starts from this outcome.
                            confirmationsLine = null
                            broadcastConfirmations = null
                            broadcastTxid = txid
                        },
                        // QA-002 family (recorded extension).
                        onFailure = {
                            message = com.bawa.wallet.send.SendErrorPresentation
                                .broadcastLine(it.message, item.symbol).resolve(context)
                        },
                    )
                }
            })
        HouseTextButton(label = stringResource(R.string.nonevm_change_amount), onClick = { prepared = null; broadcastTxid = null; confirmationsLine = null; broadcastConfirmations = null })
        }

    HouseTextButton(label = stringResource(R.string.nonevm_back), onClick = onDone)
        },
    )
}

/**
 * R4: the Sui send form. The CosmosSendForm's shape —
 * prepare → review → broadcast with the PR-6
 * confirmations poll — with the Sui differences, all
 * explicit:
 * - the fee is the gas-budget cap (0.01 SUI), known
 *   up-front and shown in the amount field's description
 *   BEFORE prepare (the network refunds the unspent part
 *   to the gas coin, so the review calls it a cap, never
 *   an exact figure);
 * - the transfer spends the account's SUI Coin objects
 *   (the object model — see SuiChains); the prepare
 *   refuses when the account holds no SUI Coin objects,
 *   even if a balance figure exists (SIP-58 address
 *   balance, which this build cannot spend);
 * - the recipient validates as a "0x" + 64-hex address
 *   (SuiAddress), never another chain's form;
 * - confirmations are checkpoint-based (SuiService),
 *   polled the same way.
 * The prepared plan's second slot packs the unsigned tx
 * and the signature as "unsignedTx|signature" (base64
 * carries no "|", so the split is exact) — the Triple
 * shape the other forms use has no fourth slot.
 */
@Composable
private fun SuiSendForm(
    vm: WalletViewModel,
    item: WalletViewModel.NonEvmUi,
    initialRecipient: String? = null,
    initialAmountText: String? = null,
    importedLocked: Boolean = false,
    onDone: () -> Unit,
) {
    val chain = com.bawa.wallet.nonevm.SuiChains.byKind(item.kind)
    if (chain == null || !chain.sendEnabled) {
        HouseSectionLabel(stringResource(R.string.nonevm_send_name, item.name))
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.nonevm_sending_unavailable, item.symbol),
            style = MaterialTheme.typography.bodyMedium,
            // Wave35: status line explicit ink.
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(Spacing.md))
        HouseTextButton(label = stringResource(R.string.nonevm_back), onClick = onDone)
        return
    }
    // BH-004: draft restored from in-memory VM state
    // after a lock (keyed to this identity only).
    var to by remember {
        mutableStateOf(
            initialRecipient ?: vm.preservedNonEvmRecipientFor(item),
        )
    }
    var amount by remember {
        mutableStateOf(
            initialAmountText ?: vm.preservedNonEvmAmountFor(item),
        )
    }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var prepared by remember { mutableStateOf<Triple<Long, String, String>?>(null) }
    // PR-6 (plan 4.9): the broadcast outcome's confirmations
    // line (see the effect below). Both clear whenever the
    // form's inputs change — the outcome belongs to the send
    // that produced it, not to the next draft.
    var broadcastTxid by remember { mutableStateOf<String?>(null) }
    var confirmationsLine by remember { mutableStateOf<String?>(null) }
    var broadcastConfirmations by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(broadcastTxid) {
        val txid = broadcastTxid ?: return@LaunchedEffect
        // A bounded poll while this form stands: Sui
        // checkpoints are seconds apart, so the first
        // confirmation is the realistic catch. The line
        // appears only when a read derives a count
        // (SuiService) — a failed read leaves the previous
        // line, or none.
        var polls = 0
        while (polls < 40) {
            val count = runCatching { vm.suiConfirmations(item.kind, txid) }.getOrNull()
            if (count != null) broadcastConfirmations = count
            com.bawa.wallet.nonevm.BtcConfirmations.line(count)?.let {
                confirmationsLine = it
            }
            if (count != null && count >= 1L) break
            polls++
            kotlinx.coroutines.delay(5_000)
        }
    }
    // G15 §6: same locked-import discipline as the SOL form.
    var lockActive by remember { mutableStateOf(importedLocked) }
    // BH-004: keep the in-memory draft current so a lock
    // at any moment re-unlocks onto this same form with
    // recipient + amount intact. A locked scanned import
    // never writes (it is not the user's draft).
    LaunchedEffect(to, amount, lockActive) {
        if (!lockActive) vm.preserveNonEvmDraft(item, to, amount)
    }
    val recipientLocked = lockActive && initialRecipient != null
    val amountLocked = lockActive && initialAmountText != null
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val amountBase = remember(amount) {
        runCatching {
            com.bawa.wallet.ui.parseAmount(amount, item.decimals)
        }.getOrNull()
    }
    val plan = prepared
    // D3 (§24): CTA pinned (HouseFormScaffold);
    // fields + review facts scroll, confirm/back pin.
    HouseFormScaffold(
        content = {
    SendFormTitle(item.symbol)
    if (lockActive && initialRecipient != null) {
        Text(
            stringResource(R.string.nonevm_scanned_locked),
            style = MaterialTheme.typography.bodyMedium,
            // Wave35: status line explicit ink.
            color = MaterialTheme.colorScheme.onSurface,
        )
        HouseTextButton(label = stringResource(R.string.nonevm_start_manual_send), testTag = "nonevm-start-manual", onClick = { lockActive = false; to = ""; amount = ""; prepared = null })
    }
    SendRecipientField(
        value = to, onValueChange = { to = it; prepared = null; broadcastTxid = null; confirmationsLine = null; broadcastConfirmations = null },
        readOnly = recipientLocked,
        modifier = Modifier.fillMaxWidth().testTag("nonevm-recipient"),
    )
    Spacer(Modifier.height(Spacing.sm))
    SendAmountField(
        value = amount, onValueChange = { amount = it; prepared = null; broadcastTxid = null; confirmationsLine = null; broadcastConfirmations = null },
        readOnly = amountLocked, symbol = item.symbol,
        balanceText = java.math.BigDecimal(item.balanceRaw).movePointLeft(item.decimals).stripTrailingZeros().toPlainString(),
        description = stringResource(R.string.nonevm_sui_fee_balance, formatTokenAmount(java.math.BigInteger.valueOf(com.bawa.wallet.nonevm.SuiChains.GAS_BUDGET_MIST), item.decimals, item.symbol), formatTokenAmount(item.balanceRaw, item.decimals, item.symbol)),
        modifier = Modifier.fillMaxWidth().testTag("nonevm-amount"),
    )
    message?.let {
        Spacer(Modifier.height(Spacing.sm))
        HouseBanner(text = it, tone = HouseBannerTone.CAUTION)
    }
    // QA-011: as the SOL form — an amount that meets or
    // exceeds the balance (the fee needs headroom, so the
    // prepare gate is strict) explains itself in place.
    if (amountBase != null && amountBase.signum() > 0 && amountBase >= item.balanceRaw) {
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.nonevm_insufficient_balance, item.symbol),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("nonevm-over-balance"),
        )
    }
    if (broadcastTxid != null) {
        confirmationsLine?.let { line ->
            Spacer(Modifier.height(Spacing.sm))
            Text(
                line,
                style = MaterialTheme.typography.bodyMedium,
                // Wave35: status line explicit ink.
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("nonevm-sui-confirmations"),
            )
            com.bawa.wallet.nonevm.BtcConfirmations
                .barFraction(broadcastConfirmations)?.let { fraction ->
                    Spacer(Modifier.height(Spacing.sm))
                    com.bawa.wallet.ui.MeterBar(
                        fraction = fraction,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("nonevm-sui-confirmations-bar"),
                    )
                }
        }
    }
    if (plan != null) {
        Spacer(Modifier.height(Spacing.md))
        // B5: review facts grouped in one card, one grammar
        // for every chain family; figures verbatim.
        HouseGroupCard {
        HouseInfoRow(stringResource(R.string.send_recipient), to.trim(), valueMono = true)
        HouseInfoRow(stringResource(R.string.nonevm_amount), "${formatTokenAmount(amountBase ?: java.math.BigInteger.ZERO, item.decimals, item.symbol)}", valueMono = true)
        HouseInfoRow(stringResource(R.string.nonevm_network_fee_cap), "${formatTokenAmount(java.math.BigInteger.valueOf(plan.first), item.decimals, item.symbol)}", valueMono = true)
        HouseInfoRow(
            stringResource(R.string.nonevm_you_send_total_at_most),
            "${formatTokenAmount((amountBase ?: java.math.BigInteger.ZERO) + java.math.BigInteger.valueOf(plan.first), item.decimals, item.symbol)}",
            valueMono = true,
        )
        }
    }
        },
        footer = {
    if (plan == null) {
        Spacer(Modifier.height(Spacing.md))
        HousePrimaryButton(label = com.bawa.wallet.ui.MoneyScreensPolicy.sendFormCtaLabel(
                    recipientBlank = to.isBlank(),
                    amountValid = amountBase != null,
                    readyLabel = stringResource(R.string.send_next),
                    recipientInvalid = com.bawa.wallet.ui.RecipientShapePolicy
                            .nonEvmClearlyInvalid(item.kind, to) ||
                            (to.isNotBlank() && amountBase != null &&
                            !(com.bawa.wallet.nonevm.SuiAddress.isValid(to.trim()))),
                ), enabled = !busy && com.bawa.wallet.nonevm.SuiAddress.isValid(to.trim()) && amountBase != null &&
                (amountBase ?: java.math.BigInteger.ZERO).signum() > 0 &&
                (amountBase ?: item.balanceRaw) < item.balanceRaw, working = busy, onClick = {
                val amt = amountBase ?: return@HousePrimaryButton
                busy = true
                message = null
                scope.launch {
                    runCatching { vm.suiPrepare(item.kind, item.address, to.trim(), amt) }.fold(
                        onSuccess = { prepared = it },
                        // QA-002 family (recorded extension):
                        // the prepare failure speaks through
                        // SendErrorPolicy, never raw error text.
                        onFailure = {
                            message = com.bawa.wallet.send.SendErrorPresentation
                                .prepareLine(it.message, item.symbol).resolve(context)
                        },
                    )
                    busy = false
                }
            })
    } else {        Spacer(Modifier.height(Spacing.sm))
        HousePrimaryButton(label = stringResource(R.string.nonevm_confirm_broadcast), enabled = !busy, working = busy, testTag = "nonevm-send-confirm", onClick = {
                busy = true
                vm.suiBroadcast(item.kind, plan.second, plan.third) { result ->
                    busy = false
                    result.fold(
                        onSuccess = { txid ->
                            message = context.getString(R.string.nonevm_broadcast_transaction, txid)
                            prepared = null
                            // PR-6: the confirmations poll
                            // (above) starts from this outcome.
                            confirmationsLine = null
                            broadcastConfirmations = null
                            broadcastTxid = txid
                        },
                        // QA-002 family (recorded extension).
                        onFailure = {
                            message = com.bawa.wallet.send.SendErrorPresentation
                                .broadcastLine(it.message, item.symbol).resolve(context)
                        },
                    )
                }
            })
        HouseTextButton(label = stringResource(R.string.nonevm_change_amount), onClick = { prepared = null; broadcastTxid = null; confirmationsLine = null; broadcastConfirmations = null })
        }

    HouseTextButton(label = stringResource(R.string.nonevm_back), onClick = onDone)
        },
    )
}

/**
 * R5: the Aptos send form. The CosmosSendForm's shape —
 * prepare → review → broadcast with the PR-6
 * confirmations poll — with the Aptos differences, all
 * explicit:
 * - the fee is NOT known before prepare: it is the
 *   max-gas cap at the live gas-unit price (the amount
 *   field says so, and the review shows the figure the
 *   prepare read);
 * - the recipient validates as a "0x" + 1–64-hex address
 *   (AptosAddress — short forms like "0x1" are valid),
 *   never another chain's form;
 * - confirmations are version-based (AptosService),
 *   polled the same way.
 */
@Composable
private fun AptosSendForm(
    vm: WalletViewModel,
    item: WalletViewModel.NonEvmUi,
    initialRecipient: String? = null,
    initialAmountText: String? = null,
    importedLocked: Boolean = false,
    onDone: () -> Unit,
) {
    val chain = com.bawa.wallet.nonevm.AptosChains.byKind(item.kind)
    if (chain == null || !chain.sendEnabled) {
        HouseSectionLabel(stringResource(R.string.nonevm_send_name, item.name))
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.nonevm_sending_unavailable, item.symbol),
            style = MaterialTheme.typography.bodyMedium,
            // Wave35: status line explicit ink.
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(Spacing.md))
        HouseTextButton(label = stringResource(R.string.nonevm_back), onClick = onDone)
        return
    }
    // BH-004: draft restored from in-memory VM state
    // after a lock (keyed to this identity only).
    var to by remember {
        mutableStateOf(
            initialRecipient ?: vm.preservedNonEvmRecipientFor(item),
        )
    }
    var amount by remember {
        mutableStateOf(
            initialAmountText ?: vm.preservedNonEvmAmountFor(item),
        )
    }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var prepared by remember { mutableStateOf<Triple<Long, String, String>?>(null) }
    // PR-6 (plan 4.9): the broadcast outcome's confirmations
    // line (see the effect below). Both clear whenever the
    // form's inputs change — the outcome belongs to the send
    // that produced it, not to the next draft.
    var broadcastTxid by remember { mutableStateOf<String?>(null) }
    var confirmationsLine by remember { mutableStateOf<String?>(null) }
    var broadcastConfirmations by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(broadcastTxid) {
        val txid = broadcastTxid ?: return@LaunchedEffect
        // A bounded poll while this form stands: Aptos
        // versions advance continuously, so the first
        // confirmation is the realistic catch. The line
        // appears only when a read derives a count
        // (AptosService) — a failed read leaves the previous
        // line, or none.
        var polls = 0
        while (polls < 40) {
            val count = runCatching { vm.aptosConfirmations(item.kind, txid) }.getOrNull()
            if (count != null) broadcastConfirmations = count
            com.bawa.wallet.nonevm.BtcConfirmations.line(count)?.let {
                confirmationsLine = it
            }
            if (count != null && count >= 1L) break
            polls++
            kotlinx.coroutines.delay(5_000)
        }
    }
    // G15 §6: same locked-import discipline as the SOL form.
    var lockActive by remember { mutableStateOf(importedLocked) }
    // BH-004: keep the in-memory draft current so a lock
    // at any moment re-unlocks onto this same form with
    // recipient + amount intact. A locked scanned import
    // never writes (it is not the user's draft).
    LaunchedEffect(to, amount, lockActive) {
        if (!lockActive) vm.preserveNonEvmDraft(item, to, amount)
    }
    val recipientLocked = lockActive && initialRecipient != null
    val amountLocked = lockActive && initialAmountText != null
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val amountBase = remember(amount) {
        runCatching {
            com.bawa.wallet.ui.parseAmount(amount, item.decimals)
        }.getOrNull()
    }
    val plan = prepared
    // D3 (§24): CTA pinned (HouseFormScaffold);
    // fields + review facts scroll, confirm/back pin.
    HouseFormScaffold(
        content = {
    SendFormTitle(item.symbol)
    if (lockActive && initialRecipient != null) {
        Text(
            stringResource(R.string.nonevm_scanned_locked),
            style = MaterialTheme.typography.bodyMedium,
            // Wave35: status line explicit ink.
            color = MaterialTheme.colorScheme.onSurface,
        )
        HouseTextButton(label = stringResource(R.string.nonevm_start_manual_send), testTag = "nonevm-start-manual", onClick = { lockActive = false; to = ""; amount = ""; prepared = null })
    }
    SendRecipientField(
        value = to, onValueChange = { to = it; prepared = null; broadcastTxid = null; confirmationsLine = null; broadcastConfirmations = null },
        readOnly = recipientLocked,
        modifier = Modifier.fillMaxWidth().testTag("nonevm-recipient"),
    )
    Spacer(Modifier.height(Spacing.sm))
    SendAmountField(
        value = amount, onValueChange = { amount = it; prepared = null; broadcastTxid = null; confirmationsLine = null; broadcastConfirmations = null },
        readOnly = amountLocked, symbol = item.symbol,
        balanceText = java.math.BigDecimal(item.balanceRaw).movePointLeft(item.decimals).stripTrailingZeros().toPlainString(),
        description = stringResource(R.string.nonevm_aptos_fee_balance, com.bawa.wallet.nonevm.AptosChains.MAX_GAS_AMOUNT, formatTokenAmount(item.balanceRaw, item.decimals, item.symbol)),
        modifier = Modifier.fillMaxWidth().testTag("nonevm-amount"),
    )
    message?.let {
        Spacer(Modifier.height(Spacing.sm))
        HouseBanner(text = it, tone = HouseBannerTone.CAUTION)
    }
    // QA-011: as the SOL form — an amount that meets or
    // exceeds the balance (the fee needs headroom, so the
    // prepare gate is strict) explains itself in place.
    if (amountBase != null && amountBase.signum() > 0 && amountBase >= item.balanceRaw) {
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.nonevm_insufficient_balance, item.symbol),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("nonevm-over-balance"),
        )
    }
    if (broadcastTxid != null) {
        confirmationsLine?.let { line ->
            Spacer(Modifier.height(Spacing.sm))
            Text(
                line,
                style = MaterialTheme.typography.bodyMedium,
                // Wave35: status line explicit ink.
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("nonevm-aptos-confirmations"),
            )
            com.bawa.wallet.nonevm.BtcConfirmations
                .barFraction(broadcastConfirmations)?.let { fraction ->
                    Spacer(Modifier.height(Spacing.sm))
                    com.bawa.wallet.ui.MeterBar(
                        fraction = fraction,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("nonevm-aptos-confirmations-bar"),
                    )
                }
        }
    }
    if (plan != null) {
        Spacer(Modifier.height(Spacing.md))
        // B5: review facts grouped in one card, one grammar
        // for every chain family; figures verbatim.
        HouseGroupCard {
        HouseInfoRow(stringResource(R.string.send_recipient), to.trim(), valueMono = true)
        HouseInfoRow(stringResource(R.string.nonevm_amount), "${formatTokenAmount(amountBase ?: java.math.BigInteger.ZERO, item.decimals, item.symbol)}", valueMono = true)
        HouseInfoRow(stringResource(R.string.nonevm_network_fee_cap), "${formatTokenAmount(java.math.BigInteger.valueOf(plan.first), item.decimals, item.symbol)}", valueMono = true)
        HouseInfoRow(
            stringResource(R.string.nonevm_you_send_total_at_most),
            "${formatTokenAmount((amountBase ?: java.math.BigInteger.ZERO) + java.math.BigInteger.valueOf(plan.first), item.decimals, item.symbol)}",
            valueMono = true,
        )
        }
    }
        },
        footer = {
    if (plan == null) {
        Spacer(Modifier.height(Spacing.md))
        HousePrimaryButton(label = com.bawa.wallet.ui.MoneyScreensPolicy.sendFormCtaLabel(
                    recipientBlank = to.isBlank(),
                    amountValid = amountBase != null,
                    readyLabel = stringResource(R.string.send_next),
                    recipientInvalid = com.bawa.wallet.ui.RecipientShapePolicy
                            .nonEvmClearlyInvalid(item.kind, to) ||
                            (to.isNotBlank() && amountBase != null &&
                            !(com.bawa.wallet.nonevm.AptosAddress.isValid(to.trim()))),
                ), enabled = !busy && com.bawa.wallet.nonevm.AptosAddress.isValid(to.trim()) && amountBase != null &&
                (amountBase ?: java.math.BigInteger.ZERO).signum() > 0 &&
                (amountBase ?: item.balanceRaw) < item.balanceRaw, working = busy, onClick = {
                val amt = amountBase ?: return@HousePrimaryButton
                busy = true
                message = null
                scope.launch {
                    runCatching { vm.aptosPrepare(item.kind, item.address, to.trim(), amt) }.fold(
                        onSuccess = { prepared = it },
                        // QA-002 family (recorded extension):
                        // the prepare failure speaks through
                        // SendErrorPolicy, never raw error text.
                        onFailure = {
                            message = com.bawa.wallet.send.SendErrorPresentation
                                .prepareLine(it.message, item.symbol).resolve(context)
                        },
                    )
                    busy = false
                }
            })
    } else {        Spacer(Modifier.height(Spacing.sm))
        HousePrimaryButton(label = stringResource(R.string.nonevm_confirm_broadcast), enabled = !busy, working = busy, testTag = "nonevm-send-confirm", onClick = {
                busy = true
                vm.aptosBroadcast(item.kind, plan.second, plan.third) { result ->
                    busy = false
                    result.fold(
                        onSuccess = { txid ->
                            message = context.getString(R.string.nonevm_broadcast_transaction, txid)
                            prepared = null
                            // PR-6: the confirmations poll
                            // (above) starts from this outcome.
                            confirmationsLine = null
                            broadcastConfirmations = null
                            broadcastTxid = txid
                        },
                        // QA-002 family (recorded extension).
                        onFailure = {
                            message = com.bawa.wallet.send.SendErrorPresentation
                                .broadcastLine(it.message, item.symbol).resolve(context)
                        },
                    )
                }
            })
        HouseTextButton(label = stringResource(R.string.nonevm_change_amount), onClick = { prepared = null; broadcastTxid = null; confirmationsLine = null; broadcastConfirmations = null })
        }

    HouseTextButton(label = stringResource(R.string.nonevm_back), onClick = onDone)
        },
    )
}

/**
 * R6: the XRP send form. The AptosSendForm's shape —
 * recipient + amount, review, confirm-and-broadcast,
 * the bounded confirmations poll — plus the
 * destination-tag field: some recipients (exchanges)
 * require a tag, and a payment without the required
 * tag can be lost, so the field is always visible
 * and the form explains when it is needed.
 */
@Composable
private fun XrpSendForm(
    vm: WalletViewModel,
    item: WalletViewModel.NonEvmUi,
    initialRecipient: String? = null,
    initialAmountText: String? = null,
    importedLocked: Boolean = false,
    onDone: () -> Unit,
) {
    val chain = com.bawa.wallet.nonevm.SinglesChains.byKind(item.kind)
    if (chain == null || !chain.sendEnabled) {
        HouseSectionLabel(stringResource(R.string.nonevm_send_name, item.name))
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.nonevm_sending_unavailable, item.symbol),
            style = MaterialTheme.typography.bodyMedium,
            // Wave35: status line explicit ink.
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(Spacing.md))
        HouseTextButton(label = stringResource(R.string.nonevm_back), onClick = onDone)
        return
    }
    // BH-004: draft restored from in-memory VM state
    // after a lock (keyed to this identity only).
    var to by remember {
        mutableStateOf(
            initialRecipient ?: vm.preservedNonEvmRecipientFor(item),
        )
    }
    var amount by remember {
        mutableStateOf(
            initialAmountText ?: vm.preservedNonEvmAmountFor(item),
        )
    }
    var destinationTag by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var prepared by remember { mutableStateOf<Triple<Long, String, String>?>(null) }
    var broadcastTxid by remember { mutableStateOf<String?>(null) }
    var confirmationsLine by remember { mutableStateOf<String?>(null) }
    var broadcastConfirmations by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(broadcastTxid) {
        val txid = broadcastTxid ?: return@LaunchedEffect
        var polls = 0
        while (polls < 40) {
            val count = runCatching { vm.xrpConfirmations(item.kind, txid) }.getOrNull()
            if (count != null) broadcastConfirmations = count
            com.bawa.wallet.nonevm.BtcConfirmations.line(count)?.let {
                confirmationsLine = it
            }
            if (count != null && count >= 1L) break
            polls++
            kotlinx.coroutines.delay(5_000)
        }
    }
    var lockActive by remember { mutableStateOf(importedLocked) }
    // BH-004: keep the in-memory draft current so a lock
    // at any moment re-unlocks onto this same form with
    // recipient + amount intact. A locked scanned import
    // never writes (it is not the user's draft).
    LaunchedEffect(to, amount, lockActive) {
        if (!lockActive) vm.preserveNonEvmDraft(item, to, amount)
    }
    val recipientLocked = lockActive && initialRecipient != null
    val amountLocked = lockActive && initialAmountText != null
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val amountBase = remember(amount) {
        runCatching {
            com.bawa.wallet.ui.parseAmount(amount, item.decimals)
        }.getOrNull()
    }
    val tagValue = remember(destinationTag) {
        destinationTag.trim().takeIf { it.isNotEmpty() }?.toLongOrNull()
    }
    val tagValid = destinationTag.trim().isEmpty() ||
        (tagValue != null && tagValue in 0..com.bawa.wallet.nonevm.SinglesFees.XRP_MAX_DESTINATION_TAG)
    val plan = prepared
    // D3 (§24): CTA pinned (HouseFormScaffold);
    // fields + review facts scroll, confirm/back pin.
    HouseFormScaffold(
        content = {
    SendFormTitle(item.symbol)
    if (lockActive && initialRecipient != null) {
        Text(
            stringResource(R.string.nonevm_scanned_locked),
            style = MaterialTheme.typography.bodyMedium,
            // Wave35: status line explicit ink.
            color = MaterialTheme.colorScheme.onSurface,
        )
        HouseTextButton(label = stringResource(R.string.nonevm_start_manual_send), testTag = "nonevm-start-manual", onClick = { lockActive = false; to = ""; amount = ""; destinationTag = ""; prepared = null })
    }
    SendRecipientField(
        value = to, onValueChange = { to = it; prepared = null; broadcastTxid = null; confirmationsLine = null; broadcastConfirmations = null },
        readOnly = recipientLocked,
        modifier = Modifier.fillMaxWidth().testTag("nonevm-recipient"),
    )
    Spacer(Modifier.height(Spacing.sm))
    SendAmountField(
        value = amount, onValueChange = { amount = it; prepared = null; broadcastTxid = null; confirmationsLine = null; broadcastConfirmations = null },
        readOnly = amountLocked, symbol = item.symbol,
        balanceText = java.math.BigDecimal(item.balanceRaw).movePointLeft(item.decimals).stripTrailingZeros().toPlainString(),
        description = stringResource(R.string.nonevm_xrp_fee_balance, formatTokenAmount(item.balanceRaw, item.decimals, item.symbol)),
        modifier = Modifier.fillMaxWidth().testTag("nonevm-amount"),
    )
    Spacer(Modifier.height(Spacing.sm))
    HouseField(
        value = destinationTag, onValueChange = { destinationTag = it; prepared = null },
        // ANATOMYFIX VH-523: short label (the long one
        // clipped at font 2.0) and the loss warning as a
        // banner below — safety copy in the M3 supporting
        // slot was dropped from the tree at font 2.0, and
        // safety copy is what overflow must never eat.
        label = stringResource(R.string.nonevm_destination_tag),
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("nonevm-destination-tag"),
    )
    Spacer(Modifier.height(Spacing.sm))
    HouseBanner(
        text = stringResource(R.string.nonevm_destination_tag_detail),
        tone = HouseBannerTone.CAUTION,
        testTag = "nonevm-destination-tag-warning",
    )
    // BH-512 + BH-002 residual: name the invalid
    // recipient on the form AT ENTRY — a foreign shape
    // (0x…) is diagnosed immediately, not only once an
    // amount is entered.
    if (com.bawa.wallet.ui.RecipientShapePolicy
            .nonEvmClearlyInvalid(item.kind, to) ||
        (to.isNotBlank() && amountBase != null &&
            !com.bawa.wallet.nonevm.XrpAddress.isValid(to.trim()))
    ) {
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.send_invalid_recipient),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("nonevm-recipient-invalid"),
        )
    }
    message?.let {
        Spacer(Modifier.height(Spacing.sm))
        HouseBanner(text = it, tone = HouseBannerTone.CAUTION)
    }
    if (amountBase != null && amountBase.signum() > 0 && amountBase >= item.balanceRaw) {
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.nonevm_insufficient_balance, item.symbol),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("nonevm-over-balance"),
        )
    }
    if (broadcastTxid != null) {
        confirmationsLine?.let { line ->
            Spacer(Modifier.height(Spacing.sm))
            Text(
                line,
                style = MaterialTheme.typography.bodyMedium,
                // Wave35: status line explicit ink.
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("nonevm-xrp-confirmations"),
            )
            com.bawa.wallet.nonevm.BtcConfirmations
                .barFraction(broadcastConfirmations)?.let { fraction ->
                    Spacer(Modifier.height(Spacing.sm))
                    com.bawa.wallet.ui.MeterBar(
                        fraction = fraction,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("nonevm-xrp-confirmations-bar"),
                    )
                }
        }
    }
    if (plan != null) {
        Spacer(Modifier.height(Spacing.md))
        // B5: review facts grouped in one card, one grammar
        // for every chain family; figures verbatim.
        HouseGroupCard {
        HouseInfoRow(stringResource(R.string.send_recipient), to.trim(), valueMono = true)
        HouseInfoRow(stringResource(R.string.nonevm_amount), "${formatTokenAmount(amountBase ?: java.math.BigInteger.ZERO, item.decimals, item.symbol)}", valueMono = true)
        HouseInfoRow(stringResource(R.string.nonevm_network_fee), "${formatTokenAmount(java.math.BigInteger.valueOf(plan.first), item.decimals, item.symbol)}", valueMono = true)
        HouseInfoRow(
            stringResource(R.string.nonevm_you_send_total_at_most),
            "${formatTokenAmount((amountBase ?: java.math.BigInteger.ZERO) + java.math.BigInteger.valueOf(plan.first), item.decimals, item.symbol)}",
            valueMono = true,
        )
        if (tagValue != null) {
            HouseInfoRow(stringResource(R.string.nonevm_destination_tag), "$tagValue", valueMono = true)
        }
        }
    }
        },
        footer = {
    if (plan == null) {
        Spacer(Modifier.height(Spacing.md))
        HousePrimaryButton(label = com.bawa.wallet.ui.MoneyScreensPolicy.sendFormCtaLabel(
                    recipientBlank = to.isBlank(),
                    amountValid = amountBase != null,
                    readyLabel = stringResource(R.string.send_next),
                    recipientInvalid = com.bawa.wallet.ui.RecipientShapePolicy
                            .nonEvmClearlyInvalid(item.kind, to) ||
                            (to.isNotBlank() && amountBase != null &&
                            !(com.bawa.wallet.nonevm.XrpAddress.isValid(to.trim()))),
                ), enabled = !busy && tagValid && com.bawa.wallet.nonevm.XrpAddress.isValid(to.trim()) && amountBase != null &&
                (amountBase ?: java.math.BigInteger.ZERO).signum() > 0 &&
                (amountBase ?: item.balanceRaw) < item.balanceRaw, working = busy, onClick = {
                val amt = amountBase ?: return@HousePrimaryButton
                busy = true
                message = null
                scope.launch {
                    runCatching { vm.xrpPrepare(item.kind, item.address, to.trim(), amt, tagValue) }.fold(
                        onSuccess = { prepared = it },
                        onFailure = {
                            message = com.bawa.wallet.send.SendErrorPresentation
                                .prepareLine(it.message, item.symbol).resolve(context)
                        },
                    )
                    busy = false
                }
            })
    } else {        Spacer(Modifier.height(Spacing.sm))
        HousePrimaryButton(label = stringResource(R.string.nonevm_confirm_broadcast), enabled = !busy, working = busy, testTag = "nonevm-send-confirm", onClick = {
                busy = true
                vm.xrpBroadcast(item.kind, plan.second, plan.third) { result ->
                    busy = false
                    result.fold(
                        onSuccess = { txid ->
                            message = context.getString(R.string.nonevm_broadcast_transaction, txid)
                            prepared = null
                            confirmationsLine = null
                            broadcastConfirmations = null
                            broadcastTxid = txid
                        },
                        onFailure = {
                            message = com.bawa.wallet.send.SendErrorPresentation
                                .broadcastLine(it.message, item.symbol).resolve(context)
                        },
                    )
                }
            })
        HouseTextButton(label = stringResource(R.string.nonevm_change_amount), onClick = { prepared = null; broadcastTxid = null; confirmationsLine = null; broadcastConfirmations = null })
        }

    HouseTextButton(label = stringResource(R.string.nonevm_back), onClick = onDone)
        },
    )
}

/**
 * R6: the NEAR send form. The AptosSendForm's shape,
 * except the fee is a BigInteger in yocto (NEAR's 24
 * decimals overflow a Long fee — see nearPrepare), so
 * the prepared triple carries the fee as a BigInteger
 * and the review formats it directly.
 */
@Composable
private fun NearSendForm(
    vm: WalletViewModel,
    item: WalletViewModel.NonEvmUi,
    initialRecipient: String? = null,
    initialAmountText: String? = null,
    importedLocked: Boolean = false,
    onDone: () -> Unit,
) {
    val chain = com.bawa.wallet.nonevm.SinglesChains.byKind(item.kind)
    if (chain == null || !chain.sendEnabled) {
        HouseSectionLabel(stringResource(R.string.nonevm_send_name, item.name))
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.nonevm_sending_unavailable, item.symbol),
            style = MaterialTheme.typography.bodyMedium,
            // Wave35: status line explicit ink.
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(Spacing.md))
        HouseTextButton(label = stringResource(R.string.nonevm_back), onClick = onDone)
        return
    }
    // BH-004: draft restored from in-memory VM state
    // after a lock (keyed to this identity only).
    var to by remember {
        mutableStateOf(
            initialRecipient ?: vm.preservedNonEvmRecipientFor(item),
        )
    }
    var amount by remember {
        mutableStateOf(
            initialAmountText ?: vm.preservedNonEvmAmountFor(item),
        )
    }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var prepared by remember { mutableStateOf<Triple<java.math.BigInteger, String, String>?>(null) }
    var broadcastTxid by remember { mutableStateOf<String?>(null) }
    var confirmationsLine by remember { mutableStateOf<String?>(null) }
    var broadcastConfirmations by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(broadcastTxid) {
        val txid = broadcastTxid ?: return@LaunchedEffect
        var polls = 0
        while (polls < 40) {
            val count = runCatching { vm.nearConfirmations(item.kind, txid, item.address) }.getOrNull()
            if (count != null) broadcastConfirmations = count
            com.bawa.wallet.nonevm.BtcConfirmations.line(count)?.let {
                confirmationsLine = it
            }
            if (count != null && count >= 1L) break
            polls++
            kotlinx.coroutines.delay(5_000)
        }
    }
    var lockActive by remember { mutableStateOf(importedLocked) }
    // BH-004: keep the in-memory draft current so a lock
    // at any moment re-unlocks onto this same form with
    // recipient + amount intact. A locked scanned import
    // never writes (it is not the user's draft).
    LaunchedEffect(to, amount, lockActive) {
        if (!lockActive) vm.preserveNonEvmDraft(item, to, amount)
    }
    val recipientLocked = lockActive && initialRecipient != null
    val amountLocked = lockActive && initialAmountText != null
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val amountBase = remember(amount) {
        runCatching {
            com.bawa.wallet.ui.parseAmount(amount, item.decimals)
        }.getOrNull()
    }
    val plan = prepared
    // D3 (§24): CTA pinned (HouseFormScaffold);
    // fields + review facts scroll, confirm/back pin.
    HouseFormScaffold(
        content = {
    SendFormTitle(item.symbol)
    if (lockActive && initialRecipient != null) {
        Text(
            stringResource(R.string.nonevm_scanned_locked),
            style = MaterialTheme.typography.bodyMedium,
            // Wave35: status line explicit ink.
            color = MaterialTheme.colorScheme.onSurface,
        )
        HouseTextButton(label = stringResource(R.string.nonevm_start_manual_send), testTag = "nonevm-start-manual", onClick = { lockActive = false; to = ""; amount = ""; prepared = null })
    }
    SendRecipientField(
        value = to, onValueChange = { to = it; prepared = null; broadcastTxid = null; confirmationsLine = null; broadcastConfirmations = null },
        readOnly = recipientLocked,
        modifier = Modifier.fillMaxWidth().testTag("nonevm-recipient"),
    )
    Spacer(Modifier.height(Spacing.sm))
    SendAmountField(
        value = amount, onValueChange = { amount = it; prepared = null; broadcastTxid = null; confirmationsLine = null; broadcastConfirmations = null },
        readOnly = amountLocked, symbol = item.symbol,
        balanceText = java.math.BigDecimal(item.balanceRaw).movePointLeft(item.decimals).stripTrailingZeros().toPlainString(),
        description = stringResource(R.string.nonevm_near_fee_balance, formatTokenAmount(item.balanceRaw, item.decimals, item.symbol)),
        modifier = Modifier.fillMaxWidth().testTag("nonevm-amount"),
    )
    message?.let {
        Spacer(Modifier.height(Spacing.sm))
        HouseBanner(text = it, tone = HouseBannerTone.CAUTION)
    }
    if (amountBase != null && amountBase.signum() > 0 && amountBase >= item.balanceRaw) {
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.nonevm_insufficient_balance, item.symbol),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("nonevm-over-balance"),
        )
    }
    if (broadcastTxid != null) {
        confirmationsLine?.let { line ->
            Spacer(Modifier.height(Spacing.sm))
            Text(
                line,
                style = MaterialTheme.typography.bodyMedium,
                // Wave35: status line explicit ink.
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("nonevm-near-confirmations"),
            )
            com.bawa.wallet.nonevm.BtcConfirmations
                .barFraction(broadcastConfirmations)?.let { fraction ->
                    Spacer(Modifier.height(Spacing.sm))
                    com.bawa.wallet.ui.MeterBar(
                        fraction = fraction,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("nonevm-near-confirmations-bar"),
                    )
                }
        }
    }
    if (plan != null) {
        Spacer(Modifier.height(Spacing.md))
        // B5: review facts grouped in one card, one grammar
        // for every chain family; figures verbatim.
        HouseGroupCard {
        HouseInfoRow(stringResource(R.string.send_recipient), to.trim(), valueMono = true)
        HouseInfoRow(stringResource(R.string.nonevm_amount), "${formatTokenAmount(amountBase ?: java.math.BigInteger.ZERO, item.decimals, item.symbol)}", valueMono = true)
        HouseInfoRow(stringResource(R.string.nonevm_network_fee_cap), "${formatTokenAmount(plan.first, item.decimals, item.symbol)}", valueMono = true)
        HouseInfoRow(
            stringResource(R.string.nonevm_you_send_total_at_most),
            "${formatTokenAmount((amountBase ?: java.math.BigInteger.ZERO) + plan.first, item.decimals, item.symbol)}",
            valueMono = true,
        )
        }
    }
        },
        footer = {
    if (plan == null) {
        Spacer(Modifier.height(Spacing.md))
        HousePrimaryButton(label = com.bawa.wallet.ui.MoneyScreensPolicy.sendFormCtaLabel(
                    recipientBlank = to.isBlank(),
                    amountValid = amountBase != null,
                    readyLabel = stringResource(R.string.send_next),
                    recipientInvalid = com.bawa.wallet.ui.RecipientShapePolicy
                            .nonEvmClearlyInvalid(item.kind, to) ||
                            (to.isNotBlank() && amountBase != null &&
                            !(com.bawa.wallet.nonevm.NearAddress.isValid(to.trim()))),
                ), enabled = !busy && com.bawa.wallet.nonevm.NearAddress.isValid(to.trim()) && amountBase != null &&
                (amountBase ?: java.math.BigInteger.ZERO).signum() > 0 &&
                (amountBase ?: item.balanceRaw) < item.balanceRaw, working = busy, onClick = {
                val amt = amountBase ?: return@HousePrimaryButton
                busy = true
                message = null
                scope.launch {
                    runCatching { vm.nearPrepare(item.kind, item.address, to.trim(), amt) }.fold(
                        onSuccess = { prepared = it },
                        onFailure = {
                            message = com.bawa.wallet.send.SendErrorPresentation
                                .prepareLine(it.message, item.symbol).resolve(context)
                        },
                    )
                    busy = false
                }
            })
    } else {        Spacer(Modifier.height(Spacing.sm))
        HousePrimaryButton(label = stringResource(R.string.nonevm_confirm_broadcast), enabled = !busy, working = busy, testTag = "nonevm-send-confirm", onClick = {
                busy = true
                vm.nearBroadcast(item.kind, plan.second, plan.third) { result ->
                    busy = false
                    result.fold(
                        onSuccess = { txid ->
                            message = context.getString(R.string.nonevm_broadcast_transaction, txid)
                            prepared = null
                            confirmationsLine = null
                            broadcastConfirmations = null
                            broadcastTxid = txid
                        },
                        onFailure = {
                            message = com.bawa.wallet.send.SendErrorPresentation
                                .broadcastLine(it.message, item.symbol).resolve(context)
                        },
                    )
                }
            })
        HouseTextButton(label = stringResource(R.string.nonevm_change_amount), onClick = { prepared = null; broadcastTxid = null; confirmationsLine = null; broadcastConfirmations = null })
        }

    HouseTextButton(label = stringResource(R.string.nonevm_back), onClick = onDone)
        },
    )
}

/**
 * R6: the Stellar send form. The AptosSendForm's shape
 * plus the memo field: some recipients (exchanges)
 * require a memo, and a payment without the required
 * memo can be lost, so the field is always visible and
 * the form explains when it is needed.
 */
@Composable
private fun StellarSendForm(
    vm: WalletViewModel,
    item: WalletViewModel.NonEvmUi,
    initialRecipient: String? = null,
    initialAmountText: String? = null,
    importedLocked: Boolean = false,
    onDone: () -> Unit,
) {
    val chain = com.bawa.wallet.nonevm.SinglesChains.byKind(item.kind)
    if (chain == null || !chain.sendEnabled) {
        HouseSectionLabel(stringResource(R.string.nonevm_send_name, item.name))
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.nonevm_sending_unavailable, item.symbol),
            style = MaterialTheme.typography.bodyMedium,
            // Wave35: status line explicit ink.
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(Spacing.md))
        HouseTextButton(label = stringResource(R.string.nonevm_back), onClick = onDone)
        return
    }
    // BH-004: draft restored from in-memory VM state
    // after a lock (keyed to this identity only).
    var to by remember {
        mutableStateOf(
            initialRecipient ?: vm.preservedNonEvmRecipientFor(item),
        )
    }
    var amount by remember {
        mutableStateOf(
            initialAmountText ?: vm.preservedNonEvmAmountFor(item),
        )
    }
    var memo by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var prepared by remember { mutableStateOf<Triple<Long, String, String>?>(null) }
    var broadcastTxid by remember { mutableStateOf<String?>(null) }
    var confirmationsLine by remember { mutableStateOf<String?>(null) }
    var broadcastConfirmations by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(broadcastTxid) {
        val txid = broadcastTxid ?: return@LaunchedEffect
        var polls = 0
        while (polls < 40) {
            val count = runCatching { vm.stellarConfirmations(item.kind, txid) }.getOrNull()
            if (count != null) broadcastConfirmations = count
            com.bawa.wallet.nonevm.BtcConfirmations.line(count)?.let {
                confirmationsLine = it
            }
            if (count != null && count >= 1L) break
            polls++
            kotlinx.coroutines.delay(5_000)
        }
    }
    var lockActive by remember { mutableStateOf(importedLocked) }
    // BH-004: keep the in-memory draft current so a lock
    // at any moment re-unlocks onto this same form with
    // recipient + amount intact. A locked scanned import
    // never writes (it is not the user's draft).
    LaunchedEffect(to, amount, lockActive) {
        if (!lockActive) vm.preserveNonEvmDraft(item, to, amount)
    }
    val recipientLocked = lockActive && initialRecipient != null
    val amountLocked = lockActive && initialAmountText != null
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val amountBase = remember(amount) {
        runCatching {
            com.bawa.wallet.ui.parseAmount(amount, item.decimals)
        }.getOrNull()
    }
    val memoValid = memo.toByteArray(Charsets.UTF_8).size <= 28
    val plan = prepared
    // D3 (§24): CTA pinned (HouseFormScaffold);
    // fields + review facts scroll, confirm/back pin.
    HouseFormScaffold(
        content = {
    SendFormTitle(item.symbol)
    if (lockActive && initialRecipient != null) {
        Text(
            stringResource(R.string.nonevm_scanned_locked),
            style = MaterialTheme.typography.bodyMedium,
            // Wave35: status line explicit ink.
            color = MaterialTheme.colorScheme.onSurface,
        )
        HouseTextButton(label = stringResource(R.string.nonevm_start_manual_send), testTag = "nonevm-start-manual", onClick = { lockActive = false; to = ""; amount = ""; memo = ""; prepared = null })
    }
    SendRecipientField(
        value = to, onValueChange = { to = it; prepared = null; broadcastTxid = null; confirmationsLine = null; broadcastConfirmations = null },
        readOnly = recipientLocked,
        modifier = Modifier.fillMaxWidth().testTag("nonevm-recipient"),
    )
    Spacer(Modifier.height(Spacing.sm))
    SendAmountField(
        value = amount, onValueChange = { amount = it; prepared = null; broadcastTxid = null; confirmationsLine = null; broadcastConfirmations = null },
        readOnly = amountLocked, symbol = item.symbol,
        balanceText = java.math.BigDecimal(item.balanceRaw).movePointLeft(item.decimals).stripTrailingZeros().toPlainString(),
        description = stringResource(R.string.nonevm_xlm_fee_balance, formatTokenAmount(item.balanceRaw, item.decimals, item.symbol)),
        modifier = Modifier.fillMaxWidth().testTag("nonevm-amount"),
    )
    Spacer(Modifier.height(Spacing.sm))
    HouseField(
        value = memo, onValueChange = { memo = it; prepared = null },
        label = stringResource(R.string.nonevm_memo_optional),
        singleLine = true,
        description = stringResource(R.string.nonevm_memo_detail),
        modifier = Modifier.fillMaxWidth().testTag("nonevm-memo"),
    )
    message?.let {
        Spacer(Modifier.height(Spacing.sm))
        HouseBanner(text = it, tone = HouseBannerTone.CAUTION)
    }
    if (amountBase != null && amountBase.signum() > 0 && amountBase >= item.balanceRaw) {
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.nonevm_insufficient_balance, item.symbol),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("nonevm-over-balance"),
        )
    }
    if (broadcastTxid != null) {
        confirmationsLine?.let { line ->
            Spacer(Modifier.height(Spacing.sm))
            Text(
                line,
                style = MaterialTheme.typography.bodyMedium,
                // Wave35: status line explicit ink.
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("nonevm-xlm-confirmations"),
            )
            com.bawa.wallet.nonevm.BtcConfirmations
                .barFraction(broadcastConfirmations)?.let { fraction ->
                    Spacer(Modifier.height(Spacing.sm))
                    com.bawa.wallet.ui.MeterBar(
                        fraction = fraction,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("nonevm-xlm-confirmations-bar"),
                    )
                }
        }
    }
    if (plan != null) {
        Spacer(Modifier.height(Spacing.md))
        // B5: review facts grouped in one card, one grammar
        // for every chain family; figures verbatim.
        HouseGroupCard {
        HouseInfoRow(stringResource(R.string.send_recipient), to.trim(), valueMono = true)
        HouseInfoRow(stringResource(R.string.nonevm_amount), "${formatTokenAmount(amountBase ?: java.math.BigInteger.ZERO, item.decimals, item.symbol)}", valueMono = true)
        HouseInfoRow(stringResource(R.string.nonevm_network_fee), "${formatTokenAmount(java.math.BigInteger.valueOf(plan.first), item.decimals, item.symbol)}", valueMono = true)
        HouseInfoRow(
            stringResource(R.string.nonevm_you_send_total_at_most),
            "${formatTokenAmount((amountBase ?: java.math.BigInteger.ZERO) + java.math.BigInteger.valueOf(plan.first), item.decimals, item.symbol)}",
            valueMono = true,
        )
        if (memo.trim().isNotEmpty()) {
            HouseInfoRow(stringResource(R.string.nonevm_memo), memo.trim(), valueMono = true)
        }
        }
    }
        },
        footer = {
    if (plan == null) {
        Spacer(Modifier.height(Spacing.md))
        HousePrimaryButton(label = com.bawa.wallet.ui.MoneyScreensPolicy.sendFormCtaLabel(
                    recipientBlank = to.isBlank(),
                    amountValid = amountBase != null,
                    readyLabel = stringResource(R.string.send_next),
                    recipientInvalid = com.bawa.wallet.ui.RecipientShapePolicy
                            .nonEvmClearlyInvalid(item.kind, to) ||
                            (to.isNotBlank() && amountBase != null &&
                            !(com.bawa.wallet.nonevm.StellarAddress.isValid(to.trim()))),
                ), enabled = !busy && memoValid && com.bawa.wallet.nonevm.StellarAddress.isValid(to.trim()) && amountBase != null &&
                (amountBase ?: java.math.BigInteger.ZERO).signum() > 0 &&
                (amountBase ?: item.balanceRaw) < item.balanceRaw, working = busy, onClick = {
                val amt = amountBase ?: return@HousePrimaryButton
                busy = true
                message = null
                scope.launch {
                    runCatching { vm.stellarPrepare(item.kind, item.address, to.trim(), amt, memo.trim().takeIf { it.isNotEmpty() }) }.fold(
                        onSuccess = { prepared = it },
                        onFailure = {
                            message = com.bawa.wallet.send.SendErrorPresentation
                                .prepareLine(it.message, item.symbol).resolve(context)
                        },
                    )
                    busy = false
                }
            })
    } else {        Spacer(Modifier.height(Spacing.sm))
        HousePrimaryButton(label = stringResource(R.string.nonevm_confirm_broadcast), enabled = !busy, working = busy, testTag = "nonevm-send-confirm", onClick = {
                busy = true
                vm.stellarBroadcast(item.kind, plan.second, plan.third) { result ->
                    busy = false
                    result.fold(
                        onSuccess = { txid ->
                            message = context.getString(R.string.nonevm_broadcast_transaction, txid)
                            prepared = null
                            confirmationsLine = null
                            broadcastConfirmations = null
                            broadcastTxid = txid
                        },
                        onFailure = {
                            message = com.bawa.wallet.send.SendErrorPresentation
                                .broadcastLine(it.message, item.symbol).resolve(context)
                        },
                    )
                }
            })
        HouseTextButton(label = stringResource(R.string.nonevm_change_amount), onClick = { prepared = null; broadcastTxid = null; confirmationsLine = null; broadcastConfirmations = null })
        }

    HouseTextButton(label = stringResource(R.string.nonevm_back), onClick = onDone)
        },
    )
}

/**
 * R6: the Algorand send form. The AptosSendForm's
 * shape — its fee is the live min-fee and the validity
 * window is the live last round + 1000 rounds.
 */
@Composable
private fun AlgorandSendForm(
    vm: WalletViewModel,
    item: WalletViewModel.NonEvmUi,
    initialRecipient: String? = null,
    initialAmountText: String? = null,
    importedLocked: Boolean = false,
    onDone: () -> Unit,
) {
    val chain = com.bawa.wallet.nonevm.SinglesChains.byKind(item.kind)
    if (chain == null || !chain.sendEnabled) {
        HouseSectionLabel(stringResource(R.string.nonevm_send_name, item.name))
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.nonevm_sending_unavailable, item.symbol),
            style = MaterialTheme.typography.bodyMedium,
            // Wave35: status line explicit ink.
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(Spacing.md))
        HouseTextButton(label = stringResource(R.string.nonevm_back), onClick = onDone)
        return
    }
    // BH-004: draft restored from in-memory VM state
    // after a lock (keyed to this identity only).
    var to by remember {
        mutableStateOf(
            initialRecipient ?: vm.preservedNonEvmRecipientFor(item),
        )
    }
    var amount by remember {
        mutableStateOf(
            initialAmountText ?: vm.preservedNonEvmAmountFor(item),
        )
    }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var prepared by remember { mutableStateOf<Triple<Long, String, String>?>(null) }
    var broadcastTxid by remember { mutableStateOf<String?>(null) }
    var confirmationsLine by remember { mutableStateOf<String?>(null) }
    var broadcastConfirmations by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(broadcastTxid) {
        val txid = broadcastTxid ?: return@LaunchedEffect
        var polls = 0
        while (polls < 40) {
            val count = runCatching { vm.algorandConfirmations(item.kind, txid) }.getOrNull()
            if (count != null) broadcastConfirmations = count
            com.bawa.wallet.nonevm.BtcConfirmations.line(count)?.let {
                confirmationsLine = it
            }
            if (count != null && count >= 1L) break
            polls++
            kotlinx.coroutines.delay(5_000)
        }
    }
    var lockActive by remember { mutableStateOf(importedLocked) }
    // BH-004: keep the in-memory draft current so a lock
    // at any moment re-unlocks onto this same form with
    // recipient + amount intact. A locked scanned import
    // never writes (it is not the user's draft).
    LaunchedEffect(to, amount, lockActive) {
        if (!lockActive) vm.preserveNonEvmDraft(item, to, amount)
    }
    val recipientLocked = lockActive && initialRecipient != null
    val amountLocked = lockActive && initialAmountText != null
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val amountBase = remember(amount) {
        runCatching {
            com.bawa.wallet.ui.parseAmount(amount, item.decimals)
        }.getOrNull()
    }
    val plan = prepared
    // D3 (§24): CTA pinned (HouseFormScaffold);
    // fields + review facts scroll, confirm/back pin.
    HouseFormScaffold(
        content = {
    SendFormTitle(item.symbol)
    if (lockActive && initialRecipient != null) {
        Text(
            stringResource(R.string.nonevm_scanned_locked),
            style = MaterialTheme.typography.bodyMedium,
            // Wave35: status line explicit ink.
            color = MaterialTheme.colorScheme.onSurface,
        )
        HouseTextButton(label = stringResource(R.string.nonevm_start_manual_send), testTag = "nonevm-start-manual", onClick = { lockActive = false; to = ""; amount = ""; prepared = null })
    }
    SendRecipientField(
        value = to, onValueChange = { to = it; prepared = null; broadcastTxid = null; confirmationsLine = null; broadcastConfirmations = null },
        readOnly = recipientLocked,
        modifier = Modifier.fillMaxWidth().testTag("nonevm-recipient"),
    )
    Spacer(Modifier.height(Spacing.sm))
    SendAmountField(
        value = amount, onValueChange = { amount = it; prepared = null; broadcastTxid = null; confirmationsLine = null; broadcastConfirmations = null },
        readOnly = amountLocked, symbol = item.symbol,
        balanceText = java.math.BigDecimal(item.balanceRaw).movePointLeft(item.decimals).stripTrailingZeros().toPlainString(),
        description = stringResource(R.string.nonevm_algo_fee_balance, formatTokenAmount(item.balanceRaw, item.decimals, item.symbol)),
        modifier = Modifier.fillMaxWidth().testTag("nonevm-amount"),
    )
    message?.let {
        Spacer(Modifier.height(Spacing.sm))
        HouseBanner(text = it, tone = HouseBannerTone.CAUTION)
    }
    if (amountBase != null && amountBase.signum() > 0 && amountBase >= item.balanceRaw) {
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.nonevm_insufficient_balance, item.symbol),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("nonevm-over-balance"),
        )
    }
    if (broadcastTxid != null) {
        confirmationsLine?.let { line ->
            Spacer(Modifier.height(Spacing.sm))
            Text(
                line,
                style = MaterialTheme.typography.bodyMedium,
                // Wave35: status line explicit ink.
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("nonevm-algo-confirmations"),
            )
            com.bawa.wallet.nonevm.BtcConfirmations
                .barFraction(broadcastConfirmations)?.let { fraction ->
                    Spacer(Modifier.height(Spacing.sm))
                    com.bawa.wallet.ui.MeterBar(
                        fraction = fraction,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("nonevm-algo-confirmations-bar"),
                    )
                }
        }
    }
    if (plan != null) {
        Spacer(Modifier.height(Spacing.md))
        // B5: review facts grouped in one card, one grammar
        // for every chain family; figures verbatim.
        HouseGroupCard {
        HouseInfoRow(stringResource(R.string.send_recipient), to.trim(), valueMono = true)
        HouseInfoRow(stringResource(R.string.nonevm_amount), "${formatTokenAmount(amountBase ?: java.math.BigInteger.ZERO, item.decimals, item.symbol)}", valueMono = true)
        HouseInfoRow(stringResource(R.string.nonevm_network_fee), "${formatTokenAmount(java.math.BigInteger.valueOf(plan.first), item.decimals, item.symbol)}", valueMono = true)
        HouseInfoRow(
            stringResource(R.string.nonevm_you_send_total_at_most),
            "${formatTokenAmount((amountBase ?: java.math.BigInteger.ZERO) + java.math.BigInteger.valueOf(plan.first), item.decimals, item.symbol)}",
            valueMono = true,
        )
        }
    }
        },
        footer = {
    if (plan == null) {
        Spacer(Modifier.height(Spacing.md))
        HousePrimaryButton(label = com.bawa.wallet.ui.MoneyScreensPolicy.sendFormCtaLabel(
                    recipientBlank = to.isBlank(),
                    amountValid = amountBase != null,
                    readyLabel = stringResource(R.string.send_next),
                    recipientInvalid = com.bawa.wallet.ui.RecipientShapePolicy
                            .nonEvmClearlyInvalid(item.kind, to) ||
                            (to.isNotBlank() && amountBase != null &&
                            !(com.bawa.wallet.nonevm.AlgorandAddress.isValid(to.trim()))),
                ), enabled = !busy && com.bawa.wallet.nonevm.AlgorandAddress.isValid(to.trim()) && amountBase != null &&
                (amountBase ?: java.math.BigInteger.ZERO).signum() > 0 &&
                (amountBase ?: item.balanceRaw) < item.balanceRaw, working = busy, onClick = {
                val amt = amountBase ?: return@HousePrimaryButton
                busy = true
                message = null
                scope.launch {
                    runCatching { vm.algorandPrepare(item.kind, item.address, to.trim(), amt) }.fold(
                        onSuccess = { prepared = it },
                        onFailure = {
                            message = com.bawa.wallet.send.SendErrorPresentation
                                .prepareLine(it.message, item.symbol).resolve(context)
                        },
                    )
                    busy = false
                }
            })
    } else {        Spacer(Modifier.height(Spacing.sm))
        HousePrimaryButton(label = stringResource(R.string.nonevm_confirm_broadcast), enabled = !busy, working = busy, testTag = "nonevm-send-confirm", onClick = {
                busy = true
                vm.algorandBroadcast(item.kind, plan.second, plan.third) { result ->
                    busy = false
                    result.fold(
                        onSuccess = { txid ->
                            message = context.getString(R.string.nonevm_broadcast_transaction, txid)
                            prepared = null
                            confirmationsLine = null
                            broadcastConfirmations = null
                            broadcastTxid = txid
                        },
                        onFailure = {
                            message = com.bawa.wallet.send.SendErrorPresentation
                                .broadcastLine(it.message, item.symbol).resolve(context)
                        },
                    )
                }
            })
        HouseTextButton(label = stringResource(R.string.nonevm_change_amount), onClick = { prepared = null; broadcastTxid = null; confirmationsLine = null; broadcastConfirmations = null })
        }

    HouseTextButton(label = stringResource(R.string.nonevm_back), onClick = onDone)
        },
    )
}

/**
 * R6: the Polkadot send form. The AptosSendForm's
 * shape, except there is NO confirmations poll: no
 * keyless transaction lookup exists on Asset Hub, so
 * polkadotConfirmations always returns null (the PR-6
 * honest state — see PolkadotService). The broadcast
 * outcome says so in place, instead of spinning a
 * poll that can never produce a line.
 */
@Composable
private fun PolkadotSendForm(
    vm: WalletViewModel,
    item: WalletViewModel.NonEvmUi,
    initialRecipient: String? = null,
    initialAmountText: String? = null,
    importedLocked: Boolean = false,
    onDone: () -> Unit,
) {
    val chain = com.bawa.wallet.nonevm.SinglesChains.byKind(item.kind)
    if (chain == null || !chain.sendEnabled) {
        HouseSectionLabel(stringResource(R.string.nonevm_send_name, item.name))
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.nonevm_sending_unavailable, item.symbol),
            style = MaterialTheme.typography.bodyMedium,
            // Wave35: status line explicit ink.
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(Spacing.md))
        HouseTextButton(label = stringResource(R.string.nonevm_back), onClick = onDone)
        return
    }
    // BH-004: draft restored from in-memory VM state
    // after a lock (keyed to this identity only).
    var to by remember {
        mutableStateOf(
            initialRecipient ?: vm.preservedNonEvmRecipientFor(item),
        )
    }
    var amount by remember {
        mutableStateOf(
            initialAmountText ?: vm.preservedNonEvmAmountFor(item),
        )
    }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var prepared by remember { mutableStateOf<Triple<Long, String, String>?>(null) }
    var broadcastTxid by remember { mutableStateOf<String?>(null) }
    var lockActive by remember { mutableStateOf(importedLocked) }
    // BH-004: keep the in-memory draft current so a lock
    // at any moment re-unlocks onto this same form with
    // recipient + amount intact. A locked scanned import
    // never writes (it is not the user's draft).
    LaunchedEffect(to, amount, lockActive) {
        if (!lockActive) vm.preserveNonEvmDraft(item, to, amount)
    }
    val recipientLocked = lockActive && initialRecipient != null
    val amountLocked = lockActive && initialAmountText != null
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val amountBase = remember(amount) {
        runCatching {
            com.bawa.wallet.ui.parseAmount(amount, item.decimals)
        }.getOrNull()
    }
    val plan = prepared
    // D3 (§24): CTA pinned (HouseFormScaffold);
    // fields + review facts scroll, confirm/back pin.
    HouseFormScaffold(
        content = {
    SendFormTitle(item.symbol)
    if (lockActive && initialRecipient != null) {
        Text(
            stringResource(R.string.nonevm_scanned_locked),
            style = MaterialTheme.typography.bodyMedium,
            // Wave35: status line explicit ink.
            color = MaterialTheme.colorScheme.onSurface,
        )
        HouseTextButton(label = stringResource(R.string.nonevm_start_manual_send), testTag = "nonevm-start-manual", onClick = { lockActive = false; to = ""; amount = ""; prepared = null })
    }
    SendRecipientField(
        value = to, onValueChange = { to = it; prepared = null; broadcastTxid = null },
        readOnly = recipientLocked,
        modifier = Modifier.fillMaxWidth().testTag("nonevm-recipient"),
    )
    Spacer(Modifier.height(Spacing.sm))
    SendAmountField(
        value = amount, onValueChange = { amount = it; prepared = null; broadcastTxid = null },
        readOnly = amountLocked, symbol = item.symbol,
        balanceText = java.math.BigDecimal(item.balanceRaw).movePointLeft(item.decimals).stripTrailingZeros().toPlainString(),
        description = stringResource(R.string.nonevm_dot_fee_balance, formatTokenAmount(item.balanceRaw, item.decimals, item.symbol)),
        modifier = Modifier.fillMaxWidth().testTag("nonevm-amount"),
    )
    message?.let {
        Spacer(Modifier.height(Spacing.sm))
        HouseBanner(text = it, tone = HouseBannerTone.CAUTION)
    }
    if (amountBase != null && amountBase.signum() > 0 && amountBase >= item.balanceRaw) {
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.nonevm_insufficient_balance, item.symbol),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("nonevm-over-balance"),
        )
    }
    if (broadcastTxid != null) {
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.nonevm_dot_confirmations_note),
            style = MaterialTheme.typography.bodyMedium,
            // Wave35: status line explicit ink.
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag("nonevm-dot-confirmations"),
        )
    }
    if (plan != null) {
        Spacer(Modifier.height(Spacing.md))
        // B5: review facts grouped in one card, one grammar
        // for every chain family; figures verbatim.
        HouseGroupCard {
        HouseInfoRow(stringResource(R.string.send_recipient), to.trim(), valueMono = true)
        HouseInfoRow(stringResource(R.string.nonevm_amount), "${formatTokenAmount(amountBase ?: java.math.BigInteger.ZERO, item.decimals, item.symbol)}", valueMono = true)
        HouseInfoRow(stringResource(R.string.nonevm_network_fee_estimate), "${formatTokenAmount(java.math.BigInteger.valueOf(plan.first), item.decimals, item.symbol)}", valueMono = true)
        HouseInfoRow(
            stringResource(R.string.nonevm_you_send_total_at_most),
            "${formatTokenAmount((amountBase ?: java.math.BigInteger.ZERO) + java.math.BigInteger.valueOf(plan.first), item.decimals, item.symbol)}",
            valueMono = true,
        )
        }
    }
        },
        footer = {
    if (plan == null) {
        Spacer(Modifier.height(Spacing.md))
        HousePrimaryButton(label = com.bawa.wallet.ui.MoneyScreensPolicy.sendFormCtaLabel(
                    recipientBlank = to.isBlank(),
                    amountValid = amountBase != null,
                    readyLabel = stringResource(R.string.send_next),
                    recipientInvalid = com.bawa.wallet.ui.RecipientShapePolicy
                            .nonEvmClearlyInvalid(item.kind, to) ||
                            (to.isNotBlank() && amountBase != null &&
                            !(com.bawa.wallet.nonevm.Ss58Address.isValidPolkadot(to.trim()))),
                ), enabled = !busy && com.bawa.wallet.nonevm.Ss58Address.isValidPolkadot(to.trim()) && amountBase != null &&
                (amountBase ?: java.math.BigInteger.ZERO).signum() > 0 &&
                (amountBase ?: item.balanceRaw) < item.balanceRaw, working = busy, onClick = {
                val amt = amountBase ?: return@HousePrimaryButton
                busy = true
                message = null
                scope.launch {
                    runCatching { vm.polkadotPrepare(item.kind, item.address, to.trim(), amt) }.fold(
                        onSuccess = { prepared = it },
                        onFailure = {
                            message = com.bawa.wallet.send.SendErrorPresentation
                                .prepareLine(it.message, item.symbol).resolve(context)
                        },
                    )
                    busy = false
                }
            })
    } else {        Spacer(Modifier.height(Spacing.sm))
        HousePrimaryButton(label = stringResource(R.string.nonevm_confirm_broadcast), enabled = !busy, working = busy, testTag = "nonevm-send-confirm", onClick = {
                busy = true
                vm.polkadotBroadcast(item.kind, plan.second, plan.third) { result ->
                    busy = false
                    result.fold(
                        onSuccess = { txid ->
                            message = context.getString(R.string.nonevm_broadcast_transaction, txid)
                            prepared = null
                            broadcastTxid = txid
                        },
                        onFailure = {
                            message = com.bawa.wallet.send.SendErrorPresentation
                                .broadcastLine(it.message, item.symbol).resolve(context)
                        },
                    )
                }
            })
        HouseTextButton(label = stringResource(R.string.nonevm_change_amount), onClick = { prepared = null; broadcastTxid = null })
        }

    HouseTextButton(label = stringResource(R.string.nonevm_back), onClick = onDone)
        },
    )
}

/**
 * R6: the Cardano send form. The AptosSendForm's
 * shape — its fee comes from the WalletCore plan over
 * the live Koios UTXOs, and the minimum payment is
 * 1 ADA.
 */
@Composable
private fun CardanoSendForm(
    vm: WalletViewModel,
    item: WalletViewModel.NonEvmUi,
    initialRecipient: String? = null,
    initialAmountText: String? = null,
    importedLocked: Boolean = false,
    onDone: () -> Unit,
) {
    val chain = com.bawa.wallet.nonevm.SinglesChains.byKind(item.kind)
    if (chain == null || !chain.sendEnabled) {
        HouseSectionLabel(stringResource(R.string.nonevm_send_name, item.name))
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.nonevm_sending_unavailable, item.symbol),
            style = MaterialTheme.typography.bodyMedium,
            // Wave35: status line explicit ink.
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(Spacing.md))
        HouseTextButton(label = stringResource(R.string.nonevm_back), onClick = onDone)
        return
    }
    // BH-004: draft restored from in-memory VM state
    // after a lock (keyed to this identity only).
    var to by remember {
        mutableStateOf(
            initialRecipient ?: vm.preservedNonEvmRecipientFor(item),
        )
    }
    var amount by remember {
        mutableStateOf(
            initialAmountText ?: vm.preservedNonEvmAmountFor(item),
        )
    }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var prepared by remember { mutableStateOf<Triple<Long, String, String>?>(null) }
    var broadcastTxid by remember { mutableStateOf<String?>(null) }
    var confirmationsLine by remember { mutableStateOf<String?>(null) }
    var broadcastConfirmations by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(broadcastTxid) {
        val txid = broadcastTxid ?: return@LaunchedEffect
        var polls = 0
        while (polls < 40) {
            val count = runCatching { vm.cardanoConfirmations(item.kind, txid) }.getOrNull()
            if (count != null) broadcastConfirmations = count
            com.bawa.wallet.nonevm.BtcConfirmations.line(count)?.let {
                confirmationsLine = it
            }
            if (count != null && count >= 1L) break
            polls++
            kotlinx.coroutines.delay(5_000)
        }
    }
    var lockActive by remember { mutableStateOf(importedLocked) }
    // BH-004: keep the in-memory draft current so a lock
    // at any moment re-unlocks onto this same form with
    // recipient + amount intact. A locked scanned import
    // never writes (it is not the user's draft).
    LaunchedEffect(to, amount, lockActive) {
        if (!lockActive) vm.preserveNonEvmDraft(item, to, amount)
    }
    val recipientLocked = lockActive && initialRecipient != null
    val amountLocked = lockActive && initialAmountText != null
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val amountBase = remember(amount) {
        runCatching {
            com.bawa.wallet.ui.parseAmount(amount, item.decimals)
        }.getOrNull()
    }
    val plan = prepared
    // D3 (§24): CTA pinned (HouseFormScaffold);
    // fields + review facts scroll, confirm/back pin.
    HouseFormScaffold(
        content = {
    SendFormTitle(item.symbol)
    if (lockActive && initialRecipient != null) {
        Text(
            stringResource(R.string.nonevm_scanned_locked),
            style = MaterialTheme.typography.bodyMedium,
            // Wave35: status line explicit ink.
            color = MaterialTheme.colorScheme.onSurface,
        )
        HouseTextButton(label = stringResource(R.string.nonevm_start_manual_send), testTag = "nonevm-start-manual", onClick = { lockActive = false; to = ""; amount = ""; prepared = null })
    }
    SendRecipientField(
        value = to, onValueChange = { to = it; prepared = null; broadcastTxid = null; confirmationsLine = null; broadcastConfirmations = null },
        readOnly = recipientLocked,
        modifier = Modifier.fillMaxWidth().testTag("nonevm-recipient"),
    )
    Spacer(Modifier.height(Spacing.sm))
    SendAmountField(
        value = amount, onValueChange = { amount = it; prepared = null; broadcastTxid = null; confirmationsLine = null; broadcastConfirmations = null },
        readOnly = amountLocked, symbol = item.symbol,
        balanceText = java.math.BigDecimal(item.balanceRaw).movePointLeft(item.decimals).stripTrailingZeros().toPlainString(),
        description = stringResource(R.string.nonevm_ada_fee_balance, formatTokenAmount(item.balanceRaw, item.decimals, item.symbol)),
        modifier = Modifier.fillMaxWidth().testTag("nonevm-amount"),
    )
    message?.let {
        Spacer(Modifier.height(Spacing.sm))
        HouseBanner(text = it, tone = HouseBannerTone.CAUTION)
    }
    if (amountBase != null && amountBase.signum() > 0 && amountBase >= item.balanceRaw) {
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.nonevm_insufficient_balance, item.symbol),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("nonevm-over-balance"),
        )
    }
    if (broadcastTxid != null) {
        confirmationsLine?.let { line ->
            Spacer(Modifier.height(Spacing.sm))
            Text(
                line,
                style = MaterialTheme.typography.bodyMedium,
                // Wave35: status line explicit ink.
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("nonevm-ada-confirmations"),
            )
            com.bawa.wallet.nonevm.BtcConfirmations
                .barFraction(broadcastConfirmations)?.let { fraction ->
                    Spacer(Modifier.height(Spacing.sm))
                    com.bawa.wallet.ui.MeterBar(
                        fraction = fraction,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("nonevm-ada-confirmations-bar"),
                    )
                }
        }
    }
    if (plan != null) {
        Spacer(Modifier.height(Spacing.md))
        // B5: review facts grouped in one card, one grammar
        // for every chain family; figures verbatim.
        HouseGroupCard {
        HouseInfoRow(stringResource(R.string.send_recipient), to.trim(), valueMono = true)
        HouseInfoRow(stringResource(R.string.nonevm_amount), "${formatTokenAmount(amountBase ?: java.math.BigInteger.ZERO, item.decimals, item.symbol)}", valueMono = true)
        HouseInfoRow(stringResource(R.string.nonevm_network_fee), "${formatTokenAmount(java.math.BigInteger.valueOf(plan.first), item.decimals, item.symbol)}", valueMono = true)
        HouseInfoRow(
            stringResource(R.string.nonevm_you_send_total_at_most),
            "${formatTokenAmount((amountBase ?: java.math.BigInteger.ZERO) + java.math.BigInteger.valueOf(plan.first), item.decimals, item.symbol)}",
            valueMono = true,
        )
        }
    }
        },
        footer = {
    if (plan == null) {
        Spacer(Modifier.height(Spacing.md))
        HousePrimaryButton(label = com.bawa.wallet.ui.MoneyScreensPolicy.sendFormCtaLabel(
                    recipientBlank = to.isBlank(),
                    amountValid = amountBase != null,
                    readyLabel = stringResource(R.string.send_next),
                    recipientInvalid = com.bawa.wallet.ui.RecipientShapePolicy
                            .nonEvmClearlyInvalid(item.kind, to) ||
                            (to.isNotBlank() && amountBase != null &&
                            !(com.bawa.wallet.nonevm.CardanoAddress.isValid(to.trim()))),
                ), enabled = !busy && com.bawa.wallet.nonevm.CardanoAddress.isValid(to.trim()) && amountBase != null &&
                (amountBase ?: java.math.BigInteger.ZERO).signum() > 0 &&
                (amountBase ?: item.balanceRaw) < item.balanceRaw, working = busy, onClick = {
                val amt = amountBase ?: return@HousePrimaryButton
                busy = true
                message = null
                scope.launch {
                    runCatching { vm.cardanoPrepare(item.kind, item.address, to.trim(), amt) }.fold(
                        onSuccess = { prepared = it },
                        onFailure = {
                            message = com.bawa.wallet.send.SendErrorPresentation
                                .prepareLine(it.message, item.symbol).resolve(context)
                        },
                    )
                    busy = false
                }
            })
    } else {        Spacer(Modifier.height(Spacing.sm))
        HousePrimaryButton(label = stringResource(R.string.nonevm_confirm_broadcast), enabled = !busy, working = busy, testTag = "nonevm-send-confirm", onClick = {
                busy = true
                vm.cardanoBroadcast(item.kind, plan.second, plan.third) { result ->
                    busy = false
                    result.fold(
                        onSuccess = { txid ->
                            message = context.getString(R.string.nonevm_broadcast_transaction, txid)
                            prepared = null
                            confirmationsLine = null
                            broadcastConfirmations = null
                            broadcastTxid = txid
                        },
                        onFailure = {
                            message = com.bawa.wallet.send.SendErrorPresentation
                                .broadcastLine(it.message, item.symbol).resolve(context)
                        },
                    )
                }
            })
        HouseTextButton(label = stringResource(R.string.nonevm_change_amount), onClick = { prepared = null; broadcastTxid = null; confirmationsLine = null; broadcastConfirmations = null })
        }

    HouseTextButton(label = stringResource(R.string.nonevm_back), onClick = onDone)
        },
    )
}
