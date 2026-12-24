package com.bawa.wallet.ui.screens

import com.bawa.wallet.ui.theme.SizeTokens

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import com.bawa.wallet.ui.icons.AppIcons

import androidx.compose.ui.res.stringResource
import com.bawa.wallet.R

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.qr.PaymentUri
import com.bawa.wallet.send.ScreenLevel
import com.bawa.wallet.ui.AssetRow
import com.bawa.wallet.ui.houseSheetPadding
import com.bawa.wallet.ui.Haptics
import com.bawa.wallet.ui.HouseField
import com.bawa.wallet.ui.theme.ChainColors
import com.bawa.wallet.ui.ReceiveAsset
import com.bawa.wallet.ui.ReceiveAssets
import com.bawa.wallet.ui.WalletViewModel
import com.bawa.wallet.ui.rememberHapticPerformer
import com.bawa.wallet.ui.SettleButtonContent
import com.bawa.wallet.ui.theme.Spacing
import com.bawa.wallet.ui.theme.asMono

/**
 * RECHECK F3 (CORE-032): the account + receive/change index
 * picker state, shared by both Receive entries. The default
 * selection reproduces the current account's own address
 * exactly; a deviation derives through the ViewModel and
 * carries ReceiveIndexPolicy's warning into the content.
 */
data class ReceiveIndexUi(
    val effectiveAddress: String?,
    val accountOptions: List<String>,
    val accountValue: String,
    val onAccountSelect: (Int) -> Unit,
    val indexValue: String,
    val onIndexSelect: (Int) -> Unit,
    val indexWarning: String?,
    val indexPath: String,
    val isDefault: Boolean,
)

@Composable
private fun rememberReceiveIndexUi(
    vm: WalletViewModel,
    address: String?,
    accounts: List<com.bawa.wallet.ui.AccountUi>,
    accountIndex: Int,
): ReceiveIndexUi {
    var selection by remember(accountIndex) {
        mutableStateOf(com.bawa.wallet.ui.ReceiveIndexPolicy.defaultFor(accountIndex))
    }
    val isDefault = com.bawa.wallet.ui.ReceiveIndexPolicy.isDefault(selection, accountIndex)
    val derived = remember(selection, accountIndex, address) {
        if (isDefault) null else vm.receiveAddressAt(selection.branch, selection.index)
    }
    return ReceiveIndexUi(
        effectiveAddress = if (isDefault) address else derived ?: address,
        // VA-16: displayName, as Manage/Home — options and
        // value normalise together so the selector match
        // holds ("Account 01" stored, "Account 1" shown).
        accountOptions = accounts.map {
            com.bawa.wallet.ui.ManageWalletPolicy.displayName(it)
        },
        accountValue = accounts.firstOrNull { it.index == accountIndex }?.let {
            com.bawa.wallet.ui.ManageWalletPolicy.displayName(it)
        } ?: "",
        onAccountSelect = { vm.selectAccount(it) },
        indexValue = com.bawa.wallet.ui.ReceiveIndexPolicy.label(selection),
        onIndexSelect = {
            selection = com.bawa.wallet.ui.ReceiveIndexPolicy.selectionAt(it)
        },
        indexWarning = if (!isDefault && derived == null) {
            stringResource(R.string.receive_address_not_derived)
        } else {
            com.bawa.wallet.ui.ReceiveIndexPolicy.warningFor(
                selection, accountIndex, accounts.size,
            )
        },
        indexPath = com.bawa.wallet.ui.ReceiveIndexPolicy.path(selection),
        isDefault = isDefault,
    )
}

@Composable
fun ReceiveScreen(vm: WalletViewModel, onBack: () -> Unit, preselectedAsset: AssetRow? = null, isTabRoot: Boolean = false) {
    val address by vm.address.collectAsState()
    // UI2-10 (DEEP-UI #6): the account line's label — the VM's
    // current account, from the pure ReceiveAssets policy (the
    // hero chip and the token page render the same source).
    // Null while the account list hasn't landed, or if no
    // account matches: the line is absent rather than invented.
    val accounts by vm.accounts.collectAsState()
    val accountIndex by vm.accountIndex.collectAsState()
    val accountLabel = ReceiveAssets.accountLabel(accounts, accountIndex)
    val indexUi = rememberReceiveIndexUi(vm, address, accounts, accountIndex)
    // G31d (U16): the plain entry is asset-first — a searchable
    // list of every tracked asset across families comes first,
    // and a tap lands on that asset's existing receive path
    // (ReceiveContent for EVM, the NonEvm detail for BTC / SOL /
    // SPL). A token page's preselected asset skips the list, as
    // before. No receive behaviour changes: the paths below the
    // list are the shipped ones, untouched.
    if (preselectedAsset == null) {
        val assets by vm.assets.collectAsState()
        val nonEvm by vm.nonEvm.collectAsState()
        var selectedKey by remember { mutableStateOf<String?>(null) }
        // Makeover round 2: QR first. pickerChosen records a
        // deliberate Back to the list so the default does not
        // immediately re-select. userChose records a deliberate
        // selector/list pick: until then the auto-default
        // follows the target list as it loads (non-EVM entries
        // can land before the EVM assets; latching the first
        // non-empty default opened Receive on BTC instead of
        // the intended Ethereum native — skill-test fix).
        var pickerChosen by remember { mutableStateOf(false) }
        var userChose by remember { mutableStateOf(false) }
        // QA-019: a coin page open inside this tab returns to
        // the list on system Back — the tab itself has no
        // back-stack entry (AppRoot's handler covers only
        // non-tab destinations, which is also why the token
        // page's Back already works), so without this handler
        // Back finished the app from here. The Portfolio
        // screen's in-tab details carry the same handler
        // (G8's pattern).
        androidx.activity.compose.BackHandler(enabled = selectedKey != null) {
            // BH-010: auto-defaulted QR backs Home; only a
            // user-picked asset backs to the picker.
            when (com.bawa.wallet.ui.BatchGPolicy.receiveBack(userChose)) {
                com.bawa.wallet.ui.BatchGPolicy.ReceiveBack.HOME -> onBack()
                com.bawa.wallet.ui.BatchGPolicy.ReceiveBack.PICKER -> {
                    pickerChosen = true
                    selectedKey = null
                }
            }
        }
        // Batch 6: picker Back goes Home, never exits the app.
        androidx.activity.compose.BackHandler(
            enabled = ReceiveAssets.pickerBackReturnsHome(selectedKey == null),
        ) { onBack() }
        // A receive address needs no network: before the
        // first balance refresh lands (assets empty), the
        // Ethereum-native target stands alone so Receive
        // opens on ETH — not on whichever non-EVM family
        // derived first (BTC, skill-test find). The row is
        // a zero-balance placeholder; the live row replaces
        // it by key when the refresh lands.
        val ethFallbackRow = AssetRow(
            chain = com.bawa.wallet.chains.Chain.ETHEREUM,
            token = null, symbol = "ETH", name = "Ether",
            contract = null, rawBalance = java.math.BigInteger.ZERO,
            decimals = 18, usdPrice = null, usdValue = null,
        )
        val evmTargets = if (assets.isEmpty()) {
            listOf(ethFallbackRow.toReceiveTarget())
        } else {
            assets.map { it.toReceiveTarget() }
        }
        val nonEvmTargets = nonEvm.map { it.toReceiveTarget() }
        val targets = ReceiveAssets.order(evmTargets, nonEvmTargets)
        LaunchedEffect(targets, pickerChosen, userChose) {
            if (!pickerChosen && !userChose) {
                selectedKey = ReceiveAssets.defaultKey(targets)
            }
        }
        val selected = targets.firstOrNull { it.key == selectedKey }
        // Resolve the selection against the live lists: an
        // asset that vanished in a refresh resolves to nothing
        // and the list renders instead of a dead screen.
        val evmRow = (selected as? ReceiveAsset.Evm)?.let { target ->
            assets.firstOrNull {
                it.chain.chainId == target.chainId && it.contract == target.contract
            } ?: ethFallbackRow.takeIf {
                target.chainId == it.chain.chainId && target.contract == null
            }
        }
        val nonEvmEntry = (selected as? ReceiveAsset.NonEvm)?.let { target ->
            nonEvm.firstOrNull { it.toReceiveTarget().key == target.key }
        }
        when {
            selected is ReceiveAsset.Evm && evmRow != null -> ReceiveContent(
                address = indexUi.effectiveAddress,
                chain = evmRow.chain,
                onChainChange = {},
                symbol = evmRow.symbol,
                decimals = evmRow.decimals,
                tokenContract = evmRow.contract,
                preselected = true,
                onBack = { pickerChosen = true; selectedKey = null },
                // B1: no Back at the tab root — the selector row
                // is the asset door; Back belongs to overlays.
                showBack = !isTabRoot,
                accountLabel = accountLabel,
                // RECHECK F2 (R15): chain/asset selector on
                // the receive screen itself — switching here
                // swaps the QR/address/warning in place
                // instead of bouncing back to the list.
                selectorOptions = targets.map { receiveLabel(it) },
                selectorAssets = targets,
                selectorValue = receiveLabel(selected),
                onSelectorSelect = { userChose = true; selectedKey = targets[it].key },
                indexUi = indexUi,
            )
            selected is ReceiveAsset.NonEvm && nonEvmEntry != null -> NonEvmReceiveContent(
                item = nonEvmEntry,
                onBack = { pickerChosen = true; selectedKey = null },
                showBack = !isTabRoot,
                accountLabel = accountLabel,
                selectorAssets = targets,
                onSelectorSelect = { userChose = true; selectedKey = targets[it].key },
            )
            else -> ReceiveAssetList(
                targets = targets,
                onBack = onBack,
                showBack = !isTabRoot,
                recentKeys = com.bawa.wallet.ui.MoneyScreensPolicy
                    .recentKeysFromStored(
                        vm.services().prefs.getString("receive_recent_keys", null),
                    ),
                onSelect = {
                    userChose = true
                    pickerChosen = false
                    selectedKey = it.key
                    val prefs = vm.services().prefs
                    val updated = com.bawa.wallet.ui.MoneyScreensPolicy.recordRecent(
                        com.bawa.wallet.ui.MoneyScreensPolicy
                            .recentKeysFromStored(prefs.getString("receive_recent_keys", null)),
                        it.key,
                    )
                    prefs.edit().putString(
                        "receive_recent_keys",
                        com.bawa.wallet.ui.MoneyScreensPolicy.recentKeysToStored(updated),
                    ).apply()
                },
            )
        }
        return
    }
    // S3: a token page may preselect its asset; the chain then
    // follows the asset. RECHECK F2 (R15): the preselected
    // screen now carries the chain/asset selector too — the
    // recorded open was that production receive was
    // preselected-only, with the chip bouncing back to the
    // asset list as the only way to change network. The
    // selector switches in place across every tracked asset
    // (EVM and non-EVM); Back still leaves the screen.
    val assets by vm.assets.collectAsState()
    val nonEvm by vm.nonEvm.collectAsState()
    val targets = ReceiveAssets.order(
        assets.map { it.toReceiveTarget() },
        nonEvm.map { it.toReceiveTarget() },
    )
    val initialKey = preselectedAsset.toReceiveTarget().key
    var selectedKey by remember(preselectedAsset) { mutableStateOf(initialKey) }
    // Batch 6: a token page's Receive is not a tab root —
    // system Back leaves it exactly like its Back button,
    // instead of finishing the app from a pushed screen.
    androidx.activity.compose.BackHandler { onBack() }
    val selected = targets.firstOrNull { it.key == selectedKey }
    val evmRow = (selected as? ReceiveAsset.Evm)?.let { target ->
        assets.firstOrNull {
            it.chain.chainId == target.chainId && it.contract == target.contract
        }
    }
    val nonEvmEntry = (selected as? ReceiveAsset.NonEvm)?.let { target ->
        nonEvm.firstOrNull { it.toReceiveTarget().key == target.key }
    }
    when {
        selected is ReceiveAsset.NonEvm && nonEvmEntry != null -> NonEvmReceiveContent(
            item = nonEvmEntry,
            onBack = onBack,
            accountLabel = accountLabel,
            selectorAssets = if (targets.size > 1) targets else emptyList(),
            onSelectorSelect = { selectedKey = targets[it].key },
        )
        else -> {
            val row = evmRow ?: preselectedAsset
            ReceiveContent(
                address = indexUi.effectiveAddress,
                chain = row.chain,
                onChainChange = {},
                symbol = row.symbol,
                decimals = row.decimals,
                tokenContract = row.contract,
                preselected = true,
                onBack = onBack,
                accountLabel = accountLabel,
                selectorOptions = if (targets.size > 1) {
                    targets.map { receiveLabel(it) }
                } else {
                    emptyList()
                },
                selectorAssets = if (targets.size > 1) targets else emptyList(),
                selectorValue = "${row.symbol} · ${row.chain.name}",
                onSelectorSelect = { selectedKey = targets[it].key },
                indexUi = indexUi,
            )
        }
    }
}

