package com.bawa.wallet.ui

import androidx.compose.ui.graphics.Color
import com.bawa.wallet.tokens.TokenInfo
import com.bawa.wallet.tokens.TokenRegistry
import com.bawa.wallet.ui.theme.ChainColors
import com.bawa.wallet.ui.theme.TokenAccentColors
import java.math.BigDecimal
import java.math.BigInteger
import java.text.Normalizer

/**
 * G9–G12: the token page's pure policies (gap audit §1.2,
 * GPT-02 SPEC as reference — the decisions below are the
 * app's own, recorded in the G9–G12 branch files). Everything
 * here is JVM-tested; the composables in Portfolio.kt only
 * wire real data into these functions and render what they
 * return. No policy invents a figure: every input is a value
 * the app actually holds.
 */

/** GPT-02 §6: token-supplied display text is never rendered raw. */
object TokenText {

    /**
     * Strips control characters and bidi overrides from a
     * token-supplied string (name/symbol from a contract or a
     * user-added token). A lookalike name's favourite tricks —
     * embedded RTL overrides that reorder the rendered string,
     * zero-width and control characters that hide differences —
     * do not survive this. Ordinary text passes through
     * byte-identical.
     */
    fun sanitize(raw: String): String = raw.filterNot { ch ->
        ch.code < 0x20 || ch.code == 0x7F ||
            ch.code in 0x202A..0x202E || // bidi embeddings/overrides
            ch.code in 0x2066..0x2069 || // bidi isolates
            ch.code == 0xFEFF // zero-width no-break space / BOM
    }
}

/**
 * UI2-8: the token page's refresh discipline. There is one
 * market loader (WalletViewModel.loadMarket); page entry,
 * range switches, the failure states' Retry control and
 * pull-to-refresh all run it — no trigger has its own fetch
 * path. The decisions here are the loader's publish shapes,
 * kept pure so the never-blank rule is JVM-pinned: a reload
 * of the page already on screen keeps its last-good snapshot
 * published while it runs, and a reload that lands no new
 * stats leaves that snapshot in place with the failure
 * marked on it (SectionFreshness badges old data whose
 * latest attempt failed, so the price and the chart stay on
 * screen and say so). First loads and range switches have
 * no matching snapshot and keep the blank loading publish
 * they have always had.
 */
object MarketRefreshPolicy {

    /** True when [prior] is the published state of the very page a load targets. */
    fun samePage(
        prior: AssetMarketUi?,
        assetKey: String,
        range: com.bawa.wallet.market.ChartRange,
    ): Boolean = prior != null && prior.assetKey == assetKey && prior.range == range

    /** A snapshot worth keeping on screen: it holds a price or a chart. */
    fun hasData(ui: AssetMarketUi): Boolean =
        ui.stats != null || ui.points.isNotEmpty()

    /**
     * DEEP-LEVEL F-06: the loadMarket sequence guard — the
     * searchMarket pattern. Key/range identity distinguishes
     * PAGES, not generations of the same page: two overlapping
     * loads for the same page both pass [samePage], so the
     * slower, older fetch could overwrite the newer result.
     * A load may publish only while its sequence number is
     * still the latest one issued.
     */
    fun isCurrentLoad(sequence: Int, latestSequence: Int): Boolean =
        sequence == latestSequence

    /**
     * What a load publishes while it runs: the kept snapshot,
     * still loading, when this load reloads the page on
     * screen and that page holds data; otherwise the blank
     * loading state (first load, range switch, a page whose
     * first load has not landed yet).
     */
    fun loadingState(
        prior: AssetMarketUi?,
        assetKey: String,
        range: com.bawa.wallet.market.ChartRange,
        cached: AssetMarketUi? = null,
    ): AssetMarketUi =
        if (prior != null && samePage(prior, assetKey, range) && hasData(prior)) {
            prior.copy(loading = true)
        } else if (cached != null && samePage(cached, assetKey, range) &&
            hasData(cached)
        ) {
            // Mega token-chart (split-second loading): the
            // page's last landed snapshot for this exact
            // key+range publishes instantly, still loading —
            // re-entry and range flip-back show the real
            // price/chart at once and refresh behind it,
            // instead of a blank skeleton flash while the
            // service-level caches answer underneath. The
            // snapshot keeps its own fetch stamps, so the
            // freshness line stays honest about its age.
            cached.copy(loading = true)
        } else {
            AssetMarketUi(
                assetKey, null, emptyList(), range, loading = true,
                statsOutcome = StatsOutcome.LOADING,
            )
        }

