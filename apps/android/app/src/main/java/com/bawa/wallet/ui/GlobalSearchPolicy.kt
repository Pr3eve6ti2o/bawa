package com.bawa.wallet.ui

import com.bawa.wallet.market.MarketTokenCandidate
import com.bawa.wallet.market.SearchQuery
import com.bawa.wallet.market.TrendingPool
import com.bawa.wallet.tokens.TokenRepository

/**
 * G27 (gap audit A12, GPT-05 §4): the pure decisions behind
 * global search. The audit's shape governs: **Your tokens**
 * (holdings + the pin-verified registry, searched locally)
 * first, then **Market matches** (DexScreener search,
 * pair-backed candidates deduped by chain + token address) —
 * the second section is never labelled "All tokens". An exact
 * address paste resolves to a candidate, never an auto-add.
 * Trending is pool activity and is labelled that way.
 *
 * The parent brief's wider groups (activity, contacts,
 * collectibles, dapps, actions) sit AFTER the audit's two
 * token sections and are local-only: they search data the app
 * already holds (the loaded activity feed, the address book,
 * the loaded gallery, the bundled Discover catalogue, a static
 * destination catalogue) with the same match discipline those
 * surfaces already use — ActivitySearch's for activity,
 * DiscoverCatalog.filter's for dapps, filterNftCollections'
 * for collectibles. Nothing in this file fetches anything;
 * the one network call search makes (DexScreener) is issued
 * by the ViewModel for a settled query, never per keystroke.
 */
object GlobalSearchPolicy {

    /** Result groups, in render order. */
    enum class Group {
        YOUR_TOKENS, MARKET_MATCHES, ACTIVITY, CONTACTS, COLLECTIBLES, DAPPS, ACTIONS,
    }

    /** Per-group row caps: search is a finder, not a second
     *  copy of each surface — the full lists live on their own
     *  screens, one tap past the result. */
    fun capFor(group: Group): Int = when (group) {
        Group.YOUR_TOKENS -> 12
        Group.MARKET_MATCHES -> 10
        Group.ACTIVITY -> 5
        Group.CONTACTS -> 6
        Group.COLLECTIBLES -> 6
        Group.DAPPS -> 6
        Group.ACTIONS -> 6
    }

    /** The section order sections render in (present groups only). */
    fun sectionOrder(present: Set<Group>): List<Group> =
        Group.entries.filter { it in present }

    // ---------- token identity ----------

    /**
     * The one key shape for a token everywhere in search
     * (recents, dedupe, local records): `chainId:contract` with
     * the contract lowercased, or `chainId:native` for the
     * chain's coin. PEPE search fix: a Solana candidate
     * (sentinel -2) keys by its mint EXACTLY — base58 is
     * case-sensitive, and lowercasing would collide distinct
     * mints and corrupt the dedupe/LazyColumn identity.
     */
    fun tokenKey(chainId: Long, contract: String?): String =
        if (chainId == TokenRepository.SOLANA_CHAIN_ID && contract != null) {
            "$chainId:$contract"
        } else {
            "$chainId:${contract?.lowercase() ?: "native"}"
        }

    // Batch 1: Solana selections record too — the -2
    // sentinel with its exact-case base58 mint. Before,
    // SPL taps silently never entered recents.
    private val TOKEN_KEY = Regex(
        """^(\d+:(0x[0-9a-f]{40}|native)|-2:[1-9A-HJ-NP-Za-km-z]{32,44})$""",
    )

    /**
     * True only for a well-formed token key. The recents store
     * accepts nothing else, which is what makes GPT-05 §4's
     * "raw wallet-address queries are not persisted" a
     * construction rule rather than a promise: an address is
     * not a token key, so it cannot be recorded.
     */
    fun isTokenKey(key: String): Boolean = TOKEN_KEY.matches(key)

