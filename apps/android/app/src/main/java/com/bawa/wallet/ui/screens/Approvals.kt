package com.bawa.wallet.ui.screens

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.bawa.wallet.R
import com.bawa.wallet.ui.HouseSheet
import com.bawa.wallet.ui.houseSheetPadding

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.bawa.wallet.approvals.ApprovalEntry
import com.bawa.wallet.approvals.ApprovalsService
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.send.TxIntent
import com.bawa.wallet.ui.ApprovalsPolicy
import com.bawa.wallet.ui.WalletViewModel
import com.bawa.wallet.ui.formatTokenAmount
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.bawa.wallet.ui.theme.Spacing
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.asFigures

/**
 * Approvals manager (B23, completed BUGFIX B1): see every live
 * approval a spender holds — ERC-20 allowances (tracked and
 * untracked tokens) and ERC-721/1155 collectibles operators —
 * and revoke with one confirmed transaction through the normal
 * send pipeline.
 */
@Composable
fun ApprovalsScreen(vm: WalletViewModel, onBack: () -> Unit) {
    val app = vm.services()
    // SA-01: revoke outcome lines are built in a coroutine.
    val context = androidx.compose.ui.platform.LocalContext.current
    val account by vm.address.collectAsState()
    // G31: in watch mode the scan stays browsable (it is a
    // read) but a revoke can never sign — the banner says so
    // up front, and the funnel refuses if one is attempted.
    val watching by vm.watchAccount.collectAsState()
    val scope = rememberCoroutineScope()
    var chain by remember { mutableStateOf(Chain.ETHEREUM) }
    var entries by remember { mutableStateOf<List<ApprovalEntry>>(emptyList()) }
    // AUD-009: tokens whose scan could not be completed — a
    // non-empty list makes the scan partial and the screen
    // says so; the all-clear empty state is only for a
    // complete scan.
    var failedTokens by remember { mutableStateOf<List<String>>(emptyList()) }
    // JOB5-WAVE1A (F-02): whether the last scan's discovery
    // window truncated (the chain outgrew the last 2,000,000
    // blocks) — the screen states the bound instead of letting
    // the results read as the chain's whole history.
    var windowTruncated by remember { mutableStateOf(false) }
    // BUGFIX B1: the chain-wide discovery leg's completeness.
    var discoveryFailed by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    // JOB5-WAVE2H (F-03): the last scan's own failure — the
    // scan never completed, so its list is not the chain's
    // picture; the banner states it and a rescan recovers.
    var scanError by remember { mutableStateOf<String?>(null) }
    // JOB5-WAVE2H (F-02): entries whose revoke has broadcast
    // but not yet resolved — they stay in the list, marked,
    // until confirmation settles them (ApprovalsPolicy).
    var revokingEntries by remember {
        mutableStateOf<Set<ApprovalEntry>>(emptySet())
    }
    var confirming by remember { mutableStateOf<ApprovalEntry?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    // AUD-100 (UI2-2): the revoke is prepared when it is
    // ASKED for, not when it is confirmed — the prepared
    // intent is held here, its fee is what the confirm row
    // shows, and Confirm executes exactly this intent, so
    // the figure the user saw is the figure of the
    // transaction that gets signed (the AUD-013 property,
    // held literally). A failed preparation leaves an error
    // in the row and no intent to confirm with.
    var preparedIntent by remember { mutableStateOf<TxIntent?>(null) }
    var revokeFeeText by remember { mutableStateOf<String?>(null) }
    var revokePreparing by remember { mutableStateOf(false) }
    var revokePrepareError by remember { mutableStateOf<String?>(null) }

    fun clearRevokePrepare() {
        preparedIntent = null
        revokeFeeText = null
        revokePreparing = false
        revokePrepareError = null
    }

    suspend fun prepareRevoke(entry: ApprovalEntry) {
        revokePreparing = true
        revokePrepareError = null
        revokeFeeText = null
        preparedIntent = null
        try {
            val owner = account ?: throw IllegalStateException("Wallet locked.")
            val data = com.bawa.wallet.chains.Hex.hexToBytes(
                ApprovalsService.revokeCalldata(entry),
            )
            val intent = app.sendService.prepare(
                chain, owner, entry.tokenContract, java.math.BigInteger.ZERO, data,
            )
            // Publish only if this entry is still the one
            // being confirmed — a cancel, a chain switch or a
            // newer ask discards the result.
            if (confirming == entry) {
                preparedIntent = intent
                revokeFeeText = replacementFeeText(
                    intent.gasLimit, intent.maxFeePerGas, intent.l1FeeOrZero,
                    chain.nativeDecimals, chain.nativeSymbol,
                )
            }
        } catch (e: CancellationException) {
            // JOB5-WAVE2H (F-05): cancellation is the
            // lifecycle signal, not a preparation failure.
            throw e
        } catch (e: Exception) {
            if (confirming == entry) {
                // QA-002 (same family): classified presentation.
                revokePrepareError = com.bawa.wallet.send.SendErrorPresentation.prepareLine(
                    e.message, chain.nativeSymbol,
                ).resolve(context)
            }
        } finally {
            if (confirming == entry) revokePreparing = false
        }
    }

    suspend fun rescan() {
        val owner = account ?: return
        val scannedChain = chain
        scanning = true
        scanError = null
        try {
            val tokens = app.tokenRepository.trackedTokens().filter { it.chainId == scannedChain.chainId }
            val result = app.approvalsService.scan(scannedChain, owner, tokens)
            // Race guard: a chain switch mid-scan must not
            // label this chain's approvals as the new chain's.
            if (chain.chainId != scannedChain.chainId || account != owner) return
            entries = result.entries
            failedTokens = result.failedTokens
            windowTruncated = result.windowTruncated
            discoveryFailed = result.discoveryFailed
        } catch (e: CancellationException) {
            // JOB5-WAVE2H (F-05 family): never an error state.
            throw e
        } catch (e: Exception) {
            // JOB5-WAVE2H (F-03): a scan that throws (e.g. the
            // tracked-token read, which sits outside the
            // service's own containment) lands in a visible
            // error state instead of escaping the effect /
            // launch uncaught.
            if (chain.chainId == scannedChain.chainId) {
                scanError = ApprovalsPolicy.scanErrorNotice(scannedChain.name)
            }
        } finally {
            if (chain.chainId == scannedChain.chainId) scanning = false
        }
    }

    LaunchedEffect(chain, account) { rescan() }

    ApprovalsContent(
        chain = chain,
        entries = entries,
        failedTokens = failedTokens,
        windowTruncated = windowTruncated,
        discoveryFailed = discoveryFailed,
        scanError = scanError,
        revokingEntries = revokingEntries,
        scanning = scanning,
        confirming = confirming,
        busy = busy,
        message = message,
        revokeFeeText = revokeFeeText,
        revokePreparing = revokePreparing,
        revokePrepareError = revokePrepareError,
        onChain = { chain = it; confirming = null; message = null; clearRevokePrepare() },
        onAskRevoke = { entry ->
            clearRevokePrepare()
            confirming = entry
            scope.launch { prepareRevoke(entry) }
        },
        onCancelRevoke = { confirming = null; clearRevokePrepare() },
        onRetryRevokePrepare = { entry -> scope.launch { prepareRevoke(entry) } },
        onConfirmRevoke = { entry ->
            // AUD-100: Confirm is enabled only with a prepared
            // intent (ApprovalsPolicy.revokeConfirmEnabled);
            // without one there is nothing to sign — never
            // prepare blind at confirm time.
            val intent = preparedIntent
            if (intent != null) {
                busy = true
                scope.launch {
                    try {
                        val hash = app.sendService.execute(chain, intent, vm.currentSigner())
                        vm.notePendingHash(chain.chainId, hash)
                        // JOB5-WAVE2H (F-02): broadcast is not
                        // confirmation — the entry STAYS in the
                        // list, marked revoking, until the
                        // confirmation wait below resolves it.
                        // (Pre-fix it was filtered out here, so
                        // a revoke that later failed vanished
                        // from the screen while the allowance
                        // stayed live, until a manual rescan.)
                        entries = ApprovalsPolicy.entriesAfterBroadcast(entries, entry)
                        revokingEntries = ApprovalsPolicy.revokingAfterBroadcast(revokingEntries, entry)
                        message = context.getString(R.string.approvals_revoke_sent, entry.tokenSymbol, hash)
                        confirming = null
                        clearRevokePrepare()
                        busy = false
                        val resolution = try {
                            when (
                                val outcome = app.sendService.awaitConfirmationOutcome(chain, hash)
                            ) {
                                is com.bawa.wallet.send.ConfirmationOutcome.Mined ->
                                    if (outcome.receipt.statusOk) {
                                        ApprovalsPolicy.RevokeResolution.CONFIRMED
                                    } else {
                                        ApprovalsPolicy.RevokeResolution.FAILED
                                    }
                                com.bawa.wallet.send.ConfirmationOutcome.TimedOut ->
                                    ApprovalsPolicy.RevokeResolution.STILL_PENDING
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            // An inconclusive wait proves
                            // nothing either way — the entry
                            // stays marked, never removed.
                            ApprovalsPolicy.RevokeResolution.STILL_PENDING
                        }
                        entries = ApprovalsPolicy.entriesAfterResolution(entries, entry, resolution)
                        revokingEntries = ApprovalsPolicy.revokingAfterResolution(
                            revokingEntries, entry, resolution,
                        )
                        if (resolution == ApprovalsPolicy.RevokeResolution.FAILED) {
                            // The allowance is still live and
                            // its entry is back as a plain live
                            // row above — no rescan needed.
                            message = context.getString(
                                R.string.approvals_revoke_failed, entry.tokenSymbol, hash,
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        message = com.bawa.wallet.send.SendErrorPresentation
                            .broadcastLine(e.message, chain.nativeSymbol).resolve(context)
                    } finally {
                        busy = false
                    }
                }
            }
        },
        onRescan = { scope.launch { rescan() } },
        onBack = onBack,
        watchName = watching?.name,
    )
}

@Composable
fun ApprovalsContent(
    chain: Chain,
    entries: List<ApprovalEntry>,
    // AUD-009: symbols of tokens whose scan failed; non-empty
    // renders the partial-scan notice and suppresses the
    // all-clear reading of an empty list.
    failedTokens: List<String> = emptyList(),
    // JOB5-WAVE1A (F-02): the discovery window truncated this
    // scan — the window notice renders and the all-clear
    // sentence carries its recency qualifier.
    windowTruncated: Boolean = false,
    // BUGFIX B1: chain-wide discovery incomplete — banner +
    // no all-clear reading of an empty list.
    discoveryFailed: Boolean = false,
    // JOB5-WAVE2H (F-03): the scan's own failure statement;
    // non-null renders the scan-error banner and suppresses
    // the all-clear reading of an empty list.
    scanError: String? = null,
    // JOB5-WAVE2H (F-02): entries with a broadcast revoke
    // awaiting confirmation — rendered marked, not removed.
    revokingEntries: Set<ApprovalEntry> = emptySet(),
    scanning: Boolean,
    confirming: ApprovalEntry?,
    busy: Boolean,
    message: String?,
    // AUD-100 (UI2-2): the ask-time preparation's outcome for
    // the entry being confirmed — the prepared fee figure,
    // the in-flight flag, and the failure state. Confirm
    // enables only on a figure (ApprovalsPolicy).
    revokeFeeText: String? = null,
    revokePreparing: Boolean = false,
    revokePrepareError: String? = null,
    onChain: (Chain) -> Unit,
    onAskRevoke: (ApprovalEntry) -> Unit,
    onCancelRevoke: () -> Unit,
    onRetryRevokePrepare: (ApprovalEntry) -> Unit = {},
    onConfirmRevoke: (ApprovalEntry) -> Unit,
    // UI2-2: re-run the scan in place from a partial/failed
    // state (previously recovery was leave-and-re-enter).
    onRescan: () -> Unit = {},
    onBack: () -> Unit,
    // G31: watch mode — the list stays readable; revoking is
    // explained as unavailable (and refused at the funnel).
    // Non-null carries the watched account's name.
    watchName: String? = null,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(Spacing.lg).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        HouseTopBar(
            title = stringResource(R.string.common_token_approvals),
            wrapTitle = true,
            onBack = onBack,
        )
        if (watchName != null) {
            WatchOnlyNoticeContent(watchName)
        }
        // Keep the whole verdict readable. Rescan shares the next line
        // with the warning count only if both fit at the current scale.
        HouseGroupCard {
            Text(
                when {
                    scanning -> stringResource(R.string.approvals_checking_chain, chain.name)
                    entries.isNotEmpty() ->
                        pluralStringResource(R.plurals.approvals_count_on_chain, entries.size, entries.size, chain.name)
                    failedTokens.isNotEmpty() || discoveryFailed || scanError != null ->
                        stringResource(R.string.approvals_couldnt_finish, chain.name)
                    else -> stringResource(R.string.approvals_none_on_chain, chain.name)
                },
                // VA-36: compact status line, not a headline.
// Wave25: explicit full ink.
                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() }.testTag("approvals-verdict"),
            )
            val unlimitedCount = entries.count {
                com.bawa.wallet.ui.SectionStatesPolicy.approvalIsUnbounded(
                    it.unlimited,
                    it.kind ==
                        com.bawa.wallet.approvals.ApprovalKind.ALL_COLLECTIBLES,
                )
            }
            HouseValuePair(
                leading = {
                    if (!scanning && unlimitedCount > 0) {
                        HouseStatusPill(
                            text = pluralStringResource(R.plurals.approvals_unlimited_count, unlimitedCount, unlimitedCount),
                            tone = ChipTone.FAILED,
                            wrapLabel = true,
                            modifier = Modifier.padding(top = Spacing.sm).testTag("approvals-unlimited-count"),
                        )
                    }
                },
                trailing = {
                    if (!scanning && (entries.isNotEmpty() ||
                            failedTokens.isNotEmpty() || discoveryFailed ||
                            scanError != null || windowTruncated)
                    ) {
                        // VA-07/36: a button, not orphan text.
                        HouseSecondaryButton(
                            label = stringResource(R.string.approvals_rescan),
                            testTag = "approvals-rescan",
                            onClick = onRescan,
                        )
                    }
                },
            )
        }
        // C3 item 9: one selector row instead of a 30-chip
        // scroll hunt; the sheet is searchable, check-marked
        // and opens scrolled to the selected chain.
        var chainSheetOpen by remember { mutableStateOf(false) }
        HouseGroupCard(
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                horizontal = Spacing.lg, vertical = Spacing.xs,
            ),
        ) {
            HouseRow(
                title = chain.name,
                titleMaxLines = Int.MAX_VALUE,
                subtitle = stringResource(R.string.approvals_network),
                subtitleStrong = true,
                value = chain.nativeSymbol,
                chevron = true,
                minHeight = SizeTokens.MenuNetworkRowHeight,
                verticalPadding = Spacing.sm,
                testTag = "approvals-chain-selector",
                leading = {
                    TokenIcon(
                        symbol = chain.name,
                        chainId = chain.chainId,
                        contract = null,
                        iconSize = SizeTokens.IconDisc,
                    )
                },
                onClick = { chainSheetOpen = true },
            )
        }
        if (chainSheetOpen) {
            var chainQuery by remember { mutableStateOf("") }
            val shownChains = Chain.ALL.filter {
                ApprovalsPolicy.chainMatches(
                    chainQuery, it.name, it.nativeSymbol, it.chainId,
                )
            }
            val listState = rememberLazyListState()
            LaunchedEffect(Unit) {
                val idx = shownChains.indexOfFirst {
                    it.chainId == chain.chainId
                }
                if (idx > 0) listState.scrollToItem(idx)
            }
            HouseSheet(
                onDismissRequest = { chainSheetOpen = false },
                kind = com.bawa.wallet.ui.SheetContainerPolicy
                    .SheetKind.PICKER,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .houseSheetPadding()
                        .testTag("approvals-chain-sheet"),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    HouseSheetTitle(
                        stringResource(R.string.approvals_network),
                    )
                    HouseSearchField(
                        value = chainQuery,
                        onValueChange = { chainQuery = it },
                        placeholder = stringResource(
                            R.string.settings_search_networks,
                        ),
                        testTag = "approvals-chain-search",
                    )
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxWidth()
                            .heightIn(max = SizeTokens.EmptyArt * 4),
                    ) {
                        items(shownChains, key = { it.chainId }) { c ->
                            HouseRow(
                                title = c.name,
                                titleMaxLines = Int.MAX_VALUE,
                                value = if (c.chainId == chain.chainId) {
                                    "✓"
                                } else {
                                    c.nativeSymbol
                                },
                                selected = c.chainId == chain.chainId,
                                role = androidx.compose.ui.semantics
                                    .Role.RadioButton,
                                minHeight = SizeTokens.MenuNetworkRowHeight,
                                verticalPadding = Spacing.sm,
                                testTag = "approvals-chain-${c.chainId}",
                                leading = {
                                    TokenIcon(
                                        symbol = c.name,
                                        chainId = c.chainId,
                                        contract = null,
                                        iconSize = SizeTokens.IconDisc,
                                    )
                                },
                                onClick = {
                                    chainSheetOpen = false
                                    onChain(c)
                                },
                            )
                        }
                    }
                }
            }
        }
        message?.let { HouseBanner(text = it) }
        // B4: caveats compress to one line; the full pinned
        // notices live one tap away, never deleted.
        val caveats = buildList {
            if (!scanning && failedTokens.isNotEmpty()) {
                add(ApprovalsPolicy.partialScanNotice(failedTokens, chain.name))
            }
            if (!scanning && scanError != null) add(scanError)
            if (!scanning && windowTruncated) {
                add(ApprovalsPolicy.windowTruncatedNotice(chain.name))
            }
            if (!scanning && discoveryFailed) {
                add(ApprovalsPolicy.discoveryFailedNotice(chain.name))
            }
        }
        if (caveats.isNotEmpty()) {
            HouseBanner(
                text = stringResource(R.string.approvals_check_incomplete),
                tone = HouseBannerTone.CAUTION,
            )
            HouseDetailsExpander(title = stringResource(R.string.approvals_what_wasn_t_checked)) {
                caveats.forEachIndexed { index, notice ->
                    if (index > 0) Spacer(Modifier.height(Spacing.sm))
                    Text(
                        notice,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        // Wave41: caveat notice disclosure uncapped.
                        maxLines = Int.MAX_VALUE,
                    )
                }
            }
        }
        when (ApprovalsPolicy.bodyState(scanning, entries.isEmpty(), failedTokens.size + if (discoveryFailed) 1 else 0, scanFailed = scanError != null)) {
            // V7: approval cards in skeleton form while the
            // scan runs — the entries branch below only renders
            // once scanning flips false, so no skeleton ever
            // stands over results or over the empty state.
            ApprovalsPolicy.Body.SCANNING -> SkeletonApprovalCards()
            // AUD-009: with a partial scan, an empty entries list
            // is not an all-clear. UI2-2: the banner above is
            // the whole statement — no second sentence, and the
            // "nothing can move your tokens" state must not
            // render.
            ApprovalsPolicy.Body.PARTIAL_EMPTY -> Text(
                // VA-36: one empty-state line; the banner above
                // carries the incomplete-check warning and the
                // Rescan button sits with the status.
                stringResource(R.string.approvals_none_found_incomplete),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("approvals-partial-empty"),
            )
            ApprovalsPolicy.Body.ALL_CLEAR -> HouseStateBlock(
                compact = true,
                // R3: house shape; the recency-qualified
                // sentence is the detail, verbatim, and the
                // Rescan tag is preserved.
                heading = stringResource(R.string.approvals_all_clear),
                detail = ApprovalsPolicy.allClearText(chain.name),
                actionLabel = stringResource(R.string.approvals_rescan),
                actionTestTag = "approvals-empty-rescan",
                onAction = onRescan,
                art = { EmptyStateArt(EmptyScene.APPROVALS, SizeTokens.EmptyArtSmall) },
            )
            ApprovalsPolicy.Body.ENTRIES -> {
                // C3: search appears only when the list is
                // long enough to hunt through; risk-first
                // order always.
                var entryQuery by remember { mutableStateOf("") }
                val shownEntries = ApprovalsPolicy.filterEntries(
                    ApprovalsPolicy.displayOrder(entries), entryQuery,
                )
                if (entries.size > 8) {
                    HouseSearchField(
                        value = entryQuery,
                        onValueChange = { entryQuery = it },
                        placeholder = stringResource(
                            R.string.approvals_search_approvals,
                        ),
                        testTag = "approvals-search",
                    )
                }
                if (shownEntries.isEmpty()) {
                    Text(
                        stringResource(R.string.approvals_no_approvals_match),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("approvals-no-match"),
                    )
                }
                shownEntries.forEach { entry ->
                HouseGroupCard {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        HouseValuePair(
                            leading = {
                                Text(
                                    entry.tokenSymbol, style = MaterialTheme.typography.titleLarge,
                                    // Wave24: token identity explicit full ink.
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.semantics { heading() },
                                )
                            },
                            trailing = {
                                Text(
                                    ApprovalsPolicy.amountText(
                                        entry,
                                        formatTokenAmount(entry.allowance, entry.tokenDecimals, entry.tokenSymbol),
                                    ),
                                    // MK-4: the allowance figure takes
                                    // the mono role; the UNLIMITED word
                                    // is a status, not a figure, and
                                    // keeps the text face.
                                    // Wave7: the branch was dead
                                    // (both arms titleMedium) and
                                    // the finite figure never got
                                    // its tabular role.
                                    style = if (entry.unlimited || !entry.metadataKnown) {
                                        MaterialTheme.typography.titleMedium
                                    } else {
                                        MaterialTheme.typography.titleMedium.asFigures()
                                    },
                                    textAlign = TextAlign.End,
                                    color = if (entry.unlimited) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                )
                            },
                        )
                        // R3: consequence gloss — who can move
                        // what; unbounded approvals say so in
                        // words and colour together.
                        val unbounded = com.bawa.wallet.ui.SectionStatesPolicy
                            .approvalIsUnbounded(
                                entry.unlimited,
                                entry.kind ==
                                    com.bawa.wallet.approvals.ApprovalKind.ALL_COLLECTIBLES,
                            )
                        Text(
                            com.bawa.wallet.ui.SectionStatesPolicy.approvalGloss(
                                unlimited = entry.unlimited,
                                allCollectibles = entry.kind ==
                                    com.bawa.wallet.approvals.ApprovalKind.ALL_COLLECTIBLES,
                                tokenSymbol = entry.tokenSymbol,
                                collectionName = entry.tokenName,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (unbounded) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.testTag(
                                "approval-gloss-${entry.tokenSymbol}",
                            ),
                        )
                        // B3 loop 2 (coordinator critique): at a
                        // glance = symbol, amount, consequence,
                        // spender, Revoke. Token/contract/address
                        // facts live one tap deeper, never deleted.
                        HouseInfoRow(
                            stringResource(R.string.approvals_spender),
                            entry.spenderLabel ?: "${entry.spender.take(10)}…${entry.spender.takeLast(8)}",
                            valueMono = entry.spenderLabel == null,
                            reflow = true,
                        )
                        HouseDetailsExpander(
                            title = stringResource(R.string.approvals_details),
                            testTag = "approval-details-${entry.tokenSymbol}",
                        ) {
                            HouseInfoRow(
                                if (entry.kind == com.bawa.wallet.approvals.ApprovalKind.ALL_COLLECTIBLES) {
                                    stringResource(R.string.approvals_collection)
                                } else {
                                    stringResource(R.string.approvals_token)
                                },
                                entry.tokenName,
                            
            /* Wave26: fitted whole */ reflow = true,
)
                            if (!entry.tracked &&
                                entry.kind == com.bawa.wallet.approvals.ApprovalKind.TOKEN_ALLOWANCE
                            ) {
                                HouseInfoRow(stringResource(R.string.approvals_tracked_here), stringResource(R.string.approvals_not_tracked_found), /* Wave26: fitted whole */ reflow = true)
                            }
                            if (entry.spenderLabel != null) {
                                HouseInfoRow(stringResource(R.string.approvals_address), "${entry.spender.take(10)}…${entry.spender.takeLast(8)}", valueMono = true, reflow = true)
                            }
                            HouseInfoRow(
                                stringResource(R.string.approvals_contract),
                                "${entry.tokenContract.take(10)}…${entry.tokenContract.takeLast(8)}",
                                valueMono = true, reflow = true,
                            )
                        }
                        if (entry in revokingEntries) {
                            // JOB5-WAVE2H (F-02): a broadcast
                            // revoke awaiting its confirmation —
                            // the allowance is still live until
                            // then, and the row says so instead
                            // of vanishing.
                            Text(stringResource(R.string.approvals_revoking_waiting_for_confirmation),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("approval-revoking-${entry.tokenSymbol}"),
                            )
                        }
                        if (confirming == entry) {
                            HouseBanner(
                                text = ApprovalsPolicy.revokeWarning(entry),
                                tone = HouseBannerTone.CAUTION,
                            )
                            // AUD-100 (UI2-2): the prepared fee,
                            // shown before Confirm can enable —
                            // AUD-013's row, same label. Absent
                            // while preparing and after a failure:
                            // never estimated, never sized in
                            // prose.
                            if (revokeFeeText != null) {
                                HouseInfoRow(stringResource(R.string.approvals_network_fee_up_to), revokeFeeText, valueMono = true, /* Wave26: fitted whole */ reflow = true)
                            }
                            if (revokePrepareError != null) {
                                // Honest failure state: the
                                // preparation's own reason, in
                                // the row, with a way to retry —
                                // Confirm stays disabled, so the
                                // revoke cannot be signed blind.
                                Text(
                                    revokePrepareError,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                            // B3: confirm is the one primary,
                            // full width in thumb reach; retry
                            // and cancel are quieter species.
                            // Enablement is the AUD-100 policy
                            // call, untouched; working state is
                            // the kit's spinner-over-label.
                            HousePrimaryButton(
                                label = stringResource(R.string.approvals_confirm_revoke),
                                enabled = ApprovalsPolicy.revokeConfirmEnabled(
                                    revokePreparing, revokeFeeText, revokePrepareError, busy,
                                ),
                                working = revokePreparing || busy,
                                testTag = "approval-revoke-confirm",
                                onClick = { onConfirmRevoke(entry) },
                            )
                            HouseChipRow {
                                if (revokePrepareError != null) {
                                    HouseSecondaryButton(
                                        label = stringResource(R.string.common_try_again),
                                        enabled = !busy,
                                        testTag = "approval-revoke-retry",
                                        onClick = { onRetryRevokePrepare(entry) },
                                    )
                                }
                                HouseTextButton(
                                    label = stringResource(R.string.common_cancel),
                                    enabled = !busy,
                                    onClick = onCancelRevoke,
                                )
                            }
                        } else if (entry !in revokingEntries) {
                            // C3 item 9: Revoke is secondary on
                            // the card — many primaries read as
                            // many jobs. The confirm block's
                            // primary is the screen's one.
                            HouseSecondaryButton(
                                label = stringResource(R.string.approvals_revoke),
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "approval-revoke-${entry.tokenSymbol}",
                                onClick = { onAskRevoke(entry) },
                            )
                        }
                    }
                }
            }
            }
        }
        // B3: mechanics chunked at the foot — the verdict,
        // chips and entries lead; the disclosure is verbatim.
        HouseDetailsExpander(title = stringResource(R.string.approvals_how_this_check_works)) {
            Text(
                stringResource(R.string.approvals_revoke_explainer),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(Modifier.height(Spacing.sm))
    }
}


