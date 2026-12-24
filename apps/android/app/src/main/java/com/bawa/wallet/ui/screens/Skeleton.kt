package com.bawa.wallet.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bawa.wallet.R
import com.bawa.wallet.ui.LocalAnimatorScale
import com.bawa.wallet.ui.Motion
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.Spacing

/**
 * V7 — the one skeleton system. Before V7 the app had exactly
 * one skeleton (Portfolio's Phase-3 `SkeletonRows`) and a
 * visible "Loading …" text on every other data surface:
 * the token page, Collectibles, Activity, Approvals, and an
 * empty gap where the swap quote lands. This kit promotes
 * that pulse into shared variants in the real layouts' shapes
 * (DESIGN.md: "skeleton rows in the real layout's shape
 * instead of centred spinners"), so a loading surface shows
 * the shape of what's coming and the layout doesn't jump
 * when the content lands.
 *
 * The rules, held at every call site:
 * - A skeleton shows ONLY while data is genuinely loading —
 *   never as a fake delay, never over data already on screen,
 *   never over an error: when a load fails, the surface's
 *   existing error/unavailable copy shows instead.
 * - One pulse per group: each variant calls
 *   [rememberSkeletonAlpha] once and feeds every block in
 *   the group the same alpha, so a group shimmers in sync
 *   (motion.csv #15) and the tween dies with the group when
 *   content mounts.
 * - Reduced motion (V1's [LocalAnimatorScale], scale 0):
 *   the pulse stops — the blocks render static at
 *   [SkeletonPolicy.STATIC_ALPHA]. They do not disappear:
 *   the loading shape is information, the pulse is the
 *   decoration. Intermediate scales stretch the pulse
 *   period proportionally, like every other duration.
 * - Nothing here is visible body text. A group root carries
 *   a single "Loading" content description for accessibility
 *   announcements — the only place the word appears (the
 *   wave-4 audit's exit shape for V7).
 */
object SkeletonPolicy {

    /**
     * G8 (GPT-06 §6): the pulse period is 1,200 ms — both
     * design-system calls landed on it independently; the
     * Phase-3/V7 800 ms beat read hurried on near-OLED dark.
     * The alpha band is unchanged.
     */
    const val BASE_PULSE_MS = 1200

    /**
     * D11: the Phase-3 extremes (0.28/0.42 of outlineVariant)
     * were near-invisible in light — Approvals/Collectibles
     * captures read as blank slabs, not loading shapes. The
     * band rises; the pulse period and shape grammar stand.
     */
    const val ALPHA_MIN = 0.55f
    const val ALPHA_MAX = 0.75f

    /** The still alpha under reduced motion: the midpoint of the pulse range. */
    const val STATIC_ALPHA = 0.65f

    /**
     * The shared decision, for call sites that hold raw flags:
     * a skeleton belongs on screen exactly when the surface is
     * loading AND has no data to show AND has not failed.
     * (Surfaces whose state machines already encode the three
     * as mutually exclusive `when` branches — Collectibles'
     * unavailable/loading/error, Activity's feed model — keep
     * their branch order and swap only what the branch renders;
     * this helper serves the sites that combine loose flags,
     * e.g. the swap quote wait.)
     */
    fun shouldShowSkeleton(loading: Boolean, hasData: Boolean, failed: Boolean): Boolean =
        loading && !hasData && !failed

    /**
     * The pulse period at [animatorScale]: null when reduced
     * (static blocks), the base period at 1×, proportional
     * otherwise — through [Motion.effectiveMs], the one place
     * durations are scaled.
     */
    fun pulseDurationMs(animatorScale: Float): Int? =
        if (Motion.isReduced(animatorScale)) null
        else Motion.effectiveMs(BASE_PULSE_MS, animatorScale).coerceAtLeast(1)
}

/**
 * The group's shared pulse alpha. Reads V1's
 * [LocalAnimatorScale] — the same single read every
 * transition makes; there is no second place that consults
 * the setting. At scale 0 the returned alpha never moves
 * (initial == target), so the blocks sit static.
 */
