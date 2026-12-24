package com.bawa.wallet

import com.bawa.wallet.ui.screens.NftNoticePart
import com.bawa.wallet.ui.screens.nftPartialNotice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Continuation fix batch 5, Worker B (17 Dec 2026):
 * VA-16 Settings hub remainder (brand footer + weight void
 * removed, identity via displayName; rows already 56dp),
 * VA-25 width floors in HouseKit, VA-24 raw-dp token swaps
 * outside the frozen four, VA-22 wordiness safe slices on
 * ordinary screens only (safety copy untouched: Non-EVM
 * receive warnings, Discover banners/handoff, watch-only
 * explainer all verbatim). Source-pinned per batch pattern;
 * the NFT notice is exercised directly. No live network.
 */
class ContinuationBatch5VisualTest {

    private fun mainFile(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }

    private fun screen(name: String): String = mainFile("ui/screens/$name")

    // ---- VA-16: Settings hub remainder ----

    @Test
    fun settingsHubHasNoBrandFooterOrWeightVoid() {
        val settings = screen("Settings.kt")
        assertFalse(settings.contains("settings-hub-brand-footer"))
        val hub = settings.substringAfter("private fun SettingsHubContent")
            .substringBefore("fun SettingsIconDisc")
        assertFalse(hub.contains("Spacer(Modifier.weight(1f))"))
        assertFalse(hub.contains("heightIn(min = hubViewport)"))
        // Lock stays pinned after the last destination row.
        assertTrue(
            hub.indexOf("settings-hub-advanced") <
                hub.indexOf("settings-lock"),
        )
        // Rows stay at the 56dp species (in SettingsHubRow,
        // the row species the hub rows are built from).
        val row = settings.substringAfter("private fun SettingsHubRow")
            .substringBefore("private fun SettingsSubScreenShell")
        assertTrue(row.contains("minHeight = SizeTokens.RowMinHeight"))
    }

    @Test
    fun settingsIdentityNameUsesDisplayName() {
        val settings = screen("Settings.kt")
        val identity = settings.substringAfter("settings-hub-identity")
            .substringBefore("settings-hub-security")
        assertTrue(identity.contains("ManageWalletPolicy.displayName"))
        assertFalse(identity.contains("hubAccount?.name"))
    }

    // ---- VA-25: width floors inside the kit ----

    @Test
    fun houseQuickActionFloorsWidthAtTouchTarget() {
        val kit = screen("HouseKit.kt")
        val action = kit.substringAfter("fun HouseQuickAction(")
            .substringBefore("fun HouseCompactSegment")
        val floorAt = action.indexOf(
            ".widthIn(min = SizeTokens.TouchTarget)",
        )
        assertTrue(floorAt > 0)
        // Floor is inside the clickable chain, before it.
        assertTrue(floorAt < action.indexOf(".clickable("))
    }

    @Test
    fun clickableStripCellFloorsWidthAtTouchTarget() {
        val kit = screen("HouseKit.kt")
        val cell = kit.substringAfter("private fun StripCellContent")
            .substringBefore("private fun StripCellTexts")
        assertTrue(cell.contains(".widthIn(min = SizeTokens.TouchTarget)"))
        // Only clickable cells floor; static cells unchanged.
        assertTrue(
            cell.indexOf("cell.onClick?.let") <
                cell.indexOf(".widthIn(min = SizeTokens.TouchTarget)"),
        )
    }

    // ---- VA-24: raw dp outside the frozen four ----

