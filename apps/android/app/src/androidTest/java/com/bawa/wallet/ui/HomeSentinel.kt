package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag

/**
 * Fix batch R (17 Dec 2026): the one shipped-Home sentinel
 * every real-app drive waits on, in one place.
 *
 * The old sentinel text — the retired "Total · USD" hero
 * caption (historical) — no longer renders on a fresh
 * import: the caption is now "Balance · <currency>
 * [· freshness]" (`home-balance-label`, Portfolio.kt) and
 * the figure is `hero-total` (contentDescription
 * "Total balance …"). `HeroPolicy.caption()` only renders
 * "Priced subtotal · USD" in the unpriced-nonzero branch.
 * 141 navigating copies of the stale text across 85
 * androidTest files failed identically (fix batch Q); this
 * helper is the single replacement so the next anatomy
 * change is a one-file edit. Same package as every caller,
 * so no import churn.
 *
 * Both tags compose together in the non-Collectibles
 * segment only, exactly where the old caption rendered, so
 * presence/absence intent is preserved (Collectibles
 * collapses the hero: both absent).
 */
const val HOME_TOTAL_TAG = "hero-total"
const val HOME_BALANCE_LABEL_TAG = "home-balance-label"

/** Matcher for the Home hero total, for embedded waits. */
fun homeTotalMatcher() = hasTestTag(HOME_TOTAL_TAG)

/** All Home hero-total nodes (0 or 1 in the shipped UI). */
fun ComposeTestRule.homeTotalNodes() =
    onAllNodesWithTag(HOME_TOTAL_TAG)

/** The single Home hero-total node, for asserts. */
fun ComposeTestRule.homeTotalNode() =
    onNodeWithTag(HOME_TOTAL_TAG)

/** True when the Home hero total is composed right now. */
fun ComposeTestRule.homeTotalPresent(): Boolean =
    homeTotalNodes().fetchSemanticsNodes().isNotEmpty()

/**
 * Wait for Home: the hero total within [timeoutMs] (the
 * caller's original sentinel timeout, preserved), then the
 * balance caption label (DU1/DU4 pattern; same composition
 * block, so it lands in the same frame in practice).
 */
@OptIn(ExperimentalTestApi::class)
fun ComposeTestRule.waitForHomeTotal(timeoutMs: Long) {
    waitUntilExactlyOneExists(homeTotalMatcher(), timeoutMs)
    waitUntilExactlyOneExists(hasTestTag(HOME_BALANCE_LABEL_TAG), 10_000)
}

/**
 * Poll for Home up to [timeoutMs]; returns success instead
 * of throwing (the qaWaitTextExists contract, for
 * accept-either landings).
 */
fun qaWaitHomeTotal(rule: ComposeTestRule, timeoutMs: Long): Boolean {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
        if (rule.homeTotalPresent()) return true
        try {
            Thread.sleep(400)
        } catch (_: InterruptedException) {
        }
    }
    return rule.homeTotalPresent()
}
