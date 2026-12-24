package com.bawa.wallet.ui

import com.bawa.wallet.history.ActivityFeed
import com.bawa.wallet.history.ChainFeedSection
import com.bawa.wallet.history.ChainLoadStatus
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * G1/G2/G3 (gap audit, GPT-01 home spec): the pure decisions
 * behind the rebuilt home screen — hero honesty, the fee band,
 * the risk & status strip, and the list finish (sort / search /
 * small balances / cached tag). Everything here is a function of
 * plain inputs so the wording rules are JVM-pinned, in the
 * PortfolioSnapshotPolicy / PullToRefreshPolicy pattern: the
 * composables render what these objects decide, and no figure is
 * ever produced that the app did not actually source.
 */

/** Relative network-fee band (GPT-01 §2.4) — context, never a quote. */
enum class FeeBand { LOW, TYPICAL, HIGH, UNAVAILABLE }

object FeeBandPolicy {
    /** A sample older than this renders Unavailable (GPT-01 §2.4). */
    const val STALE_MILLIS: Long = 120_000L

    /**
     * Per-block totals from an eth_feeHistory reply: base fee +
     * p50 priority for each block, zipped to the shorter series.
     * The reply carries one more base fee than reward rows (the
     * next block's base fee), which is not a sampled block and is
     * dropped by the zip.
     */
    fun totals(baseFees: List<BigInteger>, p50Rewards: List<BigInteger>): List<BigInteger> =
        baseFees.zip(p50Rewards) { base, reward -> base + reward }

    /**
     * The band for a sampled series: the latest block's total
     * against the median of the preceding blocks. ≤0.75× is Low,
     * ≥1.25× is High, between is Typical. Fewer than two totals,
     * a non-positive median, or a stale sample is Unavailable —
     * the cell then collapses rather than guessing.
     */
    fun band(totals: List<BigInteger>, sampledAtMillis: Long, nowMillis: Long): FeeBand {
        if (totals.size < 2) return FeeBand.UNAVAILABLE
        // B7-04: a future sample stamp is stale, not fresh.
        if (nowMillis < sampledAtMillis ||
            nowMillis - sampledAtMillis > STALE_MILLIS
        ) {
            return FeeBand.UNAVAILABLE
        }
        val preceding = totals.dropLast(1).sorted()
        val median = preceding[preceding.size / 2]
        if (median.signum() <= 0) return FeeBand.UNAVAILABLE
        val ratio = BigDecimal(totals.last())
            .divide(BigDecimal(median), 4, RoundingMode.HALF_UP)
        return when {
            ratio <= BigDecimal("0.75") -> FeeBand.LOW
            ratio >= BigDecimal("1.25") -> FeeBand.HIGH
            else -> FeeBand.TYPICAL
        }
    }

    /** The cell's status word, or null when there is nothing honest to show. */
    fun bandText(band: FeeBand): String? = when (band) {
        FeeBand.LOW -> "Low"
        FeeBand.TYPICAL -> "Typical"
        FeeBand.HIGH -> "High"
        FeeBand.UNAVAILABLE -> null
    }
}

/** The hero's caption, total state and freshness line (GPT-01 §2.2, §3). */
object HeroPolicy {
    enum class TotalState { MASKED, LOADING, UNAVAILABLE, VALUE }

    /**
     * What the total slot may claim. Masking wins first (S1).
     * A wallet holding something nonzero that has no price at all
     * must not render a fabricated $0 — it renders Unavailable.
     * A total that hasn't loaded yet is the neutral placeholder.
     */
    fun totalState(
        total: BigDecimal?,
        anyNonzeroHolding: Boolean,
        anyPricedHolding: Boolean,
        hideBalances: Boolean,
    ): TotalState = when {
        hideBalances -> TotalState.MASKED
        total == null -> TotalState.LOADING
        anyNonzeroHolding && !anyPricedHolding -> TotalState.UNAVAILABLE
        else -> TotalState.VALUE
    }

