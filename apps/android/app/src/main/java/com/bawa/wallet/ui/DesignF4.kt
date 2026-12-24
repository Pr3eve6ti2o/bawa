package com.bawa.wallet.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.bawa.wallet.ui.screens.HouseTextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import com.bawa.wallet.ui.theme.Spacing

/**
 * RECHECK F4 — the DESIGN opens/partials kit: pure policies
 * plus the thin treatments that consume them. Every motion
 * here rides the Motion tokens and collapses under reduced
 * motion; nothing here touches a gate, a figure or copy that
 * a safety surface owns.
 */

/** S11 copy toast (COSS Toast): brief, auto-dismissing,
 *  names exactly what was copied — never the value itself. */
object CopyToastPolicy {
    const val DURATION_MS = 2_000L
    fun messageFor(kind: String): String = when (kind) {
        "address" -> "Address copied"
        "payment link" -> "Payment link copied"
        else -> "Copied"
    }
}

@Composable
fun CopyToast(message: String?, modifier: Modifier = Modifier) {
    val animatorScale = LocalAnimatorScale.current
    val reduced = Motion.isReduced(animatorScale)
    AnimatedVisibility(
        visible = message != null,
        enter = if (reduced) fadeIn(tween(0)) else {
            fadeIn(tween(Motion.effectiveMs(Motion.FEEDBACK_MS, animatorScale), easing = Motion.EnterEasing)) +
                slideInVertically(tween(Motion.effectiveMs(Motion.FEEDBACK_MS, animatorScale), easing = Motion.EnterEasing)) { it / 2 }
        },
        exit = if (reduced) fadeOut(tween(0)) else {
            fadeOut(tween(Motion.effectiveMs(Motion.EXIT_MS, animatorScale), easing = Motion.ExitEasing)) +
                slideOutVertically(tween(Motion.effectiveMs(Motion.EXIT_MS, animatorScale), easing = Motion.ExitEasing)) { it / 2 }
        },
        modifier = modifier,
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.inverseSurface,
            // Wave29: toast surface content ink explicit.
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            modifier = Modifier.testTag("copy-toast")
                .semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Text(
                message ?: "",
                // Wave26: copy status bodyMedium, the
                // snackbar strong-message species.
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.inverseOnSurface,
                modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md),
            )
        }
    }
}

/** S11 inspection sheet (Lens): the QR enlarged for
 *  cross-room scanning. Same payload, same renderer — only
 *  the drawn size grows, capped so sheet padding survives
 *  on narrow screens. */
object ReceiveInspectionPolicy {
    const val BASE_DP = 256
    const val ENLARGED_DP = 320
    fun enlargedDp(availableDp: Int): Int =
        minOf(ENLARGED_DP, (availableDp - 32).coerceAtLeast(BASE_DP))
}

/** S29 shiny freshness (Animated Shiny Text): one shimmer
 *  sweep across the muted freshness label when a refresh
 *  completes. Muted label only, never a figure; reduced
 *  motion and a failed refresh never sweep. */
object ShinyFreshnessPolicy {
    const val SWEEP_MS = 900
    fun shouldSweep(
        previousSuccessAt: Long?,
        currentSuccessAt: Long?,
        lastAttemptFailed: Boolean,
        animatorScale: Float,
    ): Boolean =
        !Motion.isReduced(animatorScale) && !lastAttemptFailed &&
            currentSuccessAt != null && currentSuccessAt != previousSuccessAt

    /** Gradient stops for sweep progress 0..1 (highlight band). */
    fun highlightCentre(progress: Float): Float =
        -0.3f + 1.6f * progress.coerceIn(0f, 1f)
}


/**
 * DS-2 dialog exit leg (200 ms, X5): dismissal is delayed
 * by exactly the exit token while the panel fades/scales
 * out — the action the user chose still runs, once, after
 * the leg. Reduced motion dismisses immediately. The
 * policy is pure: what may delay, and by how much.
 */
object DialogExitPolicy {
    fun exitMs(animatorScale: Float): Int =
        Motion.effectiveMs(Motion.EXIT_MS, animatorScale)
    fun shouldDelay(animatorScale: Float): Boolean =
        !Motion.isReduced(animatorScale)
    fun alpha(progress: Float): Float = 1f - progress.coerceIn(0f, 1f)
    fun scale(progress: Float): Float =
        1f - (1f - DialogEntrancePolicy.FROM_SCALE) * progress.coerceIn(0f, 1f)
}

/**
 * Holds a dialog's exit state: [requestExit] plays the leg
 * then runs the dismissal/action exactly once. A second
 * request while exiting is ignored (no double action).
 */
class DialogExitState internal constructor(
    private val animatorScale: Float,
    private val scope: kotlinx.coroutines.CoroutineScope,
) {
    var exiting by mutableStateOf(false)
        private set
    val progress = Animatable(0f)

    fun requestExit(action: () -> Unit) {
        if (exiting) return
        if (!DialogExitPolicy.shouldDelay(animatorScale)) {
            action()
            return
        }
        exiting = true
        scope.launch {
            progress.animateTo(
                1f,
                tween(DialogExitPolicy.exitMs(animatorScale), easing = Motion.ExitEasing),
            )
            action()
        }
    }
}

@Composable
fun rememberDialogExitState(): DialogExitState {
    val animatorScale = LocalAnimatorScale.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    return remember(animatorScale) { DialogExitState(animatorScale, scope) }
}

