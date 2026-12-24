package com.bawa.wallet.ui.screens

import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.bawa.wallet.R
import androidx.compose.runtime.getValue
import com.bawa.wallet.ui.icons.AppIcons

import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import com.bawa.wallet.ui.theme.SizeTokens
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import com.bawa.wallet.ui.theme.asFigures
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Erc20
import com.bawa.wallet.chains.Hex
import com.bawa.wallet.chains.RpcClient
import com.bawa.wallet.history.Direction
import com.bawa.wallet.qr.AddressValidation
import com.bawa.wallet.qr.PaymentRequest
import com.bawa.wallet.send.AddressScreen
import com.bawa.wallet.send.DefenseRecording
import com.bawa.wallet.send.DefenseSettings
import com.bawa.wallet.send.SendBlockedException
import com.bawa.wallet.send.SendErrorPresentation
import com.bawa.wallet.send.EnsResolver
import com.bawa.wallet.send.FailureKind
import com.bawa.wallet.send.FeeOracle
import com.bawa.wallet.send.FeeShare
import com.bawa.wallet.send.FeeTier
import com.bawa.wallet.send.Poisoning
import com.bawa.wallet.send.RecipientProbe
import com.bawa.wallet.send.RecipientProbeResult
import com.bawa.wallet.send.RiskLadder
import com.bawa.wallet.send.RiskLevel
import com.bawa.wallet.send.ScreenLevel
import com.bawa.wallet.send.ScreenResult
import com.bawa.wallet.send.TokenScreen
import com.bawa.wallet.send.TxIntent
import com.bawa.wallet.ui.AmountEntryPolicy
import com.bawa.wallet.ui.houseSheetPadding
import com.bawa.wallet.ui.HouseField
import com.bawa.wallet.ui.HouseOutlinedField
import com.bawa.wallet.ui.SendFieldLabel
import com.bawa.wallet.ui.AmountEntryState
import com.bawa.wallet.ui.AssetRow
import com.bawa.wallet.ui.Haptics
import com.bawa.wallet.ui.HouseSheet
import com.bawa.wallet.ui.PastePolicy
import com.bawa.wallet.ui.WalletViewModel
import com.bawa.wallet.ui.formatTokenAmount
import com.bawa.wallet.ui.formatTokenAmountExact
import com.bawa.wallet.ui.rememberHapticPerformer
import kotlinx.coroutines.launch
import java.math.BigInteger
import com.bawa.wallet.ui.theme.Spacing

private sealed interface SendStage {
    data object Form : SendStage
    data class Review(
        val intent: TxIntent,
        val screen: ScreenResult?,
        val recipient: String,
        val amountText: String,
        val rawAmount: BigInteger,
        /** B17: token-contract probe of the recipient (send guard). */
        val probe: RecipientProbeResult = RecipientProbeResult.NotTokenContract,
        /**
         * G14: true when this exact draft passed the both-ends
         * lookalike takeover's acknowledgement — the review then
         * carries the persisted warning line. Any edit returns
         * the flow to the form and the stage (with this flag) is
         * discarded, so the acknowledgement cannot outlive the
         * draft it was given for.
         */
        val poisoningAcknowledged: Boolean = false,
        /**
         * G5 addendum: the recipient screen's result on native
         * sends (token sends screen the contract instead — that
         * result rides [screen]). Null when screening is off or
         * no screen ran.
         */
        val recipientScreen: ScreenResult? = null,
    ) : SendStage
    /**
     * G14: the both-ends lookalike takeover. Reached from the
     * Review action before any screening/prepare/probe work
     * runs; that work runs only after the takeover's
     * acknowledgement, against the stored resolved recipient
     * and amount.
     */
    data class Poisoning(
        val match: com.bawa.wallet.send.Poisoning.Match,
        val resolved: String,
        val rawAmount: BigInteger,
    ) : SendStage
    /**
     * G4: the result stage — everything the shared result
     * screen needs to track this attempt honestly: the reviewed
     * payment (for the on-chain match) and the display details.
     */
    data class Result(
        val hash: String,
        val chain: Chain,
        val recipient: String,
        val amountText: String,
        val feeText: String,
        val expectedTo: String,
        val expectedValue: BigInteger,
        val expectedDataHex: String,
        val startedAtMillis: Long,
    ) : SendStage
}

/** Human fee-tier labels (B14, Rainbow/Rabby pattern): consequence, not enum names.
 *  DL-249: the tier NAME comes from the shared mapping;
 *  only the consequence suffixes are this screen's own. */
@Composable
private fun FeeTier.label(): String = when (this) {
    // SA-01: consequence suffixes are resources; the tier
    // NAME still comes from FeeTierLabels (external slice).
    FeeTier.SLOW -> stringResource(
        R.string.send_fee_tier_may_get_stuck,
        com.bawa.wallet.send.FeeTierLabels.name(this),
    )
    FeeTier.NORMAL -> com.bawa.wallet.send.FeeTierLabels.name(this)
    FeeTier.FAST -> stringResource(
        R.string.send_fee_tier_costs_more,
        com.bawa.wallet.send.FeeTierLabels.name(this),
    )
}

private fun BigInteger.toDecimalText(decimals: Int): String =
    java.math.BigDecimal(this).divide(java.math.BigDecimal.TEN.pow(decimals)).toPlainString()

/** S2: a USD amount rendered in the selected display currency.
 *  With the USD display (rate 1) this is the original "$x.xx".
 *  DL-255: internal (not file-private) — this is the single
 *  screens-package copy; Swap.kt uses it instead of keeping a
 *  byte-identical duplicate. */
internal fun usdText(value: java.math.BigDecimal, display: com.bawa.wallet.ui.FiatDisplay): String =
    com.bawa.wallet.ui.FiatMoney.formatAmount(value, display.currency, display.rate)

/**
 * F-01 (deep-level ui-screens-LZ): Send's asset adoption rules,
 * factored out of SendScreen so they are pinned by JVM tests
 * (SendAssetAdoptionTest) the way Swap's are
 * (swapInitialFromAsset / SwapPreselectionTest). The screen
 * used to snapshot `initialAsset ?: assets.firstOrNull()` once
 * in remember{} and match a scanned payment request against
 * that same possibly-empty list: when the asset list published
 * after first composition, no asset was ever adopted and a
 * scanned request's amount prefill was silently lost. These
 * are the pure halves of the adoption the screen now runs in
 * LaunchedEffect(assets), Swap.kt's pattern: adopt only while
 * the user has not picked anything themselves.
 */
fun sendInitialAsset(initialAsset: AssetRow?, assets: List<AssetRow>): AssetRow? =
    // BH-005: default to the highest-value HELD asset, never
    // a zero-balance first row while the user holds another.
    initialAsset ?: assets
        .filter { it.rawBalance.signum() > 0 }
        .maxWithOrNull(
            compareBy<AssetRow> { it.usdValue ?: java.math.BigDecimal.ZERO }
                .thenBy { it.rawBalance },
        )
        ?: assets.firstOrNull()

/** BH-005: the non-EVM holding Send should open on, when it
 *  is what the user actually holds — no EVM balance, or a
 *  priced non-EVM holding worth more than the best EVM one.
 *  Null keeps the EVM form (unpriced EVM holdings are never
 *  hijacked by a priced non-EVM row). */
fun sendDefaultNonEvm(
    entries: List<WalletViewModel.NonEvmUi>,
    assets: List<AssetRow>,
): WalletViewModel.NonEvmUi? {
    val best = entries
        .filter { it.balanceKnown && it.balanceRaw.signum() > 0 }
        .maxWithOrNull(
            compareBy<WalletViewModel.NonEvmUi> {
                it.usdValue ?: java.math.BigDecimal.ZERO
            }.thenBy { it.balanceRaw },
        ) ?: return null
    val evmHeld = assets.filter { it.rawBalance.signum() > 0 }
    if (evmHeld.isEmpty()) return best
    val bestEvmUsd = evmHeld.mapNotNull { it.usdValue }.maxOrNull()
    val bestUsd = best.usdValue
    return if (bestEvmUsd != null && bestUsd != null && bestUsd > bestEvmUsd) {
        best
    } else {
        null
    }
}

/** The asset a scanned payment request names, once it exists
 *  in [assets]. A chain-less payload (G15) never matches — it
 *  must not inherit an asset. Null while the list has not
 *  published the match yet (the caller keeps the request
 *  pending and retries on the next publication). */
fun sendScannedMatch(request: PaymentRequest, assets: List<AssetRow>): AssetRow? {
    if (!request.chainSpecified) return null
    return assets.firstOrNull {
        it.chain.chainId == request.chainId &&
            (request.tokenContract == null && it.contract == null ||
                request.tokenContract != null &&
                    it.contract.equals(request.tokenContract, ignoreCase = true))
    }
}

/** The scanned amount as token text for the matched asset —
 *  the exact conversion the prefill always applied. */
fun sendScannedAmountText(request: PaymentRequest, match: AssetRow): String? =
    request.amountBaseUnits?.let { raw ->
        java.math.BigDecimal(raw)
            .divide(java.math.BigDecimal.TEN.pow(match.decimals)).toPlainString()
    }

