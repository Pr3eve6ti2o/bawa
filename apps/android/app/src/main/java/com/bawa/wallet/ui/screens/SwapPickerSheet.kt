package com.bawa.wallet.ui.screens
// Wave15: money/trust/identity/completeness full ink bodyMedium.

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import com.bawa.wallet.R
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.swap.PickerOption
import com.bawa.wallet.swap.SwapTokenKey
import com.bawa.wallet.ui.icons.AppIcons
import com.bawa.wallet.swap.SwapPickerPolicy
import com.bawa.wallet.ui.HouseSheet
import com.bawa.wallet.ui.houseSheetPadding
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.Spacing
import com.bawa.wallet.ui.theme.asFigures
import com.bawa.wallet.ui.theme.asMono
import com.bawa.wallet.ui.SheetContainerPolicy
import com.bawa.wallet.ui.dialogMotion
import com.bawa.wallet.ui.rememberDialogExitState
import com.bawa.wallet.ui.formatTokenAmount
import com.bawa.wallet.ui.sheetEdgeFade

/**
 * G16 (audit §1.4 W2; GPT-04 §1.3): the swap token picker as
 * a full sheet — search (name, symbol or address), a chain
 * filter, 72 dp rows in the policy's verified-first order,
 * and an exact-address entry on the receive side. All
 * filtering/ordering decisions live in SwapPickerPolicy; this
 * file renders them.
 *
 * [onPickAddress] is non-null only where an address the
 * registry does not know may be offered (the receive side);
 * the caller runs it through the unverified interstitial and
 * an on-chain metadata read before anything is selected.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwapTokenPickerSheet(
    options: List<PickerOption>,
    addressChain: Chain,
    allowAddressEntry: Boolean,
    onDismiss: () -> Unit,
    onPick: (PickerOption) -> Unit,
    onPickAddress: (Chain, String) -> Unit,
    selectedKey: SwapTokenKey? = null,
    scopeChainId: Long? = null,
    searchMerge: (suspend (String, Long) -> List<PickerOption>)? = null,
) {
    // C1 (Bawa: selector tokens not displaying; Phase B
    // bounds): FORM kind — full detent only. The PICKER
    // partial detent rested with title+search+chip wall and
    // zero token rows visible, and dismissing the keyboard
    // collapsed back to it, hiding the search result again.
    // A token picker is a form you complete, not a browse
    // list to orient in at half height.
    HouseSheet(
        onDismissRequest = onDismiss,
        kind = SheetContainerPolicy.SheetKind.FORM,
    ) {
        SwapTokenPickerContent(
            options, addressChain, allowAddressEntry, onPick, onPickAddress,
            selectedKey = selectedKey, scopeChainId = scopeChainId, searchMerge = searchMerge,
        )
    }
}

/** B7: picker content extracted (SendFeeSheetContent
 *  pattern) so captures render the real sheet body. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun SwapTokenPickerContent(
    options: List<PickerOption>,
    addressChain: Chain,
    allowAddressEntry: Boolean,
    onPick: (PickerOption) -> Unit,
    onPickAddress: (Chain, String) -> Unit,
    selectedKey: SwapTokenKey? = null,
    scopeChainId: Long? = null,
    searchMerge: (suspend (String, Long) -> List<PickerOption>)? = null,
) {
    var query by remember { mutableStateOf("") }
    // REDO C3: chain-scoped by default, All networks one tap away
    var chainFilter by remember(scopeChainId) { mutableStateOf<Long?>(scopeChainId ?: addressChain.chainId) }
    var catalogue by remember { mutableStateOf<List<PickerOption>>(emptyList()) }
    var catLoading by remember { mutableStateOf(false) }
    var catFailed by remember { mutableStateOf(false) }
    var catLoadedFor by remember { mutableStateOf<Long?>(null) }
    var searchRows by remember { mutableStateOf<List<PickerOption>>(emptyList()) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(chainFilter) {
        val cid = chainFilter ?: return@LaunchedEffect
        com.bawa.wallet.swap.SwapCatalogueService.init(ctx.filesDir)
        catLoading = true; catFailed = false
        // BH-101: wire the dead catalogue code — Solana
        // (Jupiter trending, sentinel -2) and TON (STON.fi
        // popular, sentinel -3) are real picker scopes.
        val rows = when (cid) {
            -2L -> com.bawa.wallet.swap.SwapCatalogueService.solanaTrending()
            -3L -> com.bawa.wallet.swap.SwapCatalogueService.tonPopular()
            else -> com.bawa.wallet.swap.SwapCatalogueService.catalogue(cid)
        }
        if (rows == null) { catFailed = true; catalogue = emptyList() }
        else { catalogue = rows; catLoadedFor = cid }
        catLoading = false
    }
    androidx.compose.runtime.LaunchedEffect(query, chainFilter) {
        val cid = chainFilter ?: return@LaunchedEffect
        if (query.trim().length < 2) { searchRows = emptyList(); return@LaunchedEffect }
        kotlinx.coroutines.delay(350)
        // BH-101: Solana scope searches Jupiter directly;
        // TON has no upstream free-text search (popular only).
        searchRows = when {
            cid == -2L -> com.bawa.wallet.swap.SwapCatalogueService
                .solanaSearch(query.trim()) ?: emptyList()
            searchMerge != null -> runCatching {
                searchMerge(query.trim(), cid)
            }.getOrDefault(emptyList())
            else -> emptyList()
        }
    }
    // BH-101: chips derive from options, but Solana/TON are
    // sentinel scopes (-2/-3), not EVM Chain rows — they must
    // not be mapNotNull-ed away.
    val chainsPresent = remember(options) {
        options.map { it.key.chainId }.distinct()
            .mapNotNull { id ->
                when (id) {
                    -2L -> id to "Solana"
                    -3L -> id to "TON"
                    else -> Chain.ALL.firstOrNull { it.chainId == id }
                        ?.let { it.chainId to it.name }
                }
            }
    }
    val merged = remember(options, catalogue, chainFilter, catLoadedFor) {
        val cid = chainFilter
        if (cid == null) SwapPickerPolicy.order(options)
        else {
            val local = options.filter { it.key.chainId == cid }
            if (catLoadedFor == cid && catalogue.isNotEmpty())
                com.bawa.wallet.swap.SwapCataloguePolicy.merge(local, catalogue)
            else SwapPickerPolicy.order(local)
        }
    }
    val filtered = remember(merged, query, searchRows, chainFilter) {
        val base = if (query.isBlank()) merged
            else com.bawa.wallet.swap.SwapCataloguePolicy.Index(merged).search(query)
        if (query.trim().length >= 2 && searchRows.isNotEmpty())
            com.bawa.wallet.swap.SwapCataloguePolicy.mergeSearch(base, searchRows, query)
        else base
    }
    val clashKeys = remember(filtered) {
        com.bawa.wallet.swap.SwapCataloguePolicy.Index(filtered).clashKeys(filtered) }
    val exactAddress = SwapPickerPolicy.exactAddress(query)
    // BH-102: check the merged catalogue too, not only the
    // local options — the exact-address card duplicated a
    // catalogue row that was already listed.
    val exactAlreadyListed = exactAddress != null && (options + merged).any {
        it.key.contract?.equals(exactAddress, ignoreCase = true) == true &&
            (chainFilter == null || it.key.chainId == chainFilter)
    }
    val focus = LocalFocusManager.current
    // BH-402: worst combo + keyboard collapses picker
    // chrome so token rows keep the sheet.
    val collapseChrome = com.bawa.wallet.ui.BatchGPolicy
        .collapseListChrome(
            androidx.compose.ui.platform.LocalConfiguration.current
                .screenWidthDp,
            androidx.compose.ui.platform.LocalDensity.current.fontScale,
            WindowInsets.ime.getBottom(
                androidx.compose.ui.platform.LocalDensity.current,
            ) > 0,
        )
    Column(modifier = Modifier.fillMaxWidth().houseSheetPadding()) {
            HouseSheetTitle(stringResource(R.string.swappicker_select_token))
            Spacer(Modifier.height(Spacing.md))
            HouseSearchField(
                value = query,
                onValueChange = { query = it },
                placeholder = stringResource(R.string.swappicker_search_tokens),
                testTag = "swap-picker-search",
                onSearch = { focus.clearFocus() },
            )
            Spacer(Modifier.height(Spacing.sm))
            // C1: ONE horizontal-scroll chip row. The wrapping
            // FlowRow of all 30 network chips filled the sheet
            // (8-10 rows) and buried every token row below the
            // fold — tokens existed, they did not display.
            // Chain names stay whole inside the scroll row
            // (wrapLabel), edge room at the end, selected chip
            // carries semantics selected (HouseSelectChip).
            if (!collapseChrome) Row(
                modifier = Modifier.fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .testTag("swap-picker-chips"),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PickerChainChip(
                    label = stringResource(R.string.swappicker_all_networks),
                    selected = chainFilter == null,
                    tag = "swap-picker-chain-all",
                ) { chainFilter = null }
                chainsPresent.forEach { (chainId, chainName) ->
                    PickerChainChip(
                        label = chainName,
                        selected = chainFilter == chainId,
                        tag = "swap-picker-chain-$chainId",
                    ) { chainFilter = chainId }
                }
                Spacer(Modifier.width(Spacing.xs))
            }
            Spacer(Modifier.height(Spacing.sm))
            // C1: result count — the user can tell a long list
            // from an empty one at a glance.
            val scopeName = when (chainFilter) {
                -2L -> "Solana"
                -3L -> "TON"
                else -> Chain.ALL.firstOrNull { it.chainId == chainFilter }?.name ?: ""
            }
            val catState = com.bawa.wallet.swap.SwapCataloguePolicy.state(
                chainFilter, catLoading, catLoadedFor == chainFilter && catalogue.isNotEmpty(), catFailed)
            if (!collapseChrome) Text(
                when {
                    // BH-310: while searching, the header
                    // counts MATCHES in scope — "2019 tokens ·
                    // All tokens on Optimism" above a PEPE
                    // no-match read as a broken picker.
                    query.isNotBlank() && chainFilter != null ->
                        stringResource(
                            R.string.swappicker_matches_on,
                            filtered.size, scopeName,
                        )
                    query.isNotBlank() -> androidx.compose.ui.res.pluralStringResource(
                        R.plurals.swappicker_token_count, filtered.size, filtered.size)
                    chainFilter == null -> androidx.compose.ui.res.pluralStringResource(
                        R.plurals.swappicker_token_count, filtered.size, filtered.size)
                    com.bawa.wallet.swap.SwapCataloguePolicy
                        .claimsAllTokens(chainFilter, catState) ->
                        stringResource(R.string.swappicker_all_on, merged.size, scopeName)
                    catState == com.bawa.wallet.swap.SwapCataloguePolicy.CatalogueState.LOADING ->
                        stringResource(R.string.swappicker_loading_on)
                    else -> stringResource(R.string.swappicker_count_on, merged.size, scopeName)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("swap-picker-count"),
            )
            if (chainFilter != null && chainFilter !in setOf(-2L, -3L) &&
                com.bawa.wallet.swap.SwapCataloguePolicy.venue(chainFilter!!) ==
                com.bawa.wallet.swap.SwapCataloguePolicy.Venue.NOT_YET) {
                Text(stringResource(R.string.swappicker_not_available_yet, scopeName),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("swap-picker-venue"))
            }
            if (query.isNotBlank() && filtered.size >= 500) Text(stringResource(R.string.swappicker_more_matches),
                style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(Spacing.sm))
            // DS-2: the picker's list is a scrollable sheet
            // region — it takes the container's edge fade,
            // which needs the list state hoisted here.
            val pickerListState = rememberLazyListState()
            // Wave7: cap by the window too — seven rows is
            // taller than a landscape phone, pushing search
            // and title off the sheet's resting detent.
            // C1: with the keyboard up the list caps at three
            // rows so results stay above the keyboard instead
            // of clipped under it (Phase B: USDC row at
            // y2163 under chips+keyboard); keyboard down, the
            // full-detent sheet shows up to seven.
            val imeBottomPx = WindowInsets.ime.getBottom(
                androidx.compose.ui.platform.LocalDensity.current,
            )
            val listMax = if (imeBottomPx > 0) {
                // BH-402: rows grow with font scale; the cap
                // must too, or one row fills the sheet.
                SizeTokens.RowMinHeight * 3 *
                    androidx.compose.ui.platform.LocalDensity.current
                        .fontScale.coerceIn(1f, 1.6f)
            } else {
                minOf(
                    SizeTokens.RowMinHeight * 7,
                    (androidx.compose.ui.platform.LocalConfiguration.current
                        .screenHeightDp * 0.55f).dp,
                )
            }
            // C1: open on the current pick, marked below.
            androidx.compose.runtime.LaunchedEffect(Unit) {
                val index = SwapPickerPolicy.selectedIndex(filtered, selectedKey)
                if (index in 1..13) pickerListState.scrollToItem(index)
            }
            LazyColumn(
                state = pickerListState,
                modifier = Modifier.fillMaxWidth().heightIn(max = listMax)
                    .sheetEdgeFade(pickerListState, MaterialTheme.colorScheme.surfaceContainer),
            ) {
                if (catLoading && catalogue.isEmpty()) {
                    items(6) { Row(Modifier.fillMaxWidth().heightIn(min = SizeTokens.RowMinHeight)
                        .testTag("swap-picker-skeleton"), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(SizeTokens.TokenDisc).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant))
                        Spacer(Modifier.width(Spacing.md))
                        Box(Modifier.fillMaxWidth(0.5f).height(Spacing.lg)
                            .background(MaterialTheme.colorScheme.surfaceVariant))
                    } }
                }
                items(filtered, key = { "${it.key.chainId}-${it.key.contract ?: "native"}" }) { option ->
                    PickerTokenRow(
                        contractPreview = if ("${option.key.chainId}:${option.key.contract?.lowercase() ?: "native"}" in clashKeys)
                            option.key.contract?.let { it.take(6) + "…" + it.takeLast(4) } else null,
                        symbolClash = "${option.key.chainId}:${option.key.contract?.lowercase() ?: "native"}" in clashKeys,
                        option = option,
                        selected = selectedKey != null &&
                            option.key.sameToken(selectedKey),
                        onClick = { onPick(option) },
                    )
                }
                if (allowAddressEntry && exactAddress != null && !exactAlreadyListed) {
                    item {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                                .clickable(role = Role.Button) { onPickAddress(addressChain, exactAddress) }
                                .semantics(mergeDescendants = true) {}
                                .testTag("swap-picker-exact-address"),
                        ) {
                            Column(modifier = Modifier.padding(Spacing.lg)) {
                                Text(
                                    stringResource(R.string.swappicker_use_address, exactAddress.take(10), exactAddress.takeLast(8)),
                                    // Wave7: an address fragment the
                                    // user compares takes mono.
                                    style = MaterialTheme.typography.titleMedium.asMono(),
                                )
                                Text(
                                    stringResource(R.string.swappicker_on_chain, addressChain.name),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(Modifier.height(Spacing.xs))
                                UnverifiedChip()
                            }
                        }
                        Spacer(Modifier.height(Spacing.sm))
                    }
                }
                if (filtered.isEmpty() && exactAddress == null) {
                    item {
                        // C1: a visible, honest empty state in
                        // the list's own place (it was below
                        // the chip wall + keyboard, so SOL/PEPE
                        // searches read as a broken picker).
                        val reason = SwapPickerPolicy.emptyReason(
                            options, query, filteredEmpty = true,
                        )
                        Column(
                            modifier = Modifier.fillMaxWidth()
                                .padding(vertical = Spacing.lg)
                                .testTag("swap-picker-empty"),
                            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            Text(
                                stringResource(
                                    if (reason ==
                                        SwapPickerPolicy.EmptyReason.NO_OPTIONS
                                    ) {
                                        R.string.swappicker_no_tokens_yet
                                    } else {
                                        R.string.swappicker_no_tokens_match
                                    },
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                if (reason ==
                                    SwapPickerPolicy.EmptyReason.NON_EVM_SYMBOL
                                ) {
                                    stringResource(
                                        R.string.swappicker_non_evm_hint,
                                        query.trim().uppercase(),
                                    )
                                } else if (chainFilter != null &&
                                    query.isNotBlank()
                                ) {
                                    // BH-310: name the scope —
                                    // the token may exist on
                                    // another network.
                                    stringResource(
                                        R.string.swappicker_no_match_on_chain,
                                        scopeName,
                                    )
                                } else {
                                    stringResource(
                                        R.string.swappicker_no_tokens_hint,
                                    )
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (query.isNotBlank() || chainFilter != null) {
                                HouseTextButton(
                                    label = stringResource(
                                        R.string.house_clear_search,
                                    ),
                                    testTag = "swap-picker-clear",
                                    onClick = {
                                        query = ""
                                        chainFilter = null
                                    },
                                )
                            }
                        }
                    }
                }
            }
        Spacer(Modifier.height(Spacing.xl))
    }
}

@Composable
private fun PickerChainChip(label: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    HouseSelectChip(
        label = label, selected = selected, testTag = tag,
        wrapLabel = true, onClick = onClick,
    )
}

@Composable
private fun PickerTokenRow(
    contractPreview: String? = null,
    symbolClash: Boolean = false,
    option: PickerOption,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    val chainName = when (option.key.chainId) {
        -2L -> "Solana"
        -3L -> "TON"
        else -> Chain.ALL.firstOrNull { it.chainId == option.key.chainId }?.name ?: ""
    }
    Row(
        modifier = Modifier.fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { this.selected = selected }
            .testTag("swap-picker-row-${option.key.chainId}-${option.key.contract ?: "native"}")
            .heightIn(min = SizeTokens.RowMinHeight).padding(vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TokenIcon(option.symbol, option.key.chainId, option.key.contract, iconSize = SizeTokens.TokenDisc)
        Spacer(Modifier.width(Spacing.md))
        Column(modifier = Modifier.weight(1f)) {
            // Wave12 batch2: a long symbol (>14) takes the
            // full title line and its held figure stacks
            // under the subtitle — side by side either the
            // symbol broke its last letter (Nord) or the
            // figure ellipsised the money (320/font1.3,
            // "123,4…"). Short symbols keep one-line anatomy.
            val longSymbol = option.symbol.length > 14
            val held = option.heldRaw?.let {
                // Wave10: amount only — the symbol is the
                // row title, repeating it in the figure
                // broke the number mid-digits at 320dp.
                formatTokenAmount(
                    it, option.decimals, option.symbol,
                ).removeSuffix(" ${option.symbol}")
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
              if (longSymbol) {
                // Wave15 capture-found: fitted symbol whole
                // at 320dp/font1.3-2.0, never mid-word.
                HouseFittedToken(
                    text = option.symbol,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f).padding(end = Spacing.sm),
                )
              } else {
                Text(
                    option.symbol,
                    // Wave11: long symbols step down — at
                    // titleMedium VERYLONGMEMECOIN broke
                    // mid-word even on Nord (capture).
                    style = if (longSymbol &&
                        androidx.compose.ui.platform.LocalDensity
                            .current.fontScale > 1.15f
                    ) {
                        // Wave12 batch3: at 320/font1.3 even
                        // labelLarge broke the last letter
                        // ("…MECOI/N") — one more step down.
                        MaterialTheme.typography.labelMedium
                    } else if (longSymbol) {
                        MaterialTheme.typography.labelLarge
                    } else if (option.symbol.length > 10) {
                        MaterialTheme.typography.titleSmall
                    } else {
                        MaterialTheme.typography.titleMedium
                    },
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = Spacing.sm),
                )
              }
                if (held != null && !longSymbol) {
                    Text(
                        held,
                        style = if (held.length > 10) {
                            MaterialTheme.typography.bodySmall.asFigures()
                        } else {
                            MaterialTheme.typography.bodyMedium.asFigures()
                        },
                        textAlign = androidx.compose.ui.text.style.TextAlign.End,
                        // Wave11: ellipsise inside its column,
                        // never draw past the sheet edge.
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style
                            .TextOverflow.Ellipsis,
                        softWrap = false,
                        modifier = Modifier.weight(0.82f),
                    )
                }
            }
            Text(
                SwapPickerPolicy.subtitle(option.name, chainName) +
                    (contractPreview?.let { " · $it" } ?: ""),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (held != null && longSymbol) {
                Text(
                    held,
                    style = MaterialTheme.typography
                        .bodyMedium.asFigures(),
                    textAlign = androidx.compose.ui.text.style
                        .TextAlign.End,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (option.flagged) {
                Spacer(Modifier.height(Spacing.xs))
                HouseStatusPill(text = stringResource(R.string.swappicker_flagged),
                    tone = ChipTone.WARNING, wrapLabel = true)
            } else if (com.bawa.wallet.swap.SwapCataloguePolicy
                    .showUnverifiedChip(option, symbolClash)
            ) {
                // BH-102: payload-verified no longer hides
                // this chip on a clashing impostor row.
                Spacer(Modifier.height(Spacing.xs))
                UnverifiedChip()
            }
        }
        if (selected) {
            Spacer(Modifier.width(Spacing.sm))
            Box(
                modifier = Modifier.size(SizeTokens.DiscSmall)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .testTag("swap-picker-selected-check"),
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.material3.Icon(
                    AppIcons.CheckOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(SizeTokens.GlyphSmall),
                )
            }
        }
    }
    androidx.compose.material3.HorizontalDivider(
        modifier = Modifier.padding(start = SizeTokens.TokenDisc + Spacing.md),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

/** The amber Unverified marker (GPT-04 §1.3): a chip, never a
 *  silent omission — unverified tokens are shown, labelled. */
