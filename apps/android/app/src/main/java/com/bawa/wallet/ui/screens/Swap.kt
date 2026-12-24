// balance figure full ink (REDO header)
package com.bawa.wallet.ui.screens

import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.bawa.wallet.R
import androidx.compose.runtime.getValue
import com.bawa.wallet.ui.icons.AppIcons

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.asFigures
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Hex
import com.bawa.wallet.chains.RpcClient
import com.bawa.wallet.send.FeeTier
import com.bawa.wallet.send.SendBlockedException
import com.bawa.wallet.swap.PickerOption
import com.bawa.wallet.swap.QuoteDiffPolicy
import com.bawa.wallet.swap.QuoteFieldDiff
import com.bawa.wallet.swap.SlippagePolicy
import com.bawa.wallet.swap.SwapFlipPolicy
import com.bawa.wallet.swap.SwapPickerPolicy
import com.bawa.wallet.swap.SwapQuote
import com.bawa.wallet.swap.SwapShortcutPolicy
import com.bawa.wallet.swap.SwapTokenKey
import com.bawa.wallet.tokens.TokenMetadata
import com.bawa.wallet.tokens.TokenRegistry
import com.bawa.wallet.ui.AmountEntryPolicy
import com.bawa.wallet.ui.houseSheetPadding
import com.bawa.wallet.ui.AmountEntryState
import com.bawa.wallet.ui.AmountMode
import com.bawa.wallet.ui.AssetRow
import com.bawa.wallet.ui.Haptics
import com.bawa.wallet.ui.HouseField
import com.bawa.wallet.ui.HouseSheet
import com.bawa.wallet.ui.SheetContainerPolicy
import com.bawa.wallet.ui.WalletViewModel
import com.bawa.wallet.ui.formatTokenAmount
import com.bawa.wallet.ui.rememberHapticPerformer
import kotlinx.coroutines.launch
import java.math.BigInteger
import com.bawa.wallet.ui.theme.Spacing

/**
 * S7: the swap form's initial From asset. A token page's
 * preselection wins over the portfolio-order default — the same
 * rule SendScreen applies to its initialAsset. The page asset is
 * used directly, not looked up in [assets]: it is by construction
 * a held asset (the From list is the held assets), and using it
 * directly keeps the preselection intact even before balances
 * finish loading. Pure and pinned by SwapPreselectionTest.
 */
/** Anatomy B (VH-704): a chain whose swap venue is NOT_YET
 *  (Abstract/Manta/opBNB — "Swap not available yet") may be
 *  picked explicitly, but must never be the DEFAULT or a
 *  restored saved pair: the form opened on Abstract ETH→LINK
 *  and could not swap at all. */
fun swapChainUsableByDefault(chainId: Long): Boolean =
    com.bawa.wallet.swap.SwapCataloguePolicy.venue(chainId) ==
        com.bawa.wallet.swap.SwapCataloguePolicy.Venue.EXECUTABLE

fun swapInitialFromAsset(preselected: AssetRow?, assets: List<AssetRow>): AssetRow? {
    // An explicit token-page preselection wins even on a
    // not-yet chain — the user asked for that token and the
    // picker states the venue honestly.
    if (preselected != null) return preselected
    // BH-005/101 + VH-704: default From is the highest-value
    // held asset ON A USABLE CHAIN, never zero-balance ETH
    // while another is held, and never dust on a chain that
    // cannot swap. With nothing held on a usable chain the
    // default is Ethereum's native asset (usable, catalogue
    // full), then any usable-chain asset.
    val usable = assets.filter { swapChainUsableByDefault(it.chain.chainId) }
    return usable
        .filter { it.rawBalance.signum() > 0 }
        .maxWithOrNull(
            compareBy<AssetRow> { it.usdValue ?: java.math.BigDecimal.ZERO }
                .thenBy { it.rawBalance },
        )
        ?: usable.firstOrNull {
            it.chain.chainId == Chain.ETHEREUM.chainId && it.contract == null
        }
        ?: usable.firstOrNull()
        ?: assets.firstOrNull()
}

/** Anatomy B (VH-706): flip preserves the typed amount and
 *  the pair (swapped). The quote still dies and the
 *  over-balance/shortfall gates re-evaluate against the new
 *  From asset, so a preserved amount can never ride a stale
 *  quote or skip the insufficient-balance blocker. */
fun swapEntryAfterFlip(
    entry: com.bawa.wallet.ui.AmountEntryState,
): com.bawa.wallet.ui.AmountEntryState = entry

/** BH-101: SOL/TON picker options from live holdings —
 *  native SOL (sentinel -2) + held SPL, native TON
 *  (sentinel -3). Catalogue rows merge in the picker sheet. */
fun nonEvmSwapOptions(
    entries: List<WalletViewModel.NonEvmUi>,
    splHoldings: List<com.bawa.wallet.nonevm.SplHolding>,
): List<PickerOption> = buildList {
    entries.firstOrNull { it.kind == "SOL" }?.let { sol ->
        add(
            PickerOption(
                key = SwapTokenKey(-2L, null),
                symbol = "SOL",
                name = "Solana",
                decimals = sol.decimals,
                verified = true,
                heldRaw = sol.balanceRaw,
                usdValue = sol.usdValue,
                source = com.bawa.wallet.swap.SwapCatalogueService.SOURCE_SOL,
            ),
        )
    }
    splHoldings.filter { it.account.rawAmount.signum() > 0 }.forEach { holding ->
        add(
            PickerOption(
                key = SwapTokenKey(-2L, holding.account.mint),
                symbol = holding.symbol,
                name = holding.name,
                decimals = holding.account.decimals,
                verified = holding.named,
                heldRaw = holding.account.rawAmount,
                usdValue = holding.usdValue,
                source = com.bawa.wallet.swap.SwapCatalogueService.SOURCE_SOL,
            ),
        )
    }
    entries.firstOrNull { it.kind == "TON" }?.let { ton ->
        add(
            PickerOption(
                key = SwapTokenKey(-3L, null),
                symbol = "TON",
                name = "TON",
                decimals = ton.decimals,
                verified = true,
                heldRaw = ton.balanceRaw,
                usdValue = ton.usdValue,
                source = com.bawa.wallet.swap.SwapCatalogueService.SOURCE_TON,
            ),
        )
    }
}

/**
 * DU-6 (§5.4) built the quote's one-line summary here —
 * `quoteSummaryLine(rateText, feeText)`: the rate line, plus
 * " · Fee <fee>" when a fee figure existed. BF4 stopped
 * rendering the line (the minimum + freshness are the
 * surface now; the rate and fee live in the details).
 * AUD-104: the dead function and its pin test are removed;
 * this note is the record of the DU-6 line, per the
 * re-audit's direction that the record live in prose, not
 * in production code.
 */

/**
 * G4: a broadcast swap, carried into the shared result screen —
 * the reviewed intent's match fields plus the display details.
 */
private data class SwapResultUi(
    val hash: String,
    val chain: Chain,
    val amountText: String,
    val recipientText: String,
    val feeText: String?,
    val expectedTo: String,
    val expectedValue: BigInteger,
    val expectedDataHex: String,
    val startedAtMillis: Long,
    // Wave3 two-leg result: non-null destination = cross-chain.
    val destinationName: String? = null,
    val destinationMinText: String? = null,
    val provider: String =
        com.bawa.wallet.swap.SwapQuote.SOURCE_LIFI,
)

/** G17: the inputs a held quote was fetched for. A re-quote
 *  whose inputs match the held quote's goes through the
 *  worse-quote diff gate; anything else replaces directly
 *  (in practice input changes invalidate the held quote at
 *  edit time, so the gate is exactly the re-quote path). */
private data class QuoteInputs(
    val fromKey: SwapTokenKey,
    val toKey: SwapTokenKey,
    val raw: BigInteger,
    val slippageFraction: Double,
)

/** G17: a worse replacement quote awaiting the user's decision.
 *  B5: [routes] is the ranked route list the replacement came
 *  from — accepting the diff installs it alongside the quote,
 *  so the route list on screen always matches the held quote. */
private data class PendingDiff(
    val newQuote: SwapQuote,
    val inputs: QuoteInputs,
    val diffs: List<QuoteFieldDiff>,
    val routes: List<SwapQuote> = emptyList(),
    val fetchedAtMillis: Long = 0L,
    val comparisons: List<com.bawa.wallet.swap.CrossQuote> =
        emptyList(),
    val failures: List<String> = emptyList(),
)

private enum class SwapSide { FROM, TO }

private fun AssetRow.swapKey(): SwapTokenKey = SwapTokenKey(chain.chainId, contract)

private fun AssetRow.toPickerOption(): PickerOption = PickerOption(
    key = swapKey(),
    symbol = symbol,
    // Batch 2: variant tag rides the display name; symbol
    // and key stay the exact member's (signing identity).
    name = name + (com.bawa.wallet.ui.AssetFamily.variantTagForEvm(
        chain.chainId, contract,
    )?.let { tag -> " · $tag" } ?: ""),
    decimals = decimals,
    // SA-06: let-binding instead of force-unwrap; a native
    // asset (no contract) stays verified.
    verified = contract?.let {
        TokenRegistry.find(chain.chainId, it) != null
    } ?: true,
    heldRaw = rawBalance,
    usdValue = usdValue,
)

/** The receive list for one chain: the native asset, every
 *  bundled-registry token, and any held token the registry
 *  does not carry (labelled unverified in the picker). */
private fun buildToOptions(forChain: Chain, assets: List<AssetRow>): List<PickerOption> {
    val held = assets.filter { it.chain.chainId == forChain.chainId }
    val out = mutableListOf<PickerOption>()
    val nativeHeld = held.firstOrNull { it.contract == null }
    out += PickerOption(
        key = SwapTokenKey(forChain.chainId, null),
        symbol = nativeHeld?.symbol ?: forChain.nativeSymbol,
        name = nativeHeld?.name ?: forChain.name,
        decimals = forChain.nativeDecimals,
        verified = true,
        heldRaw = nativeHeld?.rawBalance,
        usdValue = nativeHeld?.usdValue,
    )
    TokenRegistry.forChain(forChain.chainId).forEach { info ->
        val heldRow = held.firstOrNull { it.contract?.equals(info.contract, ignoreCase = true) == true }
        out += PickerOption(
            key = SwapTokenKey(forChain.chainId, info.contract),
            symbol = info.symbol,
            name = info.name + (com.bawa.wallet.ui.AssetFamily.variantTagForEvm(
                forChain.chainId, info.contract,
            )?.let { tag -> " · $tag" } ?: ""),
            decimals = info.decimals,
            verified = true,
            heldRaw = heldRow?.rawBalance,
            usdValue = heldRow?.usdValue,
        )
    }
    held.filter { row ->
        row.contract?.let {
            TokenRegistry.find(forChain.chainId, it) == null
        } ?: false
    }
        .forEach { row ->
            out += PickerOption(
                key = row.swapKey(),
                symbol = row.symbol,
                name = row.name,
                decimals = row.decimals,
                verified = false,
                heldRaw = row.rawBalance,
                usdValue = row.usdValue,
            )
        }
    return out
}

/** The shipped default receive token (first USDC in the
 *  registry, else the first registry token), as an option. */
private fun defaultToOption(
    forChain: Chain,
    assets: List<AssetRow>,
    exclude: SwapTokenKey?,
): PickerOption? =
    buildToOptions(forChain, assets)
        .filter { exclude == null || !it.key.sameToken(exclude) }
        .firstOrNull { it.key.contract != null && it.symbol.contains("USDC") }
        ?: buildToOptions(forChain, assets)
            .firstOrNull { exclude == null || !it.key.sameToken(exclude) }

private fun BigInteger.toPlainDecimalText(decimals: Int): String =
    java.math.BigDecimal(this).movePointLeft(decimals)
        .stripTrailingZeros().toPlainString()

@OptIn(
    ExperimentalLayoutApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)