    /** Snapshot-cache key for one page+range. */
    fun snapshotKey(
        assetKey: String,
        range: com.bawa.wallet.market.ChartRange,
    ): String = "$assetKey|${range.name}"

    /** Bounded snapshot memory per market family. */
    const val MAX_SNAPSHOTS: Int = 24

    /**
     * Remember a landed snapshot for instant re-publish.
     * Only settled states with data are kept — a loading or
     * blank state must never evict a real snapshot, and a
     * failed-refresh badge is not replayed on re-entry (the
     * fresh load re-earns its own verdict). Oldest entries
     * evict first (insertion-ordered map).
     */
    fun rememberSnapshot(
        snapshots: LinkedHashMap<String, AssetMarketUi>,
        state: AssetMarketUi,
    ) {
        if (state.loading || !hasData(state)) return
        if (state.statsOutcome == StatsOutcome.FAILED) return
        val key = snapshotKey(state.assetKey, state.range)
        snapshots.remove(key)
        snapshots[key] = state
        while (snapshots.size > MAX_SNAPSHOTS) {
            snapshots.remove(snapshots.keys.first())
        }
    }

    /**
     * The publish for a reload whose stats fetch threw while
     * a last-good snapshot exists: the snapshot stays — same
     * stats, same stats fetch time — with the outcome marked
     * FAILED so its sections badge the failure against the
     * data's own time. A chart fetch that landed during the
     * same reload replaces the chart section (its points,
     * candles and fetch time, failure mark cleared); one
     * that failed leaves the prior chart under the failure
     * mark, and one that was never attempted leaves the
     * prior chart exactly as it was, its mark included.
     */
    fun failedRefreshState(
        prior: AssetMarketUi,
        points: List<com.bawa.wallet.market.ChartPoint>,
        candles: List<com.bawa.wallet.market.Candle>,
        chartLanded: Boolean,
        chartAttemptFailed: Boolean,
        fetchedAtMillis: Long,
        // QA-003: the reload's series was discarded by the
        // sanity gate — the mark replaces the prior chart's,
        // like the failure mark beside it.
        chartUnusable: Boolean = false,
        chartTooNew: Boolean = false,
        chartIsFallback: Boolean = false,
    ): AssetMarketUi = prior.copy(
        loading = false,
        statsOutcome = StatsOutcome.FAILED,
        points = if (chartLanded) points else prior.points,
        candles = if (chartLanded) candles else prior.candles,
        chartAtMillis = if (chartLanded) fetchedAtMillis else prior.chartAtMillis,
        chartFailed = if (chartLanded) false else chartAttemptFailed || prior.chartFailed,
        chartUnusable = if (chartLanded) chartUnusable else prior.chartUnusable,
        chartTooNew = if (chartLanded) chartTooNew else prior.chartTooNew,
        chartIsFallback = if (chartLanded) chartIsFallback else prior.chartIsFallback,
    )
}

/** G9 (T2): the identity row + Token identity sheet model. */
object TokenIdentityPolicy {

    enum class Verification { VERIFIED, NOT_VERIFIED, NATIVE }

    data class Identity(
        /** The row's main line: "{network} · Contract 0xA0b86991…3606eB48" or "Native asset on {network}". */
        val line: String,
        val verification: Verification,
        /** The status word shown beside the line; null for native assets (no claim to make). */
        val statusText: String?,
    )

    /** "0xA0b86991…3606eB48" — first 10 characters, last 8 (SA-30), of the checksummed address. */
    fun shortContract(contract: String): String =
        AddressFormat.preview(contract)

    /**
     * [registryMatch] is an exact chain+address match in the
     * pinned bundled registry — the ONLY thing that earns
     * "Address verified" (GPT-02 §6). A matching symbol or
     * logo never qualifies.
     */
    fun identity(chainName: String, contract: String?, registryMatch: Boolean): Identity =
        if (contract == null) {
            Identity(
                line = "Native asset on $chainName",
                verification = Verification.NATIVE,
                statusText = null,
            )
        } else {
            Identity(
                line = "$chainName · Contract ${shortContract(contract)}",
                verification = if (registryMatch) Verification.VERIFIED else Verification.NOT_VERIFIED,
                statusText = if (registryMatch) "Address verified" else "Not verified",
            )
        }

