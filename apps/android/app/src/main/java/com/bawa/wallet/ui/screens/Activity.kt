package com.bawa.wallet.ui.screens
// Wave15: money/trust/identity/completeness full ink bodyMedium.

import com.bawa.wallet.ui.icons.AppIcons

import androidx.compose.ui.res.stringResource
import com.bawa.wallet.R

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import com.bawa.wallet.ui.listEntrance
import com.bawa.wallet.ui.houseSheetPadding
import com.bawa.wallet.ui.ActivityMenuPolicy
import com.bawa.wallet.ui.HouseField
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.data.TxNoteEntity
import com.bawa.wallet.history.ActivityExport
import com.bawa.wallet.history.ActivityExportShare
import com.bawa.wallet.history.ActivityFacets
import com.bawa.wallet.history.ActivityFeed
import com.bawa.wallet.history.ActivityHideStore
import com.bawa.wallet.history.ActivitySafety
import com.bawa.wallet.history.ActivitySearch
import com.bawa.wallet.history.ActivityStatus
import com.bawa.wallet.history.ActivityType
import com.bawa.wallet.history.ChainFeedSection
import com.bawa.wallet.history.ChainLoadStatus
import com.bawa.wallet.history.ChainNotice
import com.bawa.wallet.history.FeedDayGroup
import com.bawa.wallet.history.FeedEntry
import com.bawa.wallet.history.FeedRow
import com.bawa.wallet.history.HistoryItem
import com.bawa.wallet.history.NonEvmActivity
import com.bawa.wallet.history.PendingIntentFormat
import com.bawa.wallet.history.PendingStuckPolicy
import com.bawa.wallet.history.PriceKey
import com.bawa.wallet.history.RevertedFeePolicy
import com.bawa.wallet.history.TxNoteKey
import com.bawa.wallet.history.TxNotes
import com.bawa.wallet.send.ReplacementKind
import com.bawa.wallet.send.SupersedeLinks
import com.bawa.wallet.tokens.TokenRegistry
import com.bawa.wallet.ui.AddressFormat
import com.bawa.wallet.ui.FiatCurrency
import com.bawa.wallet.ui.Haptics
import com.bawa.wallet.ui.HouseSheet
import com.bawa.wallet.ui.WalletViewModel
import com.bawa.wallet.ui.rememberHapticPerformer
import com.bawa.wallet.ui.sheetEdgeFade
import com.bawa.wallet.ui.formatTokenAmount
import com.bawa.wallet.ui.theme.SemanticColors
import com.bawa.wallet.ui.theme.asMono
import com.bawa.wallet.ui.theme.successColor
import com.bawa.wallet.ui.theme.warningColor
import com.bawa.wallet.ui.SettleButtonContent
import java.math.BigDecimal
import java.math.BigInteger
import java.text.SimpleDateFormat
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.Spacing

/**
 * VA-35: every fiat figure on Activity (row + detail) takes
 * the tiny-price shape — TinyPricePolicy via formatUsdPrice /
 * FiatMoney.formatPrice (4 significant figures sub-$0.01,
 * subscript zero-count past two zeros), never a raw 6dp
 * figure. [activityFiatSpoken] is the a11y twin: full plain
 * zeros for a screen reader.
 */
internal fun activityFiatText(
    usd: BigDecimal, currency: FiatCurrency, rate: BigDecimal,
): String = "≈ " + formatUsdPrice(usd, currency, rate)

internal fun activityFiatSpoken(
    usd: BigDecimal, currency: FiatCurrency, rate: BigDecimal,
    approximately: String,
): String = "$approximately " +
    com.bawa.wallet.ui.FiatMoney.spokenPrice(usd, currency, rate)

/**
 * VA-35: zero-value spam sits BELOW the day's real activity,
 * collapsed as before — it no longer leads the day just
 * because it is newest. Real rows keep their order; nothing
 * is hidden (the group still expands in place).
 */
internal fun activityRowsDustLast(rows: List<FeedRow>): List<FeedRow> =
    rows.filterIsInstance<FeedRow.Single>() +
        rows.filterIsInstance<FeedRow.DustGroup>()

/** VA-35: "Unknown token" is said once — in the title. */
internal fun activityBadgeToShow(badge: String?, symbol: String): String? =
    badge?.takeUnless { it == "Unknown token" && symbol == "Unknown token" }

/**
 * U11: the wallet-level activity feed — every built-in network's
 * history for the current account in one newest-first list,
 * grouped by day, with the user's own notes on transactions.
 * Reached from the Portfolio footer row and the token page's
 * "See all activity" (AppRoot overlay, the Approvals pattern).
 *
 * G18 adds the safety layer on top of the same model: provenance
 * flagging ([ActivitySafety]) with a hidden bucket + reveal,
 * user hiding with Undo, pending shown as intents with their
 * broadcast age, and the role-first counterparty grammar.
 * G19 adds local search + facets ([ActivitySearch]) and the
 * annotated wallet-level export ([ActivityExport]). Neither
 * changes [ActivityFeed] itself — both compose over its model
 * here in the UI layer.
 */