    /** A neutral local token the search can match and rank. */
    data class LocalTokenRecord(
        val key: String,
        val chainId: Long,
        val contract: String?,
        val symbol: String,
        val name: String,
        val held: Boolean,
        val registryVerified: Boolean,
        // BH-513: held value for Your-tokens ordering
        // (largest holding first at equal rank).
        val usdValue: java.math.BigDecimal? = null,
        // RP2-3: the held row's DexScreener pair image, when
        // the price flow surfaced one — TokenIcon's fallback
        // source. Registry/paste records leave it null.
        val iconUrl: String? = null,
        val decimals: Int = 18,
    )

    /**
     * Match rank for a local token, or null for no match:
     * exact symbol (0) beats symbol prefix (1), name prefix (2),
     * then any containment in symbol or name (3). Address
     * containment is deliberately NOT a text match — a pasted
     * address is the exact-paste path's job, not a fuzzy hit.
     */
    fun tokenRank(
        symbol: String,
        name: String,
        query: String,
        allowFuzzy: Boolean = true,
    ): Int? {
        // PEPE search fix: "$PEPE" / " PEPE " rank as "PEPE"
        // locally too, not only on the market leg.
        val q = SearchQuery.normalize(query).lowercase()
        if (q.isEmpty()) return null
        val s = SearchQuery.normalizeSymbol(symbol).lowercase()
        val n = name.lowercase()
        return when {
            s == q -> 0
            s.startsWith(q) -> 1
            n.startsWith(q) -> 2
            s.contains(q) || n.contains(q) -> 3
            // Batch 5: one-edit typo of a local token
            // (etherum/bitcon/solanna) — native majors have
            // no market candidate to rescue them, so the
            // local index itself must forgive the typo.
            // Rank 4: below every real textual match.
            allowFuzzy && q.length >= 4 && (
                SearchQuery.editDistance(q, s, 1) <= 1 ||
                    n.split(' ', '-').any {
                        it.isNotEmpty() &&
                            SearchQuery.editDistance(q, it, 1) <= 1
                    }
                ) -> 4
            else -> null
        }
    }

    /**
     * Your tokens for [query]: matched, then ordered by rank,
     * held before unheld at equal rank (your money first), then
     * name. Deterministic — the same inputs always render the
     * same list.
     */
    fun searchLocalTokens(
        records: List<LocalTokenRecord>,
        query: String,
    ): List<LocalTokenRecord> =
        records.mapNotNull { record ->
            tokenRank(record.symbol, record.name, query)?.let { rank -> rank to record }
        }.sortedWith(
            compareBy<Pair<Int, LocalTokenRecord>> { it.first }
                .thenByDescending { it.second.held }
                // BH-513: holdings by value, not name —
                // the largest holding was not first.
                .thenByDescending {
                    it.second.usdValue ?: java.math.BigDecimal.ZERO
                }
                .thenBy { it.second.name.lowercase() }
                .thenBy { it.second.key },
        ).map { it.second }.take(capFor(Group.YOUR_TOKENS))

    /**
     * Batch 2: family match rank — the family symbol/name,
     * or any member's own symbol, chain or variant tag
     * ("USDT0", "Base", "bridged" all find their family).
     * One family result replaces the per-chain singles.
     */
    fun familyRank(family: AssetFamily.Family, query: String): Int? {
        val ranks = mutableListOf<Int>()
        tokenRank(family.symbol, family.name, query)?.let { ranks += it }
        // Chain-name matching needs a real chain query
        // ("Base", "Arbitrum"): a 3-letter symbol query
        // ("ETH") must not pull every family with an
        // Ethereum member into the results.
        val chainQuery = SearchQuery.normalize(query).length >= 4
        for (member in family.members) {
            val tag = AssetFamily.variantTag(member.variant) ?: ""
            tokenRank(
                member.memberSymbol,
                tag + " " + family.name,
                query,
            )?.let { ranks += it }
            if (chainQuery) {
                tokenRank("", member.chainName, query, allowFuzzy = false)
                    ?.let { ranks += it }
            }
        }
        return ranks.minOrNull()
    }