@Composable
fun SwapScreen(
    vm: WalletViewModel,
    onBack: () -> Unit,
    preselectedAsset: AssetRow? = null,
    // QA2-007: true when AppRoot hosts this screen AS a tab
    // root — the root "← Back" is then not rendered: there
    // is no screen beneath a tab root to go back to.
    isTabRoot: Boolean = false,
    onReceiveAsset: (AssetRow?) -> Unit = {},
) {
    val assets by vm.assets.collectAsState()
    val nonEvmEntries by vm.nonEvm.collectAsState()
    val splHoldings by vm.splHoldings.collectAsState()
    val deviceTrustState by vm.deviceTrust.collectAsState()
    // G31: watch mode replaces this surface with the
    // explanatory state (the signing funnels refuse anyway).
    val watching by vm.watchAccount.collectAsState()
    // S2: display currency + rate (fallback-resolved by the VM).
    val fiatDisplay by vm.fiatDisplay.collectAsState()
    val scope = rememberCoroutineScope()
    // SA-01: derived/callback copy resolves through resources.
    val context = androidx.compose.ui.platform.LocalContext.current
    val app = vm.services()
    val haptics = rememberHapticPerformer()
    // DS-1: the flip motion reads the house animator scale
    // here, in composition — the AnimatedContent transition
    // specs below capture this value (a transition-spec
    // lambda cannot read a composition local itself).
    val animatorScale = com.bawa.wallet.ui.LocalAnimatorScale.current

    var fromAsset by remember(preselectedAsset) {
        mutableStateOf(swapInitialFromAsset(preselectedAsset, assets))
    }
    var chain by remember(preselectedAsset) { mutableStateOf(fromAsset?.chain ?: Chain.BASE) }
    var toOption by remember { mutableStateOf<PickerOption?>(null) }
    // DS-1: the flip's motion state — each flip turns the
    // flip icon another half-turn (the rotation accumulates,
    // so the icon always turns the same way, conveying the
    // exchange of sides) and the panels' selector faces
    // crossfade on the turn count's change.
    var flipTurns by remember { mutableStateOf(0) }
    // G16: the amount lives in the shared entry policy (the
    // G13 keypad + denomination toggle), not a text field.
    // BH-004: amount draft restored from in-memory VM
    // state after a lock; quote is never restored.
    var entry by androidx.compose.runtime.saveable.rememberSaveable(stateSaver = com.bawa.wallet.ui.AmountEntrySaver) {
        mutableStateOf(vm.preservedSwapAmount ?: AmountEntryState())
    }
    var quote by remember { mutableStateOf<SwapQuote?>(null) }
    // FINAL-TOUR-1 defect 8: when a quote lands, the quote
    // block grows below the fold and "Minimum received" sat
    // clipped at the bottom edge until a manual scroll (the
    // pinned Get-quote CTA also leaves). Bring the minimum
    // + freshness block fully into view on each new quote.
    val minReceivedBringIntoView = remember { BringIntoViewRequester() }
    LaunchedEffect(quote?.id) {
        if (quote != null) minReceivedBringIntoView.bringIntoView()
    }
    // B5 (R8): the ranked route list the held quote was
    // picked from — more than one entry only when LI.FI's
    // routes surface returned real alternatives.
    var routes by remember { mutableStateOf<List<SwapQuote>>(emptyList()) }
    // Mega cross-swap: Relay comparison quote for the same
    // pair/amount (net-of-gas, comparison-only — its
    // same-chain calldata embeds approvals the gate blocks,
    // so it is never selectable). Null until a manual
    // fetch answers; auto re-quotes never burn Relay's
    // throttled keyless quota.
    var relayComparison by remember {
        mutableStateOf<com.bawa.wallet.swap.CrossQuote?>(null)
    }
    // Executable-autoroutes: cross-chain comparison rows
    // (non-executable ranked quotes) + clean source
    // failure lines from the concurrent autoroute fetch.
    var crossComparisons by remember {
        mutableStateOf<List<com.bawa.wallet.swap.CrossQuote>>(emptyList())
    }
    var sourceFailures by remember {
        mutableStateOf<List<String>>(emptyList())
    }
    var ackEstimate by remember { mutableStateOf(false) }
    var quoteInputs by remember { mutableStateOf<QuoteInputs?>(null) }
    var pendingDiff by remember { mutableStateOf<PendingDiff?>(null) }
    // G17: once a worse re-quote has been presented (or kept
    // away from), the auto re-quote stays silent for the held
    // quote — otherwise dismissing the diff would re-present
    // it in a loop. Manual fetch and input changes re-arm it.
    var diffSuppressed by remember { mutableStateOf(false) }
    var slippage by remember { mutableStateOf<SlippagePolicy.Choice>(SlippagePolicy.Choice.Auto) }
    var showSlippage by remember { mutableStateOf(false) }
    // Spec 23 Dec Swap crop fix: keypad hidden at rest
    // (tap amount), form centres on tall viewports —
    // nothing cropped, no void slab.
    var showKeypad by remember { mutableStateOf(false) }
    var pickerSide by remember { mutableStateOf<SwapSide?>(null) }
    // BH-101: SOL/TON pick (or held default) opens the
    // existing Jupiter/STON.fi surface as a takeover.
    var nonEvmSwap by remember {
        mutableStateOf<WalletViewModel.NonEvmUi?>(null)
    }
    var userPickedFrom by remember { mutableStateOf(false) }
    var userPickedTo by remember { mutableStateOf(false) }
    // BH-114: selection survives rotation/recreation — the
    // amount entry was already saveable, the pair was not,
    // so a recreated screen re-defaulted and cleared it.
    var savedFromKey by androidx.compose.runtime.saveable
        .rememberSaveable { mutableStateOf(vm.preservedSwapFromKey) }
    var savedToKey by androidx.compose.runtime.saveable
        .rememberSaveable { mutableStateOf(vm.preservedSwapToKey) }
    LaunchedEffect(entry, savedFromKey, savedToKey) {
        vm.preservedSwapAmount = entry
        vm.preservedSwapFromKey = savedFromKey
        vm.preservedSwapToKey = savedToKey
    }
    var showBuy by remember { mutableStateOf(false) }
    var unverifiedSide by remember { mutableStateOf<SwapSide?>(null) }
    var unverifiedCandidate by remember { mutableStateOf<PickerOption?>(null) }
    var addressCandidate by remember { mutableStateOf<Pair<Chain, String>?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    // G4: a broadcast swap moves to the shared result screen.
    var result by remember { mutableStateOf<SwapResultUi?>(null) }
    var busy by remember { mutableStateOf(false) }
    var executing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // G16: the native pay asset's gas-aware maximum (Send's
    // figure), the base for its percentage shortcuts. Null
    // while unknown — the shortcuts stay disabled rather than
    // guessing a reserve (GPT-04 §1.1).
    var nativeMax by remember { mutableStateOf<BigInteger?>(null) }
    var nativeMaxFailed by remember { mutableStateOf(false) }
    // B17: first-use scam gate (once ever) + Defense calldata toggle.
    var gatePassed by remember { mutableStateOf(app.prefs.getBoolean(com.bawa.wallet.send.DefenseSettings.KEY_GATE_SWAP, false)) }
    val calldataOn = app.prefs.getBoolean(com.bawa.wallet.send.DefenseSettings.KEY_CALLDATA, true)
    // B15/B18: quote freshness (30 s state machine) + the user's
    // own price-impact ceiling from Settings.
    var quoteAtMillis by remember { mutableStateOf(0L) }
    // RETEST10H SA-33: the 1s ticker is a State object the
    // screen body never reads directly — freshness and the
    // countdown text are derived states, so the whole Swap
    // screen no longer recomposes every second while a
    // quote is held. Only the freshness pill leaf reads the
    // per-second text; the body recomposes when the
    // freshness STATE changes (fresh/buffer/expired).
    val nowMillisState = remember {
        mutableStateOf(System.currentTimeMillis())
    }
    var ackSevere by remember { mutableStateOf(false) }
    var requoteFailed by remember { mutableStateOf(false) }
    val ceilingPct = app.prefs.getInt(
        com.bawa.wallet.send.DefenseSettings.KEY_IMPACT_CEILING,
        com.bawa.wallet.send.DefenseSettings.DEFAULT_IMPACT_CEILING,
    )
    LaunchedEffect(quote) {
        if (quote != null) {
            // RETEST10H SA-12: quoteAtMillis is stamped at
            // fetch START in fetchQuote, not at UI receipt.
            ackSevere = false
            ackEstimate = false
            requoteFailed = false
            while (true) {
                nowMillisState.value = System.currentTimeMillis()
                kotlinx.coroutines.delay(1000)
            }
        }
    }
    val quoteState = androidx.compose.runtime.rememberUpdatedState(quote)
    val quoteAtState =
        androidx.compose.runtime.rememberUpdatedState(quoteAtMillis)
    val requoteFailedState =
        androidx.compose.runtime.rememberUpdatedState(requoteFailed)
    val freshness by remember {
        androidx.compose.runtime.derivedStateOf {
            if (quoteState.value == null) {
                com.bawa.wallet.swap.QuoteFreshness.State.FRESH
            } else {
                com.bawa.wallet.swap.QuoteFreshness.state(
                    nowMillisState.value - quoteAtState.value,
                )
            }
        }
    }
    // SA-33: per-second countdown text as a derived state
    // only the pill leaf reads (SwapFreshnessPillLive).
    val freshnessTextState = remember {
        androidx.compose.runtime.derivedStateOf {
            val left = if (quoteState.value == null) {
                0
            } else {
                com.bawa.wallet.swap.QuoteFreshness.secondsLeft(
                    nowMillisState.value - quoteAtState.value,
                )
            }
            when (freshness) {
                com.bawa.wallet.swap.QuoteFreshness.State.EXPIRED ->
                    if (requoteFailedState.value) {
                        context.getString(R.string.swap_quote_expired_requote_failed)
                    } else {
                        context.getString(R.string.swap_quote_expired_requoting)
                    }
                com.bawa.wallet.swap.QuoteFreshness.State.BUFFER ->
                    context.getString(R.string.swap_quote_expiring_seconds, left)
                else -> context.getString(
                    R.string.swap_quote_fresh_for, left.toString().padStart(2, '0'),
                )
            }
        }
    }
    val quoteExpired = freshness == com.bawa.wallet.swap.QuoteFreshness.State.EXPIRED

    // Late-arriving balances: adopt the default From / To once,
    // only while the user has not picked anything themselves.
    LaunchedEffect(assets, nonEvmEntries) {
        // BH-114: restore the saved pair before defaulting.
        val savedFrom = savedFromKey?.let { encoded ->
            val parts = encoded.split("|", limit = 2)
            val cid = parts.getOrNull(0)?.toLongOrNull()
            val contract = parts.getOrNull(1)?.takeIf { it.isNotEmpty() }
            assets.firstOrNull {
                it.chain.chainId == cid &&
                    (contract == null && it.contract == null ||
                        contract != null &&
                        it.contract.equals(contract, ignoreCase = true))
            }
        }
        // VH-704: a saved pair on a not-yet chain is not
        // restored as the default — it re-defaults to a
        // usable chain below. Explicit picks this session
        // (userPickedFrom) are never overridden.
        val usableSavedFrom = savedFrom?.takeIf {
            swapChainUsableByDefault(it.chain.chainId)
        }
        if (usableSavedFrom != null && fromAsset?.swapKey()
                ?.sameToken(usableSavedFrom.swapKey()) != true
        ) {
            fromAsset = usableSavedFrom
            chain = usableSavedFrom.chain
        } else if (fromAsset == null ||
            (!userPickedFrom && preselectedAsset == null &&
                fromAsset?.let { !swapChainUsableByDefault(it.chain.chainId) } == true) ||
            (!userPickedFrom && preselectedAsset == null &&
                entry.buffer(entry.authoritative).isEmpty())
        ) {
            swapInitialFromAsset(preselectedAsset, assets)?.let { picked ->
                if (fromAsset?.swapKey()?.sameToken(picked.swapKey()) != true) {
                    fromAsset = picked
                    chain = picked.chain
                }
            }
        }
        if (toOption == null || (!userPickedTo && preselectedAsset == null &&
                toOption?.let { !swapChainUsableByDefault(it.key.chainId) } == true)
        ) {
            val savedTo = savedToKey?.let { encoded ->
                val parts = encoded.split("|", limit = 2)
                val cid = parts.getOrNull(0)?.toLongOrNull()
                val contract = parts.getOrNull(1)?.takeIf { it.isNotEmpty() }
                if (cid == null) {
                    null
                } else {
                    buildToOptions(
                        Chain.ALL.firstOrNull { it.chainId == cid } ?: chain,
                        assets,
                    ).firstOrNull {
                        it.key.chainId == cid &&
                            (contract == null && it.key.contract == null ||
                                contract != null &&
                                it.key.contract.equals(contract, ignoreCase = true))
                    }
                }
            }
            // VH-704: saved destination on a not-yet chain
            // (Abstract LINK) does not restore either.
            toOption = savedTo?.takeIf { swapChainUsableByDefault(it.key.chainId) }
                ?: defaultToOption(chain, assets, fromAsset?.swapKey())
        }
        // BH-101: held SOL/TON with no EVM balance opens its
        // swap surface by default — never zero-ETH From.
        if (!userPickedFrom && preselectedAsset == null &&
            entry.buffer(entry.authoritative).isEmpty() &&
            assets.none { it.rawBalance.signum() > 0 }
        ) {
            val held = nonEvmEntries
                .filter {
                    (it.kind == "SOL" || it.kind == "TON") &&
                        it.balanceKnown && it.balanceRaw.signum() > 0
                }
                .maxByOrNull { it.usdValue ?: java.math.BigDecimal.ZERO }
            if (held != null && nonEvmSwap == null) {
                nonEvmSwap = held
                vm.preservedNonEvmSwapKey = vm.nonEvmDraftKey(held)
            }
        }
    }
    // BH-004 residual: restore the SOL/TON swap takeover
    // after a lock (in-memory key only; quote/review are
    // never restored). A deliberate Back/close clears
    // the key, so the EVM surface the user chose stands.
    LaunchedEffect(nonEvmEntries) {
        val key = vm.preservedNonEvmSwapKey
        if (key != null && nonEvmSwap == null) {
            nonEvmEntries.firstOrNull {
                (it.kind == "SOL" || it.kind == "TON") &&
                    vm.nonEvmDraftKey(it) == key
            }?.let { nonEvmSwap = it }
        }
    }
    LaunchedEffect(fromAsset?.swapKey(), toOption?.key) {
        fromAsset?.let {
            savedFromKey = "${it.chain.chainId}|${it.contract ?: ""}"
        }
        toOption?.let {
            savedToKey = "${it.key.chainId}|${it.key.contract ?: ""}"
        }
    }
    // The native maximum for the shortcut base, refreshed when
    // the pay asset (or its chain) changes.
    LaunchedEffect(fromAsset?.swapKey(), chain) {
        val from = fromAsset
        if (from != null && from.contract == null) {
            val owner = vm.address.value
            if (owner != null) {
                runCatching {
                    app.sendService.maxSendableNative(from.chain, owner, FeeTier.NORMAL)
                }.onSuccess { nativeMax = it; nativeMaxFailed = false }
                    .onFailure { nativeMax = null; nativeMaxFailed = true }
            }
        } else {
            nativeMax = null
            nativeMaxFailed = false
        }
    }

    LaunchedEffect(chain.chainId, toOption?.key?.chainId) {
        com.bawa.wallet.swap.SwapCatalogueService.init(context.filesDir)
        com.bawa.wallet.swap.SwapCatalogueService.prefetch(scope,
            listOf(chain.chainId, toOption?.key?.chainId ?: chain.chainId))
    }
    val fromOptions = remember(assets, nonEvmEntries, splHoldings) {
        assets.map { it.toPickerOption() } +
            nonEvmSwapOptions(nonEvmEntries, splHoldings)
    }
    // Wave3: receive side spans every built-in network —
    // picking a token on another network is the cross-chain
    // request. The picker already carries search + chain
    // filter chips; origin chain stays `chain` (from side).
    val toOptions = remember(assets, nonEvmEntries, splHoldings) {
        (Chain.BUILT_INS.flatMap { buildToOptions(it, assets) } +
            nonEvmSwapOptions(nonEvmEntries, splHoldings))
            .distinctBy { it.key.chainId to it.key.contract?.lowercase() }
    }
    val fromKey = fromAsset?.swapKey()
    val raw = fromAsset?.let {
        AmountEntryPolicy.submissionRaw(entry, it.decimals, it.usdPrice, fiatDisplay.rate)
    }
    val amountEntered = entry.buffer(entry.authoritative).isNotEmpty()
    val amountValid = raw != null && raw.signum() > 0
    // SA-06: snapshot the delegated state; no force-unwrap.
    val overBalance = raw != null &&
        fromAsset?.let { raw > it.rawBalance } == true

    /** Any change to what would be quoted invalidates the held
     *  quote immediately (GPT-04 §1.4) — a stale quote for a
     *  different pair or amount is never left on screen. */
    fun invalidateQuote() {
        quote = null
        routes = emptyList()
        relayComparison = null
        crossComparisons = emptyList()
        sourceFailures = emptyList()
        ackEstimate = false
        quoteInputs = null
        pendingDiff = null
        diffSuppressed = false
        ackSevere = false
        requoteFailed = false
    }

    /** The G17 diff lines between two quotes for the current
     *  pair, in the review's own formatting — shared by the
     *  re-quote gate in fetchQuote and the B5 route pick. */
    fun diffsBetween(old: SwapQuote, new: SwapQuote): List<QuoteFieldDiff> {
        val to = toOption ?: return emptyList()
        return QuoteDiffPolicy.diffs(
            old = old,
            new = new,
            formatAmount = { formatTokenAmount(it, to.decimals, to.symbol) },
            formatFee = {
                context.getString(R.string.swap_approx_amount, usdText(it, fiatDisplay))
            },
            formatImpact = { pct ->
                pct?.let {
                    it.setScale(1, java.math.RoundingMode.HALF_UP)
                        .toPlainString() + "%"
                } ?: "—"
            },
        )
    }

    /**
     * B5 (R8): picking a route from the list. The pick is a
     * quote replacement, so it follows the G17 discipline
     * via [com.bawa.wallet.swap.RouteSelectionPolicy]:
     * an equal or better route applies directly; a worse
     * route waits behind the diff card and only "Use new
     * quote" installs it. Picking the held route, or picking
     * while a diff is already pending, does nothing.
     */
    fun selectRoute(candidate: SwapQuote) {
        val held = quote ?: return
        val inputs = quoteInputs ?: return
        if (pendingDiff != null) return
        when (com.bawa.wallet.swap.RouteSelectionPolicy.decision(held, candidate)) {
            com.bawa.wallet.swap.RouteSelectionPolicy.Decision.DIRECT -> {
                quote = candidate
                ackEstimate = false
            }
            com.bawa.wallet.swap.RouteSelectionPolicy.Decision.REQUIRES_DIFF -> {
                pendingDiff = PendingDiff(
                    newQuote = candidate,
                    inputs = inputs,
                    diffs = diffsBetween(held, candidate),
                    routes = routes,
                )
                diffSuppressed = true
            }
        }
    }

    fun selectFrom(asset: AssetRow) {
        userPickedFrom = true
        fromAsset = asset
        chain = asset.chain
        // Wave3: a cross-chain destination survives an origin
        // change; only an exact token collision resets it.
        if (toOption?.key?.sameToken(asset.swapKey()) == true) {
            toOption = defaultToOption(asset.chain, assets, asset.swapKey())
        }
        // The typed amount was denominated in the old asset;
        // carrying its digits across would reinterpret them.
        entry = AmountEntryState()
        invalidateQuote()
    }

    fun selectTo(option: PickerOption) {
        // Wave3: destination selection never moves the origin
        // — a token on another network is a cross-chain
        // request, executed via LI.FI admitted bridges.
        toOption = option
        userPickedTo = true
        // The pay amount keeps its denomination (it is in From
        // units); only the quote is invalidated.
        invalidateQuote()
    }

    fun flip() {
        // BH-105: flip's universe is BOTH sides' options —
        // the picker lets an unheld/catalogue token sit on
        // either side, so flip must never delete it. An
        // unheld From reconstructs as a zero-balance row
        // (the picker's own unverified-path shape).
        val oldFrom = fromAsset
        val oldTo = toOption
        val fromKeys = (fromOptions.map { it.key } + toOptions.map { it.key } +
            listOfNotNull(fromKey, toOption?.key)).toSet()
        val toKeys = fromKeys
        val (newFromKey, newToKey) = SwapFlipPolicy.flip(fromKey, toOption?.key, fromKeys, toKeys)
        fromAsset = newFromKey?.let { key ->
            assets.firstOrNull { it.swapKey().sameToken(key) }
                ?: oldTo?.takeIf { it.key.sameToken(key) }?.let { opt ->
                    Chain.ALL.firstOrNull { it.chainId == key.chainId }
                        ?.let { optChain ->
                            AssetRow(
                                chain = optChain, token = null,
                                symbol = opt.symbol, name = opt.name,
                                contract = opt.key.contract,
                                rawBalance = java.math.BigInteger.ZERO,
                                decimals = opt.decimals,
                                usdPrice = null, usdValue = null,
                            )
                        }
                }
        }
        toOption = newToKey?.let { key ->
            toOptions.firstOrNull { it.key.sameToken(key) }
                ?: oldFrom?.takeIf { it.swapKey().sameToken(key) }
                    ?.toPickerOption()
                ?: buildToOptions(
                    Chain.ALL.firstOrNull { it.chainId == key.chainId } ?: chain, assets,
                ).firstOrNull { it.key.sameToken(key) }
        }
        userPickedFrom = true
        userPickedTo = true
        if (newFromKey != null) {
            chain = Chain.ALL.firstOrNull { it.chainId == newFromKey.chainId } ?: chain
        }
        // VH-706 (Bawa, anatomy B): flip preserves the
        // typed amount and the pair. The quote dies with the
        // flip and every gate (over-balance shortfall, CTA
        // blocker, fresh quote + review) re-evaluates against
        // the new From asset before anything can execute.
        entry = swapEntryAfterFlip(entry)
        invalidateQuote()
        // DS-1: the turn that carries the flip's motion (the
        // SEGMENT tick below is the shipped G7 feedback — the
        // motion adds no haptic row).
        flipTurns++
        haptics.perform(Haptics.Action.SEGMENT)
    }

    fun applyShortcut(percent: Int?) {
        val from = fromAsset ?: return
        val base = if (from.contract == null) nativeMax else from.rawBalance
        if (base == null) return
        val part = if (percent == null) {
            base
        } else {
            SwapShortcutPolicy.percentOf(base, percent)
        }
        entry = AmountEntryPolicy.setMax(entry, part.toPlainDecimalText(from.decimals))
        invalidateQuote()
    }

    // One fetch path for the manual button, the B18 auto re-quote
    // and the manual retry — same pair, same amount, same
    // validation. G17: a re-quote for unchanged inputs passes
    // through the worse-quote diff gate before it may replace
    // the held quote.
    fun fetchQuote(isRequote: Boolean) {
        if (busy) return // B5 double-submit guard
        val from = fromAsset ?: return
        val to = toOption ?: return
        busy = true; error = null; if (!isRequote) status = null
        val fetchStartedAt = System.currentTimeMillis()
        scope.launch {
            try {
                if (Chain.BUILT_INS.none { it.chainId == chain.chainId }) {
                    throw IllegalStateException("Swaps aren't available on custom networks.")
                }
                val rawAmount = raw ?: throw IllegalStateException("Enter a valid amount.")
                if (rawAmount.signum() <= 0) throw IllegalStateException("Enter a valid amount.")
                val owner = vm.address.value ?: throw IllegalStateException("Wallet locked.")
                val fraction = SlippagePolicy.effectiveFraction(slippage)
                // Wave3: cross-chain request, bound to what
                // the user picked; recipient is always owner.
                val crossRequest = if (to.key.chainId != chain.chainId) {
                    com.bawa.wallet.swap.CrossUserRequest(
                        fromChainId = chain.chainId,
                        toChainId = to.key.chainId,
                        fromToken = from.contract
                            ?: "0x0000000000000000000000000000000000000000",
                        toToken = to.key.contract
                            ?: "0x0000000000000000000000000000000000000000",
                        fromAmount = rawAmount,
                        recipient = owner,
                    )
                } else {
                    null
                }
                // B5 (R8) + CMP-02: the merged multi-source
                // fetch — LI.FI's routes and, on evidenced
                // chains, KyberSwap's, ranked net-of-gas.
                // One source failing never fails the fetch
                // while the other answered (LI.FI's keyless
                // 429 included); every route still passes
                // the same per-route gates below.
                var crossResult: com.bawa.wallet.swap
                    .CrossSwapQuotes.Result? = null
                val fetched = if (crossRequest != null) {
                    // Executable autoroutes: LI.FI admitted
                    // bridges + Relay sealed deposit + gas.zip
                    // native refuel, concurrent, failure-
                    // isolated, ranked net-of-gas. Best
                    // executable is first; route list selectable.
                    val result = com.bawa.wallet.swap
                        .CrossSwapQuotes.evm(
                            fromChainId = chain.chainId,
                            toChainId = to.key.chainId,
                            fromToken = crossRequest.fromToken,
                            toToken = crossRequest.toToken,
                            fromAmount = rawAmount,
                            fromAddress = owner,
                            fromNetwork = chain.name,
                            toNetwork = Chain.BUILT_INS.firstOrNull {
                                it.chainId == to.key.chainId
                            }?.name ?: chain.name,
                            fromSymbol = from.symbol,
                            toSymbol = to.symbol,
                            slippage = fraction,
                            topupGas = to.key.contract != null,
                            fromNativeUsdPrice = from.usdPrice,
                            fromAmountUsd = from.usdPrice?.let { price ->
                                java.math.BigDecimal(rawAmount)
                                    .movePointLeft(from.decimals)
                                    .multiply(price)
                            },
                        )
                    crossResult = result
                    result.executable
                } else {
                    com.bawa.wallet.swap.SwapRouteSources.getQuotes(
                        chainId = chain.chainId,
                        fromToken = from.contract ?: "0x0000000000000000000000000000000000000000",
                        toToken = to.key.contract ?: "0x0000000000000000000000000000000000000000",
                        fromAmount = rawAmount,
                        fromAddress = owner,
                        slippage = fraction,
                    )
                }
                // Every route is held to the single quote's
                // standard: the integrity match + contract
                // policy in validateQuote, and the calldata
                // check when toggled on. A route failing any
                // gate is dropped individually; if none
                // survive, the first failure speaks (the
                // shipped error surface).
                var firstFailure: Exception? = null
                val valid = fetched.filter { candidate ->
                    try {
                        if (crossRequest != null) {
                            // Full request-bound gate incl.
                            // calldata decode — not toggleable.
                            com.bawa.wallet.swap.CrossExecution
                                .validate(chain, candidate, crossRequest)
                        } else {
                            app.swapService.validateQuote(
                                candidate,
                                from.contract ?: "0x0000000000000000000000000000000000000000",
                                rawAmount,
                                to.key.contract ?: "0x0000000000000000000000000000000000000000",
                                chain.chainId,
                            )
                            // Defense System: the calldata check runs only when toggled on.
                            if (calldataOn) app.swapService.verifyCalldata(candidate, owner)
                        }
                        true
                    } catch (e: Exception) {
                        if (firstFailure == null) firstFailure = e
                        false
                    }
                }
                if (valid.isEmpty()) {
                    throw firstFailure ?: IllegalStateException("No route could be quoted.")
                }
                val q = valid.first()
                val inputs = QuoteInputs(from.swapKey(), to.key, rawAmount, fraction)
                val held = quote
                if (held != null && quoteInputs == inputs && QuoteDiffPolicy.isWorse(held, q)) {
                    pendingDiff = PendingDiff(
                        newQuote = q,
                        inputs = inputs,
                        diffs = diffsBetween(held, q),
                        routes = valid,
                        fetchedAtMillis = fetchStartedAt,
                        comparisons = crossResult?.ranked
                            ?.filter { !it.executable }
                            ?: emptyList(),
                        failures = crossResult?.failures
                            ?.values?.toList() ?: emptyList(),
                    )
                    diffSuppressed = true
                } else {
                    quote = q
                    quoteAtMillis = fetchStartedAt
                    routes = valid
                    quoteInputs = inputs
                    pendingDiff = null
                    diffSuppressed = false
                    crossComparisons = crossResult?.ranked
                        ?.filter { !it.executable } ?: emptyList()
                    sourceFailures = crossResult?.failures
                        ?.values?.toList() ?: emptyList()
                    if (!isRequote && crossRequest == null) {
                        // Mega: Relay price check beside the
                        // executable routes. Failure (429
                        // throttle included) is silent — the
                        // executable offer stands alone.
                        relayComparison = null
                        scope.launch {
                            val comparison = runCatching {
                                com.bawa.wallet.swap.RelayClient.getQuote(
                                    com.bawa.wallet.swap.RelayClient.QuoteRequest(
                                        user = owner,
                                        originChainId = chain.chainId,
                                        destinationChainId = to.key.chainId,
                                        originCurrency = com.bawa.wallet.swap
                                            .CrossSwapQuotes.relayCurrency(
                                                from.contract
                                                    ?: "0x0000000000000000000000000000000000000000",
                                            ),
                                        destinationCurrency = com.bawa.wallet.swap
                                            .CrossSwapQuotes.relayCurrency(
                                                to.key.contract
                                                    ?: "0x0000000000000000000000000000000000000000",
                                            ),
                                        amount = rawAmount,
                                        recipient = owner,
                                        fromNetwork = chain.name,
                                        toNetwork = Chain.BUILT_INS.firstOrNull {
                                            it.chainId == to.key.chainId
                                        }?.name ?: chain.name,
                                        fromSymbol = from.symbol,
                                        toSymbol = to.symbol,
                                    ),
                                ).cross
                            }.getOrNull()
                            // Stale guard: a pair/amount change
                            // (invalidateQuote) or a newer quote
                            // must not inherit this comparison.
                            if (quoteInputs == inputs) {
                                relayComparison = comparison
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                if (isRequote) {
                    // Keep the stale quote on screen, visibly expired.
                    requoteFailed = true
                } else {
                    // F-03 / QA-002 family: a quote fetch is a
                    // preparation failure — the classified prepare
                    // line speaks, raw route/RPC text to the log.
                    android.util.Log.w("Swap", "quote fetch failed: ${e.javaClass.simpleName}")
                    error = com.bawa.wallet.send.SendErrorPresentation.prepareLine(
                        e.message, chain.nativeSymbol,
                    ).resolve(context)
                }
            } finally {
                busy = false
            }
        }
    }

    // B18 auto re-quote: an expired quote re-quotes itself; a
    // failed attempt stops the loop and offers a manual retry.
    // G17: a presented/kept diff also stops it (see diffSuppressed).
    LaunchedEffect(quoteExpired, busy) {
        if (quoteExpired && !busy && !requoteFailed && gatePassed &&
            pendingDiff == null && !diffSuppressed
        ) {
            fetchQuote(isRequote = true)
        }
    }

    // G4 (verification fix, 3 Dec 2026): the result screen is a
    // full-screen takeover, as in Send — TxResultContent owns a
    // verticalScroll and must never nest inside this screen's
    // scrolling form column (infinite-height crash).
    result?.let { r ->
        val lifiStatuses by vm.lifiSwapStatuses.collectAsState()
        TxResultScreen(
            vm = vm,
            chain = r.chain,
            hash = r.hash,
            amountLabel = stringResource(R.string.swap_intended_amount),
            amountText = r.amountText,
            recipientLabel = stringResource(R.string.swap_to_your_wallet),
            recipientText = r.recipientText,
            feeText = r.feeText,
            expectedTo = r.expectedTo,
            expectedValue = r.expectedValue,
            expectedDataHex = r.expectedDataHex,
            startedAtMillis = r.startedAtMillis,
            onDone = onBack,
            // GP-B (§3.12): the proven-failed retry clears the
            // result back to this screen's form — its state
            // (assets, amount) sits above the takeover, so the
            // draft survives; re-review fetches a fresh quote
            // and prepares fresh, never reusing a signed payload.
            onRetry = { result = null },
            onConfirmed = { vm.refreshAll() },
            swapStatusText = lifiStatuses[r.hash.lowercase()]?.label(),
            crossDestinationName = r.destinationName,
            crossMinText = r.destinationMinText,
            crossStatus = lifiStatuses[r.hash.lowercase()],
            crossProvider = r.provider,
        )
        return
    }

    // BH-101: SOL/TON swap takeover (Jupiter/STON.fi surface,
    // its own gates/review/swipe unchanged).
    val swapNonEvm = nonEvmSwap
    if (swapNonEvm != null && gatePassed && watching == null) {
        Column(
            modifier = Modifier.fillMaxSize()
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        ) {
            HouseBigTitleHeader(
                title = stringResource(R.string.nav_swap),
                onBack = {
                    nonEvmSwap = null
                    vm.preservedNonEvmSwapKey = null
                    userPickedFrom = true
                },
            )
            Column(
                modifier = Modifier.weight(1f)
                    .verticalScroll(rememberScrollState()),
            ) {
                if (swapNonEvm.kind == "SOL") {
                    SolanaSwapSection(vm, swapNonEvm) {
                        nonEvmSwap = null
                        vm.preservedNonEvmSwapKey = null
                        userPickedFrom = true
                    }
                } else {
                    TonSwapSection(vm, swapNonEvm) {
                        nonEvmSwap = null
                        vm.preservedNonEvmSwapKey = null
                        userPickedFrom = true
                    }
                }
            }
        }
        return
    }

    // B3: pinned CTA above the nav (Get quote pre-quote;
    // Confirm+swipe stay together in the quote card).
    Column(
        modifier = Modifier.fillMaxSize()
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm).imePadding(),
    ) {
    Column(
        modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
        // Centre only where content provably fits (tall
        // viewport, normal font, no quote, keypad hidden);
        // scroll+Center would clip the top otherwise.
        verticalArrangement = if (
            !showKeypad && quote == null &&
            androidx.compose.ui.platform.LocalConfiguration.current
                .screenHeightDp > 700 &&
            androidx.compose.ui.platform.LocalDensity.current.fontScale < 1.3f
        ) {
            Arrangement.Center
        } else {
            Arrangement.Top
        },
    ) {
        // QA2-007: no back affordance at a tab root.
        HouseBigTitleHeader(
            title = stringResource(R.string.nav_swap),
            onBack = if (!isTabRoot) onBack else null,
        )
        // BF4: the Routes-by-LI.FI header subtitle is gone —
        // a presentation label, not a fact the review needs:
        // the quote's own route and tool lines render in the
        // quote details, and LI.FI stays named where it is
        // operative (the LI.FI Diamond spender label, its
        // own error text on a failed quote).
        // R2 (gap #4): with no quote held the error is the
        // No-quote state block below; with a quote held
        // (execute failure) it stays at the top, beside
        // the quote it belongs to.
        if (quote != null) {
            error?.takeIf { amountEntered || it != "Enter a valid amount." }
                ?.let {
                    Text(
                        it,
                        color = MaterialTheme.colorScheme.error,
                        // D5 a11y: execute errors announce.
                        modifier = Modifier.semantics {
                            liveRegion =
                                androidx.compose.ui.semantics.LiveRegionMode.Assertive
                        },
                    )
                }
        }
        status?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                // D5 a11y: progress status announces politely.
                modifier = Modifier.semantics {
                    liveRegion =
                        androidx.compose.ui.semantics.LiveRegionMode.Polite
                },
            )
        }

        // G31: the watch-only explanatory state — before the
        // scam gate, because this account cannot swap at all.
        val watchedAccount = watching
        if (watchedAccount != null) {
            Spacer(Modifier.height(Spacing.md))
            WatchOnlyNoticeContent(watchedAccount.name)
            return@Column
        }

        if (!gatePassed) {
            // B17 first-use scam gate: no way past except the checkbox.
            ScamGateContent(
                surface = "swap",
                onConfirm = {
                    app.prefs.edit().putBoolean(com.bawa.wallet.send.DefenseSettings.KEY_GATE_SWAP, true).apply()
                    gatePassed = true
                },
            )
            return@Column
        }

        // (A broadcast swap's result screen is a full-screen
        // takeover rendered above this column — see the hoisted
        // block before the Column.)

        // ---- YOU PAY panel (G16 / W1) ----
        Spacer(Modifier.height(Spacing.sm))
        SwapPanel {
            Row(Modifier.fillMaxWidth().heightIn(min = SizeTokens.TouchTarget),
                verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.swap_from),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(Spacing.sm))
                TokenIcon(chain.nativeSymbol, chain.chainId, null, iconSize = SizeTokens.ChainDiscSmall)
                Spacer(Modifier.width(Spacing.xs))
                Text(chain.name, style = MaterialTheme.typography.titleMedium,
                    maxLines = 1, softWrap = false)
                Icon(AppIcons.ChevronDownOutline, contentDescription = null, // chain name text beside it
                    modifier = Modifier.size(SizeTokens.GlyphSmall))
                Spacer(Modifier.weight(1f))
                Text(fromAsset?.balanceText ?: "",
                    style = MaterialTheme.typography.bodyMedium.asFigures(),
                    color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
                Spacer(Modifier.width(Spacing.sm))
                // REDO C2 Buy pill From-only, honest sheet (A6 3.3c)
                Surface(shape = MaterialTheme.shapes.extraLarge,
                    color = com.bawa.wallet.ui.theme.swapBuyGround(),
                    modifier = Modifier.heightIn(min = SizeTokens.TouchTarget)
                        .clickable(role = androidx.compose.ui.semantics.Role.Button){ showBuy = true }
                        .semantics(mergeDescendants = true) {}
                        .testTag("swap-buy-pill")) {
                    Box(Modifier.heightIn(min = SizeTokens.BuyPillHeight)
                        .padding(horizontal = Spacing.md), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.swap_buy),
                            style = MaterialTheme.typography.labelLarge,
                            color = com.bawa.wallet.ui.theme.swapBuyText())
                    }
                }
            }
            val from = fromAsset
            val (heroText, heroSecondary) = if (from != null) {
                amountDisplayTexts(
                    state = entry,
                    decimals = from.decimals,
                    usdPrice = from.usdPrice,
                    fxRate = fiatDisplay.rate,
                    symbol = from.symbol,
                    fiatFormat = { usdText(it, fiatDisplay) },
                    fiatExactFormat = {
                        com.bawa.wallet.ui.FiatMoney.formatAmount(
                            it, fiatDisplay.currency, java.math.BigDecimal.ONE,
                        )
                    },
                )
            } else {
                "" to null
            }
            SwapAmountRow(amount = {
                // The selector already identifies the token, but fiat entry needs its own unit.
                val fiatUnit = if (entry.mode == AmountMode.FIAT) fiatDisplay.currency.code else ""
                val payUnit = fiatUnit.ifEmpty { from?.symbol.orEmpty() }
                val payDescription = if (payUnit.isEmpty()) {
                    stringResource(R.string.swap_you_pay_amount, heroText.ifEmpty { "0" })
                } else {
                    stringResource(
                        R.string.swap_you_pay_amount_unit, heroText.ifEmpty { "0" }, payUnit,
                    )
                }
                MoneyFigure(
                    swapAmount = true,
                    textAlign = TextAlign.End,
                    figure = heroText.ifEmpty { "0" },
                    unit = fiatUnit,
                    muted = heroText.isEmpty(),
                    modifier = Modifier.testTag("swap-amount-hero")
                        .clickable(role = androidx.compose.ui.semantics.Role.Button) {
                            showKeypad = !showKeypad
                        }
                        .semantics {
                        contentDescription = payDescription
                        liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite
                    },
                )
            }) {
                AnimatedContent(
                    targetState = SwapSelectorFace(
                        symbol = fromAsset?.symbol ?: "?",
                        chainId = fromAsset?.chain?.chainId ?: chain.chainId,
                        contract = fromAsset?.contract,
                        title = fromAsset?.symbol ?: stringResource(R.string.swap_select_source_asset),
                        subtitle = fromAsset?.chain?.name ?: "",
                    ),
                    transitionSpec = { com.bawa.wallet.ui.Motion.crossfade(animatorScale) },
                ) { face ->
                    SwapSelectorRow(
                        symbol = face.symbol,
                        chainId = face.chainId,
                        contract = face.contract,
                        title = face.title,
                        subtitle = face.subtitle,
                        tag = "swap-from-selector",
                    ) { pickerSide = SwapSide.FROM }
                }
            }
            // BH-107 + VH-706: ONE reserved line — fiat,
            // shortfall and no-price compete for the same
            // slot (shortfall, the safety line, wins), so
            // entering an amount or flipping can never grow
            // the card and shift the To card/chips below.
            Box(
                modifier = Modifier.fillMaxWidth()
                    .heightIn(min = SizeTokens.TouchTarget / 2),
                contentAlignment = Alignment.CenterStart,
            ) {
            when {
                // SA-06: raw/from are local vals, so the null
                // checks smart-cast; overBalance alone relied
                // on state read earlier in the composition.
                overBalance && raw != null && from != null -> Text(
                    com.bawa.wallet.ui.MoneyScreensPolicy.shortfallLine(
                        raw, from.rawBalance, from.decimals, from.symbol,
                    ) ?: stringResource(R.string.swap_not_enough_symbol, from.symbol),
                    // Wave14: shortfall warning body strength.
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 1,
                    modifier = Modifier.testTag("swap-over-balance")
                        .semantics {
                            liveRegion =
                                androidx.compose.ui.semantics.LiveRegionMode.Polite
                        },
                )
                from != null && from.usdPrice == null -> Text(
                    stringResource(R.string.keypad_no_price),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
                heroSecondary != null -> Text(
                    // Wave14: fiat equivalent figure full ink.
                    heroSecondary,
                    style = MaterialTheme.typography.bodyMedium.asFigures(),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Start,
                    maxLines = 1,
                )
            }
            }
        }

        // ---- Flip (G16 / W3, §3.8 guardrails) ----
        // DS-1: the icon turns a half-turn per flip, on the
        // content tier — the motion conveys the exchange of
        // sides (OJO motion-system: a state change's motion
        // must say what changed). Reduced motion snaps it.
        val flipRotation by animateFloatAsState(
            targetValue = flipTurns * 180f,
            animationSpec = tween(
                durationMillis = com.bawa.wallet.ui.Motion.effectiveMs(
                    com.bawa.wallet.ui.Motion.CONTENT_MS, animatorScale,
                ),
                easing = com.bawa.wallet.ui.Motion.EnterEasing,
            ),
        )
        // B1: the flip disc straddles the panel seam (24dp slot,
        // 48dp disc) instead of adding a full row between panels.
        Box(
            modifier = Modifier.fillMaxWidth()
                .height(Spacing.lg)
                .zIndex(1f),
            contentAlignment = Alignment.Center,
        ) {
            // Anatomy: white flip pill on the seam.
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                border = androidx.compose.foundation.BorderStroke(
                    com.bawa.wallet.ui.theme.SizeTokens.Hairline, MaterialTheme.colorScheme.outlineVariant,
                ),
                shadowElevation = com.bawa.wallet.ui.theme.SizeTokens.RingStroke,
                modifier = Modifier
                    .requiredSize(com.bawa.wallet.ui.theme.SizeTokens.SwapFlip)
                    .clickable(
                        enabled = fromAsset != null || toOption != null,
                        role = androidx.compose.ui.semantics.Role.Button,
                    ) { flip() }
                    .testTag("swap-flip"),
            ) {
                // B1 loop 2: centred glyph (padding clipped it blank).
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        AppIcons.SwapOutline,
                        contentDescription = stringResource(R.string.swap_switch_tokens),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .size(com.bawa.wallet.ui.theme.SizeTokens.IconGlyph)
                            .graphicsLayer { rotationZ = flipRotation },
                    )
                }
            }
        }

        // ---- YOU RECEIVE panel (G16 / W1) ----
        SwapPanel {
            Row(Modifier.fillMaxWidth().heightIn(min = SizeTokens.TouchTarget),
                verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.swap_to),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(Spacing.sm))
                val toChain = Chain.ALL.firstOrNull { it.chainId == (toOption?.key?.chainId ?: chain.chainId) } ?: chain
                TokenIcon(toChain.nativeSymbol, toChain.chainId, null, iconSize = SizeTokens.ChainDiscSmall)
                Spacer(Modifier.width(Spacing.xs))
                Text(toChain.name, style = MaterialTheme.typography.titleMedium,
                    maxLines = 1, softWrap = false)
                Icon(AppIcons.ChevronDownOutline, contentDescription = null, // chain name text beside it
                    modifier = Modifier.size(SizeTokens.GlyphSmall))
                Spacer(Modifier.weight(1f))
                Text(toOption?.let { opt -> opt.heldRaw?.let { formatTokenAmount(it, opt.decimals, opt.symbol) } } ?: "",
                    style = MaterialTheme.typography.bodyMedium.asFigures(), maxLines = 1)
            }
            // UI2-6 (AUD-101): the figure renders through
            // SwapReceiveFigurePolicy — an EXPIRED quote lends
            // the panel no figure (the no-figure mark), so the
            // stale amount is never read as current up here.
            SwapAmountRow(amount = {
                SwapReceiveFigure(
                    // SA-06: a quote with no destination
                    // selected lends no figure, never crashes.
                    formattedFigure = quote?.let { held ->
                        toOption?.let { to ->
                            formatTokenAmount(held.toAmount, to.decimals, to.symbol)
                                .substringBeforeLast(' ')
                        }
                    },
                    freshness = freshness,
                )
            }) {
                AnimatedContent(
                    targetState = SwapSelectorFace(
                        symbol = toOption?.symbol ?: "?",
                        chainId = toOption?.key?.chainId ?: chain.chainId,
                        contract = toOption?.key?.contract,
                        title = toOption?.symbol ?: stringResource(R.string.swap_select_destination_token),
                        subtitle = toOption?.let { opt ->
                            Chain.ALL.firstOrNull { it.chainId == opt.key.chainId }?.name
                        } ?: "",
                    ),
                    transitionSpec = { com.bawa.wallet.ui.Motion.crossfade(animatorScale) },
                ) { face ->
                    SwapSelectorRow(
                        symbol = face.symbol,
                        chainId = face.chainId,
                        contract = face.contract,
                        title = face.title,
                        subtitle = face.subtitle,
                        tag = "swap-to-selector",
                    ) { pickerSide = SwapSide.TO }
                }
            }
            quote?.toAmountUsd?.let { usd ->
                Text(
                    stringResource(R.string.swap_approx_amount, usdText(usd, fiatDisplay)),
                    style = MaterialTheme.typography.bodyMedium.asFigures(),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Start,
                    maxLines = 1,
                )
            }
        }

        // ---- Shortcut row (G16 / W1): 25 / 50 / 75 / MAX / unit ----
        Spacer(Modifier.height(Spacing.sm))
        // RETEST10H VA-22: shortcuts need a spendable balance;
        // MAX is filled only when the amount IS the max.
        val shortcutBase = fromAsset?.let {
            if (it.contract == null) nativeMax else it.rawBalance
        }
        val shortcutsEnabled = fromAsset != null &&
            (shortcutBase?.signum() ?: 0) > 0
        val fiatTarget = entry.mode == AmountMode.TOKEN
        val toggleLabel = if (fiatTarget) fiatDisplay.currency.code else (fromAsset?.symbol ?: "")
        SwapShortcuts(toggleLabel) {
            listOf(25, 50, 75).forEach { pct ->
                ShortcutCell(
                    label = stringResource(R.string.swap_percent, pct),
                    enabled = shortcutsEnabled,
                    tag = "swap-shortcut-$pct",
                    modifier = Modifier.weight(1f),
                ) { applyShortcut(pct) }
            }
            ShortcutCell(
                label = stringResource(R.string.swap_max),
                enabled = shortcutsEnabled,
                tag = "swap-shortcut-max",
                modifier = Modifier.weight(1f),
                filled = raw != null && shortcutBase != null &&
                    raw == shortcutBase && raw.signum() > 0,
            ) { applyShortcut(null) }
            ShortcutCell(
                label = toggleLabel,
                enabled = fromAsset?.let {
                    !fiatTarget || it.usdPrice != null
                } ?: false,
                tag = "swap-denom-toggle",
                modifier = Modifier.weight(1f),
            ) {
                entry = AmountEntryPolicy.toggle(
                    entry,
                    if (fiatTarget) AmountMode.FIAT else AmountMode.TOKEN,
                )
            }
        }
        if (fromAsset?.contract == null && fromAsset != null && nativeMaxFailed) {
            Text(
                stringResource(R.string.swap_shortcuts_off_fee_unread),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = Spacing.xs),
            )
        }

        // R2 (gap #4): quote-fetch failure with nothing held
        // is a state with a recovery, not a red line at the
        // top. Distinct from empty (CTA names the step) and
        // loading (skeleton below).
        if (quote == null && error != null && !busy) {
            Spacer(Modifier.height(Spacing.md))
            HouseStateBlock(
                compact = true,
                heading = stringResource(R.string.swap_no_quote),
                detail = error,
                actionLabel = if (fromAsset != null && toOption != null &&
                    amountValid && !overBalance
                ) {
                    stringResource(R.string.common_try_again)
                } else {
                    null
                },
                actionTestTag = "swap-quote-retry",
                onAction = { diffSuppressed = false; fetchQuote(isRequote = false) },
                modifier = Modifier.testTag("swap-no-quote"),
            )
        }
        // R2: scroll-end breathing room — the tolerance row
        // was clipped by the pinned CTA at rest (R1 note);
        // the end spacer gives the scroll the range to lift
        // it fully clear.
        Spacer(Modifier.height(Spacing.md)) // round 3: keys absorb void

        // V7: while a quote is being fetched and none is on
        // screen yet, the quote block's shape fills the space
        // it will occupy — the form doesn't jump when the quote
        // lands. The kit's shared decision reads the raw flags
        // exactly: busy fetching, no quote held, no error shown.
        if (SkeletonPolicy.shouldShowSkeleton(
                loading = busy,
                hasData = quote != null,
                failed = error != null,
            )
        ) {
            Spacer(Modifier.height(Spacing.md))
            SkeletonQuoteBlock()
        }

        quote?.let { q ->
            // SA-06: the quote can outlive a cleared
            // selection; render nothing rather than crash
            // on the review card.
            val from = fromAsset ?: return@let
            val to = toOption ?: return@let
            val impactPct = com.bawa.wallet.swap.SwapService.priceImpactPercent(q.fromAmountUsd, q.toAmountUsd, q.extraReceivedUsd)
            val impactLevel = com.bawa.wallet.swap.SwapService.impactLevel(impactPct)
            Spacer(Modifier.height(Spacing.md))
            val minReceivedText = formatTokenAmount(q.toAmountMin, to.decimals, to.symbol)
            val receiveText = stringResource(
                R.string.swap_you_receive_approx,
                formatTokenAmount(q.toAmount, to.decimals, to.symbol),
            )
            val rateText = run {
                    val fromUnits = java.math.BigDecimal(q.fromAmount)
                        .divide(java.math.BigDecimal.TEN.pow(from.decimals))
                    val toUnits = java.math.BigDecimal(q.toAmount)
                        .divide(java.math.BigDecimal.TEN.pow(to.decimals))
                    val rate = if (fromUnits.signum() == 0) java.math.BigDecimal.ZERO
                    else toUnits.divide(fromUnits, 6, java.math.RoundingMode.DOWN).stripTrailingZeros()
                    stringResource(
                        R.string.swap_rate_line, from.symbol, rate.toPlainString(), to.symbol,
                    )
            }
            // CMP-02 disclosure: the aggregator that
            // produced this quote is named in the review,
            // whichever source won the ranking.
            val sourceText = when (q.source) {
                com.bawa.wallet.swap.SwapQuote.SOURCE_KYBER -> "KyberSwap"
                com.bawa.wallet.swap.SwapQuote.SOURCE_RELAY -> "Relay"
                com.bawa.wallet.swap.SwapQuote.SOURCE_GASZIP -> "gas.zip"
                else -> "LI.FI"
            }
            val toolText = stringResource(
                R.string.swap_route_source_target,
                q.toolDisplayName.ifEmpty { q.tool }, sourceText, q.txTo.take(12),
            )
            // Batch 3 (minor12h item 3): the route path is
            // trading hops only — LI.FI's protocol fee step
            // is a fee, never a hop (RouteDisplayPolicy).
            // Venue names sanitised like all remote strings.
            val routePolicy = com.bawa.wallet.swap.RouteDisplayPolicy
            val routeText = routePolicy.sheetPath(q.routeSteps)?.let {
                com.bawa.wallet.ui.TokenText.sanitize(it)
            }
            val routeViaLine = routePolicy.viaLine(q.routeSteps)?.let {
                com.bawa.wallet.ui.TokenText.sanitize(it)
            }
            val routeTokenPath = routePolicy.tokenPath(q.routeSteps)?.let {
                com.bawa.wallet.ui.TokenText.sanitize(it)
            } ?: (from.symbol + " → " + to.symbol)
            val routeHopCount = routePolicy.hopCountText(q.routeSteps)
            // BUGFIX B1 (WB-22): the integrator-fee line is
            // always stated — charged, none, or not stated —
            // after LI.FI's own fee lines.
            val feeIncludedLabel = stringResource(R.string.swap_fee_included_in_quote)
            val feePaidOnTopLabel = stringResource(R.string.swap_fee_paid_on_top)
            val feeLines = q.feeCosts.map { fc ->
                    val amountPart = if (fc.amount != null && fc.tokenSymbol != null && fc.tokenDecimals != null) {
                        formatTokenAmount(fc.amount, fc.tokenDecimals, fc.tokenSymbol)
                    } else {
                        null
                    }
                    val usdPart = fc.amountUsd?.let {
                        context.getString(R.string.swap_approx_amount, usdText(it, fiatDisplay))
                    }
                    val pctPart = fc.percentage?.let {
                        " (" + it.multiply(java.math.BigDecimal(100)).stripTrailingZeros().toPlainString() + "%)"
                    } ?: ""
                    val netting = if (fc.included) feeIncludedLabel else feePaidOnTopLabel
                    listOfNotNull(fc.name + pctPart, amountPart, usdPart).joinToString(" · ") + " · " + netting
            } + com.bawa.wallet.swap.IntegratorFeePolicy.line(q.feeCosts) { fc ->
                if (fc.integratorFeeAmount != null && fc.tokenSymbol != null && fc.tokenDecimals != null) {
                    formatTokenAmount(fc.integratorFeeAmount, fc.tokenDecimals, fc.tokenSymbol)
                } else {
                    null
                }
            }
            val ceilingText = if (impactLevel != com.bawa.wallet.swap.ImpactLevel.FORBIDDEN &&
                    com.bawa.wallet.swap.SwapService.exceedsUserCeiling(impactPct, ceilingPct) && impactPct != null
                ) {
                    stringResource(
                        R.string.swap_price_impact_above_ceiling,
                        impactPct.setScale(1, java.math.RoundingMode.HALF_UP).toPlainString(),
                        ceilingPct,
                    )
                } else {
                    null
            }
            // Net-of-gas (CMP-02): the same figure the
            // ranking used — output minus gas minus on-top
            // fees. Unknown inputs label the net unknown;
            // a partial figure is never dressed as a total.
            val netValueUsd = com.bawa.wallet.swap.NetOfGasRanking.netValueUsd(q)
            val netText = when {
                    netValueUsd != null && q.gasCostUsd != null ->
                        stringResource(
                            R.string.swap_net_after_fee,
                            usdText(netValueUsd, fiatDisplay),
                            usdText(q.gasCostUsd, fiatDisplay),
                        )
                    q.toAmountUsd != null ->
                        stringResource(
                            R.string.swap_you_receive_net_unknown,
                            usdText(q.toAmountUsd, fiatDisplay),
                        )
                    else -> null
            }
            val impactText = if (impactLevel != com.bawa.wallet.swap.ImpactLevel.NONE && impactPct != null) {
                    val lost = (q.fromAmountUsd ?: java.math.BigDecimal.ZERO) - (q.toAmountUsd ?: java.math.BigDecimal.ZERO)
                    val pctText = impactPct.setScale(1, java.math.RoundingMode.HALF_UP).toPlainString()
                    if (impactLevel == com.bawa.wallet.swap.ImpactLevel.FORBIDDEN) {
                        stringResource(R.string.swap_price_impact_blocked, pctText)
                    } else {
                        stringResource(
                            R.string.swap_price_impact_lose, pctText, usdText(lost, fiatDisplay),
                        )
                    }
                } else {
                    null
            }
            // SA-06: snapshot both USD figures so the null
            // checks smart-cast into percentText.
            val gasCostUsd = q.gasCostUsd
            val fromAmountUsd = q.fromAmountUsd
            val feeShareText = if (com.bawa.wallet.send.FeeShare.warns(gasCostUsd, fromAmountUsd) &&
                    gasCostUsd != null && fromAmountUsd != null
                ) {
                    stringResource(
                        R.string.swap_high_network_fees,
                        com.bawa.wallet.send.FeeShare.percentText(gasCostUsd, fromAmountUsd),
                    )
                } else {
                    null
            }
            val defenseText = stringResource(
                if (calldataOn) {
                    R.string.swap_defense_calldata_on
                } else {
                    R.string.swap_defense_calldata_off
                },
            )
            val approvalText = if (from.contract != null) {
                    val spender = q.approvalAddress
                    // B18: name the spender from the bundled policy —
                    // an unnamed spender cannot reach this card (the
                    // policy refuses it in validateQuote first).
                    val knownName = com.bawa.wallet.swap.SpenderPolicy.nameFor(chain.chainId, spender)
                    val label = when {
                        spender == null -> stringResource(R.string.swap_unknown_spender)
                        knownName != null ->
                            stringResource(R.string.swap_known_spender, knownName)
                        else -> com.bawa.wallet.ui.AddressFormat.preview(spender)
                    }
                    stringResource(
                        R.string.swap_approval_exact_never_unlimited,
                        label,
                        formatTokenAmount(q.fromAmount, from.decimals, from.symbol),
                    )
                } else {
                    null
            }
            // SA-33: freshnessTextState (derived, per-second)
            // is read only by the pill leaf below.
            val severeAck = ackSevere
            val onSevereAck: (Boolean) -> Unit = { ackSevere = it }
            val slippageText = SlippagePolicy.reviewText(slippage)
            // DU-6 (§5.4): the gate banners stay on the surface,
            // frozen (SwapQuoteBanners, in the card's order).
            // BF4: the surface below them is the minimum +
            // freshness; every other row is verbatim in the
            // Details expander.
            // AUD-003: LI.FI omitted the USD values → the impact
            // is UNKNOWN and the quote is not confirmable. The
            // banner joins the gate banners on the surface
            // (never folded, no override — a fresh quote is the
            // remedy), exactly like the FORBIDDEN block.
            val impactUnknownText = if (
                com.bawa.wallet.swap.ImpactPolicy.isUnknown(impactPct)
            ) {
                stringResource(com.bawa.wallet.swap.ImpactPolicy.UNKNOWN_BANNER_RES)
            } else {
                null
            }
            val showBanners = ceilingText != null || feeShareText != null ||
                impactUnknownText != null || q.estimateOnly ||
                (impactText != null && impactLevel != com.bawa.wallet.swap.ImpactLevel.NONE)
            if (showBanners) {
                Spacer(Modifier.height(Spacing.md))
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    SwapQuoteBanners(
                        impactText = impactText,
                        impactLevel = impactLevel,
                        ceilingText = ceilingText,
                        feeShareText = feeShareText,
                        severeAck = severeAck,
                        onSevereAck = onSevereAck,
                        impactUnknownText = impactUnknownText,
                        estimateOnly = q.estimateOnly,
                        estimateAck = ackEstimate,
                        onEstimateAck = { ackEstimate = it },
                    )
                }
            }
            Spacer(Modifier.height(Spacing.md))
            // MK-2 (teardown move 7): the from→to visual for
            // the held quote — the two assets' medallions and
            // the arrow. Visual only; every figure below is
            // unchanged (attestation in the MK branch files).
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                TokenIconWithBadge(from.symbol, chain.chainId, from.contract)
                Spacer(Modifier.width(Spacing.md))
                FromToArrow()
                Spacer(Modifier.width(Spacing.md))
                TokenIconWithBadge(to.symbol, to.key.chainId, to.key.contract)
            }
            Spacer(Modifier.height(Spacing.xs))
            // BF4: the quote's surface is the minimum-received
            // block + the freshness status line (the receive
            // figure itself is the panel's headline above).
            // The DU-6 summary line is retired: its rate and
            // fee figures are the details' own rate and net
            // lines, verbatim, in the expander below — nothing
            // is stated twice anymore.
            Column(
                modifier = Modifier
                    .bringIntoViewRequester(minReceivedBringIntoView)
                    .testTag("swap-min-received-block"),
            ) {
                SwapQuoteMinReceived(minReceivedText, estimateOnly = q.estimateOnly)
                Spacer(Modifier.height(Spacing.sm))
                SwapFreshnessPillLive(freshnessTextState)
            }
            // Batch 3 (minor12h item 3): the route on the
            // SURFACE — path + venues/hops/splits, no tap
            // needed. Unknown venues name the aggregator
            // alone; nothing is invented.
            Spacer(Modifier.height(Spacing.sm))
            Column(
                modifier = Modifier.fillMaxWidth().testTag("swap-route-surface"),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                HouseInfoRow(
                    stringResource(R.string.swap_route_label),
                    if (q.toChainId != q.fromChainId) {
                        stringResource(
                            R.string.swap_route_cross,
                            routeTokenPath, chain.name,
                            Chain.BUILT_INS.firstOrNull {
                                it.chainId == q.toChainId
                            }?.name ?: q.toChainId.toString(),
                        )
                    } else {
                        stringResource(
                            R.string.swap_route_on_chain,
                            routeTokenPath, chain.name,
                        )
                    },
                )
                // Wave3 destination review: destination
                // network + minimum, recipient (always you),
                // bridge tool + ETA, single-route/refund
                // wording — on the surface, never folded.
                if (q.toChainId != q.fromChainId) {
                    val destName = Chain.BUILT_INS.firstOrNull {
                        it.chainId == q.toChainId
                    }?.name ?: q.toChainId.toString()
                    HouseInfoRow(
                        stringResource(R.string.swap_destination_label),
                        stringResource(
                            if (q.estimateOnly) {
                                R.string.swap_destination_estimate_value
                            } else {
                                R.string.swap_destination_value
                            },
                            minReceivedText, destName,
                        ),
                    )
                    HouseInfoRow(
                        stringResource(R.string.swap_recipient_label),
                        stringResource(
                            R.string.swap_recipient_you,
                            vm.address.value?.let {
                                it.take(6) + "…" + it.takeLast(4)
                            } ?: "",
                        ),
                    )
                    HouseInfoRow(
                        stringResource(R.string.swap_bridge_label),
                        q.executionDurationSec?.let { secs ->
                            stringResource(
                                R.string.swap_bridge_value,
                                q.toolDisplayName.ifEmpty { q.tool },
                                if (secs < 90) "${secs}s" else "${(secs + 59) / 60} min",
                            )
                        } ?: q.toolDisplayName.ifEmpty { q.tool },
                    )
                    Text(
                        stringResource(R.string.swap_cross_note),
                        // Wave14: delivery/refund disclosure body strength.
                        style = MaterialTheme.typography.bodyMedium,
                        // Integration2 OSV: delivery/refund
                        // disclosure is safety copy, house ink.
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("swap-cross-note"),
                    )
                }
                HouseInfoRow(
                    stringResource(R.string.swap_via_label),
                    when {
                        routeViaLine != null -> listOfNotNull(
                            routeViaLine,
                            if (q.source == com.bawa.wallet.swap.SwapQuote.SOURCE_KYBER) {
                                null
                            } else {
                                "(" + sourceText + ")"
                            },
                            routeHopCount?.let { "· $it" },
                        ).joinToString(" ")
                        q.toolDisplayName.isNotBlank() ->
                            com.bawa.wallet.ui.TokenText.sanitize(
                                q.toolDisplayName,
                            ) + " (" + sourceText + ")"
                        else -> stringResource(
                            R.string.swap_route_not_stated, sourceText,
                        )
                    },
                )
            }
            // R2 (gap #9): one Fees & route sheet — network,
            // provider, impact, tolerance, route named in
            // one place, "Free" called out, nothing
            // invented (MoneyScreensPolicy.feeTaxonomyRows).
            // The Details expander below keeps every figure
            // verbatim; this is the taxonomy summary.
            var showFees by remember(q.id) { mutableStateOf(false) }
            Spacer(Modifier.height(Spacing.sm))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().heightIn(min = com.bawa.wallet.ui.theme.SizeTokens.TouchTarget)
                    .clickable(role = androidx.compose.ui.semantics.Role.Button) {
                        showFees = true
                    }
                    .semantics(mergeDescendants = true) {}
                    .testTag("swap-fees-route")
                    .padding(horizontal = Spacing.xs),
            ) {
                Text(stringResource(R.string.swap_fees_and_route), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.weight(1f))
                Text(
                    when {
                        q.gasCostUsd != null &&
                            q.gasCostUsd.signum() == 0 -> stringResource(R.string.swap_free)
                        q.gasCostUsd != null -> stringResource(
                            R.string.swap_approx_amount, usdText(q.gasCostUsd, fiatDisplay),
                        )
                        else -> stringResource(R.string.swap_not_stated)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Icon(
                    AppIcons.ChevronDownOutline,
                    contentDescription = null, // D5: merged row
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (showFees) {
                HouseSheet(onDismissRequest = { showFees = false }) {
                    Column(
                        modifier = Modifier.fillMaxWidth()
                            .houseSheetPadding()
                            .testTag("swap-fees-sheet"),
                        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        HouseSheetTitle(
                            stringResource(R.string.swap_fees_and_route),
                        )
                        com.bawa.wallet.ui.MoneyScreensPolicy.feeTaxonomyRows(
                            networkFeeUsdText = q.gasCostUsd?.let {
                                usdText(it, fiatDisplay)
                            },
                            networkFeeIsZero = q.gasCostUsd != null &&
                                q.gasCostUsd.signum() == 0,
                            providerLines = feeLines,
                            impactText = impactPct?.let {
                                it.setScale(2, java.math.RoundingMode.HALF_UP)
                                    .stripTrailingZeros().toPlainString() + "%"
                            },
                            toleranceText = SlippagePolicy.label(slippage),
                            routeText = routeText ?: toolText,
                            minReceivedText = minReceivedText,
                            hopRows = routePolicy.hops(q.routeSteps)
                                .mapIndexedNotNull { index, hop ->
                                    val venue = com.bawa.wallet.ui
                                        .TokenText.sanitize(
                                            routePolicy.prettyVenue(
                                                hop.toolName.ifBlank { hop.toolKey },
                                            ),
                                        )
                                    val fromPart = if (hop.fromAmount != null &&
                                        hop.fromDecimals != null &&
                                        hop.fromSymbol != null
                                    ) {
                                        formatTokenAmount(
                                            hop.fromAmount, hop.fromDecimals,
                                            com.bawa.wallet.ui.TokenText
                                                .sanitize(hop.fromSymbol),
                                        )
                                    } else {
                                        null
                                    }
                                    val toPart = if (hop.toAmount != null &&
                                        hop.toDecimals != null &&
                                        hop.toSymbol != null
                                    ) {
                                        formatTokenAmount(
                                            hop.toAmount, hop.toDecimals,
                                            com.bawa.wallet.ui.TokenText
                                                .sanitize(hop.toSymbol),
                                        )
                                    } else {
                                        null
                                    }
                                    val amounts = if (fromPart != null && toPart != null) {
                                        "$fromPart → $toPart"
                                    } else {
                                        null
                                    }
                                    val pool = hop.poolAddress?.let {
                                        "Pool " + com.bawa.wallet.ui
                                            .AddressFormat.preview(it)
                                    }
                                    val share = hop.percent?.let {
                                        routePolicy.percentText(it)
                                    }
                                    val value = listOfNotNull(amounts, share, pool)
                                        .joinToString(" · ")
                                    if (value.isEmpty() &&
                                        routePolicy.hops(q.routeSteps).size <= 1
                                    ) {
                                        null
                                    } else {
                                        com.bawa.wallet.ui.MoneyScreensPolicy
                                            .FeeRow(
                                                "Hop ${index + 1} · $venue",
                                                value.ifEmpty { venue },
                                            )
                                    }
                                },
                            networkFeeDetail = listOfNotNull(
                                q.gasCosts.firstOrNull {
                                    it.type.equals("APPROVE", true)
                                }?.amountUsd?.let {
                                    "incl. approval ≈ " + usdText(it, fiatDisplay)
                                },
                                q.l1FeeUsd?.let {
                                    "incl. L1 fee ≈ " + usdText(it, fiatDisplay)
                                },
                                q.gasCosts.firstNotNullOfOrNull { g ->
                                    val amount = g.amount
                                    val symbol = g.tokenSymbol
                                    val decimals = g.tokenDecimals
                                    if (amount != null && symbol != null &&
                                        decimals != null
                                    ) {
                                        formatTokenAmount(
                                            amount, decimals,
                                            com.bawa.wallet.ui.TokenText
                                                .sanitize(symbol),
                                        )
                                    } else {
                                        null
                                    }
                                },
                            ).joinToString(" · ").ifEmpty { null },
                            rateText = rateText,
                            sourceText = toolText,
                            estTimeText = q.executionDurationSec?.let { "≈ ${it}s" },
                        ).forEach { row ->
                            Row(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    row.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    row.value,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1.4f),
                                )
                            }
                        }
                        Spacer(Modifier.height(Spacing.sm))
                    }
                }
            }
            // B5 (R8): the route list — every executable route
            // for this pair, best first (R9 ranking). Title-only
            // rows: the tool's name, the receive figure; the
            // held route is highlighted. Picking a worse route
            // goes through the G17 diff card (selectRoute).
            if (routes.size > 1) {
                Spacer(Modifier.height(Spacing.md))
                HouseSectionLabel(stringResource(R.string.swap_routes))
                Spacer(Modifier.height(Spacing.sm))
                Column(
                    modifier = Modifier.testTag("swap-routes"),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    // Net-of-gas labelling: "Best" belongs
                    // only to the highest KNOWN net; an
                    // unknown-net route says so and is never
                    // crowned, wherever it sits in the list.
                    val bestRouteId =
                        com.bawa.wallet.swap.NetOfGasRanking.best(routes)?.id
                    routes.forEachIndexed { index, route ->
                        val routeNet =
                            com.bawa.wallet.swap.NetOfGasRanking.netValueUsd(route)
                        SwapRouteRow(
                            toolName = route.toolDisplayName.ifEmpty { route.tool },
                            viaText = routePolicy.viaLine(route.routeSteps)?.let {
                                com.bawa.wallet.ui.TokenText.sanitize(it)
                            },
                            receiveText = formatTokenAmount(route.toAmount, to.decimals, to.symbol),
                            usdText = when {
                                routeNet != null -> stringResource(
                                    R.string.swap_route_net, usdText(routeNet, fiatDisplay),
                                )
                                route.toAmountUsd != null -> stringResource(
                                    R.string.swap_route_net_unknown_amount,
                                    usdText(route.toAmountUsd, fiatDisplay),
                                )
                                else -> stringResource(R.string.swap_net_unknown)
                            },
                            best = route.id == bestRouteId,
                            selected = route.id == q.id,
                            tag = "swap-route-row-$index",
                        ) { selectRoute(route) }
                    }
                }
            }
            // Mega: the Relay comparison line — net figure
            // beside the executable routes, labelled
            // comparison-only, never a selectable row and
            // never crowned Best.
            relayComparison?.netValueUsd()?.let { relayNet ->
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    stringResource(
                        R.string.swap_relay_comparison,
                        usdText(relayNet, fiatDisplay),
                    ),
                    // Wave16: relay money figure full ink.
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("swap-relay-comparison"),
                )
            }
            crossComparisons.forEach { comparison ->
                comparison.netValueUsd()?.let { net ->
                    Spacer(Modifier.height(Spacing.sm))
                    Text(
                        stringResource(
                            R.string.swap_comparison_line,
                            comparison.source.displayName,
                            usdText(net, fiatDisplay),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag(
                            "swap-comparison-" +
                                comparison.source.name.lowercase(),
                        ),
                    )
                }
            }
            sourceFailures.forEach { failure ->
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    stringResource(R.string.swap_source_unavailable, failure),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("swap-source-failure"),
                )
            }
            HouseDetailsExpander(testTag = "swap-quote-details") {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    SwapQuoteReceiveLine(receiveText)
                    SwapQuoteDetails(
                        minReceivedText = minReceivedText,
                        rateText = rateText,
                        toolText = toolText,
                        routeText = routeText,
                        feeLines = feeLines,
                        netText = netText,
                        approvalText = approvalText,
                        slippageText = slippageText,
                        defenseText = defenseText,
                        // SA-33: freshness renders only in the
                        // pill leaf; details excludes it here.
                        freshnessText = "",
                        includeMinReceived = false,
                        includeFreshness = false,
                    )
                }
            }
            // G17: a worse replacement waits for an explicit
            // decision; the held quote above stays the only
            // confirmable one, and Confirm is disabled meanwhile.
            pendingDiff?.let { pending ->
                Spacer(Modifier.height(Spacing.md))
                QuoteDiffCard(
                    diffs = pending.diffs,
                    onAccept = {
                        quote = pending.newQuote
                        if (pending.fetchedAtMillis > 0L) {
                            quoteAtMillis = pending.fetchedAtMillis
                        }
                        // B5: the accepted quote's route list
                        // comes with it (a re-quote's fresh
                        // list; a route pick's own list).
                        if (pending.routes.isNotEmpty()) routes = pending.routes
                        if (pending.fetchedAtMillis > 0L) {
                            crossComparisons = pending.comparisons
                            sourceFailures = pending.failures
                            ackEstimate = false
                        }
                        quoteInputs = pending.inputs
                        pendingDiff = null
                        diffSuppressed = false
                    },
                    onKeep = { pendingDiff = null },
                )
            }
        }
    }
    // BH-108: Confirm/swipe/retry PINNED below the scroll
    // column — never buried under Route/Via/Fees, and an
    // expired quote's Retry is in thumb reach, not a scroll
    // hunt. Enablement/action are the shipped ones, moved.
    if (gatePassed && watching == null) {
        quote?.let { q ->
            val from = fromAsset
            val to = toOption
            if (from != null && to != null) {
                val impactPct = com.bawa.wallet.swap.SwapService
                    .priceImpactPercent(q.fromAmountUsd, q.toAmountUsd, q.extraReceivedUsd)
                val impactLevel = com.bawa.wallet.swap.SwapService
                    .impactLevel(impactPct)
                if (quoteExpired) {
                    SwapFreshnessPillLive(freshnessTextState)
                    Spacer(Modifier.height(Spacing.sm))
                }
            Spacer(Modifier.height(Spacing.md))
            // S6-2: the device-trust signing banner — the swap
            // review is this quote card, so the banner stands
            // directly above the confirm controls; the BLOCK
            // verdict itself is enforced by the signing funnel.
            com.bawa.wallet.ui.DeviceTrustPolicy.signingBannerText(deviceTrustState)?.let { banner ->
                DeviceTrustBanner(
                    banner,
                    deviceTrustState.verdict == com.bawa.wallet.ui.DeviceTrustVerdict.BLOCK_SIGNING,
                )
                Spacer(Modifier.height(Spacing.md))
            }
            // VU6: the tap CTA and the swipe track read ONE
            // enablement value and run ONE action — the swipe
            // is armed in exactly the states where Confirm is
            // enabled (fresh quote, no held diff, impact allowed
            // and within the user's ceiling, severe acked).
            val confirmEnabled = !executing && !overBalance &&
                freshness == com.bawa.wallet.swap.QuoteFreshness.State.FRESH &&
                pendingDiff == null &&
                impactLevel != com.bawa.wallet.swap.ImpactLevel.FORBIDDEN &&
                // AUD-003: UNKNOWN impact fails closed — an
                // unmeasurable quote is never confirmable.
                !com.bawa.wallet.swap.ImpactPolicy.confirmBlocked(impactPct) &&
                !com.bawa.wallet.swap.SwapService.exceedsUserCeiling(impactPct, ceilingPct) &&
                (impactLevel != com.bawa.wallet.swap.ImpactLevel.SEVERE || ackSevere) &&
                (!q.estimateOnly || ackEstimate)
            val executeSwap: () -> Unit = execute@{
                if (executing) return@execute // B5 double-submit guard
                executing = true; error = null
                scope.launch {
                    try {
                        // PR-8: the step-up gate, on the
                        // quote's own from-side fiat figure
                        // (the §2.5 pairing figure the journal
                        // uses). One gate for the whole
                        // execution — the approval it may send
                        // first is part of this signing, not a
                        // second one. A throw raises the
                        // AppRoot challenge and signs nothing.
                        vm.requireStepUp(
                            "swap",
                            q.fromAmountUsd?.let {
                                com.bawa.wallet.ui.StepUpValue.Priced(it)
                            } ?: com.bawa.wallet.ui.StepUpValue.Unpriceable,
                        )
                        val owner = vm.address.value ?: throw IllegalStateException("Wallet locked.")
                        // Wave3: rebuild the user request from
                        // the held inputs; executor revalidates
                        // quote+calldata against it before
                        // approval and again before the swap.
                        val crossRequest = if (q.toChainId != q.fromChainId) {
                            com.bawa.wallet.swap.CrossUserRequest(
                                fromChainId = chain.chainId,
                                toChainId = to.key.chainId,
                                fromToken = from.contract
                                    ?: "0x0000000000000000000000000000000000000000",
                                toToken = to.key.contract
                                    ?: "0x0000000000000000000000000000000000000000",
                                fromAmount = q.fromAmount,
                                recipient = owner,
                            )
                        } else {
                            null
                        }
                        val approval = app.swapService.approvalIntentIfNeeded(
                            chain, q, owner, crossRequest = crossRequest,
                        )
                        if (approval != null) {
                            status = context.getString(R.string.swap_approving_exact_amount)
                            val approveHash = app.swapService.executeIntent(chain, approval, vm.currentSigner())
                            app.swapService.awaitConfirmation(chain, approveHash)
                        }
                        status = context.getString(R.string.swap_swapping)
                        val intent = app.swapService.swapIntent(
                            chain, q, owner, verify = calldataOn,
                            crossRequest = crossRequest,
                        )
                        val hash = app.swapService.executeIntent(chain, intent, vm.currentSigner())
                        vm.notePendingHash(chain.chainId, hash)
                        // RECHECK F3 (CORE-050/146): LI.FI status
                        // polling starts at broadcast; the result
                        // screen and Activity read the same flow.
                        // LI.FI status polling is LI.FI's
                        // alone — a KyberSwap broadcast is
                        // tracked by its receipt, never by
                        // asking LI.FI about a hash it never
                        // routed.
                        if (q.source != com.bawa.wallet.swap.SwapQuote.SOURCE_KYBER) {
                            vm.noteLifiSwap(
                                chain.chainId, hash, q.tool,
                                toChainId = q.toChainId,
                                toToken = q.toToken,
                                toAmountMin = q.toAmountMin,
                                recipient = owner,
                                provider = q.source,
                                providerRef = q.providerRef ?: "",
                            )
                        }
                        // G30 journal (§7.2): the broadcast swap —
                        // both legs from the quote's one from-side
                        // fiat figure (§2.5 pairing identity).
                        vm.recordJournalSwap(from, to, q.fromAmount, q.toAmount, q.fromAmountUsd, hash)
                        haptics.perform(Haptics.Action.BROADCAST)
                        // G4: the result screen takes it
                        // from the broadcast — it polls the
                        // receipt and the reviewed-payment
                        // match itself; "Swap complete" as a
                        // status string is retired.
                        status = null
                        result = SwapResultUi(
                            hash = hash,
                            chain = chain,
                            amountText = formatTokenAmount(q.fromAmount, from.decimals, from.symbol),
                            recipientText = owner,
                            feeText = q.gasCostUsd?.let {
                                context.getString(
                                    R.string.swap_approx_amount, usdText(it, fiatDisplay),
                                )
                            },
                            expectedTo = intent.to,
                            expectedValue = intent.value,
                            expectedDataHex = Hex.bytesToHex(intent.data),
                            startedAtMillis = System.currentTimeMillis(),
                            destinationName = if (crossRequest != null) {
                                Chain.BUILT_INS.firstOrNull {
                                    it.chainId == q.toChainId
                                }?.name
                            } else {
                                null
                            },
                            destinationMinText = if (crossRequest != null) {
                                if (q.estimateOnly) {
                                    "≈ " + formatTokenAmount(
                                        q.toAmount, to.decimals, to.symbol,
                                    ) + " estimate"
                                } else {
                                    formatTokenAmount(
                                        q.toAmountMin, to.decimals, to.symbol,
                                    ) + " minimum"
                                }
                            } else {
                                null
                            },
                            provider = q.source,
                        )
                    } catch (e: Exception) {
                        if (e is SendBlockedException) {
                            haptics.perform(Haptics.Action.BLOCKED)
                        }
                        // F-03 / QA-002 family: the execute leg's
                        // classified broadcast line — raw node text
                        // to the log; wallet-authored refusals
                        // (SendBlockedException) pass through the
                        // classifier verbatim, as on Send.
                        android.util.Log.w("Swap", "swap execute failed: ${e.javaClass.simpleName}")
                        error = com.bawa.wallet.send.SendErrorPresentation.broadcastLine(
                            e.message, chain.nativeSymbol,
                        ).resolve(context)
                        status = null
                    } finally {
                        executing = false
                    }
                }
            }
            // B18: Confirm is live only while the quote is FRESH —
            // the 3 s buffer and the expired state both disable it.
            // G17: a pending worse-quote diff disables it too.
            HousePrimaryButton(
                label = stringResource(R.string.swap_confirm_swap),
                enabled = confirmEnabled,
                working = executing,
                onClick = {
                    // G7: click at the press; the double-tick
                    // belongs to the broadcast inside executeSwap.
                    haptics.perform(Haptics.Action.CONFIRM_PRESS)
                    executeSwap()
                },
            )
            Spacer(Modifier.height(Spacing.sm))
            SwipeToConfirm(
                label = if (executing) {
                    stringResource(R.string.swap_working)
                } else {
                    stringResource(R.string.swap_swipe_to_confirm_swap)
                },
                armed = confirmEnabled,
                onDragStart = { haptics.perform(Haptics.Action.CONFIRM_PRESS) },
                onConfirm = executeSwap,
                testTagPrefix = "swap-swipe-confirm",
            )
            if (requoteFailed || quoteExpired) {
                HouseSecondaryButton(
                    label = stringResource(R.string.swap_retry_quote),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { requoteFailed = false; fetchQuote(isRequote = true) },
                )
            }
            HouseSecondaryButton(label = stringResource(R.string.swap_new_quote), modifier = Modifier.fillMaxWidth(), onClick = { invalidateQuote() })
            }
        }
    }
    if (quote == null && gatePassed && watching == null) {
        // R1 (gap #5): the blocker is the button's own
        // BH-106/308/401/403/802: slippage + keypad PINNED
        // above the CTA — slippage can never clip to a 1px
        // sliver at the fold, and the full keypad is visible
        // at 320/360dp, font 2.0 and landscape.
        // Makeover round 2: tolerance is details — after the
        // amount entry, not between panels and keypad.
        // B3: price-movement tolerance is a details row under
        // the panels, plain words, 48dp — not jargon in the panel.
        Spacer(Modifier.height(Spacing.sm))
        // B1: tolerance as a tonal chip row (rate/fee/
        // tolerance facts read as chips, not loose text).
        // Anatomy loop 3: price-move is a flat row,
        // not another grey slab competing with CTA.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            // Anatomy B (W7b G8): slippage reservation is
            // exactly the 48dp touch floor in every state —
            // reserved, never clipped, never a taller slab
            // eating the keypad/chips space.
            modifier = Modifier.fillMaxWidth().heightIn(min = SizeTokens.TouchTarget)
                .clickable(role = androidx.compose.ui.semantics.Role.Button) {
                    showSlippage = true
                }
                .semantics(mergeDescendants = true) {}
                .testTag("swap-slippage-row")
                .padding(horizontal = Spacing.xs),
        ) {
            Text(stringResource(R.string.swap_slippage), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(Spacing.sm))
            Text(
                SlippagePolicy.label(slippage),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(Spacing.xs))
            Icon(
                AppIcons.ChevronDownOutline,
                contentDescription = null, // D5: merged tolerance row
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }


        // ---- Keypad (shared G13 component, on tap) ----
        if (showKeypad) {
        Spacer(Modifier.height(Spacing.sm))
        WalletKeypad(
            onDigit = { entry = AmountEntryPolicy.pressDigit(entry, it); invalidateQuote() },
            onDot = { entry = AmountEntryPolicy.pressDot(entry); invalidateQuote() },
            onBackspace = { entry = AmountEntryPolicy.backspace(entry); invalidateQuote() },
        )
        }

        if (busy) {
            // BH-508: a quote fetch in flight says so where
            // the tap happened — never a dead-looking CTA.
            Text(
                stringResource(R.string.swap_getting_quote),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("swap-getting-quote")
                    .semantics {
                        liveRegion =
                            androidx.compose.ui.semantics.LiveRegionMode.Polite
                    },
            )
            Spacer(Modifier.height(Spacing.xs))
        }

        // label — no reason line above a grey button.
        HousePrimaryButton(
            label = stringResource(R.string.swap_get_quote),
            blockerLabel = com.bawa.wallet.ui.MoneyScreensPolicy.swapCtaLabel(
                hasFrom = fromAsset != null,
                hasTo = toOption != null,
                amountValid = amountValid,
                overBalance = overBalance,
            ),
            enabled = !busy && fromAsset != null && toOption != null && amountValid,
            working = busy,
            containerColor = com.bawa.wallet.ui.theme.swapContinueColor(),
            contentColor = androidx.compose.ui.graphics.Color.White,
            testTag = "swap-get-quote-cta",
            onClick = { diffSuppressed = false; fetchQuote(isRequote = false) },
        )
    }
    }


    // Sheets extracted (dex register limit: SwapScreen
    // VerifyError v256) — behaviour unchanged.
    SwapSheets(
        showBuy = showBuy, onShowBuy = { showBuy = it },
        assets = assets, fromAsset = fromAsset, chain = chain,
        watching = watching, onReceiveAsset = onReceiveAsset,
        selectFrom = ::selectFrom, selectTo = ::selectTo,
        pickerSide = pickerSide, onPickerSide = { pickerSide = it },
        toOption = toOption, toOptions = toOptions,
        fromOptions = fromOptions, fromKey = fromKey,
        app = app, nonEvmEntries = nonEvmEntries,
        onUserPickedFrom = { userPickedFrom = it },
        onNonEvmSwap = {
            nonEvmSwap = it
            vm.preservedNonEvmSwapKey =
                it?.let { entry -> vm.nonEvmDraftKey(entry) }
        },
        unverifiedCandidate = unverifiedCandidate,
        onUnverifiedCandidate = { unverifiedCandidate = it },
        unverifiedSide = unverifiedSide,
        onUnverifiedSide = { unverifiedSide = it },
        addressCandidate = addressCandidate,
        onAddressCandidate = { addressCandidate = it },
        showSlippage = showSlippage,
        onShowSlippage = { showSlippage = it },
        slippage = slippage, onSlippage = { slippage = it },
        invalidateQuote = ::invalidateQuote,
        scope = scope, onBusy = { busy = it },
        onError = { error = it }, context = context,
    )
}