    /**
     * The hero caption (DU-1, glossary §4.4): plain words on
     * the surface — `Total · USD`, or `Priced subtotal · USD`
     * when some nonzero holding has no price and the total is
     * therefore a subtotal of the priced part only (the
     * subtotal wording is the honesty distinction itself and
     * is not plain-language-renamed away). The precise claim
     * the caption used to carry lives in the Data details
     * sheet — see [captionDetail]. The currency named is the
     * resolved display currency (S2 fallback rules already
     * applied by the caller).
     */
    fun caption(anyUnpricedNonzero: Boolean, currency: FiatCurrency): String =
        (if (anyUnpricedNonzero) "Priced subtotal · " else "Total · ") + currency.code

    /**
     * What the hero total precisely is, for the Data details
     * sheet (DU-1): the pre-DU-1 caption wording, kept verbatim
     * one tap away per the declutter rule — the surface says
     * "Total", the sheet says what kind.
     */
    fun captionDetail(anyUnpricedNonzero: Boolean): String =
        if (anyUnpricedNonzero) "Priced subtotal" else "Tracked token value"

    /**
     * The freshness/coverage line under the P&L line, or null
     * when nothing honest can be said yet (no refresh attempted
     * and none failed). A failed attempt is named as a failure —
     * never dressed up as "offline", which the app cannot know.
     */
    fun freshnessText(
        lastSuccessAtMillis: Long?,
        lastAttemptFailed: Boolean,
        unpricedCount: Int,
        refreshing: Boolean = false,
        // FIX-ALL BH-707/805: when the caller passes now,
        // an old stamp says it may be out of date instead
        // of presenting as live. Null keeps legacy wording.
        nowMillis: Long? = null,
        // Anatomy B (VH-701/718): the open Home surface is
        // QUIET — no "Updating…", no "Refresh failed", no
        // "N unpriced" narration wrapping the balance label
        // and shifting the list +22dp. The ≥ prefix, the
        // Priced-subtotal caption and the refresh-failed
        // banner+Retry carry the facts on the surface; the
        // full wording lives one tap away in Data details
        // (detailed = true there, and only there).
        detailed: Boolean = false,
    ): String? {
        if (refreshing && !lastAttemptFailed) {
            // While a refresh is in flight the total may
            // still be partial; never certify it "Updated".
            return if (detailed) "Updating…" else null
        }
        val at = lastSuccessAtMillis ?: return when {
            !lastAttemptFailed -> null
            detailed -> "Refresh failed"
            else -> null // the banner+Retry names it
        }
        val stale = nowMillis != null &&
            HomeTotalPolicy.isStale(at, nowMillis)
        if (!detailed) {
            return when {
                lastAttemptFailed || unpricedCount > 0 || stale ->
                    "as of ${clockTime(at)}"
                else -> "Updated ${clockTime(at)}"
            }
        }
        return when {
            lastAttemptFailed -> "Refresh failed · as of ${clockTime(at)}"
            unpricedCount > 0 -> "$unpricedCount unpriced · as of ${clockTime(at)}"
            stale -> "Updated ${clockTime(at)} · may be out of date"
            else -> "Updated ${clockTime(at)}"
        }
    }

    /** `HH:mm` wall-clock for a timestamp (freshness, baselines, last-seen). */
    fun clockTime(millis: Long): String =
        SimpleDateFormat("HH:mm", Locale.US).format(Date(millis))

    /** The P&L line's explicit baseline reference: `· Since 09:20`. */
    fun sinceText(baselineTsMillis: Long): String = "· Since ${clockTime(baselineTsMillis)}"
}

/** The home approvals check, as the strip and the data sheet present it. */
sealed interface ApprovalsCheck {
    data object NotChecked : ApprovalsCheck
    data object Checking : ApprovalsCheck
    data class Result(
        val unlimitedCount: Int,
        val liveCount: Int,
        val chainsChecked: Int,
        val checkedAtMillis: Long,
        val complete: Boolean,
    ) : ApprovalsCheck
}

