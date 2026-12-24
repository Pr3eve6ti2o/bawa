package com.bawa.wallet.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/**
 * DS-2 (X5) — the house sheet & dialog container system.
 *
 * COSS's Drawer (coss-CATALOGUE §A) is the reference shape
 * for every bottom sheet in the wallet: snap points, a drag
 * bar, automatic software-keyboard handling (the drawer
 * lifts with the keyboard and returns after), and a
 * scroll-edge fade on the panel. The shipped tree had
 * fifteen ModalBottomSheet call sites each assembling that
 * container by hand — most pinned the house container
 * colour, several silently took the library default instead
 * (a ground off the depth ladder), none stated a detent
 * policy, and the two form-bearing sheets had no keyboard
 * behaviour at all. This file is the container, once:
 * [HouseSheet] for sheets, [sheetEdgeFade] for their
 * scrollable regions, [dialogEntrance] for dialogs.
 *
 * What the container owns — and the only things it owns:
 * the rung-2 ground (surfaceContainer, DESIGN.md Depth),
 * the rung-3 scrim token, the drag handle, the per-kind
 * detent and keyboard decisions ([SheetContainerPolicy]),
 * and the dialog entrance ([DialogEntrancePolicy]). What it
 * never touches: a sheet's or dialog's content. Copy,
 * gates, acknowledgements and testTags inside every adopted
 * surface are byte-for-byte what they were outside the
 * wrapper — the batch's attestation is the proof.
 *
 * Two recorded boundaries. Material's ModalBottomSheet
 * show/hide animation remains library-timed and does not
 * read the Motion tokens (the G8 boundary, restated in
 * DESIGN.md) — the wrapper works through the parameters
 * the library exposes, it does not replace the sheet.
 * And the Defense detail sheet does NOT adopt this
 * wrapper: its host file (screens/Defense.kt) is
 * hash-pinned frozen, and the sheet already carries the
 * house container colour explicitly — see the DS-2 branch
 * file for the exception record.
 */
object SheetContainerPolicy {

    /**
     * The three sheet kinds the detent/keyboard decisions
     * distinguish. A kind is a claim about the sheet's job,
     * made once at its call site — never inferred from its
     * content at runtime.
     */
    enum class SheetKind {
        /** A browse-and-select list (the token picker). */
        PICKER,

        /** A sheet carrying an editable field (slippage). */
        FORM,

        /** Everything else: facts, choices, details, gates. */
        FULL,
    }

    /** Whether a sheet may rest at the partial detent. */
    enum class Detents { PARTIAL_ALLOWED, FULL_ONLY }

    /**
     * The detent policy (MAPPING X5): pickers may rest
     * partially expanded — a list you are browsing can sit
     * at half height while you orient. Review, gate and
     * form sheets always open full: nothing that gates,
     * and no field you are about to type into, sits below
     * a fold.
     */
    fun detents(kind: SheetKind): Detents = when (kind) {
        SheetKind.PICKER -> Detents.PARTIAL_ALLOWED
        SheetKind.FORM, SheetKind.FULL -> Detents.FULL_ONLY
    }

    /** The sheet state's own spelling of [detents]. */
    fun skipPartiallyExpanded(kind: SheetKind): Boolean =
        detents(kind) == Detents.FULL_ONLY

    /**
     * The keyboard decision (COSS Drawer: the drawer lifts
     * with the software keyboard). Sheets with an editable
     * field lift — the picker's search field, the slippage
     * form's custom entry. A sheet with nothing to type
     * into never moves for the keyboard.
     */
    fun keyboardLift(kind: SheetKind): Boolean = when (kind) {
        SheetKind.PICKER, SheetKind.FORM -> true
        SheetKind.FULL -> false
    }
}

/**
 * Connect3h visual B5: sheet content padding, once.
 * Horizontal xl (sheet inset, wider than the page
 * margin so content clears the sheet's curved edge),
 * bottom xxl (clear of the gesture bar / nav). Sheets
 * hand-rolled lg, xl, xl+lg and horizontal-only
 * variants; content columns take this instead. Top
 * space comes from the drag handle.
 */
fun Modifier.houseSheetPadding(): Modifier = this.padding(
    start = com.bawa.wallet.ui.theme.Spacing.xl,
    end = com.bawa.wallet.ui.theme.Spacing.xl,
    bottom = com.bawa.wallet.ui.theme.Spacing.xxl,
)

/**
 * The scroll-edge fade (COSS Drawer's panel edge fade;
 * Magic UI's Progressive Blur reduced to the colour fade a
 * native panel can carry — the blur leg lives on DS-1's
 * list entrances, not on a container). A fade exists only
 * where content actually scrolls away in that direction:
 * an edge that hides nothing never fades, so a sheet whose
 * content fits shows no fade at all.
 */
object SheetEdgeFadePolicy {

    /** The fade's run, in dp — a hint of hidden content, not a vignette. */
    const val FADE_HEIGHT_DP = 24

    /** Top fade opacity: full when content is scrolled under the top edge. */
    fun topAlpha(canScrollBackward: Boolean): Float = if (canScrollBackward) 1f else 0f

    /** Bottom fade opacity: full while more content waits below. */
    fun bottomAlpha(canScrollForward: Boolean): Float = if (canScrollForward) 1f else 0f
}

