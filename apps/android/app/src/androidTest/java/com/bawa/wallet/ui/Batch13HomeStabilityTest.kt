package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * BATCH13 Worker B capture drive: home rows must not reorder
 * while a refresh updates (batch-12 perf finding: a tap
 * landed on APT, then BTC, as legs landed). Unlock triggers
 * the refresh; the visible token-name order is sampled
 * through the Updating… window and the relative order of
 * rows present in consecutive samples must never change
 * (new rows may only append). Shots: updating + settled.
 * Public test mnemonic wallet only.
 */
@OptIn(ExperimentalTestApi::class)
class Batch13HomeStabilityTest : Batch11Base() {

    // Home rows are title-only symbols (batch-11 home dump:
    // BNB / XPL / POL / ETH / SEI ... in list order).
    private val knownNames = setOf(
        "ETH", "BTC", "SOL", "POL", "BNB", "AVAX", "APT",
        "SUI", "XRP", "ADA", "DOT", "NEAR", "ATOM", "TON",
        "TRX", "LTC", "DOGE", "BCH", "ZEC", "DASH", "OSMO",
        "TIA", "INJ", "SEI", "RUNE", "XLM", "ALGO", "PEPE",
        "USDT", "USDC", "DAI", "AAVE", "LINK", "UNI", "XPL",
        "S", "OKB", "USDT0", "USD",
    )

    private fun visibleRowOrder(): List<String> =
        allTexts().filter { it in knownNames }.distinct()

    @Test
    fun homeOrderStableWhileUpdating() {
        RtLog.reset()
        armAutoLock()
        unlockIfNeeded()
        check(
            poll(30_000) { has("Tokens") || has("Total balance") },
            "home never composed; texts=${allTexts().take(20)}",
        )
        val samples = mutableListOf<List<String>>()
        var sawUpdating = false
        var shotUpdating = false
        var polls = 0
        var updatingPolls = 0
        val deadline = System.currentTimeMillis() + 60_000
        while (System.currentTimeMillis() < deadline) {
            polls++
            val updating = has("Updating")
            if (updating) updatingPolls++
            if (updating) {
                sawUpdating = true
                if (!shotUpdating && visibleRowOrder().size >= 3) {
                    shot("batch13-home-updating.png")
                    shotUpdating = true
                }
            }
            val order = visibleRowOrder()
            if (order.size >= 3 && samples.lastOrNull() != order) {
                samples += order
                RtLog.line("ORDER[${samples.size}] updating=$updating $order")
            }
            if (sawUpdating && !updating && samples.isNotEmpty()) break
            if (!sawUpdating && samples.size >= 2 &&
                (has("Updated") || has("Refresh failed"))
            ) break
            sleep(400)
            unlockIfNeeded()
        }
        // Settle shot + final order.
        sleep(1_500)
        val settled = visibleRowOrder()
        if (settled.size >= 3 && samples.lastOrNull() != settled) {
            samples += settled
            RtLog.line("ORDER[${samples.size}] settled $settled")
        }
        shot("batch13-home-settled.png")
        dump("batch13-home-settled")
        RtLog.line(
            "sawUpdating=$sawUpdating polls=$polls " +
                "updatingPolls=$updatingPolls samples=${samples.size}",
        )
        check(samples.isNotEmpty(), "no row-order samples captured")
        // The invariant: relative order of rows present in
        // consecutive samples never changes mid-refresh.
        // (The settle sample may legitimately take the true
        // sorted order in one move, so it is excluded from
        // the pairwise check when an Updating window was
        // observed; all pre-settle samples are checked.)
        val preSettle = if (sawUpdating && samples.size > 1) {
            samples.dropLast(1)
        } else {
            samples
        }
        for ((a, b) in preSettle.zipWithNext()) {
            val commonInA = a.filter { it in b }
            val commonInB = b.filter { it in a }
            assertTrue(
                "row order changed while updating: $a -> $b",
                commonInA == commonInB,
            )
        }
        RtLog.line("PASS batch13-home-order-stable samples=${samples.size}")
        assertTrue(failures.isEmpty())
    }
}