@Composable
fun rememberSkeletonAlpha(): Float {
    val scale = LocalAnimatorScale.current
    val reduced = Motion.isReduced(scale)
    val transition = rememberInfiniteTransition(label = "skeleton")
    val alpha by transition.animateFloat(
        initialValue = if (reduced) SkeletonPolicy.STATIC_ALPHA else SkeletonPolicy.ALPHA_MIN,
        targetValue = if (reduced) SkeletonPolicy.STATIC_ALPHA else SkeletonPolicy.ALPHA_MAX,
        animationSpec = infiniteRepeatable(
            animation = tween(
                SkeletonPolicy.pulseDurationMs(scale) ?: SkeletonPolicy.BASE_PULSE_MS,
            ),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "skeleton-alpha",
    )
    return alpha
}

/** One pulsing block, fed by the group's shared [alpha]. */
@Composable
fun SkeletonBlock(
    alpha: Float,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.extraSmall,
) {
    Surface(
        shape = shape,
        // F0: skeleton blocks are ink-tinted fills on the
        // page/group ground, matching populated geometry.
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha * com.bawa.wallet.ui.theme.AlphaTokens.Skeleton),
        // Wave35: skeleton block content ink explicit.
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
    ) {}
}

/**
 * Group-root semantics: one loading announcement per
 * skeleton group, no visible text. Batch 13: the word comes
 * from the existing positions_loading string (EN "Loading",
 * ES "Cargando") — the last hardcoded English content
 * description from the batch-12 TalkBack list; the other
 * five (Refreshing / Clear search / Back / wallet logo /
 * Receive address QR code) already resolve through their
 * own strings. No new string resource was added.
 */
@Composable
private fun Modifier.skeletonGroupSemantics(): Modifier {
    val loading = stringResource(R.string.positions_loading)
    return clearAndSetSemantics { contentDescription = loading }
}


/**
 * Asset rows in the real home row's geometry (connect3h
 * visual B4): ThumbRowHeight floor + sm vertical padding
 * (~80dp row), 40dp disc, title+metadata left, fiat +
 * quantity right — the old 64dp single-bar-right shape
 * jumped 16dp per row when content landed.
 */
@Composable
fun SkeletonAssetRows(count: Int = 4) {
    val alpha = rememberSkeletonAlpha()
    Column(
        modifier = Modifier.padding(vertical = Spacing.sm).skeletonGroupSemantics(),
    ) {
        repeat(count) { i ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
                    .heightIn(min = SizeTokens.ThumbRowHeight)
                    .padding(vertical = Spacing.sm),
            ) {
                SkeletonBlock(alpha, Modifier.size(SizeTokens.IconDisc), shape = androidx.compose.foundation.shape.CircleShape)
                Spacer(Modifier.width(Spacing.md))
                // Wave8: bars are fractions of the title
                // column — fixed 120/144dp bars overflowed
                // the weighted column at 320dp and stranded
                // short at 600dp.
                Column(Modifier.weight(1f)) {
                    SkeletonBlock(alpha, Modifier.fillMaxWidth(0.45f + (i % 3) * 0.15f).height(SizeTokens.SkeletonBar))
                    Spacer(Modifier.height(Spacing.sm))
                    SkeletonBlock(alpha, Modifier.fillMaxWidth(0.65f + (i % 2) * 0.2f).height(SizeTokens.SkeletonBarSmall))
                }
                Spacer(Modifier.width(Spacing.sm))
                Column(horizontalAlignment = Alignment.End) {
                    SkeletonBlock(alpha, Modifier.size(width = SizeTokens.ButtonHeight, height = SizeTokens.SkeletonBar))
                    Spacer(Modifier.height(Spacing.sm))
                    SkeletonBlock(alpha, Modifier.size(width = SizeTokens.IconDisc, height = SizeTokens.SkeletonBarSmall))
                }
            }
        }
    }
}

