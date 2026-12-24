package com.bawa.wallet

import com.bawa.wallet.ui.LabelScalePolicy
import com.bawa.wallet.ui.theme.SegmentColors
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Continuation fix batch 3, Worker A (17 Dec 2026):
 * VA-10/14/17/18/20 implemented; VA-12/15 partial/deferred
 * with reasons pinned below. Compose surfaces are
 * source-pinned (batch 1/2 pattern); policies exercised
 * directly. No live network.
 */
class ContinuationBatch3VisualTest {

    private fun mainFile(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }

    private fun screen(name: String): String = mainFile("ui/screens/$name")

    // ---- VA-10: title priority over subtitle/value ----

    @Test
    fun houseRowTitleTwoLinesSubtitleCappedValueCapped() {
        val houseKit = screen("HouseKit.kt")
        val row = houseKit.substringAfter("fun HouseRow(")
            .substringBefore("fun HouseSelectorRow")
        // Title (identity) defaults to two lines.
        assertTrue(row.contains("titleMaxLines: Int = 2"))
        // Subtitle (metadata) caps at two; the stacked
        // live value (subtitleStrong, money) never caps.
        // Wave21: mono address identity never caps either.
        assertTrue(row.contains("maxLines = if (subtitleStrong || subtitleMono)"))
        assertTrue(row.contains("Int.MAX_VALUE"))
        assertTrue(row.contains("overflow = TextOverflow.Ellipsis"))
        // Value column capped at ~45% (1 : 0.82) so it
        // wraps instead of squeezing the title away.
        // Connect3h capture: fill=true + End alignment —
        // fill=false left short values floating mid-row.
        assertTrue(row.contains("Modifier.weight(0.82f)"))
        assertTrue(row.contains("textAlign = TextAlign.End"))
    }

    @Test
    fun searchAssetRowSubtitleCappedLikeHouseRow() {
        val search = screen("GlobalSearch.kt")
        val row = search.substringAfter("private fun SearchAssetRow")
            .substringBefore("private fun ActivitySearchRow")
        // Wave19 title uncapped; Wave21 identity subtitle
        // (symbol/pool/chain) uncapped too, row grows.
        assertTrue(row.contains("subtitle uncapped"))
        assertFalse(row.contains("maxLines = 2"))
    }

    // ---- VA-14: no-state subtitles removed, state kept ----

    @Test
    fun morePasswordRowIsTitleOnly() {
        val more = screen("More.kt")
        assertFalse(more.contains("Password asked when opening"))
        assertFalse(more.contains("Opens without password"))
        // Title + switch remain; switch semantics carry state.
        assertTrue(more.contains("title = stringResource(R.string.more_password_unlock)"))
        assertTrue(more.contains("checked = required"))
    }

    @Test
    fun searchSubtitlesKeepIdentityState() {
        val search = screen("GlobalSearch.kt")
        // Host is the trust fact; address/collection/chain
        // disambiguate same-name results — all state, kept.
        assertTrue(search.contains("subtitle = entry.host"))
        assertTrue(search.contains("AddressFormat.preview(record.address)"))
        assertTrue(search.contains("item.collectionName"))
        // Token/market subtitle is network-only policy.
        assertTrue(search.contains("receiveRowSubtitle("))
        // Non-EVM symbol drops only when it repeats the title.
        assertTrue(search.contains("takeUnless"))
        assertTrue(search.contains("it.equals(entry.name, ignoreCase = true)"))
        // Discover: name + host + expired-review warning kept.
        val discover = screen("Discover.kt")
        assertTrue(discover.contains("entry.host"))
        assertTrue(discover.contains("if (!reviewCurrent)"))
        // Portfolio positions footer subtitle is a live
        // staked figure (state), kept.
        assertTrue(
            screen("Portfolio.kt").contains("positionsFooterLine"),
        )
    }

    // ---- VA-17: More discs + quick-action layout ----

    @Test
    fun moreDiscsUseHubTintFamilyNotAllocationPalette() {
        val more = screen("More.kt")
        assertFalse(more.contains("AllocationColors.Palette"))
        assertTrue(more.contains("HubTintColors.baseFor(HubTint.INDIGO)"))
        assertTrue(more.contains("HubTintColors.baseFor(HubTint.VIOLET)"))
        assertTrue(more.contains("HubTintColors.baseFor(HubTint.TEAL)"))
        assertTrue(more.contains("HubTintColors.baseFor(HubTint.SLATE)"))
        // Rows stay 56dp (VA-01), title two lines (VA-10).
        assertTrue(more.contains("minHeight = SizeTokens.RowMinHeight"))
        assertFalse(more.contains("ThumbRowHeight"))
    }

    @Test
    fun moreQuickActionsLaidOutAsThree() {
        val more = screen("More.kt")
        // No phantom-fourth sizing remains.
        assertFalse(more.contains("fourFit"))
        assertTrue(more.contains("val threeFit"))
        // BATCH8 CRASH FIX: plain Row weighted cells, never
        // FlowRow (intrinsic query vs BoxWithConstraints-
        // rooted HouseQuickAction killed More on 0.10.13).
        assertFalse(more.contains("FlowRow("))
        assertTrue(more.contains("if (threeFit) {"))
        assertTrue(more.contains("(maxWidth - Spacing.sm * 2) / 3"))
    }

    // ---- VA-18: token header overflow ----