/**
 * Swap sheets (buy / picker / unverified / slippage),
 * extracted from SwapScreen after a dex VerifyError
 * (register v256) on device — same state, same gates.
 */
@Suppress("LongParameterList", "LongMethod")
@Composable
private fun SwapSheets(
    showBuy: Boolean, onShowBuy: (Boolean) -> Unit,
    assets: List<AssetRow>, fromAsset: AssetRow?, chain: Chain,
    watching: Any?, onReceiveAsset: (AssetRow?) -> Unit,
    selectFrom: (AssetRow) -> Unit, selectTo: (PickerOption) -> Unit,
    pickerSide: SwapSide?, onPickerSide: (SwapSide?) -> Unit,
    toOption: PickerOption?, toOptions: List<PickerOption>,
    fromOptions: List<PickerOption>, fromKey: SwapTokenKey?,
    app: com.bawa.wallet.WalletApplication,
    nonEvmEntries: List<WalletViewModel.NonEvmUi>,
    onUserPickedFrom: (Boolean) -> Unit,
    onNonEvmSwap: (WalletViewModel.NonEvmUi?) -> Unit,
    unverifiedCandidate: PickerOption?,
    onUnverifiedCandidate: (PickerOption?) -> Unit,
    unverifiedSide: SwapSide?,
    onUnverifiedSide: (SwapSide?) -> Unit,
    addressCandidate: Pair<Chain, String>?,
    onAddressCandidate: (Pair<Chain, String>?) -> Unit,
    showSlippage: Boolean, onShowSlippage: (Boolean) -> Unit,
    slippage: SlippagePolicy.Choice,
    onSlippage: (SlippagePolicy.Choice) -> Unit,
    invalidateQuote: () -> Unit,
    scope: kotlinx.coroutines.CoroutineScope,
    onBusy: (Boolean) -> Unit, onError: (String?) -> Unit,
    context: android.content.Context,
) {
    if (showBuy) {
        com.bawa.wallet.ui.HouseSheet(onDismissRequest = { onShowBuy(false) }) {
            val heldOther = assets.firstOrNull { (it.rawBalance.signum() > 0) &&
                !it.swapKey().sameToken(fromAsset?.swapKey() ?: SwapTokenKey(chain.chainId, null)) }
            SwapBuySheetContent(
                symbol = fromAsset?.symbol ?: chain.nativeSymbol,
                watching = watching != null,
                showSwapHeld = heldOther != null && watching == null,
                onReceive = { onShowBuy(false); onReceiveAsset(fromAsset) },
                onSwapHeld = {
                    onShowBuy(false)
                    val target = fromAsset
                    heldOther?.let { selectFrom(it) }
                    if (target != null) selectTo(target.toPickerOption())
                },
            )
        }
    }

    // ---- Picker sheet (G16 / W2) ----
    pickerSide?.let { side ->
        val scopeChainId = if (side == SwapSide.FROM) chain.chainId
            else (toOption?.key?.chainId ?: chain.chainId)
        val localScoped = buildToOptions(
            Chain.ALL.firstOrNull { it.chainId == scopeChainId } ?: chain, assets)
        val options = (localScoped + toOptions + fromOptions)
            .distinctBy { it.key.chainId to it.key.contract?.lowercase() }
            .filter { !SwapPickerPolicy.isExcluded(it,
                if (side == SwapSide.FROM) toOption?.key else fromKey) }
        SwapTokenPickerSheet(
            options = options,
            addressChain = Chain.ALL.firstOrNull { it.chainId == scopeChainId } ?: chain,
            scopeChainId = scopeChainId,
            allowAddressEntry = true,
            searchMerge = { q, cid ->
                // fixall Batch B (BH-102/701, shared-file
                // surgical): search rows are registry-checked
                // (canonical PEPE/SHIB/WETH/USDC are verified
                // with registry decimals, never "Unverified"
                // with an invented 18), and unrelated
                // quote-side rows (WETH under a SHIB/PEPE
                // query) are dropped by relevance tier; an
                // exact-address query keeps only that contract.
                val exact = SwapPickerPolicy.exactAddress(q)
                runCatching { app.marketService.searchTokens(q) }.getOrDefault(emptyList())
                    .filter { it.chainId == cid }
                    .filter { c ->
                        if (exact != null) {
                            c.contract.equals(exact, ignoreCase = true)
                        } else {
                            com.bawa.wallet.market.SearchQuery
                                .relevanceTier(c.symbol, c.name, q) < 4
                        }
                    }
                    .map { c ->
                        val registry = TokenRegistry.find(c.chainId, c.contract)
                        PickerOption(
                            SwapTokenKey(c.chainId, c.contract),
                            registry?.symbol ?: c.symbol,
                            registry?.name ?: c.name,
                            decimals = registry?.decimals ?: 18,
                            verified = registry != null,
                            source = "search",
                        )
                    }
            },
            // C1: mark + scroll to this side's current token.
            selectedKey = if (side == SwapSide.FROM) fromKey else toOption?.key,
            onDismiss = { onPickerSide(null) },
            onPick = { option ->
                // BH-101: Solana/TON scopes route to their
                // executable swap surface.
                if (option.key.chainId in setOf(-2L, -3L)) {
                    onPickerSide(null)
                    val kind = if (option.key.chainId == -2L) "SOL" else "TON"
                    nonEvmEntries.firstOrNull { it.kind == kind }
                        ?.let { entry ->
                            onUserPickedFrom(true)
                            onNonEvmSwap(entry)
                        }
                    return@SwapTokenPickerSheet
                }
                when (side) {
                    SwapSide.FROM -> {
                        val held = assets.firstOrNull { it.swapKey().sameToken(option.key) }
                        when {
                            held != null -> {
                                onPickerSide(null)
                                selectFrom(held)
                            }
                            // BH-508: a wallet-verified token
                            // (native/registry) is never
                            // "Unverified" just because it is
                            // unheld/offline — select it as a
                            // zero-balance row directly.
                            option.verified -> {
                                onPickerSide(null)
                                val optChain = Chain.ALL.firstOrNull {
                                    it.chainId == option.key.chainId
                                } ?: chain
                                selectFrom(
                                    AssetRow(
                                        chain = optChain, token = null,
                                        symbol = option.symbol,
                                        name = option.name,
                                        contract = option.key.contract,
                                        rawBalance = java.math.BigInteger.ZERO,
                                        decimals = option.decimals,
                                        usdPrice = null, usdValue = null,
                                    ),
                                )
                            }
                            // BH-110: picker stays open under
                            // the interstitial; Cancel returns
                            // to it with the query intact.
                            else -> {
                                onUnverifiedSide(side)
                                onUnverifiedCandidate(option)
                            }
                        }
                    }
                    SwapSide.TO -> if (!option.verified) {
                        onUnverifiedSide(side); onUnverifiedCandidate(option)
                    } else {
                        onPickerSide(null)
                        selectTo(option)
                    }
                }
            },
            onPickAddress = { addrChain, address ->
                // BH-110: same — Cancel returns to the picker.
                onAddressCandidate(addrChain to address)
            },
        )
    }

    // ---- Unverified interstitial (G16 / W2) ----
    unverifiedCandidate?.let { option ->
        UnverifiedTokenDialog(
            symbol = option.symbol,
            name = option.name,
            address = option.key.contract ?: "",
            chainName = Chain.ALL.firstOrNull { it.chainId == option.key.chainId }?.name ?: "",
            onCancel = { onUnverifiedCandidate(null) },
            onUse = {
                onPickerSide(null)
                onUnverifiedCandidate(null)
                val side2 = unverifiedSide; onUnverifiedSide(null)
                scope.launch {
                    onBusy(true)
                    val optChain = Chain.ALL.firstOrNull { it.chainId == option.key.chainId } ?: chain
                    try {
                        val resolved = if (option.key.contract != null) {
                            val info = TokenMetadata.fetch(RpcClient(optChain), optChain, option.key.contract)
                            option.copy(symbol = info.symbol, name = info.name, decimals = info.decimals)
                        } else option
                        if (side2 == SwapSide.FROM) {
                            val held = assets.firstOrNull { it.swapKey().sameToken(resolved.key) }
                            if (held != null) selectFrom(held.copy(decimals = resolved.decimals))
                            else selectFrom(AssetRow(chain = optChain, token = null,
                                symbol = resolved.symbol, name = resolved.name,
                                contract = resolved.key.contract,
                                rawBalance = java.math.BigInteger.ZERO,
                                decimals = resolved.decimals, usdPrice = null, usdValue = null))
                        } else selectTo(resolved)
                    } catch (e: Exception) {
                        onError(context.getString(R.string.swap_address_not_erc20, optChain.name))
                    } finally { onBusy(false) }
                }
            },
        )
    }
    addressCandidate?.let { (addrChain, address) ->
        UnverifiedTokenDialog(
            symbol = "?",
            name = stringResource(R.string.swap_unknown_token),
            address = address,
            chainName = addrChain.name,
            onCancel = { onAddressCandidate(null) },
            onUse = {
                onPickerSide(null)
                onAddressCandidate(null)
                scope.launch {
                    onBusy(true)
                    try {
                        val info = TokenMetadata.fetch(RpcClient(addrChain), addrChain, address)
                        selectTo(
                            PickerOption(
                                key = SwapTokenKey(addrChain.chainId, address),
                                symbol = info.symbol,
                                name = info.name,
                                decimals = info.decimals,
                                verified = false,
                            ),
                        )
                    } catch (e: Exception) {
                        onError(context.getString(R.string.swap_address_not_erc20, addrChain.name))
                    } finally {
                        onBusy(false)
                    }
                }
            },
        )
    }

    // ---- Slippage sheet (G17 / W6) ----
    if (showSlippage) {
        SlippageSheet(
            current = slippage,
            onDismiss = { onShowSlippage(false) },
            onSelect = { choice ->
                onSlippage(choice)
                onShowSlippage(false)
                // A new tolerance changes the quote's floor:
                // the held quote was computed under the old one.
                invalidateQuote()
            },
        )
    }
}