    /** Where the sheet says the identity came from — factual in both directions. */
    fun sourceText(verification: Verification): String = when (verification) {
        Verification.VERIFIED -> "Bundled token registry (digest-pinned)"
        Verification.NOT_VERIFIED -> "Not in the bundled token registry"
        Verification.NATIVE -> "The chain's native asset — no contract"
    }

    /** The sheet's standing caution, verbatim in every state. */
    const val SAFETY_NOTE = "An address match does not establish that a token is safe."
}

/**
 * QA2-014: LazyColumn keys for the token page's history list.
 * HistoryItem carries no unique id — one hash legitimately
 * repeats (the native and token legs of one transaction) —
 * so a key is the item's content identity plus its
 * occurrence number among identical siblings: unique by
 * construction (a duplicate key would crash the list),
 * stable across a refresh that returns the same list, and
 * rows keep their composition state when the list re-sorts.
 */
object HistoryKeyPolicy {

    private fun identityOf(item: com.bawa.wallet.history.HistoryItem): String =
        "${item.hash}|${item.tokenContract ?: "native"}|" +
            "${item.valueRaw}|${item.timestampMillis ?: 0L}"

    fun keyAt(items: List<com.bawa.wallet.history.HistoryItem>, index: Int): String {
        val identity = identityOf(items[index])
        val occurrence = (0 until index).count { identityOf(items[it]) == identity }
        return "$identity#$occurrence"
    }
}

/** G9 (T3): the token page's single safety banner slot. */
object TokenBannerPolicy {

    enum class Banner { REPORTED_SCAM, SAME_SYMBOL }

    /** NFKC-normalised symbol, trimmed — the comparison form for lookalike detection. */
    fun normalizeSymbol(symbol: String): String =
        Normalizer.normalize(symbol, Normalizer.Form.NFKC).trim()

    /**
     * True when a DIFFERENT contract on the same chain carries
     * the same normalised symbol in the trusted registry —
     * the classic fake-token shape (a "USDC" that is not the
     * registry's USDC).
     */
    fun sameSymbolConflict(
        chainId: Long,
        symbol: String,
        contract: String,
        registry: List<TokenInfo>,
    ): Boolean {
        val wanted = normalizeSymbol(symbol)
        if (wanted.isEmpty()) return false
        return registry.any { entry ->
            entry.chainId == chainId &&
                !entry.contract.equals(contract, ignoreCase = true) &&
                normalizeSymbol(entry.symbol) == wanted
        }
    }

    /**
     * At most one banner, priority order (GPT-02 §6):
     * reported-scam first, then same-symbol. [reportedScam]
     * is an input the caller must source from a trusted risk
     * list; the app bundles none today, so production passes
     * false and that branch — implemented and tested here —
     * stays dark rather than inventing a list. Missing
     * verification alone never raises a banner.
     */
    fun banner(
        reportedScam: Boolean,
        hasContract: Boolean,
        registryVerified: Boolean,
        sameSymbolConflict: Boolean,
    ): Banner? = when {
        reportedScam && hasContract -> Banner.REPORTED_SCAM
        hasContract && !registryVerified && sameSymbolConflict -> Banner.SAME_SYMBOL
        else -> null
    }

    fun bannerText(banner: Banner): String = when (banner) {
        Banner.REPORTED_SCAM -> "Reported as a scam"
        Banner.SAME_SYMBOL -> "Same symbol, different address"
    }
}

/**
 * G9 (T10): why the position card's Send is unavailable, in
 * the GPT-02 §2 precedence order — restricted to the reasons
 * this page can actually source. Of the spec's chain
 * ("unavailable on this network" → "cannot sign" → "checking
 * balance" → "no balance" → "no spendable balance"), the
 * confirmed-zero reason is knowable here, and since G31e the
 * cannot-sign reason is too: watch-only accounts DO exist in
 * this app now (the G9-era claim above said they did not —
 * corrected by AUD-086), and the page knows when it is
 * showing one. The VM's signing funnel refuses a watch
 * account regardless; this reason is what the page SAYS.
 * The remaining spec reasons stay unsourced, not faked.
 */
object SendAvailability {

    enum class Reason(val text: String) {
        CANNOT_SIGN("This is a watch-only account — it can't sign"),
        NO_BALANCE("No balance to send"),
    }

