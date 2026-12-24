package com.bawa.wallet.ui.screens
// Wave15: money/trust/identity/completeness full ink bodyMedium.

import com.bawa.wallet.ui.icons.AppIcons

import androidx.compose.ui.res.stringResource
import com.bawa.wallet.R

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.foundation.lazy.LazyColumn
import com.bawa.wallet.ui.listEntrance
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import coil.compose.AsyncImage
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.data.AddressBookEntity
import com.bawa.wallet.history.ActivityFacets
import com.bawa.wallet.history.ActivityFeed
import com.bawa.wallet.history.ActivitySafety
import com.bawa.wallet.history.ActivitySearch
import com.bawa.wallet.history.FeedEntry
import com.bawa.wallet.market.MarketTokenCandidate
import com.bawa.wallet.market.TrendingPool
import com.bawa.wallet.nft.NftItem
import com.bawa.wallet.nft.NftMedia
import com.bawa.wallet.nft.NftMediaPolicy
import com.bawa.wallet.nft.NftMediaState
import com.bawa.wallet.tokens.TokenRegistry
import com.bawa.wallet.ui.AddressFormat
import com.bawa.wallet.ui.AssetFamily
import com.bawa.wallet.ui.AssetRow
import com.bawa.wallet.ui.BalancePrivacy
import com.bawa.wallet.ui.FiatCurrency
import com.bawa.wallet.ui.GlobalSearchPolicy
import com.bawa.wallet.ui.WalletViewModel
import com.bawa.wallet.discover.DiscoverCatalog
import com.bawa.wallet.discover.DappEntry
import kotlinx.coroutines.delay
import java.math.BigDecimal
import java.math.BigInteger
import java.time.ZoneId
import com.bawa.wallet.ui.theme.Spacing
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.asFigures
import com.bawa.wallet.ui.theme.asMono

/**
 * G27 (gap audit A12, GPT-05 §4): global search.
 *
 * The landing (blank query, keyboard closed — the field is
 * never auto-focused) shows Recent tokens and Trending pools.
 * A typed query renders sections in [GlobalSearchPolicy]'s
 * order: Your tokens (local) → Market matches (DexScreener,
 * deduped) → Activity → Contacts → Collectibles → Dapps →
 * Actions. An exact address paste resolves to a candidate
 * card above the sections — it never adds anything; the only
 * exits are the token page (registry-known) or the existing
 * Add Token flow, prefilled.
 *
 * Indexing honesty: every group searches only data the app
 * already holds — the loaded balances/registry, the loaded
 * activity feed (with the G18 auto-hidden set excluded, so
 * search is not a side door around it), the address book and
 * accounts, the loaded gallery, the bundled catalogue. The
 * single network call is the ViewModel's debounced
 * DexScreener search for a settled query.
 */

/** A local token plus the AssetRow its tap opens (the held
 *  row itself, or a zero-balance row built from the registry
 *  entry — the token page's own zero state takes it from
 *  there, exactly as the manual route would show it). */
data class TokenHit(
    val record: GlobalSearchPolicy.LocalTokenRecord,
    val asset: AssetRow,
)

/**
 * Batch 2: one search result per asset family — EVM member
 * records (held + registry + natives) and non-EVM members
 * (SPL/Noble/Cosmos/BTC/SOL) under the family, expanding to
 * the exact chain members. Never 13 ETH singles.
 */
data class FamilyHit(
    val family: AssetFamily.Family,
    val members: List<TokenHit>,
    val nonEvmMembers: List<WalletViewModel.NonEvmUi>,
    val unified: AssetFamily.Unified?,
)

/** A trending pool plus its local token, when it has one. */
data class TrendingHit(
    val pool: TrendingPool,
    val token: TokenHit?,
)