@Composable
fun ActivityScreen(
    vm: WalletViewModel,
    onBack: () -> Unit,
    // G27: a global-search result can ask the screen to open
    // on one entry's detail. The entry is resolved through
    // the same ActivityFeed.build the feed renders, so the
    // detail is the manual route's detail, not a copy of it.
    // If the entry never loads, the screen simply shows the
    // feed — the deep link degrades, it doesn't fabricate.
    initialSelection: Pair<Long, String>? = null,
    onInitialSelectionConsumed: () -> Unit = {},
    // GP-A (§3.23): the empty scene's one resolving action —
    // the host's Receive route. Defaulted so fixture call
    // sites render the pre-GP-A scene.
    onReceive: () -> Unit = {},
) {
    val evmSections by vm.activityChains.collectAsState()
    // BH-510: held non-EVM networks join the feed. Reader
    // kinds load real rows; kinds without a reader are
    // named unavailable (filter + coverage), never absent.
    val nonEvmAssets by vm.nonEvm.collectAsState()
    var nonEvmSections by remember {
        mutableStateOf<List<ChainFeedSection>>(emptyList())
    }
    LaunchedEffect(nonEvmAssets.map { it.kind to it.address }) {
        val held = nonEvmAssets
            .filter { it.kind != "SPL" }
            .distinctBy { it.kind }
        nonEvmSections = held.mapNotNull { asset ->
            NonEvmActivity.chainFor(
                asset.kind, asset.name, asset.symbol, asset.decimals,
            )?.let { chain ->
                if (NonEvmActivity.hasReader(asset.kind)) {
                    ChainFeedSection(chain, ChainLoadStatus.LOADING)
                } else {
                    NonEvmActivity.unavailableSection(chain)
                }
            }
        }
        held.forEach { asset ->
            val chain = NonEvmActivity.chainFor(
                asset.kind, asset.name, asset.symbol, asset.decimals,
            ) ?: return@forEach
            if (!NonEvmActivity.hasReader(asset.kind)) return@forEach
            val loaded = runCatching {
                com.bawa.wallet.nonevm.NonEvmHistory
                    .history(asset.kind, asset.address)
            }
            nonEvmSections = nonEvmSections.map { section ->
                if (section.chain.chainId != chain.chainId) {
                    section
                } else {
                    loaded.fold(
                        onSuccess = { items ->
                            ChainFeedSection(
                                chain, ChainLoadStatus.LOADED,
                                items.map {
                                    NonEvmActivity.toHistoryItem(chain.chainId, it)
                                },
                            )
                        },
                        onFailure = {
                            ChainFeedSection(chain, ChainLoadStatus.FAILED)
                        },
                    )
                }
            }
        }
    }
    val sections = evmSections + nonEvmSections
    val notes by vm.txNotes.collectAsState()
    val assets by vm.assets.collectAsState()
    val fiatDisplay by vm.fiatDisplay.collectAsState()
    val address by vm.address.collectAsState()
    val contacts by vm.addressBook.collectAsState()
    val context = LocalContext.current
    var selected by remember { mutableStateOf<FeedEntry?>(null) }

    LaunchedEffect(address) { vm.loadActivity() }
    val prices = remember(assets) { ActivityFeed.priceIndex(assets) }
    // BH-502: known token identity for indexer rows that
    // omitted symbol/decimals.
    val tokenMeta = remember(assets) {
        val map = mutableMapOf<String, ActivityFeed.TokenMeta>()
        TokenRegistry.BUNDLED.forEach { token ->
            map[ActivityFeed.tokenMetaKey(token.chainId, token.contract)] =
                ActivityFeed.TokenMeta(token.symbol, token.decimals)
        }
        assets.forEach { row ->
            row.contract?.let { contract ->
                map[ActivityFeed.tokenMetaKey(row.chain.chainId, contract)] =
                    ActivityFeed.TokenMeta(row.symbol, row.decimals)
            }
        }
        map.toMap()
    }

    // G27: resolve the deep link once the sections carry the
    // entry (the effect re-runs as sections load).
    LaunchedEffect(sections, initialSelection) {
        val wanted = initialSelection ?: return@LaunchedEffect
        if (selected == null) {
            val model = ActivityFeed.build(
                sections, prices, System.currentTimeMillis(), ZoneId.systemDefault(),
            )
            val all = model.pending + model.days.flatMap { it.entries }
            selected = all.firstOrNull {
                it.item.chainId == wanted.first &&
                    it.item.hash.equals(wanted.second, ignoreCase = true)
            }
            if (selected != null) onInitialSelectionConsumed()
        }
    }

    // G18/G19 wiring: everything the pure policies need, derived
    // from flows the ViewModel already publishes.
    val contactNames = remember(contacts) {
        contacts.associate { it.address.lowercase() to it.name }
    }
    val trackedContracts = remember(assets) {
        val byChain = mutableMapOf<Long, MutableSet<String>>()
        TokenRegistry.BUNDLED.forEach { token ->
            byChain.getOrPut(token.chainId) { mutableSetOf() }.add(token.contract.lowercase())
        }
        assets.forEach { row ->
            row.contract?.let { contract ->
                byChain.getOrPut(row.chain.chainId) { mutableSetOf() }
                    .add(contract.lowercase())
            }
        }
        byChain.mapValues { it.value.toSet() }
    }
    val confirmedSentTo = remember(sections) {
        sections.flatMap { it.items }
            .filter { it.direction == com.bawa.wallet.history.Direction.OUT }
            .mapNotNull { it.counterparty?.lowercase() }
            .toSet()
    }
    val lifiStatuses by vm.lifiSwapStatuses.collectAsState()
    val lifiTracked by vm.lifiTracked.collectAsState()
    val pendingSince = remember(sections) {
        sections.map { it.chain.chainId }.distinct().flatMap { chainId ->
            vm.pendingIntentSince(chainId).map { (hash, millis) ->
                ActivitySafety.entryKey(chainId, hash) to millis
            }
        }.toMap()
    }
    val hideStore = remember { ActivityHideStore(vm.services().prefs) }
    var userHiddenKeys by remember { mutableStateOf(hideStore.hiddenKeys()) }
    var undoEntry by remember { mutableStateOf<FeedEntry?>(null) }

    // W2C1: supersession presentation, composed here from the
    // link records + the feed's own confirmed items. An intent
    // renders once — as its live attempt (with the ROOT's
    // submission instant); every superseded attempt renders as
    // a Replaced row. Watch-only accounts get no actions: the
    // signing funnel refuses, and the rows say nothing.
    val watching by vm.watchAccount.collectAsState()
    var replaceTarget by remember {
        mutableStateOf<Triple<Chain, String, ReplacementKind>?>(null)
    }
    val confirmedByChain = remember(sections) {
        sections.associate { section ->
            section.chain.chainId to section.items
                .filter { !it.pending }
                .map { it.hash.lowercase() }
                .toSet()
        }
    }
    val replacedRows = remember(sections, confirmedByChain) {
        Chain.ALL.flatMap { chain ->
            val links = vm.supersedeLinks(chain.chainId)
            if (links.isEmpty()) {
                emptyList()
            } else {
                SupersedeLinks.replacedRows(
                    links, confirmedByChain[chain.chainId] ?: emptySet(),
                ).map { ActivityReplacedRow(chain, it.loserHash, it.winnerHash) }
            }
        }
    }
    val supersededKeys = remember(sections) {
        Chain.ALL.flatMap { chain ->
            val links = vm.supersedeLinks(chain.chainId)
            SupersedeLinks.roots(links).flatMap { root ->
                SupersedeLinks.chainHashes(links, root).dropLast(1)
                    .map { ActivitySafety.entryKey(chain.chainId, it) }
            }
        }.toSet()
    }
    val rootSubmittedSince = remember(sections) {
        val out = mutableMapOf<String, Long>()
        Chain.ALL.forEach { chain ->
            val links = vm.supersedeLinks(chain.chainId)
            if (links.isNotEmpty()) {
                val times = vm.pendingIntentSince(chain.chainId)
                SupersedeLinks.roots(links).forEach { root ->
                    val rootMillis = times[root.lowercase()]
                    if (rootMillis != null) {
                        out[ActivitySafety.entryKey(
                            chain.chainId, SupersedeLinks.liveAttempt(links, root),
                        )] = rootMillis
                    }
                }
            }
        }
        out.toMap()
    }
    // PR-6 (plan 4.3/4.7): the STUCK presentation per pending
    // intent, keyed exactly like the submitted label (the
    // root's instant wins, as the label's own precedence) and
    // decided by PendingStuckPolicy. The tier input is null —
    // shipped intents record no per-intent tier, so every
    // intent is judged at the NORMAL threshold (the policy's
    // recorded deviation). An intent the policy does not call
    // stuck has no entry and renders exactly as before.
    val stuckCauses = remember(pendingSince, rootSubmittedSince) {
        val now = System.currentTimeMillis()
        (pendingSince.keys + rootSubmittedSince.keys).mapNotNull { key ->
            val since = rootSubmittedSince[key] ?: pendingSince[key]
            PendingStuckPolicy.causeLine(since, now, null)?.let { key to it }
        }.toMap()
    }

    replaceTarget?.let { (chain, hash, kind) ->
        ReplacementReviewScreen(
            vm = vm,
            chain = chain,
            originalHash = hash,
            kind = kind,
            onBack = { replaceTarget = null },
            onBroadcast = {
                replaceTarget = null
                vm.loadActivity()
            },
        )
        return
    }

    selected?.let { entry ->
        val flag = ActivitySafety.assess(
            entry.item, address, contactNames.keys, confirmedSentTo, trackedContracts,
        )
        val userHidden = ActivitySafety.entryKey(entry.chain.chainId, entry.item.hash) in userHiddenKeys
        ActivityDetailContent(
            entry = entry,
            tokenMeta = tokenMeta,
            note = notes[TxNotes.key(entry.chain.chainId, entry.item.hash)],
            fiatCurrency = fiatDisplay.currency,
            fxRate = fiatDisplay.rate,
            onSave = { noteText, category ->
                vm.saveTxNote(entry.chain.chainId, entry.item.hash, noteText, category)
                selected = null
            },
            onBack = { selected = null },
            safetyFlag = flag,
            // PR-6: the detail carries the same STUCK
            // presentation as the row for a pending intent.
            stuckCause = stuckCauses[
                ActivitySafety.entryKey(entry.chain.chainId, entry.item.hash)
            ],
            // Wave3: cross-chain rows read in-transit until
            // LI.FI DONE — never a same-chain completion.
            swapStatusText = run {
                val tracked = lifiTracked[entry.item.hash.lowercase()]
                val status = lifiStatuses[entry.item.hash.lowercase()]
                if (tracked != null && tracked.isCrossChain) {
                    com.bawa.wallet.swap.CrossResultPolicy.statusLabel(
                        status,
                        Chain.BUILT_INS.firstOrNull {
                            it.chainId == tracked.toChainId
                        }?.name ?: tracked.toChainId.toString(),
                        tracked.provider,
                    )
                } else {
                    status?.label()
                }
            },
            lookalikeOfContact = entry.item.counterparty?.let {
                ActivitySafety.isLookalikeOfContact(it, contactNames.keys)
            } ?: false,
            userHidden = userHidden,
            onToggleHidden = {
                if (userHidden) {
                    hideStore.unhide(entry.chain.chainId, entry.item.hash)
                    userHiddenKeys = hideStore.hiddenKeys()
                } else {
                    hideStore.hide(entry.chain.chainId, entry.item.hash)
                    userHiddenKeys = hideStore.hiddenKeys()
                    // Hiding returns to the feed, which offers Undo.
                    undoEntry = entry
                    selected = null
                }
            },
        )
        return
    }
    ActivityFeedContent(
        sections = sections,
        tokenMeta = tokenMeta,
        prices = prices,
        notes = notes,
        fiatCurrency = fiatDisplay.currency,
        fxRate = fiatDisplay.rate,
        onOpen = { selected = it },
        onBack = onBack,
        // V4: pull-to-refresh — the same loadActivity the
        // screen runs on entry.
        onRefresh = { vm.loadActivity() },
        ownAddress = address,
        contactNames = contactNames,
        confirmedSentTo = confirmedSentTo,
        trackedContracts = trackedContracts,
        pendingSince = pendingSince,
        userHiddenKeys = userHiddenKeys,
        undoEntry = undoEntry,
        onUndoHide = { entry ->
            hideStore.unhide(entry.chain.chainId, entry.item.hash)
            userHiddenKeys = hideStore.hiddenKeys()
        },
        onUndoDone = { undoEntry = null },
        onExportCsv = { csv -> ActivityExportShare.share(context, csv) },
        // W2C1: no replacement actions while watching (the
        // funnel refuses; the surface doesn't offer).
        onReplaceAction = if (watching == null) {
            { entry, kind -> replaceTarget = Triple(entry.chain, entry.item.hash, kind) }
        } else {
            null
        },
        replacedRows = replacedRows,
        supersededKeys = supersededKeys,
        rootSubmittedSince = rootSubmittedSince,
        stuckCauses = stuckCauses,
        onReceive = onReceive,
    )
}