/**
 * History/activity rows, in the U11 feed row's shape: a card
 * with a two-line left column (verb + symbol, chain + time)
 * and the amount block on the right.
 */
@Composable
fun SkeletonHistoryRows(count: Int = 5) {
    val alpha = rememberSkeletonAlpha()
    // B3 loop 2 (coordinator critique): frameless rows on the
    // page ground, matching the feed's flat row grammar — no
    // card-per-row slabs.
    Column(
        modifier = Modifier.skeletonGroupSemantics(),
    ) {
        repeat(count) { i ->
            Row(
                modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SkeletonBlock(
                    alpha,
                    Modifier.size(SizeTokens.IconDisc),
                    shape = androidx.compose.foundation.shape.CircleShape,
                )
                Spacer(Modifier.width(Spacing.md))
                // D2: bar widths vary per row (SkeletonLines
                // pattern) — identical bars read as a table,
                // not a feed loading.
                Column(Modifier.weight(1f)) {
                    SkeletonBlock(alpha, Modifier.size(width = (Spacing.xxl * 3 + Spacing.md) * (3 + i % 3) / 4, height = Spacing.lg))
                    Spacer(Modifier.height(Spacing.sm))
                    SkeletonBlock(alpha, Modifier.size(width = (Spacing.xxl * 4 + Spacing.lg) * (4 - i % 3) / 4, height = Spacing.md))
                }
                // Wave8: amount block never touches the
                // title column; no divider after last row.
                Spacer(Modifier.width(Spacing.md))
                SkeletonBlock(alpha, Modifier.size(width = SizeTokens.ThumbRowHeight * (3 + (i + 1) % 3) / 4, height = Spacing.lg))
            }
            if (i < count - 1) HorizontalDivider(
                // Wave34: divider thickness house hairline.
                thickness = Spacing.hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(start = Spacing.lg + SizeTokens.IconDisc + Spacing.md),
            )
        }
    }
}

/**
 * Collectibles tiles in the unified gallery's shape
 * (connect3h visual B4): square art at panel radius with
 * the title line below it, two-up, md gaps — the old
 * medium-radius tile with a header line matched neither
 * the art radius nor the title-below anatomy.
 */
