package com.bawa.wallet.ui

import java.math.BigDecimal

/**
 * BUGFIX B3 (Step 3 money screens): the plain-language and
 * grouping decisions for Portfolio / Send / Swap / Receive /
 * Token, as pure functions so every wording is unit-pinned.
 * Screens render these strings; no fact is upgraded here —
 * a status line says exactly what the underlying check said,
 * in words a first-time user can act on.
 */
object MoneyScreensPolicy {

    // ---- Portfolio status strip ----

    /** "Network fees: normal" — the fee band in plain words. */
    fun feesStatus(bandText: String?): String? = when (bandText) {
        "Low" -> "Network fees: low"
        "Typical" -> "Network fees: normal"
        "High" -> "Network fees: high"
        else -> null
    }

    /** The approvals check, verdict + next step in one line. */
    fun approvalsStatus(text: String): String = when {
        // FINAL-TOUR-1 defect 2: the chip is tappable (it
        // opens Token approvals, which rescans) — say so,
        // instead of an unexplained banner with no next step.
        text == "Check incomplete" -> "Approval check unfinished — tap to review"
        text == "Not checked" -> "Approvals not checked — tap to check"
        text == "Checking…" -> "Approvals: checking…"
        text == "None in checked pairs" -> "Approvals: none found"
        text.endsWith(" unlimited detected") ->
            "${text.removeSuffix(" unlimited detected")} unlimited approvals"
        text.startsWith("Last seen:") -> "Approvals: ${text.lowercase()}"
        else -> "Approvals: $text"
    }

    // ---- Send ----

    /**
     * The pinned Review button's label: when it cannot run it
     * names the missing step instead of inviting a tap into an
     * error. Busy keeps "Review" (the spinner carries state).
     */
    fun sendCtaLabel(
        hasAsset: Boolean,
        hasRecipient: Boolean,
        amountAboveZero: Boolean,
        // D5 walkthrough: a known shortfall blocks on the
        // button itself (Swap's over-balance precedent) —
        // Review no longer invites a tap into a prepare
        // error when the form already knows the balance
        // cannot cover amount + fee. Null = no shortfall
        // known (unknown balances never block here).
        shortfallSymbol: String? = null,
        recipientInvalid: Boolean = false,
    ): String = when {
        !hasAsset -> "Select asset"
        // BH-011: a known shortfall outranks the missing
        // recipient — amount > balance must warn immediately,
        // not hide behind "Enter recipient".
        shortfallSymbol != null && amountAboveZero ->
            "Not enough $shortfallSymbol"
        !hasRecipient -> "Enter recipient"
        recipientInvalid -> "Check recipient"
        !amountAboveZero -> "Enter amount"
        shortfallSymbol != null -> "Not enough $shortfallSymbol"
        else -> "Review"
    }

    fun sendCtaEnabled(
        hasAsset: Boolean,
        hasRecipient: Boolean,
        amountAboveZero: Boolean,
        busy: Boolean,
        hasShortfall: Boolean = false,
        recipientInvalid: Boolean = false,
    ): Boolean = hasAsset && hasRecipient && amountAboveZero &&
        !busy && !hasShortfall && !recipientInvalid

    /**
     * R1 (gap #3): the send form's fee line as ONE built
     * string. It shipped as two adjacent text nodes and
     * rendered "Network feeStandard" — the space between
     * label and tier belonged to layout, and layout dropped
     * it. One string owns its separators; CopyLintPolicy
     * pins the result.
     */
    fun feeLine(tierLabel: String, estimateText: String?): String =
        if (estimateText != null) {
            "Network fee · $tierLabel · $estimateText"
        } else {
            "Network fee · $tierLabel"
        }

    /**
     * R1 (gap #5): the generic send-form CTA label — the
     * blocker when it cannot run, the verb when it can.
     * Shared by the non-EVM send forms and NFT transfer,
     * whose buttons previously sat disabled under their
     * ready label with no reason on the button itself.
     */
    fun sendFormCtaLabel(
        recipientBlank: Boolean,
        amountValid: Boolean,
        readyLabel: String,
        // BH-512: an invalid recipient (or an amount over
        // balance) must be named on the button — "Review
        // send" over a disabled CTA read as a dead tap.
        recipientInvalid: Boolean = false,
        overBalance: Boolean = false,
    ): String = when {
        recipientBlank -> "Enter recipient"
        recipientInvalid -> "Check recipient"
        !amountValid -> "Enter amount"
        overBalance -> "Not enough balance"
        else -> readyLabel
    }