private fun AssetRow.toReceiveTarget(): ReceiveAsset.Evm =
    ReceiveAsset.Evm(
        chainId = chain.chainId,
        contract = contract,
        symbol = symbol,
        name = name,
        networkName = chain.name,
        iconUrl = iconUrl,
        held = rawBalance.signum() > 0,
    )

private fun WalletViewModel.NonEvmUi.toReceiveTarget(): ReceiveAsset.NonEvm =
    ReceiveAsset.NonEvm(
        kind = kind,
        mint = mint,
        symbol = symbol,
        name = name,
        // R7: the network line is the entry's own network —
        // SPL rows keep "Solana" (their network), the five
        // UTXO chains name themselves.
        networkName = if (kind == "SPL") "Solana" else name,
        held = balanceKnown && balanceRaw.signum() > 0,
    )

/**
 * G31d (U16): the unified Receive entry's asset list — every
 * tracked asset across families, each row badged with its
 * network, under a local search. An empty target list means
 * the portfolio hasn't loaded yet (skeleton rows, never a
 * "Loading…" text — the V7 rule); a search with no matches
 * says so plainly.
 */
@Composable
fun ReceiveAssetList(
    targets: List<ReceiveAsset>,
    onBack: () -> Unit,
    onSelect: (ReceiveAsset) -> Unit,
    showBack: Boolean = true,
    recentKeys: List<String> = emptyList(),
) {
    var query by remember { mutableStateOf("") }
    val shown = remember(targets, query) { ReceiveAssets.filter(targets, query) }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
    ) {
        HouseBigTitleHeader(
            title = stringResource(R.string.common_receive),
            onBack = if (showBack) onBack else null,
        )
        Spacer(Modifier.height(Spacing.sm))
        val focus = LocalFocusManager.current
        HouseSearchField(
            value = query,
            onValueChange = { query = it },
            placeholder = stringResource(R.string.receive_search_assets),
            testTag = "receive-search",
            onSearch = { focus.clearFocus() },
        )
        Spacer(Modifier.height(Spacing.md))
        when {
            targets.isEmpty() -> SkeletonAssetRows()
            // R2 (gap #4): filtered-empty is its own state —
            // distinct from loading (skeleton above) — with
            // the one recovery on the block.
            shown.isEmpty() -> HouseStateBlock(
                compact = true,
                heading = stringResource(R.string.receive_no_matches),
                detail = stringResource(R.string.receive_no_assets_match_search),
                actionLabel = stringResource(R.string.receive_clear_search),
                actionTestTag = "receive-search-clear",
                onAction = { query = "" },
                modifier = Modifier.testTag("receive-search-empty"),
            )
            else -> {
                // B3: held / recent / all grouping, headings
                // only when more than one group exists.
                val groups = com.bawa.wallet.ui.MoneyScreensPolicy
                    .receiveGroups(shown, recentKeys)
                groups.forEach { (heading, rows) ->
                    if (groups.size > 1) {
                        // Wave22: group heading takes the
                        // section-label species (titleMedium),
                        // not labelLarge small print.
                        HouseSectionLabel(
                            heading,
                            modifier = Modifier.padding(top = Spacing.md, bottom = Spacing.xs),
                        )
                    }
                    rows.forEach { target ->
                        ReceiveAssetRow(target = target, onClick = { onSelect(target) })
                    }
                }
            }
        }
    }
}

/**
 * DU-5: the list rows take the one row grammar (spec §4.2 /
 * P4) — flat on a hairline, no tinted card boxes (the D3
 * depth language the G31d list shipped with). Icon, name,
 * "SYMBOL · Network", chevron; the row's tag and texts are
 * G31d's, unchanged.
 */
/**
 * RETEST10H VA-21: the asset/network picker is a bottom
 * sheet, not an inline expansion that pushed the QR half
 * off-screen. Rows/tags/selection are the shipped ones;
 * only the container changes. The sheet tag is the one
 * the inline panel already carried.
 */
