package com.bawa.wallet.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bawa.wallet.ui.theme.HubTint

/**
 * DU-4 (deep-UI rebuild, spec §5.9): the Settings hub's
 * structure as data — the Astryx Settings pattern (a short
 * hub list → per-section screens) with the groupings the
 * spec names. This file is the pure half: which destinations
 * the hub carries, which of them open a sub-screen (the rest
 * navigate onward to an existing overlay), and where a
 * global-search deep link (G27's SettingsSection keys) lands.
 *
 * The inventory rule the tests pin: every destination the
 * old single-scroll Settings carried appears exactly once —
 * on the hub, or inside exactly one sub-screen. Nothing is
 * added and nothing is dropped; only homes change.
 */
enum class SettingsSubScreen {
    SECURITY,
    CONTACTS,
    APPEARANCE,
    CURRENCY,
    NETWORKS,
    ADVANCED,
}

object SettingsHubPolicy {

    /**
     * The hub's rows, in the spec §5.9 order (Accounts first,
     * Advanced last; the three Browser destinations grouped
     * directly after Accounts, where the old screen's first
     * section put them). Keys are the rows' stable identities
     * (their testTags are "settings-hub-<key>").
     */
    val HUB_KEYS: List<String> = listOf(
        "accounts",
        "approvals",
        "discover",
        "contacts",
        "security",
        "appearance",
        "currency",
        "networks",
        "advanced",
    )

    /**
     * Hub rows that open a sub-screen. Every other hub row
     * navigates onward to a destination that already exists
     * outside Settings (Accounts, Approvals,
     * Discover) and is not re-homed.
     */
    val SUB_SCREENS: Map<String, SettingsSubScreen> = mapOf(
        "contacts" to SettingsSubScreen.CONTACTS,
        "security" to SettingsSubScreen.SECURITY,
        "appearance" to SettingsSubScreen.APPEARANCE,
        "currency" to SettingsSubScreen.CURRENCY,
        "networks" to SettingsSubScreen.NETWORKS,
        "advanced" to SettingsSubScreen.ADVANCED,
    )

    /**
     * The G27 global-search SettingsSection keys — the exact
     * set GlobalSearchPolicy's catalogue names (pinned by
     * GlobalSearchPolicyTest). Every one must land somewhere:
     * a deep link that resolves to no sub-screen would strand
     * the user on the hub, one tap further from the section
     * the search promised than the old scroll-to behaviour.
     */
    val FOCUS_KEYS: Set<String> = setOf(
        "networks",
        "auto-lock",
        "privacy",
        "appearance",
        "change-password",
        "recovery-phrase",
        "address-book",
    )

    /**
     * Where a focus key lands. The old screen scrolled to the
     * section; the hub opens the sub-screen that now holds
     * it — the same destination, reached directly. Sections
     * that share a sub-screen (auto-lock, privacy, password
     * and recovery all live in Security & privacy) share its
     * landing. An unknown key resolves to null: the hub,
     * never a guess.
     */
    // DEEP-FIX (DL-234): production now consults FOCUS_KEYS
    // — a key outside the catalogue resolves to null — and
    // the dead "defense" branch is gone (Defense is a direct
    // global-search ActionRoute, not a SettingsSection focus
    // key; it appears in neither FOCUS_KEYS nor
    // GlobalSearchPolicy.ACTIONS).
    fun routeForFocus(key: String?): SettingsSubScreen? {
        if (key == null || key !in FOCUS_KEYS) return null
        return when (key) {
            "networks" -> SettingsSubScreen.NETWORKS
            "auto-lock", "privacy", "change-password", "recovery-phrase" ->
                SettingsSubScreen.SECURITY
            "appearance" -> SettingsSubScreen.APPEARANCE
            "address-book" -> SettingsSubScreen.CONTACTS
            else -> null
        }
    }

    /**
     * UI2-11 (DEEP-UI #4 / Phase-5 F2): the hub's height
     * budget. At the shipped row density the ten rows +
     * header + Lock measure ≈850 dp tall (UI-PASS-PLAN §3),
     * so on a short viewport — a small phone, split-screen —
     * Advanced and Lock sat below the fold, behind a scroll
     * the user has no reason to expect on a settings index:
     * the destinations wanted most when something is wrong
     * were the ones that could hide. Below this threshold
     * the hub composes at the compact density (HubRow's
     * compact padding, the hub's own spacers tightened) and
     * the whole index fits with no scroll; at or above it,
     * the shipped density renders exactly as before. The
     * threshold sits below the measured need and above the
     * plan's 640 dp acceptance point, and it keeps
     * mainstream tall viewports — the tour fixture
     * included — on the shipped density.
     */
    val COMPACT_BELOW_HEIGHT: Dp = 800.dp

    /** True when a hub viewport of [availableHeight] must
     *  use the compact density for the whole index — all
     *  ten rows and Lock — to fit without scrolling. */
    fun usesCompactDensity(availableHeight: Dp): Boolean =
        availableHeight < COMPACT_BELOW_HEIGHT

