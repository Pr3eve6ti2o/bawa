package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * R1 rebuild batch: shared-kit policies, home de-clutter
 * chips, CTA blocker labels, and the copy lint that guards
 * the "Network feeStandard" glued-words class (gap #3).
 */
class R1RebuildTest {

    // ---- copy lint: detector self-test (planted defects) ----

    @Test
    fun copyLintCatchesGluedWords() {
        assertTrue(CopyLintPolicy.violations("Network feeStandard").isNotEmpty())
        assertTrue(CopyLintPolicy.violations("Done.Next step").isNotEmpty())
        assertTrue(CopyLintPolicy.violations("Two  spaces").isNotEmpty())
        assertTrue(CopyLintPolicy.violations(" trailing").isNotEmpty())
    }

    @Test
    fun copyLintPassesCleanCopyAndBrands() {
        assertTrue(CopyLintPolicy.isClean("Network fee · Standard · about 0.000028 ETH est."))
        assertTrue(CopyLintPolicy.isClean("Connect with stETH"))
        assertTrue(CopyLintPolicy.isClean("Approval check unfinished — tap to review"))
        assertTrue(CopyLintPolicy.isClean("No balance yet"))
        // Integration2: LI.FI brand dot is not glued copy.
        assertTrue(CopyLintPolicy.isClean("One LI.FI route. Delivery is tracked."))
    }

    @Test
    fun everyShippedStringResourceIsCopyClean() {
        val res = listOf(
            File("app/src/main/res/values/strings.xml"),
            File("src/main/res/values/strings.xml"),
            File("../app/src/main/res/values/strings.xml"),
        ).firstOrNull { it.exists() }
            ?: error("strings.xml not found from ${File(".").absolutePath}")
        val values = Regex("""<string[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(res.readText())
            .map { it.groupValues[1].replace(Regex("<[^>]+>"), "").replace("\\'", "'").trim() }
            .toList()
        assertTrue("expected the shipped string table", values.size > 280)
        val bad = values.flatMap { CopyLintPolicy.violations(it) }
        assertEquals("copy-lint violations in strings.xml", emptyList<String>(), bad)
    }

    @Test
    fun policyBuiltSurfaceLinesAreCopyClean() {
        val lines = listOf(
            MoneyScreensPolicy.feeLine("Standard", "about 0.000028 ETH est."),
            MoneyScreensPolicy.feeLine("Slow · may get stuck", null),
            MoneyScreensPolicy.feeLine("Fast · costs more", "about 0.001 ETH est."),
            MoneyScreensPolicy.approvalsStatus("Check incomplete"),
            MoneyScreensPolicy.approvalsStatus("2 unlimited detected"),
            MoneyScreensPolicy.feesStatus("Typical")!!,
            RestoreEmptyPolicy.LINE,
        )
        lines.forEach { assertTrue(it, CopyLintPolicy.isClean(it)) }
    }

    // ---- fee line ----

    @Test
    fun feeLineOwnsItsSeparators() {
        assertEquals(
            "Network fee · Standard · about 0.000028 ETH est.",
            MoneyScreensPolicy.feeLine("Standard", "about 0.000028 ETH est."),
        )
        assertEquals("Network fee · Standard", MoneyScreensPolicy.feeLine("Standard", null))
    }

    // ---- CTA blocker labels (gap #5) ----

    @Test
    fun swapCtaNamesItsBlocker() {
        assertEquals("Select tokens", MoneyScreensPolicy.swapCtaLabel(false, true, true, false))
        assertEquals("Select tokens", MoneyScreensPolicy.swapCtaLabel(true, false, true, false))
        // RECHECK2: over-balance still quotes; Confirm is the blocked step.
        assertEquals("Get quote", MoneyScreensPolicy.swapCtaLabel(true, true, true, true))
        assertEquals("Enter amount", MoneyScreensPolicy.swapCtaLabel(true, true, false, false))
        assertEquals("Get quote", MoneyScreensPolicy.swapCtaLabel(true, true, true, false))
    }

    @Test
    fun sendFormCtaNamesItsBlocker() {
        assertEquals(
            "Enter recipient",
            MoneyScreensPolicy.sendFormCtaLabel(true, false, "Review send"),
        )
        assertEquals(
            "Enter amount",
            MoneyScreensPolicy.sendFormCtaLabel(false, false, "Review send"),
        )
        assertEquals(
            "Review send",
            MoneyScreensPolicy.sendFormCtaLabel(false, true, "Review send"),
        )
    }

    @Test
    fun blockerLabelsAreAtMostThreeWords() {
        val labels = listOf(
            MoneyScreensPolicy.swapCtaLabel(false, false, false, false),
            MoneyScreensPolicy.swapCtaLabel(true, true, true, true),
            MoneyScreensPolicy.swapCtaLabel(true, true, false, false),
            MoneyScreensPolicy.sendFormCtaLabel(true, false, "Review send"),
            MoneyScreensPolicy.sendFormCtaLabel(false, false, "Review send"),
            MoneyScreensPolicy.sendCtaLabel(false, false, false),
            MoneyScreensPolicy.sendCtaLabel(true, false, false),
            MoneyScreensPolicy.sendCtaLabel(true, true, false),
        )
        labels.forEach {
            assertTrue(it, it.split(" ").size <= 3)
            assertTrue(it, CopyLintPolicy.isClean(it))
        }
    }

    // ---- home chips (gap #1) ----

    @Test
    fun calmHomeShowsNoChips() {
        assertEquals(
            emptyList<MoneyScreensPolicy.HomeChip>(),
            MoneyScreensPolicy.homeChips("None in checked pairs", pendingCount = 0),
        )
        assertEquals(
            emptyList<MoneyScreensPolicy.HomeChip>(),
            MoneyScreensPolicy.homeChips("Checking…", pendingCount = 0),
        )
    }

    @Test
    fun actionableApprovalsEarnOneAlertChip() {
        val unlimited = MoneyScreensPolicy.homeChips("2 unlimited detected", 0)
        assertEquals(1, unlimited.size)
        assertTrue(unlimited[0].alert)
        assertEquals("2 unlimited approvals", unlimited[0].label)
        assertEquals(1, MoneyScreensPolicy.homeChips("Check incomplete", 0).size)
        assertEquals(0, MoneyScreensPolicy.homeChips("Not checked", 0).size)
    }

    @Test
    fun pendingEarnsOneChip() {
        val chips = MoneyScreensPolicy.homeChips("None in checked pairs", pendingCount = 3)
        assertEquals(1, chips.size)
        assertEquals("3 pending", chips[0].label)
        assertEquals(
            "1 pending",
            MoneyScreensPolicy.homeChips("None in checked pairs", 1)[0].label,
        )
    }

    @Test
    fun restoreLineIsConsequenceOnly() {
        // Heading carries "No balance yet"; the line must not repeat it.
        assertTrue(!RestoreEmptyPolicy.LINE.startsWith("No balance"))
        assertTrue(RestoreEmptyPolicy.LINE.contains("different addresses"))
        assertTrue(RestoreEmptyPolicy.LINE.contains("may"))
    }
}