/**
 * The feed itself, fixture-testable: sections + price index +
 * notes in, grouped rows out. The merge/group/fiat decisions are
 * [ActivityFeed]'s; this composable renders them, then applies
 * the G18 safety split (hidden bucket + badges) and the G19
 * search/facet filter within the day groups.
 *
 * The G18/G19 inputs are all defaulted, so U11 fixture call
 * sites compile and behave exactly as before.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ActivityFeedContent(
    sections: List<ChainFeedSection>,
    prices: Map<PriceKey, BigDecimal>,
    notes: Map<TxNoteKey, TxNoteEntity>,
    fiatCurrency: FiatCurrency = FiatCurrency.USD,
    fxRate: BigDecimal = BigDecimal.ONE,
    onOpen: (FeedEntry) -> Unit,
    onBack: () -> Unit,
    // V4: defaulted so U11 fixture call sites compile
    // unchanged — the real screen passes loadActivity.
    onRefresh: () -> Unit = {},
    // G18/G19: defaulted so U11 fixture call sites compile unchanged.
    ownAddress: String? = null,
    contactNames: Map<String, String> = emptyMap(),
    confirmedSentTo: Set<String> = emptySet(),
    trackedContracts: Map<Long, Set<String>> = emptyMap(),
    pendingSince: Map<String, Long> = emptyMap(),
    userHiddenKeys: Set<String> = emptySet(),
    undoEntry: FeedEntry? = null,
    onUndoHide: (FeedEntry) -> Unit = {},
    onUndoDone: () -> Unit = {},
    onExportCsv: (String) -> Unit = {},
    // W2C1: defaulted so fixture call sites compile unchanged.
    // The replacement actions on pending intent rows; the losing
    // attempts' rows; the entry keys of superseded attempts (an
    // intent renders once — as its live attempt); and each live
    // attempt's ROOT submission instant (the intent's label
    // keeps the original's "Submitted … ago", §7).
    onReplaceAction: ((FeedEntry, ReplacementKind) -> Unit)? = null,
    replacedRows: List<ActivityReplacedRow> = emptyList(),
    supersededKeys: Set<String> = emptySet(),
    rootSubmittedSince: Map<String, Long> = emptyMap(),
    // PR-6: per-intent STUCK cause lines by entry key,
    // decided by the host (ActivityScreen) through
    // PendingStuckPolicy. Defaulted empty — fixture call
    // sites render no stuck presentation, as before.
    stuckCauses: Map<String, String> = emptyMap(),
    // GP-A (§3.23): the empty scene's Receive action lives in
    // this content, so the host's route is threaded through —
    // defaulted so fixture call sites render the pre-GP-A
    // scene (verification fix: the parameter was declared on
    // ActivityScreen only, which does not contain the scene).
    onReceive: () -> Unit = {},
    tokenMeta: Map<String, ActivityFeed.TokenMeta> = emptyMap(),
) {
    // DEEP-FIX (DL-244): "now" advances while the screen is
    // composed — a minute ticker keys the model rebuild, so
    // day grouping and the pending "Submitted … ago" labels
    // stay current (and a midnight crossing is reflected)
    // instead of freezing at the last section change.
    var nowTick by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(30_000)
            nowTick = System.currentTimeMillis()
        }
    }
    val model = remember(sections, prices, nowTick / 60_000) {
        ActivityFeed.build(sections, prices, nowTick, ZoneId.systemDefault())
    }
    // DS-1 (X3): the feed rows' entrance registry — a row
    // enters once, on its first composition in this feed;
    // refresh re-orders render at rest.
    val listEntrance = com.bawa.wallet.ui.rememberListEntranceState()
    val nowMillis = nowTick

    // G18: classify every loaded entry once; the split into
    // visible / hidden is then a pure partition of the model.
    val flags = remember(model, ownAddress, contactNames, confirmedSentTo, trackedContracts) {
        val all = model.pending + model.days.flatMap { it.entries }
        all.associate { entry ->
            ActivitySafety.entryKey(entry.chain.chainId, entry.item.hash) to
                ActivitySafety.assess(
                    entry.item, ownAddress, contactNames.keys, confirmedSentTo, trackedContracts,
                )
        }
    }
    fun keyOf(entry: FeedEntry): String =
        ActivitySafety.entryKey(entry.chain.chainId, entry.item.hash)
    fun isHidden(entry: FeedEntry): Boolean =
        flags[keyOf(entry)]?.autoHidden == true || keyOf(entry) in userHiddenKeys
    val hiddenEntries = remember(model, flags, userHiddenKeys) {
        (model.pending + model.days.flatMap { it.entries }).filter { isHidden(it) }
    }
    val visiblePending = remember(model, flags, userHiddenKeys, supersededKeys) {
        model.pending.filter { !isHidden(it) && keyOf(it) !in supersededKeys }
    }
    val visibleDays = remember(model, flags, userHiddenKeys) {
        model.days.mapNotNull { group ->
            val kept = group.entries.filter { !isHidden(it) }
            if (kept.isEmpty()) null else FeedDayGroup(group.label, kept)
        }
    }
    val allLoadedEntries = remember(model) {
        model.pending + model.days.flatMap { it.entries }
    }

    // G19 search state.
    var query by remember { mutableStateOf("") }
    var facets by remember { mutableStateOf(ActivityFacets.EMPTY) }
    var filterSheetOpen by remember { mutableStateOf(false) }
    var showNotices by remember { mutableStateOf(false) }
    var revealed by remember { mutableStateOf(false) }
    val searching = query.isNotBlank() || facets.isActive
    val result = remember(visiblePending, visibleDays, hiddenEntries, query, facets, notes) {
        ActivitySearch.filter(visiblePending, visibleDays, hiddenEntries, query, facets, notes)
    }
    // QA-006: the day groups' render rows — consecutive
    // zero-value dust runs collapse into one grouped row in
    // the plain feed. While searching, every match renders
    // as itself: a search is a hunt for specific items, and
    // collapsing could hide the very row being hunted.
    val displayDays = remember(result, searching) {
        result.days.map { group ->
            group to if (searching) {
                group.entries.map { FeedRow.Single(it) }
            } else {
                ActivityFeed.rowsFor(group.entries)
            }
        }
    }
    var expandedDust by remember { mutableStateOf<Set<String>>(emptySet()) }
    val emptyState = ActivitySearch.emptyState(result, query, facets)
    val hiddenShown = remember(hiddenEntries, revealed, query, facets, notes) {
        if (!revealed) {
            emptyList()
        } else {
            hiddenEntries.filter { ActivitySearch.matches(it, query, facets, notes) }
        }
    }

    // G19 export state.
    var exportOpen by remember { mutableStateOf(false) }
    var exportMatching by remember { mutableStateOf(false) }
    var includeNotes by remember { mutableStateOf(false) }
    val matchingEntries = remember(allLoadedEntries, query, facets, notes) {
        allLoadedEntries.filter { ActivitySearch.matches(it, query, facets, notes) }
    }

    // G18: the Undo snackbar for a detail-screen hide.
    val snackbarHostState = remember { SnackbarHostState() }
    val hiddenFromActivityLabel = stringResource(R.string.activity_hidden_from_activity)
    val undoLabel = stringResource(R.string.activity_undo)
    LaunchedEffect(undoEntry) {
        val entry = undoEntry ?: return@LaunchedEffect
        val outcome = snackbarHostState.showSnackbar(
            message = hiddenFromActivityLabel,
            actionLabel = undoLabel,
            duration = androidx.compose.material3.SnackbarDuration.Short,
        )
        if (outcome == SnackbarResult.ActionPerformed) onUndoHide(entry)
        onUndoDone()
    }

    Box(modifier = Modifier.fillMaxSize()) {
    // V4: the feed is the pull surface. isRefreshing derives
    // from the sections' own LOADING states (the policy's
    // rule), so the indicator shows exactly while a load is
    // in flight — entry load included.
    RefreshableList(
        isRefreshing = PullToRefreshPolicy.activityIsRefreshing(sections),
        onRefresh = onRefresh,
        testTag = "ptr-activity",
        modifier = Modifier.fillMaxSize(),
    ) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(Spacing.lg),
        // DU-3: flat rows carry their own padding + hairline;
        // the column no longer spaces items apart (a card gap
        // between hairline rows would double the separation).
    ) {
        item {
            // DU-3 (§5.6): the header is one slim line — back,
            // title, and Export as an icon button (its sheet
            // and warnings unchanged; the activity-export tag
            // and the "Export activity" content description
            // carry the words now). The subtitle sentence is
            // deleted: the day-group headers already say it.
            // B3 (§15): one header species; Export stays a
            // labelled text action in the top bar.
            HouseTopBar(
                title = stringResource(R.string.common_activity),
                onBack = onBack,
                backContentDescription = stringResource(R.string.common_back),
            ) {
                // VA-35: labelled, not a bare icon — visible
                // word is the a11y label too. Same tag/sheet.
                HouseSecondaryButton(
                    label = stringResource(R.string.activity_export),
                    testTag = "activity-export",
                    onClick = {
                        exportMatching = searching
                        includeNotes = false
                        exportOpen = true
                    },
                )
            }
        }
        // G19: local search + the facet doorway above the feed
        // (DU-3: one FilterButton, not the chip row).
        item {
            // B3: search and the one Filters doorway share a
            // row (was a tall outlined field over a lone filter
            // button); Clear appears only while facets bite.
            val focus = androidx.compose.ui.platform.LocalFocusManager.current
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.padding(top = Spacing.md)) {
                // Reserve room for both field icons, the filter count and editable text.
                val type = MaterialTheme.typography
                val density = LocalDensity.current
                val compact = maxWidth < SizeTokens.TouchTarget * 4 + with(density) { type.bodyLarge.fontSize.toDp() * 7 }
                val allLabel = stringResource(R.string.activity_all)
                val receivedLabel = stringResource(R.string.activity_received)
                val sentLabel = stringResource(R.string.activity_sent)
                val directions = listOf(allLabel, receivedLabel, sentLabel)
                val tabWidth = (maxWidth - Spacing.lg) / directions.size
                val measurer = rememberTextMeasurer()
                val scrollTabs = directions.any {
                    measurer.measure(it, type.labelLarge).size.width > with(density) { tabWidth.roundToPx() }
                }
                val filters: @Composable () -> Unit = {
                    HouseFilterButton(
                        activeCount = facets.activeGroupCount,
                        testTag = "activity-filters",
                        onClick = { filterSheetOpen = true },
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        HouseSearchField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = stringResource(R.string.activity_search_activity),
                            modifier = Modifier.weight(1f),
                            testTag = "activity-search-field",
                            onSearch = { focus.clearFocus() },
                        )
                        if (!compact) filters()
                    }
                    // Makeover IV B3 (§15): quick direction chips
                    // (Forma/bankit activity) over the same facet
                    // model — one tap for Received/Sent, the sheet
                    // keeps networks/assets/status. Labels are the
                    // filter sheet's own words.
                    // Anatomy loop 4: direction is a full-width
                    // grey segmented track, white pill active,
                    // grey inactive (reference All/Public/Private).
                    // Same facet model and tags.
                    com.bawa.wallet.ui.SlidingSegmentedControl(
                        items = directions,
                        selected = when (facets.types) {
                            setOf(ActivityType.RECEIVED) -> receivedLabel
                            setOf(ActivityType.SENT) -> sentLabel
                            else -> allLabel
                        },
                        onSelect = { label ->
                            facets = facets.copy(
                                types = when (label) {
                                    receivedLabel -> setOf(ActivityType.RECEIVED)
                                    sentLabel -> setOf(ActivityType.SENT)
                                    else -> emptySet()
                                },
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                        equalWeight = !scrollTabs,
                        scrollable = scrollTabs,
                        itemModifier = { label ->
                            Modifier.testTag(
                                when (label) {
                                    receivedLabel -> "activity-chip-received"
                                    sentLabel -> "activity-chip-sent"
                                    else -> "activity-chip-all"
                                },
                            )
                        },
                    ) { label, active ->
                        Text(
                            label,
                            style = MaterialTheme.typography.labelLarge,
                            // VA-15: active label from the
                            // SegmentColors token pair.
                            color = if (active) {
                                com.bawa.wallet.ui.theme.SegmentColors.OnActivePill
                            } else {
                                com.bawa.wallet.ui.theme.segmentInactiveColor()
                            },
                            maxLines = 1,
                            modifier = if (scrollTabs) {
                                Modifier.widthIn(min = tabWidth).padding(horizontal = Spacing.md, vertical = Spacing.sm)
                            } else {
                                Modifier.fillMaxWidth().padding(vertical = Spacing.sm)
                            },
                            textAlign = TextAlign.Center,
                        )
                    }
                    if (compact || facets.isActive) {
                        HouseChipRow {
                            if (compact) filters()
                            if (facets.isActive) {
                                HouseSecondaryButton(
                                    label = stringResource(R.string.activity_clear_filters),
                                    onClick = { facets = ActivityFacets.EMPTY },
                                )
                            }
                        }
                    }
                }
            }
        }
        if (result.pending.isNotEmpty()) {
            item { FeedGroupHeader(stringResource(R.string.activity_in_progress)) }
            itemsIndexed(result.pending) { index, entry ->
                // DS-1 (X3): first-composition entrance (see
                // the registry above the list).
                Box(modifier = Modifier.listEntrance(listEntrance, keyOf(entry), index)) {
                    ActivityRow(
                        entry = entry,
                        note = notes[TxNotes.key(entry.chain.chainId, entry.item.hash)],
                        fiatCurrency = fiatCurrency,
                        fxRate = fxRate,
                        badge = flags[keyOf(entry)]?.badge,
                        tokenMeta = tokenMeta,
                        submittedLabel = (rootSubmittedSince[keyOf(entry)]
                            ?: pendingSince[keyOf(entry)])?.let {
                            PendingIntentFormat.label(it, nowMillis)
                        },
                        stuckCause = stuckCauses[keyOf(entry)],
                        onSpeedUp = onReplaceAction?.let { action ->
                            { action(entry, ReplacementKind.SPEED_UP) }
                        },
                        onAttemptCancel = onReplaceAction?.let { action ->
                            { action(entry, ReplacementKind.CANCEL) }
                        },
                        // DS-7 (S13): the menu's explorer
                        // discipline reads the same flag the
                        // badge does.
                        suspect = flags[keyOf(entry)] != null &&
                            flags[keyOf(entry)] != ActivitySafety.Flag.NONE,
                        explorerBase = entry.chain.explorerBase,
                    ) { onOpen(entry) }
                }
            }
        }
        if (replacedRows.isNotEmpty()) {
            if (result.pending.isEmpty()) {
                item { FeedGroupHeader(stringResource(R.string.activity_replaced)) }
            }
            itemsIndexed(replacedRows) { index, row ->
                Box(
                    modifier = Modifier.listEntrance(
                        listEntrance,
                        "replaced:${row.chain.chainId}:${row.loserHash}",
                        index,
                    ),
                ) {
                    ActivityReplacedRowContent(row)
                }
            }
        }
        displayDays.forEach { (group, rows) ->
            item { FeedGroupHeader(group.label) }
            itemsIndexed(rows) { index, row ->
                when (row) {
                    is FeedRow.Single -> {
                        val entry = row.entry
                        Box(modifier = Modifier.listEntrance(listEntrance, keyOf(entry), index)) {
                            ActivityRow(
                                entry, notes[TxNotes.key(entry.chain.chainId, entry.item.hash)], fiatCurrency, fxRate,
                                badge = flags[keyOf(entry)]?.badge,
                        tokenMeta = tokenMeta,
                                stuckCause = stuckCauses[keyOf(entry)],
                                suspect = flags[keyOf(entry)] != null &&
                                    flags[keyOf(entry)] != ActivitySafety.Flag.NONE,
                                explorerBase = entry.chain.explorerBase,
                            ) {
                                onOpen(entry)
                            }
                        }
                    }
                    is FeedRow.DustGroup -> {
                        // QA-006: the collapsed dust run. The
                        // group row toggles expansion in place;
                        // expanded, every entry renders as its
                        // own row and opens its own detail —
                        // nothing leaves the feed.
                        val expanded = row.key in expandedDust
                        Column {
                            DustGroupRow(
                                group = row,
                                expanded = expanded,
                                onToggle = {
                                    expandedDust = if (expanded) {
                                        expandedDust - row.key
                                    } else {
                                        expandedDust + row.key
                                    }
                                },
                            )
                            if (expanded) {
                                row.entries.forEach { entry ->
                                    ActivityRow(
                                        entry,
                                        notes[TxNotes.key(entry.chain.chainId, entry.item.hash)],
                                        fiatCurrency, fxRate,
                                        badge = flags[keyOf(entry)]?.badge,
                        tokenMeta = tokenMeta,
                                        stuckCause = stuckCauses[keyOf(entry)],
                                        suspect = flags[keyOf(entry)] != null &&
                                            flags[keyOf(entry)] != ActivitySafety.Flag.NONE,
                                        explorerBase = entry.chain.explorerBase,
                                    ) {
                                        onOpen(entry)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (hiddenShown.isNotEmpty()) {
            item { FeedGroupHeader(stringResource(R.string.activity_hidden_activity)) }
            itemsIndexed(hiddenShown) { index, entry ->
                Box(modifier = Modifier.listEntrance(listEntrance, keyOf(entry), index)) {
                    ActivityRow(
                        entry, notes[TxNotes.key(entry.chain.chainId, entry.item.hash)], fiatCurrency, fxRate,
                        // Provenance retained: the safety badge, or
                        // "Hidden by you" for a user hide with no flag.
                        badge = flags[keyOf(entry)]?.badge
                            ?: if (keyOf(entry) in userHiddenKeys) stringResource(R.string.common_hidden_by_you) else null,
                        tokenMeta = tokenMeta,
                        stuckCause = stuckCauses[keyOf(entry)],
                        suspect = flags[keyOf(entry)] != null &&
                            flags[keyOf(entry)] != ActivitySafety.Flag.NONE,
                        explorerBase = entry.chain.explorerBase,
                    ) {
                        onOpen(entry)
                    }
                }
            }
            item {
                HouseSecondaryButton(
                    label = stringResource(R.string.activity_hide_hidden_activity),
                    onClick = { revealed = false },
                )
            }
        }
        when {
            searching && emptyState == ActivitySearch.EmptyState.MATCHES_IN_HIDDEN -> item {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Text(
                        stringResource(R.string.activity_matches_in_hidden, result.hiddenMatchCount),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    HouseSecondaryButton(
                        label = stringResource(R.string.activity_show_hidden_activity),
                        onClick = { revealed = true },
                    )
                }
            }
            searching && emptyState == ActivitySearch.EmptyState.NO_MATCHES_FOR_FILTERS -> item {
                // R3 (gap #4): filtered-empty is its own state,
                // distinct from empty and from no-matches-in-
                // loaded below; the way out is one action.
                HouseStateBlock(
                    heading = stringResource(R.string.activity_no_matches_for_these_filters),
                    compact = true,
                    actionLabel = stringResource(R.string.activity_clear_filters),
                    onAction = {
                        facets = ActivityFacets.EMPTY
                        query = ""
                    },
                    art = { EmptyStateArt(EmptyScene.SEARCH, SizeTokens.EmptyArtSmall) },
                )
            }
            searching && emptyState == ActivitySearch.EmptyState.NO_MATCHES_IN_LOADED -> item {
                HouseStateBlock(
                    heading = stringResource(R.string.activity_no_matches_in_loaded_activity),
                    compact = true,
                    detail = stringResource(R.string.activity_more_may_exist),
                    art = { EmptyStateArt(EmptyScene.SEARCH, SizeTokens.EmptyArtSmall) },
                )
            }
            !searching && (sections.isEmpty() || (model.isEmpty && model.anyLoading)) -> item {
                // V7: feed rows in skeleton form while the first
                // sections load — the branch condition is the
                // feed model's own (nothing published yet, or
                // published-empty and still loading); a chain
                // that failed lands in the notices below, never
                // behind a skeleton.
                SkeletonHistoryRows()
            }
            !searching && model.isEmpty && model.anyLoaded -> item {
                // R3 (gap #4): an empty feed over a failed
                // chain is partial, never "no transactions" —
                // the failed read is the headline, Retry the
                // action, per-chain lines stay in the notices
                // sheet below. A clean empty keeps its scene.
                if (com.bawa.wallet.ui.SectionStatesPolicy.activityEmpty(
                        anyLoaded = model.anyLoaded,
                        hasFailureNotice = ActivityFeed.noticesHasFailure(model.notices),
                    ) == com.bawa.wallet.ui.SectionStatesPolicy.ActivityEmpty.PARTIAL
                ) {
                    HouseStateBlock(
                        heading = stringResource(R.string.activity_couldnt_load_everything),
                        detail = ActivityFeed.noticesSummary(model.notices),
                        actionLabel = stringResource(R.string.common_retry),
                        actionTestTag = "activity-partial-retry",
                        onAction = onRefresh,
                        art = { EmptyStateArt(EmptyScene.OFFLINE) },
                    )
                } else {
                    HouseStateBlock(
                        heading = stringResource(R.string.common_no_transactions_found_yet),
                        actionLabel = stringResource(R.string.common_receive),
                        actionTestTag = "activity-empty-receive",
                        onAction = onReceive,
                        art = { EmptyStateArt(EmptyScene.ACTIVITY) },
                    )
                }
            }
        }
        // G18: the reveal row, its count scoped to loaded results.
        if (!searching && hiddenEntries.isNotEmpty() && !revealed) {
            item {
                HouseRow(
                    title = stringResource(R.string.activity_show_hidden_count, hiddenEntries.size),
                    chevron = true,
                    testTag = "activity-show-hidden",
                    onClick = { revealed = true },
                )
            }
        }
        // Chains that couldn't be read are named, never silently
        // absent (the B25 explicit-unavailable rule, per chain).
        // VU7: the per-chain paragraphs became one summary chip;
        // every chain's line lives verbatim in the Coverage
        // sheet behind it (ActivityNoticesSheetContent).
        // BUGFIX B4b (WB-16/CORE-293): bounded RPC-log sections
        // name their bound in plain words on the feed itself.
        // REDO C7: bounds lines live in Coverage sheet, not open feed
        if (model.notices.isNotEmpty()) {
            item {
                Row(modifier = Modifier.padding(top = Spacing.xs)) {
                    HouseStatusPill(
                        text = ActivityFeed.noticesSummary(model.notices),
                        tone = ChipTone.NEUTRAL, // REDO C7 neutral door
                        modifier = Modifier.testTag("activity-notices"),
                        wrapLabel = true,
                        onClick = { showNotices = true },
                    )
                }
            }
        }
    }
    }
        HouseSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).padding(Spacing.lg),
        )
    }

    if (filterSheetOpen) {
        HouseSheet(onDismissRequest = { filterSheetOpen = false }) {
            FilterSheetContent(
                sections = sections,
                symbols = remember(allLoadedEntries) {
                    allLoadedEntries.map { ActivityFeed.resolveSymbol(it.item, it.chain, tokenMeta) }
                        .distinct().sorted()
                },
                facets = facets,
                onFacets = { facets = it },
                onDone = { filterSheetOpen = false },
            )
        }
    }

    if (showNotices) {
        // DS-2: the house sheet container owns the rung-2
        // ground (G6's rule), scrim and detents.
        HouseSheet(onDismissRequest = { showNotices = false }) {
            ActivityNoticesSheetContent(model.notices)
        }
    }

    if (exportOpen) {
        HouseSheet(onDismissRequest = { exportOpen = false }) {
            ExportSheetContent(
                matchingCount = matchingEntries.size,
                allCount = allLoadedEntries.size,
                partialCoverage = sections.any { it.status != ChainLoadStatus.LOADED },
                matching = exportMatching,
                onMatching = { exportMatching = it },
                includeNotes = includeNotes,
                onIncludeNotes = { includeNotes = it },
                onExport = {
                    val entries = if (exportMatching) matchingEntries else allLoadedEntries
                    onExportCsv(ActivityExport.build(entries, notes, includeNotes, pendingSince))
                    exportOpen = false
                },
            )
        }
    }
}

/**
 * VU7: the Activity Coverage sheet — every chain the feed
 * could not fully read, with its verbatim notice line (the
 * exact strings the feed used to stack as paragraphs).
 * Extracted so the texts are fixture-testable (the
 * DataDetailsContent precedent).
 */
