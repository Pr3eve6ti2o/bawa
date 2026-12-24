package com.bawa.wallet.ui

/**
 * G5 — the Defense report's pure model (gap audit D14; Play
 * §1.4: security merchandised as a visible surface). The
 * Defense screen reports what the wallet's checks are, whether
 * each one is on, and — only where the wallet actually records
 * an outcome — the last result. Nothing here invents a result:
 * checks that run at review time and store nothing say so, in
 * those words. No gate logic lives here; B17/B18 behaviour is
 * untouched.
 *
 * VU7: each row also carries a chip + one-line summary for the
 * surface; [Row.detailText] remains the full explanation,
 * shown verbatim in the row's detail sheet.
 *
 * DU-7: the row titles are the glossary's plain-language
 * names (§4.4); the precise technical name survives as
 * [Row.technicalName], shown in the row's detail sheet.
 * [Row.detailText] is byte-identical to G5's — the rename
 * touches titles and the approvals chip label only. Rows
 * also carry their §5.8 group for the screen's two
 * sections. The W2C2 allowlist row keeps its title,
 * wording and tags (its name was already plain).
 */
object DefensePolicy {

    enum class Tone { ON, OFF, NEUTRAL }

    /** DU-7 (§5.8): the report's two sections. */
    enum class Group { BEFORE_YOU_SIGN, RECORDS }

    data class Row(
        val title: String,
        val stateText: String,
        val detailText: String,
        val tone: Tone,
        /**
         * VU7: the chip the surface row carries (usually the
         * state word itself) and the one-line summary under the
         * title. [detailText] is unchanged — it is the sheet's
         * verbatim text now, not the surface's.
         */
        val chipText: String,
        val summaryText: String,
        /** DU-7: the precise technical name (the pre-rename
         *  title), shown in the detail sheet under the plain
         *  title — the glossary's right column. Equal to
         *  [title] where no rename applies. */
        val technicalName: String,
        /** DU-7: which of the screen's two sections the
         *  row renders under. */
        val group: Group,
    )

    /** A screen that actually ran (recorded at Send prepare:
     *  the token screen on token sends, the recipient screen on
     *  native sends — G5 addendum). */
    data class LastScreen(
        val level: String,
        val flags: String,
        val failure: String,
        /** Preformatted by the caller ("14:02") — the policy stays clock-free. */
        val timeText: String,
    )

