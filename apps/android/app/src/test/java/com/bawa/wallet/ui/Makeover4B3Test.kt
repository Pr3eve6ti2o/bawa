package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MAKEOVER IV B3 activity/assets pins (Activity §15,
 * Tx detail §16, Collectibles §17, Collectible detail §18,
 * Positions §19, Approvals/Defense §20): verdict-first
 * composition mechanisms so the flat label-stack layout
 * cannot relapse. Safety copy, gates, tags and handlers
 * are unchanged; presentation only. Defense.kt is frozen
 * and untouched (verify.sh stage 0 proves byte-identity).
 */
class Makeover4B3Test {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String = File(root(), rel).readText()

    @Test fun activityQuickChipsAndStatusLine() {
        val activity = read("ui/screens/Activity.kt")
        assertTrue(activity.contains("\"activity-chip-all\""))
        assertTrue(activity.contains("\"activity-chip-received\""))
        assertTrue(activity.contains("\"activity-chip-sent\""))
        // Chips drive the same facet model as the sheet.
        // Anatomy loop 4: segmented track drives the
        // same facet model as the sheet.
        assertTrue(activity.contains("types = when (label)"))
        assertTrue(activity.contains("receivedLabel -> setOf(ActivityType.RECEIVED)")) // SA-01
        // Partial is never empty: the partial branch stands.
        assertTrue(activity.contains("\"activity-partial-retry\""))
        assertTrue(activity.contains("R.string.activity_couldnt_load_everything")) // SA-01
    }

    @Test fun txDetailHeroAndSafetyIntact() {
        val activity = read("ui/screens/Activity.kt")
        assertTrue(activity.contains("headlineLarge") && !activity.contains("headlineLarge.asMono()"))
        // Lookalike warning + suspect discipline verbatim.
        // SA-01 batch8: lookalike copy in resources.
        assertTrue(
            activity.contains("R.string.activity_similar_to_saved"),
        )
        assertTrue(activity.contains("\"activity-details\""))
        assertTrue(activity.contains("TxLifecycleSpine(pending = item.pending"))
    }

    @Test fun collectiblesDesignedFallbackAndTraits() {
        val collectibles = read("ui/screens/Collectibles.kt")
        // Gradient fallback ground, label as pill, no grey slab.
        assertTrue(collectibles.contains("Brush.linearGradient("))
        assertTrue(collectibles.contains("NftMediaPolicy.fallbackLabel(item)"))
        // Tile artwork must measure against the tile, not
        // the lazy grid's infinite height constraint.
        assertTrue(collectibles.contains("Modifier.matchParentSize()"))
        // Traits as chips, transfer gates intact.
        assertTrue(collectibles.contains("FlowRow("))
        assertTrue(collectibles.contains("\"nft-transfer-confirm\""))
        assertTrue(collectibles.contains("SwipeToConfirm("))
        assertTrue(collectibles.contains("R.string.collectibles_tick_to_continue"))
    }

    @Test fun positionsHeroAndProtocolIdentity() {
        val positions = read("ui/screens/Positions.kt")
        assertTrue(positions.contains("heroGradientBrush()"))
        assertTrue(positions.contains("\"positions-total\""))
        assertTrue(positions.contains("HubTint.TEAL"))
        assertTrue(positions.contains("HubTint.VIOLET"))
        // Coverage honesty + claim/exit gates intact.
        assertTrue(positions.contains("\"positions-coverage-chip\""))
        assertTrue(positions.contains("PositionsPolicy.claimConfirmEnabled"))
        assertTrue(positions.contains("\"positions-exit-ack\""))
    }

    @Test fun approvalsVerdictAndRevokeGate() {
        val approvals = read("ui/screens/Approvals.kt")
        assertTrue(approvals.contains("\"approvals-unlimited-count\""))
        assertTrue(approvals.contains("\"approvals-verdict\""))
        // Revoke preparation gate + warning verbatim paths.
        assertTrue(approvals.contains("ApprovalsPolicy.revokeConfirmEnabled"))
        assertTrue(approvals.contains("ApprovalsPolicy.revokeWarning(entry)"))
        assertTrue(approvals.contains("\"approval-revoke-confirm\""))
        // Scan-bounds disclosure stays on the surface.
        // SA-01 batch11: disclosure copy in resources;
        // EN verbatim pinned in I18nSliceTest.
        assertTrue(approvals.contains("R.string.approvals_revoke_explainer"))
    }

    @Test fun statusPillNeverWrapsByDefault() {
        // the external model contract: the default pill never wraps
        // (maxLines = 1); wrapLabel = true is explicit
        // opt-in only where a long/variable status word
        // would otherwise clip silently (unlimited count,
        // partial/coverage lines, trait values) — wrapping
        // there keeps the safety word whole, so the opt-in
        // stays and the pin moves to the default.
        // weight(1f, fill = false) pins the chevron to the
        // edge in a full-width parent without stretching
        // the pill/chip in a wrap-content parent.
        val kit = read("ui/screens/HouseKit.kt")
        val pill = kit.substringAfter("fun HouseStatusPill(")
            .substringBefore("fun HouseFilterButton(")
        assertTrue(pill.contains("wrapLabel: Boolean = false"))
        assertTrue(
            pill.contains(
                "maxLines = if (wrapLabel) Int.MAX_VALUE else 1",
            ),
        )
        assertTrue(pill.contains("Modifier.weight(1f, fill = false)"))
        val chip = kit.substringAfter("fun HouseStatusChip(")
            .substringBefore("fun HouseSelectChip(")
        assertTrue(chip.contains("modifier = Modifier.weight(1f, fill = false)"))
    }
}