/** The risk & status strip's cell selection + wording (GPT-01 §2.4 + §5.3). */
object HomeStripPolicy {
    /** Checks older than this present as last-seen, not current (GPT-01 §2.4). */
    const val APPROVALS_STALE_MILLIS: Long = 15L * 60_000L

    /**
     * QA2-005: the home approvals check's overall deadline.
     * The per-chain scans run concurrently under it; when it
     * expires the check publishes the partial result as the
     * definite "Check incomplete" state instead of sitting on
     * "Checking…" while the slowest chain's RPC hangs.
     */
    const val APPROVALS_CHECK_TIMEOUT_MILLIS: Long = 30_000L

    /**
     * FINAL-TOUR-1 defect 2: an INCOMPLETE result retries on
     * this short window, not the 15-minute staleness window
     * a complete result gets. Caching incomplete for 15
     * minutes left the Home banner stuck for the whole
     * first session; it only cleared after a relaunch
     * forced a fresh check.
     */
    const val APPROVALS_INCOMPLETE_RETRY_MILLIS: Long = 60_000L

    /** Whether a held result is due a re-check at [nowMillis]. */
    fun approvalsRecheckDue(result: ApprovalsCheck.Result, nowMillis: Long): Boolean =
        // B7-04: a future check stamp (clock moved back) is
        // due, not fresh-forever.
        nowMillis < result.checkedAtMillis ||
            nowMillis - result.checkedAtMillis >
            if (result.complete) APPROVALS_STALE_MILLIS
            else APPROVALS_INCOMPLETE_RETRY_MILLIS

    /**
     * PR-5: the strip's form cap. StripRow is a strip of 1–3
     * cells (DESIGN.md vocabulary v2; the component's own
     * KDoc) — the fullest shipped state already uses all
     * three, so the two own-life cells below are allocated
     * slots from this fixed form, never appended past it.
     */
    const val MAX_CELLS: Int = 3

    /**
     * PR-5 (plan 2.1): the latest-activity cell's input — the
     * most recent item of the activity feed the app has
     * loaded, shaped by [latestActivityOf] from the feed's own
     * helpers. [amountText] is the unsigned amount + symbol
     * ("0.5 ETH"), or null when no amount can be honestly
     * stated (decimals unknown, an unparseable raw value, or
     * a zero-value call — the verb alone is then the summary).
     */
    data class LatestActivity(
        val verb: String,
        val amountText: String?,
        val pending: Boolean,
        val failed: Boolean,
    )

    data class Model(
        val showTransactions: Boolean,
        val transactionsText: String?,
        val showFees: Boolean,
        val feesLabel: String?,
        val feesText: String?,
        val approvalsText: String,
        val approvalsAlert: Boolean,
        /**
         * VR-2: true in exactly the state whose wording is the
         * scoped clear claim — the strip's approvals disc may
         * take the success tint there and nowhere else (the
         * colour follows the word, never leads it).
         */
        val approvalsClearInCheckedPairs: Boolean = false,
        /** PR-5: the latest-activity cell (plan 2.1). */
        val showActivity: Boolean = false,
        val activityText: String? = null,
        /** PR-5: the staked cell (plan 5.3), when it won a strip slot. */
        val showStaked: Boolean = false,
        val stakedText: String? = null,
        /**
         * PR-5: the staked figure's fallback form (plan PR-5:
         * "staked folds into the Positions footer row's
         * summary") — non-null exactly when a figure exists,
         * balances are visible, and the strip had no slot for
         * it. The figure itself is never in two places at once.
         */
        val stakedFooterText: String? = null,
    )