@Composable
fun SkeletonTileGrid(count: Int = 4) {
    val alpha = rememberSkeletonAlpha()
    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        modifier = Modifier.skeletonGroupSemantics(),
    ) {
        List(count) { it }.chunked(2).forEach { rowTiles ->
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                rowTiles.forEach { _ ->
                    Column(Modifier.weight(1f)) {
                        SkeletonBlock(
                            alpha,
                            Modifier.fillMaxWidth().aspectRatio(1f),
                            shape = MaterialTheme.shapes.large,
                        )
                        Spacer(Modifier.height(Spacing.sm))
                        SkeletonBlock(
                            alpha,
                            Modifier.fillMaxWidth(0.7f)
                                .height(SizeTokens.SkeletonBar),
                        )
                    }
                }
                if (rowTiles.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * The token-page chart block at the chart's real height
 * (PriceChart's 180 dp default), plus the min/max extremes
 * row that sits under the drawn chart — so the range control
 * below never moves when the data lands.
 */
@Composable
fun SkeletonChart(height: Dp = SizeTokens.SkeletonChartHeight) {
    // Golden+ clamp, same as PriceChart: no jump on load.
    val viewportDp = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.toFloat()
    val drawHeight = if (height >= SizeTokens.ChartHeight) {
        SizeTokens.chartHeightFor(viewportDp)
    } else {
        height
    }
    val alpha = rememberSkeletonAlpha()
    Column(modifier = Modifier.skeletonGroupSemantics()) {
        // B1: chart-shaped, frameless like the real chart; the
        // placeholder line is visible (primary at TintStrong),
        // not a near-invisible grey thread in a white slab.
        val lineColor = MaterialTheme.colorScheme.primary
            .copy(alpha = com.bawa.wallet.ui.theme.AlphaTokens.TintStrong)
        androidx.compose.foundation.Canvas(
            modifier = Modifier.fillMaxWidth().height(drawHeight),
        ) {
            val points = listOf(0.68f, 0.60f, 0.64f, 0.48f, 0.52f, 0.38f, 0.42f, 0.30f)
            val stepX = size.width / (points.size - 1)
            for (i in 0 until points.lastIndex) {
                drawLine(
                    color = lineColor,
                    start = androidx.compose.ui.geometry.Offset(stepX * i, size.height * points[i]),
                    end = androidx.compose.ui.geometry.Offset(stepX * (i + 1), size.height * points[i + 1]),
                    strokeWidth = SizeTokens.RingStroke.toPx(),
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                )
            }
        }
        Spacer(Modifier.height(Spacing.sm))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            SkeletonBlock(alpha, Modifier.size(width = SizeTokens.TouchTarget, height = SizeTokens.SkeletonBarSmall))
            SkeletonBlock(alpha, Modifier.size(width = SizeTokens.TouchTarget, height = SizeTokens.SkeletonBarSmall))
        }
    }
}

/** The token-page price headline's box: a headlineLarge-height block. */
@Composable
fun SkeletonHeroValue() {
    val alpha = rememberSkeletonAlpha()
    val heroLine = with(androidx.compose.ui.platform.LocalDensity.current) {
        MaterialTheme.typography.headlineLarge.lineHeight.toDp()
    }
    SkeletonBlock(
        alpha,
        Modifier.size(width = SizeTokens.SkeletonHeroWidth, height = heroLine).skeletonGroupSemantics(),
    )
}

/**
 * The token page's Market section in its real shape
 * (connect3h visual B4): section label, pool pill, then
 * label-left/value-right info rows inside the flat group
 * card — the old two-column label-over-value grid was a
 * retired layout and jumped when stats landed.
 */
@Composable
fun SkeletonStatsGrid() {
    val alpha = rememberSkeletonAlpha()
    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
        modifier = Modifier.skeletonGroupSemantics(),
    ) {
        SkeletonBlock(alpha, Modifier.size(width = SizeTokens.EmptyArtSmall, height = SizeTokens.SkeletonBar))
        SkeletonBlock(
            alpha,
            Modifier.size(width = SizeTokens.SkeletonPillWidth, height = SizeTokens.SegmentPillHeight),
            shape = MaterialTheme.shapes.extraLarge,
        )
        androidx.compose.material3.Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant,
            // Wave35: skeleton group content ink explicit.
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column(
                modifier = Modifier.padding(
                    horizontal = Spacing.lg, vertical = Spacing.md,
                ),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                repeat(5) { i ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        SkeletonBlock(alpha, Modifier.size(width = SizeTokens.SkeletonStatLabelWidths[i % 3], height = SizeTokens.SkeletonBar))
                        Spacer(Modifier.width(Spacing.md))
                        SkeletonBlock(alpha, Modifier.size(width = SizeTokens.SkeletonStatValueWidths[i % 2], height = SizeTokens.SkeletonBar))
                    }
                }
            }
        }
    }
}

/** Generic label/value detail lines (InfoRow's shape). */
@Composable
fun SkeletonLines(count: Int = 3) {
    val alpha = rememberSkeletonAlpha()
    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        modifier = Modifier.skeletonGroupSemantics(),
    ) {
        repeat(count) { i ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                SkeletonBlock(alpha, Modifier.size(width = SizeTokens.SkeletonLabelWidth, height = SizeTokens.SkeletonBar))
                Spacer(Modifier.width(Spacing.md))
                SkeletonBlock(
                    alpha,
                    Modifier.size(width = SizeTokens.SkeletonLineWidths[i % 3], height = SizeTokens.SkeletonBar),
                )
            }
        }
    }
}

/**
 * The swap quote block: the minimum-received headline over
 * the quote's detail lines, in the space SwapQuoteContent
 * will occupy — the form below it doesn't jump when the
 * quote lands. (Quote contents vary in length; this reserves
 * the typical card's footprint, it cannot promise the exact
 * one.)
 */