/**
 * DS-1: a swap selector's rendering snapshot — the five
 * values SwapSelectorRow draws, captured as data so the
 * panels' AnimatedContent crossfade can keep rendering the
 * outgoing token as itself while the incoming one fades in
 * (the content is a function of the face, never of the
 * already-swapped state).
 */
private data class SwapSelectorFace(
    val symbol: String,
    val chainId: Long,
    val contract: String?,
    val title: String,
    val subtitle: String,
)

/** One swap panel (G16): the surface the selector, amount and
 *  balance lines live on — the U4 picker-row language, deepened
 *  into the GPT-04 panel anatomy. */
@Composable
private fun SwapPanel(content: @Composable () -> Unit) {
    // B1: compact panel — label+balance one row, selector and
    // amount share the rhythm; no tall empty slab.
    // B1: filled panel, no outline box (F0 grammar).
    // Anatomy (reference swap): flat grey panel.
    Surface(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(SizeTokens.SwapCardRadius),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shadowElevation = Spacing.xs * 0,
        modifier = Modifier.fillMaxWidth(),
    ) {
        // Step 4 round 2: taller panels eat the dead bottom
        // (content grows, void shrinks; no invented content).
        Column(
            // RETEST10H VA-01 + VH-705: panel vertical
            // padding md — the lg slab pushed the % chips
            // under the scroll fold (ghost chips).
            modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md),
        ) { content() }
    }
}