    /**
     * Conditionality per the audit's §5.3 synthesis: the
     * Transactions and Fees cells appear only when they have
     * something to report; the Token approvals cell is permanent
     * in micro-state — its absence-of-risk wording is itself the
     * information, and it never says "safe".
     *
     * PR-5 slot allocation: the strip holds at most [MAX_CELLS]
     * cells. Claims are decided in a fixed order — Approvals
     * (permanent) first, then Transactions (pending is
     * actionable), then the own-life cells (Activity, the
     * plan's winner over Staked), then Fees (context, never a
     * quote — and its fact survives displacement: [Model.feesText]
     * is computed whether or not the Fees cell renders, and the
     * Data details sheet reads it from there). With no own-life
     * inputs the allocation is exactly the pre-PR-5 strip.
     */
    fun model(
        pendingCount: Int,
        feeBand: FeeBand,
        feeChainName: String,
        approvals: ApprovalsCheck,
        nowMillis: Long,
        latestActivity: LatestActivity? = null,
        stakedFiatText: String? = null,
        hideBalances: Boolean = false,
        // QA2-005: true while the activity feed's sections are
        // still loading and nothing has landed yet.
        activityLoading: Boolean = false,
    ): Model {
        val fees = FeeBandPolicy.bandText(feeBand)
        val activity = latestActivityText(latestActivity, hideBalances)
        // QA2-005: while the feed is still loading and no
        // activity has landed, the Activity cell is RESERVED
        // in its in-progress wording rather than absent — the
        // strip kept reflowing 2 → 3 cells when the first
        // activity arrived mid-visit, shifting every cell.
        // The reservation spends a slot exactly like a landed
        // cell and in the same allocation order; a landed
        // activity always replaces it (there is no reservation
        // once anything has loaded).
        val activityReserved = activity == null && activityLoading
        // A figure that is the cell's whole content vanishes
        // with hidden balances (the ChainAllocationPolicy
        // discipline); it is never printed and never masked
        // into a placeholder that claims a slot.
        val staked = if (hideBalances) null else stakedFiatText
        var slots = MAX_CELLS - 1 // the permanent Approvals cell
        val showTransactions = pendingCount > 0 && slots > 0
        if (showTransactions) slots--
        val showActivity = (activity != null || activityReserved) && slots > 0
        if (showActivity) slots--
        val showStaked = staked != null && slots > 0
        if (showStaked) slots--
        val showFees = fees != null && slots > 0
        return Model(
            showTransactions = showTransactions,
            transactionsText = if (pendingCount > 0) "$pendingCount pending" else null,
            showFees = showFees,
            feesLabel = if (fees != null) "Fees · $feeChainName" else null,
            feesText = fees,
            approvalsText = approvalsText(approvals, nowMillis),
            approvalsAlert = approvals is ApprovalsCheck.Result && approvals.unlimitedCount > 0,
            // The exact complement of the alert/incomplete/stale
            // branches in approvalsText below — the one state
            // whose rendered words are the scoped clear claim.
            approvalsClearInCheckedPairs = approvals is ApprovalsCheck.Result &&
                approvals.unlimitedCount == 0 && approvals.complete &&
                nowMillis >= approvals.checkedAtMillis &&
                nowMillis - approvals.checkedAtMillis <= APPROVALS_STALE_MILLIS,
            showActivity = showActivity,
            activityText = if (showActivity) activity ?: "Loading…" else null,
            showStaked = showStaked,
            stakedText = if (showStaked) staked else null,
            stakedFooterText = if (!showStaked) staked else null,
        )
    }

    /**
     * TITLE-ONLY (8 Dec 2026): the Positions footer row's
     * second line — the staked figure alone, or no line at
     * all. The row's old static protocol list is gone (the
     * Positions screen's own sections name the protocols);
     * the figure is live state and survives, on its own,
     * in exactly the states where [Model.stakedFooterText]
     * is non-null.
     */
    fun positionsFooterLine(stakedFooterText: String?): String? =
        stakedFooterText?.let { "Staked $it" }

    /**
     * PR-5: the latest-activity cell's wording — the feed's
     * own verb language (ActivityFeed.verbFor) + the amount
     * where one can be stated + the status suffix the feed's
     * status words use (Pending / Failed; a confirmed item
     * carries no suffix). Under hidden balances the amount —
     * the only figure in the text — is replaced by the shared
     * mask; the verb and status are not figures and stay.
     */
    fun latestActivityText(latest: LatestActivity?, hideBalances: Boolean): String? {
        latest ?: return null
        val amount = latest.amountText?.let {
            if (hideBalances) BalancePrivacy.MASK else it
        }
        val base = if (amount != null) "${latest.verb} $amount" else latest.verb
        return when {
            latest.pending -> "$base · Pending"
            latest.failed -> "$base · Failed"
            else -> base
        }
    }

