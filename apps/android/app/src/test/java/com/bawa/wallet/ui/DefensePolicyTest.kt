package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * G5: the Defense report's wording rules. The report may only
 * claim a result the wallet actually recorded: with no screen
 * run it says so; with a check off it says the check does not
 * run; swap verification — which stores nothing — says
 * exactly that instead of borrowing a verdict.
 */
class DefensePolicyTest {

    private fun rows(
        screeningOn: Boolean = true,
        calldataOn: Boolean = true,
        relationshipOn: Boolean = true,
        lastScreen: DefensePolicy.LastScreen? = null,
        gateSend: Boolean = false,
        gateSwap: Boolean = false,
        gateReveal: Boolean = false,
    ) = DefensePolicy.rows(
        screeningOn = screeningOn,
        calldataOn = calldataOn,
        relationshipOn = relationshipOn,
        ceilingPct = 30,
        gateSend = gateSend,
        gateSwap = gateSwap,
        gateReveal = gateReveal,
        lastScreen = lastScreen,
    )

    @Test
    fun reportCoversEveryCheck() {
        // DU-7: the titles are the glossary's plain names;
        // the set of checks (and their order in the policy
        // list) is G5's, unchanged.
        val titles = rows().map { it.title }
        assertEquals(
            listOf(
                "Address & token checks",
                "Swap instruction check",
                "Sent before",
                "Price limit",
                "First-time warnings",
                "Permissions for tokens",
                "Address allowlist",
            ),
            titles,
        )
    }

    @Test
    fun du7TechnicalNamesAndGroups() {
        // DU-7: every renamed row keeps its precise name for
        // the detail sheet, and the two §5.8 groups partition
        // the rows (the allowlist check groups with the
        // before-you-sign checks it belongs with).
        val byTitle = rows().associateBy { it.title }
        assertEquals(
            "Token & recipient screening",
            byTitle.getValue("Address & token checks").technicalName,
        )
        assertEquals(
            "Calldata verification",
            byTitle.getValue("Swap instruction check").technicalName,
        )
        assertEquals(
            "Recipient history",
            byTitle.getValue("Sent before").technicalName,
        )
        assertEquals(
            "Price-impact ceiling",
            byTitle.getValue("Price limit").technicalName,
        )
        assertEquals(
            "First-use safety gates",
            byTitle.getValue("First-time warnings").technicalName,
        )
        assertEquals(
            "Token approvals",
            byTitle.getValue("Permissions for tokens").technicalName,
        )
        assertEquals(
            "Address allowlist",
            byTitle.getValue("Address allowlist").technicalName,
        )
        assertEquals(
            listOf(
                "Address & token checks", "Swap instruction check",
                "Sent before", "Price limit", "Address allowlist",
            ),
            rows().filter { it.group == DefensePolicy.Group.BEFORE_YOU_SIGN }
                .map { it.title },
        )
        assertEquals(
            listOf("First-time warnings", "Permissions for tokens"),
            rows().filter { it.group == DefensePolicy.Group.RECORDS }
                .map { it.title },
        )
    }

    @Test
    fun allowlistRowReportsTheModeVerbatim() {
        // W2C2 (§6): the Defense report's state line for the mode.
        val off = rows().first { it.title == "Address allowlist" }
        assertEquals("Off", off.stateText)
        val on = DefensePolicy.rows(
            screeningOn = true, calldataOn = true, relationshipOn = true,
            ceilingPct = 30, gateSend = false, gateSwap = false, gateReveal = false,
            lastScreen = null, allowlistOn = true,
        ).first { it.title == "Address allowlist" }
        assertEquals(
            "On — first-time recipients need an acknowledgement",
            on.stateText,
        )
        assertTrue(
            on.detailText.contains(
                "Warn before I send to an address that isn't in my contacts",
            ),
        )
    }

    @Test
    fun noScreenRunYetSaysSo() {
        val row = rows().first { it.title == "Address & token checks" }
        assertEquals("On", row.stateText)
        assertTrue(row.detailText.contains("no screen has run yet"))
    }

    @Test
    fun aRecordedScreenIsReportedVerbatim() {
        val row = rows(
            lastScreen = DefensePolicy.LastScreen(
                level = "CAUTION",
                flags = "mintable supply",
                failure = "",
                timeText = "14:02",
            ),
        ).first { it.title == "Address & token checks" }
        assertTrue(row.detailText.contains("Last result: CAUTION — mintable supply · 14:02"))
    }