@Composable
private fun ReceiveSelectorSheet(
    assets: List<ReceiveAsset>,
    options: List<String>,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit,
) {
    // BATCH12: the sheet carries the same local search as
    // ReceiveAssetList (batch11 capture finding: BTC/SOL sat
    // deep in a 29+ chain column with no way but scrolling).
    // Shown only when the list outgrows the sheet's first
    // screenful — a short selector stays title + rows.
    // Filtering keeps ORIGINAL indices: onSelect addresses
    // the unfiltered list at both call sites.
    var query by remember { mutableStateOf("") }
    val shownAssets = remember(assets, query) {
        assets.withIndex().filter { ReceiveAssets.matches(it.value, query) }
    }
    val shownOptions = remember(options, query) {
        val q = query.trim().lowercase()
        options.withIndex().filter {
            q.isEmpty() || it.value.lowercase().contains(q)
        }
    }
    val total = if (assets.isNotEmpty()) assets.size else options.size
    val shownCount = if (assets.isNotEmpty()) shownAssets.size else shownOptions.size
    com.bawa.wallet.ui.HouseSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth()
                // BH-012: ride the keyboard instead of jumping
                // when it opens over the sheet.
                .imePadding()
                .houseSheetPadding()
                .testTag("receive-selector-sheet"),
        ) {
            HouseSheetTitle(stringResource(R.string.common_receive))
            if (total > 8) {
                val focus = LocalFocusManager.current
                HouseSearchField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = stringResource(R.string.receive_search_assets),
                    testTag = "receive-selector-search",
                    onSearch = { focus.clearFocus() },
                )
                Spacer(Modifier.height(Spacing.sm))
            }
            if (shownCount == 0) {
                HouseStateBlock(
                    compact = true,
                    heading = stringResource(R.string.receive_no_matches),
                    detail = stringResource(R.string.receive_no_assets_match_search),
                    actionLabel = stringResource(R.string.receive_clear_search),
                    actionTestTag = "receive-selector-search-clear",
                    onAction = { query = "" },
                    modifier = Modifier.testTag("receive-selector-search-empty"),
                )
            } else {
                androidx.compose.foundation.lazy.LazyColumn(
                    modifier = Modifier.fillMaxWidth()
                        .heightIn(max = Spacing.xxl * 13),
                ) {
                    if (assets.isNotEmpty()) {
                        itemsIndexed(shownAssets) { _, indexed ->
                            ReceiveAssetRow(indexed.value) { onSelect(indexed.index) }
                        }
                    } else {
                        itemsIndexed(shownOptions) { _, indexed ->
                            HouseRow(
                                title = indexed.value,
                                titleMaxLines = Int.MAX_VALUE, // Wave20: row identity title uncapped, row grows
                                chevron = true,
                                onClick = { onSelect(indexed.index) },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(Spacing.lg))
        }
    }
}

/** Batch 2: variant tag for a receive target (Bridged/Wrapped), else null. */
private fun receiveVariantTag(target: ReceiveAsset): String? = when (target) {
    is ReceiveAsset.Evm -> com.bawa.wallet.ui.AssetFamily
        .variantTagForEvm(target.chainId, target.contract)
    is ReceiveAsset.NonEvm -> com.bawa.wallet.ui.AssetFamily
        .variantTagForNonEvm(target.kind, target.mint)
}

private fun receiveLabel(target: ReceiveAsset): String =
    "${target.symbol} · ${target.networkName}" +
        (receiveVariantTag(target)?.let { tag -> " · $tag" } ?: "")

@Composable
private fun ReceiveAssetRow(target: ReceiveAsset, onClick: () -> Unit) {
    Column(
        // DEEP-FIX (DL-252): the whole-row click merges its
        // children into one accessibility node.
        modifier = Modifier.fillMaxWidth()
            // Wave31: asset row ripple clipped to card
            // radius + paired onSurface ink.
            .clip(MaterialTheme.shapes.medium)
            .clickable(
                interactionSource = null,
                indication = androidx.compose.material3.ripple(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                role = androidx.compose.ui.semantics.Role.Button,
            ) { onClick() }
            .semantics(mergeDescendants = true) {}
            .testTag("receive-asset-${target.key}"),
    ) {
        // Wave40: disc/chevron align first line at large font.
        Row(
            verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) androidx.compose.ui.Alignment.Top else androidx.compose.ui.Alignment.CenterVertically,
            modifier = Modifier.heightIn(min = SizeTokens.RowMinHeight).padding(vertical = Spacing.sm),
        ) {
            when (target) {
                is ReceiveAsset.Evm -> TokenIconWithBadge(
                    target.symbol, target.chainId, target.contract, iconSize = SizeTokens.TokenDisc,
                    dexImageUrl = target.iconUrl,
                )
                is ReceiveAsset.NonEvm -> when (target.kind) {
                    "BTC" -> TokenIcon(target.symbol, -1L, null, iconSize = SizeTokens.TokenDisc)
                    "SOL" -> TokenIcon(target.symbol, -2L, null, iconSize = SizeTokens.TokenDisc)
                    // R1: the eight Cosmos chains icon under
                    // their own sentinels (Muted initials via
                    // ChainColors' fallback), never the SPL tile.
                    "ATOM", "OSMO", "TIA", "INJ", "SEI", "RUNE", "CACAO", "NOBLE" ->
                        TokenIcon(target.symbol, com.bawa.wallet.nonevm.CosmosChains.chainIdFor(target.kind), null, iconSize = SizeTokens.TokenDisc)
                    // R2/R3: TON and Tron icon under their own
                    // sentinels, never the SPL tile.
                    "TON" ->
                        TokenIcon(target.symbol, com.bawa.wallet.nonevm.TonChains.chainIdFor(target.kind), null, iconSize = SizeTokens.TokenDisc)
                    "TRX" ->
                        TokenIcon(target.symbol, com.bawa.wallet.nonevm.TronChains.chainIdFor(target.kind), null, iconSize = SizeTokens.TokenDisc)
                    // R4/R5: Sui and Aptos icon under their own
                    // sentinels, never the SPL tile.
                    "SUI" ->
                        TokenIcon(target.symbol, com.bawa.wallet.nonevm.SuiChains.chainIdFor(target.kind), null, iconSize = SizeTokens.TokenDisc)
                    "APT" ->
                        TokenIcon(target.symbol, com.bawa.wallet.nonevm.AptosChains.chainIdFor(target.kind), null, iconSize = SizeTokens.TokenDisc)
                    // R6: the six singles icon under their own
                    // sentinels, never the SPL tile.
                    "XRP", "NEAR", "XLM", "ALGO", "DOT", "ADA" ->
                        TokenIcon(target.symbol, com.bawa.wallet.nonevm.SinglesChains.chainIdFor(target.kind), null, iconSize = SizeTokens.TokenDisc)
                    else -> TokenIconWithBadge(target.symbol, -3L, target.mint, iconSize = SizeTokens.TokenDisc)
                }
            }
            Spacer(Modifier.size(Spacing.md))
            Column(modifier = Modifier.weight(1f)) {
                Text(target.name, color = MaterialTheme.colorScheme.onSurface, /* Wave25: identity explicit full ink */ style = MaterialTheme.typography.titleMedium, /* Wave40: asset name identity uncapped */ maxLines = Int.MAX_VALUE)
                com.bawa.wallet.ui.MoneyScreensPolicy.receiveRowSubtitle(
                    target.name, target.symbol, target.networkName,
                )?.let { base ->
                    val subtitle = base +
                        (receiveVariantTag(target)?.let { tag -> " · $tag" } ?: "")
                    // Wave14: symbol/network identity
                    // full ink body strength.
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        // Wave40: asset subtitle identity uncapped.
                        maxLines = Int.MAX_VALUE,
                    )
                }
            }
            androidx.compose.material3.Icon(
                AppIcons.ChevronRightOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(SizeTokens.GlyphSmall),
            )
        }
        androidx.compose.material3.HorizontalDivider(
                // Wave34: divider thickness house hairline.
                thickness = Spacing.hairline,
            modifier = Modifier.padding(start = SizeTokens.TokenDisc + Spacing.md),
            color = MaterialTheme.colorScheme.outlineVariant,
        )
    }
}