@Composable
fun SendScreen(
    vm: WalletViewModel,
    initialAsset: AssetRow?,
    onBack: () -> Unit,
    onScanRequest: () -> Unit,
    // G4/G5: result-screen note deep-link and the review's
    // defense-report link (AppRoot routes both).
    onAddNote: (() -> Unit)? = null,
    onDefense: (() -> Unit)? = null,
    // QA2-007: true when AppRoot hosts this screen AS a tab
    // root — the root "← Back" (and the Poisoning stage's,
    // which invokes the same screen exit) is then not
    // rendered: there is no screen beneath a tab root.
    isTabRoot: Boolean = false,
) {
    val assets by vm.assets.collectAsState()
    val nonEvmEntries by vm.nonEvm.collectAsState()
    val deviceTrustState by vm.deviceTrust.collectAsState()
    val addressBook by vm.addressBook.collectAsState()
    val history by vm.history.collectAsState()
    val myAddress by vm.address.collectAsState()
    // W2C2: the allowlist's trust sources — contacts WITH their
    // chain scope (the derived book drops scope, so the scoped
    // records are read here) and the account list.
    val contacts by vm.contacts.collectAsState()
    val accounts by vm.accounts.collectAsState()
    // G31: watch mode replaces this whole surface with the
    // explanatory state (the signing funnels refuse anyway).
    val watching by vm.watchAccount.collectAsState()
    // G31 / W4-13: the batch-send overlay (a stage of this
    // screen, so it inherits the scam gate below by position:
    // the entry button lives in the gated form).
    var showBatch by remember { mutableStateOf(false) }
    // Spec 23 Dec smooth Send: keypad hidden at rest, tap
    // Amount shows it pinned above Next; contacts behind
    // the contacts icon in the recipient field.
    var showKeypad by remember { mutableStateOf(false) }
    var showContacts by remember { mutableStateOf(false) }
    // C2: Send to many is a Mini feature. Off closes the
    // overlay even if it was open when toggled (draft
    // discarded, exactly as Back) and removes the entry.
    val miniFeatures by vm.miniFeatures.collectAsState()
    val sendToManyOn =
        com.bawa.wallet.ui.MiniFeaturesPolicy.showSendToMany(miniFeatures)
    androidx.compose.runtime.LaunchedEffect(sendToManyOn) {
        if (!sendToManyOn) showBatch = false
    }
    // D9: batch is a stage of this tab, outside AppRoot's
    // overlay BackHandler — system back exited the app
    // instead of returning to Send.
    androidx.activity.compose.BackHandler(enabled = showBatch) {
        showBatch = false
    }
    // S2: display currency + rate (fallback-resolved by the VM).
    val fiatDisplay by vm.fiatDisplay.collectAsState()
    val scope = rememberCoroutineScope()
    val app = vm.services()
    // UI2-4 (AUD-093): read only inside the paste button's
    // tap handler — never on composition, never polled.
    val clipboard = LocalClipboardManager.current
    // SA-01: coroutine-assigned user text resolves here.
    val context = androidx.compose.ui.platform.LocalContext.current

    var asset by remember { mutableStateOf(sendInitialAsset(initialAsset, assets)) }
    // F-01: adoption bookkeeping. userPickedAsset latches at
    // the picker's onSelect and at the manual-send reset — the
    // LaunchedEffect(assets) adoption below runs only while it
    // is false, so a late list publication can never override
    // a choice the user made. pendingScannedMatch holds a
    // scanned request whose asset has not published yet;
    // scannedNoChain records a chain-less scanned payload,
    // whose asset stays deliberately unset (G15).
    var userPickedAsset by remember { mutableStateOf(false) }
    // BH-005: a picked/defaulted non-EVM asset opens its own
    // send form as a takeover (its gates/review unchanged).
    var nonEvmPick by remember {
        mutableStateOf<WalletViewModel.NonEvmUi?>(null)
    }
    var pendingScannedMatch by remember { mutableStateOf<PaymentRequest?>(null) }
    var scannedNoChain by remember { mutableStateOf(false) }
    // BH-004: draft restored from in-memory VM state after
    // a lock; rememberSaveable still covers rotation.
    var recipient by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf(vm.preservedSendRecipient)
    }
    // G13: the amount lives in the keypad policy's two buffers
    // (token/fiat, one authoritative) — never a raw text field.
    var amountEntry by androidx.compose.runtime.saveable.rememberSaveable(stateSaver = com.bawa.wallet.ui.AmountEntrySaver) {
        mutableStateOf(vm.preservedSendAmount ?: AmountEntryState())
    }
    LaunchedEffect(recipient, amountEntry) {
        vm.preservedSendRecipient = recipient
        vm.preservedSendAmount = amountEntry
    }
    // G13/G15: scan-import locks (PaymentRequest flags). A
    // locked field renders read-only; "Start manual send" is
    // the only way back to an editable draft.
    var recipientLocked by remember { mutableStateOf(false) }
    var amountLocked by remember { mutableStateOf(false) }
    var tier by remember { mutableStateOf(FeeTier.NORMAL) }
    // DU-6: the fee tiers live in a sheet behind the form's
    // one fee line (presentation only — the tier state and
    // its use in prepare/MAX are B14's, unchanged).
    var showFeeSheet by remember { mutableStateOf(false) }
    // BUGFIX B2 (CORE-379): the draft fee estimate figure,
    // from the cached gas quote for this chain + tier. Null
    // until a quote has actually been read — the line then
    // shows the tier alone, never an invented figure.
    var draftFeeText by remember { mutableStateOf<String?>(null) }
    // R2 (gap #4): the same draft estimate as a raw figure,
    // so the form can quantify a gas shortfall ("Need ~X
    // more") instead of leaving it to a prepare failure.
    var draftFeeRaw by remember { mutableStateOf<BigInteger?>(null) }
    // C1: estimate-failed is its own pill state, distinct
    // from still-estimating (both used to show tier alone).
    var draftFeeFailed by remember { mutableStateOf(false) }
    // BH-011: a tier picked in the sheet keeps the sheet's
    // figure on the form — no immediate re-quote doubling it.
    var feeLatchTier by remember { mutableStateOf<FeeTier?>(null) }
    LaunchedEffect(asset?.chain?.chainId, asset?.contract, tier) {
        val a = asset
        if (a == null) {
            draftFeeText = null
            draftFeeRaw = null
            draftFeeFailed = false
            return@LaunchedEffect
        }
        fun render(quote: com.bawa.wallet.send.FeeQuote?) {
            draftFeeRaw = quote?.let {
                FeeOracle.draftEstimateWei(it, a.contract != null)
            }
            draftFeeText = quote?.let {
                "~" + formatTokenAmount(
                    FeeOracle.draftEstimateWei(it, a.contract != null),
                    a.chain.nativeDecimals, a.chain.nativeSymbol,
                )
            }
        }
        render(FeeOracle.cachedQuote(a.chain.chainId, tier))
        if (feeLatchTier == tier) {
            feeLatchTier = null
            draftFeeFailed = false
            return@LaunchedEffect
        }
        // Mega (Send gas audit): runCatching here swallowed
        // CancellationException, so when the asset/tier
        // changed mid-quote the cancelled effect still
        // render()ed the OLD chain's cached figure over the
        // new asset's fee line (and its shortfall maths).
        // Cancellation is not a quote failure (DL-036):
        // rethrow it and render only while still active.
        var failed = false
        val fresh = try {
            FeeOracle.quote(RpcClient(a.chain), tier)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
            FeeOracle.cachedQuote(a.chain.chainId, tier)
        }
        if (kotlinx.coroutines.currentCoroutineContext()
                .let { it[kotlinx.coroutines.Job]?.isActive != false }
        ) {
            render(fresh)
            draftFeeFailed = failed && fresh == null
        }
    }
    // Wave3: per-tier draft figures for the fee sheet, so
    // Slow/Standard/Fast are priced side by side instead
    // of a blind choice. Cached quotes render instantly;
    // opening the sheet reads all three tiers from one
    // history sample (FeeOracle.quotes). Failure keeps
    // whatever was cached — a tier with no read shows its
    // label alone, never an invented figure. The review's
    // prepared fee remains the authority.
    var feeSheetEstimates by remember {
        mutableStateOf<Map<FeeTier, String>>(emptyMap())
    }
    var feeSheetRawEstimates by remember {
        mutableStateOf<Map<FeeTier, BigInteger>>(emptyMap())
    }
    LaunchedEffect(showFeeSheet, asset?.chain?.chainId, asset?.contract) {
        val a = asset ?: return@LaunchedEffect
        fun renderAll(
            quotes: Map<FeeTier, com.bawa.wallet.send.FeeQuote?>,
        ) {
            feeSheetRawEstimates = quotes.mapNotNull { (tier, quote) ->
                quote?.let {
                    tier to FeeOracle.draftEstimateWei(it, a.contract != null)
                }
            }.toMap()
            feeSheetEstimates = quotes.mapNotNull { (tier, quote) ->
                quote?.let {
                    tier to "~" + formatTokenAmount(
                        FeeOracle.draftEstimateWei(it, a.contract != null),
                        a.chain.nativeDecimals, a.chain.nativeSymbol,
                    )
                }
            }.toMap()
        }
        renderAll(
            FeeTier.entries.associateWith {
                FeeOracle.cachedQuote(a.chain.chainId, it)
            },
        )
        if (!showFeeSheet) return@LaunchedEffect
        val fresh = try {
            FeeOracle.quotes(RpcClient(a.chain))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        if (fresh != null &&
            kotlinx.coroutines.currentCoroutineContext()
                .let { it[kotlinx.coroutines.Job]?.isActive != false }
        ) {
            renderAll(fresh)
        }
    }
    var stage by remember { mutableStateOf<SendStage>(SendStage.Form) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // B17: first-use scam gate (once ever, per surface) + Defense toggles.
    var gatePassed by remember { mutableStateOf(app.prefs.getBoolean(DefenseSettings.KEY_GATE_SEND, false)) }
    val screeningOn = app.prefs.getBoolean(DefenseSettings.KEY_SCREENING, true)
    val relationshipOn = app.prefs.getBoolean(DefenseSettings.KEY_RELATIONSHIP, true)
    // B17 review acknowledgements (token-contract recipient, failed screen).
    var ackTokenContract by remember { mutableStateOf(false) }
    var ackScreenFailure by remember { mutableStateOf(false) }
    // W2C2: the allowlist mode (opt-in, default off) + its
    // per-send acknowledgement and the Add-to-contacts editor
    // takeover (address to suggested name, from an ENS entry).
    val allowlistOn = app.prefs.getBoolean(DefenseSettings.KEY_ALLOWLIST, false)
    var ackAllowlist by remember { mutableStateOf(false) }
    var allowlistEditor by remember { mutableStateOf<Pair<String, String?>?>(null) }

    // Prefill from a scanned payment request, once. The
    // recipient and the locks apply immediately; the asset and
    // amount apply as soon as the named asset exists in the
    // list — here when it already has, otherwise in the
    // LaunchedEffect(assets) adoption below (F-01: this match
    // used to run only against the list as it stood at first
    // composition, so a late list silently lost both).
    remember {
        vm.pendingScanned?.let { req ->
            recipient = req.recipient
            recipientLocked = req.recipientLocked
            amountLocked = req.amountLocked
            if (!req.chainSpecified) {
                // G15 (GPT-03 §6): a payload that named no chain
                // never inherits one — the asset starts unset and
                // the user chooses explicitly.
                asset = null
                scannedNoChain = true
            } else {
                val match = sendScannedMatch(req, assets)
                if (match != null) {
                    asset = match
                    sendScannedAmountText(req, match)?.let { text ->
                        amountEntry = AmountEntryPolicy.fromTokenText(text)
                    }
                } else {
                    pendingScannedMatch = req
                }
            }
        }
        vm.pendingScanned = null
        // RETEST10H R-06: remember must not return Unit
        // (lint RememberReturnType); the latch value is
        // intentionally unread — the block still runs once.
        true
    }

    // F-01: late-arriving assets adoption, Swap.kt's
    // LaunchedEffect(assets) pattern (its lines 319–336).
    // Runs on every assets publication, but adopts only while
    // the user has not picked an asset themselves: a pending
    // scanned match wins (asset + prefilled amount, applied
    // once, then the request is consumed); otherwise the
    // initial/default asset is adopted while none is selected.
    // A chain-less scanned payload is exempt — its asset stays
    // unset until the user chooses (G15).
    LaunchedEffect(assets, nonEvmEntries) {
        if (userPickedAsset) return@LaunchedEffect
        val req = pendingScannedMatch
        if (req != null) {
            sendScannedMatch(req, assets)?.let { match ->
                asset = match
                sendScannedAmountText(req, match)?.let { text ->
                    amountEntry = AmountEntryPolicy.fromTokenText(text)
                }
                pendingScannedMatch = null
            }
        } else if (!scannedNoChain && initialAsset == null &&
            recipient.isBlank() &&
            amountEntry.buffer(amountEntry.authoritative).isEmpty()
        ) {
            // BH-005: re-decide the default as holdings land —
            // a cached zero-ETH first publication must not lock
            // the form while SOL/XRP is the real holding. Any
            // user input (recipient/amount/pick) stops this.
            val nonEvmDefault = sendDefaultNonEvm(nonEvmEntries, assets)
            if (nonEvmDefault != null) {
                nonEvmPick = nonEvmDefault
                vm.preservedNonEvmSendKey =
                    vm.nonEvmDraftKey(nonEvmDefault)
            } else {
                nonEvmPick = null
                asset = sendInitialAsset(null, assets)
            }
        } else if (asset == null && !scannedNoChain) {
            asset = sendInitialAsset(initialAsset, assets)
        }
    }

    // BH-004 residual: restore the non-EVM send takeover
    // after a lock (in-memory key only; the form draft
    // itself is seeded from the VM by the form). A
    // deliberate Back clears the key, so this never
    // re-hijacks the EVM form the user chose.
    LaunchedEffect(nonEvmEntries) {
        val key = vm.preservedNonEvmSendKey
        if (key != null && nonEvmPick == null) {
            nonEvmEntries.firstOrNull {
                vm.nonEvmDraftKey(it) == key
            }?.let {
                nonEvmPick = it
                userPickedAsset = true
            }
        }
    }

    // G14: the poisoning corpus — the address book plus
    // confirmed OUT counterparties from history. Both sources
    // are on-device reads that degrade to empty (no detectable
    // failure mode), so an empty corpus simply yields no match.
    val poisoningCorpus = remember(addressBook, history) {
        (addressBook.map { it.address } +
            history.filter { it.direction == Direction.OUT && !it.pending }
                .mapNotNull { it.counterparty })
            .distinct()
    }

    /**
     * The post-resolution half of the Review action: screening,
     * Defense recording, prepare, probe, then the Review stage.
     * Shared by the form's Review button and by the poisoning
     * takeover's Continue — the takeover defers exactly this
     * work until its acknowledgement, and the two paths cannot
     * drift. (A suspend lambda, not a local suspend fun, for
     * compiler-version safety.)
     */
    val finishReview: suspend (AssetRow, String, BigInteger, Boolean) -> Unit =
        { a, resolved, raw, poisoningAcknowledged ->
        // F-01 (functional review): the resolved recipient
        // (typed or ENS) is
        // zero-checked here, before screening/prepare, for
        // native AND token sends — the token prepare target
        // is the contract, so this is the last place the
        // recipient is visible as itself. SendService
        // re-checks the calldata word (defence in depth,
        // covers BatchSend too).
        if (AddressValidation.isZeroAddress(resolved)) {
            throw SendBlockedException(
                "The zero address can't receive funds — " +
                    "anything sent there is lost. Check the address.",
            )
        }
        // Defense System: a toggled-off check is not run at all.
        val screen = if (screeningOn) {
            a.contract?.let { TokenScreen.screen(a.chain.chainId, it) }
        } else {
            null
        }
        // G5 addendum: a native send has no
        // token contract to screen, so the
        // screen that runs is the recipient
        // screen — the Defense report's
        // "Token & recipient screening" row
        // has covered both from the start.
        val recipientScreen = if (screeningOn && a.contract == null) {
            AddressScreen.screen(a.chain.chainId, resolved)
        } else {
            null
        }
        // G5: the Defense report's "last
        // result" — recorded when a screen
        // actually runs, never fabricated.
        // Both paths write through the one
        // DefenseRecording mapping, so a
        // failed screen records its failure
        // identically on either path.
        val ranScreen = screen ?: recipientScreen
        if (ranScreen != null) {
            val rec = DefenseRecording.entryFor(
                ranScreen, System.currentTimeMillis(),
            )
            app.prefs.edit()
                .putLong(DefenseSettings.KEY_LAST_SCREEN_AT, rec.atMillis)
                .putString(DefenseSettings.KEY_LAST_SCREEN_LEVEL, rec.level)
                .putString(DefenseSettings.KEY_LAST_SCREEN_FLAGS, rec.flags)
                .putString(DefenseSettings.KEY_LAST_SCREEN_FAILURE, rec.failure)
                .apply()
        }
        val from = vm.address.value ?: throw IllegalStateException("Wallet locked.")
        val intent = if (a.contract == null) {
            app.sendService.prepare(a.chain, from, resolved, raw, ByteArray(0), tier)
        } else {
            app.sendService.prepare(
                a.chain, from, a.contract, BigInteger.ZERO,
                Erc20.transferData(resolved, raw), tier,
            )
        }
        // B17 send guard: probe the recipient for token-contract shape.
        val probe = RecipientProbe.probe(RpcClient(a.chain), resolved)
        ackTokenContract = false
        ackScreenFailure = false
        // W2C2: the acknowledgement is per-send — a new review
        // starts unacknowledged, always.
        ackAllowlist = false
        stage = SendStage.Review(
            intent, screen, resolved, formatTokenAmountExact(raw, a.decimals, a.symbol), raw, probe,
            poisoningAcknowledged, recipientScreen,
        )
    }

    // G4 (verification fix, 3 Dec 2026): the result stage is a
    // full-screen takeover. TxResultContent owns a verticalScroll;
    // nested inside this screen's scrolling form column it was
    // measured with infinite height and crashed the moment a send
    // broadcast (found by the Anvil E2E + B25 regression). It
    // renders instead of the form, never inside it.
    (stage as? SendStage.Result)?.let { s ->
        TxResultScreen(
            vm = vm,
            chain = s.chain,
            hash = s.hash,
            amountLabel = stringResource(R.string.send_intended_amount),
            amountText = s.amountText,
            recipientLabel = stringResource(R.string.send_recipient),
            recipientText = s.recipient,
            feeText = s.feeText,
            expectedTo = s.expectedTo,
            expectedValue = s.expectedValue,
            expectedDataHex = s.expectedDataHex,
            startedAtMillis = s.startedAtMillis,
            onDone = onBack,
            onAddNote = onAddNote,
            // GP-B (§3.12): the proven-failed retry returns to
            // the form stage. The draft (asset, recipient,
            // amount, tier) lives in this screen's state, above
            // the stage switch, so it survives the round-trip
            // intact; the form's Review re-runs finishReview —
            // screening, probe and a FRESH prepare — so the
            // failed attempt's signed payload is never reused.
            onRetry = { stage = SendStage.Form },
            onConfirmed = { vm.refreshAll() },
            // W2C1 (Q4): plain sends are in replacement scope.
            allowReplacement = true,
        )
        return
    }

    // G14: the both-ends lookalike takeover — a full-screen
    // stage like Result, rendered instead of the form/review.
    (stage as? SendStage.Poisoning)?.let { s ->
        Column(
            modifier = Modifier.fillMaxSize().padding(Spacing.lg).verticalScroll(rememberScrollState()),
        ) {
            // QA2-007: this button invokes the screen's exit,
            // so it follows the root's tab-root rule; the
            // stage's own Edit path back to the form remains.
            HouseBigTitleHeader(
                title = stringResource(R.string.send_title),
                onBack = if (!isTabRoot) onBack else null,
            )
            error?.let {
                Text(
                    it,
                    // Wave25: bare error bodyMedium.
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    // D5 a11y: form errors announce.
                    modifier = Modifier.semantics {
                        liveRegion =
                            androidx.compose.ui.semantics.LiveRegionMode.Assertive
                    },
                )
            }
            Spacer(Modifier.height(Spacing.md))
            PoisoningTakeoverContent(
                match = s.match,
                busy = busy,
                onEdit = { stage = SendStage.Form },
                onContinue = {
                    val a = asset
                    if (a != null) {
                        busy = true; error = null
                        scope.launch {
                            try {
                                finishReview(a, s.resolved, s.rawAmount, true)
                            } catch (e: Exception) {
                                // QA-002: node text never reaches
                                // the surface — the classified
                                // plain-language line does.
                                error = SendErrorPresentation.prepareLine(
                                    e.message, a.chain.nativeSymbol,
                                ).resolve(context)
                                stage = SendStage.Form
                            } finally {
                                busy = false
                            }
                        }
                    }
                },
            )
        }
        return
    }

    // W2C2: the Add-to-contacts editor, hosted here so the send
    // continues in place — on save, the contacts flow updates,
    // the review's verdict recomputes, and the gate block
    // clears without the draft ever being discarded.
    allowlistEditor?.let { (address, suggestedName) ->
        ContactEditorContent(
            initial = null,
            initialName = suggestedName ?: "",
            initialAddress = address,
            onSave = { name, note, addresses ->
                vm.saveContact(null, name, note, addresses)
                allowlistEditor = null
            },
            onDelete = null,
            onBack = { allowlistEditor = null },
        )
        return
    }

    // G31 / W4-13: the batch overlay is a full-screen takeover
    // like Result/Poisoning — BatchSendContent owns a scrolling
    // column, so it renders instead of this screen's column.
    if (showBatch && sendToManyOn) {
        BatchSendScreen(
            vm = vm,
            initialAsset = asset,
            onBack = { showBatch = false },
        )
        return
    }

    // BH-005: non-EVM send takeover — only past the same
    // scam gate / watch state the EVM form enforces.
    val pickedNonEvm = nonEvmPick
    if (pickedNonEvm != null && gatePassed && watching == null &&
        stage is SendStage.Form
    ) {
        NonEvmScreen(
            vm = vm,
            item = pickedNonEvm,
            initialMode = NonEvmInitialMode.SEND,
            onBack = {
                // Back lands on the EVM form, explicitly chosen
                // now — the default must not re-hijack it.
                nonEvmPick = null
                vm.preservedNonEvmSendKey = null
                userPickedAsset = true
                if (asset == null) asset = sendInitialAsset(null, assets)
            },
        )
        return
    }

    // B3: pinned Review — the action lives above the nav,
    // naming the missing step while disabled. Logic unchanged.
    // RETEST10H: same plain-decimal grammar as submission —
    // a restored scientific-notation buffer must not read
    // as above-zero here while submissionRaw refuses it.
    val amountAboveZero = com.bawa.wallet.qr.PlainDecimal
        .parse(amountEntry.buffer(amountEntry.authoritative))
        ?.signum()?.let { it > 0 } ?: false
    val onReviewClick: () -> Unit = review@{
            if (busy) return@review // B5 double-submit guard
            val a = asset ?: return@review
            busy = true; error = null
            scope.launch {
                try {
                    // IMPORTEDB8 (R10): a chain-qualified
                    // recipient (ERC-7828) is parsed
                    // first — its qualifier must match
                    // this send's chain or the send is
                    // refused by name; it is never
                    // retargeted. The target then
                    // routes by TLD: .eth → ENS,
                    // .bnb/.arb → SPACE ID, .sns/.sol
                    // → refused (Solana names), a bare
                    // address → itself.
                    val parsed = com.bawa.wallet.send.ChainQualifiedAddress
                        .parse(recipient)
                    val target = when (parsed) {
                        is com.bawa.wallet.send.ChainQualifiedAddress.Parsed.Invalid ->
                            throw IllegalStateException(parsed.reason)
                        is com.bawa.wallet.send.ChainQualifiedAddress.Parsed.Qualified -> {
                            if (parsed.chainId != a.chain.chainId) {
                                throw IllegalStateException(
                                    com.bawa.wallet.send.ChainQualifiedAddress
                                        .chainMismatchReason(
                                            parsed.chainId, a.chain.chainId, a.chain.name,
                                        ),
                                )
                            }
                            parsed.target
                        }
                        is com.bawa.wallet.send.ChainQualifiedAddress.Parsed.Plain ->
                            parsed.target
                    }
                    val resolved = when {
                        com.bawa.wallet.send.NameServices.isName(target) ->
                            com.bawa.wallet.send.NameServices
                                .resolveForEvm(target, a.chain)
                        AddressValidation.isValidEvmAddress(target) -> target
                        else -> throw IllegalStateException("Recipient is not a valid address or ENS name.")
                    }
                    // G13: submission reads the
                    // entry's authoritative buffer —
                    // exact parseAmount in token mode,
                    // the policy's exact division in
                    // fiat mode.
                    val raw = AmountEntryPolicy.submissionRaw(
                        amountEntry, a.decimals, a.usdPrice, fiatDisplay.rate,
                    ) ?: throw IllegalStateException("Enter a valid amount.")
                    if (raw.signum() <= 0) throw IllegalStateException("Amount must be above zero.")
                    // G14: the poisoning check runs
                    // on the resolved recipient, before
                    // any screening or prepare work. A
                    // both-ends lookalike diverts to
                    // the takeover; the rest of the
                    // flow runs only after its
                    // acknowledgement.
                    val poisoningMatch = Poisoning.classify(
                        resolved, poisoningCorpus, Poisoning.Family.EVM,
                    )
                    if (poisoningMatch != null && poisoningMatch.bothEnds) {
                        stage = SendStage.Poisoning(poisoningMatch, resolved, raw)
                    } else {
                        finishReview(a, resolved, raw, false)
                    }
                } catch (e: Exception) {
                    // QA-002: classified presentation,
                    // never the raw node text.
                    error = SendErrorPresentation.prepareLine(
                        e.message, a.chain.nativeSymbol,
                    ).resolve(context)
                } finally {
                    busy = false
                }
            }
    }
    // R2 (H14, review pinning): the review's derived figures
    // and its ONE confirm action are computed here, above the
    // scroll column, so Confirm + swipe + Back can pin in the
    // thumb zone below it instead of sitting below the fold
    // inside the scroll (the recorded H14 gap). The scroll
    // branch renders the review content from these same
    // values; enablement and execution are the shipped ones,
    // moved, not changed.
    val reviewHaptics = rememberHapticPerformer()
    val reviewStage = stage as? SendStage.Review
    val reviewAsset = if (reviewStage != null) asset else null
    val reviewNativeRow = reviewAsset?.let { a ->
        assets.firstOrNull { it.chain.chainId == a.chain.chainId && it.contract == null }
    }
    val reviewFeeRaw = if (reviewStage != null) {
        reviewStage.intent.gasLimit * reviewStage.intent.maxFeePerGas +
            reviewStage.intent.l1FeeOrZero
    } else {
        null
    }
    val reviewAmountUsd = if (reviewStage != null && reviewAsset != null) {
        reviewAsset.usdPrice?.let { price ->
            java.math.BigDecimal(reviewStage.rawAmount)
                .divide(java.math.BigDecimal.TEN.pow(reviewAsset.decimals)) * price
        }
    } else {
        null
    }
    val reviewFeeUsd = if (reviewFeeRaw != null && reviewAsset != null) {
        reviewNativeRow?.usdPrice?.let { price ->
            java.math.BigDecimal(reviewFeeRaw)
                .divide(java.math.BigDecimal.TEN.pow(reviewAsset.chain.nativeDecimals)) * price
        }
    } else {
        null
    }
    val reviewScreenBlocked = reviewStage?.screen?.failure == FailureKind.PERMANENT
    val reviewAllowlistVerdict = if (reviewStage != null && reviewAsset != null) {
        com.bawa.wallet.send.AllowlistPolicy.evaluate(
            recipient = reviewStage.recipient,
            chainId = reviewAsset.chain.chainId,
            contacts = contacts.flatMap { contact ->
                contact.addresses.map {
                    com.bawa.wallet.send.AllowlistPolicy.ContactTrust(
                        it.address, it.chainId,
                    )
                }
            },
            ownAccounts = accounts.map { it.address },
            confirmedOut = history
                .filter { it.direction == Direction.OUT && !it.pending }
                .mapNotNull { it.counterparty }
                .toSet(),
        )
    } else {
        null
    }
    val reviewAllowlistFires = reviewAllowlistVerdict != null &&
        com.bawa.wallet.send.AllowlistPolicy.gateFires(
            allowlistOn, reviewAllowlistVerdict,
        )
    val reviewConfirmEnabled = reviewStage != null && reviewAsset != null &&
        reviewFeeRaw != null && reviewAllowlistVerdict != null && !busy &&
        (reviewStage.probe !is RecipientProbeResult.TokenContract || ackTokenContract) &&
        (!reviewScreenBlocked || ackScreenFailure) &&
        (!reviewAllowlistFires || ackAllowlist)
    val executeReviewSend: () -> Unit = execute@{
        val s = reviewStage ?: return@execute
        val a = reviewAsset ?: return@execute
        val feeRaw = reviewFeeRaw ?: return@execute
        val feeUsd = reviewFeeUsd
        val amountUsd = reviewAmountUsd
        if (busy) return@execute // B5 double-submit guard
        busy = true; error = null
        scope.launch {
            try {
                vm.requireStepUp(
                    "send",
                    amountUsd?.let {
                        com.bawa.wallet.ui.StepUpValue.Priced(it)
                    } ?: com.bawa.wallet.ui.StepUpValue.Unpriceable,
                )
                val hash = app.sendService.execute(
                    a.chain, s.intent, vm.currentSigner(),
                )
                vm.notePendingHash(a.chain.chainId, hash)
                vm.recordJournalSend(a.chain, a, s.rawAmount, s.recipient, hash)
                reviewHaptics.perform(Haptics.Action.BROADCAST)
                stage = SendStage.Result(
                    hash = hash,
                    chain = a.chain,
                    recipient = s.recipient,
                    amountText = s.amountText,
                    feeText = formatTokenAmountExact(feeRaw, a.chain.nativeDecimals, a.chain.nativeSymbol) +
                        (feeUsd?.let {
                            context.getString(
                                R.string.send_fee_approx_suffix, usdText(it, fiatDisplay),
                            )
                        } ?: ""),
                    expectedTo = s.intent.to,
                    expectedValue = s.intent.value,
                    expectedDataHex = Hex.bytesToHex(s.intent.data),
                    startedAtMillis = System.currentTimeMillis(),
                )
            } catch (e: Exception) {
                if (e is SendBlockedException) {
                    reviewHaptics.perform(Haptics.Action.BLOCKED)
                }
                // QA-002 + R2 outcome-unknown: the broadcast
                // leg's classified line (see SendErrorPolicy).
                error = SendErrorPresentation.broadcastLine(
                    e.message, a.chain.nativeSymbol,
                ).resolve(context)
            } finally {
                busy = false
            }
        }
    }
    // BH-306: shortfall hoisted so it pins above the keypad.
        val shortfallAsset = asset
        val enteredRaw = shortfallAsset?.let {
            AmountEntryPolicy.submissionRaw(
                amountEntry, it.decimals, it.usdPrice, fiatDisplay.rate,
            )
        }
        val shortfallLine = if (shortfallAsset != null && enteredRaw != null &&
            enteredRaw.signum() > 0
        ) {
            if (shortfallAsset.contract == null) {
                draftFeeRaw?.let { fee ->
                    com.bawa.wallet.ui.MoneyScreensPolicy.shortfallLine(
                        enteredRaw + fee,
                        shortfallAsset.rawBalance,
                        shortfallAsset.chain.nativeDecimals,
                        shortfallAsset.chain.nativeSymbol,
                    )
                } ?: com.bawa.wallet.ui.MoneyScreensPolicy.shortfallLine(
                    enteredRaw,
                    shortfallAsset.rawBalance,
                    shortfallAsset.decimals,
                    shortfallAsset.symbol,
                )
            } else {
                com.bawa.wallet.ui.MoneyScreensPolicy.shortfallLine(
                    enteredRaw,
                    shortfallAsset.rawBalance,
                    shortfallAsset.decimals,
                    shortfallAsset.symbol,
                ) ?: draftFeeRaw?.let { fee ->
                    val nativeRow = assets.firstOrNull {
                        it.chain.chainId == shortfallAsset.chain.chainId &&
                            it.contract == null
                    }
                    nativeRow?.let {
                        com.bawa.wallet.ui.MoneyScreensPolicy.shortfallLine(
                            fee,
                            it.rawBalance,
                            shortfallAsset.chain.nativeDecimals,
                            shortfallAsset.chain.nativeSymbol,
                        )
                    }
                }
            }
        } else {
            null
        }
    Column(
        modifier = Modifier.fillMaxSize()
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm).imePadding(),
    ) {
    Column(
        modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
    ) {
        // Spec 23 Dec: centred "Send <SYM>", back chevron
        // left. QA2-007: no back affordance at a tab root.
        Box(
            modifier = Modifier.fillMaxWidth()
                .heightIn(min = SizeTokens.TouchTarget),
            contentAlignment = Alignment.Center,
        ) {
            if (!isTabRoot) {
                HouseIconButton(
                    icon = AppIcons.ChevronLeftOutline,
                    contentDescription = stringResource(R.string.common_back),
                    onClick = onBack,
                    modifier = Modifier.align(Alignment.CenterStart),
                )
            }
            Text(
                if (asset != null) {
                    stringResource(R.string.send_title_symbol, asset!!.symbol)
                } else {
                    stringResource(R.string.send_title)
                },
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.padding(horizontal = SizeTokens.TouchTarget)
                    .semantics { heading() },
            )
        }
        // R2 (H14): in Review the error renders in the pinned
        // action block, where the confirm tap happens.
        if (stage !is SendStage.Review) {
            error?.let {
                Text(
                    it,
                    // Wave25: bare error bodyMedium.
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    // D5 a11y: form errors announce.
                    modifier = Modifier.semantics {
                        liveRegion =
                            androidx.compose.ui.semantics.LiveRegionMode.Assertive
                    },
                )
            }
        }

        // G31: the watch-only explanatory state — before the
        // scam gate, because there is nothing here to gate:
        // this account cannot send at all.
        if (watching != null) {
            Spacer(Modifier.height(Spacing.md))
            watching?.let { WatchOnlyNoticeContent(it.name) }
            return@Column
        }

        if (!gatePassed) {
            // B17 first-use scam gate: no way past except the checkbox.
            ScamGateContent(
                surface = "send",
                onConfirm = {
                    app.prefs.edit().putBoolean(DefenseSettings.KEY_GATE_SEND, true).apply()
                    gatePassed = true
                },
            )
            return@Column
        }

        when (val s = stage) {
            SendStage.Form -> {
                // G14: keep the history corpus chain-correct for
                // the selected asset.
                LaunchedEffect(asset) { asset?.let { vm.loadHistory(it.chain) } }
                // R2 (recipient-first, reference live pattern):
                // who it goes to is the first question; the
                // asset selector follows, then the amount.
                // Same states, same checks — order only.
                if (showContacts && addressBook.isNotEmpty() && !recipientLocked) {
                    // DU-6 (§5.3): the "To" section leads with
                    // the contact chips row — the B21 picker,
                    // moved above the field it fills.
                    Spacer(Modifier.height(Spacing.md))
                    SendContactChips(
                        entries = addressBook,
                        onPick = { recipient = it.address },
                    )
                }
                if (recipientLocked) {
                    // G13/G15: a scanned recipient is read-only —
                    // the grouped block, the lock note, and the
                    // one way back to a manual send.
                    Spacer(Modifier.height(Spacing.sm))
                    AddressBlock(recipient)
                    Spacer(Modifier.height(Spacing.sm))
                    NoteRow(stringResource(R.string.send_scanned_recipient_locked))
                    HouseTextButton(
                        label = stringResource(R.string.send_start_manual),
                        onClick = {
                            recipient = ""
                            amountEntry = AmountEntryPolicy.reset()
                            // F-01: discarding the import is a
                            // user choice — the adoption effect
                            // must not re-select an asset or
                            // re-apply the scanned match after it.
                            userPickedAsset = true
                            pendingScannedMatch = null
                            asset = null
                            recipientLocked = false
                            amountLocked = false
                            error = null
                        },
                    )
                } else {
                    // DS-3 (X6): house chrome only — the
                    // field's value path is the shipped one
                    // (typing and the paste button beside it
                    // write the same `recipient` state, UI2-4),
                    // and the screen's error line stays the
                    // stage-level line it is (it serves the
                    // form, review and poisoning stages alike,
                    // so it is not this field's error).
                    // Spec 23 Dec smooth Send (image anatomy):
                    // label above, outlined field, placeholder,
                    // Paste + contacts + scan inside.
                    Spacer(Modifier.height(Spacing.md))
                    SendFieldLabel(stringResource(R.string.send_address_or_domain))
                    Spacer(Modifier.height(Spacing.sm))
                    HouseOutlinedField(
                        value = recipient, onValueChange = { recipient = it },
                        singleLine = true,
                        placeholder = stringResource(R.string.send_search_or_enter),
                        onFocusChange = { if (it) showKeypad = false },
                        trailingIcon = {
                            Row(verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) androidx.compose.ui.Alignment.Top else androidx.compose.ui.Alignment.CenterVertically) {
                                // UI2-4 (AUD-093): paste, beside
                                // Scan. The tap reads the
                                // clipboard ONCE and writes
                                // through PastePolicy into the
                                // same `recipient` state the
                                // field's onValueChange writes —
                                // the live one-end poisoning
                                // classification below, ENS
                                // resolution, the probe, the
                                // Review path's both-ends
                                // takeover, the allowlist gate
                                // and Defense recording all
                                // consume that one state, so a
                                // pasted address passes through
                                // every check a typed one does,
                                // by construction. A blank
                                // clipboard is a no-op (the
                                // policy returns null) rather
                                // than clearing a typed
                                // recipient.
                                HouseTextButton(
                                    label = stringResource(R.string.send_paste),
                                    testTag = "send-paste",
                                    onClick = {
                                        val pasted = PastePolicy.pastedRecipient(
                                            clipboard.getText()?.text,
                                        )
                                        if (pasted != null) {
                                            recipient = pasted
                                        } else {
                                            error = context.getString(R.string.send_nothing_to_paste)
                                        }
                                    },
                                )
                                // Connect3h: Scan is the QR icon
                                // button (labelled for a11y) —
                                // Paste + Scan as two text
                                // buttons squeezed the address
                                // input at 320dp.
                                HouseIconButton(
                                    icon = AppIcons.Users,
                                    contentDescription = stringResource(R.string.send_contacts),
                                    testTag = "send-contacts",
                                    onClick = { showContacts = !showContacts },
                                )
                                HouseIconButton(
                                    icon = AppIcons.QrCode,
                                    contentDescription = stringResource(R.string.send_scan),
                                    testTag = "send-scan",
                                    onClick = onScanRequest,
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                            .heightIn(min = SizeTokens.ButtonHeight)
                            .testTag("send-recipient-field"),
                    )
                    // G14: the one-end lookalike banner, live on
                    // the form while a valid EVM address is typed.
                    val trimmedRecipient = recipient.trim()
                    val oneEndMatch = if (AddressValidation.isValidEvmAddress(trimmedRecipient)) {
                        Poisoning.classify(trimmedRecipient, poisoningCorpus, Poisoning.Family.EVM)
                            ?.takeIf { !it.bothEnds }
                    } else {
                        null
                    }
                    // BH-002/305/512: name the exact problem —
                    // invalid/short/truncated, zero address
                    // (burn), or the user's own address.
                    val recipientDiagnosis = com.bawa.wallet.ui
                        .RecipientShapePolicy.diagnosis(
                            trimmedRecipient,
                            amountAboveZero = amountAboveZero,
                            ownAddress = myAddress,
                        )
                    // Anatomy integration VH-202: the diagnosis
                    // line's slot is RESERVED (one bodyMedium
                    // line + its spacer) whether or not a
                    // diagnosis is showing, so an invalid
                    // recipient never shifts the asset/amount/
                    // keypad anatomy +35dp under the finger.
                    // A long safety line (zero address, font
                    // 2.0) still wraps and grows past the
                    // reserve — safety text is never truncated
                    // to fit the slot.
                    Spacer(Modifier.height(Spacing.sm))
                    Box(
                        modifier = Modifier.fillMaxWidth().heightIn(
                            min = with(
                                androidx.compose.ui.platform.LocalDensity.current,
                            ) {
                                MaterialTheme.typography.bodyMedium
                                    .lineHeight.toDp()
                            },
                        ),
                    ) {
                    if (recipientDiagnosis !=
                        com.bawa.wallet.ui.RecipientShapePolicy
                            .Diagnosis.NONE
                    ) {
                        Text(
                            stringResource(
                                when (recipientDiagnosis) {
                                    com.bawa.wallet.ui
                                        .RecipientShapePolicy
                                        .Diagnosis.ZERO_ADDRESS ->
                                        R.string.send_zero_address
                                    com.bawa.wallet.ui
                                        .RecipientShapePolicy
                                        .Diagnosis.OWN_ADDRESS ->
                                        R.string.send_own_wallet
                                    else -> R.string.send_invalid_recipient
                                },
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (recipientDiagnosis ==
                                com.bawa.wallet.ui
                                    .RecipientShapePolicy
                                    .Diagnosis.OWN_ADDRESS
                            ) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                            modifier = Modifier.testTag("send-recipient-invalid"),
                        )
                    }
                    }
                    if (oneEndMatch != null) {
                        Spacer(Modifier.height(Spacing.sm))
                        PoisoningOneEndBanner(oneEndMatch)
                    }
                }
                Spacer(Modifier.height(Spacing.md))
                SendAssetSelector(
                    asset = asset,
                    assets = assets,
                    nonEvm = nonEvmEntries,
                    onSelect = { userPickedAsset = true; asset = it },
                    onSelectNonEvm = {
                        userPickedAsset = true
                        nonEvmPick = it
                        vm.preservedNonEvmSendKey =
                            vm.nonEvmDraftKey(it)
                    },
                    onRetry = { vm.refreshAll() },
                )
                // Amount hero (U3, G13): the number is the point
                // of this screen — now entered on the wallet's
                // own keypad with the denomination toggle.
                // SIMP: 16 dp (the closed spacing scale's step)
                // and the label in sentence case, like every
                // other label in the house (DESIGN's casing
                // rule) — the symbol still names the unit.
                Spacer(Modifier.height(Spacing.sm))
                val heroAsset = asset
                val (heroText, heroSecondary) = if (heroAsset != null) {
                    amountDisplayTexts(
                        state = amountEntry,
                        decimals = heroAsset.decimals,
                        usdPrice = heroAsset.usdPrice,
                        fxRate = fiatDisplay.rate,
                        symbol = heroAsset.symbol,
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
                // Spec 23 Dec smooth Send (image anatomy):
                // Amount label, outlined field with symbol +
                // Max inside, ≈ fiat line under, gas quiet
                // line, keypad on tap pinned above Next.
                Spacer(Modifier.height(Spacing.md))
                SendFieldLabel(stringResource(R.string.send_amount_label))
                Spacer(Modifier.height(Spacing.sm))
                val onMaxClick: () -> Unit = {
                    val a = asset
                    // BH-011: MAX at zero explains itself.
                    val maxNote = a?.let {
                        com.bawa.wallet.ui.BatchGPolicy
                            .maxFeedback(
                                it.rawBalance.signum() == 0,
                                it.symbol,
                            )
                    }
                    if (maxNote != null) {
                        error = maxNote
                    } else if (a != null && !busy) {
                        if (a.contract != null) {
                            amountEntry = AmountEntryPolicy.setMax(
                                amountEntry, a.rawBalance.toDecimalText(a.decimals),
                            )
                        } else {
                            busy = true
                            scope.launch {
                                try {
                                    val from = vm.address.value
                                        ?: throw IllegalStateException("Wallet locked.")
                                    val max = app.sendService.maxSendableNative(a.chain, from, tier)
                                    amountEntry = AmountEntryPolicy.setMax(
                                        amountEntry, max.toDecimalText(a.decimals),
                                    )
                                } catch (e: Exception) {
                                    error = SendErrorPresentation.prepareLine(
                                        e.message, a.chain.nativeSymbol,
                                    ).resolve(context)
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    }
                }
                HouseOutlinedField(
                    value = heroText,
                    onValueChange = {},
                    readOnly = true,
                    placeholder = stringResource(
                        R.string.send_amount_placeholder, asset?.symbol ?: "",
                    ),
                    onFocusChange = { if (it && !amountLocked) showKeypad = true },
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                asset?.symbol ?: "",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (!amountLocked) {
                                HouseTextButton(
                                    label = stringResource(R.string.send_max),
                                    testTag = "send-max",
                                    onClick = onMaxClick,
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                        .heightIn(min = SizeTokens.ButtonHeight)
                        .testTag("send-amount-field"),
                )
                // ≈ fiat line, slot reserved (VH-203: font
                // scale aware) + denomination toggle chip.
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(
                        min = maxOf(
                            SizeTokens.TouchTarget / 2,
                            with(androidx.compose.ui.platform.LocalDensity.current) {
                                MaterialTheme.typography.bodyMedium.lineHeight.toDp()
                            },
                        ),
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        heroSecondary ?: ("≈ " + usdText(java.math.BigDecimal.ZERO, fiatDisplay)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f).testTag("send-amount-fiat"),
                    )
                    if (asset?.usdPrice != null && !amountLocked) {
                        HouseTextButton(
                            label = if (amountEntry.mode ==
                                com.bawa.wallet.ui.AmountMode.FIAT
                            ) {
                                asset!!.symbol
                            } else {
                                fiatDisplay.currency.code
                            },
                            testTag = "send-denom-toggle",
                            onClick = {
                                amountEntry = AmountEntryPolicy.toggle(
                                    amountEntry,
                                    if (amountEntry.mode ==
                                        com.bawa.wallet.ui.AmountMode.FIAT
                                    ) {
                                        com.bawa.wallet.ui.AmountMode.TOKEN
                                    } else {
                                        com.bawa.wallet.ui.AmountMode.FIAT
                                    },
                                )
                            },
                        )
                    }
                }
                // Gas quiet line (tier sheet unchanged).
                run {
                    val feeAsset = asset
                    val nativePrice = feeAsset?.let { a ->
                        if (a.contract == null) {
                            a.usdPrice
                        } else {
                            assets.firstOrNull {
                                it.chain.chainId == a.chain.chainId &&
                                    it.contract == null
                            }?.usdPrice
                        }
                    }
                    val feeFiatText = if (feeAsset != null &&
                        draftFeeRaw != null && nativePrice != null
                    ) {
                        usdText(
                            java.math.BigDecimal(draftFeeRaw)
                                .movePointLeft(feeAsset.chain.nativeDecimals)
                                .multiply(nativePrice),
                            fiatDisplay,
                        )
                    } else {
                        null
                    }
                    SendFeeLine(tier = tier,
                        estimateText = draftFeeText,
                        fiatText = feeFiatText,
                        unavailable = draftFeeFailed,
                        danger = shortfallLine != null,
                        onClick = { showFeeSheet = true },
                    )
                }
                // C1: the gas pill lives in the amount hero
                // (feeContent above), not below the pad.
                // R2 (gap #4): quantified shortfall on the
                // form — amount (+ draft fee for a native
                // send; the fee alone against the native
                // balance for a token send) versus what is
                // held. D5: it also blocks the pinned CTA
                // by name; the "~" carries the
                // draft fee's estimate honesty.
                if (showFeeSheet) {
                    SendFeeSheet(
                        current = tier,
                        estimates = feeSheetEstimates,
                        fiatEstimates = run {
                            val a = asset
                            val price = a?.let {
                                if (it.contract == null) it.usdPrice else assets
                                    .firstOrNull { row ->
                                        row.chain.chainId == it.chain.chainId &&
                                            row.contract == null
                                    }?.usdPrice
                            }
                            if (a == null || price == null) {
                                emptyMap()
                            } else {
                                feeSheetRawEstimates.mapValues { (_, raw) ->
                                    usdText(
                                        java.math.BigDecimal(raw)
                                            .movePointLeft(a.chain.nativeDecimals)
                                            .multiply(price),
                                        fiatDisplay,
                                    )
                                }
                            }
                        },
                        onDismiss = { showFeeSheet = false },
                        onSelect = {
                            feeLatchTier = it
                            tier = it
                            showFeeSheet = false
                        },
                    )
                }
                Spacer(Modifier.height(Spacing.sm))
            }

            is SendStage.Review -> {
                // RETEST10H SA-26: review state can outlive the
                // selected asset across account/network changes.
                // Render a clean recovery state instead of
                // force-unwrapping review inputs.
                val a = asset
                val feeRaw = reviewFeeRaw
                val allowlistVerdict = reviewAllowlistVerdict
                if (a == null || feeRaw == null || allowlistVerdict == null) {
                    HouseStateBlock(
                        heading = stringResource(R.string.send_review_unavailable),
                        detail = stringResource(R.string.send_review_unavailable_detail),
                        actionLabel = stringResource(R.string.send_back),
                        actionTestTag = "send-review-unavailable-back",
                        onAction = { stage = SendStage.Form },
                    )
                } else {
                LaunchedEffect(s.recipient) { vm.loadHistory(a.chain) }
                // R2 (H14): figures hoisted above the scroll
                // column (reviewFeeRaw & friends) so the
                // pinned actions share them.
                val l1FeeKnown = s.intent.l1Fee
                val amountUsd = reviewAmountUsd
                val feeUsd = reviewFeeUsd
                val (relText, relLevel) = when {
                    !relationshipOn ->
                        stringResource(R.string.send_history_check_off) to ScreenLevel.SAFE
                    s.recipient.equals(myAddress, ignoreCase = true) ->
                        stringResource(R.string.send_own_wallet) to ScreenLevel.SAFE
                    else -> {
                        val n = history.count {
                            it.direction == Direction.OUT &&
                                it.counterparty?.equals(s.recipient, ignoreCase = true) == true
                        }
                        if (n > 0) {
                            androidx.compose.ui.res.pluralStringResource(
                                R.plurals.send_sent_to_address_before, n, n,
                            ) to ScreenLevel.SAFE
                        } else {
                            stringResource(R.string.send_first_time_address) to ScreenLevel.CAUTION
                        }
                    }
                }
                val screenBlocked = reviewScreenBlocked
                val allowlistFires = reviewAllowlistFires
                SendReviewContent(
                    // MK-2: the review's visual anchors.
                    symbol = a.symbol,
                    contract = a.contract,
                    accountAddress = myAddress ?: "",
                    // S6-2: the device-trust signing banner.
                    deviceTrustBanner = com.bawa.wallet.ui.DeviceTrustPolicy.signingBannerText(deviceTrustState),
                    deviceTrustBlocked = deviceTrustState.verdict == com.bawa.wallet.ui.DeviceTrustVerdict.BLOCK_SIGNING,
                    recipient = s.recipient,
                    amountText = s.amountText,
                    amountUsdText = amountUsd?.let { usdText(it, fiatDisplay) },
                    chainName = a.chain.name,
                    chainId = a.chain.chainId,
                    feeText = formatTokenAmountExact(feeRaw, a.chain.nativeDecimals, a.chain.nativeSymbol) +
                        (feeUsd?.let {
                            stringResource(R.string.send_fee_approx_suffix, usdText(it, fiatDisplay))
                        } ?: "") +
                        (if (l1FeeKnown != null && l1FeeKnown.signum() > 0) {
                            stringResource(
                                R.string.send_fee_incl_l1,
                                formatTokenAmountExact(l1FeeKnown, a.chain.nativeDecimals, a.chain.nativeSymbol),
                            )
                        } else ""),
                    totalText = if (a.contract == null) {
                        formatTokenAmountExact(s.rawAmount + feeRaw, a.chain.nativeDecimals, a.chain.nativeSymbol) +
                            (if (amountUsd != null && feeUsd != null) {
                                stringResource(
                                    R.string.send_fee_approx_suffix,
                                    usdText(amountUsd + feeUsd, fiatDisplay),
                                )
                            } else "")
                    } else {
                        null
                    },
                    relationshipText = relText,
                    relationshipLevel = relLevel,
                    screen = s.screen,
                    recipientScreen = s.recipientScreen,
                    nonce = s.intent.nonce,
                    tokenContractText = (s.probe as? RecipientProbeResult.TokenContract)?.let { tc ->
                        // SA-01: EN safety copy verbatim in resources.
                        tc.symbol?.let { symbol ->
                            stringResource(R.string.send_token_contract_with_symbol, symbol)
                        } ?: stringResource(R.string.send_token_contract)
                    },
                    tokenAck = ackTokenContract,
                    onTokenAck = { ackTokenContract = it },
                    screenFailureText = if (screenBlocked) {
                        stringResource(R.string.send_token_unscreened)
                    } else {
                        null
                    },
                    screenAck = ackScreenFailure,
                    onScreenAck = { ackScreenFailure = it },
                    feeShareText = if (FeeShare.warns(feeUsd, amountUsd) && feeUsd != null && amountUsd != null) {
                        stringResource(
                            R.string.send_high_network_fees,
                            FeeShare.percentText(feeUsd, amountUsd),
                        )
                    } else {
                        null
                    },
                    defenseText = stringResource(
                        R.string.send_defense_line,
                        stringResource(
                            if (screeningOn) R.string.send_state_on else R.string.send_state_off,
                        ),
                        stringResource(
                            if (relationshipOn) R.string.send_state_on else R.string.send_state_off,
                        ),
                    ),
                    onDefense = onDefense,
                    // G13 (S10): prepare already ran the exact
                    // call locally — the card says so. AUD-014:
                    // the figure is the intent's gas LIMIT (the
                    // estimate plus headroom), and the surfaces
                    // label it "Gas limit", never "estimate".
                    // IMPORTEDB6 (A3): the review also states the
                    // expected balance changes for the exact
                    // call, decoded on-device from the intent's
                    // own fields by SimulationChanges — no lines
                    // when the call cannot be decoded exactly.
                    simulation = SimulationState.Available(
                        s.intent.gasLimit,
                        changes = com.bawa.wallet.send.SimulationChanges.changes(
                            a.chain, s.intent.from, s.intent.to, s.intent.value, s.intent.data,
                        ),
                    ),
                    // IMPORTEDB8 (WB #4): the exact signing digest of
                    // the intent this review signs.
                    signingDigestHex = com.bawa.wallet.chains.Hex.bytesToHex(
                        com.bawa.wallet.send.TxBuilder.signingHash(s.intent),
                    ),
                    // G14: the takeover's warning persists onto
                    // the review it gated.
                    poisoningAckText = if (s.poisoningAcknowledged) {
                        stringResource(R.string.send_poisoning_acknowledged)
                    } else {
                        null
                    },
                    // W2C2: the allowlist gate block — present
                    // only when the mode is on and the recipient
                    // is not established as trusted.
                    allowlistVerdict = if (allowlistFires) allowlistVerdict else null,
                    allowlistChainName = a.chain.name,
                    allowlistEnteredName = recipient.trim()
                        .takeIf { EnsResolver.isEnsName(it) },
                    allowlistAck = ackAllowlist,
                    onAllowlistAck = { ackAllowlist = it },
                    onAllowlistAddContact = {
                        allowlistEditor = s.recipient to recipient.trim()
                            .takeIf { EnsResolver.isEnsName(it) }
                    },
                    // AUD-063: prepare could not price the L1
                    // data fee for this intent — the review
                    // adds its one failure-state line.
                    l1FeeUnknown = s.intent.l1Fee == null,
                )
                // R2 (H14): Confirm/swipe/offline/Back pin
                // below the scroll column — see the pinned
                // review block after the form's pinned CTA.
                Spacer(Modifier.height(Spacing.lg))
                }
            }

            is SendStage.Poisoning -> Unit // full-screen takeover, rendered above the form column
            is SendStage.Result -> Unit // full-screen takeover, rendered above the form column
        }
    }
    if (stage is SendStage.Form && gatePassed && watching == null) {
        // BH-308/401/403/802: keypad PINNED below the scroll
        // column — fully visible at 320/360dp, font 2.0 and
        // landscape; it can never be cut by the fold or move
        // when secondary lines appear above it.
        if (shortfallLine != null) {
            Text(
                shortfallLine,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("send-shortfall")
                    .semantics {
                        liveRegion =
                            androidx.compose.ui.semantics.LiveRegionMode.Polite
                    },
            )
            Spacer(Modifier.height(Spacing.xs))
        }
        if (showKeypad && !amountLocked) {
            WalletKeypad(
                onDigit = {
                    amountEntry = AmountEntryPolicy.pressDigit(amountEntry, it)
                },
                onDot = {
                    amountEntry = AmountEntryPolicy.pressDot(amountEntry)
                },
                onBackspace = {
                    amountEntry = AmountEntryPolicy.backspace(amountEntry)
                },
            )
            Spacer(Modifier.height(Spacing.sm))
        }
        // C1: pinned block holds only Send-to-many + Review;
        // gas is the hero pill above the keypad.
        // B3: batch link fully visible in pinned area, never clipped.
        // C2: absent entirely while Send to many is off.
        if (sendToManyOn) {
            HouseTextButton(
                label = stringResource(R.string.send_to_many),
                modifier = Modifier.fillMaxWidth(),
                testTag = "send-batch-open",
                onClick = { showBatch = true },
            )
        }

        // D5 walkthrough: the same shortfall the form
        // quantifies also blocks here, named on the button
        // ("Not enough ETH") — no tap into a prepare error
        // for a balance the form already knows cannot cover
        // amount + fee. Unknown/shortfall-free never blocks.
        val shortfallSymbol = run {
            val a = asset ?: return@run null
            val entered = AmountEntryPolicy.submissionRaw(
                amountEntry, a.decimals, a.usdPrice, fiatDisplay.rate,
            ) ?: return@run null
            if (entered.signum() <= 0) return@run null
            val policy = com.bawa.wallet.ui.MoneyScreensPolicy
            if (a.contract == null) {
                val fee = draftFeeRaw
                when {
                    fee != null && policy.shortfallLine(
                        entered + fee, a.rawBalance,
                        a.chain.nativeDecimals, a.chain.nativeSymbol,
                    ) != null -> a.chain.nativeSymbol
                    policy.shortfallLine(
                        entered, a.rawBalance, a.decimals, a.symbol,
                    ) != null -> a.symbol
                    else -> null
                }
            } else {
                val fee = draftFeeRaw
                val nativeRow = assets.firstOrNull {
                    it.chain.chainId == a.chain.chainId && it.contract == null
                }
                when {
                    policy.shortfallLine(
                        entered, a.rawBalance, a.decimals, a.symbol,
                    ) != null -> a.symbol
                    fee != null && nativeRow != null &&
                        policy.shortfallLine(
                            fee, nativeRow.rawBalance,
                            a.chain.nativeDecimals, a.chain.nativeSymbol,
                        ) != null -> a.chain.nativeSymbol
                    else -> null
                }
            }
        }
        // R1: shared CTA — blocker label + readable disabled.
        HousePrimaryButton(
            label = stringResource(R.string.send_next),
            blockerLabel = com.bawa.wallet.ui.MoneyScreensPolicy.sendCtaLabel(
                hasAsset = asset != null,
                hasRecipient = recipient.isNotBlank(),
                amountAboveZero = amountAboveZero,
                shortfallSymbol = shortfallSymbol,
                recipientInvalid = com.bawa.wallet.ui
                    .RecipientShapePolicy.isClearlyInvalid(
                        recipient, amountAboveZero,
                    ),
            ),
            enabled = com.bawa.wallet.ui.MoneyScreensPolicy.sendCtaEnabled(
                hasAsset = asset != null,
                hasRecipient = recipient.isNotBlank(),
                amountAboveZero = amountAboveZero,
                busy = busy,
                hasShortfall = shortfallSymbol != null,
                recipientInvalid = com.bawa.wallet.ui
                    .RecipientShapePolicy.isClearlyInvalid(
                        recipient, amountAboveZero,
                    ),
            ),
            working = busy,
            
            testTag = "send-review-cta",
            onClick = onReviewClick,
        )
    }
    if (reviewStage != null && reviewAsset != null && gatePassed && watching == null) {
        // R2 (H14): the review actions, pinned in thumb
        // reach — Confirm and swipe read the ONE hoisted
        // enablement/action (VU6 unchanged), the offline
        // path keeps the same enablement, and a broadcast
        // error lands here where the tap happened instead
        // of at the scrolled-away top of the review.
        val s = reviewStage
        val a = reviewAsset
        error?.let {
            Text(
                it,
                // Wave25: bare error bodyMedium.
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("send-review-error")
                    .semantics {
                        liveRegion =
                            androidx.compose.ui.semantics.LiveRegionMode.Assertive
                    },
            )
            Spacer(Modifier.height(Spacing.sm))
        }
        HousePrimaryButton(
            label = stringResource(R.string.send_send_amount, s.amountText),
            enabled = reviewConfirmEnabled,
            working = busy,
            testTag = "send-confirm-cta",
            onClick = {
                reviewHaptics.perform(Haptics.Action.CONFIRM_PRESS)
                executeReviewSend()
            },
        )
        Spacer(Modifier.height(Spacing.sm))
        SwipeToConfirm(
            label = if (busy) stringResource(R.string.send_sending) else stringResource(R.string.send_swipe_to_send, s.amountText),
            armed = reviewConfirmEnabled,
            onDragStart = { reviewHaptics.perform(Haptics.Action.CONFIRM_PRESS) },
            onConfirm = executeReviewSend,
            testTagPrefix = "send-swipe-confirm",
        )
        Spacer(Modifier.height(Spacing.sm))
        HouseSecondaryButton(
            label = stringResource(R.string.send_back),
            modifier = Modifier.fillMaxWidth(),
            onClick = { stage = SendStage.Form },
        )
    }
    }
}

/**
 * Send review content (B14): balance-change headline, recipient row with
 * its relationship banner pinned to it, fee fiat-first, native total.
 * Extracted from SendScreen so the exact composition is capture-testable.
 *
 * BF1: the surface compresses to the essentials — amount
 * hero, recipient block with its relationship banner (the
 * one status line), ONE fee line, the simulation verdict
 * row and the actions the caller adds below. The network
 * row, the total, the fee-share callout, the screens'
 * clean-pass summary labels and the Defense System line
 * folded into the review's Details expander, verbatim;
 * every warning presentation stays on the surface.
 */
@Composable
fun SendReviewContent(
    recipient: String,
    amountText: String,
    amountUsdText: String?,
    chainName: String,
    chainId: Long,
    feeText: String,
    totalText: String?,
    relationshipText: String,
    relationshipLevel: ScreenLevel,
    screen: ScreenResult?,
    nonce: BigInteger,
    // B17 additions (defaulted so B14 captures/tests are unaffected).
    tokenContractText: String? = null,
    tokenAck: Boolean = false,
    onTokenAck: (Boolean) -> Unit = {},
    screenFailureText: String? = null,
    screenAck: Boolean = false,
    onScreenAck: (Boolean) -> Unit = {},
    feeShareText: String? = null,
    defenseText: String? = null,
    // G5: the defense line gains a route to the Defense report;
    // the line's own text is unchanged.
    onDefense: (() -> Unit)? = null,
    // G5 addendum: the native path's recipient screen result,
    // rendered in its own block below — the token screen's slot,
    // labels and gate above are untouched.
    recipientScreen: ScreenResult? = null,
    // G13 (S10): the simulation's presented state. Defaulted
    // null so the B14/B17 harness call sites compile untouched;
    // SendScreen passes Available(intent.gasLimit).
    simulation: SimulationState? = null,
    // G14: the persisted poisoning-acknowledgement line, set
    // only when this review was reached through the takeover.
    poisoningAckText: String? = null,
    // W2C2: the allowlist gate block, present only when the
    // mode is on and the recipient is untrusted (SendScreen
    // passes the verdict only then; null = no block, and the
    // composition is byte-for-byte the pre-W2C2 review).
    allowlistVerdict: com.bawa.wallet.send.AllowlistPolicy.Verdict? = null,
    allowlistChainName: String = "",
    allowlistEnteredName: String? = null,
    allowlistAck: Boolean = false,
    onAllowlistAck: (Boolean) -> Unit = {},
    onAllowlistAddContact: () -> Unit = {},
    // MK-2 (teardown move 7): visual anchors only — the token
    // medallion beside the headline and the from→to identicon
    // row above the AddressBlock. Defaulted empty so every
    // harness call site renders the pre-MK composition; no
    // string, gate or tag changes (attestation in the MK
    // branch files).
    symbol: String = "",
    contract: String? = null,
    accountAddress: String = "",
    // AUD-063 (UI2-3): the OP-stack L1 data fee could not be
    // priced for this review's intent, so the fee line
    // excludes it and ONE note line under the fee row says
    // so. Failure state only: defaulted false, and every
    // existing composition renders unchanged (the review's
    // default state stays 10 el / 28 w; this state is +1
    // line, nothing else moves).
    l1FeeUnknown: Boolean = false,
    // S6-2 (defaulted so existing harnesses compile): the
    // device-trust signing banner; null = OK verdict, and the
    // composition is byte-for-byte the pre-S6 review.
    deviceTrustBanner: String? = null,
    deviceTrustBlocked: Boolean = false,
    // IMPORTEDB8 (WB #4): the exact signing digest (keccak of the
    // unsigned RLP, TxBuilder.signingHash) in the Details
    // expander — the ERC-8213 clear-signing surface. Defaulted
    // null so harness call sites render the pre-IMPORTEDB8 review;
    // SendScreen passes the digest of the review's own intent,
    // which is the intent execute() signs (it is never
    // re-prepared), so the shown digest is exact.
    signingDigestHex: String? = null,
) {
    if (deviceTrustBanner != null) {
        DeviceTrustBanner(deviceTrustBanner, deviceTrustBlocked)
        Spacer(Modifier.height(Spacing.md))
    }
    // B5 loop 2: no token glyph in the headline — it rendered
    // as a raw placeholder square for native assets; the
    // amount figure is the hero.
    Row(verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) androidx.compose.ui.Alignment.Top else androidx.compose.ui.Alignment.CenterVertically) {
        // F-06 (VA-06): money is Inter tabular figures, mono
        // is addresses/hashes only — the amount span keeps
        // the headline's Inter and pins tnum (the node's
        // text is unchanged).
        Text(
            buildAnnotatedString {
                append(stringResource(R.string.send_you_send_prefix))
                withStyle(SpanStyle(fontFeatureSettings = "tnum")) {
                    append(amountText)
                }
            },
            // Wave20 capture: fixed headlineMedium broke
            // a long symbol mid-token at 320dp/font1.3 —
            // hero step-down by length like ResultScreen.
            style = heroFigureStyle(amountText),
            // Wave26: review amount explicit full ink.
            color = MaterialTheme.colorScheme.onSurface,
            // Wave20: review amount money uncapped.
            maxLines = Int.MAX_VALUE,
        )
    }
    if (amountUsdText != null) {
        Text(
            stringResource(R.string.send_approx_amount, amountUsdText),
            style = MaterialTheme.typography.bodyLarge.asFigures(),
            color = MaterialTheme.colorScheme.onSurface,
            // Wave40: approx money uncapped.
            maxLines = Int.MAX_VALUE,
        )
    }
    Spacer(Modifier.height(Spacing.lg))
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        HouseSectionLabel(stringResource(R.string.send_to))
        // B5 loop 2: identicon short row removed — it
        // duplicated the recipient the full grouped address
        // below already proves (the safety surface).
        // G13 (S2): the recipient is the grouped-chunk block —
        // one tap to the full copyable address sheet. The
        // relationship banner stays pinned directly beneath it.
        AddressBlock(recipient)
        HouseBanner(text = relationshipText, tone = relationshipLevel.toHouseBannerTone())
        if (poisoningAckText != null) {
            HouseBanner(text = poisoningAckText, tone = HouseBannerTone.CAUTION)
        }
        // Wave27: divider explicit house hairline.
        androidx.compose.material3.HorizontalDivider(
                // Wave34: divider thickness house hairline.
                thickness = Spacing.hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
        )
        // BF1: ONE fee line on the surface. The network row,
        // the total and the fee-share callout folded into the
        // review's Details expander below (verbatim, one tap
        // away) — the surface keeps the amount, the recipient,
        // this fee line and the actions.
        // Makeover IV B5: fee fact in a filled group with
        // its exclusion note — one fee surface, verbatim.
        HouseGroupCard {
            HouseInfoRow(stringResource(R.string.send_network_fee_max), feeText, valueMono = true, valueStrong = true, /* Wave26: fitted whole */ reflow = true)
            // Step 3: Total on the surface with the fee
            // (was folded in Details; review middle was
            // dead). Same figure, one tap sooner.
            if (totalText != null) {
                Spacer(Modifier.height(Spacing.sm))
                HouseInfoRow(stringResource(R.string.common_total), totalText, valueStrong = true, valueMono = true, /* Wave26: fitted whole */ reflow = true)
            }
        }
        // AUD-063: failure state only — the L1 data fee is a
        // real second fee on OP-stack chains and this review's
        // figure excludes it because the oracle could not
        // price it. Stated once, on the surface (a fee
        // exclusion is a warning-class fact, never folded).
        if (l1FeeUnknown) {
            NoteRow(
                stringResource(R.string.send_l1_fee_unavailable),
                modifier = Modifier.testTag("send-l1-fee-unknown"),
            )
        }
    }
    // DU-6 (§5.3): the simulation's verdict stays on the
    // surface as one compact row — the card's header word
    // plus the paragraph's own concluding fragment — and
    // its technical lines (the paragraph verbatim, the gas
    // estimate) fold into the Details expander with the
    // nonce. A state that is not a clean pass keeps the
    // full SimulationCard on the surface: a couldn't-check
    // or likely-fail fact is a warning, never a fold.
    Spacer(Modifier.height(Spacing.md))
    when {
        simulation is SimulationState.Available -> {
            Row(
                verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) androidx.compose.ui.Alignment.Top else androidx.compose.ui.Alignment.CenterVertically,
                modifier = Modifier.testTag("simulation-card"), // Wave40: simulation label/verdict align
            ) {
                HouseSectionLabel(stringResource(R.string.send_simulation))
                Spacer(Modifier.width(Spacing.sm))
                Text(
                    stringResource(R.string.send_did_not_revert),
                    style = MaterialTheme.typography.bodyMedium,
                    // Wave24: simulation verdict explicit full ink.
                    color = MaterialTheme.colorScheme.onSurface,
                    // Wave40: simulation verdict disclosure uncapped.
                    maxLines = Int.MAX_VALUE,
                )
            }
            Spacer(Modifier.height(Spacing.xs))
        }
        simulation != null -> {
            SimulationCard(simulation)
            Spacer(Modifier.height(Spacing.xs))
        }
    }
    // BF1: the screens' clean-pass summaries — the label a
    // NOTE/NONE-rung screen used to print as its own row —
    // fold into the Details expander (verbatim, one tap
    // away). Every warning presentation (WARNING rung,
    // transient failure, permanent failure) stays on the
    // surface in the blocks below: warnings are never folded.
    val tokenScreenNote = screen?.let { scr ->
        if (scr.failure == null && RiskLadder.forScreen(scr) != RiskLevel.WARNING) {
            stringResource(R.string.send_token_safety_goplus, scr.level.toString()) +
                if (scr.flags.isEmpty()) "" else stringResource(
                    R.string.send_screen_flags_suffix, scr.flags.joinToString(", "),
                )
        } else {
            null
        }
    }
    val recipientScreenNote = recipientScreen?.let { scr ->
        if (scr.failure == null && RiskLadder.forScreen(scr) != RiskLevel.WARNING) {
            stringResource(R.string.send_recipient_check_goplus, scr.level.toString()) +
                if (scr.flags.isEmpty()) "" else stringResource(
                    R.string.send_screen_flags_suffix, scr.flags.joinToString(", "),
                )
        } else {
            null
        }
    }
    HouseDetailsExpander(testTag = "send-review-details") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) androidx.compose.ui.Alignment.Top else androidx.compose.ui.Alignment.CenterVertically,
        ) {
            // Wave40: network label/name align first line.
            Text(
                stringResource(R.string.send_network),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                // Wave40: network label identity uncapped.
                maxLines = Int.MAX_VALUE,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) androidx.compose.ui.Alignment.Top else androidx.compose.ui.Alignment.CenterVertically,
            ) {
                ChainDot(chainId)
                Text(chainName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, /* Wave40: chain name identity uncapped */ maxLines = Int.MAX_VALUE) // Wave24: network identity explicit full ink.
            }
        }
        Spacer(Modifier.height(Spacing.sm))
        HouseInfoRow(stringResource(R.string.send_nonce), nonce.toString(), valueMono = true, /* Wave26: fitted whole */ reflow = true)
        // IMPORTEDB8 (WB #4): the signing digest, after the nonce.
        if (signingDigestHex != null) {
            Spacer(Modifier.height(Spacing.sm))
            HouseInfoRow(stringResource(R.string.send_signing_digest), signingDigestHex, valueMono = true, /* Wave26: fitted whole */ reflow = true)
        }
        if (simulation is SimulationState.Available) {
            Spacer(Modifier.height(Spacing.sm))
            Text(
                stringResource(R.string.send_checked_locally),
                style = MaterialTheme.typography.bodyMedium,
                // Wave24: checked-locally explicit full ink.
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(Spacing.sm))
            HouseInfoRow(stringResource(R.string.send_gas_limit), simulation.gasEstimate.toString(), valueMono = true, /* Wave26: fitted whole */ reflow = true)
            // IMPORTEDB6 (A3): the expected balance changes for the
            // exact call, below the gas-limit row — the same
            // block the SimulationCard renders. No lines when
            // the call could not be decoded exactly.
            if (simulation.changes.isNotEmpty()) {
                Spacer(Modifier.height(Spacing.sm))
                Column(
                    modifier = Modifier.testTag("simulation-changes"),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    HouseSectionLabel(stringResource(R.string.send_expected_balance_changes))
                    simulation.changes.forEach { change ->
                        Text(
                            change,
                            style = MaterialTheme.typography.bodyMedium,
                            // Wave24: expected-change money explicit full ink.
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
            Spacer(Modifier.height(Spacing.xs))
            NoteRow(stringResource(R.string.send_simulation_not_guarantee))
        }
        // BF1: the fee-share callout, folded from beside the
        // fee row (its copy is byte-identical to B17's).
        if (feeShareText != null) {
            Spacer(Modifier.height(Spacing.sm))
            HouseBanner(text = feeShareText, tone = HouseBannerTone.CAUTION)
        }
        if (tokenScreenNote != null) {
            Spacer(Modifier.height(Spacing.sm))
            NoteRow(tokenScreenNote)
        }
        if (recipientScreenNote != null) {
            Spacer(Modifier.height(Spacing.sm))
            NoteRow(recipientScreenNote)
        }
        // BF1: the Defense System line folds here too; its
        // route to the report travels with it.
        if (defenseText != null) {
            Spacer(Modifier.height(Spacing.sm))
            // Wave15: defense disclosure body strength full ink.
            Text(defenseText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            if (onDefense != null) {
                HouseTextButton(label = stringResource(R.string.send_defense_report), onClick = onDefense)
            }
        }
    }
    screen?.let { scr ->
        val label = stringResource(R.string.send_token_safety_goplus, scr.level.toString()) +
            if (scr.flags.isEmpty()) "" else stringResource(
                R.string.send_screen_flags_suffix, scr.flags.joinToString(", "),
            )
        // G13 (S3): presentation via the risk ladder's
        // components — WARNING renders as a callout, NOTE as a
        // muted row. Gate logic and copy are B17's, unchanged.
        when {
            // A permanent failure is rendered by the gated block below.
            scr.failure == FailureKind.PERMANENT -> Unit
            scr.failure == FailureKind.TRANSIENT -> {
                Spacer(Modifier.height(Spacing.sm))
                NoteRow(stringResource(R.string.send_token_safety_unavailable))
            }
            RiskLadder.forScreen(scr) == RiskLevel.WARNING -> {
                Spacer(Modifier.height(Spacing.sm))
                HouseBanner(text = label, tone = scr.level.toHouseBannerTone())
            }
            // BF1: the NOTE/NONE rungs' label is a clean-pass
            // summary — it renders in the Details expander
            // (tokenScreenNote), not as a surface row.
            else -> Unit
        }
    }
    // G5 addendum: the native path's recipient screen, in its
    // own words. Presentation mirrors the token screen's ladder
    // (banner for a verdict, note for a transient failure), but
    // there is deliberately no acknowledgement gate here: the
    // B17 gate set is unchanged, and a permanently failed
    // recipient check is shown as a failed check — never as a
    // pass, and never silently dropped.
    recipientScreen?.let { scr ->
        val label = stringResource(R.string.send_recipient_check_goplus, scr.level.toString()) +
            if (scr.flags.isEmpty()) "" else stringResource(
                R.string.send_screen_flags_suffix, scr.flags.joinToString(", "),
            )
        // G13 (S3): the same ladder presentation as the token
        // screen's block — callout for a warning rung, note row
        // for a check that merely could not be reached.
        when {
            scr.failure == FailureKind.PERMANENT -> {
                Spacer(Modifier.height(Spacing.sm))
                HouseBanner(
                    text = stringResource(R.string.send_recipient_unscreened),
                    tone = HouseBannerTone.DANGER,
                )
            }
            scr.failure == FailureKind.TRANSIENT -> {
                Spacer(Modifier.height(Spacing.sm))
                NoteRow(stringResource(R.string.send_recipient_check_unavailable))
            }
            RiskLadder.forScreen(scr) == RiskLevel.WARNING -> {
                Spacer(Modifier.height(Spacing.sm))
                HouseBanner(text = label, tone = scr.level.toHouseBannerTone())
            }
            // BF1: the clean-pass label folds into the
            // Details expander (recipientScreenNote).
            else -> Unit
        }
    }
    // W2C2: the allowlist gate block — in the review's gate
    // stack, after the screening/probe presentations, joining
    // the same arm-condition conjunction (SendScreen). It never
    // replaces or re-orders the blocks around it.
    if (allowlistVerdict != null) {
        Spacer(Modifier.height(Spacing.sm))
        AllowlistGateBlock(
            verdict = allowlistVerdict,
            chainName = allowlistChainName,
            enteredName = allowlistEnteredName,
            ack = allowlistAck,
            onAck = onAllowlistAck,
            onAddToContacts = onAllowlistAddContact,
        )
    }
    // B17: token-contract recipient guard — acknowledgement gates Confirm.
    if (tokenContractText != null) {
        Spacer(Modifier.height(Spacing.sm))
        HouseBanner(text = tokenContractText, tone = HouseBannerTone.DANGER)
        HouseAckRow(
            text = stringResource(R.string.send_ack_token_contract),
            checked = tokenAck,
            onCheckedChange = onTokenAck,
            testTag = "token-contract-ack",
        )
    }
    // B17: permanently-failed safety check — acknowledgement gates Confirm.
    if (screenFailureText != null) {
        Spacer(Modifier.height(Spacing.sm))
        HouseBanner(text = screenFailureText, tone = HouseBannerTone.DANGER)
        HouseAckRow(
            text = stringResource(R.string.send_ack_unscreened_token),
            checked = screenAck,
            onCheckedChange = onScreenAck,
            testTag = "screen-failure-ack",
        )
    }
    // B17: the fee-share warning moved up beside the fee row
    // in G13; BF1 folded it into the Details expander (see
    // the expander above), as it did the Defense System line
    // and its report route.
}

/**
 * DU-6 (§5.3): the "To" section's contact chips — one
 * horizontal row of identicon + name chips above the address
 * field. The source list (the address book) and the tap
 * behaviour (fill the recipient field) are B21's, unchanged;
 * only the placement and the chip's shape are new.
 */
/**
 * PEPE search fix (adjacent): Send contact search trims
 * its query like every other surface — " alice " matched
 * nothing here while matching everywhere else.
 */
internal fun filterSendContacts(
    entries: List<com.bawa.wallet.data.AddressBookEntity>,
    query: String,
): List<com.bawa.wallet.data.AddressBookEntity> {
    val q = query.trim()
    if (q.isEmpty()) return entries
    return entries.filter {
        it.name.contains(q, ignoreCase = true) ||
            it.address.contains(q, ignoreCase = true)
    }
}

@Composable
fun SendContactChips(
    entries: List<com.bawa.wallet.data.AddressBookEntity>,
    onPick: (com.bawa.wallet.data.AddressBookEntity) -> Unit,
) {
    // B5: address-book picker search — only when the book
    // outgrows a glance (more than six chips); filtering is
    // local, picking still fills the recipient field.
    var query by remember { mutableStateOf("") }
    val shown = filterSendContacts(entries, query)
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        if (entries.size > 6) {
            HouseSearchField(
                value = query,
                onValueChange = { query = it },
                placeholder = stringResource(R.string.send_search_contacts),
                testTag = "send-contact-search",
            )
        }
        if (shown.isEmpty()) {
            Text(
                stringResource(R.string.send_no_matches),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        } else {
            // Wave42: contact chip row align top at large font.
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                modifier = Modifier.horizontalScroll(
                    androidx.compose.foundation.rememberScrollState(),
                ),
                verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) androidx.compose.ui.Alignment.Top else androidx.compose.ui.Alignment.CenterVertically,
            ) {
                shown.forEach { entry ->
                    // Makeover IV B5: filled chip, no outline
                    // (F0 fill-not-outline); 48dp target kept.
                    androidx.compose.material3.Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        // Wave29: contact chip surface content ink explicit.
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        // Wave30: ripple clipped to chip +
                        // paired onSurface ink.
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.large)
                            .clickable(
                                interactionSource = null,
                                indication = androidx.compose.material3.ripple(
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                role = androidx.compose.ui.semantics.Role.Button,
                            ) { onPick(entry) }
                            .semantics(mergeDescendants = true) {},
                    ) {
                        Row(
                            verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) androidx.compose.ui.Alignment.Top else androidx.compose.ui.Alignment.CenterVertically,
                            modifier = Modifier
                                .heightIn(
                                    min = com.bawa.wallet.ui.theme.SizeTokens.TouchTarget,
                                )
                                .padding(horizontal = Spacing.md, vertical = Spacing.xs),
                        ) {
                            ContactIdenticon(
                                entry.address,
                                com.bawa.wallet.ui.theme.SizeTokens.BadgeDisc,
                            )
                            Spacer(Modifier.width(Spacing.sm))
                            // Wave23: contact identity
                            // bodyMedium full ink, not
                            // labelLarge default ink.
                            // Wave40: contact disc/name align first line.
                            Text(
                                entry.name,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                // Wave40: contact name identity uncapped.
                                maxLines = Int.MAX_VALUE,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * DU-6 (§5.3): the send form's one fee line — the glossary's
 * surface words ("Network fee" + the selected tier's B14
 * label), tappable to the fee sheet where the tiers live.
 * BUGFIX B2 (CORE-379): when a gas quote has been read for
 * this chain, the line also carries the labelled draft
 * estimate figure ("about … est.") — screens.md allows
 * "Network fee + figure" here. The review's prepared fee
 * remains the authority; the estimate never replaces it.
 */
@Composable
fun SendFeeLine(
    tier: FeeTier,
    estimateText: String? = null,
    fiatText: String? = null,
    unavailable: Boolean = false,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    // C1: compact centred pill in the amount hero — bolt +
    // "Network fee · Standard · ~figure · $fiat" + chevron,
    // one tap to the tier sheet. Estimating shows tier alone
    // (no invented figure); failed says unavailable; a
    // shortfall tints the pill danger (words stay explicit
    // in the shortfall line below the keypad).
    val unavailableWord = stringResource(R.string.send_fee_unavailable)
    val line = com.bawa.wallet.ui.MoneyScreensPolicy.feeLine(
        tier.label(),
        estimateText ?: if (unavailable) unavailableWord else null,
    ) + (fiatText?.let { " · $it" } ?: "")
    androidx.compose.foundation.layout.Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        androidx.compose.material3.Surface(
            shape = MaterialTheme.shapes.large,
            color = if (danger) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
            contentColor = if (danger) {
                MaterialTheme.colorScheme.onErrorContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            modifier = Modifier
                .clip(MaterialTheme.shapes.large)
                .clickable(
                    interactionSource = null,
                    indication = androidx.compose.material3.ripple(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    role = androidx.compose.ui.semantics.Role.Button,
                ) { onClick() }
                .semantics(mergeDescendants = true) {}
                .testTag("send-fee-line")
                .heightIn(
                    min = com.bawa.wallet.ui.theme.SizeTokens.TouchTarget,
                ),
        ) {
            Row(
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                modifier = Modifier.padding(
                    horizontal = Spacing.md, vertical = Spacing.xs,
                ),
            ) {
                Icon(
                    AppIcons.Bolt,
                    contentDescription = null,
                    modifier = Modifier.size(
                        com.bawa.wallet.ui.theme.SizeTokens.GlyphSmall,
                    ),
                    tint = if (danger) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
                Text(
                    buildAnnotatedString {
                        append(line)
                        if (!estimateText.isNullOrEmpty()) {
                            val start = line.indexOf(estimateText)
                            if (start >= 0) {
                                addStyle(
                                    SpanStyle(
                                        fontFeatureSettings = "tnum",
                                    ),
                                    start, start + estimateText.length,
                                )
                            }
                        }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (danger) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = Int.MAX_VALUE,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.testTag("send-fee-estimate"),
                )
                Icon(
                    AppIcons.ChevronDownOutline,
                    contentDescription = null,
                    modifier = Modifier.size(
                        com.bawa.wallet.ui.theme.SizeTokens.GlyphSmall,
                    ),
                    tint = if (danger) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
            }
        }
    }
}

/**
 * DU-6 (§5.3): the fee sheet — B14's three tiers with their
 * labels verbatim, the selected one highlighted; choosing a
 * tier is the PickerField's selection, re-homed (the tier
 * state, and everything it feeds, is unchanged). The
 * sheet's one explanation line is the glossary's (§4.4).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SendFeeSheet(
    current: FeeTier,
    // Wave3: draft "~figure" per tier when a quote has
    // actually been read; absent tiers show label only.
    estimates: Map<FeeTier, String> = emptyMap(),
    fiatEstimates: Map<FeeTier, String> = emptyMap(),
    onDismiss: () -> Unit,
    onSelect: (FeeTier) -> Unit,
) {
    // DS-2: the house sheet container owns the rung-2
    // ground (G6's rule), scrim and detents.
    HouseSheet(onDismissRequest = onDismiss) {
        SendFeeSheetContent(current, estimates, fiatEstimates, onSelect)
    }
}

@Composable
internal fun SendFeeSheetContent(
    current: FeeTier,
    // Before onSelect so trailing-lambda callers
    // (capture fixtures) still bind onSelect.
    estimates: Map<FeeTier, String> = emptyMap(),
    fiatEstimates: Map<FeeTier, String> = emptyMap(),
    onSelect: (FeeTier) -> Unit,
) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .houseSheetPadding(),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            HouseSheetTitle(stringResource(R.string.send_network_fee))
            Text(
                stringResource(R.string.send_paid_to_network),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            // Makeover IV B5: tiers in one filled group;
            // Selected is the state word, never colour alone.
            HouseGroupCard {
                FeeTier.entries.forEachIndexed { index, option ->
                    HouseRow(
                        title = option.label(),
                        titleMaxLines = Int.MAX_VALUE, // Wave20: fee-tier identity uncapped
                        // State word under the title, figure
                        // right (wave3 captures: "…ETH ·"
                        // dangled at the wrap, stacked value
                        // clipped at the card edge). Selected
                        // is never colour alone (Makeover IV).
                        // BH-011: speed in plain words + the
                        // fiat figure beside the native one.
                        subtitle = com.bawa.wallet.ui.BatchGPolicy
                            .feeTierSpeed(option.name) +
                            if (option == current) {
                                " · " + stringResource(R.string.send_selected)
                            } else {
                                ""
                            },
                        value = estimates[option]?.let { native ->
                            fiatEstimates[option]?.let { fiat ->
                                "$native · $fiat"
                            } ?: native
                        },
                        // Wave17: Selected state subtitle body strength.
                        subtitleStrong = true,
                        // Divider between tiers only — the
                        // last row's line floated inside the
                        // card's bottom padding.
                        showDivider = index < FeeTier.entries.lastIndex,
                        testTag = "send-fee-tier-${option.name.lowercase()}",
                        onClick = { onSelect(option) },
                    )
                }
            }
            Spacer(Modifier.height(Spacing.xl))
        }
}


/**
 * B3: the one asset-selector language — icon + symbol +
 * network + balance + chevron, 56dp, same shape as Swap's.
 *
 * BH-005/501: the picker is a searchable SHEET (title +
 * search + lazy list + honest empty state with Retry), not
 * a title-less dropdown of every asset composed at once —
 * offline it rendered as a blank screen, and held non-EVM
 * assets (SOL/XRP/…) were absent entirely. Held non-EVM
 * rows lead; picking one opens its own send form.
 */
@Composable
fun SendAssetSelector(
    asset: AssetRow?,
    assets: List<AssetRow>,
    onSelect: (AssetRow) -> Unit,
    nonEvm: List<WalletViewModel.NonEvmUi> = emptyList(),
    onSelectNonEvm: (WalletViewModel.NonEvmUi) -> Unit = {},
    onRetry: () -> Unit = {},
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = Modifier.fillMaxWidth()) {
        HouseSelectorRow(
            title = stringResource(R.string.send_asset),
            value = asset?.let {
                "${it.symbol} · ${it.chain.name}" +
                    (com.bawa.wallet.ui.AssetFamily.variantTagForEvm(
                        it.chain.chainId, it.contract,
                    )?.let { tag -> " · $tag" } ?: "") +
                    // BH-025: balance carries its unit, never a
                    // bare trailing zero.
                    " · ${it.balanceText}"
            } ?: stringResource(R.string.send_select_asset),
            leading = if (asset != null) {
                {
                    TokenIconWithBadge(
                        asset.symbol, asset.chain.chainId, asset.contract,
                        dexImageUrl = asset.iconUrl,
                    )
                }
            } else {
                null
            },
            testTag = "send-asset-selector",
            onClick = { expanded = true },
        )
        if (expanded) {
            var query by remember { mutableStateOf("") }
            val q = query.trim().lowercase()
            val heldNonEvm = nonEvm.filter {
                it.balanceKnown && it.balanceRaw.signum() > 0 &&
                    (q.isEmpty() || it.symbol.lowercase().contains(q) ||
                        it.name.lowercase().contains(q))
            }.sortedByDescending { it.usdValue ?: java.math.BigDecimal.ZERO }
            val evmOptions = com.bawa.wallet.ui.AssetFamily
                .orderForPicker(assets)
                .filter {
                    q.isEmpty() || it.symbol.lowercase().contains(q) ||
                        it.name.lowercase().contains(q) ||
                        it.chain.name.lowercase().contains(q)
                }
            com.bawa.wallet.ui.HouseSheet(
                onDismissRequest = { expanded = false },
                kind = com.bawa.wallet.ui.SheetContainerPolicy
                    .SheetKind.FORM,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().houseSheetPadding(),
                ) {
                    HouseSheetTitle(stringResource(R.string.send_select_asset))
                    Spacer(Modifier.height(Spacing.md))
                    HouseSearchField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = stringResource(R.string.send_search_assets),
                        testTag = "send-asset-search",
                    )
                    Spacer(Modifier.height(Spacing.sm))
                    if (heldNonEvm.isEmpty() && evmOptions.isEmpty()) {
                        // BH-501: never a blank sheet offline.
                        HouseStateBlock(
                            heading = stringResource(R.string.send_no_assets_yet),
                            compact = true,
                            headingTestTag = "send-asset-empty",
                            actionLabel = stringResource(R.string.common_try_again),
                            actionTestTag = "send-asset-retry",
                            onAction = onRetry,
                        )
                    } else {
                        androidx.compose.foundation.lazy.LazyColumn(
                            modifier = Modifier.fillMaxWidth()
                                .heightIn(max = (androidx.compose.ui.platform
                                    .LocalConfiguration.current
                                    .screenHeightDp * 0.55f).dp),
                        ) {
                            items(
                                heldNonEvm,
                                key = { "nonevm-${it.kind}-${it.mint ?: "native"}" },
                            ) { entry ->
                                HouseRow(
                                    title = "${entry.symbol} · ${entry.name}",
                                    subtitle = formatTokenAmount(
                                        entry.balanceRaw,
                                        entry.decimals,
                                        entry.symbol,
                                    ),
                                    testTag = "send-asset-nonevm-${entry.kind}",
                                    onClick = {
                                        expanded = false
                                        onSelectNonEvm(entry)
                                    },
                                )
                            }
                            items(
                                evmOptions,
                                key = {
                                    "evm-${it.chain.chainId}-" +
                                        (it.contract?.lowercase() ?: "native")
                                },
                            ) { option ->
                                HouseRow(
                                    title = "${option.symbol} · ${option.chain.name}" +
                                        (com.bawa.wallet.ui.AssetFamily
                                            .variantTagForEvm(
                                                option.chain.chainId,
                                                option.contract,
                                            )?.let { tag -> " · $tag" } ?: ""),
                                    subtitle = option.balanceText,
                                    testTag = "send-asset-row-" +
                                        "${option.chain.chainId}-" +
                                        (option.contract?.lowercase() ?: "native"),
                                    onClick = {
                                        expanded = false
                                        onSelect(option)
                                    },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(Spacing.xl))
                }
            }
        }
    }
}
