package com.bawa.wallet.discover

import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * G21: the bundled Discover catalogue.
 *
 * A small reviewed directory, NOT a safety verdict: every
 * entry is a canonical dapp host opened in the in-app
 * browser, where the site may connect over the EIP-1193
 * provider (CONNECT3H, 19 Dec 2026) — every connect/sign/
 * send request still needs the user's approval sheet, and
 * watch-only accounts are refused. Entries carry the date
 * Muse last reviewed the link; the review is current for 90 days, after which the
 * row says so instead of implying a fresh check.
 *
 * "Link reviewed" is the only claim the UI may make about an
 * entry — never "Verified dapp" and never "safe". Adding or
 * changing an entry means re-reviewing the canonical host
 * and updating [DappEntry.lastReviewedEpochDay].
 */

enum class DappCategory(val label: String) {
    SWAP("Swap"),
    LEND("Lending"),
    BRIDGE("Bridge"),
    TOOLS("Tools"),
}

data class DappEntry(
    val id: String,
    val name: String,
    val host: String,
    val launchUrl: String,
    /** One line: what the user does there, in their words. */
    val task: String,
    val categories: Set<DappCategory>,
    /** Chain ids (Chain.BUILT_INS) the dapp was checked against. */
    val chainIds: List<Long>,
    /** Epoch day the link was last reviewed. */
    val lastReviewedEpochDay: Long,
    /** What opening the entry does, stated plainly. */
    val handoff: String,
)

object DiscoverCatalog {

    /** Days a link review stays current. */
    const val REVIEW_WINDOW_DAYS = 90L

    private const val HANDOFF_CONNECT =
        "Opens in the wallet browser. Connect there — every request needs your approval."