/**
 * The dialog entrance (Aceternity's Animated Modal,
 * aceternity-CATALOGUE §A, via MAPPING X5): scale + fade
 * in at Motion's overlay tier on the entrance curve. The
 * scale's travel is small — a dialog is a decision, not a
 * show — and the mapping from progress to alpha/scale is
 * pure so the endpoints are pinned by test.
 *
 * Entrance only, by recorded decision: the platform
 * dialog removes its content the moment dismissal lands,
 * and delaying dismissal to play an exit would change the
 * behaviour of the surfaces that use dialogs here (the
 * PR-8 step-up challenge above all) — the DS-2 branch
 * file records the deviation from the mapping's exit leg.
 */
object DialogEntrancePolicy {

    /** The scale the panel enters from — 96%: present, not theatrical. */
    const val FROM_SCALE = 0.96f

    /** Reduced motion never animates the entrance (the house rule). */
    fun shouldAnimate(animatorScale: Float): Boolean = !Motion.isReduced(animatorScale)

    /** The entrance's duration at [animatorScale] — the overlay tier, scaled. */
    fun enterMs(animatorScale: Float): Int = Motion.effectiveMs(Motion.OVERLAY_MS, animatorScale)

    /** Alpha is the progress itself, clamped to the unit interval. */
    fun alpha(progress: Float): Float = progress.coerceIn(0f, 1f)

    /** Scale travels from [FROM_SCALE] to rest (1f) across the progress. */
    fun scale(progress: Float): Float =
        FROM_SCALE + (1f - FROM_SCALE) * progress.coerceIn(0f, 1f)
}

/**
 * The house sheet: Material's ModalBottomSheet under the
 * container tokens every sheet in the app shares — the
 * rung-2 ground, the rung-3 scrim, the drag handle, and
 * the [SheetContainerPolicy] decisions for [kind]. The
 * sheet's shape is the library default, which is the
 * theme's own extraLarge token with its bottom corners
 * squared by the bottom edge — the house corner, already.
 *
 * Form-bearing kinds wrap their content in the keyboard
 * lift: an IME-padding column, so when the software
 * keyboard opens the sheet's content rises by exactly the
 * keyboard's height and settles back when it closes (the
 * COSS Drawer behaviour). With the keyboard down the
 * padding is zero and the composition is the shipped one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HouseSheet(
    onDismissRequest: () -> Unit,
    kind: SheetContainerPolicy.SheetKind = SheetContainerPolicy.SheetKind.FULL,
    content: @Composable ColumnScope.() -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = SheetContainerPolicy.skipPartiallyExpanded(kind),
    )
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        // B7 §38: sheet radius 28 stated, not library-default
        // luck (extraLarge token, top corners only).
        shape = RoundedCornerShape(
            topStart = com.bawa.wallet.ui.theme.SizeTokens.SheetRadius,
            topEnd = com.bawa.wallet.ui.theme.SizeTokens.SheetRadius,
        ),
        // Makeover IV F0: sheet is a clearly raised filled
        // surface (pure white / lifted ink-navy), radius 32,
        // with a visible ink handle — never a lavender slab.
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        scrimColor = MaterialTheme.colorScheme.scrim,
        dragHandle = {
            BottomSheetDefaults.DragHandle(
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    ) {
        if (SheetContainerPolicy.keyboardLift(kind)) {
            Column(modifier = Modifier.imePadding()) { content() }
        } else {
            content()
        }
    }
}

/**
 * The scroll-edge fade for a sheet's scrollable region:
 * a gradient from the sheet's ground colour to transparent
 * at each edge where [state] says content scrolls away,
 * drawn over the region after its content. Apply it
 * OUTSIDE (before) the scrolling modifier in the chain —
 * the fade belongs to the viewport, not to the content
 * travelling under it. [color] is the sheet ground the
 * content fades into (surfaceContainer inside HouseSheet).
 */
fun Modifier.sheetEdgeFade(state: ScrollableState, color: Color): Modifier = this.then(
    Modifier.drawWithContent {
        drawContent()
        val fadeHeight = SheetEdgeFadePolicy.FADE_HEIGHT_DP.dp.toPx()
        val topAlpha = SheetEdgeFadePolicy.topAlpha(state.canScrollBackward)
        if (topAlpha > 0f) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(color.copy(alpha = topAlpha), Color.Transparent),
                    startY = 0f,
                    endY = fadeHeight,
                ),
                size = Size(size.width, fadeHeight),
            )
        }
        val bottomAlpha = SheetEdgeFadePolicy.bottomAlpha(state.canScrollForward)
        if (bottomAlpha > 0f) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Transparent, color.copy(alpha = bottomAlpha)),
                    startY = size.height - fadeHeight,
                    endY = size.height,
                ),
                topLeft = Offset(0f, size.height - fadeHeight),
                size = Size(size.width, fadeHeight),
            )
        }
    },
)

/**
 * The dialog entrance: applies [DialogEntrancePolicy]'s
 * scale+fade to the dialog panel via the dialog's own
 * modifier. First composition animates from the policy's
 * starting scale to rest on Motion's dialog spec; under
 * reduced motion the panel starts at rest and nothing
 * moves. Dismissal is untouched — see the policy's note.
 */
@Composable
fun Modifier.dialogEntrance(): Modifier {
    val animatorScale = LocalAnimatorScale.current
    val animate = DialogEntrancePolicy.shouldAnimate(animatorScale)
    val progress = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(animate) {
        if (animate) {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = Motion.dialogEnterSpec(animatorScale),
            )
        }
    }
    val value = progress.value
    return this.then(
        Modifier.graphicsLayer {
            alpha = DialogEntrancePolicy.alpha(value)
            val scale = DialogEntrancePolicy.scale(value)
            scaleX = scale
            scaleY = scale
        },
    )
}