    @Test
    fun aFailedScreenIsReportedAsFailedNotPassed() {
        val row = rows(
            lastScreen = DefensePolicy.LastScreen(
                level = "UNAVAILABLE",
                flags = "screen failed: timeout",
                failure = "TRANSIENT",
                timeText = "09:41",
            ),
        ).first { it.title == "Address & token checks" }
        assertTrue(row.detailText.contains("check failed: transient"))
    }

    @Test
    fun anOffCheckSaysItDoesNotRun() {
        val screening = rows(screeningOn = false)
            .first { it.title == "Address & token checks" }
        assertEquals("Off", screening.stateText)
        assertEquals(DefensePolicy.Tone.OFF, screening.tone)
        assertTrue(screening.detailText.contains("not screened"))
        val calldata = rows(calldataOn = false)
            .first { it.title == "Swap instruction check" }
        assertTrue(calldata.detailText.contains("not verified before signing"))
    }

    @Test
    fun calldataNeverClaimsAStoredResult() {
        val row = rows().first { it.title == "Swap instruction check" }
        assertTrue(row.detailText.contains("no stored result"))
    }

    @Test
    fun ceilingRowNamesTheAbsoluteBlock() {
        val row = rows().first { it.title == "Price limit" }
        assertEquals("Blocks above 30%", row.stateText)
        assertTrue(row.detailText.contains("50% price impact or more are always blocked"))
    }

    @Test
    fun gatesReportShownAndNotShownYet() {
        val row = rows(gateSend = true).first { it.title == "First-time warnings" }
        assertTrue(row.stateText.contains("Send shown"))
        assertTrue(row.stateText.contains("Swap not shown yet"))
        assertTrue(row.stateText.contains("Phrase reveal not shown yet"))
    }

    @Test
    fun approvalsAreLiveReadNeverCached() {
        val row = rows().first { it.title == "Permissions for tokens" }
        assertEquals("Live read", row.stateText)
        assertTrue(row.detailText.contains("never cached as a verdict"))
    }

    // ---------- VU7: chips + summaries (the detail text is untouched) ----------

    @Test
    fun vu7ScreeningChipAndSummary() {
        val recorded = rows(
            lastScreen = DefensePolicy.LastScreen(
                level = "CAUTION",
                flags = "mintable supply",
                failure = "",
                timeText = "14:02",
            ),
        ).first { it.title == "Address & token checks" }
        assertEquals("On", recorded.chipText)
        // The summary drops the flags; the sheet's detail keeps them.
        assertEquals("Last result: CAUTION · 14:02", recorded.summaryText)
        assertTrue(recorded.detailText.contains("mintable supply"))

        val none = rows().first { it.title == "Address & token checks" }
        assertEquals("No screen has run yet", none.summaryText)

        val failed = rows(
            lastScreen = DefensePolicy.LastScreen(
                level = "UNAVAILABLE",
                flags = "",
                failure = "TRANSIENT",
                timeText = "09:41",
            ),
        ).first { it.title == "Address & token checks" }
        assertEquals("Last result: UNAVAILABLE · 09:41 · check failed", failed.summaryText)

        val off = rows(screeningOn = false)
            .first { it.title == "Address & token checks" }
        assertEquals("Off", off.chipText)
        assertEquals("Not running", off.summaryText)
    }

    @Test
    fun vu7StaticRowsChipAndSummary() {
        val calldata = rows().first { it.title == "Swap instruction check" }
        assertEquals("On", calldata.chipText)
        assertEquals("Runs before every swap signature", calldata.summaryText)
        val calldataOff = rows(calldataOn = false)
            .first { it.title == "Swap instruction check" }
        assertEquals("Not verified before signing", calldataOff.summaryText)

        val history = rows().first { it.title == "Sent before" }
        assertEquals("Compared against your confirmed sends at review", history.summaryText)
        val historyOff = rows(relationshipOn = false)
            .first { it.title == "Sent before" }
        assertEquals("Not shown at review", historyOff.summaryText)

        val ceiling = rows().first { it.title == "Price limit" }
        assertEquals("Blocks above 30%", ceiling.chipText)
        assertEquals("50%+ is always blocked — no override", ceiling.summaryText)

        val gates = rows(gateSend = true).first { it.title == "First-time warnings" }
        assertEquals("One-time", gates.chipText)
        assertEquals(gates.stateText, gates.summaryText)

        val approvals = rows().first { it.title == "Permissions for tokens" }
        // DU-7 (§5.8): the chip's label is "Checked live";
        // stateText (asserted in approvalsAreLiveReadNeverCached)
        // keeps the policy's state word.
        assertEquals("Checked live", approvals.chipText)
        assertEquals("Read from the chain when you open approvals", approvals.summaryText)
    }
}