/** Measure the token pill first. Keep the amount on the leading edge and
 * move the pill below when it would leave less than three em for digits. */
@Composable
private fun SwapAmountRow(amount: @Composable () -> Unit, selector: @Composable () -> Unit) {
    val digitSize = MaterialTheme.typography.titleLarge.fontSize
    Layout(
        content = { Box { amount() }; Box { selector() } },
        modifier = Modifier.fillMaxWidth(),
    ) { children, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val pill = children[1].measure(loose)
        val gap = Spacing.sm.roundToPx()
        val remaining = constraints.maxWidth - pill.width - gap
        val stacked = remaining < digitSize.roundToPx() * 3
        val value = children[0].measure(if (stacked) loose else loose.copy(maxWidth = remaining))
        val height = if (stacked) value.height + gap + pill.height else maxOf(value.height, pill.height)
        layout(constraints.maxWidth, height) {
            pill.placeRelative(0, if (stacked) 0 else (height - pill.height) / 2)
            value.placeRelative(constraints.maxWidth - value.width, if (stacked) pill.height + gap else (height - value.height) / 2)
        }
    }
}

@Composable
private fun SwapSelectorRow(
    symbol: String,
    chainId: Long,
    contract: String?,
    title: String,
    subtitle: String,
    tag: String,
    onClick: () -> Unit,
) {
    // B1: selector is a compact pill beside the amount —
    // symbol over network, one tap to the picker.
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = androidx.compose.ui.graphics.Color.Transparent,
        modifier = Modifier
            // REDO C2 selector left, no pill ground
            // RETEST10H VA-22: clip ripple to the pill
            // silhouette (square container corners showed
            // behind the selector pill).
            .clip(MaterialTheme.shapes.extraLarge)
            .clickable(role = androidx.compose.ui.semantics.Role.Button) { onClick() }
            .semantics(mergeDescendants = true) {}
            .testTag(tag),
    ) {
    Row(
        modifier = Modifier
            .heightIn(min = com.bawa.wallet.ui.theme.SizeTokens.TouchTarget)
            .padding(horizontal = Spacing.md, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Connect3h: DiscSmall in the pill — TokenDisc
        // made the selector dominate the amount figure.
        Box { TokenIcon(symbol, chainId, contract, iconSize = SizeTokens.SwapDisc) }
        Spacer(Modifier.width(Spacing.sm))
        Text(title, style = MaterialTheme.typography.titleLarge.copy(
            fontSize = androidx.compose.ui.unit.TextUnit(18f, androidx.compose.ui.unit.TextUnitType.Sp)),
            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Spacer(Modifier.width(Spacing.xs))
        Icon(
            AppIcons.ChevronDownOutline,
            contentDescription = null, // D5: merged selector
            modifier = Modifier.size(SizeTokens.GlyphSmall),
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
    }
}

/** Keep percentages together when MAX and the unit need a second row. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SwapShortcuts(unit: String, content: @Composable FlowRowScope.() -> Unit) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cell = (maxWidth - Spacing.sm * 4) / 5
        val widest = listOf("25%", "50%", "75%", stringResource(R.string.swap_max), unit)
            .maxOf { measurer.measure(it, style).size.width }
        val fits = cell >= SizeTokens.TouchTarget && widest <= with(density) { (cell - Spacing.sm).roundToPx() }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            maxItemsInEachRow = if (fits) 5 else 3,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            content = content,
        )
    }
}

@Composable
private fun ShortcutCell(
    label: String,
    enabled: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    onClick: () -> Unit,
) {
    // Makeover V: pill shortcuts; MAX is the filled one —
    // button order reads 25/50/75/MAX/unit at a glance.
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = if (filled && enabled) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        modifier = modifier
            // RETEST10H VA-01/22: 48dp touch floor (was
            // 50dp ButtonHeight) and ripple clipped to the
            // pill silhouette.
            .heightIn(min = SizeTokens.TouchTarget)
            .clip(MaterialTheme.shapes.extraLarge)
            .clickable(
                enabled = enabled,
                role = androidx.compose.ui.semantics.Role.Button,
            ) { onClick() }
            .semantics(mergeDescendants = true) {}
            .testTag(tag),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = when {
                    !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
                    filled -> MaterialTheme.colorScheme.onPrimary
                    else -> MaterialTheme.colorScheme.onSurface
                },
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * G17 (W4): the worse-re-quote decision card. The replacement
 * quote is NOT on screen as the quote — only its changed
 * fields, old → new. "Use new quote" is the only way it takes
 * effect; "Keep current quote" dismisses it (the held quote
 * keeps ageing on its own clock).
 */
@Composable
fun QuoteDiffCard(
    diffs: List<QuoteFieldDiff>,
    onAccept: () -> Unit,
    onKeep: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        modifier = Modifier.fillMaxWidth().testTag("swap-diff-card"),
    ) {
        Column(
            modifier = Modifier.padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Text(stringResource(R.string.swap_new_quote_is_worse), style = MaterialTheme.typography.titleMedium)
            Text(
                // SIMP: the operative fact only — the dropped
                // first sentence ("The route changed while
                // the old quote was on screen") restated the
                // title above and the diff rows below.
                stringResource(R.string.swap_nothing_replaced_yet),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            diffs.forEach { diff ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        diff.field,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "${diff.oldText} → ${diff.newText}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            Spacer(Modifier.height(Spacing.xs))
            HousePrimaryButton(
                label = stringResource(R.string.swap_use_new_quote),
                testTag = "swap-diff-accept",
                onClick = onAccept,
            )
            HouseSecondaryButton(
                label = stringResource(R.string.swap_keep_current_quote),
                modifier = Modifier.fillMaxWidth(),
                testTag = "swap-diff-keep",
                onClick = onKeep,
            )
        }
    }
}

/**
 * G17 (W6): the slippage sheet — Auto by default, one-tap
 * presets, and a custom percent entry. A selection is a
 * per-swap override (never persisted) and invalidates the
 * held quote, which the caller performs in [onSelect].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SlippageSheet(
    current: SlippagePolicy.Choice,
    onDismiss: () -> Unit,
    onSelect: (SlippagePolicy.Choice) -> Unit,
) {
    var customText by remember { mutableStateOf("") }
    var customError by remember { mutableStateOf<String?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    // DS-2: FORM kind — the custom-percent field makes this
    // a form-bearing sheet (full detent + keyboard lift).
    HouseSheet(
        onDismissRequest = onDismiss,
        kind = SheetContainerPolicy.SheetKind.FORM,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().houseSheetPadding(),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            HouseSheetTitle(stringResource(R.string.swap_slippage_limit))
            Text(
                // SIMP: the definition + the trade-off in one
                // line. The dropped third sentence ("Changing
                // slippage fetches a new quote") stated what
                // the surface itself shows: choosing closes
                // the sheet, the held quote clears and the
                // CTA returns to "Get quote".
                stringResource(R.string.swap_slippage_explanation),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            SlippageChoiceRow(
                label = SlippagePolicy.label(SlippagePolicy.Choice.Auto),
                selected = current == SlippagePolicy.Choice.Auto,
                tag = "swap-slippage-auto",
            ) { onSelect(SlippagePolicy.Choice.Auto) }
            SlippagePolicy.PRESET_PERCENTS.forEach { pct ->
                val choice = SlippagePolicy.preset(pct)
                SlippageChoiceRow(
                    // B14-01: presets are decimal strings
                    // ("0.1"); swap_percent is %1$d for the
                    // int shortcuts and crashed the sheet
                    // (IllegalFormatConversionException).
                    label = stringResource(R.string.solana_percent, pct),
                    selected = current == choice,
                    tag = "swap-slippage-preset-$pct",
                ) { onSelect(choice) }
            }
            Row(
                // DS-3: top-aligned — the field's reserved
                // supporting slot (below) would otherwise
                // pull the Apply button off the control's
                // centre; the button's top padding re-centres
                // it on the 56 dp control exactly.
                verticalAlignment = Alignment.Top,
                modifier = Modifier.fillMaxWidth(),
            ) {
                // DS-3 (X6): the custom-percent error moves
                // into the field's supporting slot (reserved —
                // the Apply button beside it no longer jumps
                // when the error lands).
                HouseField(
                    value = customText,
                    onValueChange = { customText = it; customError = null },
                    label = stringResource(R.string.swap_custom_percent),
                    singleLine = true,
                    error = customError,
                    reserveSupportingSlot = true,
                    modifier = Modifier.weight(1f).testTag("swap-slippage-custom-field"),
                )
                Spacer(Modifier.width(Spacing.sm))
                HousePrimaryButton(
                    label = stringResource(R.string.swap_use),
                    fillWidth = false,
                    testTag = "swap-slippage-custom-apply",
                    modifier = Modifier.padding(top = Spacing.sm),
                    onClick = {
                        val fraction = SlippagePolicy.parseCustomPercent(customText)
                        if (fraction == null) {
                            customError = context.getString(R.string.swap_enter_percent_range)
                        } else {
                            onSelect(SlippagePolicy.Choice.Custom(fraction))
                        }
                    },
                )
            }
            Spacer(Modifier.height(Spacing.xl))
        }
    }
}

/**
 * B5 (R8): one route in the multi-route list — a title-only
 * row in the slippage choice row's language: the tool's name
 * (with the Best marker on rank 1, the one piece of state
 * the list must show at a glance) and the receive figure.
 * The held route is highlighted; tapping another route is
 * the pick [SwapScreen]'s selectRoute arbitrates.
 */
@Composable
fun SwapRouteRow(
    toolName: String,
    receiveText: String,
    viaText: String? = null,
    usdText: String?,
    best: Boolean,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        modifier = Modifier.fillMaxWidth()
            .selectable(
                selected = selected,
                role = androidx.compose.ui.semantics.Role.RadioButton,
            ) { onClick() }
            .semantics(mergeDescendants = true) {}
            .testTag(tag),
    ) {
        // Autoroutes capture-found: the figure broke
        // mid-number beside Best/check and went vertical
        // at 320dp/font2.0. HouseValuePair stacks the
        // figure whole under the route identity instead.
        HouseValuePair(
            modifier = Modifier.padding(Spacing.lg),
            leading = {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            toolName,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        if (best) {
                            Spacer(Modifier.width(Spacing.sm))
                            Text(
                                stringResource(R.string.swap_best), // Best mark labelLarge
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        if (selected) {
                            Spacer(Modifier.width(Spacing.sm))
                            Icon(
                                AppIcons.CheckOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(
                                    SizeTokens.GlyphSmall,
                                ),
                            )
                        }
                    }
                    if (viaText != null) {
                        Text(
                            viaText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            },
            trailing = {
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        receiveText,
                        style = MaterialTheme.typography.bodyLarge
                            .asFigures(),
                        softWrap = false, maxLines = 1,
                    )
                    if (usdText != null) {
                        Text(
                            usdText,
                            style = MaterialTheme.typography.bodyMedium
                                .asFigures(),
                            color = MaterialTheme.colorScheme.onSurface,
                            softWrap = false, maxLines = 1,
                        )
                    }
                }
            },
        )
    }
}

@Composable
private fun SlippageChoiceRow(
    label: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        modifier = Modifier.fillMaxWidth()
            .selectable(
                selected = selected,
                role = androidx.compose.ui.semantics.Role.RadioButton,
            ) { onClick() }
            .semantics(mergeDescendants = true) {}
            .testTag(tag),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(Spacing.lg),
        ) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.weight(1f))
            if (selected) {
                Icon(
                    AppIcons.CheckOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(SizeTokens.GlyphSmall),
                )
            }
        }
    }
}