    @Test
    fun tokenisedSitesCarryNoRawDpLiterals() {
        val designF4 = mainFile("ui/DesignF4.kt")
        assertTrue(
            designF4.contains(
                "padding(horizontal = Spacing.lg, vertical = Spacing.md)",
            ),
        )
        assertFalse(designF4.contains("16.dp"))
        assertFalse(designF4.contains("12.dp"))
        val segmented = mainFile("ui/SegmentedControl.kt")
        assertTrue(segmented.contains("trackPadding: Dp = Spacing.xs"))
        assertTrue(segmented.contains("itemSpacing: Dp = Spacing.xs"))
        assertEquals(0, Regex("""\d\.dp\b""").findAll(segmented).count())
        val portfolio = screen("Portfolio.kt")
        assertFalse(portfolio.contains("width(6.dp)"))
        assertFalse(portfolio.contains("width(5.dp)"))
        assertFalse(portfolio.contains("padding(vertical = 6.dp)"))
        assertFalse(portfolio.contains("padding(top = 6.dp)"))
        // Remaining Portfolio dp is computed/art geometry
        // (legend overlap, donut, dot) — census pinned so
        // it cannot grow silently. Connect3h tokenised
        // the mini-account stack (14.dp x2 -> TokenBadge):
        // 6 sites + the import.
        // Anatomy integration: +2 computed rowColumns
        // conversions (identityDp.dp/amountDp.dp, VH-703).
        assertEquals(9, Regex("""\.dp\b""").findAll(portfolio).count())
        // Skeleton widths are placeholder art mimicking text
        // lengths (audit: tokenise or accept) — census
        // pinned at 13 (12 widths + import) after wave8
        // fractional/tokenised bars (Integration2 re-pin;
        // count fell, never grew). Wave35 tokenised the
        // widths (SizeTokens.Skeleton*): 1 (import only).
        assertEquals(
            1,
            Regex("""\.dp\b""").findAll(screen("Skeleton.kt")).count(),
        )
        val scamGate = screen("ScamGate.kt")
        assertTrue(scamGate.contains(".padding(top = Spacing.sm")) // wave6 font-scaled, still tokenised (Integration2)
        val swipe = screen("SwipeConfirm.kt")
        assertTrue(swipe.contains("SizeTokens.TouchTarget)"))
        assertFalse(swipe.contains(".size(48.dp)"))
    }

    // ---- VA-22: wordiness safe slices ----

    @Test
    fun discoverSheetOpenFirstSafetyBannersAboveIt() {
        val discover = screen("Discover.kt")
        val sheet = discover.substringAfter("discover-detail-host")
        val openAt = sheet.indexOf("discover-open-site")
        assertTrue(openAt > 0)
        // Safety above the action, copy verbatim.
        assertTrue(sheet.indexOf("discover_link_review_expired") in 1 until openAt)
        assertTrue(sheet.indexOf("warningLine(phishingVerdict)") in 1 until openAt)
        assertTrue(sheet.contains("isFlagged(phishingVerdict)"))
        // Facts below the action, all still present.
        assertTrue(sheet.indexOf("Text(entry.task") > openAt)
        assertTrue(sheet.indexOf("R.string.discover_checked_on") > openAt)
        assertTrue(sheet.indexOf("reviewedLabel(entry)") > openAt)
        assertTrue(sheet.indexOf("entry.handoff") > openAt)
    }

    @Test
    fun nftHiddenClauseIsShorterFactIntact() {
        assertEquals(
            listOf(NftNoticePart.Plural(R.plurals.collectibles_notice_hidden_spam, 1, listOf(1))),
            nftPartialNotice(
                pending = 0, failed = 0, unavailable = 0,
                truncated = false, hiddenCount = 1, visibleCount = 0,
            ),
        )
        assertEquals(
            listOf(NftNoticePart.Plural(R.plurals.collectibles_notice_hidden_spam, 3, listOf(3))),
            nftPartialNotice(
                pending = 0, failed = 0, unavailable = 0,
                truncated = false, hiddenCount = 3, visibleCount = 0,
            ),
        )
    }

    @Test
    fun accountsWatchSectionHasNoStackedEmptyLine() {
        val accounts = screen("Accounts.kt")
        assertFalse(accounts.contains("No watched addresses yet."))
        // The view-only explainer (safety-relevant) stays.
        assertTrue(
            accounts.contains("R.string.accounts_view_only_can_t_send"),
        )
    }

    @Test
    fun safetyCopyUntouchedByWordinessSlice() {
        // Non-EVM receive warnings verbatim (fund-loss copy;
        // SA-01 batch 6: copy in EN resources, keys wired here).
        val nonEvm = screen("NonEvm.kt")
        assertTrue(nonEvm.contains("R.string.nonevm_warn_btc"))
        val enStrings = File("src/main/res/values/strings.xml")
            .takeIf { it.exists() }
            ?: File("app/src/main/res/values/strings.xml")
        val en = enStrings.readText()
        assertTrue(
            en.contains(
                "Send BTC on Bitcoin Mainnet only. This is an " +
                    "on-chain address, not a Lightning invoice.",
            ),
        )
        assertTrue(en.contains("destination tag"))
        assertTrue(en.contains("Some recipients require a memo"))
    }
}