    /**
     * The audit's dedupe rule: a market candidate whose chain +
     * address is already a local token (held or registry) is
     * dropped from Market matches — it renders once, in Your
     * tokens, with its verified identity. Candidates are also
     * deduped among themselves (first wins; the parser already
     * keeps the deepest backing per token, so this is a
     * belt-and-braces pass over the same key).
     */
    fun dedupeMarket(
        localKeys: Set<String>,
        candidates: List<MarketTokenCandidate>,
    ): List<MarketTokenCandidate> {
        val seen = HashSet<String>()
        return candidates.filter { candidate ->
            val key = tokenKey(candidate.chainId, candidate.contract)
            key !in localKeys && seen.add(key)
        }.take(capFor(Group.MARKET_MATCHES))
    }

    // ---------- market row identity warnings ----------

    enum class MarketWarning { NONE, UNVERIFIED, PRICE_DIFFERS }

    /** Proven identity: CoinGecko canonical rank, bundled
     *  registry, known SPL mint, or a verified canonical
     *  contract (PEPE/SHIB/LINK…). Never a claimed name. */
    fun isProvenMarketCandidate(candidate: MarketTokenCandidate): Boolean =
        candidate.canonicalRank != null ||
            com.bawa.wallet.tokens.TokenRegistry
                .find(candidate.chainId, candidate.contract) != null ||
            candidate.contract in
            com.bawa.wallet.nonevm.SplTokens.KNOWN_MINTS ||
            com.bawa.wallet.market.CoinGeckoPolicy
                .idForEvm(candidate.chainId, candidate.contract) != null

    /**
     * BH-007/504/708/803: the warning a market row wears.
     * An unproven row is labelled when identity is in doubt:
     * its symbol clashes with another row, it claims a
     * lexicon major's symbol/name (wrong-chain SUI/NEAR/
     * AVAX/ETH rows leading Market), or its price differs
     * 10x+ from a proven same-symbol row (MOG $0.05 beside
     * real $0.0₇5244). Proven rows never wear it.
     */
    fun marketWarning(
        candidate: MarketTokenCandidate,
        all: List<MarketTokenCandidate>,
    ): MarketWarning {
        if (isProvenMarketCandidate(candidate)) return MarketWarning.NONE
        val provenTwin = all.firstOrNull { other ->
            other !== candidate &&
                other.symbol.equals(candidate.symbol, ignoreCase = true) &&
                isProvenMarketCandidate(other) &&
                other.priceUsd != null && candidate.priceUsd != null
        }
        if (provenTwin != null) {
            val ratio = candidate.priceUsd!!.divide(
                provenTwin.priceUsd!!, 8, java.math.RoundingMode.HALF_UP,
            )
            if (ratio >= java.math.BigDecimal.TEN ||
                ratio <= java.math.BigDecimal("0.1")
            ) {
                return MarketWarning.PRICE_DIFFERS
            }
        }
        val clash = all.any { other ->
            other !== candidate &&
                other.symbol.equals(candidate.symbol, ignoreCase = true)
        }
        val claimsMajor = com.bawa.wallet.market.CoinGeckoPolicy
            .LEXICON.any { coin ->
                coin.symbol.equals(candidate.symbol, ignoreCase = true) ||
                    coin.name.equals(candidate.name.trim(), ignoreCase = true)
            }
        return if (clash || claimsMajor) {
            MarketWarning.UNVERIFIED
        } else {
            MarketWarning.NONE
        }
    }

    /**
     * BH-803: the "Some sources didn't answer" banner.
     * Shown only when the failure could change what the
     * user should trust: no proven candidate in the list
     * (canonical identity may be the missing piece) — not
     * on every query where a redundant leg rate-limited
     * while canonical + market rows answered fine. Empty
     * results keep the banner (partial empty is not proof
     * of nothing).
     */
    fun showSourcesBanner(
        partialFailure: Boolean,
        candidates: List<MarketTokenCandidate>,
    ): Boolean = partialFailure &&
        candidates.none { isProvenMarketCandidate(it) }