    @Test
    fun tokenHeaderNameWrapsSecondRowFlowsChevronShown() {
        val portfolio = screen("Portfolio.kt")
        val header = portfolio.substringAfter("token-identity-row")
            .substringBefore("if (showIdentity)")
        // Name: two lines before ellipsis.
        assertTrue(header.contains("asset.name.ifBlank { asset.symbol }"))
        assertTrue(header.contains("maxLines = 2"))
        assertFalse(header.contains("maxLines = 1"))
        // Symbol + chip + status wrap via FlowRow.
        assertTrue(header.contains("FlowRow("))
        assertTrue(header.contains("token-network-chip"))
        // Identity-sheet affordance.
        assertTrue(header.contains("token-identity-chevron"))
        assertTrue(header.contains("AppIcons.ChevronRightOutline"))
    }

    // ---- VA-20: tabular figures for body-style money ----

    @Test
    fun bodyStyleMoneyUsesTabularFigures() {
        // Component value columns are figures by design.
        val houseKit = screen("HouseKit.kt")
        val row = houseKit.substringAfter("fun HouseRow(")
            .substringBefore("fun HouseSelectorRow")
        assertTrue(row.contains("typography.bodyMedium\n                        .asFigures()"))
        val info = houseKit.substringAfter("fun HouseInfoRow(")
            .substringBefore("fun HouseDetailsExpander")
        assertTrue(info.contains(").asFigures()"))
        // Cited call sites: account balance, home
        // quantity/metadata, position fiat/share, search value.
        assertTrue(
            screen("Accounts.kt")
                .contains("typography.bodyMedium.asFigures()"),
        )
        val portfolio = screen("Portfolio.kt")
        assertTrue(
            portfolio.contains("typography.bodySmall.asFigures()"),
        )
        assertTrue(
            portfolio.contains("typography.bodyMedium.asFigures()"),
        )
        assertTrue(
            screen("GlobalSearch.kt")
                .contains("typography.bodyMedium.asFigures()"),
        )
    }

    @Test
    fun bodyStylesKeepProportionalHyphen() {
        // VA-20 decision pin: blanket tnum on body/label
        // would widen every hyphenated sentence (the
        // asHeading defect). Body/label stay without
        // fontFeatureSettings; money opts in via asFigures.
        val theme = mainFile("ui/theme/Theme.kt")
        val typography = theme.substringAfter("private val AppTypography")
            .substringBefore("private val AppShapes")
        listOf("bodyLarge", "bodyMedium", "bodySmall",
            "labelLarge", "labelMedium", "labelSmall").forEach { style ->
            val line = typography.lines()
                .first { it.trimStart().startsWith("$style =") }
            assertFalse("$style must not carry tnum", line.contains("tnum"))
        }
        // Headline/title keep tnum.
        assertTrue(typography.contains("titleMedium = TextStyle(fontFamily = InterFamily, fontFeatureSettings = \"tnum\""))
        assertTrue(theme.contains("VA-20: headline/title carry tnum"))
    }

    // ---- VA-15 (partial): segment token pair convergence ----

    @Test
    fun slidingSegmentUsesSegmentColorsTokenPair() {
        assertEquals(Color.White, SegmentColors.ActivePill)
        assertEquals(Color.Black, SegmentColors.OnActivePill)
        val sliding = mainFile("ui/SegmentedControl.kt")
        assertTrue(sliding.contains("SegmentColors.ActivePill"))
        assertFalse(sliding.contains("Color.White"))
        assertTrue(
            screen("Activity.kt").contains("SegmentColors.OnActivePill"),
        )
        assertTrue(
            screen("Portfolio.kt").contains("SegmentColors.OnActivePill"),
        )
        // Compact segment keeps onSurface/surface: no track,
        // a white pill was invisible on the white page
        // (loop3 eye verdict) — documented in Theme.
        val houseKit = screen("HouseKit.kt")
        val compact = houseKit.substringAfter("fun HouseCompactSegment")
            .substringBefore("data class StripCell")
        assertTrue(compact.contains("colorScheme.onSurface"))
        assertTrue(compact.contains("SizeTokens.SegmentPillHeight"))
        assertTrue(
            mainFile("ui/theme/Theme.kt")
                .contains("do not\n    // force one pair onto both"),
        )
        // Deferred: full height/anatomy convergence of the
        // 56dp tracked control vs 36-in-48 compact needs
        // capture proof (touch floor vs visual pill);
        // NonEvm segment site is another worker's file.
    }

    // ---- VA-12 (deferred): cap stays at proven 1.12 ----

    @Test
    fun labelCapStaysAtProven112() {
        // Raising nav cap to 1.3 was already capture-proven
        // to ellipsise (LabelScalePolicy note, RETEST10H);
        // quick-action two-line wrap was proven to break
        // mid-word ("Receiv/e"). Both audit fixes regress
        // proven behaviour, so VA-12 is deferred until a
        // width-measuring label can be capture-verified.
        assertEquals(13f, LabelScalePolicy.cappedSp(13f, 1.0f), 0.001f)
        assertEquals(
            13f * 1.12f / 2.0f,
            LabelScalePolicy.cappedSp(13f, 2.0f),
            0.001f,
        )
        assertEquals(
            13f * 1.12f,
            LabelScalePolicy.effectiveSp(13f, 2.0f),
            0.001f,
        )
        // Nav already uses the width-aware overload.
        val appRoot = mainFile("ui/AppRoot.kt")
        assertTrue(appRoot.contains("screenWidthDp"))
        assertTrue(
            mainFile("ui/LabelScalePolicy.kt")
                .contains("1.3 cap still ellipsised"),
        )
    }
}
