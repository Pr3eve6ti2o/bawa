package com.bawa.wallet.ui

import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.Spacing

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * DS-1 (X1) — the one sliding segmented control.
 *
 * The shipped segmented grammar (DESIGN.md: surfaceVariant
 * track, primary pill for the active segment) recoloured the
 * active segment *in place*: the pill teleported. COSS's
 * Segmented Control (coss-CATALOGUE §A) specifies the better
 * behaviour — the indicator *slides* to the active item over
 * 200 ms ease-in-out and freezes under reduced motion. This
 * component is that behaviour, once, in the house kit: every
 * segmented surface (the Home Assets/Collectibles segment,
 * the token page's chart-range control and Line/Candles
 * toggle, the PR-3 network switcher) renders through it, so
 * the travel exists exactly once and no surface invents its
 * own.
 *
 * How it works: the track is the shipped Surface; inside it,
 * a pill box sits *behind* the item row, positioned from the
 * selected item's measured bounds (each item reports its own
 * bounds in the track's content coordinates via
 * onGloballyPositioned/positionInParent — for the scrollable
 * switcher those are content coordinates, so the pill scrolls
 * with its items). Selection changes animate the pill's
 * offset and width on Motion.segmentPillSpec (200 ms
 * ease-in-out, animator-scale aware); the first placement
 * snaps — a control never opens with its pill travelling in
 * from the edge. Item content, labels, colours and click
 * behaviour are the consumers' own, byte-for-byte as shipped:
 * the item boxes are transparent, the pill behind them is
 * the only new pixels. Haptics stay the consumers' (the G7
 * SEGMENT tick fires in their select handlers, as shipped);
 * this component adds none.
 */
object SegmentedPillPolicy {

    /** An item's measured bounds inside the track, in pixels. */
    data class PillRect(val x: Float, val y: Float, val width: Float, val height: Float)

    enum class Move { SNAP, TRAVEL }

    /** The pill's target: the selected item's bounds, or null before it is measured. */
    fun target(bounds: Map<Int, PillRect>, selectedIndex: Int): PillRect? =
        bounds[selectedIndex]

    /** True once the pill has been placed at least once. */
    fun isPlaced(pillX: Float): Boolean = !pillX.isNaN()

    /**
     * First placement always snaps (nothing travels in from
     * the track's edge on open); reduced motion always snaps
     * (the COSS freeze — the pill rests on the active item);
     * anything else travels.
     */
    fun move(placed: Boolean, animatorScale: Float): Move =
        if (!placed || Motion.isReduced(animatorScale)) Move.SNAP else Move.TRAVEL

    /**
     * VA-15 convergence (batch 6): the visual pill is the
     * compact segment's pill — SegmentPillHeight (44dp)
     * centred in the 48dp touch item — not the item's full
     * height (the tracked control rendered a 56dp slab:
     * 48dp pill + track padding). The inset is fixed, so
     * at large font scales the pill grows with its item
     * instead of stranding tall text on a 44dp ground.
     * X/width are untouched: the pill still spans its item.
     */
    fun visualRect(target: PillRect, verticalInsetPx: Float): PillRect {
        val inset = verticalInsetPx.coerceIn(0f, target.height / 2f)
        return PillRect(
            x = target.x,
            y = target.y + inset,
            width = target.width,
            height = target.height - inset * 2f,
        )
    }
}