/**
 * G15 (GPT-03 §4): the Receive screen's content, extracted so
 * the layout is harness-testable without a wallet. Hardening
 * over the S3/U5 screen:
 * - a persistent, non-dismissible network-warning banner
 *   naming the asset + network and the same-address fact;
 * - the QR at 256 dp (GPT-03's recommendation; the audit's
 *   §3.16 resolution) over QrCode's EC level M encoding;
 * - the grouped-chunk [AddressBlock] instead of the shortened
 *   copy pill, plus a one-tap Copy button;
 * - request-mode discipline: while the amount field is
 *   non-blank the screen is building a payment request — every
 *   edit removes the old QR immediately, a new QR is encoded
 *   only after 300 ms of stable input AND only when the amount
 *   parses exactly, and an invalid amount shows NO QR (never a
 *   silent fall-back to the bare-address QR mid-edit);
 * - share text carries network/asset context (and, for a valid
 *   request, the amount + payload URI) — never the bare
 *   address alone.
 *
 * DU-5 (spec §5.5) re-laid this surface out, behaviour
 * untouched: the QR card is the hero (network chip top-left,
 * QR, grouped address inside the card), the warning is the
 * strip under the card and the only statement of the
 * same-address/encoding facts (the footer sentence that
 * repeated them is deleted), the amount field folds behind
 * "Set amount", and Share is the one filled primary.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReceiveContent(
    address: String?,
    chain: Chain,
    onChainChange: (Chain) -> Unit,
    symbol: String,
    decimals: Int,
    tokenContract: String?,
    preselected: Boolean,
    onBack: () -> Unit,
    // UI2-10 (DEEP-UI #6): the account line under the title —
    // the label of the account this address belongs to, from
    // ReceiveAssets.accountLabel at the screen. Defaulted so
    // harness fixtures render the pre-UI2-10 surface unchanged;
    // null renders no line (no label is ever invented here).
    accountLabel: String? = null,
    // RECHECK F2 (R15): the chain/asset selector. Empty
    // options render nothing (harness fixtures unchanged).
    selectorOptions: List<String> = emptyList(),
    selectorAssets: List<ReceiveAsset> = emptyList(),
    selectorValue: String = "",
    onSelectorSelect: (Int) -> Unit = {},
    // RECHECK F3 (CORE-032): account + receive/change index
    // picker. Null in harness fixtures (surface unchanged).
    indexUi: ReceiveIndexUi? = null,
    showBack: Boolean = true,
) {
    val haptics = rememberHapticPerformer()
    val context = androidx.compose.ui.platform.LocalContext.current
    val expandedText = stringResource(R.string.receive_expanded)
    val collapsedText = stringResource(R.string.receive_collapsed)
    // Amount never survives an asset/network switch:
// same digits in a new token is a wrong request.
    var amountText by remember(chain.chainId, tokenContract, symbol) {
        mutableStateOf("")
    }
    // DU-5: the amount field folds behind "Set amount" —
    // presentation only; the request state below is untouched.
    var amountExpanded by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    // BH-012: tick re-arms the Copied feedback on every tap.
    var copyTick by remember { mutableStateOf(0) }
    // RECHECK F4 (DSGN-340): copy toast state.
    var toastMessage by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            kotlinx.coroutines.delay(com.bawa.wallet.ui.CopyToastPolicy.DURATION_MS)
            toastMessage = null
        }
    }
    LaunchedEffect(copyTick) {
        if (copyTick > 0) {
            copied = true
            kotlinx.coroutines.delay(
                com.bawa.wallet.ui.BatchGPolicy.COPY_FEEDBACK_MS,
            )
            copied = false
        }
    }
    // C1: no bottom CopyToast popup — it duplicated the
    // system clipboard preview and its window sat over the
    // bottom nav, eating the next tap (Phase B PB-01: Copy
    // then Send-tab tap opened the share chooser from the
    // preview underneath). The button's Copied settle +
    // system preview are the feedback.
    val amountError = if (amountText.isBlank()) {
        null
    } else if (PaymentUri.parseAmountToBaseUnits(amountText, decimals) == null) {
        stringResource(R.string.receive_amount_error_decimal_places, decimals)
    } else {
        null
    }
    val inRequestMode = amountText.isNotBlank()

    // Request-QR debounce: [stableRequest] only ever holds a
    // payload whose source text is the amount that produced it.
    // The render below accepts it only while the field still
    // holds that exact text, so an edit invalidates the QR in
    // the same composition — there is no frame in which a stale
    // request QR (or the bare-address QR) stands in for the
    // amount being typed.
    // The stable key binds the amount to the chain + asset it was
    // encoded for, so a network switch invalidates the QR too.
    val requestKey = "$amountText|${chain.chainId}|${tokenContract ?: ""}"
    var stableRequest by remember { mutableStateOf<Pair<String, String>?>(null) }
    LaunchedEffect(amountText, address, chain, tokenContract) {
        if (amountText.isBlank() || address == null) {
            stableRequest = null
            return@LaunchedEffect
        }
        if (PaymentUri.parseAmountToBaseUnits(amountText, decimals) == null) {
            stableRequest = null
            return@LaunchedEffect
        }
        kotlinx.coroutines.delay(300)
        stableRequest = requestKey to PaymentUri.buildRequestPayload(
            address, chain, tokenContract, amountText, decimals,
        )
    }
    val payload: String? = when {
        address == null -> null
        !inRequestMode -> PaymentUri.buildRequestPayload(address, chain, tokenContract, "", decimals)
        else -> stableRequest?.takeIf { it.first == requestKey }?.second
    }
    val shareText: String? = address?.let { addr ->
        if (inRequestMode && amountError == null && payload != null) {
            stringResource(R.string.receive_share_network_amount, chain.name, amountText.trim(), symbol, payload)
        } else if (!inRequestMode) {
            stringResource(R.string.receive_share_network_asset, chain.name, symbol, addr)
        } else {
            null
        }
    }

    // B1: no lavender page wash, no gradient QR frame — the
    // shipped QR (renderer/payload/size) stands on a white card
    // with a hairline edge on the neutral page ground.
    // ClickTour W2: "Set amount" sits at the scroll foot;
    // expanding it in place opened the field below the fold
    // with no visible change (tap read as dead). Scroll the
    // expanded field into view on expand.
    val receiveScrollState = rememberScrollState()
    LaunchedEffect(amountExpanded) {
        if (amountExpanded) {
            // Let the expanded field lay out first so
            // maxValue includes it.
            kotlinx.coroutines.delay(80)
            receiveScrollState.animateScrollTo(receiveScrollState.maxValue)
        }
    }
    Column(
        modifier = Modifier.fillMaxSize()
            .verticalScroll(receiveScrollState)
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
    ) {
        // QA-025: the page centres its QR card, but the
        // header takes the shared start alignment.
        HouseBigTitleHeader(
            title = stringResource(R.string.common_receive),
            onBack = if (showBack) onBack else null,
            modifier = Modifier.align(androidx.compose.ui.Alignment.Start),
            trailing = accountLabel?.let { label ->
                {
                    Text(
                        label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        // Wave43: account identity uncapped.
                        maxLines = Int.MAX_VALUE,
                        modifier = Modifier.testTag("receive-account-line"),
                    )
                }
            },
        )
        Spacer(Modifier.height(Spacing.sm))
        if (selectorOptions.isNotEmpty()) {
            // RECHECK F2 (R15): switch asset/network in
            // place — the QR, warning and share text below
            // all follow the selection in the same
            // composition (the request-key discipline above
            // already invalidates a stale amount QR on a
            // chain switch).
            Column(modifier = Modifier.fillMaxWidth().testTag("receive-asset-selector")) {
                var selectorExpanded by remember { mutableStateOf(false) }
                HouseSelectorRow(
                    // RETEST10H VA-19/21 parity: "ETH ·
                    // Ethereum" at value strength; the
                    // warning below keeps the full
                    // same-address fact verbatim.
                    title = stringResource(R.string.receive_asset),
                    value = "$symbol · ${chain.name}",
                    leading = { TokenIconWithBadge(symbol, chain.chainId, tokenContract) },
                    testTag = "receive-asset-selector-row",
                    onClick = { selectorExpanded = true },
                )
                if (selectorExpanded) {
                    ReceiveSelectorSheet(
                        assets = selectorAssets,
                        options = selectorOptions,
                        onDismiss = { selectorExpanded = false },
                        onSelect = { index ->
                            selectorExpanded = false
                            onSelectorSelect(index)
                        },
                    )
                }
            }
            Spacer(Modifier.height(Spacing.md))
        }
        if (!preselected) {
            // The picker path (the harness/dev entry) keeps its
            // network switcher above the card. Production always
            // arrives preselected from the asset list, where the
            // card's chip below is the network's face — the old
            // preselected InfoRow pair is gone with it (the chip
            // carries the network; the asset is the list row the
            // user tapped).
            HousePickerField(
                strongMenuOption = true,
                label = stringResource(R.string.receive_network),
                value = chain.name,
                options = Chain.ALL.map { it.name },
                onSelect = { onChainChange(Chain.ALL[it]) },
            )
            Spacer(Modifier.height(Spacing.md))
        }
        address?.let { addr ->
            // DU-5 (spec §5.5): the QR card is the screen's hero
            // (rung 1) — the network chip top-left, the QR, and
            // the grouped address inside the card. White in both
            // themes (U5): the QR's quiet zone is the design.
            // G15: 256 dp (§3.16 resolution of GPT-03 §4).
            // VR-4: the card gains the brand frame — the
            // 2 dp gradient border above, drawn on the card's
            // own rim, so the footprint, the 256 dp QR and the
            // account line above the card are all untouched.
            // DS-5 (MAPPING S11): the frame gains the beam —
            // one light segment travelling the border's
            // centreline on a 6 s loop (Magic UI Border Beam
            // translated by ui/BrandMotion.kt), seated
            // outside the shipped border in the chain so it
            // draws over the rim. The beam never reaches the
            // QR: its path is the card's outer rim, a full
            // padding width outside the bitmap, and the
            // renderer, payload and medallion below are
            // untouched. Under reduced motion the modifier
            // is the identity and the static frame stands
            // exactly as VR-4 shipped it.
            // B1: QR hero on the brand gradient ground; the
            // shipped QR card (renderer/payload/256dp) is
            // untouched inside it.
            // Anatomy (reference deposit): QR plain on page
            // ground, no gradient frame. QR untouched.
            Box(modifier = Modifier.fillMaxWidth()) {
            androidx.compose.material3.Surface(
                shape = MaterialTheme.shapes.large,
                color = com.bawa.wallet.ui.theme.OverlayColors.OnImage,
                // Wave29: QR card surface content ink explicit.
                contentColor = com.bawa.wallet.ui.theme.QrCardColors.Ink,
                // Makeover V: white card needs an edge on the
                // white page (light) — hairline + soft shadow.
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
                    if (selectorOptions.isEmpty()) Row(modifier = Modifier.fillMaxWidth()) {
                        ReceiveNetworkChip(
                            chain = chain,
                            // Preselected: the chip is the way
                            // back to the asset list, where a
                            // different asset/network is chosen
                            // (spec §5.5). From a token page it
                            // takes the screen's own Back.
                            onClick = null, // B3: one selector (above); chip is a label
                        )
                    }
                    // D1: spacer only with the chip row —
                    // selector path had dead space atop QR.
                    if (selectorOptions.isEmpty()) {
                        Spacer(Modifier.height(Spacing.md))
                    }
                    if (payload != null) {
                        // MK-1: the styled QR — EC-H encode with
                        // the owl centre mark (StyledQrBitmap);
                        // the card, the 256 dp size and the
                        // payload itself are unchanged.
                        // VR-4: the renderer is now StyledQr v2
                        // (rounded modules, gradient-ring
                        // medallion, per-payload square
                        // fallback) — bare and request payloads
                        // alike take it through this one call,
                        // so the payment-request QR is v2 by
                        // construction, with S3's payload and
                        // debounce discipline untouched.
                        // Makeover V: centre = selected asset
                        // logo (bundled), never the owl/remote.
                        val mark = remember(symbol, chain.chainId, tokenContract) {
                            com.bawa.wallet.ui.QrCentreMarks.bitmap(
                                context,
                                com.bawa.wallet.ui.QrCentreMarks.resolve(
                                    symbol, chain.chainId, tokenContract,
                                ),
                            )
                        }
                        var inspectOpen by remember { mutableStateOf(false) }
                        // Makeover VI: qrcode-kotlin-built QR (HouseQr).
                        BoxWithConstraints {
                            // BH-013: cap by height too —
                            // landscape keeps address/Copy/
                            // Share in reach, not QR alone.
                            val qrSize = minOf(
                                SizeTokens.QrDisplay,
                                maxWidth - Spacing.xl,
                                (androidx.compose.ui.platform
                                    .LocalConfiguration.current
                                    .screenHeightDp * 0.42f).dp,
                            )
                        com.bawa.wallet.ui.HouseQr(
                            payload = payload,
                            mark = mark,
                            contentDescription = stringResource(R.string.receive_qr_cd),
                            modifier = Modifier.size(qrSize)
                                // Wave31: no ripple over QR
                                // modules (scan-obscuring);
                                // enlarge sheet is feedback.
                                .clickable(
                                    interactionSource = null,
                                    indication = null,
                                    role = androidx.compose.ui.semantics.Role.Button,
                                    onClickLabel = stringResource(R.string.receive_enlarge_qr),
                                ) { inspectOpen = true }
                                .testTag("receive-qr-inspect"),
                        )
                        }
                        if (inspectOpen) {
                            // RECHECK F4 (DSGN-339): inspection
                            // sheet — same payload/renderer,
                            // enlarged for cross-room scanning.
                            com.bawa.wallet.ui.HouseSheet(
                                onDismissRequest = { inspectOpen = false },
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                                        .houseSheetPadding().testTag("receive-inspection-sheet"),
                                    horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        "${chain.name} · $symbol",
// Wave25: explicit full ink.
                                        color = MaterialTheme.colorScheme.onSurface,
                                                                                style = MaterialTheme.typography.titleMedium,
                                        // Wave43: enlarged identity uncapped.
                                        maxLines = Int.MAX_VALUE,
                                    )
                                    Spacer(Modifier.height(Spacing.md))
                                    androidx.compose.material3.Surface(
                                        shape = MaterialTheme.shapes.large,
                                        color = com.bawa.wallet.ui.theme.OverlayColors.OnImage,
                                        // Wave29: QR card surface content ink explicit.
                                        contentColor = com.bawa.wallet.ui.theme.QrCardColors.Ink,
                                    ) {
                                        BoxWithConstraints {
                                            val qrSize = minOf(
                                                com.bawa.wallet.ui.ReceiveInspectionPolicy
                                                    .enlargedDp(400).dp,
                                                maxWidth - Spacing.xl,
                                            )
                                            com.bawa.wallet.ui.HouseQr(
                                                payload = payload,
                                                mark = mark,
                                                contentDescription = stringResource(R.string.receive_enlarged_qr_cd),
                                                modifier = Modifier.padding(Spacing.md).size(qrSize)
                                                    .testTag("receive-qr-enlarged"),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(Spacing.md))
                                    AddressBlock(address = addr)
                                    Spacer(Modifier.height(Spacing.md))
                                    HouseSecondaryButton(
                                        label = stringResource(R.string.receive_close),
                                        modifier = Modifier.fillMaxWidth(),
                                        onClick = { inspectOpen = false },
                                    )
                                    Spacer(Modifier.height(Spacing.sm))
                                }
                            }
                        }
                    } else {
                        // Request mode without a (current) valid payload:
                        // no QR at all. An invalid amount says why; a valid
                        // amount inside its 300 ms debounce window simply
                        // leaves the slot empty until the new QR lands.
                        Box(
                            modifier = Modifier.size(SizeTokens.QrDisplay).testTag("receive-qr-placeholder"),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (amountError != null) {
                                Text(stringResource(R.string.receive_enter_a_valid_amount_to_show_the_request_qr),
                                    style = MaterialTheme.typography.bodyMedium,
                                    // The slot sits inside the white
                                    // QR card in both themes, so the
                                    // text takes a fixed dark grey —
                                    // the theme's onSurfaceVariant is
                                    // near-white in dark mode and
                                    // would vanish on the card.
                                    color = com.bawa.wallet.ui.theme.QrCardColors.Ink, // DSGN-039: theme token, value identical
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    // Wave43: valid amount disclosure uncapped.
                                    maxLines = Int.MAX_VALUE,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(Spacing.xs))
                    // G15: grouped-chunk address (tap → sheet with the full
                    // address, its QR and Copy), replacing the shortened pill.
                    AddressBlock(address = addr, onLightCard = true)
                }
            }
            }
            Spacer(Modifier.height(Spacing.md))
            // B1: Copy + Share big, side by side in thumb
            // reach under the QR (Share was buried at the
            // scroll foot). Same intents/enablement.
            ReceiveActionRow(shareEnabled = shareText != null) {
            // Anatomy loop 6: one-word Copy/Share pills
            // (reference); full labels kept for a11y.
            val copyFull = stringResource(R.string.common_copy_address)
            val shareFull = stringResource(R.string.receive_share_address_full)
            HousePrimaryButton(
                label = copyFull,
                modifier = Modifier.weight(1f)
                    .semantics { contentDescription = copyFull },
                testTag = "receive-copy",
                content = {
                // DS-4 (X4): the copy settle — both labels stay
                // mounted and crossfade, so the flip moves nothing.
                    SettleButtonContent(
                        settled = copied,
                        idle = {
                            Row(verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) androidx.compose.ui.Alignment.Top else androidx.compose.ui.Alignment.CenterVertically) { // Wave40: settle glyph/verb align
                                androidx.compose.material3.Icon(
                                    AppIcons.CopyOutline, contentDescription = null, // the external model audit: button semantics carry copyFull
                                    tint = MaterialTheme.colorScheme.onPrimary, // Wave26: settle glyph explicit ink
                                    modifier = Modifier.size(SizeTokens.GlyphSmall),
                                )
                                Spacer(Modifier.size(Spacing.sm))
                                Text(stringResource(R.string.receive_copy), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimary, /* Wave40: settle verb uncapped */ maxLines = Int.MAX_VALUE) // Wave26: settle verb explicit ink // Wave25: settle verb titleMedium
                            }
                        },
                        done = { Text(stringResource(R.string.common_copied), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimary, /* Wave40: settle verb uncapped */ maxLines = Int.MAX_VALUE) }, // Wave26: settle verb explicit ink // Wave25: settle verb titleMedium
                    )
                },
                onClick = {
                    com.bawa.wallet.ui.ClipboardGuard.copyPublic(context, "address", addr)
                    copyTick++
                    toastMessage = com.bawa.wallet.ui.CopyToastPolicy.messageFor("address")
                    haptics.perform(Haptics.Action.COPY)
                },
            )
            HouseSecondaryButton(
                label = shareFull,
                enabled = shareText != null,
                modifier = Modifier.weight(1f)
                    .semantics { contentDescription = shareFull },
                testTag = "receive-share",
                content = {
                    Row(verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) androidx.compose.ui.Alignment.Top else androidx.compose.ui.Alignment.CenterVertically) { // Wave40: settle glyph/verb align
                        androidx.compose.material3.Icon(
                            AppIcons.ShareOutline, contentDescription = null, // the external model audit: button semantics carry shareFull
                            tint = MaterialTheme.colorScheme.onSecondaryContainer, // Wave26: settle glyph explicit ink
                            modifier = Modifier.size(SizeTokens.GlyphSmall),
                        )
                        Spacer(Modifier.size(Spacing.sm))
                        Text(stringResource(R.string.receive_share_address), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSecondaryContainer, /* Wave40: settle verb uncapped */ maxLines = Int.MAX_VALUE) // Wave26: settle verb explicit ink // Wave25: settle verb titleMedium
                    }
                },
                onClick = {
                    val text = shareText ?: return@HouseSecondaryButton
                    val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(android.content.Intent.EXTRA_TEXT, text)
                    }
                    context.startActivity(
                        android.content.Intent.createChooser(intent, shareFull),
                    )
                },
            )
            }
            // RECHECK F2 (R13): copy the EIP-681 payment
            // link (the QR payload as text — chain, asset
            // and, in request mode, the amount). Disabled
            // exactly when no valid payload exists, so a
            // malformed amount can never produce a link.
            Spacer(Modifier.height(Spacing.sm))
            var linkCopied by remember { mutableStateOf(false) }
            var linkCopyTick by remember { mutableStateOf(0) }
            LaunchedEffect(linkCopyTick) {
                if (linkCopyTick > 0) {
                    linkCopied = true
                    kotlinx.coroutines.delay(com.bawa.wallet.ui.theme.MotionTokens.SettleMs)
                    linkCopied = false
                }
            }
            // Anatomy loop 3: payment link is a quiet
            // text door under Copy/Share, not a third
            // full-width slab. Same payload/guard/tag.
            HouseTextButton(
                label = if (linkCopied) stringResource(R.string.common_copied)
                    else stringResource(R.string.receive_copy_payment_link),
                enabled = payload != null,
                modifier = Modifier.fillMaxWidth(),
                pill = true,
                testTag = "receive-copy-payment-link",
                onClick = {
                    val link = payload ?: return@HouseTextButton
                    com.bawa.wallet.ui.ClipboardGuard.copyPublic(context, "payment link", link)
                    haptics.perform(Haptics.Action.COPY)
                    linkCopyTick++
                    toastMessage = com.bawa.wallet.ui.CopyToastPolicy.messageFor("payment link")
                },
            )
        }
        if (address == null) {
            // R2 (gap #4): no address is a state, not a
            // blank card slot above a warning about a QR
            // that does not exist.
            HouseStateBlock(
                compact = true,
                heading = stringResource(R.string.receive_no_address_yet),
                detail = stringResource(R.string.receive_unlock_to_show_address),
                modifier = Modifier.testTag("receive-no-address"),
            )
        }
        Spacer(Modifier.height(Spacing.md))
        // G15: the network-warning banner — persistent and
        // non-dismissible, now the strip directly under the QR
        // card (spec §5.5). The copy names the asset + network
        // and the same-address-on-every-EVM-network fact; no
        // chain count is hardcoded (custom networks make any
        // count dynamic). The text is pinned as one string
        // (G15 asserts its same-address sentence), so the strip
        // carries it whole — with one word changed: the QR it
        // points at is above the strip now, not below. This
        // strip is the ONLY statement of the same-address /
        // QR-encoding facts on the screen: the footer sentence
        // that repeated them (both variants) is deleted —
        // DU-5's one-instance fix (spec §5.5, §7).
        if (address != null) WarningCallout(
            text = stringResource(R.string.receive_network_warning, symbol, chain.name),
            level = ScreenLevel.CAUTION,
            modifier = Modifier.testTag("receive-network-warning"),
        )
        Spacer(Modifier.height(Spacing.sm))
        // DU-5: the amount field folds behind "Set amount"
        // (expands in place). The fold hides only the field —
        // a live request stays visible in the row's label and
        // in the QR slot, and the S3/G15 request discipline
        // (every edit invalidates, 300 ms stable-input
        // debounce, invalid amount shows NO QR) is untouched.
        Row(
            verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) androidx.compose.ui.Alignment.Top else androidx.compose.ui.Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
                // Wave31: amount fold ripple clipped to
                // card radius + paired onSurface ink.
                .clip(MaterialTheme.shapes.medium)
                .clickable(
                    interactionSource = null,
                    indication = androidx.compose.material3.ripple(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    role = androidx.compose.ui.semantics.Role.Button,
                ) {
                    amountExpanded = !amountExpanded
                }
                .semantics(mergeDescendants = true) {
                    stateDescription =
                        if (amountExpanded) expandedText else collapsedText
                }
                .testTag("receive-set-amount") // Wave40: fold label/chevron align
                .heightIn(min = SizeTokens.TouchTarget)
                .padding(vertical = Spacing.md),
        ) {
            Text(
                if (amountText.isBlank()) {
                    stringResource(R.string.receive_set_amount)
                } else {
                    stringResource(R.string.receive_amount_value, amountText.trim(), symbol)
                },
// Wave25: explicit full ink.
                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodyMedium,
                // Wave40: fold label identity uncapped.
                maxLines = Int.MAX_VALUE,
                                modifier = Modifier.weight(1f).padding(end = Spacing.sm),
            )
            androidx.compose.material3.Icon(
                if (amountExpanded) {
                    AppIcons.ChevronUpOutline
                } else {
                    AppIcons.ChevronDownOutline
                },
                contentDescription = null, // D5: state spoken
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        if (amountExpanded) {
            // S3: optional amount — empty means the bare address QR.
            // Non-blank means request mode (see the class doc).
            // DS-3 (X6): the amount error moves into the
            // field's supporting slot — its testTag moves
            // with it (errorTextModifier), and the slot is
            // reserved so the QR below no longer jumps when
            // the error lands. The string is unchanged.
            HouseField(
                value = amountText,
                onValueChange = { amountText = it },
                label = stringResource(R.string.receive_amount_in_symbol_optional, symbol),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                error = amountError,
                errorTextModifier = Modifier.fillMaxWidth().testTag("receive-amount-error"),
                reserveSupportingSlot = true,
                modifier = Modifier.fillMaxWidth().testTag("receive-amount"),
            )
        }
        if (indexUi != null) {
            // RECHECK F3 (CORE-032): folded like "Set amount" —
            // the row names the standing selection when it
            // deviates from the account's own address, and the
            // pickers + warning live one tap away. Title-only:
            // no subtitle on the folded row.
            var indexExpanded by remember { mutableStateOf(false) }
            Row(
                verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) androidx.compose.ui.Alignment.Top else androidx.compose.ui.Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
                    // Wave31: index fold ripple clipped to
                    // card radius + paired onSurface ink.
                    .clip(MaterialTheme.shapes.medium)
                    .clickable(
                        interactionSource = null,
                        indication = androidx.compose.material3.ripple(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        role = androidx.compose.ui.semantics.Role.Button,
                    ) {
                        indexExpanded = !indexExpanded
                    }
                    .semantics(mergeDescendants = true) {
                        stateDescription =
                            if (indexExpanded) expandedText else collapsedText
                    }
                    .testTag("receive-index-toggle") // Wave40: fold label/chevron align
                    .heightIn(min = SizeTokens.TouchTarget)
                    .padding(vertical = Spacing.md),
            ) {
                Text(
                    if (indexUi.isDefault) {
                        stringResource(R.string.receive_which_address)
                    } else {
                        stringResource(R.string.receive_which_address_value, indexUi.indexValue)
                    },
// Wave25: explicit full ink.
                    color = MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.bodyMedium,
                    // Wave40: fold label identity uncapped.
                maxLines = Int.MAX_VALUE,
                                modifier = Modifier.weight(1f).padding(end = Spacing.sm),
                )
                androidx.compose.material3.Icon(
                    if (indexExpanded) AppIcons.ChevronUpOutline else AppIcons.ChevronDownOutline,
                    contentDescription = null, // D5: state spoken
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (indexExpanded) {
                if (indexUi.accountOptions.size > 1) {
                    Box(modifier = Modifier.fillMaxWidth().testTag("receive-account-picker")) {
                        HousePickerField(
                            strongMenuOption = true,
                            label = stringResource(R.string.receive_account),
                            value = indexUi.accountValue,
                            options = indexUi.accountOptions,
                            onSelect = indexUi.onAccountSelect,
                        )
                    }
                    Spacer(Modifier.height(Spacing.sm))
                }
                Box(modifier = Modifier.fillMaxWidth().testTag("receive-index-picker")) {
                    HousePickerField(
                        strongMenuOption = true,
                        label = stringResource(R.string.receive_address),
                        value = indexUi.indexValue,
                        options = com.bawa.wallet.ui.ReceiveIndexPolicy.options(),
                        onSelect = indexUi.onIndexSelect,
                    )
                }
                Spacer(Modifier.height(Spacing.xs))
                // Wave14: derivation path identity,
                // mono full ink.
                Text(
                    indexUi.indexPath,
                    style = MaterialTheme.typography.bodyMedium.asMono(),
                    color = MaterialTheme.colorScheme.onSurface,
                    // Wave43: derivation path identity uncapped.
                    maxLines = Int.MAX_VALUE,
                    modifier = Modifier.fillMaxWidth().testTag("receive-index-path"),
                )
            }
            if (indexUi.indexWarning != null) {
                Spacer(Modifier.height(Spacing.sm))
                WarningCallout(
                    text = indexUi.indexWarning,
                    level = ScreenLevel.CAUTION,
                    modifier = Modifier.testTag("receive-index-warning"),
                )
            }
            Spacer(Modifier.height(Spacing.md))
        }
        Spacer(Modifier.height(Spacing.xxl))
    }
}

/** Keep the two pills equal, including during the Copy → Copied crossfade. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReceiveActionRow(shareEnabled: Boolean, content: @Composable FlowRowScope.() -> Unit) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val copy = stringResource(R.string.receive_copy)
    val copied = stringResource(R.string.common_copied)
    val share = stringResource(if (shareEnabled) R.string.receive_share_address else R.string.receive_share_address_full)
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val icon = with(density) { (SizeTokens.GlyphSmall + Spacing.sm).roundToPx() }
        val available = with(density) { ((maxWidth - Spacing.sm) / 2 - Spacing.xl * 2).roundToPx() }
        val needed = maxOf(
            measurer.measure(copy, style).size.width + icon,
            measurer.measure(copied, style).size.width,
            if (shareEnabled) measurer.measure(share, style).size.width + icon
            else measurer.measure(share, MaterialTheme.typography.titleMedium).size.width,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            maxItemsInEachRow = if (needed <= available) 2 else 1,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            content = content,
        )
    }
}

/**
 * DU-5: the network chip on the QR card — the chain's own
 * bundled logo + name at the card's top-left (spec §5.5).
 * Preselected, it is tappable back to the asset list (where
 * a different asset/network is chosen); on the picker path
 * it is a plain label — the picker above the card is that
 * path's switcher. Custom networks have no bundled logo:
 * TokenIcon's initials avatar stands in, as on every row —
 * no mark is invented.
 *
 * VR-4 (visual redesign spec section 3.4): the chip takes
 * the chain's colour, in three tiers, all from VR-1's
 * measured tokens. Where the accent fill has an approved
 * on-accent pairing (ChainColors.onAccentFor), the chip is
 * filled with the accent and its name rides in that colour.
 * Where no on-accent pairing clears the floor — the
 * Optimism and Avalanche reds, per VR-1's record — the chip
 * is a tint instead: the accent at TintAlpha with the name
 * in the accent's text variant, never text on the raw red.
 * Where the accent has no text form at all (Scroll, fill-
 * only by spec decision) or the chain is unknown, the chip
 * keeps the shipped neutral form. The card is white in both
 * themes, so the tint tier reads the LIGHT text variant in
 * both themes — VR-1 computed it against the tint composite
 * over the white raised ground, which is this chip's exact
 * pairing. The mark and the words never change; only the
 * fill and the name's colour do.
 */
@Composable
private fun ReceiveNetworkChip(chain: Chain, onClick: (() -> Unit)?) {
    val accent = ChainColors.forChain(chain.chainId)
    val onAccent = ChainColors.onAccentFor(chain.chainId)
    val tintText = ChainColors.textFor(chain.chainId, darkTheme = false)
    val fill: androidx.compose.ui.graphics.Color
    val content: androidx.compose.ui.graphics.Color
    when {
        onAccent != null -> {
            fill = accent
            content = onAccent
        }
        tintText != null -> {
            fill = accent.copy(alpha = ChainColors.TintAlpha)
            content = tintText
        }
        else -> {
            fill = MaterialTheme.colorScheme.surfaceVariant
            // Wave21: chain identity full ink, not grey.
            content = MaterialTheme.colorScheme.onSurface
        }
    }
    var modifier = Modifier.testTag("receive-network-chip") // Wave40: chip disc/chevron align
    if (onClick != null) {
        // Wave30: ripple clipped to chip + paired
        // content ink (accent/tint/neutral tier).
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(
                interactionSource = null,
                indication = androidx.compose.material3.ripple(
                    color = content,
                ),
                role = androidx.compose.ui.semantics.Role.Button,
            ) { onClick() }
            // BH-S21: chain name + chevron one node.
            .semantics(mergeDescendants = true) {}
            .heightIn(min = SizeTokens.TouchTarget)
    }
    androidx.compose.material3.Surface(
        shape = MaterialTheme.shapes.small,
        color = fill,
        // Wave29: network chip surface content ink explicit.
        contentColor = content,
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) androidx.compose.ui.Alignment.Top else androidx.compose.ui.Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.xs),
        ) {
            TokenIcon(chain.nativeSymbol, chain.chainId, null, iconSize = SizeTokens.GlyphSmall)
            Spacer(Modifier.size(Spacing.sm))
            Text(
                chain.name,
                // Wave23: network identity bodyMedium.
                style = MaterialTheme.typography.bodyMedium,
                color = content,
                // Wave40: chain name identity uncapped.
                maxLines = Int.MAX_VALUE,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (onClick != null) {
                Spacer(Modifier.size(Spacing.xs))
                androidx.compose.material3.Icon(
                    AppIcons.ChevronRightOutline,
                    // BH-S22: merged chip name is the label.
                    contentDescription = null,
                    tint = content,
                    modifier = Modifier.size(SizeTokens.GlyphSmall),
                )
            }
        }
    }
}


