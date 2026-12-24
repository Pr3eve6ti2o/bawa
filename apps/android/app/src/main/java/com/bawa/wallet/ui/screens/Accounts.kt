// status pill wraps whole (REDO: Partial pill deleted, status pills remain)
package com.bawa.wallet.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.bawa.wallet.R
import com.bawa.wallet.ui.AccountUi
import com.bawa.wallet.ui.HouseField
import com.bawa.wallet.ui.ManageWalletPolicy
import com.bawa.wallet.ui.WalletViewModel
import com.bawa.wallet.ui.icons.AppIcons
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.Spacing
import com.bawa.wallet.ui.theme.asFigures
import com.bawa.wallet.ui.theme.asMono

/**
 * Manage wallet (16 Dec 2026, Bawa reference anatomy):
 * close + "Manage wallet", search pill, "Total assets" big
 * combined figure, one expandable wallet group with simple
 * account rows (identicon, "Account 1", balance below,
 * check disc on the selected account), watch-only accounts
 * in their own section below, and a big "Add wallet" button
 * pinned at the bottom. Our branding and theme tokens only;
 * no Trader mode, no copied brand or assets.
 *
 * Every account is a BIP-44 derivation index of the one
 * recovery phrase in the vault. Switching changes the active
 * address everywhere because portfolio, receive, send and
 * swap signing all read the ViewModel's address and signer,
 * which follow the selected index. Pure decisions (naming,
 * search, dust, total honesty, collapse-vs-search) live in
 * [ManageWalletPolicy].
 */

/** The account identicon: the deterministic address glyph,
 *  rounded-square like the reference rows. */
@Composable
private fun AccountAvatar(address: String) {
    // VA-09: 40dp IconDisc (was 48 ActionTile; row 72 -> 56dp).
    ContactIdenticon(address, SizeTokens.IconDisc)
}

/** Check disc shown on the selected row only. */
@Composable
private fun SelectedCheck(testTag: String) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(SizeTokens.DiscSmall)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary)
            .testTag(testTag),
    ) {
        Icon(
            AppIcons.CheckSolid,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(SizeTokens.GlyphSmall),
        )
    }
}

@Composable
fun AccountsScreen(vm: WalletViewModel, onBack: () -> Unit) {
    val accounts by vm.accounts.collectAsState()
    val selected by vm.accountIndex.collectAsState()
    val netWorth by vm.netWorth.collectAsState()
    val lastRefreshAt by vm.lastRefreshAt.collectAsState()
    val hideBalances by vm.hideBalances.collectAsState()
    val fiatDisplay by vm.fiatDisplay.collectAsState()
    val watchAccounts by vm.watchAccounts.collectAsState()
    val watching by vm.watchAccount.collectAsState()
    val watchMessage by vm.watchMessage.collectAsState()
    // GP-C (§3.2): the create/import route exists only in a
    // vault-less watch session (Gate.WATCH).
    val gate by vm.gate.collectAsState()
    // C3 item 10: remove/restore + backup posture.
    val backupState by vm.backupState.collectAsState()
    val restoredIndex by vm.accountRestored.collectAsState()
    val addedIndex by vm.accountAdded.collectAsState()
    // G28: the combined figure is computed on entry (and when
    // the account list or selection changes) from the stored
    // balances + the price cache — see loadNetWorth.
    // FINAL-TOUR-1 defect 7: also recompute when a refresh
    // lands while this screen is open — a just-added account
    // has no balance rows until its first refresh writes
    // them, and entry-only loading left Total assets at
    // "Not loaded yet" for the whole visit.
    androidx.compose.runtime.LaunchedEffect(accounts, selected, lastRefreshAt) {
        vm.loadNetWorth()
    }
    AccountsContent(
        accounts = accounts,
        selectedIndex = selected,
        onSelect = { vm.selectAccount(it); onBack() },
        onAdd = { vm.addAccount() },
        onRename = { index, name -> vm.renameAccount(index, name) },
        onRemoveAccount = { vm.removeAccount(it) },
        hiddenAccountCount = vm.hiddenAccountCount,
        backupDeferred = backupState ==
            com.bawa.wallet.vault.WalletBackupState.DEFERRED,
        restoredIndex = restoredIndex,
        onRestoredShown = { vm.clearAccountRestored() },
        addedIndex = addedIndex,
        onAddedShown = { vm.clearAccountAdded() },
        onBack = onBack,
        netWorth = netWorth,
        hideBalances = hideBalances,
        fiatDisplay = fiatDisplay,
        watchAccounts = watchAccounts,
        watchingId = watching?.id,
        watchMessage = watchMessage,
        onAddWatch = { input, name -> vm.addWatchAccount(input, name) },
        onSelectWatch = { vm.selectWatchAccount(it); onBack() },
        onRemoveWatch = { vm.removeWatchAccount(it) },
        onRenameWatch = { id, name -> vm.renameWatchAccount(id, name) },
        onWatchEdited = { vm.clearWatchMessage() },
        onCreateOrImport = if (gate == com.bawa.wallet.ui.Gate.WATCH) {
            { vm.exitWatchSession() }
        } else {
            null
        },
    )
}