    /**
     * PR-5: selects and shapes the most recent item across the
     * feed's LOADED sections, in the feed's own order
     * (ActivityFeed.build's comparator: dated first, newest
     * first, chain id + hash tie-breaks — so the cell and the
     * feed can never disagree about which item is latest).
     * Sections still loading or failed contribute nothing —
     * the cell summarises what has loaded, exactly as the
     * feed shows it. An undated winner means nothing dated
     * exists at all, so recency is unprovable and there is no
     * cell; synthetic pending items carry MAX_VALUE by
     * construction and win legitimately — they are the newest
     * thing the wallet knows, and their unknown amount is
     * omitted rather than stated as zero.
     */
    fun latestActivityOf(sections: List<ChainFeedSection>): LatestActivity? {
        val entries = sections
            .filter { it.status == ChainLoadStatus.LOADED }
            .flatMap { section -> section.items.map { item -> item to section.chain } }
        if (entries.isEmpty()) return null
        val (item, chain) = entries.sortedWith(
            compareByDescending<Pair<com.bawa.wallet.history.HistoryItem, com.bawa.wallet.chains.Chain>> {
                it.first.timestampMillis != null
            }
                .thenByDescending { it.first.timestampMillis ?: Long.MIN_VALUE }
                .thenBy { it.first.chainId }
                .thenBy { it.first.hash.lowercase() },
        ).first()
        if (item.timestampMillis == null && !item.pending) return null
        val decimals = ActivityFeed.decimalsFor(item, chain)
        val raw = runCatching { BigInteger(item.valueRaw) }.getOrNull()
        val amountText = if (decimals != null && raw != null && raw.signum() > 0) {
            formatTokenAmount(raw, decimals, ActivityFeed.symbolFor(item, chain))
        } else {
            null
        }
        return LatestActivity(
            verb = ActivityFeed.verbFor(item.direction),
            amountText = amountText,
            pending = item.pending,
            // The feed's status rule (ActivityRow.statusOf):
            // pending first, then "ok" is Confirmed, anything
            // else is Failed.
            failed = !item.pending && !item.status.equals("ok", ignoreCase = true),
        )
    }

    /**
     * PR-5 (plan 5.3): the staked figure the home surfaces may
     * state, or null. The legs are the reads the app has
     * completed: [lidoUsd] is the Lido leg's priced value from
     * the current account's positions snapshot (null when the
     * leg is empty or was never read — a never-read leg simply
     * is not in the figure yet, the hero total's own
     * epistemics); [lidoFailed] is true when the Lido read ran
     * and failed, or a held Lido leg is unpriced — a leg the
     * app KNOWS it could not settle suppresses the figure
     * entirely rather than letting it understate (the
     * PositionsPolicy rule: a failed read is never $0).
     * [solLamports] is the delegated stake of the stake
     * accounts loaded for the CURRENT SOL address (the caller
     * owner-guards by withdrawer); without the SOL price that
     * leg is unpriced and likewise suppresses. A zero total
     * states nothing.
     */
    fun stakedFigureUsd(
        lidoUsd: BigDecimal?,
        lidoFailed: Boolean,
        solLamports: Long,
        solPriceUsd: BigDecimal?,
    ): BigDecimal? {
        if (lidoFailed) return null
        var total = lidoUsd ?: BigDecimal.ZERO
        if (solLamports > 0) {
            val price = solPriceUsd ?: return null
            total += BigDecimal(solLamports).movePointLeft(9).multiply(price)
        }
        return if (total.signum() > 0) total else null
    }