@Composable
fun ActivityNoticesSheetContent(notices: List<ChainNotice>) {
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .houseSheetPadding()
            .testTag("activity-notices-sheet"),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        HouseSheetTitle(stringResource(R.string.activity_coverage))
        // B3: verbatim lines, grouped — one card, hairlines
        // between chains instead of a paragraph stack.
        HouseGroupCard {
            notices.forEachIndexed { index, notice ->
                if (index > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(Modifier.height(Spacing.sm))
                }
                Text(
                    ActivityFeed.noticeLine(notice),
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (index < notices.lastIndex) Spacer(Modifier.height(Spacing.sm))
            }
        }
        Spacer(Modifier.height(Spacing.sm))
    }
}

/**
 * G19's facet sheets, DU-3's single doorway: one sheet with
 * all four groups under SectionLabels — checkbox rows, OR
 * within a facet (AND across facets is [ActivitySearch]'s).
 * The per-group toggle logic is G19's, verbatim; only the
 * presentation merged (four sheets became one).
 */
@Composable
private fun FilterSheetContent(
    sections: List<ChainFeedSection>,
    symbols: List<String>,
    facets: ActivityFacets,
    onFacets: (ActivityFacets) -> Unit,
    onDone: () -> Unit,
) {
    // DS-2: the sheet's one scrollable region takes the
    // container's edge fade (the fade sits outside the
    // scroll modifier — it belongs to the viewport, not
    // to the content travelling under it).
    val filterScrollState = rememberScrollState()
    Column(
        modifier = Modifier.fillMaxWidth().houseSheetPadding()
            .sheetEdgeFade(filterScrollState, MaterialTheme.colorScheme.surfaceContainer)
            .verticalScroll(filterScrollState),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        HouseSheetTitle(stringResource(R.string.activity_filters))
        HouseSectionLabel(stringResource(R.string.activity_network))
        sections.map { it.chain }.distinctBy { it.chainId }.forEach { chain ->
            FacetCheckRow(
                label = chain.name,
                checked = chain.chainId in facets.networks,
                onToggle = {
                    val next = if (chain.chainId in facets.networks) {
                        facets.networks - chain.chainId
                    } else {
                        facets.networks + chain.chainId
                    }
                    onFacets(facets.copy(networks = next))
                },
            )
        }
        HouseSectionLabel(stringResource(R.string.activity_type))
        listOf(
            ActivityType.RECEIVED to stringResource(R.string.activity_received),
            ActivityType.SENT to stringResource(R.string.activity_sent),
            ActivityType.SENT_TO_SELF to stringResource(R.string.activity_sent_to_self),
        ).forEach { (type, label) ->
            FacetCheckRow(
                label = label,
                checked = type in facets.types,
                onToggle = {
                    val next = if (type in facets.types) facets.types - type else facets.types + type
                    onFacets(facets.copy(types = next))
                },
            )
        }
        HouseSectionLabel(stringResource(R.string.activity_asset))
        symbols.forEach { symbol ->
            FacetCheckRow(
                label = symbol,
                checked = symbol in facets.assets,
                onToggle = {
                    val next = if (symbol in facets.assets) facets.assets - symbol else facets.assets + symbol
                    onFacets(facets.copy(assets = next))
                },
            )
        }
        HouseSectionLabel(stringResource(R.string.activity_status))
        listOf(
            ActivityStatus.CONFIRMED to stringResource(R.string.activity_confirmed),
            ActivityStatus.FAILED to stringResource(R.string.activity_failed),
            ActivityStatus.PENDING to stringResource(R.string.activity_pending),
        ).forEach { (status, label) ->
            FacetCheckRow(
                label = label,
                checked = status in facets.statuses,
                onToggle = {
                    val next = if (status in facets.statuses) {
                        facets.statuses - status
                    } else {
                        facets.statuses + status
                    }
                    onFacets(facets.copy(statuses = next))
                },
            )
        }
        Spacer(Modifier.height(Spacing.sm))
        HousePrimaryButton(
            label = stringResource(R.string.activity_done),
            onClick = onDone,
        )
        Spacer(Modifier.height(Spacing.sm))
    }
}

