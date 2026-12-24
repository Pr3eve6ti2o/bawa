package com.bawa.wallet.ui.screens

import com.bawa.wallet.ui.theme.SizeTokens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.bawa.wallet.R
import com.bawa.wallet.chains.Erc20
import com.bawa.wallet.chains.RpcClient
import com.bawa.wallet.qr.AddressValidation
import com.bawa.wallet.send.AddressScreen
import com.bawa.wallet.send.BatchEnsResolution
import com.bawa.wallet.send.BatchLegStatus
import com.bawa.wallet.send.BatchPolicy
import com.bawa.wallet.send.BatchRunner
import com.bawa.wallet.send.DefenseRecording
import com.bawa.wallet.send.DefenseSettings
import com.bawa.wallet.send.EnsResolver
import com.bawa.wallet.send.FailureKind
import com.bawa.wallet.send.FeeOracle
import com.bawa.wallet.send.FeeTier
import com.bawa.wallet.send.Poisoning
import com.bawa.wallet.send.RecipientProbe
import com.bawa.wallet.send.RecipientProbeResult
import com.bawa.wallet.send.ScreenResult
import com.bawa.wallet.send.SendErrorPresentation
import com.bawa.wallet.send.TokenScreen
import com.bawa.wallet.send.TxIntent
import com.bawa.wallet.ui.AssetRow
import com.bawa.wallet.ui.HouseField
import com.bawa.wallet.ui.Haptics
import com.bawa.wallet.ui.WalletViewModel
import com.bawa.wallet.ui.formatTokenAmount
import com.bawa.wallet.ui.formatTokenAmountExact
import com.bawa.wallet.ui.parseAmount
import com.bawa.wallet.ui.rememberHapticPerformer
import com.bawa.wallet.ui.WorkingButtonContent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.math.BigInteger
import com.bawa.wallet.ui.theme.Spacing
import com.bawa.wallet.ui.theme.asFigures

/**
 * G31 / W4-13 — batch send: one asset, several recipients,
 * one review, then a queue of ordinary single sends.
 *
 * Every leg runs the FULL per-recipient pipeline a single
 * send runs, in the same order (see [prepareBatchLeg]):
 * ENS resolution → amount validation → poisoning
 * classification (a both-ends match pauses that leg before
 * anything else runs, exactly as the single-send takeover
 * does) → Defense screening + recording → SendService
 * .prepare (simulation + sufficiency) → recipient probe.
 * A leg that fails preparation is BLOCKED in the review with
 * its reason — visible, removable, never silently dropped,
 * and the batch cannot start while one is blocked.
 *
 * Execution is BatchRunner's: per leg, a FRESH prepare (the
 * nonce only advances once the previous leg is mined), sign,
 * broadcast, await the receipt; the first failure stops the
 * queue and the remaining legs are reported NOT SENT. The
 * review states this in plain words before anything is
 * signed: these are separate transactions, not one combined
 * transaction.
 */

private data class BatchLegDraft(val recipient: String = "", val amountText: String = "")

/** BH-703: amount field grammar — digits and one dot only,
 *  capped like the keypad. Hex/text can never append. */
fun batchAmountInput(raw: String): String {
    // Truncate at the first wrong-type character: filtering
    // would merge an address tail's digits into the amount.
    val filtered = raw.takeWhile { it.isDigit() || it == '.' }
    val firstDot = filtered.indexOf('.')
    val cleaned = if (firstDot < 0) {
        filtered
    } else {
        filtered.substring(0, firstDot + 1) +
            filtered.substring(firstDot + 1).replace(".", "")
    }
    // A pasted tail's trailing zero is not typed precision
    // (only when wrong-type input was truncated; live typing
    // of 1.20 must keep its zero).
    val trimmed = if (filtered.length < raw.length && '.' in cleaned) {
        cleaned.trimEnd('0').trimEnd('.')
    } else {
        cleaned
    }
    return trimmed.take(com.bawa.wallet.ui.AmountEntryPolicy.MAX_CHARS)
}

/** BH-703: a bare amount in the To field is wrong-type
 *  input, never a recipient. */
fun batchRecipientLooksLikeAmount(raw: String): Boolean {
    val t = raw.trim()
    return t.isNotEmpty() && t.all { it.isDigit() || it == '.' }
}

private data class PreparedLeg(
    val draftIndex: Int,
    val resolved: String,
    val raw: BigInteger,
    val status: BatchLegStatus,
    val intent: TxIntent? = null,
    val screen: ScreenResult? = null,
    val recipientScreen: ScreenResult? = null,
    val probe: RecipientProbeResult? = null,
    val poisoningMatch: Poisoning.Match? = null,
    val blockedReason: String? = null,
) {
    /** The review's fee figure for this leg (worst case:
     *  gas limit × max fee + L1 data fee), zero until prepared.
     *  The figure is BatchPolicy.worstCaseFee — the single
     *  definition, so a freshly re-prepared leg's fee (the
     *  AUD-094 drift seam in the start handler) is computed
     *  the same way. AUD-063: an unknown L1 fee contributes
     *  nothing to the figure (l1FeeOrZero); the leg's intent
     *  carries the null for any surface that needs to label
     *  the exclusion. */
    val feeRaw: BigInteger
        get() = intent?.let { BatchPolicy.worstCaseFee(it) } ?: BigInteger.ZERO
}

private data class LegAcks(
    val tokenContract: Boolean = false,
    val screenFailure: Boolean = false,
    // AUD-006: the per-leg recipient-screen acknowledgement.
    val recipientScreenFailure: Boolean = false,
    val poisoning: Boolean = false,
    // W2C2: the per-leg allowlist acknowledgement.
    val allowlist: Boolean = false,
)

/** One leg as the review/progress surfaces render it. */
data class BatchLegView(
    val recipient: String,
    val amountText: String,
    val feeText: String?,
    val status: BatchLegStatus,
    val blockedReason: String? = null,
    val relationshipText: String? = null,
    val duplicate: Boolean = false,
    val needsTokenAck: Boolean = false,
    val tokenAck: Boolean = false,
    val needsScreenAck: Boolean = false,
    val screenAck: Boolean = false,
    // AUD-006: the leg's screening presentations (token +
    // recipient verdicts, via BatchScreenPresentation) and
    // the recipient-screen ack gate. Defaulted so existing
    // fixtures compose unchanged.
    val screenItems: List<com.bawa.wallet.send.BatchScreenItem> = emptyList(),
    val needsRecipientScreenAck: Boolean = false,
    val recipientScreenAck: Boolean = false,
    val needsPoisoningAck: Boolean = false,
    /** The leg's one-end lookalike match (bothEnds == false),
     *  rendered by the same banner the single send uses. */
    val oneEndMatch: Poisoning.Match? = null,
    val txHash: String? = null,
    val errorText: String? = null,
    // W2C2: the leg's allowlist gate (mode on + untrusted). The
    // verdict rides along so the review renders the same block
    // the single send renders, per leg.
    val needsAllowlistAck: Boolean = false,
    val allowlistAck: Boolean = false,
    val allowlistVerdict: com.bawa.wallet.send.AllowlistPolicy.Verdict? = null,
    val allowlistEnteredName: String? = null,
)