    /**
     * QA-012: a strip value's compact form for the full
     * 3-cell strip. At three cells the value column is narrow
     * enough that phrases wrapped mid-thought ("Received · /
     * Failed", "Check / incomplete"); the compact form breaks
     * ONLY at the phrase's own joints — the " · " separator
     * becomes the line break, the one long approvals phrase
     * shortens to its head word, and the unlimited-alert
     * phrase breaks before its qualifier. Below 3 cells the
     * value is returned untouched (the 2-cell state always
     * fitted on one line). The full wording still lives one
     * tap away in Data details — this shapes the cell, never
     * the fact.
     */
    fun compactStripValue(value: String, cellCount: Int): String {
        if (cellCount < MAX_CELLS) return value
        val shortened = when {
            // QA2-005: an activity outcome is the cell's news —
            // at 3-cell width the summary reduces to the
            // outcome word alone ("Received 0.5 ETH · Failed"
            // → "Failed") instead of breaking mid-phrase. The
            // full wording still lives in the Activity feed
            // itself, one tap away.
            value.endsWith(" · Failed") -> "Failed"
            value.endsWith(" · Pending") -> "Pending"
            value == "Check incomplete" -> "Incomplete"
            value.endsWith(" unlimited detected") ->
                value.removeSuffix(" unlimited detected") + "\nunlimited detected"
            else -> value
        }
        return shortened.replace(" · ", "\n")
    }

    /** The approvals wording — shared by the strip cell and Data details. */
    fun approvalsText(approvals: ApprovalsCheck, nowMillis: Long): String = when (approvals) {
        ApprovalsCheck.NotChecked -> "Not checked"
        ApprovalsCheck.Checking -> "Checking…"
        is ApprovalsCheck.Result -> when {
            approvals.unlimitedCount > 0 -> "${approvals.unlimitedCount} unlimited detected"
            !approvals.complete -> "Check incomplete"
            nowMillis < approvals.checkedAtMillis ||
                nowMillis - approvals.checkedAtMillis > APPROVALS_STALE_MILLIS ->
                "Last seen: ${HeroPolicy.clockTime(approvals.checkedAtMillis)}"
            else -> "None in checked pairs"
        }
    }
}

/** Sort modes for the home list header (GPT-01 §2.5). */
enum class HomeSort { VALUE, NAME, CHANGE }

/** The neutral shape the home list policies sort/filter on. */
data class HomeRowData(
    val id: String,
    val name: String,
    val symbol: String,
    val network: String,
    val fiatUsd: BigDecimal?,
    val changeH24: BigDecimal?,
)

object HomeListPolicy {
    /**
     * While balances are hidden, amount-based ordering is
     * withdrawn (GPT-01 §3): the effective sort falls back to
     * NAME whatever was requested. The 24h change is market
     * data, but the spec withdraws amount-based options as a
     * class, so CHANGE falls back too.
     */
    fun effectiveSort(requested: HomeSort, hideBalances: Boolean): HomeSort =
        if (hideBalances && requested != HomeSort.NAME) HomeSort.NAME else requested

    /**
     * FIX-ALL BH-705: hiding balances withdraws amount
     * ORDERING (effectiveSort above) but must not destroy
     * the user's chosen sort. The menu therefore always
     * offers every mode and stores the REQUESTED mode;
     * while hidden the list renders NAME and the menu
     * says why, and unhiding restores the chosen sort
     * with no re-pick. (Before: the menu offered only
     * NAME while hidden, and tapping it overwrote the
     * stored sort, so unhiding stayed on Name.)
     */
    fun sortOptions(hideBalances: Boolean): List<HomeSort> =
        HomeSort.entries

    /** One-line menu note while hidden, else null. */
    fun sortHiddenNote(hideBalances: Boolean, requested: HomeSort): String? =
        if (hideBalances && requested != HomeSort.NAME) {
            "Balances hidden — sorted by name"
        } else {
            null
        }

    /** Descending with unknown (null) values always last. */
    private fun descNullsLast(a: BigDecimal?, b: BigDecimal?): Int = when {
        a == null && b == null -> 0
        a == null -> 1
        b == null -> -1
        else -> b.compareTo(a)
    }