@Composable
fun SkeletonQuoteBlock() {
    val alpha = rememberSkeletonAlpha()
    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        modifier = Modifier.skeletonGroupSemantics(),
    ) {
        // Wave8: fraction, not fixed 220dp (320dp sheet).
        SkeletonBlock(alpha, Modifier.fillMaxWidth(0.72f).height(SizeTokens.IconGlyph))
        SkeletonBlock(alpha, Modifier.fillMaxWidth(0.85f).height(SizeTokens.SkeletonBar))
        SkeletonBlock(alpha, Modifier.fillMaxWidth(0.65f).height(SizeTokens.SkeletonBar))
        SkeletonBlock(alpha, Modifier.fillMaxWidth(0.92f).height(SizeTokens.SkeletonBar))
        SkeletonBlock(alpha, Modifier.fillMaxWidth(0.55f).height(SizeTokens.SkeletonBar))
    }
}

/**
 * Approvals cards, in the real card's shape: symbol/allowance
 * row, two info lines, the revoke button's block.
 */
@Composable
fun SkeletonApprovalCards(count: Int = 2) {
    val alpha = rememberSkeletonAlpha()
    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
        modifier = Modifier.skeletonGroupSemantics(),
    ) {
        repeat(count) {
            androidx.compose.material3.Surface(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurface) { // Wave35: skeleton group ink explicit
                Column(
                    modifier = Modifier.padding(Spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        SkeletonBlock(alpha, Modifier.size(width = SizeTokens.SkeletonLabelWidth, height = SizeTokens.SkeletonBarLarge))
                        SkeletonBlock(alpha, Modifier.size(width = SizeTokens.SkeletonValueWidth, height = SizeTokens.SkeletonBarLarge))
                    }
                    // D11: lines take the card's width (the
                    // fixed 170/150dp left the right half of
                    // every approvals skeleton void).
                    SkeletonBlock(alpha, Modifier.fillMaxWidth(0.72f).height(SizeTokens.SkeletonBar))
                    SkeletonBlock(alpha, Modifier.fillMaxWidth(0.58f).height(SizeTokens.SkeletonBar))
                    Spacer(Modifier.height(Spacing.xs))
                    SkeletonBlock(
                        alpha,
                        Modifier.size(width = SizeTokens.SkeletonWideWidth, height = SizeTokens.ThemeGlyph),
                        shape = MaterialTheme.shapes.medium,
                    )
                }
            }
        }
    }
}

/**
 * R3: Positions loading in the screen's own shape — verdict
 * line, total figure, then protocol cards — not asset rows
 * (the R3 capture showed a token list's skeleton under a
 * Positions title).
 */
@Composable
fun SkeletonPositionCards(count: Int = 2) {
    val alpha = rememberSkeletonAlpha()
    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
        modifier = Modifier.skeletonGroupSemantics(),
    ) {
        SkeletonBlock(alpha, Modifier.fillMaxWidth(0.5f).height(SizeTokens.SkeletonBarLarge))
        SkeletonBlock(alpha, Modifier.fillMaxWidth(0.62f).height(SizeTokens.ThemeGlyph))
        repeat(count) {
            androidx.compose.material3.Surface(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurface) { // Wave35: skeleton group ink explicit
                Column(
                    modifier = Modifier.padding(Spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        SkeletonBlock(alpha, Modifier.size(width = SizeTokens.SkeletonValueWidth, height = SizeTokens.SkeletonBarLarge))
                        SkeletonBlock(alpha, Modifier.size(width = SizeTokens.SkeletonValueWidth - Spacing.sm, height = SizeTokens.SkeletonBarLarge))
                    }
                    SkeletonBlock(alpha, Modifier.size(width = SizeTokens.SkeletonLineWidth, height = SizeTokens.SkeletonBar))
                }
            }
        }
    }
}
