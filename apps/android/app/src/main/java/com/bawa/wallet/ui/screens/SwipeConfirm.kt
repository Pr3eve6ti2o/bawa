package com.bawa.wallet.ui.screens

import com.bawa.wallet.ui.icons.AppIcons

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.bawa.wallet.ui.LocalAnimatorScale
import com.bawa.wallet.ui.Motion
import com.bawa.wallet.ui.SwipeConfirmPolicy
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * VU6 — the swipe-to-confirm track (Bawa's override, 4 Dec
 * 2026). Lives on the signing review screens UNDER the existing
 * verb CTA and executes the same action.
 *
 * The terms of the override, enforced here and at the call
 * sites:
 *
 *  - [armed] is the SAME enablement value the verb CTA reads
 *    at each call site — one source, so the swipe and the
 *    button can never disagree. Disarmed, the thumb carries
 *    no gesture detector at all: a drag is physically inert,
 *    not merely ignored after the fact, and the reason the
 *    action is unavailable stays visible on the review around
 *    it (the CTA's reason text is untouched).
 *  - Completion needs >= [SwipeConfirmPolicy.COMPLETION_FRACTION]
 *    of the travel (policy is JVM-tested). Anything less
 *    springs the thumb home on the V1 motion tokens, with the
 *    animator scale honoured (reduced motion settles at once).
 *  - [onDragStart] fires when a drag is first grabbed on an
 *    armed, unfired track — the call sites pass G7's
 *    CONFIRM_PRESS click, the same effect the CTA's press
 *    earns. Completion itself adds nothing here: the executed
 *    action produces its own G7 effects (BROADCAST on a real
 *    broadcast) exactly as it does on the tap path.
 *  - One shot per armed period: a completed swipe latches
 *    until the surface disarms (its busy state) and re-arms,
 *    which is also when the thumb returns home — so if the
 *    execution fails back to the review, the track is home
 *    and usable, and the surface's existing error presentation
 *    is what the user sees.
 *  - Accessibility: the verb CTA remains the primary,
 *    TalkBack-operable path. The track announces itself as one
 *    node carrying the action [label] plus a state description
 *    ("Ready to swipe" / "Locked"); the centred label text is
 *    semantics-cleared so it is not announced twice.
 */
@Composable
fun SwipeToConfirm(
    label: String,
    armed: Boolean,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    onDragStart: () -> Unit = {},
    testTagPrefix: String = "swipe-confirm",
) {
    val animatorScale = LocalAnimatorScale.current
    // RETEST10H SA-15: RTL mirrors travel — thumb rests at
    // the visual start (right in RTL via CenterStart) and
    // drags toward the visual end; offsetPx stays logical.
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val currentOnConfirm by rememberUpdatedState(onConfirm)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    var trackWidthPx by remember { mutableStateOf(0) }
    var thumbWidthPx by remember { mutableStateOf(0) }
    val maxDragPx = (trackWidthPx - thumbWidthPx).coerceAtLeast(0)
    var offsetPx by remember { mutableStateOf(0f) }
    var fired by remember { mutableStateOf(false) }

    fun settleTo(target: Float, baseMs: Int) {
        val anim = Animatable(offsetPx)
        scope.launch {
            anim.animateTo(
                target,
                tween(durationMillis = Motion.effectiveMs(baseMs, animatorScale), easing = Motion.EnterEasing),
            ) { offsetPx = anim.value }
        }
    }

    // The latch and the thumb reset ride the armed cycle: a
    // completed swipe fires once; the surface's busy state then
    // disarms the track; when the surface arms again (execution
    // failed back to the review, or a fresh review) the thumb
    // comes home and the latch clears.
    LaunchedEffect(armed) {
        if (armed && fired) {
            fired = false
            settleTo(0f, Motion.FEEDBACK_MS)
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            // Wave10: min height only — a long label at
            // font 2.0 wraps to two whole lines and the
            // track grows (capture: "Swipe to conf…" /
            // "Swipe to atte…" at 320dp/font2.0).
            .heightIn(min = com.bawa.wallet.ui.theme.SizeTokens.ButtonHeight)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(
                if (armed) {
                    MaterialTheme.colorScheme.surfaceVariant
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = com.bawa.wallet.ui.theme.AlphaTokens.SwipeTrack)
                },
            )
            .onSizeChanged { trackWidthPx = it.width }
            .semantics {
                contentDescription = label
                stateDescription = if (armed) "Ready to swipe" else "Locked"
            }
            .testTag(testTagPrefix),
    ) {
        if (armed) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(with(density) { (offsetPx + thumbWidthPx).toDp() })
                    // Step 3: rounded fill end (was a square
                    // pale slab edge around the thumb).
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = com.bawa.wallet.ui.theme.AlphaTokens.SwipeFill)),
            )
        }
        Text(
            label,
            // SA-15: long labels step down, then ellipsise —
            // never clip mid-word inside the centre padding.
            style = if (SwipeConfirmPolicy.labelCompact(label, density.fontScale)) {
                MaterialTheme.typography.titleSmall
            } else {
                MaterialTheme.typography.titleMedium
            },
            color = if (armed) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            // Wave10: wrap whole words first, never
            // the 320dp/font2 ellipsis outcome.
            // Wave11: three lines at large font — the
            // longest verb still ellipsised at 320/font2
            // inside the thumb reserve (capture).
            // Wave22: swipe label uncapped — Send's
            // label carries the amount, so the money
            // verb itself ellipsised past three lines;
            // the track grows, the verb stays whole.
            maxLines = Int.MAX_VALUE,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.Center)
                // Wave7: only the thumb side needs the full
                // reserve; reserving it on the empty end too
                // ellipsised long labels at 320dp for nothing.
                // Start/end are direction-aware (RTL thumb).
                .padding(
                    start = com.bawa.wallet.ui.theme.SizeTokens.ThumbRowHeight,
                    end = com.bawa.wallet.ui.theme.Spacing.lg,
                    top = com.bawa.wallet.ui.theme.Spacing.sm,
                    bottom = com.bawa.wallet.ui.theme.Spacing.sm,
                )
                .clearAndSetSemantics {},
        )
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset {
                    IntOffset(
                        SwipeConfirmPolicy.physicalOffset(offsetPx, rtl).roundToInt(), 0,
                    )
                }
                .onSizeChanged { thumbWidthPx = it.width }
                .padding(com.bawa.wallet.ui.theme.SizeTokens.RingStroke)
                .testTag("$testTagPrefix-thumb")
                .then(
                    if (armed) {
                        Modifier.pointerInput(maxDragPx, rtl) {
                            detectHorizontalDragGestures(
                                onDragStart = { if (!fired) currentOnDragStart() },
                                onDragEnd = {
                                    val progress = SwipeConfirmPolicy.progress(
                                        offsetPx,
                                        maxDragPx.toFloat(),
                                    )
                                    if (SwipeConfirmPolicy.completes(progress) && !fired) {
                                        fired = true
                                        currentOnConfirm()
                                        settleTo(maxDragPx.toFloat(), Motion.FEEDBACK_MS)
                                    } else {
                                        settleTo(0f, Motion.CONTENT_MS)
                                    }
                                },
                                onDragCancel = { settleTo(0f, Motion.CONTENT_MS) },
                            ) { _, dragAmount ->
                                offsetPx = (offsetPx +
                                    SwipeConfirmPolicy.logicalDrag(dragAmount, rtl))
                                    .coerceIn(0f, maxDragPx.toFloat())
                            }
                        }
                    } else {
                        Modifier
                    },
                )
                .size(com.bawa.wallet.ui.theme.SizeTokens.TouchTarget)
                .clip(CircleShape)
                .background(
                    if (armed) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                // SA-15: chevron points toward the visual end.
                if (rtl) AppIcons.ChevronLeftOutline else AppIcons.ChevronRightOutline,
                contentDescription = null,
                tint = if (armed) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                // Wave7: sized glyph species, not the
                // platform default the other discs outgrew.
                modifier = Modifier.size(
                    com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
                ),
            )
        }
    }
}