@Composable
private fun FacetCheckRow(label: String, checked: Boolean, onToggle: () -> Unit) {
    // D5 a11y: one toggleable node (HouseAckRow species).
    HouseAckRow(
        text = label,
        checked = checked,
        onCheckedChange = { onToggle() },
        textStyle = MaterialTheme.typography.bodyLarge,
    )
}

/** G19 (GPT-05 §2.6): the export sheet — scope preview, the
 *  notes toggle OFF by default behind its warning, and the
 *  partial-coverage line when any chain section isn't LOADED. */
@Composable
private fun ExportSheetContent(
    matchingCount: Int,
    allCount: Int,
    partialCoverage: Boolean,
    matching: Boolean,
    onMatching: (Boolean) -> Unit,
    includeNotes: Boolean,
    onIncludeNotes: (Boolean) -> Unit,
    onExport: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).houseSheetPadding(),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        HouseSheetTitle(stringResource(R.string.activity_export_activity))
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = SizeTokens.TouchTarget)
                .selectable(selected = matching, role = Role.RadioButton) {
                    onMatching(true)
                }
                .semantics(mergeDescendants = true) {}
                .padding(vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = matching, onClick = null)
            Spacer(Modifier.width(Spacing.sm))
            Text(stringResource(R.string.activity_matching_filters_count, matchingCount), style = MaterialTheme.typography.bodyLarge)
        }
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = SizeTokens.TouchTarget)
                .selectable(selected = !matching, role = Role.RadioButton) {
                    onMatching(false)
                }
                .semantics(mergeDescendants = true) {}
                .padding(vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = !matching, onClick = null)
            Spacer(Modifier.width(Spacing.sm))
            Text(stringResource(R.string.activity_all_loaded_count, allCount), style = MaterialTheme.typography.bodyLarge)
        }
        if (partialCoverage) {
            Text(stringResource(R.string.activity_exports_downloaded_activity_only),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        // D5 a11y: one toggleable switch node.
        Row(
            modifier = Modifier.fillMaxWidth()
                .heightIn(min = SizeTokens.TouchTarget)
                .toggleable(value = includeNotes, role = Role.Switch) {
                    onIncludeNotes(it)
                }
                .semantics(mergeDescendants = true) {}
                .testTag("export-include-notes")
                .padding(vertical = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(stringResource(R.string.activity_include_notes_and_categories),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = includeNotes,
                onCheckedChange = null,
            )
        }
        if (includeNotes) {
            HouseBanner(
                text = stringResource(R.string.activity_anyone_with_this_file_can_read_your_notes),
                tone = HouseBannerTone.DANGER,
            )
        }
        HousePrimaryButton(
            label = stringResource(R.string.activity_export),
            testTag = "export-confirm",
            onClick = onExport,
        )
        Spacer(Modifier.height(Spacing.sm))
    }
}

@Composable
private fun FeedGroupHeader(label: String) {
    Text(
        label,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(top = Spacing.lg, bottom = Spacing.xs).semantics { heading() },
    )
}

/**
 * QA-006: the collapsed dust run's row — the feed row's own
 * grammar (direction disc · verb + symbol · one meta line),
 * carrying the count instead of an amount. It claims no
 * single status: the run can mix Failed and Confirmed, and
 * each entry's own row (one tap away, expanded in place)
 * carries its true status. The counterparty is on the meta
 * line because it is the grouping fact — the one thing that
 * makes these entries one row.
 */
@Composable
private fun DustGroupRow(
    group: FeedRow.DustGroup,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val head = group.head
    val item = head.item
    // Group disc turns error only when every entry failed; a mixed
    // group keeps the direction colour (each row carries its status).
    val failed = group.entries.all {
        !it.item.pending && !it.item.status.equals("ok", ignoreCase = true)
    }
    val chain = head.chain
    val verb = ActivityFeed.verbFor(item.direction)
    val symbol = ActivityFeed.displaySymbol(item, chain)
    val counterparty = item.counterparty?.let {
        if (it.length > 14) com.bawa.wallet.ui.AddressFormat.preview(it) else it
    }
    Column(
        modifier = Modifier.fillMaxWidth()
            .clickable(role = Role.Button) { onToggle() }
            .testTag("activity-dust-group"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.md),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val dustDisc = when {
                failed -> MaterialTheme.colorScheme.error
                item.direction == com.bawa.wallet.history.Direction.IN ->
                    successColor()
                else -> MaterialTheme.colorScheme.primary
            }
            Box(
                modifier = Modifier.size(SizeTokens.IconDisc).clip(CircleShape)
                    .background(
                        dustDisc.copy(
                            alpha = com.bawa.wallet.ui.theme.AlphaTokens.TintStrong,
                        ),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    when (item.direction) {
                        com.bawa.wallet.history.Direction.IN -> AppIcons.ArrowDownOutline
                        com.bawa.wallet.history.Direction.SELF -> AppIcons.SwapOutline
                        else -> AppIcons.ArrowUpOutline
                    },
                    contentDescription = null,
                    tint = com.bawa.wallet.ui.TokenActionDiscPolicy.glyph(
                        when {
                            failed -> MaterialTheme.colorScheme.error
                            item.direction == com.bawa.wallet.history.Direction.IN ->
                                successColor()
                            else -> MaterialTheme.colorScheme.primary
                        },
                        true,
                    ),
                    modifier = Modifier.size(SizeTokens.GlyphSmall),
                )
            }
            Spacer(Modifier.width(Spacing.md))
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.activity_zero_value_transfers), style = MaterialTheme.typography.titleMedium)
                // D11: dot aligns to the subtitle's first
                // line — centred against a wrapped two-line
                // subtitle it hung detached mid-block (D9).
                Row(verticalAlignment = Alignment.Top) {
                    ChainDot(
                        chain.chainId,
                        modifier = Modifier.padding(top = Spacing.xs),
                    )
                    Spacer(Modifier.width(Spacing.sm))
                    Text(
                        buildString {
                            append(ActivityFeed.dustGroupLabel(group.count))
                            append(" · ${chain.name}")
                            counterparty?.let { append(" · $it") }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        // Wave12: group identity (count ·
                        // chain · counterparty) in full ink,
                        // two lines — 1-line grey ellipsis
                        // hid which counterparty it was.
                        color = MaterialTheme.colorScheme.onSurface,
                        // Wave18: dust-group identity
                        // uncapped, row grows.
                        maxLines = Int.MAX_VALUE,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                if (expanded) AppIcons.ChevronUpOutline else AppIcons.ChevronDownOutline,
                contentDescription = if (expanded) {
                    stringResource(R.string.activity_hide_transfers)
                } else {
                    stringResource(R.string.activity_show_transfers)
                },
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(SizeTokens.GlyphSmall),
            )
        }
    }
}

/** The B23 status words, shared by the feed row and the detail. */
@Composable
private fun statusOf(item: HistoryItem): Pair<String, Color> = when {
    // R3: settlement language — pending is settling, not
    // a state the user must decode. Facet/filter labels
    // keep "Pending" (the filter's own vocabulary).
    item.pending -> stringResource(R.string.activity_settling) to warningColor() // VA-05: text-safe warning
    item.status.equals("ok", ignoreCase = true) -> stringResource(R.string.activity_confirmed) to successColor() // MK-3 muted success
    else -> stringResource(R.string.activity_failed) to MaterialTheme.colorScheme.error
}

/**
 * One feed row, in the B23 history-row language (verb + symbol,
 * signed amount, fiat where priced, status word) plus the things
 * a wallet-level row needs that a token-page row doesn't: which
 * chain it happened on, the G18 safety badge when flagged, the
 * G18 role-first counterparty line ("From 0x1234…567890", or the
 * contact's name on an exact address-book match), the pending
 * intent's elapsed label, and the user's note when one exists.
 */
/** W2C1: one losing attempt's row data (§6/§7) — rendered from
 *  the supersession link record, not from chain history (the
 *  loser never reaches history: it never mined). */