// DL-255: this file's byte-identical private usdText copy was
// removed; the usdText calls below resolve to Send.kt's single
// internal copy in this package (same body, same result).

/**
 * Swap quote card (B15): minimum-received headline, rate, net-of-gas line,
 * price-impact banner with a severe-impact acknowledgement gate, visible
 * approval terms, and the quote freshness countdown. Extracted from
 * SwapScreen so the exact composition is capture-testable.
 *
 * G17 reorder (audit §1.4 W5): the receive headline leads and
 * the price-impact treatment sits directly under it (risk
 * attached to the amount); "Minimum received" closes the
 * card, immediately above the screen's Confirm CTA.
 */
@Composable
fun SwapQuoteContent(
    minReceivedText: String,
    receiveText: String,
    rateText: String,
    toolText: String,
    netText: String?,
    impactText: String?,
    impactLevel: com.bawa.wallet.swap.ImpactLevel,
    approvalText: String?,
    freshnessText: String,
    severeAck: Boolean,
    onSevereAck: (Boolean) -> Unit,
    // B17 additions (defaulted so B15 captures/tests are unaffected).
    feeShareText: String? = null,
    defenseText: String? = null,
    // B18 additions: executed route path, LI.FI's own fee lines, and
    // the user-ceiling block (defaulted likewise).
    routeText: String? = null,
    feeLines: List<String> = emptyList(),
    ceilingText: String? = null,
    // G17 addition: the slippage tolerance the quote was
    // fetched under (defaulted likewise).
    slippageText: String? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        SwapQuoteReceiveLine(receiveText)
        SwapQuoteBanners(
            impactText = impactText,
            impactLevel = impactLevel,
            ceilingText = ceilingText,
            feeShareText = feeShareText,
            severeAck = severeAck,
            onSevereAck = onSevereAck,
        )
        SwapQuoteDetails(
            minReceivedText = minReceivedText,
            rateText = rateText,
            toolText = toolText,
            routeText = routeText,
            feeLines = feeLines,
            netText = netText,
            approvalText = approvalText,
            slippageText = slippageText,
            defenseText = defenseText,
            freshnessText = freshnessText,
        )
    }
}