/** Renders the QR module matrix (with a quiet zone) into a Bitmap. */
// MK-1: the plain qrBitmap that used to live here is gone —
// the receive QR is drawn by ui/StyledQrBitmap (EC-H + the owl
// centre mark), which keeps this geometry (2-cell quiet zone,
// 12 px cells). The AddressBlock sheet keeps its own plain
// renderer in AddressBlock.kt.

/**
 * ICON-QR unified Receive (Bawa: non-EVM Receive "looks
 * differently... has to look unified for all"): the non-EVM
 * families render the SAME anatomy as EVM ReceiveContent —
 * header, asset selector, white QR card (animated HouseQr,
 * centred logo), grouped address inside the card, Copy/Share
 * row, payment-link door, warning strip. Chain necessities
 * (memo/tag, shielded, Lightning) live in the warning copy,
 * same design language. The token-detail page keeps its own
 * balance/actions; Receive itself is one screen species.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NonEvmReceiveContent(
    item: WalletViewModel.NonEvmUi,
    onBack: () -> Unit,
    showBack: Boolean = true,
    accountLabel: String? = null,
    selectorAssets: List<ReceiveAsset> = emptyList(),
    onSelectorSelect: (Int) -> Unit = {},
) {
    val haptics = rememberHapticPerformer()
    val context = androidx.compose.ui.platform.LocalContext.current
    var copied by remember { mutableStateOf(false) }
    // BH-012: tick re-arms the Copied feedback on every tap.
    var copyTick by remember { mutableStateOf(0) }
    var toastMessage by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            kotlinx.coroutines.delay(com.bawa.wallet.ui.CopyToastPolicy.DURATION_MS)
            toastMessage = null
        }
    }
    LaunchedEffect(copyTick) {
        if (copyTick > 0) {
            copied = true
            kotlinx.coroutines.delay(
                com.bawa.wallet.ui.BatchGPolicy.COPY_FEEDBACK_MS,
            )
            copied = false
        }
    }
    // C1: no bottom CopyToast popup — it duplicated the
    // system clipboard preview and its window sat over the
    // bottom nav, eating the next tap (Phase B PB-01: Copy
    // then Send-tab tap opened the share chooser from the
    // preview underneath). The button's Copied settle +
    // system preview are the feedback.
    val networkName = if (item.kind == "SPL") "Solana" else item.name
    val payload = if (item.kind in com.bawa.wallet.qr.PaymentLinks.UTXO_KINDS) {
        com.bawa.wallet.qr.PaymentLinks.build(item.kind, item.address) ?: item.address
    } else {
        item.address
    }
    val paymentLink = com.bawa.wallet.qr.PaymentLinks.build(item.kind, item.address)
    Column(
        modifier = Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm)
            .testTag("receive-nonevm-unified"),
        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
    ) {
        HouseBigTitleHeader(
            title = stringResource(R.string.common_receive),
            onBack = if (showBack) onBack else null,
            modifier = Modifier.align(androidx.compose.ui.Alignment.Start),
            trailing = accountLabel?.let { label ->
                {
                    Text(
                        label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        // Wave43: account identity uncapped.
                        maxLines = Int.MAX_VALUE,
                        modifier = Modifier.testTag("receive-account-line"),
                    )
                }
            },
        )
        Spacer(Modifier.height(Spacing.sm))
        if (selectorAssets.isNotEmpty()) {
            Column(modifier = Modifier.fillMaxWidth().testTag("receive-asset-selector")) {
                var selectorExpanded by remember { mutableStateOf(false) }
                HouseSelectorRow(
                    title = stringResource(R.string.receive_asset),
                    value = "${item.symbol} · $networkName",
                    leading = {
                        TokenIconWithBadge(
                            item.symbol, nonEvmChainKey(item.kind), item.mint,
                        )
                    },
                    testTag = "receive-asset-selector-row",
                    onClick = { selectorExpanded = true },
                )
                if (selectorExpanded) {
                    ReceiveSelectorSheet(
                        assets = selectorAssets,
                        options = emptyList(),
                        onDismiss = { selectorExpanded = false },
                        onSelect = { index ->
                            selectorExpanded = false
                            onSelectorSelect(index)
                        },
                    )
                }
            }
            Spacer(Modifier.height(Spacing.md))
        }
        androidx.compose.material3.Surface(
            shape = MaterialTheme.shapes.large,
            color = com.bawa.wallet.ui.theme.OverlayColors.OnImage,
            // Wave29: QR card surface content ink explicit.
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
                    payload = payload,
                    symbol = item.symbol,
                    chainKey = nonEvmChainKey(item.kind),
                    contract = item.mint,
                )
                Spacer(Modifier.height(Spacing.xs))
                AddressBlock(address = item.address, onLightCard = true)
            }
        }
        Spacer(Modifier.height(Spacing.md))
        ReceiveActionRow(shareEnabled = true) {
            val copyFull = stringResource(R.string.common_copy_address)
            val shareFull = stringResource(R.string.receive_share_address_full)
            // Batch9 finisher: hoisted — stringResource is
            // @Composable and cannot run inside onClick.
            val shareText = stringResource(
                R.string.receive_share_network_asset,
                networkName, item.symbol, item.address,
            )
            HousePrimaryButton(
                label = copyFull,
                modifier = Modifier.weight(1f)
                    .semantics { contentDescription = copyFull },
                testTag = "receive-copy",
                content = {
                    SettleButtonContent(
                        settled = copied,
                        idle = {
                            Row(verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) androidx.compose.ui.Alignment.Top else androidx.compose.ui.Alignment.CenterVertically) { // Wave40: settle glyph/verb align
                                androidx.compose.material3.Icon(
                                    AppIcons.CopyOutline, contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary, // Wave26: settle glyph explicit ink
                                    modifier = Modifier.size(SizeTokens.GlyphSmall),
                                )
                                Spacer(Modifier.size(Spacing.sm))
                                Text(stringResource(R.string.receive_copy), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimary, /* Wave40: settle verb uncapped */ maxLines = Int.MAX_VALUE) // Wave26: settle verb explicit ink // Wave25: settle verb titleMedium
                            }
                        },
                        done = { Text(stringResource(R.string.common_copied), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimary, /* Wave40: settle verb uncapped */ maxLines = Int.MAX_VALUE) }, // Wave26: settle verb explicit ink // Wave25: settle verb titleMedium
                    )
                },
                onClick = {
                    com.bawa.wallet.ui.ClipboardGuard.copyPublic(
                        context, "address", item.address,
                    )
                    copyTick++
                    toastMessage = com.bawa.wallet.ui.CopyToastPolicy.messageFor("address")
                    haptics.perform(Haptics.Action.COPY)
                },
            )
            HouseSecondaryButton(
                label = shareFull,
                modifier = Modifier.weight(1f)
                    .semantics { contentDescription = shareFull },
                testTag = "receive-share",
                content = {
                    Row(verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) androidx.compose.ui.Alignment.Top else androidx.compose.ui.Alignment.CenterVertically) { // Wave40: settle glyph/verb align
                        androidx.compose.material3.Icon(
                            AppIcons.ShareOutline, contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer, // Wave26: settle glyph explicit ink
                            modifier = Modifier.size(SizeTokens.GlyphSmall),
                        )
                        Spacer(Modifier.size(Spacing.sm))
                        Text(stringResource(R.string.receive_share_address), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSecondaryContainer, /* Wave40: settle verb uncapped */ maxLines = Int.MAX_VALUE) // Wave26: settle verb explicit ink // Wave25: settle verb titleMedium
                    }
                },
                onClick = {
                    val intent = android.content.Intent(
                        android.content.Intent.ACTION_SEND,
                    ).apply {
                        type = "text/plain"
                        putExtra(
                            android.content.Intent.EXTRA_TEXT,
                            shareText,
                        )
                    }
                    context.startActivity(
                        android.content.Intent.createChooser(intent, shareFull),
                    )
                },
            )
        }
        if (paymentLink != null) {
            Spacer(Modifier.height(Spacing.sm))
            var linkCopied by remember { mutableStateOf(false) }
            var linkCopyTick by remember { mutableStateOf(0) }
            LaunchedEffect(linkCopyTick) {
                if (linkCopyTick > 0) {
                    linkCopied = true
                    kotlinx.coroutines.delay(com.bawa.wallet.ui.theme.MotionTokens.SettleMs)
                    linkCopied = false
                }
            }
            HouseTextButton(
                label = if (linkCopied) stringResource(R.string.common_copied)
                    else stringResource(R.string.receive_copy_payment_link),
                modifier = Modifier.fillMaxWidth(),
                pill = true,
                testTag = "receive-copy-payment-link",
                onClick = {
                    com.bawa.wallet.ui.ClipboardGuard.copyPublic(
                        context, "payment link", paymentLink,
                    )
                    haptics.perform(Haptics.Action.COPY)
                    linkCopyTick++
                    toastMessage =
                        com.bawa.wallet.ui.CopyToastPolicy.messageFor("payment link")
                },
            )
        }
        Spacer(Modifier.height(Spacing.md))
        WarningCallout(
            text = nonEvmReceiveWarning(item),
            level = ScreenLevel.CAUTION,
            modifier = Modifier.testTag("receive-network-warning"),
        )
        Spacer(Modifier.height(Spacing.xxl))
    }
}