/** Entrance + exit graphics for a dialog panel. */
@Composable
fun Modifier.dialogMotion(exit: DialogExitState): Modifier {
    val entered = this.dialogEntrance()
    val value = exit.progress.value
    return entered.then(
        Modifier.graphicsLayer {
            if (exit.exiting) {
                alpha = DialogExitPolicy.alpha(value)
                val scale = DialogExitPolicy.scale(value)
                scaleX = scale
                scaleY = scale
            }
        },
    )
}

/**
 * DSGN-018 scoped consolidation: the one bespoke-row
 * grammar — leading visual · title-only column · trailing
 * content · hairline. Token/contact/history rows keep
 * their own content; the shell (padding, click, divider,
 * 48 dp floor) is now stated once. Title-only: no subtitle
 * slot exists on this grammar.
 */
object RowGrammarPolicy {
    const val MIN_HEIGHT_DP = 48
    const val HORIZONTAL_PADDING_DP = 4
    const val VERTICAL_PADDING_DP = 12
    const val LEADING_GAP_DP = 12
}

@Composable
fun HouseRow(
    title: String,
    // DSGN-018 convergence: subtitle ONLY for glanceable
    // state (address, meta line) per title-only rule;
    // null (default) keeps the title-only grammar.
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    testTag: String? = null,
    onClick: (() -> Unit)? = null,
    showDivider: Boolean = true,
    titleColor: Color? = null,
    leading: @Composable (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    Column(modifier = modifier) {
        var rowModifier = Modifier.fillMaxWidth()
            .heightIn(min = RowGrammarPolicy.MIN_HEIGHT_DP.dp)
        if (testTag != null) rowModifier = rowModifier.testTag(testTag)
        if (onClick != null) {
            // RETEST10H R-09: one TalkBack button node per row.
            rowModifier = rowModifier
                .semantics(mergeDescendants = true) {}
                // Wave32: duplicate-row ripple clipped
                // to card radius + paired ink.
                .clip(MaterialTheme.shapes.large)
                .clickable(
                    interactionSource = null,
                    indication = androidx.compose.material3.ripple(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    role = androidx.compose.ui.semantics.Role.Button,
                ) { onClick() }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = rowModifier.padding(
                horizontal = RowGrammarPolicy.HORIZONTAL_PADDING_DP.dp,
                vertical = RowGrammarPolicy.VERTICAL_PADDING_DP.dp,
            ),
        ) {
            if (leading != null) {
                leading()
                Spacer(Modifier.width(RowGrammarPolicy.LEADING_GAP_DP.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = titleColor ?: MaterialTheme.colorScheme.onSurface,
                    // Wave27: row identity fitted whole,
                    // uncapped (was 1-line clip).
                    maxLines = Int.MAX_VALUE,
                    overflow = androidx.compose.ui.text.style
                        .TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Text(
                        subtitle,
                        // Wave27: glanceable-state subtitle
                        // bodyMedium full ink uncapped
                        // (was bodySmall grey 1-line).
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE,
                        overflow = androidx.compose.ui.text.style
                            .TextOverflow.Ellipsis,
                    )
                }
            }
            if (trailing != null) trailing()
        }
        if (showDivider) {
            androidx.compose.material3.HorizontalDivider(
                // Wave34: divider thickness house hairline.
                thickness = Spacing.hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
            )
        }
    }
}



/**
 * RSRCH-169: swipe-row action with a11y alternative.
 * Drag left reveals one labelled action (96 dp, >=48 dp
 * target); the same action is a semantics custom action
 * for screen-reader/switch users, and callers keep their
 * visible/long-press duplicate — swipe is never the only
 * route. Threshold/snap are policy-pinned.
 */
object SwipeRowPolicy {
    const val REVEAL_DP = 96
    const val COMMIT_FRACTION = 0.5f
    fun snappedOpen(offsetDp: Float): Boolean =
        offsetDp <= -REVEAL_DP * COMMIT_FRACTION
    fun clamped(offsetDp: Float): Float =
        offsetDp.coerceIn(-REVEAL_DP.toFloat(), 0f)
}

@Composable
fun SwipeActionRow(
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String? = null,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val revealPx = with(density) { SwipeRowPolicy.REVEAL_DP.dp.toPx() }
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    Box(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier.matchParentSize()
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.CenterEnd,
        ) {
            // Wave30: Box ground content ink explicit.
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
            HouseTextButton(
                label = actionLabel,
                modifier = Modifier.width(SwipeRowPolicy.REVEAL_DP.dp)
                    .fillMaxHeight(),
                testTag = testTag?.let { "$it-action" },
                onClick = {
                    onAction()
                    scope.launch { offset.animateTo(0f) }
                },
            )
            }
        }
        Box(
            modifier = Modifier.fillMaxWidth()
                .offset { androidx.compose.ui.unit.IntOffset(offset.value.toInt(), 0) }
                .background(MaterialTheme.colorScheme.background)
                .semantics {
                    customActions = listOf(
                        CustomAccessibilityAction(actionLabel) { onAction(); true },
                    )
                }
                .pointerInput(actionLabel) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            scope.launch {
                                val open = SwipeRowPolicy.snappedOpen(
                                    with(density) { offset.value.toDp().value },
                                )
                                offset.animateTo(if (open) -revealPx else 0f)
                            }
                        },
                        onDragCancel = { scope.launch { offset.animateTo(0f) } },
                    ) { change, dragAmount ->
                        change.consume()
                        scope.launch {
                            offset.snapTo(
                                with(density) {
                                    SwipeRowPolicy.clamped(
                                        (offset.value + dragAmount).toDp().value,
                                    ).dp.toPx()
                                },
                            )
                        }
                    }
                },
        ) {
            // Wave30: Box ground content ink explicit.
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onSurface,
            ) {
            content()
            }
        }
    }
}