    // ---------- trending ----------

    /**
     * QA-001: the trending row's identity suffix —
     * `chainId-poolAddress`. Trending routinely lists several
     * pools for the SAME base token on one chain (token/WBNB
     * and token/USDT), so the base contract cannot key a row:
     * keyed that way, the landing's LazyColumn threw
     * "Key … was already used" and crashed search on open.
     * The pool's own address is unique per pool. A payload
     * that omits it falls back to the base contract, and
     * [dedupeTrending] by this same key still guarantees the
     * rendered keys are unique — worst case a row fewer,
     * never a crash.
     */
    fun trendingKeySuffix(pool: TrendingPool): String =
        "${pool.chainId}-${pool.poolAddress ?: pool.baseContract}"

    /** The LazyColumn key for a trending row. */
    fun trendingRowKey(pool: TrendingPool): String = "trend-${trendingKeySuffix(pool)}"

    /**
     * QA-001: first-wins de-duplication by [trendingRowKey],
     * order preserved — the deterministic pass that makes
     * duplicate LazyColumn keys impossible by construction.
     */
    fun dedupeTrending(pools: List<TrendingPool>): List<TrendingPool> =
        pools.distinctBy { trendingRowKey(it) }

    // ---------- exact paste ----------

    private val EVM_ADDRESS = Regex("""^0x[0-9a-fA-F]{40}$""")

    /**
     * The exact-paste candidate: the trimmed query IS a full
     * EVM address (returned lowercased), or null. A partial
     * address is not a candidate — it falls through to ordinary
     * text search and finds nothing address-shaped, which is
     * the honest outcome.
     */
    fun exactAddress(query: String): String? {
        val q = query.trim()
        return if (EVM_ADDRESS.matches(q)) q.lowercase() else null
    }

    /**
     * BH-304/503: the query is address-shaped but not a
     * full address ("0x123", a truncated paste
     * "0x69825081", an over-long hex string). It gets a
     * plain diagnosis and no market search — before, it
     * returned unrelated market rows (rust/Peezy/Arrky
     * under a partial PEPE paste).
     */
    fun isPartialAddress(query: String): Boolean {
        val q = query.trim()
        if (!q.startsWith("0x", ignoreCase = true)) return false
        val hex = q.drop(2)
        return hex.isNotEmpty() &&
            hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' } &&
            hex.length != 40
    }

    /**
     * PEPE search fix: the paste card's hits come from the
     * WHOLE local index (held + custom + registry), not the
     * registry alone — pasting the contract of a held or
     * user-added PEPE previously read "Not recognised"
     * unless the bundled registry knew it. Record order is
     * preserved (the caller builds held first), natives
     * (contract null) never match, and the address compare
     * is case-insensitive (EVM identity).
     */
    fun pasteHits(
        records: List<LocalTokenRecord>,
        address: String,
    ): List<LocalTokenRecord> =
        records.filter { record ->
            // Batch 1: a Solana mint is case-sensitive —
            // exact match only; EVM identity is not.
            if (record.chainId == TokenRepository.SOLANA_CHAIN_ID) {
                record.contract == address
            } else {
                record.contract?.equals(address, ignoreCase = true) == true
            }
        }

    private val SOLANA_MINT = Regex("""^[1-9A-HJ-NP-Za-km-z]{32,44}$""")

    /**
     * Batch 1: the exact-paste Solana mint — the trimmed
     * query IS a base58 mint (case preserved), or null.
     * Before, a mint paste rode text search and could read
     * as no-results; now it gets the paste candidate card
     * and the Add Token Solana flow, exactly like an EVM
     * contract paste.
     */
    fun exactSolanaMint(query: String): String? {
        val q = query.trim()
        return if (SOLANA_MINT.matches(q)) q else null
    }

    // ---------- recents ----------

    const val RECENTS_CAP = 10