    /**
     * Reviewed 2026-12-04 (epoch day 20791) by live smoke
     * tests from the build VM: every host below was fetched
     * over HTTPS and serves the real dapp at the recorded
     * launchUrl. Corrections from that pass: Jumper now
     * canonical at jumper.xyz (jumper.exchange redirects
     * there); Compound at app.compound.xyz (the .finance
     * host redirects); Curve at curve.finance (curve.fi
     * redirects); 1inch at 1inch.com (app.1inch.io
     * redirects). Balancer was REMOVED: balancer.fi and
     * app.balancer.fi both serve a protocol wind-down page
     * (BIP-928, pools withdrawals-only), not the swap app
     * the entry described. Only host/HTTPS/dapp-identity was
     * checked — this wallet has no site-connection flow.
     *
     * DAPPS2 expansion, reviewed 2026-12-07 (epoch day
     * 20794): eighteen entries appended after ENS, each
     * canonical host confirmed the same way — the app
     * hosts for CoW Swap, Morpho, Safe, Sushi, Polymarket,
     * Snapshot, Revoke.cash and Pendle, and the Across
     * root, were fetched live and serve the dapp; the
     * rest are corroborated by the project's own docs or
     * blog plus independent directories (per-entry
     * evidence: branches/DAPPS2-catalogue-expansion.md).
     * Spark was corroboration-only in this pass and was
     * re-confirmed live from the build VM at the
     * verification gate (7 Dec 2026, HTTP 200, the real
     * app). EigenLayer was DROPPED at the same gate:
     * app.eigenlayer.xyz returned HTTP 500 (a Next.js
     * error document, not the dapp) on every fetch from
     * the build VM, root and app paths alike — an
     * unconfirmed entry does not ship (the Balancer
     * precedent). A future re-review may revisit it,
     * including any EigenCloud successor host
     * (eigenlayer.xyz now redirects to eigencloud.xyz).
     * Corrections from this pass: PancakeSwap rebranded
     * to Pancake (18 Nov 2026) and moved to pancake.xyz
     * (pancakeswap.finance redirects there); Spark's app
     * moved from spark.fi to app.spark.finance;
     * Snapshot's primary domain is now snapshot.box.
     * NOT added: Blur (blur.io closed 12 Nov 2026 —
     * withdrawal page only, the Balancer precedent);
     * Solana dapps such as Jupiter and Raydium (the
     * catalogue's checked chains are EVM-only); Velodrome
     * (merged into Aero with
     * Aerodrome, Oct 2026 — the merged DEX is carried
     * once, as Aerodrome).
     *
     * BUGFIX B1 re-review, 2026-12-11 (epoch day 20798),
     * probed from the build VM: all 27 entries resolve and
     * serve the real dapp. Canonical corrections: Curve
     * 307-redirects curve.finance → www.curve.finance;
     * Venus 308-redirects app.venus.io → venus.io; Across
     * 307-redirects app.across.to → across.to — entries now
     * carry the canonical host. Jumper answers curl with a
     * bot-wall 403 but serves the real app document/title
     * to a browser UA — kept. EigenLayer re-checked and
     * STAYS dropped: app.eigenlayer.xyz still HTTP 500;
     * eigencloud.xyz is a marketing site and
     * app.eigencloud.xyz does not resolve — no successor
     * dapp host to carry.
     */
    val ENTRIES: List<DappEntry> = listOf(
        DappEntry(
            id = "uniswap",
            name = "Uniswap",
            host = "app.uniswap.org",
            launchUrl = "https://app.uniswap.org",
            task = "Swap tokens",
            categories = setOf(DappCategory.SWAP),
            chainIds = listOf(1L, 8453L, 42161L, 10L, 137L, 56L),
            lastReviewedEpochDay = 20798L,
            handoff = HANDOFF_CONNECT,
        ),
        DappEntry(
            id = "jumper",
            name = "Jumper",
            host = "jumper.xyz",
            launchUrl = "https://jumper.xyz",
            task = "Bridge and swap across networks",
            categories = setOf(DappCategory.BRIDGE, DappCategory.SWAP),
            chainIds = listOf(1L, 8453L, 42161L, 59144L, 534352L),
            lastReviewedEpochDay = 20798L,
            handoff = HANDOFF_CONNECT,
        ),
        DappEntry(
            id = "aave",
            name = "Aave",
            host = "app.aave.com",
            launchUrl = "https://app.aave.com",
            task = "Lend and borrow",
            categories = setOf(DappCategory.LEND),
            chainIds = listOf(1L, 8453L, 42161L, 137L, 43114L),
            lastReviewedEpochDay = 20798L,
            handoff = HANDOFF_CONNECT,
        ),
        DappEntry(
            id = "compound",
            name = "Compound",
            host = "app.compound.xyz",
            launchUrl = "https://app.compound.xyz",
            task = "Lend and borrow",
            categories = setOf(DappCategory.LEND),
            chainIds = listOf(1L, 8453L, 42161L),
            lastReviewedEpochDay = 20798L,
            handoff = HANDOFF_CONNECT,
        ),
        DappEntry(
            id = "lido",
            name = "Lido",
            host = "stake.lido.fi",
            launchUrl = "https://stake.lido.fi",
            task = "Stake ETH",
            categories = setOf(DappCategory.TOOLS),
            chainIds = listOf(1L),
            lastReviewedEpochDay = 20798L,
            handoff = HANDOFF_CONNECT,
        ),
        DappEntry(
            id = "curve",
            name = "Curve",
            host = "www.curve.finance",
            launchUrl = "https://www.curve.finance",
            task = "Swap stablecoins",
            categories = setOf(DappCategory.SWAP),
            chainIds = listOf(1L, 8453L, 42161L, 137L),
            lastReviewedEpochDay = 20798L,
            handoff = HANDOFF_CONNECT,
        ),
        DappEntry(
            id = "1inch",
            name = "1inch",
            host = "1inch.com",
            launchUrl = "https://1inch.com",
            task = "Swap tokens",
            categories = setOf(DappCategory.SWAP),
            chainIds = listOf(1L, 8453L, 42161L, 137L, 56L),
            lastReviewedEpochDay = 20798L,
            handoff = HANDOFF_CONNECT,
        ),
        DappEntry(
            id = "opensea",
            name = "OpenSea",
            host = "opensea.io",
            launchUrl = "https://opensea.io",
            task = "Browse and trade collectibles",
            categories = setOf(DappCategory.TOOLS),
            chainIds = listOf(1L, 8453L, 137L),
            lastReviewedEpochDay = 20798L,
            handoff = HANDOFF_CONNECT,
        ),
        DappEntry(
            id = "ens",
            name = "ENS",
            host = "app.ens.domains",
            launchUrl = "https://app.ens.domains",
            task = "Register and manage names",
            categories = setOf(DappCategory.TOOLS),
            chainIds = listOf(1L),
            lastReviewedEpochDay = 20798L,
            handoff = HANDOFF_CONNECT,
        ),
        DappEntry(
            id = "pancake",
            name = "Pancake",
            host = "pancake.xyz",
            launchUrl = "https://pancake.xyz",
            task = "Swap and provide liquidity",
            categories = setOf(DappCategory.SWAP),
            chainIds = listOf(56L, 1L, 8453L, 42161L, 324L, 59144L),
            lastReviewedEpochDay = 20798L,
            handoff = HANDOFF_CONNECT,
        ),
        DappEntry(
            id = "cow",
            name = "CoW Swap",
            host = "swap.cow.fi",
            launchUrl = "https://swap.cow.fi",
            task = "Swap tokens",
            categories = setOf(DappCategory.SWAP),
            chainIds = listOf(1L, 100L, 42161L, 8453L, 137L),
            lastReviewedEpochDay = 20798L,
            handoff = HANDOFF_CONNECT,
        ),
        DappEntry(
            id = "sushi",
            name = "Sushi",
            host = "www.sushi.com",
            launchUrl = "https://www.sushi.com",
            task = "Swap tokens",
            categories = setOf(DappCategory.SWAP),
            chainIds = listOf(1L, 42161L, 8453L, 137L, 56L, 43114L, 10L),
            lastReviewedEpochDay = 20798L,
            handoff = HANDOFF_CONNECT,
        ),
        DappEntry(
            id = "aerodrome",
            name = "Aerodrome",
            host = "aerodrome.finance",
            launchUrl = "https://aerodrome.finance",
            task = "Swap and provide liquidity",
            categories = setOf(DappCategory.SWAP),
            chainIds = listOf(8453L),
            // BH-514: site now interstitials "upgraded to
            // Aero" and its Connect menu dead-ends (23 Dec
            // hunt); the 11 Dec review no longer describes
            // it. Review marked expired so the row/sheet
            // warn instead of claiming a current review,
            // until a re-review verifies the successor.
            lastReviewedEpochDay = 20798L - REVIEW_WINDOW_DAYS - 1L,
            handoff = HANDOFF_CONNECT,
        ),
        DappEntry(
            id = "gmx",
            name = "GMX",
            host = "app.gmx.io",
            launchUrl = "https://app.gmx.io",
            task = "Trade perpetuals",
            categories = setOf(DappCategory.SWAP),
            chainIds = listOf(42161L, 43114L),
            lastReviewedEpochDay = 20798L,
            handoff = HANDOFF_CONNECT,
        ),
        DappEntry(
            id = "morpho",
            name = "Morpho",
            host = "app.morpho.org",
            launchUrl = "https://app.morpho.org",
            task = "Lend and borrow",
            categories = setOf(DappCategory.LEND),
            chainIds = listOf(1L, 8453L, 42161L, 137L, 10L),
            lastReviewedEpochDay = 20798L,
            handoff = HANDOFF_CONNECT,
        ),
        DappEntry(
            id = "spark",
            name = "Spark",
            host = "app.spark.finance",
            launchUrl = "https://app.spark.finance",
            task = "Lend and borrow",
            categories = setOf(DappCategory.LEND),
            chainIds = listOf(1L, 8453L, 42161L, 10L, 43114L),
            lastReviewedEpochDay = 20798L,
            handoff = HANDOFF_CONNECT,
        ),
        DappEntry(
            id = "venus",
            name = "Venus",
            host = "venus.io",
            launchUrl = "https://venus.io",
            task = "Lend and borrow",
            categories = setOf(DappCategory.LEND),
            chainIds = listOf(56L, 1L, 42161L, 324L),
            lastReviewedEpochDay = 20798L,
            handoff = HANDOFF_CONNECT,
        ),
        DappEntry(
            id = "across",
            name = "Across",
            host = "across.to",
            launchUrl = "https://across.to",
            task = "Bridge tokens across networks",
            categories = setOf(DappCategory.BRIDGE, DappCategory.SWAP),
            chainIds = listOf(1L, 10L, 42161L, 8453L, 137L, 59144L),
            lastReviewedEpochDay = 20798L,
            handoff = HANDOFF_CONNECT,
        ),
        DappEntry(
            id = "stargate",
            name = "Stargate",
            host = "stargate.finance",
            launchUrl = "https://stargate.finance",
            task = "Bridge tokens across networks",
            categories = setOf(DappCategory.BRIDGE),
            chainIds = listOf(1L, 56L, 43114L, 137L, 42161L, 10L, 8453L),
            lastReviewedEpochDay = 20798L,
            handoff = HANDOFF_CONNECT,
        ),
        DappEntry(
            id = "rocketpool",
            name = "Rocket Pool",
            host = "app.rocketpool.net",
            launchUrl = "https://app.rocketpool.net",
            task = "Stake ETH",
            categories = setOf(DappCategory.TOOLS),
            chainIds = listOf(1L),
            lastReviewedEpochDay = 20798L,
            handoff = HANDOFF_CONNECT,
        ),
        DappEntry(
            id = "safe",
            name = "Safe",
            host = "app.safe.global",
            launchUrl = "https://app.safe.global",
            task = "Manage a multisig wallet",
            categories = setOf(DappCategory.TOOLS),
            chainIds = listOf(1L, 8453L, 42161L, 10L, 137L, 56L, 100L, 43114L),
            lastReviewedEpochDay = 20798L,
            handoff = HANDOFF_CONNECT,
        ),
        DappEntry(
            id = "snapshot",
            name = "Snapshot",
            host = "snapshot.box",
            launchUrl = "https://snapshot.box",
            task = "Vote on DAO proposals",
            categories = setOf(DappCategory.TOOLS),
            chainIds = listOf(1L),
            lastReviewedEpochDay = 20798L,
            handoff = HANDOFF_CONNECT,
        ),
        DappEntry(
            id = "pendle",
            name = "Pendle",
            host = "app.pendle.finance",
            launchUrl = "https://app.pendle.finance",
            task = "Trade yield",
            categories = setOf(DappCategory.TOOLS),
            chainIds = listOf(1L, 42161L, 56L, 5000L, 10L, 8453L),
            lastReviewedEpochDay = 20798L,
            handoff = HANDOFF_CONNECT,
        ),
        DappEntry(
            id = "ethena",
            name = "Ethena",
            host = "app.ethena.fi",
            launchUrl = "https://app.ethena.fi",
            task = "Mint and stake USDe",
            categories = setOf(DappCategory.TOOLS),
            chainIds = listOf(1L),
            lastReviewedEpochDay = 20798L,
            handoff = HANDOFF_CONNECT,
        ),
        DappEntry(
            id = "yearn",
            name = "Yearn",
            host = "yearn.fi",
            launchUrl = "https://yearn.fi",
            task = "Deposit into yield vaults",
            categories = setOf(DappCategory.TOOLS),
            chainIds = listOf(1L, 42161L, 8453L, 10L, 137L, 100L),
            lastReviewedEpochDay = 20798L,
            handoff = HANDOFF_CONNECT,
        ),
        DappEntry(
            id = "polymarket",
            name = "Polymarket",
            host = "polymarket.com",
            launchUrl = "https://polymarket.com",
            task = "Trade on event outcomes",
            categories = setOf(DappCategory.TOOLS),
            chainIds = listOf(137L),
            lastReviewedEpochDay = 20798L,
            handoff = HANDOFF_CONNECT,
        ),
        DappEntry(
            id = "revoke",
            name = "Revoke.cash",
            host = "revoke.cash",
            launchUrl = "https://revoke.cash",
            task = "Revoke token approvals",
            categories = setOf(DappCategory.TOOLS),
            chainIds = listOf(1L, 8453L, 42161L, 10L, 137L, 56L, 43114L, 59144L, 324L, 534352L, 100L),
            lastReviewedEpochDay = 20798L,
            handoff = HANDOFF_CONNECT,
        ),
    )