    /**
     * R1 (gap #5): Swap's Get-quote CTA names its blocker
     * on the button (the reference/reference pattern), replacing
     * the separate reason line above a grey button.
     */
    fun swapCtaLabel(
        hasFrom: Boolean,
        hasTo: Boolean,
        amountValid: Boolean,
        overBalance: Boolean,
    ): String = when {
        !hasFrom || !hasTo -> "Select tokens"
        !amountValid -> "Enter amount"
        // RECHECK2 (Bawa: "Swap is not working"): a quote
        // is information, not a spend — over-balance must not
        // dead-end the CTA. The shortfall line still shows,
        // and Confirm stays blocked over balance.
        else -> "Get quote"
    }

    // ---- R1 home de-clutter (gap #1) ----

    /**
     * What still earns a place on home: only the actionable
     * — an approvals alert (safety) and pending transactions.
     * Fees, latest activity and staked figures are context:
     * fees live in Data details, activity and positions are
     * footer rows. A calm home shows no status strip at all.
     */
    data class HomeChip(val label: String, val alert: Boolean, val kind: Kind) {
        enum class Kind { APPROVALS, PENDING }
    }

    fun homeChips(
        approvalsText: String,
        pendingCount: Int,
        // FINAL-TOUR-1 defect 2: live approvals the check
        // actually found. An unfinished check that found
        // none earns no Home banner (a fresh wallet sat
        // under it all session); the unfinished fact stays
        // in Data details and Token approvals, and the
        // check re-runs on the short retry window
        // (HomeStripPolicy.approvalsRecheckDue). Null =
        // count unknown (fixtures) — keep the chip.
        approvalsFound: Int? = null,
    ): List<HomeChip> = buildList {
        // Unlimited approvals and an unfinished check that
        // found approvals are actionable (safety, untouched).
        // Anatomy B (RT2): "Not checked" is NOT — the check
        // auto-runs, and its transient banner pushed Home
        // +60dp then vanished. The fact stays in Data
        // details and Token approvals; "checking…" and the
        // scoped clear state were already not furniture.
        val approvalsActionable = approvalsText.endsWith(" unlimited detected") ||
            (approvalsText == "Check incomplete" && approvalsFound != 0)
        if (approvalsActionable) {
            add(HomeChip(approvalsStatus(approvalsText), alert = true, HomeChip.Kind.APPROVALS))
        }
        if (pendingCount > 0) {
            add(
                HomeChip(
                    if (pendingCount == 1) "1 pending" else "$pendingCount pending",
                    alert = false,
                    HomeChip.Kind.PENDING,
                ),
            )
        }
    }

    // ---- R2: quantified shortfall (gap #4/#9) ----

    /**
     * "Need ~0.25 ETH more" — the top-up figure, not just
     * "insufficient". Null when [haveRaw] covers [needRaw].
     * The figure is rounded UP at 6 decimal places so it
     * never understates what is missing; the "~" carries
     * the fee-estimate honesty where the caller folded an
     * estimated fee into [needRaw].
     */
    fun shortfallLine(
        needRaw: java.math.BigInteger,
        haveRaw: java.math.BigInteger,
        decimals: Int,
        symbol: String,
    ): String? {
        val diff = needRaw - haveRaw
        if (diff.signum() <= 0) return null
        val units = java.math.BigDecimal(diff)
            .divide(java.math.BigDecimal.TEN.pow(decimals))
            .setScale(6, java.math.RoundingMode.CEILING)
            .stripTrailingZeros()
        // BH-306/107: grouped like every other money figure
        // ("Need ~1,315,766 ETH more", never a bare digit run).
        return "Need ~${groupPlain(units.toPlainString())} $symbol more"
    }

    /** Thousands-group the integer part of a plain decimal. */
    fun groupPlain(plain: String): String {
        val dot = plain.indexOf('.')
        val intPart = if (dot >= 0) plain.substring(0, dot) else plain
        val fracPart = if (dot >= 0) plain.substring(dot) else ""
        val sign = if (intPart.startsWith("-")) "-" else ""
        val digits = intPart.removePrefix("-")
        if (digits.isEmpty() || !digits.all { it.isDigit() }) return plain
        val grouped = digits.reversed().chunked(3).joinToString(",").reversed()
        return "$sign$grouped$fracPart"
    }

    // ---- R2: swap fee taxonomy sheet (gap #9) ----

    /** One labelled row of the Fees & route sheet. */
    data class FeeRow(val label: String, val value: String)