    /**
     * QA2-004: the VALUE key at DISPLAY precision. The chain
     * below was already total (name → change → network → id),
     * but it compared full-precision values: dust holdings
     * worth fractions of a cent all DISPLAY as $0.00 yet never
     * tied, so their rows reshuffled against each other on
     * every price tick while looking identical. Quantising
     * the compared key to the cents the row prints makes
     * equal-looking rows actually tie and fall through to the
     * name leg — the visible order is then stable across
     * refreshes. Only the VALUE key is quantised; the NAME
     * and CHANGE chains keep full precision.
     */
    private fun displayCents(value: BigDecimal?): BigDecimal? =
        value?.setScale(2, RoundingMode.HALF_UP)

    /**
     * VALUE is the spec's default chain: value descending, then
     * name A–Z, then 24h change descending; unknowns last at
     * every step; final ties break by network, then the stable
     * row id, so the order is total and deterministic.
     */
    fun sorted(rows: List<HomeRowData>, mode: HomeSort): List<HomeRowData> {
        val byName = compareBy<HomeRowData> { it.name.lowercase() }
            .thenBy { it.network.lowercase() }
            .thenBy { it.id }
        return when (mode) {
            HomeSort.VALUE -> rows.sortedWith(
                Comparator<HomeRowData> { a, b ->
                    descNullsLast(displayCents(a.fiatUsd), displayCents(b.fiatUsd))
                }
                    .thenBy { it.name.lowercase() }
                    .then(Comparator<HomeRowData> { a, b -> descNullsLast(a.changeH24, b.changeH24) })
                    .thenBy { it.network.lowercase() }
                    .thenBy { it.id },
            )
            HomeSort.NAME -> rows.sortedWith(byName)
            HomeSort.CHANGE -> rows.sortedWith(
                Comparator<HomeRowData> { a, b -> descNullsLast(a.changeH24, b.changeH24) }
                    .then(byName),
            )
        }
    }

    /**
     * QA2-008: the home row's fiat figure. A KNOWN zero
     * balance is worth exactly $0.00 whatever the price feed
     * says — when the row's priced value is missing but its
     * balance is known to be zero, the figure is zero, not
     * the unknown-balance dash. A nonzero (or unknown)
     * balance with no priced value keeps the dash: the AUD-016
     * rule for an unreadable balance is untouched, because a
     * zero balance is a fact, not an estimate.
     */
    fun homeRowFiat(fiatUsd: BigDecimal?, isZeroBalance: Boolean): BigDecimal? =
        fiatUsd ?: if (isZeroBalance) BigDecimal.ZERO else null

    /**
     * POLISH-1 / P-C2 (Bawa, 8 Dec 2026): the home row's
     * per-unit price text. The price pipeline has always
     * populated AssetRow.usdPrice on the same refresh as the
     * totals (WalletViewModel.updatePricesAndTotal) — the row
     * simply never rendered it, so a row showed only its
     * holding value ($0.00 for every unheld asset) and no live
     * price anywhere. The price is market data, rendered
     * through the one price formatter (FiatMoney.formatPrice:
     * grouped, QA-021 precision — a real sub-cent price never
     * prints as $0.00). Null in, null out: an unfetched price
     * is an honest absence in the slot, never a stale or
     * fabricated figure — the same rule the change pill keeps.
     * Not masked by S1: a unit price reveals nothing about
     * the user's holdings (the change pill and the token
     * page's price already render unmasked on that basis).
     */
    fun rowPriceText(
        usdPrice: BigDecimal?,
        currency: FiatCurrency,
        rate: BigDecimal,
    ): String? = usdPrice?.let { FiatMoney.formatPrice(it, currency, rate) }

    /** Spoken twin: full plain figure, zeros and all. */
    fun rowPriceSpoken(
        usdPrice: BigDecimal?,
        currency: FiatCurrency,
        rate: BigDecimal,
    ): String? = usdPrice?.let { FiatMoney.spokenPrice(it, currency, rate) }