@Composable
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
fun AccountsContent(
    accounts: List<AccountUi>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onAdd: () -> Unit,
    onRename: (Int, String) -> Unit,
    onBack: () -> Unit,
    // G28: the combined net worth + breakdown. Defaulted null —
    // fixture hosts without a figure render "Not loaded yet",
    // never a fabricated $0.
    netWorth: com.bawa.wallet.ui.NetWorthPolicy.Combined? = null,
    hideBalances: Boolean = false,
    fiatDisplay: com.bawa.wallet.ui.FiatDisplay =
        com.bawa.wallet.ui.FiatDisplay.USD_ONLY,
    // G31: the watch-only section. All defaulted — fixture
    // hosts without watch state render no watch rows.
    watchAccounts: List<com.bawa.wallet.ui.WatchAccountUi> = emptyList(),
    watchingId: String? = null,
    watchMessage: String? = null,
    onAddWatch: (String, String) -> Unit = { _, _ -> },
    onSelectWatch: (String) -> Unit = {},
    onRemoveWatch: (String) -> Unit = {},
    onRenameWatch: (String, String) -> Unit = { _, _ -> },
    // BH-606: editing the watch form clears its stale line.
    onWatchEdited: () -> Unit = {},
    // GP-C (§3.2): the vault-less watch session's way out —
    // non-null only there. With no derived accounts the
    // Add-wallet button routes to create/import instead of
    // adding a derivation of a phrase that doesn't exist.
    onCreateOrImport: (() -> Unit)? = null,
    // C3 item 10: Remove wallet (hide/restore). Defaulted
    // refusing — fixture hosts without the VM path offer
    // the menu item but the dialog explains, never fakes.
    onRemoveAccount: (Int) -> Boolean = { false },
    hiddenAccountCount: Int = 0,
    backupDeferred: Boolean = false,
    restoredIndex: Int? = null,
    onRestoredShown: () -> Unit = {},
    addedIndex: Int? = null,
    onAddedShown: () -> Unit = {},
    // DS-7 card-stack inputs, kept for host compatibility.
    // The Manage wallet anatomy has no stack; these are
    // accepted and unused so existing fixture hosts compile
    // unchanged.
    @Suppress("UNUSED_PARAMETER") dominantChainId: Long? = null,
    @Suppress("UNUSED_PARAMETER") onStackSelect: ((Int) -> Unit)? = null,
) {
    var editing by remember { mutableStateOf<Int?>(null) }
    // Overflow-menu state is hoisted (one menu at a time) so
    // filtering the list never reshuffles per-row state.
    var watchMenuFor by remember { mutableStateOf<String?>(null) }
    // Connect3h visual B2: account rows carry the same
    // visible overflow as watch rows (rename was
    // long-press-only, VA-09; invisible affordance).
    var accountMenuFor by remember { mutableStateOf<Int?>(null) }
    var removeFor by remember { mutableStateOf<Int?>(null) }
    // FIX-ALL BH-202/605: Add account confirms first and
    // never switches silently. BH-203: total Details.
    var confirmAdd by remember { mutableStateOf(false) }
    var showTotalDetails by remember { mutableStateOf(false) }
    var watchRemoveConfirm by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf("") }
    // Manage wallet: live search + group collapse. Search is
    // saveable so an accidental close/reopen keeps the query;
    // collapse survives search untouched (policy: searching
    // always shows its matches).
    // ANATOMYFIX VH-621: navigation double-tap guard —
    // collapse toggles ignore the first 600ms (policy).
    val entryAtMs = remember { android.os.SystemClock.uptimeMillis() }
    fun collapseAllowed(): Boolean = ManageWalletPolicy
        .collapseToggleAllowed(
            android.os.SystemClock.uptimeMillis() - entryAtMs,
        )
    var query by rememberSaveable { mutableStateOf("") }
    var groupExpanded by rememberSaveable { mutableStateOf(true) }
    val searching = query.isNotBlank()
    val visibleAccounts = ManageWalletPolicy.filterAccounts(query, accounts)
    val visibleWatch = ManageWalletPolicy.filterWatch(query, watchAccounts)
    val total = ManageWalletPolicy.totalState(netWorth, accounts.size)
    val totalText = ManageWalletPolicy.formatTotal(total, fiatDisplay, hideBalances)

    // G31 watch form state. UI2-11: the add form's two fields
    // are rememberSaveable (plus AppRoot's SaveableStateHolder
    // around this destination) so a typed address survives an
    // accidental Back tap. Both are public data by design —
    // watch-only accounts cannot sign.
    var watchInput by rememberSaveable { mutableStateOf("") }
    var watchName by rememberSaveable { mutableStateOf("") }
    // AUD-103: the form clears only when an add actually lands.
    var watchFormOpen by rememberSaveable { mutableStateOf(false) }
    var lastWatchCount by remember { mutableStateOf(watchAccounts.size) }
    androidx.compose.runtime.LaunchedEffect(watchAccounts.size) {
        if (watchAccounts.size > lastWatchCount) {
            watchInput = ""
            watchName = ""
            // BH-606: a successful add closes the form — it
            // used to stay open under the new watch row.
            watchFormOpen = false
        }
        lastWatchCount = watchAccounts.size
    }
    var watchEditing by remember { mutableStateOf<String?>(null) }
    // VA-09: empty watch section collapses behind one row.
    // C3: null = no explicit toggle yet; default open
    // when watch accounts exist (shipped behaviour),
    // collapsed when empty. Explicit toggle wins.
    var watchSectionOpen by rememberSaveable {
        mutableStateOf<Boolean?>(null)
    }
    var watchDraft by remember { mutableStateOf("") }
    // WB-5: the xpub watch account whose derived addresses
    // are open (local overlay; public-key derivation only).
    var xpubWatchId by remember { mutableStateOf<String?>(null) }
    val xpubWatch = watchAccounts.firstOrNull {
        it.id == xpubWatchId && it.xpub != null
    }
    if (xpubWatch != null) {
        XpubAddressesScreen(watch = xpubWatch, onBack = { xpubWatchId = null })
        return
    }

    Column(
        modifier = Modifier.fillMaxSize().imePadding()
            .padding(horizontal = Spacing.lg),
    ) {
        // Reference anatomy: close at the left, title at the
        // right, both on the 48dp floor.
        Row(
            // Wave38: glyphs/avatar/check align with the first line at large font.
            verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
                .heightIn(min = SizeTokens.TouchTarget)
                .padding(top = Spacing.sm),
        ) {
            HouseIconButton(
                icon = AppIcons.CloseOutline,
                contentDescription = stringResource(R.string.accounts_close),
                testTag = "accounts-close",
                onClick = onBack,
            )
            Spacer(Modifier.width(Spacing.sm))
            Text(
                stringResource(R.string.accounts_manage_wallet),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                // B13-04: heading wraps, never ellipsises
                // (ES + fontScale 2.0 cut it at one line).
                maxLines = Int.MAX_VALUE,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
                    .semantics { heading() },
            )
        }
        Spacer(Modifier.height(Spacing.md))
        HouseSearchField(
            value = query,
            onValueChange = { query = it },
            placeholder = stringResource(R.string.accounts_search_accounts), // VA-11: fits the field
            testTag = "accounts-search",
        )

        Column(
            modifier = Modifier.weight(1f).fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            if (accounts.isNotEmpty()) {
                // ANATOMYFIX VH-521: landscape/short height —
                // the total block compacts so account rows
                // start on screen instead of below the fold.
                val shortHeight = com.bawa.wallet.ui
                    .AdaptiveLayoutPolicy.isShortHeight(
                        androidx.compose.ui.platform
                            .LocalConfiguration.current.screenHeightDp,
                    )
                Spacer(
                    Modifier.height(
                        if (shortHeight) Spacing.md else Spacing.xl,
                    ),
                )
                // Total assets: the combined derived-account
                // figure (circled by Bawa). Partial sums
                // carry honesty lines + Details (spec 23 Dec: no ≥ on figures)
                // lines; nothing loaded reads "—", never $0.
                Column(
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                    modifier = Modifier.testTag("net-worth-card"),
                ) {
                    // FlowRow: at fontScale 2.0 the pill wraps
                    // under the title instead of truncating
                    // ("Not loaded" capture-found).
                    androidx.compose.foundation.layout.FlowRow(
                        verticalArrangement = Arrangement.Center,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        Text(
                            stringResource(R.string.accounts_total_assets),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            // Wave38: total title uncapped explicit.
                            maxLines = Int.MAX_VALUE,
                        )
                        if (total.figureUsd == null) { // REDO C7 Partial pill deleted, >= + honesty lines
                            HouseStatusPill(text = stringResource(R.string.accounts_not_loaded_yet), tone = ChipTone.NEUTRAL, wrapLabel = true)
                        }
                    }
                    HouseMonoFigure(
                        totalText,
                        style = if (shortHeight) {
                            MaterialTheme.typography.headlineMedium
                        } else {
                            MaterialTheme.typography.headlineLarge
                        },
                        modifier = Modifier.testTag("net-worth-figure"),
                    )
                    val honesty = buildList {
                        if (total.includedAccounts < total.totalAccounts) {
                            add(
                                stringResource(
                                    R.string.accounts_included,
                                    total.includedAccounts, total.totalAccounts,
                                ),
                            )
                        }
                        if (total.unpricedHoldings > 0) {
                            add(
                                pluralStringResource(
                                    R.plurals.accounts_excludes_unpriced,
                                    total.unpricedHoldings, total.unpricedHoldings,
                                ),
                            )
                        }
                        if (total.nonEvmIncomplete) {
                            add(stringResource(R.string.accounts_btc_sol_current_only))
                        }
                        if (hiddenAccountCount > 0) {
                            // C3: Total is visible accounts
                            // only; removed ones are named
                            // as excluded, like watch.
                            add(
                                pluralStringResource(
                                    R.plurals.accounts_hidden_excluded,
                                    hiddenAccountCount, hiddenAccountCount,
                                ),
                            )
                        }
                    }
                    if (honesty.isNotEmpty() || total.watchExcluded ||
                        hiddenAccountCount > 0
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                            modifier = Modifier.testTag("net-worth-honesty"),
                        ) {
                            honesty.forEach { line ->
                                // Wave14: net-worth completeness
                                // is a disclosure qualifying
                                // the figure, full ink.
                                Text(
                                    line,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    // Wave38: honesty disclosure uncapped.
                                    maxLines = Int.MAX_VALUE,
                                )
                            }
                            // FIX-ALL BH-203: the explanation is
                            // a real door, not dead text.
                            HouseTextButton(
                                label = stringResource(R.string.house_details),
                                testTag = "net-worth-details",
                                onClick = { showTotalDetails = true },
                            )
                            if (total.watchExcluded) {
                                // AUD-021: the watched account on
                                // screen is not part of this figure.
                                Text(
                                    stringResource(R.string.accounts_watch_not_included),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    // Wave38: watch-excluded disclosure uncapped.
                                    maxLines = Int.MAX_VALUE,
                                    modifier = Modifier.testTag("net-worth-watch-excluded"),
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(Spacing.lg))
                HorizontalDivider(
                // Wave34: divider thickness house hairline.
                thickness = Spacing.hairline,color = MaterialTheme.colorScheme.outlineVariant)
            }

            if (restoredIndex != null) {
                val restoredName = accounts.firstOrNull {
                    it.index == restoredIndex
                }?.let { ManageWalletPolicy.displayName(it) }
                    ?: "Account ${restoredIndex + 1}"
                HouseBanner(
                    text = stringResource(
                        R.string.accounts_restored, restoredName,
                    ),
                    modifier = Modifier.testTag("account-restored"),
                )
                Spacer(Modifier.height(Spacing.md))
                androidx.compose.runtime.LaunchedEffect(restoredIndex) {
                    kotlinx.coroutines.delay(6000)
                    onRestoredShown()
                }
            }

            if (addedIndex != null) {
                val addedName = accounts.firstOrNull {
                    it.index == addedIndex
                }?.let { ManageWalletPolicy.displayName(it) }
                    ?: "Account ${addedIndex + 1}"
                HouseBanner(
                    text = stringResource(
                        R.string.accounts_added, addedName,
                    ),
                    modifier = Modifier.testTag("account-added"),
                )
                Spacer(Modifier.height(Spacing.md))
                androidx.compose.runtime.LaunchedEffect(addedIndex) {
                    kotlinx.coroutines.delay(6000)
                    onAddedShown()
                }
            }

            // Wallet group: our wallet name, expandable. One
            // group — every derived account belongs to the
            // one recovery phrase. VA-06: no group total
            // here; the combined figure lives once, in
            // Total assets above (honesty lines stay there).
            if (accounts.isNotEmpty() && (!searching || visibleAccounts.isNotEmpty())) {
                val rowsVisible =
                    ManageWalletPolicy.groupRowsVisible(groupExpanded, searching)
                val expandedLabel = stringResource(R.string.accounts_expanded)
                val collapsedLabel = stringResource(R.string.accounts_collapsed)
                Row(
                    // Wave38: glyphs/avatar/check align with the first line at large font.
                    verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                        .heightIn(min = SizeTokens.TouchTarget)
                        // Wave31: group header ripple clipped
                        // to card radius + paired ink.
                        .clip(MaterialTheme.shapes.medium)
                        .combinedClickable(
                            interactionSource = null,
                            indication = androidx.compose.material3.ripple(
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            role = Role.Button,
                            onClick = {
                                // While searching, matches stay
                                // visible and the stored collapse
                                // state is left untouched.
                                // VH-621: entry double-tap guard.
                                if (!searching && collapseAllowed()) {
                                    groupExpanded = !groupExpanded
                                }
                            },
                        )
                        .semantics(mergeDescendants = true) {
                            stateDescription = if (rowsVisible) expandedLabel else collapsedLabel
                        }
                        .padding(vertical = Spacing.md)
                        .testTag("accounts-group-header"),
                ) {
                    Text(
                        stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        // Wave18: group identity wraps
                        // whole, never ellipsis.
                        maxLines = Int.MAX_VALUE,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        if (rowsVisible) {
                            AppIcons.ChevronUpOutline
                        } else {
                            AppIcons.ChevronDownOutline
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        // Connect3h: chevrons GlyphSmall.
                        modifier = Modifier.size(SizeTokens.GlyphSmall),
                    )
                }
                if (!rowsVisible) {
                    // VH-621: a collapsed group says what it
                    // holds — zero rows never reads as vanished
                    // accounts.
                    Text(
                        pluralStringResource(
                            R.plurals.accounts_group_count,
                            visibleAccounts.size, visibleAccounts.size,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE,
                        modifier = Modifier
                            .padding(bottom = Spacing.sm)
                            .testTag("accounts-group-collapsed-count"),
                    )
                }
                if (rowsVisible) {
                    visibleAccounts.forEach { account ->
                        val isCurrent = watchingId == null && account.index == selectedIndex
                        val renameLabel = stringResource(R.string.accounts_rename)
                        val displayName = ManageWalletPolicy.displayName(account)
                        val worthRow = netWorth?.rows?.firstOrNull { it.index == account.index }
                        val balanceText = when {
                            worthRow?.totalUsd != null ->
                                com.bawa.wallet.ui.BalancePrivacy.mask(
                                    ManageWalletPolicy.formatRowBalance(
                                        worthRow.totalUsd,
                                        fiatDisplay,
                                        partial = worthRow.unpricedCount > 0,
                                    ),
                                    hideBalances,
                                )
                            worthRow?.lastKnownUsd != null ->
                                com.bawa.wallet.ui.BalancePrivacy.mask(
                                    ManageWalletPolicy.formatBalance(
                                        worthRow.lastKnownUsd, fiatDisplay,
                                    ),
                                    hideBalances,
                                ).let {
                                    stringResource(R.string.accounts_balance_last_known, it)
                                }
                            else -> stringResource(R.string.accounts_not_loaded_yet)
                        }
                        val rowDesc = if (isCurrent) {
                            stringResource(
                                R.string.accounts_row_desc_selected, displayName, balanceText,
                            )
                        } else {
                            stringResource(R.string.accounts_row_desc, displayName, balanceText)
                        }
                        Row(
                            // Wave38: glyphs/avatar/check align with the first line at large font.
                            verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                                .heightIn(min = SizeTokens.TouchTarget),
                        ) {
                            Row(
                                // Wave38: glyphs/avatar/check align with the first line at large font.
                                verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                                    .heightIn(min = SizeTokens.TouchTarget)
                                    // Wave31: account row ripple
                                    // clipped + paired ink.
                                    .clip(MaterialTheme.shapes.medium)
                                    .combinedClickable(
                                        interactionSource = null,
                                        indication = androidx.compose.material3.ripple(
                                            color = MaterialTheme.colorScheme.onSurface,
                                        ),
                                        role = Role.RadioButton,
                                        onClick = { onSelect(account.index) },
                                        // Wave32: long-press rename labelled.
                                        onLongClickLabel = renameLabel,
                                        onLongClick = {
                                            editing = account.index
                                            draft = displayName
                                        },
                                    )
                                    .semantics(mergeDescendants = true) {
                                        selected = isCurrent
                                        contentDescription = rowDesc
                                        // Rename: visible overflow
                                        // (below) + long-press +
                                        // this semantics action.
                                        customActions = listOf(
                                            CustomAccessibilityAction(renameLabel) {
                                                editing = account.index
                                                draft = displayName
                                                true
                                            },
                                        )
                                    }
                                    .padding(vertical = Spacing.sm)
                                    .testTag("account-row-${account.index}"),
                            ) {
                                AccountAvatar(account.address)
                                Spacer(Modifier.width(Spacing.md))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        // Wave18: account name
                                        // identity wraps whole
                                        // (capture: 2-line cap cut
                                        // long names at font2.0).
                                        maxLines = Int.MAX_VALUE,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    // VA-06: money never ellipsises —
                                    // a long balance wraps to a
                                    // second line instead of losing
                                    // digits (incl. "· Last known").
                                    Text(
                                        balanceText,
                                        // VA-20: balance is money —
                                        // tabular figures.
                                        // Wave16: balance figure full ink.
                                        style = MaterialTheme.typography.bodyMedium.asFigures(),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        // Wave38: balance money uncapped explicit.
                                        maxLines = Int.MAX_VALUE,
                                        modifier = Modifier
                                            .testTag("account-worth-${account.index}"),
                                    )
                                }
                                // Wave4: reserve the check slot on
                                // every row + gap before overflow,
                                // so balances align and the check
                                // never touches the overflow disc.
                                Spacer(Modifier.width(Spacing.sm))
                                if (isCurrent) {
                                    SelectedCheck("account-selected-check-${account.index}")
                                } else {
                                    Spacer(Modifier.size(SizeTokens.DiscSmall))
                                }
                                Spacer(Modifier.width(Spacing.sm))
                            }
                            Box {
                                HouseIconButton(
                                    icon = AppIcons.MoreVertOutline,
                                    contentDescription = stringResource(
                                        R.string.accounts_more_options_for, displayName,
                                    ),
                                    testTag = "account-overflow-${account.index}",
                                    onClick = { accountMenuFor = account.index },
                                )
                                HouseMenu(
                                    expanded = accountMenuFor == account.index,
                                    onDismissRequest = { accountMenuFor = null },
                                ) {
                                    HouseMenuItem(
                                        text = { Text(stringResource(R.string.accounts_rename), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface) }, // Wave24: menu verb bodyMedium full ink, not bare library labelLarge.
                                        modifier = Modifier.testTag(
                                            "account-rename-${account.index}",
                                        ),
                                        onClick = {
                                            accountMenuFor = null
                                            editing = account.index
                                            draft = displayName
                                        },
                                    
            /* Wave26: menu full ink */ strongColors = true,
)
                                    HouseMenuItem(
                                        text = { Text(stringResource(R.string.accounts_remove_wallet), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) },
                                        modifier = Modifier.testTag(
                                            "account-remove-${account.index}",
                                        ),
                                        onClick = {
                                            accountMenuFor = null
                                            removeFor = account.index
                                        },
                                    
            /* Wave26: menu full ink */ strongColors = true,
)
                                }
                            }
                        }
                        if (editing == account.index) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                                modifier = Modifier.padding(bottom = Spacing.md),
                            ) {
                                AccountRenameEditor(
                                    draft = draft,
                                    onDraftChange = { draft = it },
                                    onSave = {
                                        onRename(account.index, draft)
                                        editing = null
                                    },
                                    onCancel = { editing = null },
                                )
                            }
                        }
                    }
                }
            }

            // Search empty state: one line + clear action.
            if (searching && visibleAccounts.isEmpty() && visibleWatch.isEmpty()) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                    modifier = Modifier.padding(vertical = Spacing.xl)
                        .testTag("accounts-search-empty"),
                ) {
                    Text(
                        stringResource(R.string.accounts_no_accounts_match),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        // Wave38: empty verdict uncapped explicit.
                        maxLines = Int.MAX_VALUE,
                    )
                    HouseTextButton(
                        label = stringResource(R.string.accounts_clear_search),
                        testTag = "accounts-search-clear",
                        onClick = { query = "" },
                    )
                }
            }

            // ---------- Watch-only accounts ----------
            // Clearly separate, never counted in Total assets.
            if (!searching || visibleWatch.isNotEmpty()) {
              // VA-09: with no watched addresses and the form
              // closed, the whole section is one title-only
              // row — no heading/explainer/empty line/button
              // competing with the pinned Add wallet.
              // C3 item 10: collapse is always available —
              // the arrow toggles both ways, with or without
              // watch accounts (search/form force it open).
              val collapsedWatchLabel =
                  stringResource(R.string.accounts_collapsed)
              val expandedWatchLabel =
                  stringResource(R.string.accounts_expanded)
              val watchOpen = watchSectionOpen
                  ?: watchAccounts.isNotEmpty()
              val watchCollapsed = !watchFormOpen &&
                  !watchOpen && !searching
              if (watchCollapsed) {
                Spacer(Modifier.height(Spacing.xl))
                Row(
                    // Wave38: glyphs/avatar/check align with the first line at large font.
                    verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                        .heightIn(min = SizeTokens.RowMinHeight)
                        // Wave31: watch door ripple clipped
                        // to card radius + paired ink.
                        .clip(MaterialTheme.shapes.medium)
                        .clickable(
                            interactionSource = null,
                            indication = androidx.compose.material3.ripple(
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            role = Role.Button,
                        ) {
                            if (collapseAllowed()) {
                                watchSectionOpen = true
                            }
                        }
                        .semantics(mergeDescendants = true) {
                            stateDescription = collapsedWatchLabel
                        }
                        .testTag("accounts-watch-toggle"),
                ) {
                    Text(
                        if (watchAccounts.isEmpty()) {
                            stringResource(R.string.accounts_watch_only_accounts)
                        } else {
                            stringResource(
                                R.string.accounts_watch_only_count,
                                watchAccounts.size,
                            )
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        // Wave38: watch-door title identity uncapped.
                        maxLines = Int.MAX_VALUE,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        AppIcons.ChevronDownOutline,
                        contentDescription = null,
                        // House rule: chevrons are ink, not grey.
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(SizeTokens.GlyphSmall),
                    )
                }
              } else {
                Spacer(Modifier.height(Spacing.xl))
                Row(
                    verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                        .heightIn(min = SizeTokens.RowMinHeight)
                        .clip(MaterialTheme.shapes.medium)
                        .clickable(
                            interactionSource = null,
                            indication = androidx.compose.material3.ripple(
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            role = Role.Button,
                        ) {
                            // Collapsing closes the add form;
                            // its draft fields survive.
                            if (collapseAllowed()) {
                                watchFormOpen = false
                                watchSectionOpen = false
                            }
                        }
                        .semantics(mergeDescendants = true) {
                            stateDescription = expandedWatchLabel
                        }
                        .testTag("accounts-watch-toggle"),
                ) {
                    Text(
                        stringResource(R.string.accounts_watch_only_accounts),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        AppIcons.ChevronUpOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(SizeTokens.GlyphSmall),
                    )
                }
                // Wave14: view-only limit is a trust
                // fact, full ink.
                Text(
                    stringResource(R.string.accounts_view_only_can_t_send),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    // Wave38: view-only limit uncapped explicit.
                    maxLines = Int.MAX_VALUE,
                )
                // VA-22: no stacked empty line under the
                // explainer — heading + view-only line + the
                // add door below already state the section.
                visibleWatch.forEach { watch ->
                    val isWatching = watch.id == watchingId
                    val renameLabel = stringResource(R.string.accounts_rename)
                    val watchRowDesc = if (isWatching) {
                        stringResource(R.string.accounts_watch_row_desc_selected, watch.name)
                    } else {
                        stringResource(R.string.accounts_watch_row_desc, watch.name)
                    }
                    Row(
                        // Wave38: glyphs/avatar/check align with the first line at large font.
                        verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                            .heightIn(min = SizeTokens.TouchTarget),
                    ) {
                        Row(
                            // Wave38: glyphs/avatar/check align with the first line at large font.
                            verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                                .heightIn(min = SizeTokens.TouchTarget)
                                // Wave31: watch row ripple
                                // clipped + paired ink.
                                .clip(MaterialTheme.shapes.medium)
                                .combinedClickable(
                                    interactionSource = null,
                                    indication = androidx.compose.material3.ripple(
                                        color = MaterialTheme.colorScheme.onSurface,
                                    ),
                                    role = Role.RadioButton,
                                    onClick = { onSelectWatch(watch.id) },
                                    // Wave32: long-press rename labelled.
                                    onLongClickLabel = renameLabel,
                                    onLongClick = {
                                        watchEditing = watch.id
                                        watchDraft = watch.name
                                    },
                                )
                                .semantics(mergeDescendants = true) {
                                    selected = isWatching
                                    contentDescription = watchRowDesc
                                    // Wave32: rename semantics action.
                                    customActions = listOf(
                                        CustomAccessibilityAction(renameLabel) {
                                            watchEditing = watch.id
                                            watchDraft = watch.name
                                            true
                                        },
                                    )
                                }
                                .padding(vertical = Spacing.sm)
                                .testTag("watch-row-${watch.id}"),
                        ) {
                            ContactIdenticon(watch.address, SizeTokens.IconDisc)
                            Spacer(Modifier.width(Spacing.md))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    // Wave38: glyphs/avatar/check align with the first line at large font.
                                    verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                                ) {
                                    Text(
                                        // BH-606: an unnamed watch
                                        // account's stored name already
                                        // embeds the short address;
                                        // showing it plus the address
                                        // line printed the address
                                        // twice and wrapped the row
                                        // to ~500px. Title is the
                                        // short address alone then.
                                        com.bawa.wallet.ui.WatchAccountRules
                                            .heroChipLabel(watch.name, watch.address),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        // Wave18: watch name
                                        // identity wraps whole.
                                        maxLines = Int.MAX_VALUE,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    WatchBadge(strong = true)
                                }
                                // Wave14: watch address is
                                // identity, full ink. BH-606:
                                // skipped when the title already
                                // IS the short address (unnamed).
                                if (watch.name !=
                                    com.bawa.wallet.ui.WatchAccountRules
                                        .defaultName(watch.address)
                                ) Text(
                                    "${watch.address.take(10)}…${watch.address.takeLast(8)}",
                                    style = MaterialTheme.typography.bodyMedium.asMono(),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    // Wave19: watch address
                                    // identity uncapped, wraps
                                    // whole at 320dp/font2.0.
                                    maxLines = Int.MAX_VALUE,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                watch.ensName?.takeIf { it != watch.name }?.let {
                                    Text(
                                        it,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        // Wave19: ENS identity
                                        // uncapped, wraps whole.
                                        maxLines = Int.MAX_VALUE,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Spacer(Modifier.width(Spacing.sm))
                            if (isWatching) {
                                SelectedCheck("watch-selected-check-${watch.id}")
                            } else {
                                Spacer(Modifier.size(SizeTokens.DiscSmall))
                            }
                            Spacer(Modifier.width(Spacing.sm))
                        }
                        Box {
                            HouseIconButton(
                                icon = AppIcons.MoreVertOutline,
                                contentDescription = stringResource(R.string.accounts_more_options_for, watch.name),
                                testTag = "watch-overflow-${watch.id}",
                                onClick = { watchMenuFor = watch.id },
                            )
                            HouseMenu(
                                expanded = watchMenuFor == watch.id,
                                onDismissRequest = { watchMenuFor = null },
                            ) {
                                HouseMenuItem(
                                    text = { Text(stringResource(R.string.accounts_rename), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface) }, // Wave24: menu verb bodyMedium full ink, not bare library labelLarge.
                                    modifier = Modifier.testTag("watch-rename-${watch.id}"),
                                    onClick = {
                                        watchMenuFor = null
                                        watchEditing = watch.id
                                        watchDraft = watch.name
                                    },
                                
            /* Wave26: menu full ink */ strongColors = true,
)
                                if (watch.xpub != null) {
                                    HouseMenuItem(
                                        text = { Text(stringResource(R.string.accounts_addresses), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface) }, // Wave24: menu verb bodyMedium full ink.
                                        modifier = Modifier.testTag("watch-addresses-${watch.id}"),
                                        onClick = {
                                            watchMenuFor = null
                                            xpubWatchId = watch.id
                                        },
                                    
            /* Wave26: menu full ink */ strongColors = true,
)
                                }
                                HouseMenuItem(
                                    text = {
                                        // Wave24: menu verb
                                        // bodyMedium full ink.
                                        Text(
                                            if (watchRemoveConfirm == watch.id) {
                                                stringResource(R.string.accounts_tap_again_remove)
                                            } else {
                                                stringResource(R.string.common_remove)
                                            },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    },
                                    modifier = Modifier.testTag("watch-remove-${watch.id}"),
                                    onClick = {
                                        if (watchRemoveConfirm == watch.id) {
                                            watchRemoveConfirm = null
                                            watchMenuFor = null
                                            onRemoveWatch(watch.id)
                                        } else {
                                            watchRemoveConfirm = watch.id
                                        }
                                    },
                                
            /* Wave26: menu full ink */ strongColors = true,
)
                            }
                        }
                    }
                    if (watchEditing == watch.id) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                            modifier = Modifier.padding(bottom = Spacing.md),
                        ) {
                            AccountRenameEditor(
                                draft = watchDraft,
                                onDraftChange = { watchDraft = it },
                                onSave = {
                                    onRenameWatch(watch.id, watchDraft)
                                    watchEditing = null
                                },
                                onCancel = { watchEditing = null },
                                label = stringResource(R.string.accounts_watch_name),
                                fieldTag = "watch-rename-field",
                                saveTag = "watch-rename-save",
                            )
                        }
                    }
                }
                Spacer(Modifier.height(Spacing.md))
                if (watchFormOpen) {
                    // BH-606: opening the form scrolls it fully
                    // into view (the Label field used to paint
                    // clipped at the sheet's bottom edge).
                    val watchFormInView = remember { BringIntoViewRequester() }
                    androidx.compose.runtime.LaunchedEffect(Unit) {
                        watchFormInView.bringIntoView()
                    }
                    Column(
                        modifier = Modifier.bringIntoViewRequester(watchFormInView),
                    ) {
                    WatchAddFormContent(
                        input = watchInput,
                        name = watchName,
                        message = watchMessage,
                        onInputChange = { watchInput = it; onWatchEdited() },
                        onNameChange = { watchName = it; onWatchEdited() },
                        onAdd = { onAddWatch(watchInput, watchName) },
                    )
                    }
                    HouseSecondaryButton(
                        label = stringResource(R.string.accounts_back),
                        testTag = "accounts-watch-form-back",
                        onClick = { watchFormOpen = false },
                    )
                } else {
                    HouseSecondaryButton(
                        label = stringResource(R.string.accounts_add_watch_address),
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "accounts-add-watch",
                        onClick = { watchFormOpen = true },
                    )
                }
              }
            }
            Spacer(Modifier.height(Spacing.lg))
        }

        // C3 item 10: Remove wallet confirmation. Cancel is
        // the safe action; Remove is destructive-coloured.
        // The last visible account explains instead of
        // offering a removal that must refuse.
        removeFor?.let { index ->
            val account = accounts.firstOrNull { it.index == index }
            val name = account?.let { ManageWalletPolicy.displayName(it) }
                ?: "Account ${index + 1}"
            val lastVisible = accounts.size <= 1
            val isSelected = watchingId == null && index == selectedIndex
            HouseDialog(
                onDismissRequest = { removeFor = null },
                title = stringResource(
                    R.string.accounts_remove_title, name,
                ),
                modifier = Modifier.testTag("account-remove-dialog"),
                text = {
                    Column(
                        verticalArrangement =
                            Arrangement.spacedBy(Spacing.sm),
                    ) {
                        Text(
                            stringResource(
                                if (lastVisible) {
                                    R.string.accounts_remove_last
                                } else {
                                    R.string.accounts_remove_body
                                },
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (!lastVisible && isSelected) {
                            Text(
                                stringResource(
                                    R.string.accounts_remove_selected,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        if (!lastVisible && backupDeferred) {
                            Text(
                                stringResource(
                                    R.string.accounts_remove_backup_warning,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                },
                confirmButton = {
                    if (lastVisible) {
                        HousePrimaryButton(
                            label = stringResource(R.string.common_cancel),
                            fillWidth = false,
                            testTag = "account-remove-cancel",
                            onClick = { removeFor = null },
                        )
                    } else {
                        HouseTextButton(
                            label = stringResource(
                                R.string.accounts_remove_wallet,
                            ),
                            destructive = true,
                            testTag = "account-remove-confirm",
                            onClick = {
                                removeFor = null
                                onRemoveAccount(index)
                            },
                        )
                    }
                },
                dismissButton = if (lastVisible) {
                    null
                } else {
                    {
                        HousePrimaryButton(
                            label = stringResource(R.string.common_cancel),
                            fillWidth = false,
                            testTag = "account-remove-cancel",
                            onClick = { removeFor = null },
                        )
                    }
                },
            )
        }

        if (confirmAdd) {
            val currentName = accounts.firstOrNull {
                it.index == selectedIndex
            }?.let { ManageWalletPolicy.displayName(it) }
                ?: "Account ${selectedIndex + 1}"
            HouseDialog(
                onDismissRequest = { confirmAdd = false },
                title = stringResource(R.string.accounts_add_account_title),
                modifier = Modifier.testTag("account-add-dialog"),
                text = {
                    Text(
                        stringResource(
                            R.string.accounts_add_account_body, currentName,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                },
                confirmButton = {
                    HousePrimaryButton(
                        label = stringResource(R.string.accounts_add_wallet),
                        fillWidth = false,
                        testTag = "account-add-confirm",
                        onClick = {
                            confirmAdd = false
                            groupExpanded = true
                            query = ""
                            onAdd()
                        },
                    )
                },
                dismissButton = {
                    HouseTextButton(
                        label = stringResource(R.string.common_cancel),
                        onClick = { confirmAdd = false },
                    )
                },
            )
        }
        if (showTotalDetails) {
            HouseDialog(
                onDismissRequest = { showTotalDetails = false },
                title = stringResource(R.string.accounts_total_details_title),
                modifier = Modifier.testTag("net-worth-details-dialog"),
                text = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        Text(
                            totalText,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        ManageWalletPolicy.totalExplanation(
                            total, hiddenAccountCount,
                        ).forEach { line ->
                            Text(
                                line,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                },
                confirmButton = {
                    HousePrimaryButton(
                        label = stringResource(R.string.common_cancel),
                        fillWidth = false,
                        testTag = "net-worth-details-close",
                        onClick = { showTotalDetails = false },
                    )
                },
                dismissButton = null,
            )
        }

        // Big full-width Add wallet, pinned below the scroll.
        // Existing flows behind it: add a derived account, or
        // create/import in a vault-less watch session.
        // BH-606: while the watch form is open its own CTA is
        // the primary action — the pinned Add wallet used to
        // overlap the form's bottom fields.
        if (!watchFormOpen) Box(modifier = Modifier.padding(vertical = Spacing.md)) {
            if (accounts.isEmpty() && onCreateOrImport != null) {
                HousePrimaryButton(
                    label = stringResource(R.string.accounts_add_wallet),
                    testTag = "accounts-create-import",
                    onClick = onCreateOrImport,
                )
            } else {
                HousePrimaryButton(
                    label = stringResource(R.string.accounts_add_wallet),
                    testTag = "account-add",
                    onClick = { confirmAdd = true },
                )
            }
        }
    }
}

/**
 * The account rename editor (field + Save/Cancel), opened
 * from a long-press (or semantics Rename action) on the row.
 */
/**
 * BH-204: the rename editor. The 24-character cap the save
 * path always applied is now visible and enforced while
 * typing (count under the field, input stops at the cap —
 * never a silent truncation on Save), the existing name
 * opens fully selected (typing replaces it instead of
 * appending/prepending at wherever the tap landed), the
 * field takes focus at once, and the whole editor scrolls
 * into view so Save/Cancel are not buried under the
 * keyboard. The cap is WatchAccountRules.MAX_NAME_LENGTH,
 * the same 24 renameAccount/cleanName apply.
 */
@Composable
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
private fun AccountRenameEditor(
    draft: String,
    onDraftChange: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    label: String = "",
    fieldTag: String = "account-rename-field",
    saveTag: String = "account-rename-save",
) {
    val maxLength = com.bawa.wallet.ui.WatchAccountRules.MAX_NAME_LENGTH
    // Selection state lives here (TextFieldValue): the plain
    // String field could not select-all, which was the cursor
    // chaos. Initial value is captured once per editor open.
    var field by remember {
        mutableStateOf(
            TextFieldValue(
                text = draft.take(maxLength),
                selection = TextRange(0, draft.take(maxLength).length),
            ),
        )
    }
    val focusRequester = remember { FocusRequester() }
    val inView = remember { BringIntoViewRequester() }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
        inView.bringIntoView()
        // ANATOMYFIX VH-624: the first request runs before
        // the keyboard inset settles, so Save/Cancel still
        // landed under it; ask again once it has.
        kotlinx.coroutines.delay(400)
        inView.bringIntoView()
    }
    // VH-624: Save/Cancel live INSIDE the brought-into-view
    // column — they were siblings below it, so bringing the
    // field into view left the actions under the keyboard.
    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        modifier = Modifier.bringIntoViewRequester(inView),
    ) {
        Text(
            label.ifBlank { stringResource(R.string.accounts_account_name) },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        androidx.compose.material3.Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            BasicTextField(
                value = field,
                onValueChange = { next ->
                    val capped = if (next.text.length > maxLength) {
                        next.copy(
                            text = next.text.take(maxLength),
                            selection = TextRange(
                                next.selection.start.coerceAtMost(maxLength),
                                next.selection.end.coerceAtMost(maxLength),
                            ),
                        )
                    } else {
                        next
                    }
                    field = capped
                    onDraftChange(capped.text)
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth()
                    .focusRequester(focusRequester)
                    .padding(horizontal = Spacing.lg, vertical = Spacing.md)
                    .testTag(fieldTag),
            )
        }
        Text(
            stringResource(
                R.string.accounts_name_max, field.text.length, maxLength,
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag("$fieldTag-count"),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
            HousePrimaryButton(
                fillWidth = false,
                label = stringResource(R.string.accounts_save),
                testTag = saveTag,
                onClick = onSave,
            )
            HouseTextButton(label = stringResource(R.string.common_cancel), onClick = onCancel)
        }
    }
}

/**
 * G31e's watch-add form, extracted for reuse (GP-C, §3.2):
 * the two fields, the funnel's message line and the submit
 * — one implementation for the Accounts sheet and the
 * Welcome doorway's watch stage, so the refusal funnels
 * (invalid address, ENS resolution, own-address and
 * duplicate rules in WatchAccountRules) are the same code
 * path at both entry points. State is the caller's; the
 * form holds nothing of its own.
 */
@Composable
fun WatchAddFormContent(
    input: String,
    name: String,
    message: String?,
    onInputChange: (String) -> Unit,
    onNameChange: (String) -> Unit,
    onAdd: () -> Unit,
    // B2: doorway pins its own CTA low; Accounts sheet keeps
    // the in-form submit (default).
    showSubmit: Boolean = true,
) {
    // DS-3 (X6): both fields take the house chrome. The
    // message line does NOT take the address field's error
    // slot: WatchAccountRules' line is a form message, not a
    // field error — it carries refusals, a resolving progress
    // line and the success line (which holds the watch-only
    // disclosure), and the error slot would present all three
    // as failures. Instead it gains the reserved-space
    // treatment (Unlock's pattern): a fixed-height box, always
    // present, so the line's arrival no longer drops the
    // button below it. Text, colour and tag are as shipped.
    HouseField(
        value = input,
        onValueChange = onInputChange,
        label = stringResource(R.string.accounts_address_or_ens),
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("watch-address"),
    )
    HouseField(
        value = name,
        // BH-606/BH-204: the label cap is enforced visibly,
        // not silently truncated on save.
        onValueChange = {
            onNameChange(
                it.take(com.bawa.wallet.ui.WatchAccountRules.MAX_NAME_LENGTH),
            )
        },
        label = stringResource(R.string.accounts_label_optional),
        singleLine = true,
        description = stringResource(
            R.string.accounts_name_max, name.length,
            com.bawa.wallet.ui.WatchAccountRules.MAX_NAME_LENGTH,
        ),
        modifier = Modifier.fillMaxWidth().testTag("watch-name"),
    )
    Box(modifier = Modifier.fillMaxWidth().heightIn(min = Spacing.lg)) {
        message?.let {
            Text(it, // Wave16: watch message body strength full ink.
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("watch-message"))
        }
    }
    // FIX-ALL BH-205: "0x123" and the zero address no
    // longer enable submit; the reason shows inline.
    val target = com.bawa.wallet.ui.WatchAccountRules
        .classifyInput(input)
    val invalidReason = (target as?
        com.bawa.wallet.ui.WatchAccountRules.Target.Invalid)
        ?.message?.takeIf { input.isNotBlank() }
    if (invalidReason != null && message == null) {
        Text(
            invalidReason,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("watch-invalid"),
        )
    }
    if (showSubmit) HousePrimaryButton(
        label = stringResource(R.string.accounts_watch_this_address),
        blockerLabel = stringResource(R.string.accounts_enter_address),
        enabled = target !is
            com.bawa.wallet.ui.WatchAccountRules.Target.Invalid,
        testTag = "watch-add",
        onClick = onAdd,
    )
}