@Composable
fun GlobalSearchScreen(
    vm: WalletViewModel,
    onBack: () -> Unit,
    onOpenAsset: (AssetRow) -> Unit,
    onOpenMarketCandidate: (MarketTokenCandidate) -> Unit,
    onPasteAddToken: (String) -> Unit,
    // Batch 1: Solana mint paste routes to Add Token's
    // Solana flow (chain -2), not the EVM contract flow.
    onPasteAddMint: (String) -> Unit = {},
    onOpenActivity: (chainId: Long, hash: String) -> Unit,
    onOpenContact: (AddressBookEntity) -> Unit,
    onOpenAccount: (Int) -> Unit,
    onOpenCollectible: (Chain, NftItem) -> Unit,
    onOpenDapp: (DappEntry) -> Unit,
    onAction: (GlobalSearchPolicy.SearchAction) -> Unit,
    onAddToken: () -> Unit,
    // S5-3: action routes whose destinations are Widget-gated
    // and currently disabled — a disabled feature must not
    // surface in search either. Defaulted so fixture call
    // sites compile unchanged.
    // BUG-019 (Makeover VI): NonEVM wallets (BTC/SOL/…) were
    // absent from search — "Bitcoin" found nothing.
    onOpenNonEvm: (WalletViewModel.NonEvmUi) -> Unit = {},
) {
    val assets by vm.assets.collectAsState()
    val addressBook by vm.addressBook.collectAsState()
    val accounts by vm.accounts.collectAsState()
    val sections by vm.activityChains.collectAsState()
    val notes by vm.txNotes.collectAsState()
    val nftByChain by vm.nftByChain.collectAsState()
    val hideBalances by vm.hideBalances.collectAsState()
    // C2: NFTs off removes the Collectibles group + scope.
    val miniFeatures by vm.miniFeatures.collectAsState()
    val nftsOn = com.bawa.wallet.ui.MiniFeaturesPolicy.showNfts(miniFeatures)
    val fiatDisplay by vm.fiatDisplay.collectAsState()
    val recentKeys by vm.searchRecents.collectAsState()
    val marketState by vm.marketSearch.collectAsState()
    val trending by vm.trending.collectAsState()
    val ownAddress by vm.address.collectAsState()
    val nonEvm by vm.nonEvm.collectAsState()

    // BH-010: saveable — opening a token and backing out
    // restores the query/results instead of a blank search.
    var query by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf("")
    }
    // RETEST fix: user-added custom tokens are searchable even
    // at zero balance (they are in neither holdings nor the
    // bundled registry — PEPE searched to "No results").
    var customTokens by remember {
        mutableStateOf<List<com.bawa.wallet.tokens.TokenInfo>>(emptyList())
    }
    LaunchedEffect(Unit) {
        customTokens = runCatching { vm.customTokens() }
            .getOrDefault(emptyList())
    }

    // The same loads the manual routes run, so the indexed
    // data is the data those screens would show.
    LaunchedEffect(Unit) {
        vm.loadActivity()
        vm.loadAllNfts()
        vm.loadTrendingPools()
        // BUG-019/020: NonEVM index must be loaded for search.
        vm.refreshNonEvm()
    }

    // The market search is debounced to a settled query, and
    // an exact paste never reaches it (it resolves locally).
    val pasteAddress = GlobalSearchPolicy.exactAddress(query)
    // Batch 1: exact Solana mint paste gets its own card;
    // the market search still runs (Dex/GT resolve the
    // mint to a candidate) but No-results can never render
    // under a paste candidate.
    val pasteMint = if (pasteAddress == null) {
        GlobalSearchPolicy.exactSolanaMint(query)
    } else {
        null
    }
    // BH-304/503: a partial address gets a diagnosis card
    // and no market search (unrelated rows before).
    val partialAddress = pasteAddress == null &&
        GlobalSearchPolicy.isPartialAddress(query)
    LaunchedEffect(query) {
        if (pasteAddress != null || partialAddress) {
            vm.searchMarket("")
        } else {
            delay(400)
            vm.searchMarket(query)
        }
    }

    // ----- local token records: holdings + registry -----
    val assetByKey = remember(assets) {
        assets.associateBy {
            GlobalSearchPolicy.tokenKey(it.chain.chainId, it.contract)
        }
    }
    val localRecords = remember(assets, customTokens) {
        val held = assets.map { row ->
            GlobalSearchPolicy.LocalTokenRecord(
                key = GlobalSearchPolicy.tokenKey(row.chain.chainId, row.contract),
                chainId = row.chain.chainId,
                contract = row.contract,
                symbol = row.symbol,
                name = row.name,
                held = true,
                registryVerified = row.contract == null ||
                    TokenRegistry.find(row.chain.chainId, row.contract) != null,
                usdValue = row.usdValue,
                iconUrl = row.iconUrl,
            )
        }
        val heldKeys = held.map { it.key }.toSet()
        val registry = TokenRegistry.BUNDLED
            .filter {
                GlobalSearchPolicy.tokenKey(it.chainId, it.contract) !in heldKeys
            }
            .map { info ->
                GlobalSearchPolicy.LocalTokenRecord(
                    key = GlobalSearchPolicy.tokenKey(info.chainId, info.contract),
                    chainId = info.chainId,
                    contract = info.contract,
                    symbol = info.symbol,
                    name = info.name,
                    held = false,
                    registryVerified = true,
                )
            }
        // BUG-022 (Makeover VI): native chain assets were
        // absent from search — "Ethereum"/"ETH" found Tether
        // and Wrapped Ether but never ETH itself.
        val natives = Chain.ALL
            .filter {
                GlobalSearchPolicy.tokenKey(it.chainId, null) !in heldKeys
            }
            .map { chain ->
                GlobalSearchPolicy.LocalTokenRecord(
                    key = GlobalSearchPolicy.tokenKey(chain.chainId, null),
                    chainId = chain.chainId,
                    contract = null,
                    symbol = chain.nativeSymbol,
                    name = chain.name,
                    held = false,
                    registryVerified = true,
                )
            }
        val customs = customTokens
            .filter {
                GlobalSearchPolicy.tokenKey(it.chainId, it.contract) !in heldKeys
            }
            .map { info ->
                GlobalSearchPolicy.LocalTokenRecord(
                    key = GlobalSearchPolicy.tokenKey(info.chainId, info.contract),
                    chainId = info.chainId,
                    contract = info.contract,
                    symbol = info.symbol,
                    name = info.name,
                    held = false,
                    registryVerified = false,
                    decimals = info.decimals,
                )
            }
        held + customs + natives + registry
    }
    fun hitFor(record: GlobalSearchPolicy.LocalTokenRecord): TokenHit? {
        assetByKey[record.key]?.let { return TokenHit(record, it) }
        if (record.contract == null) {
            val chain = Chain.byIdOrNull(record.chainId) ?: return null
            return TokenHit(
                record,
                AssetRow(
                    chain = chain,
                    token = null,
                    symbol = chain.nativeSymbol,
                    name = chain.name,
                    contract = null,
                    rawBalance = BigInteger.ZERO,
                    decimals = chain.nativeDecimals,
                    usdPrice = null,
                    usdValue = null,
                ),
            )
        }
        val contract = record.contract
        val chain = Chain.byIdOrNull(record.chainId) ?: return null
        val info = TokenRegistry.find(record.chainId, contract)
            ?: com.bawa.wallet.tokens.TokenInfo(
                record.chainId, contract, record.symbol,
                record.name, record.decimals,
            )
        return TokenHit(
            record,
            AssetRow(
                chain = chain,
                token = info,
                symbol = info.symbol,
                name = info.name,
                contract = info.contract,
                rawBalance = BigInteger.ZERO,
                decimals = info.decimals,
                usdPrice = null,
                usdValue = null,
            ),
        )
    }

    // Batch 2: family results built from the same local
    // records (so an unheld USDC still groups its registry
    // chains) plus non-EVM members, with the live combined
    // figure from AssetFamily.groups when a member is present.
    val familyHitsAll = remember(localRecords, nonEvm, assets) {
        val unifiedByFamily = AssetFamily.groups(assets, nonEvm)
        AssetFamily.FAMILIES.mapNotNull { family ->
            val members = localRecords
                .filter {
                    AssetFamily.familyIdForEvm(it.chainId, it.contract) == family.id
                }
                .mapNotNull(::hitFor)
                .sortedWith(
                    compareByDescending<TokenHit> { it.asset.usdValue ?: BigDecimal.ZERO }
                        .thenByDescending { it.asset.rawBalance }
                        .thenBy { it.asset.chain.name.lowercase() },
                )
            val nonEvmMembers = nonEvm
                .filter { AssetFamily.familyIdForNonEvm(it.kind, it.mint) == family.id }
                .sortedByDescending { it.usdValue ?: BigDecimal.ZERO }
            if (members.isEmpty() && nonEvmMembers.isEmpty()) {
                null
            } else {
                FamilyHit(family, members, nonEvmMembers, unifiedByFamily[family.id])
            }
        }
    }
    val familyHits = remember(familyHitsAll, query) {
        if (query.isBlank()) {
            // Blank landing: families with a present member.
            familyHitsAll.filter { it.unified != null }
                .sortedByDescending { it.unified?.totalUsd ?: BigDecimal.ZERO }
                .take(8)
        } else {
            familyHitsAll.mapNotNull { hit ->
                GlobalSearchPolicy.familyRank(hit.family, query)?.let { it to hit }
            }.sortedWith(
                compareBy<Pair<Int, FamilyHit>> { it.first }
                    .thenByDescending { it.second.unified?.heldCount ?: 0 }
                    .thenByDescending { it.second.unified?.totalUsd ?: BigDecimal.ZERO }
                    .thenBy { it.second.family.symbol },
            ).map { it.second }
                .take(GlobalSearchPolicy.capFor(GlobalSearchPolicy.Group.YOUR_TOKENS))
        }
    }
    val yourTokens = remember(localRecords, query, familyHits) {
        // Singles only: family members render under their
        // family result, never as per-chain duplicates.
        val singles = localRecords.filter {
            AssetFamily.familyIdForEvm(it.chainId, it.contract) == null
        }
        if (query.isBlank()) {
            singles.filter { it.held }
                .take((8 - familyHits.size).coerceAtLeast(0))
                .mapNotNull(::hitFor)
        } else {
            GlobalSearchPolicy.searchLocalTokens(singles, query)
                .take(
                    (GlobalSearchPolicy.capFor(GlobalSearchPolicy.Group.YOUR_TOKENS) -
                        familyHits.size).coerceAtLeast(0),
                )
                .mapNotNull(::hitFor)
        }
    }
    // PEPE search fix: paste hits from the whole local index
    // (held + custom + registry) — a held/custom PEPE pasted
    // by contract is recognised, not "Not recognised".
    val pasteRegistryHits = remember(pasteAddress, pasteMint, localRecords) {
        val address = pasteAddress ?: pasteMint
            ?: return@remember emptyList<TokenHit>()
        GlobalSearchPolicy.pasteHits(localRecords, address)
            .mapNotNull(::hitFor)
    }
    val marketCandidates = remember(marketState, query, localRecords) {
        val state = marketState
        if (state is WalletViewModel.MarketSearchState.Results &&
            com.bawa.wallet.market.SearchQuery.normalize(state.query) ==
            com.bawa.wallet.market.SearchQuery.normalize(query)
        ) {
            GlobalSearchPolicy.dedupeMarket(
                localRecords.map { it.key }.toSet(),
                state.candidates,
            )
        } else {
            emptyList()
        }
    }

    // ----- activity: the G19 discipline over the loaded feed,
    // with the G18 auto-hidden set excluded -----
    val prices = remember(assets) { ActivityFeed.priceIndex(assets) }
    val contactAddresses = remember(addressBook) {
        addressBook.map { it.address.lowercase() }.toSet()
    }
    val trackedContracts = remember(assets) {
        val byChain = mutableMapOf<Long, MutableSet<String>>()
        TokenRegistry.BUNDLED.forEach { token ->
            byChain.getOrPut(token.chainId) { mutableSetOf() }
                .add(token.contract.lowercase())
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
            .filter {
                it.direction == com.bawa.wallet.history.Direction.OUT
            }
            .mapNotNull { it.counterparty?.lowercase() }
            .toSet()
    }
    val hideStore = remember {
        com.bawa.wallet.history.ActivityHideStore(vm.services().prefs)
    }
    val activityHits = remember(
        sections, query, notes, prices, ownAddress,
        contactAddresses, trackedContracts, confirmedSentTo,
    ) {
        if (query.isBlank()) {
            emptyList()
        } else {
            val model = ActivityFeed.build(
                sections, prices, System.currentTimeMillis(), ZoneId.systemDefault(),
            )
            val userHidden = hideStore.hiddenKeys()
            val all = model.pending + model.days.flatMap { it.entries }
            all.filter { entry ->
                ActivitySearch.matches(entry, query, ActivityFacets.EMPTY, notes) &&
                    !ActivitySafety.assess(
                        entry.item, ownAddress, contactAddresses,
                        confirmedSentTo, trackedContracts,
                    ).autoHidden &&
                    ActivitySafety.entryKey(
                        entry.item.chainId, entry.item.hash,
                    ) !in userHidden
            }
                // One tx can appear as several history entries
                // (multiple token logs); the LazyColumn key is
                // chain+hash, so duplicates crash composition
                // (found R5: search "Ethereum" on a used address).
                .distinctBy { it.item.chainId to it.item.hash }
                .take(GlobalSearchPolicy.capFor(GlobalSearchPolicy.Group.ACTIVITY))
        }
    }

    // ----- contacts: address book + own accounts -----
    val contactHits = remember(addressBook, accounts, query) {
        if (query.isBlank()) {
            emptyList()
        } else {
            GlobalSearchPolicy.searchContacts(
                addressBook.map {
                    GlobalSearchPolicy.ContactRecord(it.name, it.address, false, null)
                } + accounts.map {
                    GlobalSearchPolicy.ContactRecord(it.name, it.address, true, it.index)
                },
                query,
            )
        }
    }

    // ----- collectibles: the loaded gallery only -----
    val collectibleHits = remember(nftByChain, query, nftsOn) {
        if (!nftsOn || query.isBlank()) {
            emptyList()
        } else {
            Chain.ALL.mapNotNull { chain ->
                nftByChain[chain.chainId]?.let { chain to it }
            }.flatMap { (chain, state) ->
                state.collections.flatMap { collection ->
                    collection.items.map { Triple(chain, collection, it) }
                }
            }.filter { (_, collection, item) ->
                GlobalSearchPolicy.collectibleMatches(
                    collection.name, collection.symbol,
                    item.name, item.tokenId, query,
                )
            }.map { (chain, _, item) -> chain to item }
                .take(GlobalSearchPolicy.capFor(GlobalSearchPolicy.Group.COLLECTIBLES))
        }
    }

    val dappHits = remember(query) {
        if (query.isBlank()) {
            emptyList()
        } else {
            DiscoverCatalog.filter(query = query, category = null)
                .take(GlobalSearchPolicy.capFor(GlobalSearchPolicy.Group.DAPPS))
        }
    }
    val actionHits = remember(query) {
        GlobalSearchPolicy.searchActions(query)
    }

    val recentHits = remember(recentKeys, localRecords) {
        recentKeys.mapNotNull { key ->
            localRecords.firstOrNull { it.key == key }
        }.mapNotNull(::hitFor)
    }
    val trendingHits = remember(trending, localRecords) {
        // QA-001: de-duplicated by pool identity before
        // listing — duplicate LazyColumn keys crashed search.
        GlobalSearchPolicy.dedupeTrending(trending.pools).map { pool ->
            val record = localRecords.firstOrNull {
                it.key == GlobalSearchPolicy.tokenKey(pool.chainId, pool.baseContract)
            }
            TrendingHit(pool, record?.let(::hitFor))
        }
    }

    val nonEvmHits = remember(nonEvm, query, familyHits) {
        if (query.isBlank()) {
            emptyList()
        } else {
            val foldedFamilies = familyHits.map { it.family.id }.toSet()
            nonEvm.filter {
                // Family members render under the family result.
                // Batch 5: tokenRank, so typo queries forgive
                // non-EVM natives the same way local tokens do.
                AssetFamily.familyIdForNonEvm(it.kind, it.mint) !in foldedFamilies &&
                    (GlobalSearchPolicy.tokenRank(
                        it.symbol, it.name, query,
                    ) != null || it.kind.lowercase() ==
                        com.bawa.wallet.market.SearchQuery
                            .normalize(query).lowercase())
            }
        }
    }

    GlobalSearchContent(
        query = query,
        onQueryChange = { query = it },
        recents = recentHits,
        trendingHits = trendingHits,
        trendingFetchedAt = trending.fetchedAtMillis,
        trendingFailed = trending.failed,
        pasteAddress = pasteAddress,
        pasteMint = pasteMint,
        partialAddress = partialAddress,
        pasteRegistryHits = pasteRegistryHits,
        yourTokens = yourTokens,
        familyHits = familyHits,
        nonEvmHits = nonEvmHits,
        onOpenNonEvm = onOpenNonEvm,
        marketState = marketState,
        marketCandidates = marketCandidates,
        activity = activityHits,
        contacts = contactHits,
        collectibles = collectibleHits,
        nftsEnabled = nftsOn,
        dapps = dappHits,
        actions = actionHits,
        hideBalances = hideBalances,
        fiatCurrency = fiatDisplay.currency,
        fxRate = fiatDisplay.rate,
        onBack = onBack,
        onOpenAsset = { row ->
            vm.recordSearchRecent(
                GlobalSearchPolicy.tokenKey(row.chain.chainId, row.contract),
            )
            onOpenAsset(row)
        },
        onOpenMarketCandidate = onOpenMarketCandidate,
        onPasteAddToken = onPasteAddToken,
        onPasteAddMint = onPasteAddMint,
        onOpenActivity = onOpenActivity,
        onOpenContactRecord = { record ->
            if (record.isAccount) {
                onOpenAccount(record.accountIndex ?: 0)
            } else {
                addressBook.firstOrNull {
                    it.address.equals(record.address, ignoreCase = true)
                }?.let(onOpenContact)
            }
        },
        onOpenCollectible = onOpenCollectible,
        onOpenDapp = onOpenDapp,
        onAction = onAction,
        onOpenTrending = { hit ->
            val token = hit.token
            if (token != null) {
                vm.recordSearchRecent(token.record.key)
                onOpenAsset(token.asset)
            } else {
                onOpenMarketCandidate(
                    MarketTokenCandidate(
                        chainId = hit.pool.chainId,
                        contract = hit.pool.baseContract,
                        symbol = hit.pool.baseSymbol,
                        name = hit.pool.baseName,
                        priceUsd = hit.pool.priceUsd,
                        changeH24 = null,
                        liquidityUsd = null,
                    ),
                )
            }
        },
        onRemoveRecent = { vm.removeSearchRecent(it) },
        onClearRecents = { vm.clearSearchRecents() },
        onAddToken = onAddToken,
        onClearQuery = { query = "" },
        // SA-02: load-error Retry re-runs the same loaders.
        onRetryTrending = { vm.loadTrendingPools(force = true) },
        onRetryMarket = { vm.searchMarket(query) },
    )
}