/** DU-6: the quote card's receive headline (its first line). */
@Composable
fun SwapQuoteReceiveLine(receiveText: String) {
    // VA-04: money is Inter tabular, never mono (mono is
    // addresses/hashes only) — the figure after the
    // "You receive ≈ " prefix carries tnum in the same
    // Inter face as the sentence around it.
    val prefix = stringResource(R.string.swap_you_receive_prefix)
    Text(
        if (receiveText.startsWith(prefix)) {
            buildAnnotatedString {
                append(prefix)
                withStyle(SpanStyle(fontFeatureSettings = "tnum")) {
                    append(receiveText.removePrefix(prefix))
                }
            }
        } else {
            AnnotatedString(receiveText)
        },
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

/**
 * DU-6 (§5.4): the quote card's gate banners — the price-
 * impact banner with its severe-impact acknowledgement, the
 * user-ceiling block and the fee-share warning. These are
 * B15/B17/B18 gate presentations: they stay on the swap
 * surface exactly as in the card (never folded into the
 * details expander), in the card's order. Emits as a
 * fragment into the caller's column.
 */
@Composable
fun SwapQuoteBanners(
    impactText: String?,
    impactLevel: com.bawa.wallet.swap.ImpactLevel,
    ceilingText: String?,
    feeShareText: String?,
    severeAck: Boolean,
    onSevereAck: (Boolean) -> Unit,
    // AUD-003 addition (defaulted so SwapQuoteContent's hosts
    // compose exactly as before): the UNKNOWN-impact block.
    // Like FORBIDDEN it is a DANGER banner with no checkbox —
    // there is no override for an unmeasurable quote.
    impactUnknownText: String? = null,
    estimateOnly: Boolean = false,
    estimateAck: Boolean = false,
    onEstimateAck: (Boolean) -> Unit = {},
) {
        if (estimateOnly) {
            HouseBanner(
                text = stringResource(R.string.swap_estimate_banner),
                tone = com.bawa.wallet.send.ScreenLevel.CAUTION
                    .toHouseBannerTone(),
            )
            HouseAckRow(
                text = stringResource(R.string.swap_estimate_ack),
                checked = estimateAck,
                onCheckedChange = onEstimateAck,
                testTag = "swap-estimate-ack",
            )
        }
        if (impactUnknownText != null) {
            HouseBanner(
                text = impactUnknownText,
                tone = com.bawa.wallet.send.ScreenLevel.DANGER.toHouseBannerTone(),
            )
        }
        if (impactText != null && impactLevel != com.bawa.wallet.swap.ImpactLevel.NONE) {
            HouseBanner(
                text = impactText,
                tone = (if (impactLevel == com.bawa.wallet.swap.ImpactLevel.SEVERE ||
                    impactLevel == com.bawa.wallet.swap.ImpactLevel.FORBIDDEN
                ) {
                    com.bawa.wallet.send.ScreenLevel.DANGER
                } else {
                    com.bawa.wallet.send.ScreenLevel.CAUTION
                }).toHouseBannerTone(),
            )
            // FORBIDDEN gets no checkbox: there is no override (B17).
            if (impactLevel == com.bawa.wallet.swap.ImpactLevel.SEVERE) {
                HouseAckRow(
                    text = stringResource(R.string.swap_severe_impact_ack),
                    checked = severeAck,
                    onCheckedChange = onSevereAck,
                    testTag = "swap-severe-ack",
                )
            }
        }
        if (ceilingText != null) {
            HouseBanner(text = ceilingText, tone = com.bawa.wallet.send.ScreenLevel.DANGER.toHouseBannerTone())
        }
        if (feeShareText != null) {
            HouseBanner(text = feeShareText, tone = com.bawa.wallet.send.ScreenLevel.CAUTION.toHouseBannerTone())
        }
}

/**
 * DU-6 (§5.4): the quote card's detail rows — rate, route,
 * fees, net, approval, slippage, defense line, freshness
 * and the closing minimum-received block, in the card's
 * order and wording, verbatim. On the swap screen these
 * live inside the Details expander under the summary
 * line; [SwapQuoteContent] still composes them in place
 * for its other hosts. Emits as a fragment into the
 * caller's column.
 */
@Composable
fun SwapQuoteDetails(
    minReceivedText: String,
    rateText: String,
    toolText: String,
    routeText: String?,
    feeLines: List<String>,
    netText: String?,
    approvalText: String?,
    slippageText: String?,
    defenseText: String?,
    freshnessText: String,
    // BF4: defaulted so SwapQuoteContent's hosts compose
    // exactly as before; the swap screen renders the two
    // pieces on its surface and excludes them here.
    includeMinReceived: Boolean = true,
    includeFreshness: Boolean = true,
) {
        androidx.compose.material3.HorizontalDivider(modifier = Modifier.padding(vertical = Spacing.xs))
        Text(rateText, style = MaterialTheme.typography.bodyMedium)
        Text(toolText, style = MaterialTheme.typography.bodyMedium)
        if (routeText != null) {
            Text(routeText, style = MaterialTheme.typography.bodyMedium)
        }
        if (feeLines.isNotEmpty()) {
            androidx.compose.material3.HorizontalDivider(modifier = Modifier.padding(vertical = Spacing.xs))
            HouseSectionLabel(stringResource(R.string.swap_fees))
            for (line in feeLines) {
                Text(line, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (netText != null) {
            Text(
                netText,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = Spacing.xs),
            )
        }
        if (approvalText != null) {
            androidx.compose.material3.HorizontalDivider(modifier = Modifier.padding(vertical = Spacing.xs))
            HouseSectionLabel(stringResource(R.string.swap_approval))
            Text(approvalText, style = MaterialTheme.typography.bodyMedium)
        }
        if (slippageText != null) {
            Text(
                slippageText,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = Spacing.xs),
            )
        }
        if (defenseText != null) {
            Text(defenseText, style = MaterialTheme.typography.bodyMedium) // Wave14: defense disclosure
        }
        if (includeFreshness) {
            SwapQuoteFreshnessPill(freshnessText, Modifier.padding(top = Spacing.xs))
        }
        // G17 (W5): minimum received closes the card — the
        // last figure before the Confirm CTA.
        if (includeMinReceived) {
            SwapQuoteMinReceived(minReceivedText)
        }
}

/**
 * BF4: the quote's freshness status line as its own piece —
 * on the swap screen it is the quote block's ONE status line
 * (the DU-6 details composition renders it in place, via
 * [SwapQuoteDetails]' defaulted inclusion).
 */
/**
 * RETEST10H SA-33: the per-second countdown's only reader.
 * Reading [textState] here recomposes this leaf each second
 * instead of the whole Swap screen.
 */
@Composable
fun SwapFreshnessPillLive(
    textState: androidx.compose.runtime.State<String>,
    modifier: Modifier = Modifier,
) {
    SwapQuoteFreshnessPill(textState.value, modifier)
}

@Composable
fun SwapQuoteFreshnessPill(freshnessText: String, modifier: Modifier = Modifier) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier,
    ) {
        Text(
            freshnessText,
            // Wave14: quote freshness is a trust fact.
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.xs),
        )
    }
}