    fun rows(
        screeningOn: Boolean,
        calldataOn: Boolean,
        relationshipOn: Boolean,
        ceilingPct: Int,
        gateSend: Boolean,
        gateSwap: Boolean,
        gateReveal: Boolean,
        lastScreen: LastScreen?,
        // W2C2: the allowlist mode's report row. Defaulted off
        // so pre-W2C2 call sites keep their meaning; the Defense
        // screen passes the live pref.
        allowlistOn: Boolean = false,
    ): List<Row> = listOf(
        Row(
            title = "Address & token checks",
            technicalName = "Token & recipient screening",
            group = Group.BEFORE_YOU_SIGN,
            stateText = if (screeningOn) "On" else "Off",
            detailText = when {
                !screeningOn ->
                    "Off — sends are not screened, and review screens say so."
                lastScreen == null ->
                    "Last result: no screen has run yet. A screen runs when you prepare a send."
                else -> {
                    val flagsPart = if (lastScreen.flags.isBlank()) "" else " — ${lastScreen.flags}"
                    val failurePart = if (lastScreen.failure.isBlank()) {
                        ""
                    } else {
                        " (check failed: ${lastScreen.failure.lowercase()})"
                    }
                    "Last result: ${lastScreen.level}$flagsPart · ${lastScreen.timeText}$failurePart"
                }
            },
            tone = if (screeningOn) Tone.ON else Tone.OFF,
            chipText = if (screeningOn) "On" else "Off",
            summaryText = when {
                !screeningOn -> "Not running"
                lastScreen == null -> "No screen has run yet"
                else -> {
                    val failurePart = if (lastScreen.failure.isBlank()) {
                        ""
                    } else {
                        " · check failed"
                    }
                    "Last result: ${lastScreen.level} · ${lastScreen.timeText}$failurePart"
                }
            },
        ),
        Row(
            title = "Swap instruction check",
            technicalName = "Calldata verification",
            group = Group.BEFORE_YOU_SIGN,
            stateText = if (calldataOn) "On" else "Off",
            detailText = if (calldataOn) {
                "Runs before every swap signature. There is no stored result: " +
                    "a failed verification blocks the swap before signing."
            } else {
                "Off — swap calldata is not verified before signing, and the swap review says so."
            },
            tone = if (calldataOn) Tone.ON else Tone.OFF,
            chipText = if (calldataOn) "On" else "Off",
            summaryText = if (calldataOn) {
                "Runs before every swap signature"
            } else {
                "Not verified before signing"
            },
        ),
        Row(
            title = "Sent before",
            technicalName = "Recipient history",
            group = Group.BEFORE_YOU_SIGN,
            stateText = if (relationshipOn) "On" else "Off",
            detailText = if (relationshipOn) {
                "At review, the recipient is compared against this wallet's own " +
                    "confirmed sends. Nothing is stored beyond the history itself."
            } else {
                "Off — reviews do not show whether you have sent to a recipient before."
            },
            tone = if (relationshipOn) Tone.ON else Tone.OFF,
            chipText = if (relationshipOn) "On" else "Off",
            summaryText = if (relationshipOn) {
                "Compared against your confirmed sends at review"
            } else {
                "Not shown at review"
            },
        ),
        Row(
            title = "Price limit",
            technicalName = "Price-impact ceiling",
            group = Group.BEFORE_YOU_SIGN,
            stateText = "Blocks above $ceilingPct%",
            detailText = "Swaps at 50% price impact or more are always blocked, " +
                "whatever this is set to. There is no override.",
            tone = Tone.NEUTRAL,
            chipText = "Blocks above $ceilingPct%",
            summaryText = "50%+ is always blocked — no override",
        ),
        Row(
            title = "First-time warnings",
            technicalName = "First-use safety gates",
            group = Group.RECORDS,
            stateText = listOf(
                "Send ${gateText(gateSend)}",
                "Swap ${gateText(gateSwap)}",
                "Phrase reveal ${gateText(gateReveal)}",
            ).joinToString(" · "),
            detailText = "One-time warnings each surface shows before its first use. " +
                "A gate marked “not shown yet” will appear before that action can proceed.",
            tone = Tone.NEUTRAL,
            chipText = "One-time",
            summaryText = listOf(
                "Send ${gateText(gateSend)}",
                "Swap ${gateText(gateSwap)}",
                "Phrase reveal ${gateText(gateReveal)}",
            ).joinToString(" · "),
        ),
        Row(
            title = "Permissions for tokens",
            technicalName = "Token approvals",
            group = Group.RECORDS,
            stateText = "Live read",
            detailText = "Allowances are read from the chain when you open Token " +
                "approvals — never cached as a verdict.",
            tone = Tone.NEUTRAL,
            // DU-7 (§5.8): the chip's label is the glossary's
            // "Checked live"; stateText keeps the policy's
            // state word (it is not a surface label anymore).
            chipText = "Checked live",
            summaryText = "Read from the chain when you open approvals",
        ),
        Row(
            title = "Address allowlist",
            technicalName = "Address allowlist",
            group = Group.BEFORE_YOU_SIGN,
            stateText = if (allowlistOn) {
                "On — first-time recipients need an acknowledgement"
            } else {
                "Off"
            },
            detailText = "Warn before I send to an address that isn't in my " +
                "contacts, one of my own accounts, or an address I've confirmed " +
                "a payment to on that network before.",
            tone = if (allowlistOn) Tone.ON else Tone.OFF,
            chipText = if (allowlistOn) "On" else "Off",
            summaryText = if (allowlistOn) {
                "First-time recipients need an acknowledgement"
            } else {
                "Off"
            },
        ),
    )

    private fun gateText(passed: Boolean): String = if (passed) "shown" else "not shown yet"
}