@Composable
fun GlobalSearchContent(
    query: String,
    onQueryChange: (String) -> Unit,
    recents: List<TokenHit>,
    trendingHits: List<TrendingHit>,
    trendingFetchedAt: Long?,
    trendingFailed: Boolean,
    pasteAddress: String?,
    pasteMint: String? = null,
    partialAddress: Boolean = false,
    pasteRegistryHits: List<TokenHit>,
    yourTokens: List<TokenHit>,
    marketState: WalletViewModel.MarketSearchState,
    marketCandidates: List<MarketTokenCandidate>,
    activity: List<FeedEntry>,
    contacts: List<GlobalSearchPolicy.ContactRecord>,
    collectibles: List<Pair<Chain, NftItem>>,
    dapps: List<DappEntry>,
    actions: List<GlobalSearchPolicy.SearchAction>,
    hideBalances: Boolean,
    fiatCurrency: FiatCurrency,
    fxRate: BigDecimal,
    onBack: () -> Unit,
    onOpenAsset: (AssetRow) -> Unit,
    onOpenMarketCandidate: (MarketTokenCandidate) -> Unit,
    onPasteAddToken: (String) -> Unit,
    onPasteAddMint: (String) -> Unit = {},
    onOpenActivity: (chainId: Long, hash: String) -> Unit,
    onOpenContactRecord: (GlobalSearchPolicy.ContactRecord) -> Unit,
    onOpenCollectible: (Chain, NftItem) -> Unit,
    onOpenDapp: (DappEntry) -> Unit,
    onAction: (GlobalSearchPolicy.SearchAction) -> Unit,
    onOpenTrending: (TrendingHit) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onClearRecents: () -> Unit,
    onAddToken: () -> Unit,
    onClearQuery: () -> Unit,
    familyHits: List<FamilyHit> = emptyList(),
    nonEvmHits: List<WalletViewModel.NonEvmUi> = emptyList(),
    onOpenNonEvm: (WalletViewModel.NonEvmUi) -> Unit = {},
    // SA-02: defaulted so fixture call sites compile; the
    // real screen wires both to the ViewModel loaders.
    onRetryTrending: () -> Unit = {},
    onRetryMarket: () -> Unit = {},
    // C2: scope line drops Collectibles while NFTs is off.
    nftsEnabled: Boolean = true,
) {
    // DS-7 (S21): the typed results' entrance registry —
    // DS-1's X3, which this surface did not adopt in DS-1
    // (its rows are search results; the treated lists were
    // the browsing ones). One registry for the results
    // column below, keyed by the rows' own lazy keys with
    // per-section indices, as the Activity feed's groups
    // do it. The blank-query landing (recents / trending)
    // is browse content, not results, and keeps its
    // shipped presentation.
    val listEntrance = com.bawa.wallet.ui.rememberListEntranceState()
    // Batch 2: expanded family result (one at a time).
    var expandedFamily by androidx.compose.runtime.saveable
        .rememberSaveable { mutableStateOf<String?>(null) }
    // BH-010: Back collapses an expanded family first; only
    // the next Back leaves Search.
    androidx.activity.compose.BackHandler(enabled = expandedFamily != null) {
        expandedFamily = null
    }
    val focus = LocalFocusManager.current
    Column(modifier = Modifier.fillMaxSize().imePadding().padding(Spacing.lg)) {
        HouseTopBar(title = stringResource(R.string.globalsearch_search), onBack = onBack)
        Spacer(Modifier.height(Spacing.md))
        // B4: the one search-field grammar (HouseSearchField);
        // the scope line below names what typing can find, so
        // the rotating-hint species is retired.
        HouseSearchField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = stringResource(R.string.globalsearch_search_placeholder), // Step 4: scope line below names scopes once
            testTag = "global-search-field",
            onSearch = { focus.clearFocus() },
            // BH-406: opened by the Search tap — keyboard up.
            autoFocus = true,
        )
        Spacer(Modifier.height(Spacing.sm))

        if (query.isBlank()) {
            // ----- the browse landing -----
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                // BH-017: last row clears the fold/nav whole.
                contentPadding = androidx.compose.foundation.layout
                    .PaddingValues(bottom = Spacing.xl),
            ) {
                item {
                    Text(
                        com.bawa.wallet.ui.MiniFeaturesPolicy.searchScopeLine(nftsEnabled),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        // Wave39: scope disclosure uncapped.
                        maxLines = Int.MAX_VALUE,
                        modifier = Modifier.testTag("global-search-scopes"),
                    )
                    Spacer(Modifier.height(Spacing.sm))
                }
                if (recents.isNotEmpty()) {
                    item {
                        HouseGroupCard {
                            // Wave39: recents label/Clear align first line at large font.
                            Row(verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically) {
                                HouseSectionLabel(stringResource(R.string.globalsearch_recent_tokens), Modifier.weight(1f))
                                Spacer(Modifier.width(Spacing.sm))
                                HouseTextButton(
                                    label = stringResource(R.string.common_clear_all),
                                    testTag = "global-search-recents-clear",
                                    edgeAligned = true,
                                    edgeAlignEnd = true,
                                    onClick = onClearRecents,
                                )
                            }
                            recents.forEach { hit ->
                                Row(
                                    // Wave39: recent row/remove align first line at large font.
                                    verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        TokenSearchRow(
                                            hit = hit,
                                            hideBalances = hideBalances,
                                            onClick = { onOpenAsset(hit.asset) },
                                        )
                                    }
                                    HouseIconButton(
                                        icon = AppIcons.CloseOutline,
                                        contentDescription = stringResource(R.string.globalsearch_remove_from_recents),
                                        testTag = "global-search-recent-remove-${hit.record.key}",
                                        onClick = { onRemoveRecent(hit.record.key) },
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(Spacing.lg))
                    }
                }
                if (yourTokens.isNotEmpty() || familyHits.isNotEmpty()) {
                    item {
                        // MAKEOVER IV B4: idle sections are
                        // filled groups, label inside.
                        HouseGroupCard {
                            HouseSectionLabel(stringResource(R.string.globalsearch_your_tokens))
                            familyHits.forEach { hit ->
                                FamilySearchRow(
                                    hit = hit,
                                    hideBalances = hideBalances,
                                    expanded = expandedFamily == hit.family.id,
                                    onToggle = {
                                        expandedFamily =
                                            if (expandedFamily == hit.family.id) null else hit.family.id
                                    },
                                    onOpenAsset = onOpenAsset,
                                    onOpenNonEvm = onOpenNonEvm,
                                )
                            }
                            yourTokens.forEach { hit ->
                                TokenSearchRow(
                                    hit = hit,
                                    hideBalances = hideBalances,
                                    onClick = { onOpenAsset(hit.asset) },
                                )
                            }
                        }
                        Spacer(Modifier.height(Spacing.lg))
                    }
                }
                // B4: popular only when it loaded; a failure
                // never headlines the landing.
                when {
                    trendingHits.isNotEmpty() -> item {
                        HouseGroupCard {
                            HouseSectionLabel(stringResource(R.string.globalsearch_popular_now))
                            Text(stringResource(R.string.globalsearch_not_a_recommendation),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            trendingHits.forEach { hit ->
                                TrendingRow(
                                    hit = hit,
                                    fiatCurrency = fiatCurrency,
                                    fxRate = fxRate,
                                    onClick = { onOpenTrending(hit) },
                                )
                            }
                        }
                    }
                    trendingFailed -> item {
                        // B4: silent — landing already has content.
                        // R3: with no local content it is the
                        // offline state, art + consequence.
                        // Wave2 manual tour: family rows are landing
                        // content too — omitting them headlined a
                        // Popular failure above a full Your-tokens list.
                        if (yourTokens.isEmpty() && familyHits.isEmpty() &&
                            recents.isEmpty()
                        ) {
                            HouseStateBlock(
                                heading = stringResource(R.string.globalsearch_popular_didnt_load),
                                headingTestTag = "global-search-trending-failed",
                                compact = true,
                                detail = stringResource(
                                    R.string.globalsearch_type_to_search_your_tokens_and_contacts,
                                ),
                                // SA-02: a load error carries Retry.
                                actionLabel = stringResource(R.string.common_retry),
                                actionTestTag = "global-search-trending-retry",
                                onAction = onRetryTrending,
                                art = { EmptyStateArt(EmptyScene.OFFLINE, SizeTokens.EmptyArtSmall) },
                            )
                        }
                    }
                    // AUD-099: a fetch that SUCCEEDED with zero
                    // pools (fetchedAt set, not failed, no hits)
                    // fell into the skeleton branch and pulsed
                    // forever — a finished load presented as a
                    // loading one. It gets its own empty state.
                    trendingFetchedAt != null -> item {
                        HouseStateBlock(
                            heading = stringResource(R.string.globalsearch_nothing_popular),
                            headingTestTag = "global-search-trending-empty",
                            compact = true,
                            detail = stringResource(
                                R.string.globalsearch_type_to_search_your_tokens_and_contacts,
                            ),
                            art = { EmptyStateArt(EmptyScene.SEARCH, SizeTokens.EmptyArtSmall) },
                        )
                    }
                    else -> item { HouseGroupCard { SkeletonAssetRows(count = 3) } }
                }
            }
        } else {
        // ----- typed results -----
        val totalResults = yourTokens.size + familyHits.size + nonEvmHits.size + marketCandidates.size +
            activity.size + contacts.size + collectibles.size +
            dapps.size + actions.size
        // PEPE search fix (BUG-020 completed): the market
        // phase is scoped to THIS query. Debounce-pending
        // (Idle) and stale state from a previous query are
        // PENDING — skeleton, never "No results" — and the
        // Failed/Loading cards below render only for the
        // current query. A <2-char query never declares
        // NO_RESULTS.
        val marketPhase = GlobalSearchPolicy.marketPhase(
            query = query,
            stateQuery = when (val state = marketState) {
                is WalletViewModel.MarketSearchState.Loading -> state.query
                is WalletViewModel.MarketSearchState.Results -> state.query
                is WalletViewModel.MarketSearchState.Failed -> state.query
                WalletViewModel.MarketSearchState.Idle -> null
            },
            loading = marketState is WalletViewModel.MarketSearchState.Loading,
            failed = marketState is WalletViewModel.MarketSearchState.Failed,
            results = marketState is WalletViewModel.MarketSearchState.Results,
        )
        // An exact paste never searches the market: no
        // skeleton/failure card under the paste candidate.
        val marketFailed = pasteAddress == null &&
            marketPhase == GlobalSearchPolicy.MarketPhase.FAILED
        val marketLoading = pasteAddress == null &&
            (marketPhase == GlobalSearchPolicy.MarketPhase.LOADING ||
                marketPhase == GlobalSearchPolicy.MarketPhase.PENDING)
        val emptyState = GlobalSearchPolicy.emptyState(
            query, totalResults,
            hasPasteCandidate = pasteAddress != null || pasteMint != null ||
                partialAddress,
            phase = marketPhase,
        )

        LazyColumn(
                modifier = Modifier.fillMaxSize(),
                // BH-017: last row clears the fold/nav whole.
                contentPadding = androidx.compose.foundation.layout
                    .PaddingValues(bottom = Spacing.xl),
            ) {
            if (pasteAddress != null) {
                item {
                    PasteCandidateCard(
                        address = pasteAddress,
                        registryHits = pasteRegistryHits,
                        hideBalances = hideBalances,
                        onOpenAsset = onOpenAsset,
                        onPasteAddToken = onPasteAddToken,
                    )
                    Spacer(Modifier.height(Spacing.lg))
                }
            }

            if (pasteMint != null) {
                item {
                    PasteCandidateCard(
                        address = pasteMint,
                        registryHits = pasteRegistryHits,
                        hideBalances = hideBalances,
                        onOpenAsset = onOpenAsset,
                        onPasteAddToken = onPasteAddMint,
                    )
                    Spacer(Modifier.height(Spacing.lg))
                }
            }

            if (partialAddress) {
                item {
                    HouseGroupCard(
                        modifier = Modifier.testTag(
                            "global-search-partial-address",
                        ),
                    ) {
                        Text(
                            stringResource(
                                R.string.globalsearch_partial_address,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Spacer(Modifier.height(Spacing.lg))
                }
            }

            if (emptyState == GlobalSearchPolicy.EmptyState.NO_RESULTS) {
                item {
                    // R3: filtered-empty in the house shape,
                    // distinct from idle/offline; both exits
                    // (Clear, Add token) and tags preserved.
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        HouseStateBlock(
                            heading = stringResource(R.string.globalsearch_no_results_for, query.trim()),
                            headingTestTag = "global-search-no-results",
                            detail = stringResource(
                                R.string.globalsearch_try_a_token_name_a_contact_or_paste_an_address,
                            ),
                            actionLabel = stringResource(R.string.globalsearch_clear_search),
                            actionTestTag = "global-search-clear",
                            onAction = onClearQuery,
                            art = { EmptyStateArt(EmptyScene.SEARCH) },
                        )
                        Spacer(Modifier.height(Spacing.sm))
                        HouseSecondaryButton(
                            modifier = Modifier.fillMaxWidth(),
                            label = stringResource(R.string.common_add_token),
                            testTag = "global-search-add-token",
                            onClick = onAddToken,
                        )
                    }
                }
            }

            if (yourTokens.isNotEmpty() || familyHits.isNotEmpty() || nonEvmHits.isNotEmpty()) {
                item {
                    HouseGroupCard {
                        HouseSectionLabel(stringResource(R.string.globalsearch_your_tokens))
                        familyHits.forEach { hit ->
                            FamilySearchRow(
                                hit = hit,
                                hideBalances = hideBalances,
                                expanded = expandedFamily == hit.family.id,
                                onToggle = {
                                    expandedFamily =
                                        if (expandedFamily == hit.family.id) null else hit.family.id
                                },
                                onOpenAsset = onOpenAsset,
                                onOpenNonEvm = onOpenNonEvm,
                            )
                        }
                        yourTokens.forEachIndexed { index, hit ->
                            Box(
                                modifier = Modifier.listEntrance(
                                    listEntrance, "token-${hit.record.key}", index,
                                ),
                            ) {
                                TokenSearchRow(
                                    hit = hit,
                                    hideBalances = hideBalances,
                                    onClick = { onOpenAsset(hit.asset) },
                                )
                            }
                        }
                        nonEvmHits.forEach { entry ->
                            HouseRow(
                                title = entry.name,
                                // VA-14: symbol is identity
                                // state, except when it merely
                                // repeats the title.
                                subtitle = entry.symbol.takeUnless {
                                    it.equals(entry.name, ignoreCase = true)
                                },
                                verticalPadding = Spacing.sm,
                                titleMaxLines = Int.MAX_VALUE, // Wave20: row identity title uncapped, row grows
                                testTag = "global-search-nonevm-${entry.kind}",
                                // Wave17: symbol identity subtitle body strength.
                                subtitleStrong = true,
                                onClick = { onOpenNonEvm(entry) },
                                leading = {
                                    TokenIcon(
                                        symbol = entry.symbol,
                                        chainId = when (entry.kind) {
                                            "BTC" -> com.bawa.wallet.accounting.AssetKeys.BTC_CHAIN_ID
                                            "SOL", "SPL" -> com.bawa.wallet.accounting.AssetKeys.SOL_CHAIN_ID
                                            "ATOM", "OSMO", "TIA", "INJ", "SEI", "RUNE", "CACAO", "NOBLE" ->
                                                com.bawa.wallet.nonevm.CosmosChains.chainIdFor(entry.kind)
                                            "TON" -> com.bawa.wallet.nonevm.TonChains.chainIdFor(entry.kind)
                                            "TRX" -> com.bawa.wallet.nonevm.TronChains.chainIdFor(entry.kind)
                                            "SUI" -> com.bawa.wallet.nonevm.SuiChains.chainIdFor(entry.kind)
                                            "APT" -> com.bawa.wallet.nonevm.AptosChains.chainIdFor(entry.kind)
                                            "XRP", "NEAR", "XLM", "ALGO", "DOT", "ADA" ->
                                                com.bawa.wallet.nonevm.SinglesChains.chainIdFor(entry.kind)
                                            else -> com.bawa.wallet.nonevm.UtxoChains.chainIdFor(entry.kind)
                                        },
                                        contract = entry.mint,
                                    )
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(Spacing.lg))
                }
            }

            // Market matches: a failed fetch renders as its own
            // line, never as "no matches" (a different fact).
            when {
                marketCandidates.isNotEmpty() -> {
                    item {
                    HouseGroupCard {
                    HouseSectionLabel(stringResource(R.string.globalsearch_market_matches))
                    // Batch 1: partial failure is stated, with
                    // Retry — results are real but a source
                    // didn't answer, so they are not complete.
                    // BH-803: banner only when a missing
                    // source could hide canonical identity
                    // (no proven candidate listed), not on
                    // every query a redundant leg rate-limits.
                    val partial = GlobalSearchPolicy.showSourcesBanner(
                        (marketState as?
                            WalletViewModel.MarketSearchState.Results)
                            ?.partialFailure == true,
                        marketCandidates,
                    )
                    if (partial) {
                        Text(
                            stringResource(
                                R.string.globalsearch_some_sources_didnt_answer,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            // Wave12: completeness disclosure
                            // in full ink — results are not
                            // complete is a trust fact.
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag(
                                "global-search-market-partial",
                            ),
                        )
                        HouseSecondaryButton(
                            modifier = Modifier.fillMaxWidth(),
                            label = stringResource(R.string.common_retry),
                            testTag = "global-search-market-partial-retry",
                            onClick = onRetryMarket,
                        )
                        Spacer(Modifier.height(Spacing.sm))
                    }
                    marketCandidates.forEachIndexed { index, candidate ->
                        Box(
                            modifier = Modifier.listEntrance(
                                listEntrance,
                                "market-${GlobalSearchPolicy.tokenKey(candidate.chainId, candidate.contract)}",
                                index,
                            ),
                        ) {
                            MarketCandidateRow(
                                candidate = candidate,
                                warning = GlobalSearchPolicy.marketWarning(
                                    candidate, marketCandidates,
                                ),
                                fiatCurrency = fiatCurrency,
                                fxRate = fxRate,
                                onClick = { onOpenMarketCandidate(candidate) },
                            )
                        }
                    }
                    }
                    Spacer(Modifier.height(Spacing.lg))
                    }
                }
                marketLoading -> {
                    item {
                        HouseGroupCard {
                            HouseSectionLabel(stringResource(R.string.globalsearch_market_matches))
                            SkeletonAssetRows(count = 2)
                        }
                        Spacer(Modifier.height(Spacing.lg))
                    }
                }
                marketFailed -> {
                    item {
                        HouseSectionLabel(stringResource(R.string.globalsearch_market_matches))
                        Spacer(Modifier.height(Spacing.sm))
                        HouseStateBlock(
                            heading = stringResource(R.string.globalsearch_market_search_didnt_answer),
                            headingTestTag = "global-search-market-failed",
                            compact = true,
                            detail = stringResource(R.string.globalsearch_check_connection_try_again),
                            // SA-02: "try again" gets its button.
                            actionLabel = stringResource(R.string.common_retry),
                            actionTestTag = "global-search-market-retry",
                            onAction = onRetryMarket,
                            art = { EmptyStateArt(EmptyScene.OFFLINE, SizeTokens.EmptyArtSmall) },
                        )
                        Spacer(Modifier.height(Spacing.lg))
                    }
                }
            }

            if (activity.isNotEmpty()) {
                item {
                HouseGroupCard {
                HouseSectionLabel(stringResource(R.string.common_activity))
                activity.forEachIndexed { index, entry ->
                    Box(
                        modifier = Modifier.listEntrance(
                            listEntrance,
                            "activity-${entry.item.chainId}-${entry.item.hash}",
                            index,
                        ),
                    ) {
                        ActivitySearchRow(
                            entry = entry,
                            onClick = {
                                onOpenActivity(entry.item.chainId, entry.item.hash)
                            },
                        )
                    }
                }
                }
                Spacer(Modifier.height(Spacing.lg))
                }
            }

            if (contacts.isNotEmpty()) {
                item {
                HouseGroupCard {
                HouseSectionLabel(stringResource(R.string.common_contacts))
                contacts.forEachIndexed { index, record ->
                    Box(
                        modifier = Modifier.listEntrance(
                            listEntrance, "contact-${record.address}", index,
                        ),
                    ) {
                        ContactSearchRow(
                            record = record,
                            onClick = { onOpenContactRecord(record) },
                        )
                    }
                }
                }
                Spacer(Modifier.height(Spacing.lg))
                }
            }

            if (collectibles.isNotEmpty()) {
                item {
                HouseGroupCard {
                HouseSectionLabel(stringResource(R.string.globalsearch_collectibles))
                collectibles.forEachIndexed { index, (chain, item) ->
                    Box(
                        modifier = Modifier.listEntrance(
                            listEntrance,
                            "nft-${chain.chainId}-${item.contract}-${item.tokenId}",
                            index,
                        ),
                    ) {
                        CollectibleSearchRow(
                            chain = chain,
                            item = item,
                            onClick = { onOpenCollectible(chain, item) },
                        )
                    }
                }
                }
                Spacer(Modifier.height(Spacing.lg))
                }
            }

            if (dapps.isNotEmpty()) {
                item {
                HouseGroupCard {
                HouseSectionLabel(stringResource(R.string.globalsearch_dapps))
                dapps.forEachIndexed { index, entry ->
                    Box(
                        modifier = Modifier.listEntrance(
                            listEntrance, "dapp-${entry.id}", index,
                        ),
                    ) {
                        DappSearchRow(entry = entry, onClick = { onOpenDapp(entry) })
                    }
                }
                }
                Spacer(Modifier.height(Spacing.lg))
                }
            }

            if (actions.isNotEmpty()) {
                item {
                HouseGroupCard {
                HouseSectionLabel(stringResource(R.string.globalsearch_actions))
                actions.forEachIndexed { index, action ->
                    Box(
                        modifier = Modifier.listEntrance(
                            listEntrance, "action-${action.id}", index,
                        ),
                    ) {
                        ActionSearchRow(action = action, onClick = { onAction(action) })
                    }
                }
                }
                Spacer(Modifier.height(Spacing.lg))
                }
            }
        }
        }
    }
}

/** The exact-paste candidate: what the pasted address IS, as
 *  far as this wallet can tell locally — registry rows when
 *  the registry knows it on some chain, the Add Token
 *  hand-off when it doesn't. It never adds anything itself. */
@Composable
private fun PasteCandidateCard(
    address: String,
    registryHits: List<TokenHit>,
    hideBalances: Boolean,
    onOpenAsset: (AssetRow) -> Unit,
    onPasteAddToken: (String) -> Unit,
) {
    HouseGroupCard(modifier = Modifier.testTag("global-search-paste-candidate")) {
        HouseSectionLabel(stringResource(R.string.common_contract_address))
        Spacer(Modifier.height(Spacing.sm))
        // B13-02: grouped AND mono — the paste candidate
        // was grouped in Inter while every other address
        // surface takes the mono role.
        Text(
            AddressFormat.grouped(address),
// Wave25: explicit full ink.
            color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.bodyMedium.asMono(),
        )
        Spacer(Modifier.height(Spacing.sm))
        if (registryHits.isNotEmpty()) {
            // PEPE search fix: hits may be held/custom, not
            // only registry — label only what is true.
            Text(
                stringResource(
                    if (registryHits.any { it.record.registryVerified }) {
                        R.string.globalsearch_in_the_verified_registry
                    } else {
                        R.string.globalsearch_your_tokens
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            registryHits.forEach { hit ->
                TokenSearchRow(
                    hit = hit,
                    hideBalances = hideBalances,
                    onClick = { onOpenAsset(hit.asset) },
                )
            }
        } else {
            Text(
                stringResource(R.string.globalsearch_not_recognised_add_token),
// Wave25: explicit full ink.
                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(Spacing.sm))
            HouseSecondaryButton(
                modifier = Modifier.fillMaxWidth(),
                label = stringResource(R.string.globalsearch_review_in_add_token),
                testTag = "global-search-paste-add",
                onClick = { onPasteAddToken(address) },
            )
        }
    }
}

/**
 * Batch 2: the one family search result. Combined held
 * amount as the value; tap expands to the exact chain
 * members (highest holding first, variant tagged), each
 * opening its own chain page.
 */
@Composable
private fun FamilySearchRow(
    hit: FamilyHit,
    hideBalances: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpenAsset: (AssetRow) -> Unit,
    onOpenNonEvm: (WalletViewModel.NonEvmUi) -> Unit,
) {
    val family = hit.family
    val primary = hit.unified?.primary
    SearchAssetRow(
        title = family.name,
        subtitle = family.symbol + " · " + androidx.compose.ui.res.pluralStringResource(
            R.plurals.portfolio_chains_count, family.chainCount, family.chainCount,
        ),
        value = hit.unified?.takeIf { it.totalAmount.signum() > 0 || hideBalances }?.let {
            BalancePrivacy.mask(
                com.bawa.wallet.ui.formatTokenAmount(
                    it.totalAmount.movePointRight(18).toBigInteger(), 18, family.symbol,
                ),
                hideBalances,
            )
        },
        testTag = "global-search-family-" + family.id,
        // Wave32: family expander state + chevron.
        expanded = expanded,
        onClick = onToggle,
        leading = {
            TokenIconWithBadge(
                symbol = family.symbol,
                chainId = primary?.chainId ?: hit.members.firstOrNull()?.record?.chainId ?: 1L,
                contract = primary?.evm?.contract
                    ?: hit.members.firstOrNull()?.record?.contract,
                dexImageUrl = primary?.evm?.iconUrl,
            )
        },
    )
    if (expanded) {
        Column(modifier = Modifier.padding(start = Spacing.lg)) {
            hit.members.forEach { member ->
                TokenSearchRow(
                    hit = member,
                    hideBalances = hideBalances,
                    onClick = { onOpenAsset(member.asset) },
                )
            }
            hit.nonEvmMembers.forEach { entry ->
                HouseRow(
                    title = entry.name,
                    subtitle = listOfNotNull(
                        entry.symbol,
                        AssetFamily.variantTagForNonEvm(entry.kind, entry.mint)?.let { tag ->
                            if (tag == "Bridged") {
                                stringResource(R.string.family_bridged)
                            } else {
                                stringResource(R.string.family_wrapped)
                            }
                        },
                    ).joinToString(" · "),
                    // Wave17: symbol/variant identity subtitle body strength.
                    subtitleStrong = true,
                    verticalPadding = Spacing.sm,
                    titleMaxLines = Int.MAX_VALUE, // Wave20: row identity title uncapped, row grows
                    testTag = "global-search-family-member-" + entry.kind +
                        (entry.mint?.let { "-$it" } ?: ""),
                    onClick = { onOpenNonEvm(entry) },
                    leading = {
                        TokenIcon(
                            symbol = entry.symbol,
                            chainId = AssetFamily.memberForNonEvm(entry.kind, entry.mint)
                                ?.chainId ?: -2L,
                            contract = entry.mint,
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun TokenSearchRow(
    hit: TokenHit,
    hideBalances: Boolean,
    onClick: () -> Unit,
) {
    val record = hit.record
    SearchAssetRow(
        title = record.name,
        subtitle = listOfNotNull(
            com.bawa.wallet.ui.MoneyScreensPolicy.receiveRowSubtitle(
                record.name, record.symbol,
                Chain.byIdOrNull(record.chainId)?.name ?: stringResource(R.string.globalsearch_chain_n, record.chainId),
            ),
            AssetFamily.variantTagForEvm(record.chainId, record.contract)?.let { tag ->
                if (tag == "Bridged") {
                    stringResource(R.string.family_bridged)
                } else {
                    stringResource(R.string.family_wrapped)
                }
            },
        ).joinToString(" · ").takeIf { it.isNotEmpty() },
        value = if (record.held) {
            BalancePrivacy.mask(hit.asset.balanceText, hideBalances)
        } else {
            null
        },
        testTag = "global-search-token-${record.key}",
        onClick = onClick,
        leading = {
            TokenIconWithBadge(
                symbol = record.symbol,
                chainId = record.chainId,
                contract = record.contract,
                dexImageUrl = record.iconUrl,
            )
        },
    )
}

@Composable
private fun MarketCandidateRow(
    candidate: MarketTokenCandidate,
    warning: GlobalSearchPolicy.MarketWarning =
        GlobalSearchPolicy.MarketWarning.NONE,
    fiatCurrency: FiatCurrency,
    fxRate: BigDecimal,
    onClick: () -> Unit,
) {
    // PEPE search fix: a Solana candidate (sentinel -2)
    // names its network and takes the SPL disc (-3), not
    // the SOL brand mark (-2) or a "Chain -2" label.
    val isSolana = candidate.chainId ==
        com.bawa.wallet.tokens.TokenRepository.SOLANA_CHAIN_ID
    SearchAssetRow(
        title = candidate.name,
        // BH-007/708/803: identity warning rides the
        // subtitle (symbol · chain · Unverified) — an
        // impostor/wrong-chain row is never unlabelled.
        subtitle = listOfNotNull(
            candidate.symbol,
            com.bawa.wallet.ui.MoneyScreensPolicy.receiveRowSubtitle(
                candidate.name, candidate.symbol,
                if (isSolana) {
                    stringResource(R.string.portfolio_solana)
                } else {
                    Chain.byIdOrNull(candidate.chainId)?.name
                        ?: stringResource(R.string.globalsearch_chain_n, candidate.chainId)
                },
            ),
            when (warning) {
                GlobalSearchPolicy.MarketWarning.NONE -> null
                GlobalSearchPolicy.MarketWarning.UNVERIFIED ->
                    stringResource(R.string.globalsearch_unverified)
                GlobalSearchPolicy.MarketWarning.PRICE_DIFFERS ->
                    stringResource(R.string.globalsearch_price_differs)
            },
        ).joinToString(" · "),
        value = candidate.priceUsd?.let { price -> formatUsdPrice(price, fiatCurrency, fxRate) },
        change = candidate.changeH24,
        testTag = "global-search-market-" +
            GlobalSearchPolicy.tokenKey(candidate.chainId, candidate.contract),
        onClick = onClick,
        leading = {
            TokenIcon(
                symbol = candidate.symbol,
                chainId = if (isSolana) -3L else candidate.chainId,
                contract = candidate.contract,
                dexImageUrl = candidate.imageUrl,
            )
        },
    )
}

@Composable
private fun TrendingRow(
    hit: TrendingHit,
    fiatCurrency: FiatCurrency,
    fxRate: BigDecimal,
    onClick: () -> Unit,
) {
    val pool = hit.pool
    SearchAssetRow(
        title = pool.baseName,
        subtitle = "${pool.baseSymbol} · ${pool.poolName} · " +
            (Chain.byIdOrNull(pool.chainId)?.name ?: stringResource(R.string.globalsearch_chain_n, pool.chainId)),
        value = pool.priceUsd?.let { formatUsdPrice(it, fiatCurrency, fxRate) },
        testTag = "global-search-trending-${GlobalSearchPolicy.trendingKeySuffix(pool)}",
        onClick = onClick,
        leading = {
            TokenIcon(
                symbol = pool.baseSymbol,
                chainId = pool.chainId,
                contract = pool.baseContract,
                dexImageUrl = pool.imageUrl,
            )
        },
    )
}

// Recents, holdings and market prices use the same columns. A long balance
// gets the next line instead of measuring the token name down to zero.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchAssetRow(
    title: String,
    subtitle: String?,
    value: String?,
    change: BigDecimal? = null,
    testTag: String,
    expanded: Boolean? = null,
    onClick: () -> Unit,
    leading: @Composable () -> Unit,
) {
    val expandedText = stringResource(R.string.house_expanded)
    val collapsedText = stringResource(R.string.house_collapsed)
    Row(
        // Wave39: disc/chevron align first line at large font.
        verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().testTag(testTag)
            // Wave31: search row ripple clipped to
            // card radius + paired onSurface ink.
            .clip(MaterialTheme.shapes.medium)
            .clickable(
                interactionSource = null,
                indication = androidx.compose.material3.ripple(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                role = Role.Button, onClick = onClick,
            )
            .semantics(mergeDescendants = true) {
                if (expanded != null) {
                    stateDescription =
                        if (expanded) expandedText else collapsedText
                }
            }
            .heightIn(min = SizeTokens.RowMinHeight).padding(vertical = Spacing.sm),
    ) {
        leading()
        Spacer(Modifier.width(Spacing.md))
        HouseValuePair(
            modifier = Modifier.weight(1f),
            leading = {
                Column {
                    // Wave19: search row title identity
                    // wraps whole, row grows.
                    Text(title, color = MaterialTheme.colorScheme.onSurface, /* Wave25 explicit full ink */ style = MaterialTheme.typography.titleMedium,
                        maxLines = Int.MAX_VALUE, overflow = TextOverflow.Ellipsis)
                    if (subtitle != null) {
                        // Wave21: symbol/pool/chain identity
                        // subtitle uncapped, row grows.
                        Text(subtitle, style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = Int.MAX_VALUE, overflow = TextOverflow.Ellipsis)
                    }
                }
            },
            trailing = {
                Column(horizontalAlignment = Alignment.End) {
                    if (value != null) {
                        // VA-20: balance/price value — tabular.
                        // Wave39: value money uncapped.
                        Text(value, color = MaterialTheme.colorScheme.onSurface, /* Wave25 explicit full ink */ style = MaterialTheme.typography.bodyMedium.asFigures(), textAlign = TextAlign.End, maxLines = Int.MAX_VALUE)
                    }
                    if (change != null) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.End)) {
                            ChangePill(change)
                            Text(stringResource(R.string.common_24h), style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            },
        )
        if (expanded != null) {
            Spacer(Modifier.width(Spacing.xs))
            Icon(
                if (expanded) {
                    AppIcons.ChevronUpOutline
                } else {
                    AppIcons.ChevronDownOutline
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(SizeTokens.GlyphSmall),
            )
        }
    }
}

@Composable
private fun ActivitySearchRow(entry: FeedEntry, onClick: () -> Unit) {
    val item = entry.item
    HouseRow(
        title = "${ActivityFeed.verbFor(item.direction)} " +
            ActivityFeed.symbolFor(item, entry.chain),
        subtitle = "${entry.chain.name} · " +
            (item.counterparty?.let { AddressFormat.preview(it) } ?: "—"),
        titleMaxLines = Int.MAX_VALUE, // Wave20: row identity title uncapped, row grows
        testTag = "global-search-activity-${item.chainId}-${item.hash}",
        // Wave17: chain/counterparty identity subtitle body strength.
        subtitleStrong = true,
        onClick = onClick,
        leading = {
            // Connect3h visual B3: a real direction disc
            // (the Activity row species), not a blank
            // alignment spacer.
            Box(
                modifier = Modifier
                    .size(com.bawa.wallet.ui.theme.SizeTokens.IconDisc)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(
                        MaterialTheme.colorScheme.primary.copy(
                            alpha = com.bawa.wallet.ui.theme.AlphaTokens.TintStrong,
                        ),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                // Wave30: Box ground content ink explicit.
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.primary,
                ) {
                androidx.compose.material3.Icon(
                    when (item.direction) {
                        com.bawa.wallet.history.Direction.IN ->
                            AppIcons.ArrowDownOutline
                        com.bawa.wallet.history.Direction.SELF ->
                            AppIcons.SwapOutline
                        else -> AppIcons.ArrowUpOutline
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(
                        com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
                    ),
                )
                }
            }
        },
    )
}

@Composable
private fun ContactSearchRow(
    record: GlobalSearchPolicy.ContactRecord,
    onClick: () -> Unit,
) {
    HouseRow(
        title = record.name,
        subtitle = if (record.isAccount) {
            stringResource(R.string.globalsearch_your_account, AddressFormat.preview(record.address))
        } else {
            AddressFormat.preview(record.address)
        },
        titleMaxLines = Int.MAX_VALUE, // Wave20: row identity title uncapped, row grows
        testTag = "global-search-contact-${record.address.lowercase()}",
        // Wave17: account/address identity subtitle body strength.
        subtitleStrong = true,
        onClick = onClick,
        leading = { ContactIdenticon(record.address, SizeTokens.IconDisc) },
    )
}

@Composable
private fun CollectibleSearchRow(chain: Chain, item: NftItem, onClick: () -> Unit) {
    // JOB5-WAVE2H (F-07): a failed bounded load falls back
    // to the #shortId thumb, as the gallery's rows do.
    var loadFailed by remember(item.imageUrl) { mutableStateOf(false) }
    HouseRow(
        title = item.displayName,
        subtitle = stringResource(R.string.globalsearch_collectible_on_chain, item.collectionName ?: stringResource(R.string.globalsearch_collectible), chain.name),
        titleMaxLines = Int.MAX_VALUE, // Wave20: row identity title uncapped, row grows
        // Wave17: collection/chain identity subtitle body strength.
        subtitleStrong = true,
        testTag = "global-search-collectible-${chain.chainId}-" +
            "${item.contract.lowercase()}-${item.tokenId}",
        onClick = onClick,
        leading = {
    Box(
        modifier = Modifier.size(SizeTokens.IconDisc)
            .clip(MaterialTheme.shapes.small)
            .background(
                com.bawa.wallet.ui.theme.ChainColors.forChain(chain.chainId)
                    .copy(alpha = com.bawa.wallet.ui.theme.ChainColors.TintAlpha),
            ),
        contentAlignment = Alignment.Center,
    ) {
        // Wave30: Box ground content ink explicit.
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onSurface,
        ) {
        if (NftMediaPolicy.classify(item) == NftMediaState.REMOTE && !loadFailed) {
            AsyncImage(
                // JOB5-WAVE2H (F-07): the QA-009 bounded
                // request, shared with the Collectibles
                // grid — pre-fix this row decoded unbounded
                // (the ~98 MB camera-JPEG stall) and a
                // failed load left the thumb silently blank.
                model = nftImageRequest(NftMedia.resolve(item.imageUrl), 128),
                // the external model audit: decorative — merged row title is this displayName.
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onError = { loadFailed = true },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                "#${item.shortId}",
                // Wave17: NFT id identity body strength.
                  style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        }
    }
        },
    )
}

@Composable
private fun DappSearchRow(entry: DappEntry, onClick: () -> Unit) {
    HouseRow(
        title = entry.name,
        subtitle = entry.host,
        titleMaxLines = Int.MAX_VALUE, // Wave20: row identity title uncapped, row grows
        testTag = "global-search-dapp-${entry.id}",
        // Wave17: host trust identity subtitle body strength.
        subtitleStrong = true,
        onClick = onClick,
        leading = { DappDisc(entry) },
    )
}

@Composable
private fun ActionSearchRow(
    action: GlobalSearchPolicy.SearchAction,
    onClick: () -> Unit,
) {
    // TITLE-ONLY (8 Dec 2026): the policy's subtitle stays
    // catalogue documentation; the row renders the title.
    HouseRow(
        title = action.title,
        chevron = true,
        titleMaxLines = Int.MAX_VALUE, // Wave20: row identity title uncapped, row grows
        testTag = "global-search-action-${action.id}",
        onClick = onClick,
        leading = {
            // Connect3h visual B3: menu disc with the
            // destination's glyph, not a blank spacer.
            HouseMenuDisc(
                icon = when (action.id) {
                    "approvals", "defense" -> AppIcons.ShieldCheck
                    "discover" -> AppIcons.GlobeOutline
                    "activity" -> AppIcons.Clock
                    "accounts" -> AppIcons.WalletOutline
                    "add-token" -> AppIcons.AddOutline
                    "scan" -> AppIcons.QrCode
                    "settings-networks" -> AppIcons.LinkOutline
                    "settings-autolock", "settings-password",
                    "settings-recovery" -> AppIcons.Key
                    "settings-privacy" -> AppIcons.Eye
                    "settings-appearance" -> AppIcons.PaletteOutline
                    "settings-address-book" -> AppIcons.Users
                    else -> AppIcons.SettingsOutline
                },
                discColor = MaterialTheme.colorScheme.primary,
            )
        },
    )
}
