package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * MAKEOVER III B3 activity/assets pins: one-kit migration in
 * the four section files, safety gates/copy present verbatim,
 * Defense (frozen) untouched by this batch's grammar.
 */
class Makeover3B3Test {

    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }

    private val sectionFiles = listOf(
        "ui/screens/Activity.kt", "ui/screens/Collectibles.kt",
        "ui/screens/Positions.kt", "ui/screens/Approvals.kt",
    )

    @Test fun sectionsHaveNoRawButtonsWrappersDpOrAlphaLiterals() {
        val raw = Regex("""(?<![A-Za-z])(Button|TextButton|OutlinedButton|IconButton)\(""")
        val wrapper = Regex(
            """(?<![A-Za-z])(InfoRow|SectionLabel|WarningBanner|DetailsExpander|""" +
                """HubRow|SheetFact|PickerField|QuickAction|StatusChip|GroupCard|FilterButton)\(""",
        )
        sectionFiles.forEach { f ->
            val src = read(f)
            assertEquals("$f raw buttons", 0, raw.findAll(src).count())
            assertEquals("$f wrapper call sites", 0, wrapper.findAll(src).count())
            assertEquals("$f dp literals", 0, Regex("""\d+\.dp""").findAll(src).count())
            assertEquals(
                "$f alpha literals", 0,
                Regex("""alpha = 0\.""").findAll(src).count(),
            )
            // One header species + one selection-chip species.
            assertTrue("$f HouseTopBar", src.contains("HouseTopBar("))
        }
        assertTrue(read("ui/screens/Collectibles.kt").contains("nft-unified-grid")) // retest8h unified gallery, no chain chips
        assertTrue(read("ui/screens/Approvals.kt").contains("approvals-chain-selector")) // C3 selector
    }

    @Test fun safetyGatesAndCopyStayVerbatim() {
        val approvals = read("ui/screens/Approvals.kt")
        // Revoke gate: prepared-intent enablement + warning.
        assertTrue(approvals.contains("ApprovalsPolicy.revokeConfirmEnabled"))
        assertTrue(approvals.contains("ApprovalsPolicy.revokeWarning(entry)"))
        assertTrue(approvals.contains("R.string.approvals_check_incomplete")) // SA-01 batch11: EN copy verbatim in strings.xml
        assertTrue(approvals.contains("entry.unlimited"))
        // One Rescan door beside the verdict.
        assertEquals(
            1,
            Regex(""""approvals-rescan"""").findAll(approvals).count(),
        )
        val collectibles = read("ui/screens/Collectibles.kt")
        // Transfer fail-closed behind Ready preflight; swipe
        // armed by the same enablement as the tap CTA.
        assertTrue(collectibles.contains("preflight is NftPreflight.Ready"))
        assertTrue(collectibles.contains("armed = transferEnabled"))
        assertTrue(collectibles.contains("R.string.collectibles_transfer_pipeline_banner"))
        assertTrue(collectibles.contains("AllowlistGateBlock("))
        val activity = read("ui/screens/Activity.kt")
        // Suspect entries lose explorer/copy affordances.
        assertTrue(activity.contains("chain.explorerBase.isNotBlank() && !suspect"))
        // SA-01 batch8: lookalike copy in resources
        // (EN verbatim pinned by I18nSliceTest).
        assertTrue(
            activity.contains("R.string.activity_similar_to_saved"),
        )
        val positions = read("ui/screens/Positions.kt")
        // Claim/exit/stake gates keep their policy enablement.
        assertTrue(positions.contains("PositionsPolicy.claimConfirmEnabled"))
        assertTrue(positions.contains("exitAck && !exitBusy"))
        assertTrue(positions.contains("armed = canBroadcast"))
        // SA-01 batch5: unbonding copy lives in resources
        // (EN verbatim pinned by I18nSliceTest).
        assertTrue(
            positions.contains("R.string.positions_unbonding_locked"),
        )
    }

    @Test fun defenseStaysFrozenAndUnreferencedByNewGrammar() {
        // Defense.kt is one of the frozen four (verify.sh
        // stage 0 proves byte-identity); B3 rebuilds around
        // it and must not pull it onto the new kit.
        val defense = read("ui/screens/Defense.kt")
        assertFalse(defense.contains("HouseTopBar("))
        assertFalse(defense.contains("HouseSelectChip("))
        assertTrue(defense.contains("Defense System"))
    }
}