@Composable
fun <T> SlidingSegmentedControl(
    items: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    // Items share the track's width equally (the chart-range
    // control's form); otherwise they size to their content
    // (the Home segment, the Line/Candles toggle).
    equalWeight: Boolean = false,
    // The track scrolls horizontally and the pill scrolls
    // with it (the PR-3 network switcher's form — a group can
    // span more networks than a fixed row holds).
    scrollable: Boolean = false,
    // The shipped tracks pad 4 dp; the Line/Candles toggle's
    // shipped track pads 3 dp — the padding is the consumer's
    // shipped geometry, not a new choice.
    trackPadding: Dp = Spacing.xs,
    itemSpacing: Dp = Spacing.xs,
    itemModifier: (T) -> Modifier = { Modifier },
    itemContent: @Composable (item: T, active: Boolean) -> Unit,
) {
    val animatorScale = LocalAnimatorScale.current
    val density = LocalDensity.current
    // Hoisted unconditionally (composition-slot hygiene); only
    // applied to the track in the scrollable form.
    val scrollState = rememberScrollState()
    val selectedIndex = items.indexOf(selected)
    var itemBounds by remember { mutableStateOf<Map<Int, SegmentedPillPolicy.PillRect>>(emptyMap()) }
    val pillX = remember { Animatable(Float.NaN) }
    val pillY = remember { Animatable(0f) }
    val pillWidth = remember { Animatable(0f) }
    val pillHeight = remember { Animatable(0f) }
    // VA-15: pill visual height converges on the compact
    // segment (44dp in the 48dp item); touch geometry and
    // track height are unchanged.
    val pillInsetPx = with(density) {
        ((SizeTokens.TouchTarget - SizeTokens.SegmentPillHeight) / 2)
            .toPx()
    }
    val target = SegmentedPillPolicy.target(itemBounds, selectedIndex)
        ?.let { SegmentedPillPolicy.visualRect(it, pillInsetPx) }
    // Wave8: in the scrollable form the selected segment
    // starts (and stays) on screen — a network switcher
    // opening with its active pill scrolled out of view
    // read as no selection. Non-scrollable tracks (Home
    // segment) are untouched.
    var trackWidthPx by remember { mutableStateOf(0) }
    LaunchedEffect(scrollable, target, trackWidthPx) {
        if (!scrollable || target == null || trackWidthPx == 0) {
            return@LaunchedEffect
        }
        val viewport = trackWidthPx -
            with(density) { (trackPadding * 2).roundToPx() }
        val start = scrollState.value
        when {
            target.x < start ->
                scrollState.animateScrollTo(target.x.toInt())
            target.x + target.width > start + viewport ->
                scrollState.animateScrollTo(
                    (target.x + target.width - viewport).toInt()
                        .coerceAtLeast(0),
                )
        }
    }
    LaunchedEffect(target, animatorScale) {
        if (target == null) return@LaunchedEffect
        when (SegmentedPillPolicy.move(SegmentedPillPolicy.isPlaced(pillX.value), animatorScale)) {
            SegmentedPillPolicy.Move.SNAP -> {
                pillX.snapTo(target.x)
                pillY.snapTo(target.y)
                pillWidth.snapTo(target.width)
                pillHeight.snapTo(target.height)
            }
            SegmentedPillPolicy.Move.TRAVEL -> {
                val spec = Motion.segmentPillSpec(animatorScale)
                launch { pillX.animateTo(target.x, spec) }
                launch { pillY.animateTo(target.y, spec) }
                launch { pillWidth.animateTo(target.width, spec) }
                launch { pillHeight.animateTo(target.height, spec) }
            }
        }
    }
    // Makeover IV F0: filled segmented track, solid pill
    // selection — no outlined box around the control.
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceVariant,
        // Wave29: segment track surface content ink explicit.
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .onSizeChanged { trackWidthPx = it.width }
                .padding(trackPadding)
                .then(
                    if (scrollable) {
                        Modifier.horizontalScroll(scrollState)
                    } else {
                        Modifier
                    },
                ),
        ) {
            if (SegmentedPillPolicy.isPlaced(pillX.value)) {
                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(pillX.value.roundToInt(), pillY.value.roundToInt())
                        }
                        .size(
                            with(density) { pillWidth.value.toDp() },
                            with(density) { pillHeight.value.toDp() },
                        )
                        // Anatomy: white pill on grey track
                        // in both themes (VA-15 token pair).
                        .background(
                            com.bawa.wallet.ui.theme.SegmentColors.ActivePill,
                            MaterialTheme.shapes.extraLarge,
                        ),
                )
            }
            Row(
                horizontalArrangement = if (scrollable) {
                    Arrangement.spacedBy(itemSpacing)
                } else {
                    Arrangement.Start
                },
            ) {
                items.forEachIndexed { index, item ->
                    val active = index == selectedIndex
                    Box(
                        contentAlignment = androidx.compose.ui.Alignment.Center,
                        modifier = Modifier
                            .heightIn(min = SizeTokens.TouchTarget) // B5: 48dp target floor
                            .then(if (equalWeight) Modifier.weight(1f) else Modifier)
                            .onGloballyPositioned { coordinates ->
                                val position = coordinates.positionInParent()
                                val rect = SegmentedPillPolicy.PillRect(
                                    x = position.x,
                                    y = position.y,
                                    width = coordinates.size.width.toFloat(),
                                    height = coordinates.size.height.toFloat(),
                                )
                                if (itemBounds[index] != rect) {
                                    itemBounds = itemBounds + (index to rect)
                                }
                            }
                            // D5 a11y: a tab, selected state
                            // spoken; the selected tab stays
                            // focusable (was disabled = skipped
                            // by TalkBack, state never heard).
                            // Wave34: segment ripple clipped
                            // to the pill + paired ink.
                            .clip(MaterialTheme.shapes.extraLarge)
                            .clickable(
                                interactionSource = null,
                                indication = androidx.compose
                                    .material3.ripple(
                                        color = MaterialTheme
                                            .colorScheme.onSurface,
                                    ),
                                role = androidx.compose.ui
                                    .semantics.Role.Tab,
                            ) {
                                if (!active) onSelect(item)
                            }
                            .segmentSelected(active)
                            .then(itemModifier(item)),
                    ) {
                        itemContent(item, active)
                    }
                }
            }
        }
    }
}

private fun Modifier.segmentSelected(isSelected: Boolean): Modifier =
    semantics(mergeDescendants = true) {
        selected = isSelected
    }