    /** Null = Send is available. A cached amount alone never enables it — [balanceKnown] must be a real read. */
    fun disabledReason(
        balanceKnown: Boolean,
        rawBalance: BigInteger,
        watchMode: Boolean = false,
    ): Reason? = when {
        // GPT-02 precedence: cannot-sign outranks no-balance.
        watchMode -> Reason.CANNOT_SIGN
        balanceKnown && rawBalance.signum() == 0 -> Reason.NO_BALANCE
        else -> null
    }
}

/**
 * VR-3 (visual redesign spec sections 2.3 and 3.3): the token
 * page's identity colour. The default is the chain accent —
 * chain colour is this app's identity system. Two registry
 * majors pin their own universally published brand colour
 * instead, because the chain accent would mislead on their
 * pages (the Base USDC page's identity is Circle's blue, not
 * Base's): USDC #2775CA and USDT #26A17B, the values the spec
 * names.
 *
 * The pin is earned through the bundled registry, never
 * through the symbol alone: only an exact registry match (the
 * live-verified contract on its own chain) whose registry
 * symbol is exactly USDC or USDT takes the token colour. A
 * custom token wearing the USDC symbol is not in the registry
 * and keeps the chain accent — colour identifies, and a
 * lookalike must not be able to dress itself in the real
 * asset's brand. Bridged registry variants (their symbols
 * differ: USDC.e, USDT.e and the bridged glyphs) likewise keep
 * the chain accent; the pin names the canonical assets only.
 *
 * The result is a FILL colour (header ring, chart line): the
 * accent-as-text rules live in ChainColors.textFor and are
 * not this policy's business.
 */
object TokenAccentPolicy {

    // DSGN-039: values live in Theme (TokenAccentColors), identical.
    val USDC: Color get() = TokenAccentColors.Usdc
    val USDT: Color get() = TokenAccentColors.Usdt

    /** The page accent for one asset: its pinned token colour, else its chain accent. */
    fun accentFor(chainId: Long, contract: String?): Color {
        val entry = contract?.let { TokenRegistry.find(chainId, it) }
        return when (entry?.symbol) {
            "USDC" -> USDC
            "USDT" -> USDT
            else -> ChainColors.forChain(chainId)
        }
    }
}

/**
 * VR-3 (visual redesign spec section 3.3): the token page
 * action discs' tint treatment — a neutral indigo tint fill
 * with primary-coloured glyphs (the Rainbow home pattern the
 * spec cites), replacing the flat grey surfaceVariant disc on
 * this page only. The disc is the theme primary at tint
 * alpha over the page ground; a disabled action halves both
 * alphas, the shipped species' own dimming rule carried into
 * the tint. Pure colour selection, kept here so the alphas
 * are JVM-pinned; UiKit2's QuickAction consumes it behind its
 * defaulted tinted flag, and every other QuickAction caller
 * renders the shipped form unchanged.
 */
object TokenActionDiscPolicy {

    /** The disc tint alpha — the app's tint discipline (at or under 16 percent, spec section 2.2). */
    const val DISC_ALPHA: Float = 0.14f

    /** The disc fill for the theme [primary]: the tint, halved while disabled. */
    fun disc(primary: Color, enabled: Boolean): Color =
        primary.copy(alpha = if (enabled) DISC_ALPHA else DISC_ALPHA / 2f)

    /** The glyph colour for the theme [primary]: full strength, halved while disabled. */
    fun glyph(primary: Color, enabled: Boolean): Color =
        if (enabled) primary else primary.copy(alpha = com.bawa.wallet.ui.theme.AlphaTokens.DiscTintDisabled)
}

/**
 * DEEP POLISH / PR-B: the token page headline's price while
 * the chart is being scrubbed. The shipped headline already
 * tweens between market refreshes (V2); PR-B gives the
 * scrub a voice in it: while a selection stands (a scrub
 * pick or an Explore step), the headline's tween target is
 * the selected point's close - the very figure the chart's
 * readout slot prints, so the page speaks one number - and
 * when the selection clears, the target is the live price
 * again and the spring settles back to it. The change pill
 * stays the 24h pill throughout: it labels the day, not the
 * scrub. Pure selection, JVM-pinned.
 */
object ScrubPricePolicy {

    /** The headline's target: the scrub close while one stands, else the live price. */
    fun headlinePrice(scrubClose: BigDecimal?, livePrice: BigDecimal?): BigDecimal? =
        scrubClose ?: livePrice
}