/**
 * UI2-6 (AUD-101): the YOU RECEIVE panel's headline figure as
 * its own piece — the exact Text the panel renders, with its
 * text resolved by SwapReceiveFigurePolicy: FRESH/BUFFER show
 * the held quote's formatted figure; EXPIRED shows the
 * no-figure mark instead of the stale amount. Style, colour
 * and testTag are the panel's own, unchanged.
 */
@Composable
fun SwapReceiveFigure(
    formattedFigure: String?,
    freshness: com.bawa.wallet.swap.QuoteFreshness.State,
) {
    val figure = com.bawa.wallet.swap.SwapReceiveFigurePolicy
        .panelFigure(formattedFigure, freshness)
    val readoutDescription = stringResource(R.string.swap_you_receive_figure, figure)
    val readout = Modifier.fillMaxWidth().testTag("swap-receive-figure").semantics {
        contentDescription = readoutDescription
        liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite
    }
    if (figure == com.bawa.wallet.swap.SwapReceiveFigurePolicy.NO_FIGURE) {
        Text(
            figure,
            // Batch-2+3 review: NO_FIGURE dash keeps the
            // display face (expired is not zero).
            style = MaterialTheme.typography.headlineMedium
                .copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal),
            // Wave17: expired dash full ink.
            color = MaterialTheme.colorScheme.onSurface,
            modifier = readout,
        )
    } else {
        MoneyFigure(figure = figure, muted = false, modifier = readout)
    }
}

/**
 * BF4: the minimum-received closing block as its own piece —
 * on the swap screen it sits on the surface above the
 * details expander (G17's closing figure, restored to the
 * surface); [SwapQuoteDetails] renders it in place for its
 * other hosts.
 */
@Composable
fun SwapQuoteMinReceived(
    minReceivedText: String,
    estimateOnly: Boolean = false,
) {
    androidx.compose.material3.HorizontalDivider(modifier = Modifier.padding(vertical = Spacing.xs))
    HouseSectionLabel(
        stringResource(
            if (estimateOnly) {
                R.string.swap_expected_received
            } else {
                R.string.swap_minimum_received
            },
        ),
    )
    // MK-1: the minimum figure is money data — mono role.
    val minReceivedDescription = stringResource(
        if (estimateOnly) {
            R.string.swap_expected_received_amount
        } else {
            R.string.swap_minimum_received_amount
        },
        minReceivedText,
    )
    Text(
        minReceivedText,
        style = MaterialTheme.typography.headlineMedium,
        maxLines = 2,
        // D5 a11y: the closing figure announces on requote.
        modifier = Modifier.semantics {
            contentDescription = minReceivedDescription
            liveRegion =
                androidx.compose.ui.semantics.LiveRegionMode.Polite
        },
    )
}

/** REDO C2 Buy sheet content (capture-testable): honest, no provider. */
@Composable
internal fun SwapBuySheetContent(
    symbol: String, watching: Boolean, showSwapHeld: Boolean,
    onReceive: () -> Unit, onSwapHeld: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Text(stringResource(R.string.swap_buy_title, symbol),
            style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.swap_buy_unavailable),
            style = MaterialTheme.typography.bodyMedium)
        if (watching) Text(stringResource(R.string.swap_buy_watch),
            style = MaterialTheme.typography.bodyMedium)
        HousePrimaryButton(label = stringResource(R.string.swap_buy_receive, symbol),
            testTag = "swap-buy-receive") { onReceive() }
        if (showSwapHeld) {
            HouseSecondaryButton(label = stringResource(R.string.swap_buy_swap_held),
                modifier = Modifier.fillMaxWidth(), testTag = "swap-buy-swap-held") { onSwapHeld() }
        }
    }
}