    /** Categories actually present in the catalogue — the
     *  filter row never offers an empty category. */
    fun categoriesPresent(entries: List<DappEntry> = ENTRIES): List<DappCategory> =
        DappCategory.entries.filter { cat -> entries.any { cat in it.categories } }

    /** Search (name or host) + category filter. An empty query
     *  matches everything; a null category means All. */
    fun filter(
        entries: List<DappEntry> = ENTRIES,
        query: String,
        category: DappCategory?,
    ): List<DappEntry> {
        val q = query.trim().lowercase()
        return entries.filter { entry ->
            (category == null || category in entry.categories) &&
                (q.isEmpty() || entry.name.lowercase().contains(q) || entry.host.contains(q))
        }
    }

    /** True while the entry's link review is inside its
     *  window. A review dated in the future (clock skew) is
     *  not current — the row falls back to the expired copy. */
    fun reviewCurrent(entry: DappEntry, todayEpochDay: Long): Boolean =
        todayEpochDay - entry.lastReviewedEpochDay in 0..REVIEW_WINDOW_DAYS

    private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy")

    /** "Link reviewed · 4 Dec 2026" — the label the row shows
     *  while the review is current. */
    fun reviewedLabel(entry: DappEntry): String =
        "Link reviewed · " + LocalDate.ofEpochDay(entry.lastReviewedEpochDay).format(DATE_FORMAT)
}