    /**
     * CORE-389: the fit depends on how many rows are
     * actually visible. The fixed 800 dp threshold was
     * calibrated for nine rows; with both Widget rows on
     * (eleven) the shipped density needs ~820 dp
     * (measured compact 630 dp at twelve rows pre-removal, plus the
     * 16 dp/row density delta and ~62 dp of header,
     * spacer and column padding), so an 800–819 dp
     * viewport scrolled with Advanced/Lock below the
     * fold. Density is now chosen against the visible
     * row count: compact whenever the shipped density
     * cannot fit whole. Rows stay on the 48 dp floor;
     * title-only is untouched.
     */
    fun shippedDensityNeed(visibleRows: Int): Dp =
        (116 + 72 * visibleRows.coerceIn(0, HUB_KEYS.size)).dp

    fun usesCompactDensity(availableHeight: Dp, visibleRows: Int): Boolean =
        availableHeight < shippedDensityNeed(visibleRows)

    /**
     * UI2-11 fix round: the compact constants, as data.
     * The first build under-measured its own compact hub:
     * the VM probe at verification (a true 640 dp hub
     * column, ScrollAxisRange read directly) measured the
     * compact content at 686 dp — rows 11 × 49.5 = 544.5,
     * the header block (Back 40 + title 37 + its spacer 8)
     * 85, Lock 40, the remaining spacers and column
     * padding ~16.5 — an overflow of ~46 dp, not the fit
     * the branch arithmetic promised (≈634). The missing
     * dp come out of the compact mode only, from these
     * constants: rows stand on the 48 dp touch-target
     * floor (COMPACT_ROW_MIN_HEIGHT, with the vertical
     * padding inside it) for −13 across the eleven, the
     * header folds Back and the title onto one line and
     * its spacer drops to COMPACT_HEADER_SPACER for −39
     * (the 85 block → ~46), and the pre-Lock spacer and
     * the column padding halve for −12. Total saving
     * ≈ 64: expected compact total ≈ 622 dp, inside the
     * 640 dp acceptance point with margin; a pessimistic
     * reading of the same components (divider at a full
     * dp, title at the top of its range) saves ≈ 52 and
     * lands ≈ 634, still inside. The default density
     * reads none of these values and renders exactly as
     * shipped.
     *
     * TITLE-ONLY verification (8 Dec 2026, the build machine
     * probe, UI2 calibration — the smallest viewport at
     * which every row and Lock display with no scroll):
     * the title-only hub measures 547 dp with the Widget
     * features off (ten rows) and 650 dp with Price
     * alerts and Gas tracker on (twelve rows). The 622
     * estimate above predates the summary removals; the
     * measured totals supersede it. Runs and method are
     * recorded in branches/TITLEONLY-title-only.md.
     *
     * QA2FIX verification (8 Dec 2026, the build machine probe,
     * same UI2 calibration, recorded verification edit):
     * QA2-007 removed the hub back row at the tab root,
     * and the hub now measures 526 dp with the Widget
     * features off (ten rows) and 630 dp with Price
     * alerts and Gas tracker on (twelve rows); both
     * thresholds were verified failing 2 dp lower. The
     * 526 and 630 totals supersede the 547 and 650
     * above. Recorded in branches/QA2FIX-fixes.md.
     */
    val COMPACT_ROW_MIN_HEIGHT: Dp = 48.dp
    val COMPACT_ROW_VERTICAL_PADDING: Dp = 2.dp
    val COMPACT_HEADER_SPACER: Dp = 4.dp
    val COMPACT_LOCK_SPACER: Dp = 4.dp
    val COMPACT_COLUMN_VERTICAL_PADDING: Dp = 4.dp

    /**
     * VR-5 (visual redesign spec section 3.6): the hub
     * rows' icon-disc tints. The ten rows stopped
     * reading as ten identical grey discs: each row's
     * disc takes a neutral tint from the small fixed
     * HubTint set, assigned by hub order as a strict cycle
     * (indigo, violet, slate, teal, repeating), so adjacent
     * rows never share a tint and the assignment is a
     * system, not ten ad-hoc choices. The tints are
     * decoration only — they carry no state and no meaning
     * a word does not already carry; copy, order, structure
     * and both density modes are untouched. An unknown key
     * resolves to the brand slot, never a guess at a
     * neighbour's tint.
     */
    private val TINT_CYCLE: List<HubTint> = listOf(
        HubTint.INDIGO,
        HubTint.VIOLET,
        HubTint.SLATE,
        HubTint.TEAL,
    )

    /** The tint slot for one hub row, by its HUB_KEYS key. */
    fun tintFor(key: String): HubTint {
        val index = HUB_KEYS.indexOf(key)
        return if (index < 0) HubTint.INDIGO else TINT_CYCLE[index % TINT_CYCLE.size]
    }
}


/**
 * C3 item 8: the Networks list's pure decisions — search
 * matching (name / symbol / chain id) and the recent list
 * (display only; a multichain wallet has no active chain
 * to switch, so "switching" is finding + opening fast).
 */
object NetworkListPolicy {
    fun matches(query: String, name: String, symbol: String, chainId: Long): Boolean {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return true
        return name.lowercase().contains(q) ||
            symbol.lowercase().contains(q) ||
            chainId.toString() == q
    }

    /** Most-recent first, de-duplicated, capped at 3. */
    fun recentAfter(current: List<Long>, chainId: Long): List<Long> =
        (listOf(chainId) + current.filter { it != chainId }).take(3)

    fun parseRecent(stored: String?): List<Long> =
        stored?.split(",")?.mapNotNull { it.trim().toLongOrNull() }
            ?.distinct()?.take(3) ?: emptyList()
}