data class ActivityReplacedRow(
    val chain: Chain,
    val loserHash: String,
    /** Null while the race is still open. */
    val winnerHash: String?,
)

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ActivityRow(
    entry: FeedEntry,
    note: TxNoteEntity?,
    fiatCurrency: FiatCurrency = FiatCurrency.USD,
    fxRate: BigDecimal = BigDecimal.ONE,
    badge: String? = null,
    submittedLabel: String? = null,
    // PR-6 (plan 4.3/4.7): the STUCK cause line for an aged
    // pending intent, decided by PendingStuckPolicy at the
    // host. Null (the default) renders exactly the pre-PR-6
    // row; non-null swaps the status word to "Stuck" and
    // adds the cause line under the meta line. The W2C1
    // replacement actions below are untouched — a stuck row
    // keeps its speed-up / attempt-cancel.
    stuckCause: String? = null,
    // W2C1: the replacement actions on a pending intent row —
    // null (the default) renders exactly the pre-W2C1 row.
    onSpeedUp: (() -> Unit)? = null,
    onAttemptCancel: (() -> Unit)? = null,
    // DS-7 (S13): the long-press menu's facts — [suspect] is
    // the host's G18 flag verdict for this entry (the same
    // fact the detail's explorer discipline reads) and
    // [explorerBase] the row chain's explorer root (null or
    // blank where the chain has none). Both defaulted: a
    // host that passes neither gets the menu with its copy
    // item alone.
    suspect: Boolean = false,
    explorerBase: String? = null,
    tokenMeta: Map<String, ActivityFeed.TokenMeta> = emptyMap(),
    // onClick stays LAST so existing call sites' trailing
    // lambdas keep binding to it (VM verification fix, 4 Dec).
    onClick: () -> Unit,
) {
    val item = entry.item
    val chain = entry.chain
    // QA2-013: the row verb — a failed zero-value transfer
    // reads "Failed transfer", not its direction.
    val verb = ActivityFeed.rowVerb(item)
    // BH-502: resolve symbol/decimals from known metadata
    // when the indexer row omitted them.
    val resolvedSymbol = ActivityFeed.resolveSymbol(item, chain, tokenMeta)
    val symbol = if (resolvedSymbol.length > 10 ||
        resolvedSymbol.any { it == '.' || it == '/' || it == ' ' }
    ) {
        "Unknown token"
    } else {
        resolvedSymbol
    }
    val decimals = ActivityFeed.resolveDecimals(item, chain, tokenMeta)
    val amount = runCatching { BigInteger(item.valueRaw) }.getOrDefault(BigInteger.ZERO)
    val outgoing = item.direction == com.bawa.wallet.history.Direction.OUT ||
        item.direction == com.bawa.wallet.history.Direction.SELF
    val failed = !item.pending && !item.status.equals("ok", ignoreCase = true)
    val amountText = if (item.method == NonEvmActivity.UNKNOWN_AMOUNT_METHOD) {
        null
    } else {
        decimals?.let {
        val sign = when {
            amount.signum() == 0 -> ""
            outgoing -> "−"
            else -> "+"
        }
        // R3: an unknown token's name stands in the title;
        // repeating it after the figure truncated both.
        com.bawa.wallet.ui.SectionStatesPolicy.activityAmount(
            sign,
            formatTokenAmount(amount, it, symbol).removeSuffix(" $symbol"),
            symbol,
        )
        }
    }
    // PR-6: a stuck intent's status word is "Stuck" — a
    // presentation state over Pending (same warning colour;
    // the word, not the colour, carries the difference). The
    // underlying item is still pending in every other respect.
    val (statusText, statusColor) = if (stuckCause != null) {
        PendingStuckPolicy.WORD to warningColor() // VA-05: text-safe warning
    } else {
        statusOf(item)
    }
    val time = if (item.pending) {
        null
    } else {
        // AUD-050: an undated item shows no time (the same
        // absence as pending) — never an epoch "00:00".
        item.timestampMillis?.let {
            SimpleDateFormat("HH:mm", Locale.US).format(Date(it))
        }
    }
    // DU-3 (§5.6, §4.1/§4.2): the row is FLAT — the row
    // grammar's shape (direction icon disc · title · subtitle
    // lines · trailing amount + status) separated by the
    // hairline, never a tinted card (D3). Every content line
    // below is the pre-DU-3 row's, verbatim: the G18 badge,
    // the note line, the pending submitted label and the
    // W2C1 action pair keep their semantics exactly.
    //
    // BF3: one content line fewer — the counterparty line is
    // gone from the row (it renders on the detail screen);
    // title, meta line, badge, note and figures stand.
    //
    // DS-7 (S13): the long-press menu — COSS's Menu
    // translated: the row's existing actions consolidated
    // behind a long-press (ActivityMenuPolicy decides the
    // items). Nothing here is a new action: copy and the
    // explorer are the detail's own, offered here without
    // the tap through; speed-up / attempt-cancel are the
    // row's inline pair, which stays exactly as shipped
    // below. The tap still opens the detail.
    val context = LocalContext.current
    val openExplorer = com.bawa.wallet.ui.rememberExplorerOpener()
    val clipboard = LocalClipboardManager.current
    val haptics = rememberHapticPerformer()
    var menuOpen by remember { mutableStateOf(false) }
    val approximatelyLabel = stringResource(R.string.activity_approximately)
    val menuItems = ActivityMenuPolicy.items(
        pending = item.pending,
        suspect = suspect,
        hasExplorer = !explorerBase.isNullOrBlank(),
        hasSpeedUp = onSpeedUp != null,
        hasAttemptCancel = onAttemptCancel != null,
    )
    Box {
    // RSRCH-169: swipe reveals Copy hash; long-press menu
    // (visible duplicate) and the a11y custom action run
    // the same copy.
    com.bawa.wallet.ui.SwipeActionRow(
        actionLabel = stringResource(R.string.activity_copy_hash),
        onAction = {
            com.bawa.wallet.ui.ClipboardGuard.copyPublic(context, "tx hash", item.hash)
            haptics.perform(Haptics.Action.COPY)
        },
        testTag = "activity-row-swipe",
    ) {
    val discColor = when {
        failed -> MaterialTheme.colorScheme.error
        item.pending -> SemanticColors.Warning
        item.direction == com.bawa.wallet.history.Direction.IN ->
            successColor()
        else -> MaterialTheme.colorScheme.primary
    }
    Column(
        modifier = Modifier.fillMaxWidth().combinedClickable(
            onClick = onClick,
            onLongClick = { menuOpen = true },
            // Connect3h visual B2: the long-press menu is a
            // named a11y action, not a silent gesture.
            onLongClickLabel = stringResource(
                R.string.collectibles_options_for, "$verb $symbol",
            ),
            role = Role.Button,
        )
            // BH-S21: row words merge into the button node.
            .semantics(mergeDescendants = true) {},
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.md),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                modifier = Modifier.size(SizeTokens.IconDisc).clip(CircleShape)
                    .background(
                        // VR-5 (visual redesign spec section
                        // 3.6): the leading disc gains the
                        // neutral tint treatment — the same
                        // treatment VR-3 gave the token page's
                        // action discs, through the same policy:
                        // the theme primary at tint alpha, the
                        // glyph in the primary full-strength.
                        // The direction glyphs and the status
                        // words/colours at the row's right are
                        // unchanged — status keeps its word
                        // pairing, and the tint is never the
                        // only signal.
                        // B3: disc colour carries state first
                        // (failed/settling), then direction —
                        // the word at the right still says it.
                        discColor.copy(
                            alpha = com.bawa.wallet.ui.theme.AlphaTokens.TintStrong,
                        ),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    when (item.direction) {
                        com.bawa.wallet.history.Direction.IN -> AppIcons.ArrowDownOutline
                        com.bawa.wallet.history.Direction.SELF -> AppIcons.SwapOutline
                        else -> AppIcons.ArrowUpOutline
                    },
                    contentDescription = null,
                    tint = com.bawa.wallet.ui.TokenActionDiscPolicy.glyph(
                        when {
                            failed -> MaterialTheme.colorScheme.error
                            item.pending -> SemanticColors.Warning
                            item.direction ==
                                com.bawa.wallet.history.Direction.IN ->
                                successColor()
                            else -> MaterialTheme.colorScheme.primary
                        },
                        true,
                    ),
                    // Connect3h: glyph/disc ratio matches
                    // the menu disc (24 in 40).
                    modifier = Modifier.size(SizeTokens.IconGlyph),
                )
            }
            Spacer(Modifier.width(Spacing.md))
            Column(modifier = Modifier.weight(1f)) {
                HouseValuePair(
                    leading = {
                        Column {
                            Text(
                                "$verb $symbol", style = MaterialTheme.typography.titleMedium,
                                maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                            Row(verticalAlignment = Alignment.Top) {
                                ChainDot(chain.chainId, modifier = Modifier.padding(top = Spacing.xs))
                                Spacer(Modifier.width(Spacing.sm))
                                Text(
                                    buildString {
                                        append(chain.name)
                                        time?.let { append(" · $it") }
                                        if (item.pending) {
                                            submittedLabel?.let { append(" · $it") }
                                        }
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    },
                    trailing = {
                        Column(horizontalAlignment = Alignment.End) {
                            amountText?.let {
                                Text(
                                    it,
                                    textAlign = TextAlign.End,
                                    // MK-1: activity amounts are money data — mono role.
                                    style = MaterialTheme.typography.titleMedium,
                                    // B4: failed/zero never green.
                                    color = when {
                                        failed -> MaterialTheme.colorScheme.error
                                        outgoing || amount.signum() == 0 ->
                                            MaterialTheme.colorScheme.onSurface
                                        else -> successColor()
                                    },
                                )
                            }
                            entry.fiatUsd?.let { usd ->
                                Text(
                                    activityFiatText(usd, fiatCurrency, fxRate),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.semantics {
                                        contentDescription =
                                            activityFiatSpoken(
                                                usd, fiatCurrency, fxRate,
                                                approximatelyLabel,
                                            )
                                    },
                                )
                            }
                            // B4 title-only: Confirmed is the norm, unlabelled.
                            // Makeover IV B3: Settling/Failed/Stuck pill on
                            // its own line — beside the fiat figure it
                            // squeezed and wrapped mid-word.
                            if (failed || item.pending) {
                                Spacer(Modifier.height(Spacing.xs))
                                HouseStatusPill(
                                    text = statusText,
                                    wrapLabel = true,
                                    tone = if (failed) ChipTone.FAILED else ChipTone.WARNING,
                                )
                            }
                        }
                    },
                )
                if (stuckCause != null) {
                    // PR-6 (plan 4.7): the one honest cause
                    // line, likelihood-worded by the policy.
                    Text(
                        stuckCause,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = Spacing.xs)
                            .testTag("activity-stuck-cause"),
                    )
                }
                // BF3: no counterparty line on the row — the
                // row is icon · title · one meta line ·
                // amount/status (the safety badge and the
                // user's own note line keep their places:
                // a badge is a safety state, not metadata).
                // The counterparty — contact name or grouped
                // address — is on the detail screen, one tap
                // away, exactly as before. (AUD-104: the
                // unused contactName parameter BF3 kept for
                // call-site compatibility has been removed;
                // the name resolution still feeds the safety
                // flags above.)
                activityBadgeToShow(badge, symbol)?.let {
                    // B3: safety badge is a pill, not amber
                    // microtext competing with the meta line.
                    Spacer(Modifier.height(Spacing.xs))
                    HouseStatusPill(text = it, tone = ChipTone.WARNING, wrapLabel = true)
                }
                note?.let { n ->
                    val line = listOf(n.category, n.note)
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                    if (line.isNotEmpty()) {
                        Text(
                            line,
                            style = MaterialTheme.typography.bodyMedium,
                            // Wave12: the user's own note
                            // gets two lines, not one
                            // ellipsised line. Wave18:
                            // uncapped — user note identity
                            // whole, row grows.
                            maxLines = Int.MAX_VALUE,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = Spacing.xs),
                        )
                    }
                }
                if (item.pending && (onSpeedUp != null || onAttemptCancel != null)) {
                    // W2C1 (§4): the durable entry point — a stuck
                    // transaction is normally found here, hours
                    // later, not in the result screen's window.
                    HouseChipRow {
                        if (onSpeedUp != null) {
                            HouseSecondaryButton(
                                label = stringResource(R.string.activity_speed_up),
                                testTag = "activity-speed-up",
                                onClick = onSpeedUp,
                            )
                        }
                        if (onAttemptCancel != null) {
                            HouseSecondaryButton(
                                label = stringResource(R.string.activity_attempt_cancel),
                                testTag = "activity-attempt-cancel",
                                onClick = onAttemptCancel,
                            )
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
    }
    HouseMenu(
        expanded = menuOpen,
        onDismissRequest = { menuOpen = false },
    ) {
        menuItems.forEach { menuItem ->
            when (menuItem) {
                ActivityMenuPolicy.Item.COPY_HASH -> HouseMenuItem(
                    text = { Text(stringResource(R.string.activity_copy_hash)) },
                    modifier = Modifier.testTag("activity-menu-copy-hash"),
                    onClick = {
                        menuOpen = false
                        com.bawa.wallet.ui.ClipboardGuard.copyPublic(context, "tx hash", item.hash)
                        haptics.perform(Haptics.Action.COPY)
                    },
                )
                ActivityMenuPolicy.Item.VIEW_ON_EXPLORER -> HouseMenuItem(
                    text = { Text(stringResource(R.string.common_view_on_explorer)) },
                    modifier = Modifier.testTag("activity-menu-explorer"),
                    onClick = {
                        menuOpen = false
                        openExplorer("$explorerBase/tx/${item.hash}")
                    },
                )
                ActivityMenuPolicy.Item.SPEED_UP -> HouseMenuItem(
                    text = { Text(stringResource(R.string.activity_speed_up)) },
                    modifier = Modifier.testTag("activity-menu-speed-up"),
                    onClick = {
                        menuOpen = false
                        onSpeedUp?.invoke()
                    },
                )
                ActivityMenuPolicy.Item.ATTEMPT_CANCEL -> HouseMenuItem(
                    text = { Text(stringResource(R.string.activity_attempt_cancel)) },
                    modifier = Modifier.testTag("activity-menu-attempt-cancel"),
                    onClick = {
                        menuOpen = false
                        onAttemptCancel?.invoke()
                    },
                )
            }
        }
    }
    }
}

/**
 * W2C1: a losing attempt's row (§6). It keeps its hash and its
 * explorer link and carries the status word "Replaced" — never
 * "Dropped" (G18's rule). While the race is open the sub-line
 * says a newer attempt is in progress; once the winner is
 * known it names it.
 */
@Composable
fun ActivityReplacedRowContent(row: ActivityReplacedRow) {
    val context = LocalContext.current
    val openExplorer = com.bawa.wallet.ui.rememberExplorerOpener()
    // DU-3: flat like every feed row (hairline, no card); the
    // row's content and its "Replaced" word are W2C1's,
    // unchanged.
    // Wave15 capture-found: at large font the Replaced
    // pill stacks above — beside it the title/chain/
    // button broke mid-word at 320dp/font2.0.
    val stackedPill = LocalDensity.current.fontScale > 1.15f
    Column(modifier = Modifier.fillMaxWidth().testTag("activity-replaced-row")) {
        if (stackedPill) {
            Spacer(Modifier.height(Spacing.md))
            HouseStatusPill(
                text = stringResource(R.string.activity_replaced),
                tone = ChipTone.NEUTRAL,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.md),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.activity_transaction_attempt), style = MaterialTheme.typography.titleMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ChainDot(row.chain.chainId)
                    Spacer(Modifier.width(Spacing.sm))
                    Text(
                        row.chain.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Text(
                    AddressFormat.preview(row.loserHash),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    if (row.winnerHash != null) {
                        stringResource(
                            R.string.activity_replaced_by,
                            AddressFormat.preview(row.winnerHash),
                        )
                    } else {
                        stringResource(R.string.activity_newer_attempt_in_progress)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (row.chain.explorerBase.isNotBlank()) {
                    HouseSecondaryButton(
                        label = stringResource(R.string.activity_view_in_explorer),
                        onClick = {
                            openExplorer("${row.chain.explorerBase}/tx/${row.loserHash}")
                        },
                    )
                }
            }
            if (!stackedPill) {
                HouseStatusPill(
                    text = stringResource(R.string.activity_replaced),
                    tone = ChipTone.NEUTRAL,
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/**
 * DS-6 (mapping S14): the lifecycle step spine — a vertical
 * step list over [TxLifecycleSpinePolicy]'s steps. Done steps
 * carry a filled dot, the current step a warning-toned dot
 * (the pending word's own colour on this surface), upcoming
 * steps a muted hollow dot, and the terminal failure step
 * the error colour — the step words themselves are the
 * policy's, in the detail's own status vocabulary.
 */
@Composable
private fun TxLifecycleSpine(pending: Boolean, status: String) {
    val steps = com.bawa.wallet.history.TxLifecycleSpinePolicy.steps(pending, status)
    Column(modifier = Modifier.testTag("activity-detail-spine")) {
        steps.forEachIndexed { index, step ->
            val state = step.state
            val dotColor = when (state) {
                com.bawa.wallet.history.TxLifecycleSpinePolicy.StepState.DONE ->
                    com.bawa.wallet.ui.theme.successColor()
                com.bawa.wallet.history.TxLifecycleSpinePolicy.StepState.CURRENT ->
                    SemanticColors.Warning
                com.bawa.wallet.history.TxLifecycleSpinePolicy.StepState.FAILED ->
                    MaterialTheme.colorScheme.error
                com.bawa.wallet.history.TxLifecycleSpinePolicy.StepState.UPCOMING ->
                    MaterialTheme.colorScheme.onSurfaceVariant
            }
            Row(verticalAlignment = Alignment.Top) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier.size(Spacing.lg)
                            .clip(CircleShape)
                            .background(dotColor),
                    )
                    if (index < steps.lastIndex) {
                        Box(
                            modifier = Modifier.width(Spacing.xs).height(Spacing.lg)
                                .background(MaterialTheme.colorScheme.outlineVariant),
                        )
                    }
                }
                Spacer(Modifier.width(Spacing.md))
                Text(
                    step.label,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (state ==
                        com.bawa.wallet.history.TxLifecycleSpinePolicy.StepState.UPCOMING
                    ) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
            }
        }
    }
}

/**
 * Transaction detail (Edge pattern): the facts Blockscout gives,
 * the full hash with copy, the explorer link — and the user's
 * Note + Category, stored only on this device.
 *
 * G18: a suspect entry (any non-NONE [safetyFlag]) loses the
 * explorer button and every counterparty copy/reuse affordance —
 * its counterparty renders as a plain preview, never the
 * tappable [AddressBlock]. A clean EVM counterparty becomes an
 * [AddressBlock] (tap → sheet with the full address + copy).
 * The detail also carries Hide from activity / Unhide when
 * [onToggleHidden] is wired.
 *
 * BF3: figures first — the hero block, the actions and the
 * note section stay on the surface; the fact rows (network,
 * date, counterparty, fee, full hash) group into the
 * `activity-details` expander, verbatim.
 */
@Composable
fun ActivityDetailContent(
    entry: FeedEntry,
    note: TxNoteEntity?,
    fiatCurrency: FiatCurrency = FiatCurrency.USD,
    fxRate: BigDecimal = BigDecimal.ONE,
    onSave: (note: String, category: String) -> Unit,
    onBack: () -> Unit,
    // G18: defaulted so U11 fixture call sites compile unchanged.
    safetyFlag: ActivitySafety.Flag = ActivitySafety.Flag.NONE,
    lookalikeOfContact: Boolean = false,
    userHidden: Boolean = false,
    onToggleHidden: (() -> Unit)? = null,
    // PR-6: the STUCK cause line for a pending intent (the
    // row's own presentation, carried into the detail).
    // Defaulted null — fixture call sites render the
    // pre-PR-6 detail.
    stuckCause: String? = null,
    // RECHECK F3 (CORE-050/146): LI.FI's status line when this
    // hash is a tracked swap. Null otherwise.
    swapStatusText: String? = null,
    tokenMeta: Map<String, ActivityFeed.TokenMeta> = emptyMap(),
) {
    val item = entry.item
    val chain = entry.chain
    val context = LocalContext.current
    val openExplorer = com.bawa.wallet.ui.rememberExplorerOpener()
    val clipboard = LocalClipboardManager.current
    val haptics = rememberHapticPerformer()
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            kotlinx.coroutines.delay(com.bawa.wallet.ui.theme.MotionTokens.SettleMs)
            copied = false
        }
    }
    // BUGFIX B4b (CORE-405): detail fields from the chain
    // itself — block, nonce, gas used/price, fee, status —
    // fetched keylessly for every EVM chain. Absent fields
    // stay absent; a failed read says so in one line.
    var txDetail by remember(item.hash, chain.chainId) {
        mutableStateOf<com.bawa.wallet.history.TxDetailPolicy.Detail?>(null)
    }
    var txDetailFailed by remember(item.hash, chain.chainId) {
        mutableStateOf(false)
    }
    LaunchedEffect(item.hash, chain.chainId) {
        // BH-510: EVM detail read only for EVM chains;
        // non-EVM rows carry their facts already.
        if (!item.pending && chain.chainId > 0) {
            try {
                val rpc = com.bawa.wallet.chains.RpcClient(chain)
                val tx = rpc.getTransactionByHash(item.hash)
                val receipt = rpc.getTransactionReceipt(item.hash)
                txDetail = com.bawa.wallet.history.TxDetailPolicy
                    .parse(tx, receipt)
                txDetailFailed = tx == null && receipt == null
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                txDetailFailed = true
            }
        }
    }
    var noteText by remember(item.hash, chain.chainId) { mutableStateOf(note?.note ?: "") }
    var category by remember(item.hash, chain.chainId) { mutableStateOf(note?.category ?: "") }

    // QA2-013: the detail title carries the same row verb
    // as the feed row that opened it.
    val verb = ActivityFeed.rowVerb(item)
    // VA-35: same display symbol as the row (spam symbols
    // read "Unknown token" once, in the title).
    val resolvedSymbol = ActivityFeed.resolveSymbol(item, chain, tokenMeta)
    val symbol = if (resolvedSymbol.length > 10 ||
        resolvedSymbol.any { it == '.' || it == '/' || it == ' ' }
    ) {
        "Unknown token"
    } else {
        resolvedSymbol
    }
    val decimals = ActivityFeed.resolveDecimals(item, chain, tokenMeta)
    val amount = runCatching { BigInteger(item.valueRaw) }.getOrDefault(BigInteger.ZERO)
    val outgoing = item.direction == com.bawa.wallet.history.Direction.OUT ||
        item.direction == com.bawa.wallet.history.Direction.SELF
    // PR-6: as on the row — a stuck intent's word is "Stuck".
    val (statusText, statusColor) = if (stuckCause != null) {
        PendingStuckPolicy.WORD to warningColor() // VA-05: text-safe warning
    } else {
        statusOf(item)
    }
    val suspect = safetyFlag != ActivitySafety.Flag.NONE
    val approximatelyLabel = stringResource(R.string.activity_approximately)

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        HouseTopBar(
            title = stringResource(R.string.activity_activity).removePrefix("← "),
            onBack = onBack,
        )
        // Makeover IV B3 (§16): amount/status hero panel
        // (Forma tx detail, Whollet detail) — verdict first,
        // facts and note below. Safety lines stay verbatim
        // under the panel, never folded into it.
        HouseGroupCard {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(
                "$verb $symbol",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (item.method != NonEvmActivity.UNKNOWN_AMOUNT_METHOD) {
                decimals?.let {
                HouseMonoFigure(
                    com.bawa.wallet.ui.SectionStatesPolicy.activityAmount(
                        if (outgoing) "−" else "+",
                        formatTokenAmount(amount, it, symbol).removeSuffix(" $symbol"),
                        symbol,
                    ),
                    style = MaterialTheme.typography.headlineLarge,
                )
                }
            }
            entry.fiatUsd?.let { usd ->
                Text(
                    activityFiatText(usd, fiatCurrency, fxRate),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics {
                        contentDescription =
                            activityFiatSpoken(
                                usd, fiatCurrency, fxRate,
                                approximatelyLabel,
                            )
                    },
                )
            }
            // B3 (§16): status is the feed's pill grammar;
            // Confirmed earns the OK pill here (detail is
            // where the state is the question).
            HouseStatusPill(
                text = statusText,
                tone = when {
                    !item.pending && item.status.equals("ok", ignoreCase = true) -> ChipTone.OK
                    item.pending -> ChipTone.WARNING
                    else -> ChipTone.FAILED
                },
            )
        }
        }
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            if (swapStatusText != null) {
                Text(
                    swapStatusText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("activity-detail-swap-status"),
                )
            }
            if (stuckCause != null) {
                Text(
                    stuckCause,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("activity-detail-stuck-cause"),
                )
            }
            // PR-6 (plan 4.2): a reverted transaction states
            // its fee fact on the surface — the fee row inside
            // the details expander gives the amount; this line
            // states the consequence (charged, not refunded,
            // nothing moved), in RevertedFeePolicy's one
            // wording, shared with the result screen.
            // QA-007: direction-aware — an incoming failure
            // cost this wallet no fee, and says so.
            RevertedFeePolicy.lineFor(item.pending, item.status, item.direction)?.let { feeLine ->
                Text(
                    feeLine,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("activity-detail-fee-charged"),
                )
            }
            // VA-35: not repeated when the title already says it.
            activityBadgeToShow(safetyFlag.badge, symbol)?.let { badge ->
                HouseBanner(text = badge, tone = HouseBannerTone.CAUTION)
            }
            if (userHidden && !suspect) {
                Text(stringResource(R.string.common_hidden_by_you),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (lookalikeOfContact) {
                HouseBanner(
                    text = stringResource(R.string.activity_similar_to_saved),
                    tone = HouseBannerTone.DANGER,
                )
            }
        }
        // DS-6 (mapping S14, the batch's TREATMENT item): the
        // lifecycle step spine above the fact rows — Broadcast
        // → Pending → Confirmed, or the terminal Failed step —
        // driven entirely by the detail's existing finality
        // outputs (TxLifecycleSpinePolicy over the item's
        // recorded status + pending flag, the statusOf rule).
        // Presentation only: every fact and gate below stands
        // exactly as shipped.
        // D2: terminal states already read in the status
        // pill above; the 3-step spine only earns its rows
        // while pending (Confirmed was stated three times).
        if (item.pending) {
            TxLifecycleSpine(pending = item.pending, status = item.status)
        }
        // BF3: the facts group into one Details expander —
        // network, date, the counterparty (the row's old
        // line, at full fidelity), the fee and the full
        // hash — instead of a stack of rows under the
        // figures. The lookalike warning above stays on the
        // surface; a suspect's plain-preview form is
        // preserved inside the expander exactly.
        // BH-502: facts open on the surface — amount, token,
        // from/to, hash, date, fee are the detail's job,
        // not a collapsed expander's secret.
        HouseDetailsExpander(
            testTag = "activity-details",
            initiallyExpanded = true,
        ) {
            HouseGroupCard {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            HouseInfoRow(stringResource(R.string.activity_network), chain.name)
            HorizontalDivider()
            if (!item.pending) {
                HouseInfoRow(
                    stringResource(R.string.activity_date),
                    // AUD-050: an undated item says so — the
                    // feed's own label, never an epoch date.
                    item.timestampMillis?.let {
                        SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.US).format(Date(it))
                    } ?: ActivityFeed.UNKNOWN_DATE_LABEL,
                )
                HorizontalDivider()
            }
            item.counterparty?.let { counterparty ->
                val role =
                    if (item.direction == com.bawa.wallet.history.Direction.IN) {
                        stringResource(R.string.activity_from)
                    } else {
                        stringResource(R.string.activity_to)
                    }
                when {
                    // Suspect: no copy/reuse affordance at all —
                    // a plain preview, not the tappable block.
                    suspect -> {
                        HouseInfoRow(role, AddressFormat.preview(counterparty))
                        HorizontalDivider()
                    }
                    counterparty.startsWith("0x") && counterparty.length == 42 -> {
                        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                            Text(
                                role,
                                style = MaterialTheme.typography.bodyMedium,
                                // Wave12: counterparty role
                                // label in full ink.
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            AddressBlock(counterparty)
                        }
                        HorizontalDivider()
                    }
                    else -> {
                        HouseInfoRow(role, counterparty)
                        HorizontalDivider()
                    }
                }
            }
            item.feeWei?.let { fee ->
                val feeRaw = runCatching { BigInteger(fee) }.getOrDefault(BigInteger.ZERO)
                HouseInfoRow(stringResource(R.string.activity_network_fee), formatTokenAmount(feeRaw, chain.nativeDecimals, chain.nativeSymbol), valueMono = true)
                HorizontalDivider()
            }
            // BUGFIX B4b (CORE-405): the completed detail set.
            txDetail?.let { detail ->
                detail.statusOk?.let { ok ->
                    HouseInfoRow(
                        stringResource(R.string.activity_status),
                        if (ok) {
                            stringResource(R.string.activity_confirmed)
                        } else {
                            stringResource(R.string.activity_failed)
                        },
                    )
                    HorizontalDivider()
                }
                item.method?.takeIf { it.isNotBlank() }?.let { method ->
                    HouseInfoRow(stringResource(R.string.activity_method), method)
                    HorizontalDivider()
                }
                (detail.blockNumber ?: item.blockNumber)?.let { block ->
                    HouseInfoRow(stringResource(R.string.activity_block), block.toString(), valueMono = true)
                    HorizontalDivider()
                }
                detail.nonce?.let { nonce ->
                    HouseInfoRow(stringResource(R.string.activity_nonce), nonce.toString(), valueMono = true)
                    HorizontalDivider()
                }
                detail.gasUsed?.let { gas ->
                    HouseInfoRow(stringResource(R.string.activity_gas_used), gas.toString(), valueMono = true)
                    HorizontalDivider()
                }
                com.bawa.wallet.history.TxDetailPolicy
                    .gweiText(detail.effectiveGasPriceWei)?.let { gwei ->
                        HouseInfoRow(stringResource(R.string.activity_gas_price), gwei, valueMono = true)
                        HorizontalDivider()
                    }
                if (item.feeWei == null) {
                    detail.feeWei?.let { fee ->
                        HouseInfoRow(
                            stringResource(R.string.activity_network_fee),
                            formatTokenAmount(
                                fee, chain.nativeDecimals, chain.nativeSymbol,
                            ),
                            valueMono = true,
                        )
                        HorizontalDivider()
                    }
                }
            }
            if (txDetailFailed) {
                Text(stringResource(R.string.activity_extra_details_couldn_t_be_loaded_from_the_network),
                    style = MaterialTheme.typography.bodyMedium,
                    // Integration2 OSV: load-failure disclosure, house ink.
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("activity-detail-load-failed"),
                )
                HorizontalDivider()
            }
            // DS-6 (mapping S14): the raw-data block — the
            // hash, this surface's raw transaction data, in
            // one framed mono block (Aceternity's Code Block
            // translation: rung-2 sheet ground, framed). The
            // row itself renders verbatim inside the frame.
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surface,
                border = androidx.compose.foundation.BorderStroke(
                    SizeTokens.Hairline,
                    MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier.fillMaxWidth().testTag("activity-detail-raw"),
            ) {
                Column(
                    Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    Text(
                        stringResource(R.string.activity_transaction_hash),
                        style = MaterialTheme.typography.bodyMedium,
                        // Wave12: hash label in full ink.
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        item.hash,
                        style = MaterialTheme.typography.bodyMedium.asMono(),
                    )
                }
            }
            }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            HouseSecondaryButton(
                label = stringResource(R.string.activity_copy_hash),
                modifier = Modifier.weight(1f),
                content = {
                    // DS-4 (X4): copy settle crossfade, both
                    // states mounted — width never moves.
                    SettleButtonContent(
                        settled = copied,
                        idle = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    AppIcons.CopyOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(SizeTokens.GlyphSmall),
                                )
                                Spacer(Modifier.width(Spacing.sm))
                                Text(stringResource(R.string.activity_copy_hash))
                            }
                        },
                        done = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    AppIcons.CheckOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(SizeTokens.GlyphSmall),
                                )
                                Spacer(Modifier.width(Spacing.sm))
                                Text(stringResource(R.string.common_copied))
                            }
                        },
                    )
                },
                onClick = {
                    com.bawa.wallet.ui.ClipboardGuard.copyPublic(context, "tx hash", item.hash)
                    copied = true
                    haptics.perform(Haptics.Action.COPY)
                },
            )
            if (chain.explorerBase.isNotBlank() && !suspect) {
                HouseSecondaryButton(
                    label = stringResource(R.string.common_view_on_explorer),
                    modifier = Modifier.weight(1f),
                    onClick = {
                        openExplorer("${chain.explorerBase}/tx/${item.hash}")
                    },
                )
            }
        }
        onToggleHidden?.let { toggle ->
            HouseSecondaryButton(
                label = if (userHidden) {
                    stringResource(R.string.activity_unhide)
                } else {
                    stringResource(R.string.activity_hide_from_activity)
                },
                testTag = "activity-hide-toggle",
                onClick = toggle,
            )
        }
        HouseGroupCard {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            HouseSectionLabel(stringResource(R.string.activity_your_note))
            Text(stringResource(R.string.activity_notes_and_categories_are_stored_only_on_this_device_they_nev),
                style = MaterialTheme.typography.bodyMedium,
                // Wave12: privacy disclosure in full ink.
                color = MaterialTheme.colorScheme.onSurface,
            )
            HouseField(
                value = noteText,
                onValueChange = { if (it.length <= TxNotes.MAX_NOTE_CHARS) noteText = it },
                label = stringResource(R.string.activity_note),
                modifier = Modifier.fillMaxWidth().testTag("activity-note-field"),
            )
            val noCategoryLabel = stringResource(R.string.activity_no_category)
            HousePickerField(
                label = stringResource(R.string.activity_category),
                value = category.ifBlank { noCategoryLabel },
                options = listOf(noCategoryLabel) + TxNotes.CATEGORIES,
                onSelect = { index ->
                    category = if (index == 0) "" else TxNotes.CATEGORIES[index - 1]
                },
            )
            // Makeover IV B3 (§16): note is secondary to
            // the transaction facts — quiet save species.
            HouseSecondaryButton(
                label = stringResource(R.string.activity_save_note),
                modifier = Modifier.fillMaxWidth(),
                testTag = "activity-note-save",
                onClick = { onSave(noteText, category) },
            )
        }
        }
    }
}