private enum class BatchStage { EDIT, REVIEW, DONE }

@Composable
fun BatchSendScreen(
    vm: WalletViewModel,
    initialAsset: AssetRow?,
    onBack: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val assets by vm.assets.collectAsState()
    val deviceTrustState by vm.deviceTrust.collectAsState()
    val addressBook by vm.addressBook.collectAsState()
    val history by vm.history.collectAsState()
    val myAddress by vm.address.collectAsState()
    // W2C2: the allowlist's trust sources (contacts with chain
    // scope, own accounts) + the mode flag.
    val contacts by vm.contacts.collectAsState()
    val accounts by vm.accounts.collectAsState()
    val allowlistOn = vm.services().prefs.getBoolean(DefenseSettings.KEY_ALLOWLIST, false)
    // The leg whose Add-to-contacts editor is open, if any.
    var allowlistEditorLeg by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    val app = vm.services()
    val haptics = rememberHapticPerformer()

    var asset by remember { mutableStateOf(initialAsset ?: assets.firstOrNull()) }
    var drafts by remember {
        mutableStateOf(listOf(BatchLegDraft(), BatchLegDraft()))
    }
    var tier by remember { mutableStateOf(FeeTier.NORMAL) }
    // C1: draft fee figure per leg (same FeeOracle estimate
    // as single Send) — the EDIT fee field was tier-only
    // with no figure (Phase B parity gap). Review figures
    // remain the prepared authority.
    var draftFeeRaw by remember { mutableStateOf<BigInteger?>(null) }
    var draftFeeByTier by remember {
        mutableStateOf<Map<FeeTier, BigInteger>>(emptyMap())
    }
    LaunchedEffect(asset?.chain?.chainId, asset?.contract, tier) {
        val a = asset
        if (a == null) {
            draftFeeRaw = null
            draftFeeByTier = emptyMap()
            return@LaunchedEffect
        }
        fun render(
            quotes: Map<FeeTier, com.bawa.wallet.send.FeeQuote?>,
        ) {
            draftFeeByTier = quotes.mapNotNull { (t, quote) ->
                quote?.let {
                    t to FeeOracle.draftEstimateWei(it, a.contract != null)
                }
            }.toMap()
            draftFeeRaw = draftFeeByTier[tier]
        }
        render(
            FeeTier.entries.associateWith {
                FeeOracle.cachedQuote(a.chain.chainId, it)
            },
        )
        val fresh = try {
            FeeOracle.quotes(RpcClient(a.chain))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        if (fresh != null &&
            kotlinx.coroutines.currentCoroutineContext()
                .let { it[kotlinx.coroutines.Job]?.isActive != false }
        ) {
            render(fresh)
        }
    }
    var stage by remember { mutableStateOf(BatchStage.EDIT) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var prepared by remember { mutableStateOf<List<PreparedLeg>>(emptyList()) }
    var acks by remember { mutableStateOf<Map<Int, LegAcks>>(emptyMap()) }
    var outcomes by remember {
        mutableStateOf<Map<Int, com.bawa.wallet.send.BatchLegOutcome>>(emptyMap())
    }
    var liveStatus by remember { mutableStateOf<Map<Int, BatchLegStatus>>(emptyMap()) }
    // The leg whose poisoning takeover is open, if any.
    var poisoningLeg by remember { mutableStateOf<Int?>(null) }

    val invalidRecipientReason = stringResource(R.string.batch_invalid_recipient)
    val validAmountReason = stringResource(R.string.batch_valid_amount_above_zero)
    val screeningOn = app.prefs.getBoolean(DefenseSettings.KEY_SCREENING, true)
    val relationshipOn = app.prefs.getBoolean(DefenseSettings.KEY_RELATIONSHIP, true)

    // The poisoning corpus, exactly the single-send sources.
    val poisoningCorpus = remember(addressBook, history) {
        (addressBook.map { it.address } +
            history.filter {
                it.direction == com.bawa.wallet.history.Direction.OUT && !it.pending
            }.mapNotNull { it.counterparty }).distinct()
    }
    LaunchedEffect(asset) { asset?.let { vm.loadHistory(it.chain) } }


    /** The post-poisoning half of a leg's preparation:
     *  screening (+ Defense recording), prepare, probe —
     *  Send.finishReview's steps, unchanged. */
    suspend fun completeBatchLeg(
        draftIndex: Int,
        resolved: String,
        raw: BigInteger,
        a: AssetRow,
        match: Poisoning.Match?,
    ): PreparedLeg {
        return try {
            val screen = if (screeningOn) {
                a.contract?.let { TokenScreen.screen(a.chain.chainId, it) }
            } else {
                null
            }
            val recipientScreen = if (screeningOn && a.contract == null) {
                AddressScreen.screen(a.chain.chainId, resolved)
            } else {
                null
            }
            val ranScreen = screen ?: recipientScreen
            if (ranScreen != null) {
                val rec = DefenseRecording.entryFor(ranScreen, System.currentTimeMillis())
                app.prefs.edit()
                    .putLong(DefenseSettings.KEY_LAST_SCREEN_AT, rec.atMillis)
                    .putString(DefenseSettings.KEY_LAST_SCREEN_LEVEL, rec.level)
                    .putString(DefenseSettings.KEY_LAST_SCREEN_FLAGS, rec.flags)
                    .putString(DefenseSettings.KEY_LAST_SCREEN_FAILURE, rec.failure)
                    .apply()
            }
            val from = vm.address.value
                ?: throw IllegalStateException("Wallet locked.")
            val intent = if (a.contract == null) {
                app.sendService.prepare(a.chain, from, resolved, raw, ByteArray(0), tier)
            } else {
                app.sendService.prepare(
                    a.chain, from, a.contract, BigInteger.ZERO,
                    Erc20.transferData(resolved, raw), tier,
                )
            }
            val probe = RecipientProbe.probe(RpcClient(a.chain), resolved)
            PreparedLeg(
                draftIndex, resolved, raw, BatchLegStatus.READY,
                intent = intent, screen = screen, recipientScreen = recipientScreen,
                probe = probe, poisoningMatch = match,
            )
        } catch (e: CancellationException) {
            // JOB5-WAVE2H (F-05): cancellation is the lifecycle
            // signal, not a per-leg block.
            throw e
        } catch (e: Exception) {
            PreparedLeg(
                draftIndex, resolved, raw, BatchLegStatus.BLOCKED,
                // QA-002: the per-leg block reason is the
                // classified plain-language line, never the
                // raw node text the exception carries.
                blockedReason = SendErrorPresentation.prepareLine(
                    e.message, a.chain.nativeSymbol,
                ).resolve(context),
                poisoningMatch = match,
            )
        }
    }

    /**
     * Prepares one leg through the full pipeline; the
     * both-ends poisoning pause returns AWAITING_POISON_ACK
     * with the rest of the pipeline NOT yet run, and
     * [completeBatchLeg] finishes it after the takeover's
     * acknowledgement — the single-send order, per leg.
     */
    suspend fun prepareBatchLeg(draftIndex: Int, draft: BatchLegDraft, a: AssetRow): PreparedLeg {
        // IMPORTEDB8 (R10): a chain-qualified leg (ERC-7828) is
        // parsed first — a qualifier that does not match this
        // batch's chain BLOCKS the leg by name; the send is
        // never retargeted, and the other legs still prepare.
        val parsed = com.bawa.wallet.send.ChainQualifiedAddress.parse(draft.recipient)
        val target = when (parsed) {
            is com.bawa.wallet.send.ChainQualifiedAddress.Parsed.Invalid ->
                return PreparedLeg(
                    draftIndex, draft.recipient.trim(), BigInteger.ZERO,
                    BatchLegStatus.BLOCKED,
                    blockedReason = parsed.reason,
                )
            is com.bawa.wallet.send.ChainQualifiedAddress.Parsed.Qualified -> {
                if (parsed.chainId != a.chain.chainId) {
                    return PreparedLeg(
                        draftIndex, draft.recipient.trim(), BigInteger.ZERO,
                        BatchLegStatus.BLOCKED,
                        blockedReason = com.bawa.wallet.send.ChainQualifiedAddress
                            .chainMismatchReason(parsed.chainId, a.chain.chainId, a.chain.name),
                    )
                }
                parsed.target
            }
            is com.bawa.wallet.send.ChainQualifiedAddress.Parsed.Plain -> parsed.target
        }
        val resolved = when {
            // AK F-01: resolution failure is contained PER LEG
            // by BatchEnsResolution — the leg BLOCKS with the
            // classified plain-language reason and the batch
            // preparation completes for the other legs; the
            // live RPC inside the name resolution can no
            // longer throw out of the batch flow. IMPORTEDB8: the
            // resolver is the TLD dispatcher (.eth → ENS,
            // .bnb/.arb → SPACE ID, .sns/.sol refused by
            // name); its thrown reasons carry the wording.
            com.bawa.wallet.send.NameServices.isName(target) ->
                when (
                    val named = BatchEnsResolution.resolve(
                        target, a.chain.nativeSymbol,
                        resolveLine = { it.resolve(context) },
                    ) { com.bawa.wallet.send.NameServices.resolveForEvm(it, a.chain) }
                ) {
                    is BatchEnsResolution.Outcome.Resolved -> named.address
                    is BatchEnsResolution.Outcome.Blocked -> return PreparedLeg(
                        draftIndex, draft.recipient.trim(), BigInteger.ZERO,
                        BatchLegStatus.BLOCKED,
                        blockedReason = named.reason,
                    )
                }
            AddressValidation.isValidEvmAddress(target) -> target
            else -> return PreparedLeg(
                draftIndex, draft.recipient.trim(), BigInteger.ZERO,
                BatchLegStatus.BLOCKED,
                blockedReason = invalidRecipientReason,
            )
        }
        val raw = parseAmount(draft.amountText, a.decimals)
        if (raw == null || raw.signum() <= 0) {
            return PreparedLeg(
                draftIndex, resolved, BigInteger.ZERO, BatchLegStatus.BLOCKED,
                blockedReason = validAmountReason,
            )
        }
        val match = Poisoning.classify(resolved, poisoningCorpus, Poisoning.Family.EVM)
        if (match != null && match.bothEnds) {
            return PreparedLeg(
                draftIndex, resolved, raw, BatchLegStatus.AWAITING_POISON_ACK,
                poisoningMatch = match,
            )
        }
        return completeBatchLeg(draftIndex, resolved, raw, a, match)
    }
    fun prepareAll() {
        val a = asset ?: return
        busy = true; error = null
        scope.launch {
            try {
                val results = mutableListOf<PreparedLeg>()
                drafts.forEachIndexed { index, draft ->
                    // AK F-01, driver level: even a leg failure
                    // the pipeline did not classify is contained
                    // to THAT leg (BLOCKED, classified reason) —
                    // prepareAll had try/finally but no catch, so
                    // any escape cancelled the whole preparation.
                    results += try {
                        prepareBatchLeg(index, draft, a)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        PreparedLeg(
                            index, draft.recipient.trim(), BigInteger.ZERO,
                            BatchLegStatus.BLOCKED,
                            blockedReason = SendErrorPresentation.prepareLine(
                                e.message, a.chain.nativeSymbol,
                            ).resolve(context),
                        )
                    }
                }
                prepared = results
                acks = emptyMap()
                outcomes = emptyMap()
                liveStatus = emptyMap()
                stage = BatchStage.REVIEW
            } finally {
                busy = false
            }
        }
    }

    // W2C2: the Add-to-contacts editor for one leg — hosted
    // here so the batch continues in place; on save the
    // contacts flow updates and the leg's live verdict clears.
    allowlistEditorLeg?.let { legIndex ->
        val leg = prepared.firstOrNull { it.draftIndex == legIndex }
        if (leg != null) {
            ContactEditorContent(
                initial = null,
                initialName = drafts.getOrNull(legIndex)?.recipient?.trim()
                    ?.takeIf { EnsResolver.isEnsName(it) } ?: "",
                initialAddress = leg.resolved,
                onSave = { name, note, addresses ->
                    vm.saveContact(null, name, note, addresses)
                    allowlistEditorLeg = null
                },
                onDelete = null,
                onBack = { allowlistEditorLeg = null },
            )
            return
        }
    }

    // The poisoning takeover for one leg: the same content and
    // the same draft-bound acknowledgement as the single-send
    // takeover; continuing finishes THAT leg's preparation.
    poisoningLeg?.let { legIndex ->
        val leg = prepared.firstOrNull { it.draftIndex == legIndex }
        val match = leg?.poisoningMatch
        if (leg != null && match != null) {
            Column(
                modifier = Modifier.fillMaxSize().padding(Spacing.lg)
                    .verticalScroll(rememberScrollState()),
            ) {
                HouseTopBar(title = stringResource(R.string.batch_send_to_many), onBack = { poisoningLeg = null })
                Spacer(Modifier.height(Spacing.md))
                PoisoningTakeoverContent(
                    match = match,
                    busy = busy,
                    onEdit = { poisoningLeg = null },
                    onContinue = {
                        val a = asset
                        if (a != null) {
                            busy = true
                            scope.launch {
                                try {
                                    val completed = completeBatchLeg(
                                        leg.draftIndex, leg.resolved, leg.raw, a, match,
                                    )
                                    prepared = prepared.map {
                                        if (it.draftIndex == leg.draftIndex) completed else it
                                    }
                                    acks = acks + (leg.draftIndex to
                                        (acks[leg.draftIndex] ?: LegAcks()).copy(poisoning = true))
                                } finally {
                                    busy = false
                                    poisoningLeg = null
                                }
                            }
                        }
                    },
                )
            }
            return
        }
    }

    // BH-703: CTA pinned below the scroll column — it can
    // never collapse to a fold sliver as fields fill.
    Column(
        modifier = Modifier.fillMaxSize().padding(Spacing.lg),
    ) {
    Column(
        modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
    ) {
        HouseTopBar(title = stringResource(R.string.batch_send_to_many), onBack = onBack)
        error?.let {
            Spacer(Modifier.height(Spacing.sm))
            HouseBanner(text = it, tone = HouseBannerTone.DANGER)
        }
        Spacer(Modifier.height(Spacing.md))

        when (stage) {
            BatchStage.EDIT -> {
                HousePickerField(
                    strongMenuOption = true,
                    label = stringResource(R.string.batch_asset),
                    value = asset?.let { "${it.symbol} · ${it.chain.name} (${it.balanceText})" }
                        ?: stringResource(R.string.batch_select_asset),
                    options = assets.map { "${it.symbol} · ${it.chain.name} (${it.balanceText})" },
                    onSelect = { asset = assets[it] },
                )
                Spacer(Modifier.height(Spacing.md))
                drafts.forEachIndexed { index, draft ->
                    // B5: each recipient is one grouped card —
                    // rows read as legs, not a field wall.
                    HouseGroupCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        // Wave39: heading/Remove align first line at large font.
                        verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.batch_recipient_n, index + 1), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = Int.MAX_VALUE) // Wave24 full ink; Wave39 recipient heading identity uncapped.
                        if (drafts.size > 1) {
                            HouseTextButton(
                                label = stringResource(R.string.batch_remove),
                                onClick = { drafts = drafts.filterIndexed { i, _ -> i != index } },
                            )
                        }
                    }
                    HouseField(
                        value = draft.recipient,
                        onValueChange = { value ->
                            drafts = drafts.mapIndexed { i, d ->
                                if (i == index) d.copy(recipient = value) else d
                            }
                        },
                        label = stringResource(R.string.batch_to),
                        // QA-014: NOT single-line — a pasted
                        // address wraps across lines and stays
                        // fully visible (the single-send field's
                        // presentation); singleLine scrolled it
                        // sideways with the start out of view.
                        singleLine = false,
                        modifier = Modifier.fillMaxWidth().testTag("batch-recipient-$index"),
                    )
                    HouseField(
                        value = draft.amountText,
                        onValueChange = { value ->
                            val cleaned = batchAmountInput(value)
                            drafts = drafts.mapIndexed { i, d ->
                                if (i == index) d.copy(amountText = cleaned) else d
                            }
                        },
                        label = asset?.symbol?.let {
                            stringResource(R.string.batch_amount_symbol, it)
                        } ?: stringResource(R.string.batch_amount),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("batch-amount-$index"),
                    )
                    }
                    Spacer(Modifier.height(Spacing.sm))
                }
                if (drafts.size < BatchPolicy.MAX_LEGS) {
                    HouseSecondaryButton(label = stringResource(R.string.batch_add_recipient), modifier = Modifier.fillMaxWidth(), testTag = "batch-add-leg", onClick = { drafts = drafts + BatchLegDraft() })
                }
                Spacer(Modifier.height(Spacing.sm))
                // C1: tier + per-leg figure + total for the
                // current leg count, in the primary view.
                val feeAsset = asset
                val eachWord = stringResource(R.string.batch_fee_each)
                val totalWord = stringResource(R.string.common_total)
                fun feeFigure(raw: BigInteger?): String? =
                    if (feeAsset != null && raw != null) {
                        // BH-703: exact figures so each x legs
                        // reconciles with the printed total
                        // (rounded each/total contradicted).
                        "~" + formatTokenAmountExact(
                            raw,
                            feeAsset.chain.nativeDecimals,
                            feeAsset.chain.nativeSymbol,
                        )
                    } else {
                        null
                    }
                HousePickerField(
                    strongMenuOption = true,
                    // QA2-009: one fee vocabulary across the
                    // app — Send also calls this field
                    // "Network fee".
                    label = stringResource(R.string.batch_network_fee),
                    value = tier.label() +
                        (feeFigure(draftFeeRaw)?.let { each ->
                            " · $each $eachWord" +
                                (feeFigure(
                                    draftFeeRaw?.multiply(
                                        BigInteger.valueOf(
                                            drafts.size.toLong(),
                                        ),
                                    ),
                                )?.let { total ->
                                    " · $total $totalWord"
                                } ?: "")
                        } ?: ""),
                    options = FeeTier.entries.map { option ->
                        option.label() +
                            (feeFigure(draftFeeByTier[option])
                                ?.let { " · $it $eachWord" } ?: "")
                    },
                    onSelect = { tier = FeeTier.entries[it] },
                )
            }

            BatchStage.REVIEW, BatchStage.DONE -> {
                val a = asset
                if (a == null) {
                    Text(
                        stringResource(R.string.batch_choose_asset_first),
                        // Wave25: completeness verdict
                        // bodyMedium full ink.
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        // Wave44: batch completeness verdict uncapped.
                        maxLines = Int.MAX_VALUE,
                    )
                } else {
                    val duplicates = BatchPolicy.duplicateLegs(prepared.map { it.resolved })
                    // W2C2: per-leg allowlist verdicts, computed
                    // LIVE from the current sources — adding a
                    // leg's recipient to contacts clears its
                    // gate without re-preparing the batch.
                    val confirmedOut = history
                        .filter {
                            it.direction == com.bawa.wallet.history.Direction.OUT && !it.pending
                        }
                        .mapNotNull { it.counterparty }
                        .toSet()
                    val legVerdicts = prepared.associate { leg ->
                        leg.draftIndex to com.bawa.wallet.send.AllowlistPolicy.evaluate(
                            recipient = leg.resolved,
                            chainId = a.chain.chainId,
                            contacts = contacts.flatMap { contact ->
                                contact.addresses.map {
                                    com.bawa.wallet.send.AllowlistPolicy.ContactTrust(
                                        it.address, it.chainId,
                                    )
                                }
                            },
                            ownAccounts = accounts.map { it.address },
                            confirmedOut = confirmedOut,
                        )
                    }
                    val views = prepared.map { leg ->
                        val legAcks = acks[leg.draftIndex] ?: LegAcks()
                        val outcome = outcomes[leg.draftIndex]
                        val status = outcome?.status ?: liveStatus[leg.draftIndex] ?: leg.status
                        BatchLegView(
                            recipient = leg.resolved,
                            amountText = formatTokenAmount(leg.raw, a.decimals, a.symbol),
                            feeText = leg.intent?.let {
                                formatTokenAmount(leg.feeRaw, a.chain.nativeDecimals, a.chain.nativeSymbol)
                            },
                            status = status,
                            blockedReason = leg.blockedReason,
                            relationshipText = relationshipTextFor(
                                leg.resolved, myAddress, history, relationshipOn,
                            ),
                            duplicate = leg.draftIndex in duplicates,
                            needsTokenAck = leg.probe is RecipientProbeResult.TokenContract,
                            tokenAck = legAcks.tokenContract,
                            needsScreenAck = leg.screen?.failure == FailureKind.PERMANENT,
                            screenAck = legAcks.screenFailure,
                            // AUD-006: both screens' verdicts
                            // reach the review (they were
                            // computed and then dropped), and a
                            // permanently failed recipient
                            // screen joins the ack gates.
                            screenItems = com.bawa.wallet.send.BatchScreenPresentation
                                .items(leg.screen, leg.recipientScreen),
                            needsRecipientScreenAck =
                                com.bawa.wallet.send.BatchScreenPresentation
                                    .needsRecipientScreenAck(leg.recipientScreen),
                            recipientScreenAck = legAcks.recipientScreenFailure,
                            needsPoisoningAck = leg.status == BatchLegStatus.AWAITING_POISON_ACK,
                            oneEndMatch = leg.poisoningMatch?.takeIf { !it.bothEnds },
                            txHash = outcome?.txHash,
                            errorText = outcome?.error,
                            needsAllowlistAck = com.bawa.wallet.send.AllowlistPolicy
                                .gateFires(
                                    allowlistOn,
                                    legVerdicts[leg.draftIndex]
                                        ?: com.bawa.wallet.send.AllowlistPolicy.Verdict.UNTRUSTED,
                                ),
                            allowlistAck = legAcks.allowlist,
                            allowlistVerdict = legVerdicts[leg.draftIndex],
                            allowlistEnteredName = drafts.getOrNull(leg.draftIndex)
                                ?.recipient?.trim()
                                ?.takeIf { EnsResolver.isEnsName(it) },
                        )
                    }
                    // Cumulative sufficiency (BatchPolicy): the
                    // batch spends one balance across legs, a
                    // check no single prepare can make.
                    val batchError = if (stage == BatchStage.REVIEW) {
                        batchSufficiencyError(a, assets, prepared)
                    } else {
                        null
                    }
                    val allReady = prepared.isNotEmpty() &&
                        prepared.all { it.status == BatchLegStatus.READY }
                    val acksComplete = prepared.all { leg ->
                        val legAcks = acks[leg.draftIndex] ?: LegAcks()
                        (leg.probe !is RecipientProbeResult.TokenContract || legAcks.tokenContract) &&
                            (leg.screen?.failure != FailureKind.PERMANENT || legAcks.screenFailure) &&
                            // AUD-006: the recipient screen's
                            // permanent failure gates too.
                            (leg.recipientScreen?.failure != FailureKind.PERMANENT ||
                                legAcks.recipientScreenFailure) &&
                            // W2C2: every leg's allowlist ack
                            // joins the batch's arm condition.
                            (!com.bawa.wallet.send.AllowlistPolicy.gateFires(
                                allowlistOn,
                                legVerdicts[leg.draftIndex]
                                    ?: com.bawa.wallet.send.AllowlistPolicy.Verdict.UNTRUSTED,
                            ) || legAcks.allowlist)
                    }
                    BatchReviewContent(
                        legs = views,
                        totalAmountText = formatTokenAmount(
                            BatchPolicy.totalRaw(prepared.map { it.raw }), a.decimals, a.symbol,
                        ),
                        totalFeeText = formatTokenAmount(
                            BatchPolicy.totalFeeRaw(prepared.map { it.feeRaw }),
                            a.chain.nativeDecimals, a.chain.nativeSymbol,
                        ),
                        chainName = a.chain.name,
                        batchError = batchError,
                        startEnabled = stage == BatchStage.REVIEW && allReady &&
                            acksComplete && batchError == null && !busy,
                        // R1 (gap #5): why Start is disabled, on Start.
                        startBlocker = when {
                            batchError != null -> stringResource(R.string.batch_fix_error_above)
                            !allReady -> stringResource(R.string.batch_waiting_for_checks)
                            !acksComplete -> stringResource(R.string.batch_confirm_warnings_above)
                            else -> null
                        },
                        busy = busy,
                        finished = stage == BatchStage.DONE,
                        // S6-2: the device-trust signing banner.
                        deviceTrustBanner = com.bawa.wallet.ui.DeviceTrustPolicy.signingBannerText(deviceTrustState),
                        deviceTrustBlocked = deviceTrustState.verdict == com.bawa.wallet.ui.DeviceTrustVerdict.BLOCK_SIGNING,
                        onTokenAck = { index, checked ->
                            acks = acks + (index to
                                (acks[index] ?: LegAcks()).copy(tokenContract = checked))
                        },
                        onScreenAck = { index, checked ->
                            acks = acks + (index to
                                (acks[index] ?: LegAcks()).copy(screenFailure = checked))
                        },
                        onRecipientScreenAck = { index, checked ->
                            acks = acks + (index to
                                (acks[index] ?: LegAcks()).copy(recipientScreenFailure = checked))
                        },
                        onAllowlistAck = { index, checked ->
                            acks = acks + (index to
                                (acks[index] ?: LegAcks()).copy(allowlist = checked))
                        },
                        onAllowlistAddContact = { index -> allowlistEditorLeg = index },
                        onPoisoningReview = { index -> poisoningLeg = index },
                        onRemoveLeg = { index ->
                            drafts = drafts.filterIndexed { i, _ -> i != index }
                            prepared = emptyList()
                            stage = BatchStage.EDIT
                        },
                        onStart = {
                            busy = true; error = null
                            scope.launch {
                                try {
                                    // PR-8: the step-up gate,
                                    // once for the whole batch, on
                                    // the legs' total at the asset
                                    // row's own price — one user
                                    // action, one signing decision,
                                    // not a challenge per leg.
                                    val batchPrice = a.usdPrice
                                    vm.requireStepUp(
                                        "send",
                                        if (batchPrice == null) {
                                            com.bawa.wallet.ui.StepUpValue.Unpriceable
                                        } else {
                                            com.bawa.wallet.ui.StepUpValue.Priced(
                                                prepared.fold(java.math.BigDecimal.ZERO) { acc, leg ->
                                                    acc + java.math.BigDecimal(leg.raw)
                                                        .movePointLeft(a.decimals)
                                                } * batchPrice,
                                            )
                                        },
                                    )
                                    val results = BatchRunner.run(
                                        legCount = prepared.size,
                                        resolveLine = { it.resolve(context) },
                                        prepare = { i ->
                                            // UI2-5 SEAM (AUD-094): each leg is
                                            // re-prepared here, fresh, so its
                                            // executed fee can drift from the
                                            // reviewed leg.feeRaw. The abort-on-
                                            // drift variant slots in at this
                                            // exact point — both figures are in
                                            // scope (the fresh intent below and
                                            // leg.feeRaw, both computed by
                                            // BatchPolicy.worstCaseFee), and a
                                            // throw here already stops the queue
                                            // (FAILED + NOT_SENT for the rest);
                                            // a distinct ABORTED presentation
                                            // would need a new BatchLegStatus,
                                            // the UNCONFIRMED precedent. NOT
                                            // built: the abort policy is
                                            // Bawa's open decision (see
                                            // branches/UI2-5-batchsend.md).
                                            // Today's behaviour is the plan's
                                            // default — the review discloses
                                            // the re-quote and execution
                                            // proceeds on the fresh figures.
                                            val leg = prepared[i]
                                            val from = vm.address.value
                                                ?: throw IllegalStateException("Wallet locked.")
                                            if (a.contract == null) {
                                                app.sendService.prepare(
                                                    a.chain, from, leg.resolved, leg.raw,
                                                    ByteArray(0), tier,
                                                )
                                            } else {
                                                app.sendService.prepare(
                                                    a.chain, from, a.contract, BigInteger.ZERO,
                                                    Erc20.transferData(leg.resolved, leg.raw), tier,
                                                )
                                            }
                                        },
                                        execute = { intent ->
                                            val hash = app.sendService.execute(
                                                a.chain, intent, vm.currentSigner(),
                                            )
                                            vm.notePendingHash(a.chain.chainId, hash)
                                            haptics.perform(Haptics.Action.BROADCAST)
                                            hash
                                        },
                                        // qr-send F21: the TYPED outcome —
                                        // no runCatching-to-null conversion
                                        // and no message-text matching; a
                                        // TimedOut outcome is what makes
                                        // the leg UNCONFIRMED in the runner.
                                        awaitOutcome = { hash ->
                                            app.sendService.awaitConfirmationOutcome(a.chain, hash)
                                        },
                                        onStatus = { i, status ->
                                            liveStatus = liveStatus +
                                                (prepared[i].draftIndex to status)
                                        },
                                    )
                                    outcomes = results.associateBy { it.index }
                                        .mapKeys { (i, _) -> prepared[i].draftIndex }
                                    stage = BatchStage.DONE
                                    vm.refreshAll()
                                } catch (e: Exception) {
                                    // QA-002: classified presentation
                                    // at the batch level too.
                                    error = SendErrorPresentation.prepareLine(
                                        e.message, a.chain.nativeSymbol,
                                    ).resolve(context)
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        onBackToEdit = {
                            prepared = emptyList()
                            stage = BatchStage.EDIT
                        },
                        onDone = onBack,
                    )
                }
            }
        }
    }
    if (stage == BatchStage.EDIT) {
        // BH-703: validation named on the pinned CTA.
        val batchAsset = asset
        val anyWrongType = drafts.any {
            batchRecipientLooksLikeAmount(it.recipient)
        }
        val anyInvalidRecipient = drafts.any {
            it.recipient.isNotBlank() &&
                com.bawa.wallet.ui.RecipientShapePolicy
                    .isClearlyInvalid(it.recipient, it.amountText.isNotBlank())
        }
        val duplicateRecipients = drafts
            .map { it.recipient.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .let { it.size != it.distinct().size }
        val totalRaw = if (batchAsset != null) {
            drafts.fold(java.math.BigInteger.ZERO) { acc, draft ->
                acc + (com.bawa.wallet.ui.parseAmount(
                    draft.amountText, batchAsset.decimals,
                ) ?: java.math.BigInteger.ZERO)
            }
        } else {
            java.math.BigInteger.ZERO
        }
        val overBalance = batchAsset != null &&
            totalRaw > batchAsset.rawBalance
        if (duplicateRecipients) {
            Text(
                stringResource(R.string.batch_duplicate_recipient),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("batch-duplicate"),
            )
            Spacer(Modifier.height(Spacing.xs))
        }
        HousePrimaryButton(
            label = stringResource(R.string.batch_review_batch),
            blockerLabel = when {
                busy -> stringResource(R.string.batch_checking)
                asset == null -> stringResource(R.string.batch_select_asset)
                drafts.any { it.recipient.isBlank() } ->
                    stringResource(R.string.batch_enter_recipients)
                anyWrongType || anyInvalidRecipient ->
                    stringResource(R.string.batch_check_recipients)
                drafts.any { it.amountText.isBlank() } ->
                    stringResource(R.string.batch_enter_amounts)
                overBalance -> stringResource(R.string.batch_not_enough)
                else -> stringResource(R.string.batch_enter_amounts)
            },
            enabled = !busy && asset != null && !anyWrongType &&
                !anyInvalidRecipient && !overBalance &&
                drafts.none { it.recipient.isBlank() || it.amountText.isBlank() },
            testTag = "batch-review",
            onClick = { prepareAll() },
        )
    }

    }
}

// DL-249: the shared mapping (QA2-009's names live there).
private fun FeeTier.label(): String = com.bawa.wallet.send.FeeTierLabels.name(this)

/** Plain status words for a leg — never the enum's name. */
@Composable
fun batchLegStatusLabel(status: BatchLegStatus): String = when (status) {
    BatchLegStatus.PENDING -> stringResource(R.string.batch_status_not_checked_yet)
    BatchLegStatus.PREPARING -> stringResource(R.string.batch_checking)
    BatchLegStatus.READY -> stringResource(R.string.batch_status_ready)
    BatchLegStatus.BLOCKED -> stringResource(R.string.batch_status_blocked)
    BatchLegStatus.AWAITING_POISON_ACK -> stringResource(R.string.batch_status_warning_to_review)
    BatchLegStatus.SENDING -> stringResource(R.string.batch_status_sending)
    BatchLegStatus.CONFIRMING -> stringResource(R.string.batch_status_confirming)
    BatchLegStatus.SENT -> stringResource(R.string.batch_status_sent)
    // AUD-002: a timed-out leg is unresolved, never "Failed".
    BatchLegStatus.UNCONFIRMED -> stringResource(R.string.batch_status_not_confirmed_yet)
    BatchLegStatus.FAILED -> stringResource(R.string.batch_status_failed)
    BatchLegStatus.NOT_SENT -> stringResource(R.string.batch_status_not_sent)
}

/** The single-send relationship rule, per leg (B14/G13): the
 *  same three outcomes, from the same history corpus. */
@Composable
private fun relationshipTextFor(
    recipient: String,
    myAddress: String?,
    history: List<com.bawa.wallet.history.HistoryItem>,
    relationshipOn: Boolean,
): String? {
    if (!relationshipOn) return null
    if (myAddress != null && recipient.equals(myAddress, ignoreCase = true)) {
        return stringResource(R.string.batch_own_wallet)
    }
    val n = history.count {
        it.direction == com.bawa.wallet.history.Direction.OUT &&
            it.counterparty?.equals(recipient, ignoreCase = true) == true
    }
    return if (n > 0) {
        pluralStringResource(R.plurals.batch_sent_to_address_before, n, n)
    } else {
        stringResource(R.string.batch_first_time_sending)
    }
}

/**
 * The batch-level affordability check: for a native asset the
 * legs' (value + fee) debits accumulate against the balance;
 * for a token, the amounts accumulate against the token
 * balance and the fees against the native balance. Returns
 * the plain-language block, or null when the queue is
 * affordable. Only meaningful once every leg is READY (the
 * fees exist); blocked legs report themselves.
 */
@Composable
private fun batchSufficiencyError(
    asset: AssetRow,
    assets: List<AssetRow>,
    prepared: List<PreparedLeg>,
): String? {
    if (prepared.isEmpty() || prepared.any { it.status != BatchLegStatus.READY }) return null
    if (asset.contract == null) {
        val debits = prepared.map { it.raw + it.feeRaw }
        val leg = BatchPolicy.firstUnaffordableLeg(debits, asset.rawBalance)
        if (leg >= 0) {
            return stringResource(
                R.string.batch_recipient_past_balance, leg + 1, asset.symbol,
            )
        }
        return null
    }
    val tokenTotal = BatchPolicy.totalRaw(prepared.map { it.raw })
    if (tokenTotal > asset.rawBalance) {
        return stringResource(R.string.batch_legs_send_more, asset.symbol)
    }
    val native = assets.firstOrNull {
        it.chain.chainId == asset.chain.chainId && it.contract == null
    }
    val feeTotal = BatchPolicy.totalFeeRaw(prepared.map { it.feeRaw })
    if (native != null && feeTotal > native.rawBalance) {
        return stringResource(
            R.string.batch_fees_exceed_balance, asset.chain.nativeSymbol,
        )
    }
    return null
}

/**
 * The batch review: every leg with its amount, fee, checks
 * and acknowledgements; the totals; and the execution
 * semantics in plain words BEFORE anything can be signed.
 * Extracted for capture tests, in the SendReviewContent
 * pattern.
 */
@Composable
fun BatchReviewContent(
    legs: List<BatchLegView>,
    totalAmountText: String,
    totalFeeText: String,
    chainName: String,
    batchError: String?,
    startEnabled: Boolean,
    startBlocker: String? = null,
    busy: Boolean,
    finished: Boolean,
    onTokenAck: (Int, Boolean) -> Unit,
    onScreenAck: (Int, Boolean) -> Unit,
    // AUD-006: defaulted so existing fixture call sites compile.
    onRecipientScreenAck: (Int, Boolean) -> Unit = { _, _ -> },
    // W2C2: defaulted so pre-W2C2 fixture call sites compile.
    onAllowlistAck: (Int, Boolean) -> Unit = { _, _ -> },
    onAllowlistAddContact: (Int) -> Unit = {},
    // S6-2 (defaulted so existing harnesses compile): the
    // device-trust signing banner; null = OK verdict.
    deviceTrustBanner: String? = null,
    deviceTrustBlocked: Boolean = false,
    onPoisoningReview: (Int) -> Unit,
    onRemoveLeg: (Int) -> Unit,
    onStart: () -> Unit,
    onBackToEdit: () -> Unit,
    onDone: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        if (deviceTrustBanner != null) {
            DeviceTrustBanner(deviceTrustBanner, deviceTrustBlocked)
        }
        // UI2-5: the header is the count and the chain — the
        // stage is the screen's own context (the editor's
        // review button led here), and the budget below is
        // spent on figures, not on naming the stage again.
        Text(
            pluralStringResource(
                R.plurals.batch_recipients_on_chain, legs.size, legs.size, chainName,
            ),
            // Makeover IV B5: verdict-first header.
            style = MaterialTheme.typography.titleLarge,
            // Wave24: review header explicit full ink.
            color = MaterialTheme.colorScheme.onSurface,
            // Wave44: batch recipients header uncapped.
            maxLines = Int.MAX_VALUE,
        )
        // The honesty line, stated before starting (W4-13):
        // a queue of separate transactions, stop-on-failure.
        // UI2-5 (AUD-094): the surface carries the one fact —
        // separate transactions — in 5 words; the full text
        // stands verbatim one tap away in the expander (VU7
        // pattern: a clean-state disclosure, so folding is
        // permitted; warnings never fold, and none of this
        // text is a warning).
        NoteRow(stringResource(R.string.batch_one_separate_transaction))
        HouseDetailsExpander(testTag = "batch-review-details") {
            Text(
                stringResource(R.string.batch_separate_transactions_detail),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                // Wave44: batch separate detail uncapped.
                maxLines = Int.MAX_VALUE,
            )
        }
        legs.forEachIndexed { index, leg ->
            HouseGroupCard(modifier = Modifier.testTag("batch-leg-$index")) {
                // Wave12: HouseValuePair stacks the pill
                // under the title when they cannot share
                // a line — the weighted Row broke both
                // mid-word ("Recipien/t 1", "Warnin/g to
                // review", 320/font2 capture).
                HouseValuePair(
                    leading = {
                        Text(
                            stringResource(
                                R.string.batch_recipient_n,
                                index + 1,
                            ),
                            // Wave6: same title species as
                            // the editor's recipient card.
                            style = MaterialTheme.typography
                                .titleMedium,
                            // Wave24: recipient heading explicit full ink.
                            color = MaterialTheme.colorScheme.onSurface,
                            // Wave44: batch recipient identity uncapped.
                            maxLines = Int.MAX_VALUE,
                        )
                    },
                    trailing = {
                        HouseStatusPill(
                            text = batchLegStatusLabel(
                                leg.status,
                            ),
                            tone = when (leg.status) {
                                BatchLegStatus.SENT ->
                                    ChipTone.OK
                                BatchLegStatus.BLOCKED,
                                BatchLegStatus.FAILED ->
                                    ChipTone.FAILED
                                BatchLegStatus.READY ->
                                    ChipTone.OK
                                else -> ChipTone.WARNING
                            },
                            // Wave6: long status words wrap
                            // in the pill, never squeeze
                            // the title.
                            wrapLabel = true,
                            modifier = Modifier.testTag(
                                "batch-leg-status-$index",
                            ),
                        )
                    },
                )
                AddressBlock(leg.recipient)
                // Wave11: a long amount stacks above its
                // fee at full card width — side by side the
                // mono ladder ellipsised the money itself
                // ("1,234.56789 …", unit hidden, capture).
                // Short amounts keep the one-line anatomy.
                if (leg.amountText.length > 10 ||
                    androidx.compose.ui.platform.LocalDensity
                        .current.fontScale > 1.15f
                ) {
                    Column(
                        verticalArrangement =
                            androidx.compose.foundation.layout
                                .Arrangement.spacedBy(Spacing.xs),
                    ) {
                        HouseMonoFigure(
                            leg.amountText,
                            style = MaterialTheme.typography
                                .titleMedium,
                            // Wave24: amount money explicit full ink.
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        leg.feeText?.let {
                            // Wave12: fee figure+unit stay
                            // together (no "0.00042 / ETH"
                            // orphan unit) and in full ink —
                            // it is money, not metadata.
                            Text(
                                stringResource(
                                    R.string.batch_fee_up_to,
                                    it.replace(' ', '\u00A0'),
                                ),
                                style = MaterialTheme.typography
                                    .bodyMedium,
                                color = MaterialTheme.colorScheme
                                    .onSurface,
                                // Wave44: batch fee money uncapped.
                                maxLines = Int.MAX_VALUE,
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        // Wave39: amount/fee money align first line at large font.
                        verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically,
                    ) {
                        androidx.compose.foundation.layout.Box(
                            modifier = Modifier.weight(1.2f),
                        ) {
                            HouseMonoFigure(
                                leg.amountText,
                                style = MaterialTheme.typography
                                    .titleMedium,
                            )
                        }
                        leg.feeText?.let {
                            Spacer(Modifier.width(Spacing.md))
                            Text(
                                stringResource(
                                    R.string.batch_fee_up_to,
                                    it.replace(' ', '\u00A0'),
                                ),
                                // Wave15: batch fee figure body strength.
                                style = MaterialTheme.typography
                                    .bodyMedium.asFigures(),
                                color = MaterialTheme.colorScheme
                                    .onSurface,
                                // Wave39: fee money uncapped.
                                maxLines = Int.MAX_VALUE,
                                textAlign = androidx.compose.ui
                                    .text.style.TextAlign.End,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                leg.relationshipText?.let { NoteRow(it) }
                if (leg.duplicate) {
                    NoteRow(stringResource(R.string.batch_same_recipient))
                }
                leg.oneEndMatch?.let { PoisoningOneEndBanner(match = it) }
                when {
                    leg.status == BatchLegStatus.BLOCKED -> {
                        HouseBanner(
                            text = stringResource(
                                R.string.batch_leg_blocked,
                                leg.blockedReason
                                    ?: stringResource(R.string.batch_leg_could_not_be_prepared),
                            ),
                            tone = HouseBannerTone.DANGER,
                        )
                        HouseSecondaryButton(label = stringResource(R.string.batch_remove_this_recipient), testTag = "batch-leg-remove-$index", onClick = { onRemoveLeg(index) })
                    }
                    leg.status == BatchLegStatus.AWAITING_POISON_ACK -> {
                        HouseBanner(
                            text = stringResource(R.string.batch_similar_address_review),
                            tone = HouseBannerTone.DANGER,
                        )
                        HousePrimaryButton(label = stringResource(R.string.batch_review_the_warning), testTag = "batch-leg-poisoning-$index", onClick = { onPoisoningReview(index) })
                    }
                    leg.status == BatchLegStatus.UNCONFIRMED -> {
                        // AUD-002: unresolved, not failed — the
                        // transaction may still mine, so the leg
                        // carries its hash and the instruction
                        // to check before ever re-sending. It is
                        // never presented as a failure (which
                        // would invite a double-paying re-send)
                        // and never as sent.
                        HouseBanner(
                            text = leg.errorText
                                ?: stringResource(R.string.batch_timed_out_check),
                            tone = HouseBannerTone.CAUTION,
                        )
                        leg.txHash?.let {
                            NoteRow(stringResource(R.string.batch_transaction_preview, "${it.take(10)}…${it.takeLast(8)}"))
                        }
                    }
                    leg.status == BatchLegStatus.FAILED -> {
                        HouseBanner(
                            text = stringResource(
                                R.string.batch_leg_failed,
                                leg.errorText
                                    ?: stringResource(R.string.batch_leg_could_not_be_sent),
                            ),
                            tone = HouseBannerTone.DANGER,
                        )
                    }
                    leg.status == BatchLegStatus.NOT_SENT -> {
                        // AUD-002: the stop may have been a
                        // failure OR an unconfirmed leg — the
                        // note no longer claims it was a failure.
                        NoteRow(stringResource(R.string.batch_not_sent_stopped))
                    }
                    leg.status == BatchLegStatus.SENT -> {
                        leg.txHash?.let {
                            NoteRow(stringResource(R.string.batch_sent_preview, "${it.take(10)}…${it.takeLast(8)}"))
                        }
                    }
                    else -> Unit
                }
                if (leg.needsTokenAck && leg.status == BatchLegStatus.READY) {
                    HouseAckRow(
                        text = stringResource(R.string.batch_token_contract_ack),
                        checked = leg.tokenAck,
                        onCheckedChange = { onTokenAck(index, it) },
                        testTag = "batch-token-ack-$index",
                    )
                }
                if (leg.needsScreenAck && leg.status == BatchLegStatus.READY) {
                    HouseAckRow(
                        text = stringResource(R.string.batch_token_screen_ack),
                        checked = leg.screenAck,
                        onCheckedChange = { onScreenAck(index, it) },
                        testTag = "batch-screen-ack-$index",
                    )
                }
                // AUD-006: the screening verdicts themselves —
                // both screens, every non-clean rung, on the
                // surface (warnings are never folded). Before
                // this, only the token screen's permanent
                // failure surfaced at all (as the ack above);
                // the recipient screen's verdicts and every
                // WARNING rung were computed and dropped.
                leg.screenItems.forEach { item ->
                    when (item) {
                        is com.bawa.wallet.send.BatchScreenItem.Warning ->
                            HouseBanner(text = item.text, tone = item.level.toHouseBannerTone())
                        is com.bawa.wallet.send.BatchScreenItem.Note ->
                            NoteRow(item.text)
                    }
                }
                if (leg.needsRecipientScreenAck && leg.status == BatchLegStatus.READY) {
                    HouseAckRow(
                        text = stringResource(R.string.batch_address_screen_ack),
                        checked = leg.recipientScreenAck,
                        onCheckedChange = { onRecipientScreenAck(index, it) },
                        testTag = "batch-recipient-screen-ack-$index",
                    )
                }
                if (leg.needsAllowlistAck && leg.status == BatchLegStatus.READY) {
                    // W2C2 (§6/§7): the leg's status line gains
                    // the marker, and the leg's review block is
                    // the same block the single send renders.
                    NoteRow(stringResource(R.string.batch_new_recipient_ack_needed))
                    AllowlistGateBlock(
                        verdict = leg.allowlistVerdict
                            ?: com.bawa.wallet.send.AllowlistPolicy.Verdict.UNTRUSTED,
                        chainName = chainName,
                        enteredName = leg.allowlistEnteredName,
                        ack = leg.allowlistAck,
                        onAck = { onAllowlistAck(index, it) },
                        onAddToContacts = { onAllowlistAddContact(index) },
                    )
                }
            }
        }
        // Wave27: divider explicit house hairline.
        androidx.compose.material3.HorizontalDivider(
                // Wave34: divider thickness house hairline.
                thickness = Spacing.hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
        )
        // MK-4: review totals take the mono role, like the
        // single-send review's (MK-1).
        HouseGroupCard {
            // Wave12 batch2: totals reflow (stack whole
            // when label+figure cannot share a line) with
            // figure+unit unbreakable — Nord capture had
            // "1,235.06789 / ETH" and "(up / to)" orphans.
            HouseInfoRow(
                stringResource(R.string.batch_total_to_send),
                totalAmountText.replace(' ', '\u00A0'),
                valueStrong = true, valueMono = true,
                reflow = true,
            )
            HouseInfoRow(
                stringResource(
                    R.string.batch_total_network_fees_up_to,
                ),
                totalFeeText.replace(' ', '\u00A0'),
                valueMono = true, reflow = true,
            )
        }
        if (!finished) {
            // AUD-094 (UI2-5): the disclosure the register's
            // default fix asks for, at the totals it qualifies.
            // Execution re-prepares every leg (the nonce only
            // advances once the previous leg is mined), so the
            // executed fees are re-quoted at sending time and
            // can differ from the figures above — stated here,
            // before anything is signed, never discovered
            // after. (The abort-on-material-drift variant is
            // Bawa's open decision — see the seam note in
            // the start handler and branches/UI2-5-batchsend.md.)
            NoteRow(stringResource(R.string.batch_fees_requoted))
        }
        if (batchError != null) {
            HouseBanner(text = batchError, tone = HouseBannerTone.DANGER)
        }
        if (finished) {
            val sent = legs.count { it.status == BatchLegStatus.SENT }
            Text(
                stringResource(R.string.batch_finished, sent, legs.size),
                style = MaterialTheme.typography.titleMedium,
                // Wave24: finished verdict explicit full ink.
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("batch-summary"),
                // Wave44: batch finished verdict uncapped.
                maxLines = Int.MAX_VALUE,
            )
            HousePrimaryButton(label = stringResource(R.string.batch_done), testTag = "batch-done", onClick = onDone)
        } else {
            HousePrimaryButton(
                // B5: blocker names the missing step (R1);
                // working keeps DS-4 spinner discipline.
                label = pluralStringResource(R.plurals.batch_send_transactions, legs.size, legs.size),
                blockerLabel = startBlocker,
                enabled = startEnabled,
                working = busy,
                testTag = "batch-start",
                onClick = onStart,
            )
            HouseSecondaryButton(label = stringResource(R.string.batch_edit), modifier = Modifier.fillMaxWidth(), onClick = onBackToEdit)
        }
    }
}