    /** Local filter over the loaded list only: name, symbol or network. */
    fun matches(row: HomeRowData, query: String): Boolean {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return true
        return row.name.lowercase().contains(q) ||
            row.symbol.lowercase().contains(q) ||
            row.network.lowercase().contains(q)
    }

    /** A priced holding worth more than zero and less than US$1. */
    fun isSmallBalance(row: HomeRowData): Boolean {
        val fiat = row.fiatUsd ?: return false
        return fiat.signum() > 0 && fiat < BigDecimal.ONE
    }

    /**
     * Splits the sorted rows into (visible, small-balance group).
     * The group is empty — everything visible — while balances
     * are hidden (collapsing on values the user cannot see would
     * leak that a holding is worth under a dollar) and while the
     * group is expanded.
     */
    fun partitionSmall(
        rows: List<HomeRowData>,
        hideBalances: Boolean,
        expanded: Boolean,
    ): Pair<List<HomeRowData>, List<HomeRowData>> {
        if (hideBalances || expanded) return rows to emptyList()
        val small = rows.filter { isSmallBalance(it) }
        if (small.isEmpty()) return rows to emptyList()
        val smallIds = small.map { it.id }.toSet()
        return rows.filter { it.id !in smallIds } to small
    }

    /**
     * The header's `Cached` tag: the list is showing the local
     * cache whenever no refresh has succeeded yet this session
     * or the last attempt failed.
     */
    fun showCachedTag(
        hasRows: Boolean,
        lastSuccessAtMillis: Long?,
        lastAttemptFailed: Boolean,
    ): Boolean = hasRows && (lastAttemptFailed || lastSuccessAtMillis == null)
}

/**
 * POLISH-1 / P-C1 (Bawa, 8 Dec 2026): the home search
 * overlay's scroll-dismiss decision. The overlay opens over
 * the home list; the list stays live beneath it, and ANY
 * scroll of that list — up or down, a drag or a fling —
 * dismisses the overlay. The decision is a pure function of
 * the list position captured when the overlay opened, the
 * current position, and whether a new scroll gesture has
 * started since: a position change dismisses (the list
 * moved), and a scroll start dismisses even at the top
 * edge, where a pull or an upward push cannot change the
 * offset — the gesture itself is the dismissal, not only
 * its effect.
 *
 * DEEP POLISH (Bawa: "Do everything", 8 Dec 2026): the
 * post-open grace window. POLISH-1's verification recorded a
 * quirk: while prices stream in, the list can drift a few
 * pixels on its own in the first moments after the overlay
 * opens, and that drift — not a user gesture — tripped the
 * position-change leg and closed the panel the user had
 * just asked for. The fix is a grace window of [GRACE_MS]
 * from the moment the overlay opens: inside the window a
 * position change ALONE does not dismiss (drift is not
 * intent), while a genuine scroll GESTURE still dismisses
 * immediately, window or not — the gesture leg is untouched,
 * so a user who opens the panel and deliberately scrolls is
 * never trapped behind it. Once the window has passed, the
 * original policy applies unchanged. [elapsedSinceOpenMs]
 * is measured on a monotonic clock from the open instant;
 * a negative elapsed (clock edge) counts as inside the
 * window — fail towards keeping the panel the user opened.
 */
object HomeSearchOverlayPolicy {

    /** Post-open grace: position drift alone cannot dismiss. */
    const val GRACE_MS: Long = 600L

    fun shouldDismiss(
        openIndex: Int,
        openOffset: Int,
        index: Int,
        offset: Int,
        scrollStarted: Boolean,
        elapsedSinceOpenMs: Long = Long.MAX_VALUE,
    ): Boolean {
        if (scrollStarted) return true
        val moved = index != openIndex || offset != openOffset
        if (!moved) return false
        // Inside the grace window, drift alone is not intent.
        return elapsedSinceOpenMs >= GRACE_MS
    }
}
