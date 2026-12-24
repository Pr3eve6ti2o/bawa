package com.bawa.wallet.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import com.bawa.wallet.ui.theme.SizeTokens

/**
 * DS-6: the shared data-shape kit — the two drawable forms
 * the batch's meters and gauges take, so every surface draws
 * them identically:
 *
 *  - [SweepArc]: Magic UI's Animated Circular Progress Bar
 *    translated — a track ring with an arc that sweeps once,
 *    on entrance, to its resting fraction
 *    ([Motion.gaugeSweepSpec]; reduced motion rests at the
 *    fraction immediately). Shape only: the arc carries no
 *    figure of its own — each surface's worded line beside it
 *    is the meaning, and no signing figure ever rides the
 *    sweep (the V2 rule).
 *  - [MeterBar]: COSS's Meter / Progress translated — a thin
 *    track with a filled share. Static by design: the figure
 *    it visualises is a status read (a confirmation count, a
 *    price distance), refreshed by its own poll/check, not a
 *    value in motion.
 *
 * The policies that decide each fraction live with their
 * domains (positions/HealthGaugePolicy, nonevm/StakeArcPolicy,
 * nonevm/BtcConfirmations, alerts/AlertProximityPolicy) and
 * are JVM-pinned; this file only draws what they decide.
 */

@Composable
fun SweepArc(
    fraction: Float,
    color: Color,
    modifier: Modifier = Modifier,
    // Wave37: arc geometry tokens (were 36/3.5 dp).
    arcSize: Dp = SizeTokens.ArcDefault,
    strokeWidth: Dp = SizeTokens.ArcStrokeDefault,
) {
    val animatorScale = LocalAnimatorScale.current
    val target = fraction.coerceIn(0f, 1f)
    // Entrance only: the sweep runs from empty on first
    // composition; a later fraction change re-renders at the
    // new value (the remembered state is seeded once, it does
    // not chase the target).
    var swept by remember { mutableStateOf(0f) }
    val animated by animateFloatAsState(
        targetValue = swept,
        animationSpec = Motion.gaugeSweepSpec(animatorScale),
        label = "ds6-arc-sweep",
    )
    LaunchedEffect(Unit) { swept = target }
    val track = MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier = modifier.size(arcSize)) {
        val strokePx = strokeWidth.toPx()
        val inset = strokePx / 2f
        val box = Size(size.width - strokePx, size.height - strokePx)
        drawArc(
            color = track,
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = box,
            style = Stroke(width = strokePx),
        )
        if (animated > 0f) {
            drawArc(
                color = color,
                startAngle = -90f,
                sweepAngle = 360f * animated.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = box,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
        }
    }
}

@Composable
fun MeterBar(
    fraction: Float,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val fill = fraction.coerceIn(0f, 1f)
    val track = MaterialTheme.colorScheme.surfaceVariant
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(com.bawa.wallet.ui.theme.Spacing.xs)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(track),
    ) {
        if (fill > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(fill)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(color),
            )
        }
    }
}