    /**
     * Records a selection: most-recent-first, deduped, capped.
     * Only token keys are recordable — [isTokenKey] gates the
     * store, and this function refuses anything else too, so a
     * raw address can never enter the list through any path.
     */
    fun recordRecent(current: List<String>, key: String): List<String> {
        if (!isTokenKey(key)) return current
        return (listOf(key) + current.filter { it != key }).take(RECENTS_CAP)
    }

    fun removeRecent(current: List<String>, key: String): List<String> =
        current.filter { it != key }

    // ---------- contacts ----------

    /** A neutral contact/account record for the Contacts group. */
    data class ContactRecord(
        val name: String,
        val address: String,
        /** True for one of the user's own derived accounts. */
        val isAccount: Boolean,
        /** BIP-44 index when [isAccount], else null. */
        val accountIndex: Int?,
    )

    /**
     * Contacts match on name or address containment (the
     * address book's own fields — nothing else about a contact
     * exists to search). Name hits rank before address hits;
     * own accounts and address-book entries interleave by name
     * within a rank.
     */
    fun searchContacts(
        records: List<ContactRecord>,
        query: String,
    ): List<ContactRecord> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return records.mapNotNull { record ->
            val rank = when {
                record.name.lowercase().contains(q) -> 0
                record.address.lowercase().contains(q) -> 1
                else -> return@mapNotNull null
            }
            rank to record
        }.sortedWith(
            compareBy<Pair<Int, ContactRecord>> { it.first }
                .thenBy { it.second.name.lowercase() }
                .thenBy { it.second.address },
        ).map { it.second }.take(capFor(Group.CONTACTS))
    }

    // ---------- collectibles ----------

    /**
     * The U10 collectibles discipline, restated for one item:
     * a hit on the collection's name/symbol, the item's own
     * name, or its token ID. (filterNftCollections keeps whole
     * collections on a name hit; search flattens to the items
     * themselves, so the match is per item here.)
     */
    fun collectibleMatches(
        collectionName: String?,
        collectionSymbol: String?,
        itemName: String?,
        tokenId: String,
        query: String,
    ): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return false
        return (collectionName ?: "").contains(q, ignoreCase = true) ||
            (collectionSymbol ?: "").contains(q, ignoreCase = true) ||
            (itemName ?: "").contains(q, ignoreCase = true) ||
            tokenId.contains(q, ignoreCase = true)
    }

    // ---------- actions ----------

    /** Where an action result lands. */
    sealed interface ActionRoute {
        data object Approvals : ActionRoute
        data object Discover : ActionRoute
        data object Defense : ActionRoute
        data object Activity : ActionRoute
        data object Accounts : ActionRoute
        data object AddToken : ActionRoute
        data object Scan : ActionRoute

        /** A section inside the Settings screen, scrolled to. */
        data class SettingsSection(val key: String) : ActionRoute
    }

    data class SearchAction(
        val id: String,
        val title: String,
        val subtitle: String,
        val keywords: List<String>,
        val route: ActionRoute,
    )

    /**
     * The static destination catalogue: every destination the
     * app's own navigation exposes, plus the Settings screen's
     * in-page sections. Titles/subtitles mirror the Settings
     * rows' own words where a row exists, so search never
     * promises a destination under a name the app doesn't use.
     */
    val ACTIONS: List<SearchAction> = listOf(
        SearchAction(
            "approvals", "Token approvals", "See and revoke what dapps may spend",
            listOf("approvals", "approve", "revoke", "allowance", "spend", "permissions"),
            ActionRoute.Approvals,
        ),
        SearchAction(
            "discover", "Browser", "Reviewed dapp directory",
            listOf("discover", "dapps", "directory", "browse", "apps"),
            ActionRoute.Discover,
        ),
        SearchAction(
            "defense", "Defense System", "What the wallet checks, and the last results",
            listOf("defense", "security", "screening", "safety", "checks"),
            ActionRoute.Defense,
        ),
        SearchAction(
            "activity", "Activity", "Built-in networks' transactions in one feed",
            listOf("activity", "history", "transactions", "feed"),
            ActionRoute.Activity,
        ),
        SearchAction(
            "accounts", "Accounts", "Switch, add or rename accounts",
            listOf("accounts", "account", "switch account", "add account", "rename"),
            ActionRoute.Accounts,
        ),
        SearchAction(
            "add-token", "Add token", "Add a token by its contract address",
            listOf("add token", "import token", "custom token", "contract"),
            ActionRoute.AddToken,
        ),
        SearchAction(
            "scan", "Scan QR code", "Scan a payment request",
            listOf("scan", "qr", "camera", "code"),
            ActionRoute.Scan,
        ),
        SearchAction(
            "settings-networks", "Networks", "Built-in chains and your custom networks",
            listOf("networks", "network", "custom network", "rpc", "chain", "chains"),
            ActionRoute.SettingsSection("networks"),
        ),
        SearchAction(
            "settings-autolock", "Auto-lock", "How long before the wallet locks itself",
            listOf("auto-lock", "autolock", "lock", "timeout", "immediately"),
            ActionRoute.SettingsSection("auto-lock"),
        ),
        SearchAction(
            "settings-privacy", "Privacy", "Hide balances and the display currency",
            listOf(
                "privacy", "hide balances", "hidden", "currency",
                "display currency", "fiat", "inr", "eur", "gbp", "usd",
            ),
            ActionRoute.SettingsSection("privacy"),
        ),
        SearchAction(
            "settings-appearance", "Appearance", "System, light, dark or night",
            listOf("appearance", "theme", "dark", "light", "dark mode"),
            ActionRoute.SettingsSection("appearance"),
        ),
        SearchAction(
            "settings-password", "Change password", "Set a new wallet password",
            listOf("password", "change password", "passcode"),
            ActionRoute.SettingsSection("change-password"),
        ),
        SearchAction(
            "settings-recovery", "Recovery phrase", "Reveal your phrase behind your password",
            listOf("recovery phrase", "recovery", "seed", "seed phrase", "backup", "mnemonic", "phrase"),
            ActionRoute.SettingsSection("recovery-phrase"),
        ),
        SearchAction(
            "settings-address-book", "Address book", "Names for addresses you send to",
            listOf("address book", "contacts", "contact", "addresses"),
            ActionRoute.SettingsSection("address-book"),
        ),
    )

    /**
     * Actions match on title or keyword containment. Title
     * prefix beats title containment beats keyword hits, so
     * "add" surfaces Add token before anything merely
     * mentioning an address.
     */
    fun searchActions(query: String): List<SearchAction> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return ACTIONS.mapNotNull { action ->
            val title = action.title.lowercase()
            val rank = when {
                title.startsWith(q) -> 0
                title.contains(q) -> 1
                action.keywords.any { it == q } -> 2
                action.keywords.any { it.contains(q) } -> 3
                else -> return@mapNotNull null
            }
            rank to action
        }.sortedWith(
            compareBy<Pair<Int, SearchAction>> { it.first }
                .thenBy { it.second.title.lowercase() },
        ).map { it.second }.take(capFor(Group.ACTIONS))
    }

    // ---------- empty state ----------

    enum class EmptyState {
        /** Not an empty state — results or the landing are showing. */
        NONE,

        /** A typed query matched nothing anywhere it searched. */
        NO_RESULTS,
    }

    /**
     * The market leg's phase FOR THE CURRENT QUERY — the
     * PEPE search fix's query-scoping. The ViewModel state
     * survives leaving/re-entering search and lags the
     * typed query by the debounce window, so a state that
     * belongs to another query (or Idle: no search started
     * yet for this one) is [PENDING], never settled. Before
     * this, Idle/stale during the 400 ms debounce rendered
     * "No results for PEPE" before any network call had
     * even started, and a previous query's Failed/Loading
     * card rendered under the new query.
     */
    enum class MarketPhase {
        /** Query too short to search (<2 normalised chars):
         *  local results only, never NO_RESULTS. */
        NOT_APPLICABLE,

        /** Debounce window or stale state from another
         *  query: this query's search has not answered. */
        PENDING,

        /** This query's search is in flight. */
        LOADING,

        /** This query's search failed (its own card). */
        FAILED,

        /** This query's search answered (maybe empty). */
        SETTLED,
    }

    /**
     * Pure phase decision from the raw state facts, so the
     * debounce/stale/<2-char rules are unit-pinned without
     * Compose or the ViewModel. [stateQuery] is null for
     * Idle; [loading]/[failed]/[results] name the state
     * kind. Query compare is on the normalised form, so
     * "$PEPE" typed over a settled "PEPE" is the same
     * search, not a stale one.
     */
    fun marketPhase(
        query: String,
        stateQuery: String?,
        loading: Boolean,
        failed: Boolean,
        results: Boolean,
    ): MarketPhase {
        val q = SearchQuery.normalize(query)
        if (q.length < 2) return MarketPhase.NOT_APPLICABLE
        if (stateQuery == null ||
            SearchQuery.normalize(stateQuery) != q
        ) {
            return MarketPhase.PENDING
        }
        return when {
            loading -> MarketPhase.LOADING
            failed -> MarketPhase.FAILED
            results -> MarketPhase.SETTLED
            else -> MarketPhase.PENDING
        }
    }

    /**
     * The one no-results decision: a settled query with
     * zero results in every group (and no exact-paste
     * candidate) is NO_RESULTS. PENDING/LOADING (debounce,
     * stale state, in flight), FAILED ("the market search
     * didn't answer" is a different fact, its own card)
     * and NOT_APPLICABLE (<2 chars) are never NO_RESULTS.
     */
    fun emptyState(
        query: String,
        totalResults: Int,
        hasPasteCandidate: Boolean,
        phase: MarketPhase,
    ): EmptyState =
        if (phase == MarketPhase.SETTLED &&
            SearchQuery.normalize(query).length >= 2 &&
            totalResults == 0 && !hasPasteCandidate
        ) {
            EmptyState.NO_RESULTS
        } else {
            EmptyState.NONE
        }

    /**
     * Settled-only shorthand kept for existing callers/tests:
     * a >=2-char query with zero results everywhere (and no
     * exact-paste candidate) is NO_RESULTS. A <2-char query
     * never is. UI code must use the phase overload — this
     * form cannot tell debounce/stale from settled.
     */
    fun emptyState(query: String, totalResults: Int, hasPasteCandidate: Boolean): EmptyState =
        emptyState(query, totalResults, hasPasteCandidate, MarketPhase.SETTLED)

    /**
     * BH-504: a market row opens the token page only when
     * decimals are known without guessing — a held row
     * (real balance/decimals) or a bundled-registry token
     * (on-chain-verified decimals, zero-balance row).
     * Anything else returns null and the caller keeps the
     * Add Token door, whose on-chain metadata read resolves
     * decimals before any Send/Swap surface sees the token.
     * Never fabricates 18dp.
     */
    fun marketDetailRow(
        candidate: MarketTokenCandidate,
        held: List<AssetRow>,
    ): AssetRow? {
        held.firstOrNull {
            it.chain.chainId == candidate.chainId &&
                it.contract?.equals(candidate.contract, ignoreCase = true) == true
        }?.let { return it }
        val info = com.bawa.wallet.tokens.TokenRegistry
            .find(candidate.chainId, candidate.contract) ?: return null
        val chain = com.bawa.wallet.chains.Chain
            .byIdOrNull(candidate.chainId) ?: return null
        return AssetRow(
            chain = chain,
            token = info,
            symbol = info.symbol,
            name = info.name,
            contract = info.contract,
            rawBalance = java.math.BigInteger.ZERO,
            decimals = info.decimals,
            usdPrice = candidate.priceUsd,
            usdValue = java.math.BigDecimal.ZERO,
            changeH24 = candidate.changeH24,
            iconUrl = candidate.imageUrl,
        )
    }
}