@Composable
fun UnverifiedChip() {
    // Wave7: the house pill species (labelLarge word,
    // warning tint) — the hand-rolled labelSmall chip was
    // the smallest, quietest warning in the app.
    HouseStatusPill(
        text = stringResource(R.string.swappicker_unverified),
        tone = ChipTone.WARNING,
        wrapLabel = true,
    )
}

/**
 * GPT-04 §1.3's pre-selection interstitial for an unverified
 * receive token: the full address and network, the plain
 * warning, Cancel as the primary action. Nothing is selected
 * until "Use unverified token" is tapped.
 */
@Composable
fun UnverifiedTokenDialog(
    symbol: String,
    name: String,
    address: String,
    chainName: String,
    onCancel: () -> Unit,
    onUse: () -> Unit,
) {
    val exit = rememberDialogExitState()
    HouseDialog(
        onDismissRequest = { exit.requestExit(onCancel) },
        // DS-2: the house dialog entrance (container motion
        // only — the interstitial's copy and gates stand).
        modifier = Modifier.dialogMotion(exit),
        title = stringResource(R.string.swappicker_unverified_token),
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text("$name ($symbol)", style = MaterialTheme.typography.titleSmall)
                // B13-02: the address this dialog authorises
                // takes the house address grammar — grouped
                // chunks in the mono role at body size
                // (AddressFormat's rule for value surfaces).
                // It was raw, ungrouped, 14sp Inter: the one
                // string the user must compare character by
                // character was the hardest to compare.
                Text(
                    com.bawa.wallet.ui.AddressFormat.grouped(address),
                    style = MaterialTheme.typography.bodyMedium.asMono(),
                )
                Text(stringResource(R.string.swappicker_network_chain, chainName), style = MaterialTheme.typography.bodyMedium)
                Text(
                    stringResource(R.string.swappicker_unverified_warning),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        },
        confirmButton = {
            HouseTextButton(
                label = stringResource(R.string.swappicker_use_unverified_token),
                destructive = true,
                testTag = "swap-unverified-use",
                onClick = { exit.requestExit(onUse) },
            )
        },
        dismissButton = {
            HousePrimaryButton(
                label = stringResource(R.string.common_cancel),
                fillWidth = false,
                testTag = "swap-unverified-cancel",
                onClick = { exit.requestExit(onCancel) },
            )
        },
    )
}