    /**
     * Network / provider / impact / tolerance / route in one
     * sheet, each named, none invented: a zero network fee
     * is called "Free", an unstated one says so, provider
     * lines are the quote's own verbatim (the integrator-fee
     * line already states charged / none / not stated), and
     * an unmeasurable impact is "Unknown", never 0%.
     */
    fun feeTaxonomyRows(
        networkFeeUsdText: String?,
        networkFeeIsZero: Boolean,
        providerLines: List<String>,
        impactText: String?,
        toleranceText: String?,
        routeText: String,
        minReceivedText: String,
        // Batch 3 (minor12h item 3): the professional
        // breakdown — hop rows, gas split, rate, source,
        // est. time. All defaulted; absent = row omitted,
        // never invented.
        hopRows: List<FeeRow> = emptyList(),
        networkFeeDetail: String? = null,
        rateText: String? = null,
        sourceText: String? = null,
        estTimeText: String? = null,
    ): List<FeeRow> = buildList {
        add(FeeRow("Route", routeText))
        addAll(hopRows)
        if (sourceText != null) add(FeeRow("Source", sourceText))
        if (rateText != null) add(FeeRow("Rate", rateText))
        add(
            FeeRow(
                "Network fee",
                when {
                    networkFeeIsZero -> "Free"
                    networkFeeUsdText != null -> "≈ $networkFeeUsdText"
                    else -> "Not stated"
                } + (networkFeeDetail?.let { " · $it" } ?: ""),
            ),
        )
        if (providerLines.isEmpty()) {
            add(FeeRow("Provider fees", "Not stated"))
        } else {
            providerLines.forEach { add(FeeRow("Provider fees", it)) }
        }
        add(FeeRow("Price impact", impactText ?: "Unknown"))
        if (toleranceText != null) add(FeeRow("Slippage", toleranceText))
        if (estTimeText != null) add(FeeRow("Est. time", estTimeText))
        add(FeeRow("Minimum received", minReceivedText))
    }

    // ---- Swap ----

    /** Hint under "You receive" before a quote exists. */
    // Makeover round 2: no hint — the CTA reason line already
    // names the missing step; a third copy read as an error.
    fun swapReceiveHint(hasQuote: Boolean, amountEntered: Boolean): String? = null

    // ---- Receive grouping ----

    /**
     * Held first, then recent, then the rest — each group in
     * its input order, no asset in two groups. Empty groups
     * are omitted; a single group needs no heading (the caller
     * renders headings only when more than one group exists).
     */
    fun receiveGroups(
        targets: List<ReceiveAsset>,
        recentKeys: List<String>,
    ): List<Pair<String, List<ReceiveAsset>>> {
        val held = targets.filter { it.held }
        val heldKeys = held.map { it.key }.toSet()
        val recent = recentKeys.mapNotNull { key ->
            targets.firstOrNull { it.key == key && it.key !in heldKeys }
        }
        val placed = heldKeys + recent.map { it.key }.toSet()
        val rest = targets.filter { it.key !in placed }
        return listOf(
            "You hold" to held,
            "Recent" to recent,
            "All assets" to rest,
        ).filter { it.second.isNotEmpty() }
    }

    /** Recent receive keys, newest first, capped, de-duplicated. */
    fun recordRecent(recentKeys: List<String>, key: String, cap: Int = 5): List<String> =
        (listOf(key) + recentKeys.filter { it != key }).take(cap)

    fun recentKeysToStored(keys: List<String>): String = keys.joinToString(",")
    fun recentKeysFromStored(stored: String?): List<String> =
        stored?.split(",")?.filter { it.isNotBlank() } ?: emptyList()

    // ---- Token page ----

    /** Sparse series honesty: few points, rough line — said plainly. */
    fun chartSparseLine(pointCount: Int): String? =
        if (pointCount in 2 until SPARSE_POINTS) {
            "Few price points — chart is rough"
        } else {
            null
        }

    const val SPARSE_POINTS: Int = 8

    fun lowLabel(figure: String): String = "Low $figure"
    fun highLabel(figure: String): String = "High $figure"

    /**
     * Identity subtitle without repeating the title: when the
     * name already is the network (Ethereum / ETH · Ethereum),
     * the symbol alone is the subtitle.
     */
    fun tokenSubtitle(name: String, symbol: String, network: String): String =
        if (name.equals(network, ignoreCase = true) ||
            name.equals(symbol, ignoreCase = true)
        ) {
            symbol
        } else {
            "$symbol · $network"
        }

    /** Receive row subtitle: state only, never a repeat of the title. */
    // Makeover round 2 title-only: subtitle is network state
    // only, and only when the title doesn't already say it.
    fun receiveRowSubtitle(name: String, symbol: String, network: String): String? =
        if (name.equals(network, ignoreCase = true)) null else network
}
