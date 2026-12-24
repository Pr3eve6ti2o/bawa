package com.bawa.wallet.ui

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bawa.wallet.ui.theme.BrandColors
import com.bawa.wallet.ui.theme.OverlayColors
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.Spacing
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * DS-5 — the brand and hero moments kit.
 *
 * The six-source mapping's brand group (MAPPING S1, S6, S7,
 * S11, S12): Aceternity Text Generate Effect and Magic UI
 * Text Animate (the Welcome word-stagger), Magic UI
 * Backlight (the Unlock mascot halo), Magic UI Noise
 * Texture (the Home hero grain), Aceternity Background
 * Ripple Effect (the Scan latch ring) and Magic UI Border
 * Beam with Aceternity Moving Border (the Receive QR card
 * frame beam). Each source is a web component; what crosses
 * into this native app is its design language — cadence,
 * geometry, restraint — rebuilt here on the house Motion
 * tokens, in the shape DS-1 set with ListEntrance.kt and
 * DS-4 with ButtonStates.kt: a pure policy object carrying
 * every decision (JVM-pinned) and a thin composable or
 * modifier carrying the pixels.
 *
 * Reduced motion is the house rule everywhere in this
 * file: at animator scale 0 every treatment here rests at
 * its final state or is absent — the stagger renders the
 * plain line, the halo rests lit, the ripple never fires,
 * the beam never travels (the shipped static gradient
 * border is the resting frame). No treatment in this file
 * carries a string literal or a testTag: the words belong
 * to the call sites, and the treatments are decoration on
 * surfaces that already carry their own semantics. (DL-231:
 * the word-stagger's animated path splits on single spaces
 * and re-joins with one space, so a call-site string with
 * repeated/leading/trailing whitespace renders normalised
 * there; the reduced-motion path renders it untouched. All
 * current call-site strings are single-spaced.)
 */

/**
 * The Welcome word-stagger (MAPPING S1): Aceternity Text
 * Generate Effect fades and unblurs words in one by one;
 * Magic UI Text Animate enters words with a blur and a
 * slide. The native translation keeps the per-word fade
 * exactly — each word's alpha is its own eased window on
 * the content tier, staggered at the house list-entrance
 * step — and carries the rise and the unblur at line level
 * (see StaggeredWordsText for why the line stays one node).
 */
object WordStaggerPolicy {

    /** Each word's own fade runs the content tier. */
    const val WORD_MS = Motion.CONTENT_MS

    /** The stagger step — the DS-1 list-entrance cap, reused. */
    const val STAGGER_STEP_MS = 40

    /** How far the line rises from, in dp, over its entrance. */
    const val RISE_DP = 6

    /** The blur the line starts from, in dp (API 31+ only). */
    const val BLUR_DP = 4

    /** The words of a line, split on single spaces. */
    fun wordsOf(text: String): List<String> =
        text.split(' ').filter { it.isNotEmpty() }

    /** The delay before word [wordIndex]'s fade starts. */
    fun delayMs(wordIndex: Int): Int =
        // Step 4 ≤300 law: stagger caps at 80 ms, so any
        // line settles within 80 + 200 = 280 ms.
        wordIndex.coerceIn(0, 2) * STAGGER_STEP_MS

    /** The whole line's entrance length for [wordCount] words. */
    fun totalMs(wordCount: Int): Int =
        if (wordCount <= 0) 0 else delayMs(wordCount - 1) + WORD_MS

    /**
     * Word [wordIndex]'s raw fade fraction at [elapsedMs]:
     * 0 before its window, 1 after it, linear inside it —
     * the caller applies the entrance easing.
     */
    fun progressAt(elapsedMs: Float, wordIndex: Int): Float =
        ((elapsedMs - delayMs(wordIndex)) / WORD_MS).coerceIn(0f, 1f)

    /** The stagger runs only when motion is on. */
    fun shouldAnimate(animatorScale: Float): Boolean =
        !Motion.isReduced(animatorScale)
}

/**
 * A line of text with the DS-5 word-stagger entrance: the
 * words fade in one by one (per-word alpha spans), the
 * line rises and unblurs as a whole.
 *
 * The line stays ONE Text node holding the full string.
 * The web sources animate per-word elements; the native
 * translation deliberately does not split the line into
 * per-word nodes — the shipped text is one semantic unit
 * (TalkBack reads the line whole, and the shipped welcome
 * assertions address the full strings), so the per-word
 * leg is carried by span alpha inside the one node, and
 * the rise and unblur ride the node itself. Under reduced
 * motion the plain line renders, untouched.
 */
@Composable
fun StaggeredWordsText(
    text: String,
    style: TextStyle,
    color: Color = Color.Unspecified,
    modifier: Modifier = Modifier,
) {
    val animatorScale = LocalAnimatorScale.current
    val baseColor =
        if (color == Color.Unspecified) LocalContentColor.current else color
    if (!WordStaggerPolicy.shouldAnimate(animatorScale)) {
        Text(text = text, style = style, color = baseColor, modifier = modifier)
        return
    }
    val words = remember(text) { WordStaggerPolicy.wordsOf(text) }
    if (words.isEmpty()) {
        Text(text = text, style = style, color = baseColor, modifier = modifier)
        return
    }
    val totalMs = WordStaggerPolicy.totalMs(words.size)
    val clock = remember(text) { Animatable(0f) }
    LaunchedEffect(text) {
        clock.animateTo(
            targetValue = totalMs.toFloat(),
            animationSpec = tween(
                durationMillis = Motion.effectiveMs(totalMs, animatorScale),
                easing = LinearEasing,
            ),
        )
    }
    val elapsed = clock.value
    val annotated = buildAnnotatedString {
        words.forEachIndexed { index, word ->
            val wordAlpha = Motion.EnterEasing.transform(
                WordStaggerPolicy.progressAt(elapsed, index),
            )
            withStyle(SpanStyle(color = baseColor.copy(alpha = wordAlpha))) {
                append(word)
            }
            if (index < words.lastIndex) append(' ')
        }
    }
    val lineProgress = Motion.EnterEasing.transform(
        WordStaggerPolicy.progressAt(elapsed, words.lastIndex),
    )
    var shaped = modifier.graphicsLayer {
        translationY =
            (1f - lineProgress) * WordStaggerPolicy.RISE_DP.dp.toPx()
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        shaped = shaped.blur(
            ((1f - lineProgress) * WordStaggerPolicy.BLUR_DP).dp,
        )
    }
    Text(text = annotated, style = style, color = baseColor, modifier = shaped)
}

/**
 * The Unlock backlight (MAPPING S6): Magic UI Backlight is
 * a glow seated behind content. The native translation is
 * a soft brand-indigo radial halo behind the mascot
 * medallion — it fades in once at entrance on the content
 * tier and is static thereafter: no loop, and it never
 * touches the password field or the error copy, which are
 * the gate and stay exactly as shipped.
 */
object BacklightPolicy {

    /** The halo's radius — a glow, wider than the 104 dp medallion it backs. */
    const val HALO_RADIUS_DP = 120

    /** The halo's peak strength: a backlight, not a spotlight. */
    const val PEAK_ALPHA = 0.30f

    /** The one fade-in runs the content tier. */
    const val FADE_MS = Motion.CONTENT_MS

    /** The halo's alpha at entrance [progress]. */
    fun haloAlpha(progress: Float): Float =
        PEAK_ALPHA * progress.coerceIn(0f, 1f)

    /** The fade runs only when motion is on; the halo itself rests lit either way. */
    fun shouldAnimate(animatorScale: Float): Boolean =
        !Motion.isReduced(animatorScale)
}

/**
 * Seats the Magic UI Backlight halo behind the element it
 * modifies: a radial brand-indigo glow drawn behind the
 * content, overflowing the element's own bounds without
 * taking part in layout — the host's size, position and
 * neighbours are exactly as they were without it. The
 * halo fades in once (the content tier, the entrance
 * curve) and then rests; under reduced motion it rests
 * lit from the first frame.
 */
@Composable
fun Modifier.mascotBacklight(): Modifier {
    val animatorScale = LocalAnimatorScale.current
    val animate = BacklightPolicy.shouldAnimate(animatorScale)
    val progress = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(animate) {
        if (animate) {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = Motion.effectiveMs(
                        BacklightPolicy.FADE_MS, animatorScale,
                    ),
                    easing = Motion.EnterEasing,
                ),
            )
        }
    }
    val alpha = BacklightPolicy.haloAlpha(progress.value)
    return this.then(
        Modifier.drawBehind {
            if (alpha > 0f) {
                val radius = BacklightPolicy.HALO_RADIUS_DP.dp.toPx()
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            BrandColors.HeroMid.copy(alpha = alpha),
                            Color.Transparent,
                        ),
                        center = center,
                        radius = radius,
                    ),
                    radius = radius,
                    center = center,
                )
            }
        },
    )
}

/**
 * The Home hero grain (MAPPING S7): Magic UI Noise Texture
 * lays a film-grain field over a surface. The native
 * translation is a deterministic field of pin-point dots
 * at very low alpha over the hero gradient — texture
 * only: the gradient stops, the watermark and the
 * allocation strip are untouched, and the field is
 * generated from a fixed seed by a pinned generator, so
 * the grain is identical on every device and every frame
 * (a texture, never a shimmer) and its shape is
 * JVM-pinned below.
 */
object GrainPolicy {

    /** How many grain points the field carries. */
    const val POINT_COUNT = 1200

    /** Each point's alpha — very subtle, per the mapping. */
    const val ALPHA = 0.05f

    /** Each point's radius, in dp. */
    const val POINT_RADIUS_DP = 0.75f

    /** The generator's fixed seed — a constant of the design, pinned by the tests. */
    private const val SEED = 0x6A09E667F3BCC909L

    /** One grain point: unit-square position and its light/dark side. */
    data class GrainPoint(val x: Float, val y: Float, val light: Boolean)

    /**
     * The grain field: [POINT_COUNT] points from a Knuth
     * MMIX linear congruential generator over the seed —
     * three draws per point (x, y, light/dark), each the
     * top 24 bits of the state. Pure and deterministic:
     * the same list on every call, on every device.
     */
    fun points(): List<GrainPoint> {
        var state = SEED
        fun next24(): Int {
            state = state * 6364136223846793005L + 1442695040888963407L
            return ((state ushr 40) and 0xFFFFFFL).toInt()
        }
        return List(POINT_COUNT) {
            val rx = next24()
            val ry = next24()
            val rb = next24()
            GrainPoint(
                x = rx / 16777216f,
                y = ry / 16777216f,
                light = rb % 2 == 0,
            )
        }
    }
}


/**
 * The Scan latch ripple (MAPPING S12): Aceternity
 * Background Ripple Effect ripples out from the
 * interaction point. The native translation is a single
 * ring expanding from the viewfinder centre on a
 * successful latch, on the feedback tier — the visual
 * pair of the shipped SCAN_SUCCESS haptic, which stays
 * exactly as pinned. The latch itself, the primer, the
 * dimmed surround and the corner marks are untouched;
 * this policy only decides the ring's shape.
 */
object ScanRipplePolicy {

    /** The ring's life — the feedback tier. */
    const val DURATION_MS = Motion.FEEDBACK_MS

    /** The ring's stroke, in dp. */
    const val STROKE_DP = 3f

    /** The ring's radius as a fraction of the viewfinder square's half-side. */
    fun radiusFraction(progress: Float): Float = progress.coerceIn(0f, 1f)

    /** The ring fades as it expands: full at birth, gone at rest. */
    fun alpha(progress: Float): Float = 1f - progress.coerceIn(0f, 1f)

    /** The ring fires only when motion is on; the haptic fires either way. */
    fun shouldRipple(animatorScale: Float): Boolean =
        !Motion.isReduced(animatorScale)
}

/**
 * The latch ring overlay for the Scan viewfinder. [pulse]
 * is the host's latch counter: every increment after the
 * first composition fires one ring from the centre of
 * the viewfinder square (the same centred square the
 * shipped viewfinder Canvas draws: side min(280 dp,
 * preview minus 32 dp)). At rest nothing is drawn.
 */
@Composable
fun ScanLatchRipple(pulse: Int, modifier: Modifier = Modifier) {
    val animatorScale = LocalAnimatorScale.current
    val progress = remember { Animatable(1f) }
    LaunchedEffect(pulse) {
        if (pulse > 0 && ScanRipplePolicy.shouldRipple(animatorScale)) {
            progress.snapTo(0f)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = Motion.effectiveMs(
                        ScanRipplePolicy.DURATION_MS, animatorScale,
                    ),
                    easing = Motion.EaseInOut,
                ),
            )
        }
    }
    val p = progress.value
    if (p < 1f) {
        Canvas(modifier) {
            // Wave37: scan frame + margin tokens
            // (were 280/32 dp literals).
            val side = minOf(SizeTokens.ScanFrame.toPx(), size.width - Spacing.xxl.toPx())
            drawCircle(
                color = OverlayColors.OnImage,
                radius = (side / 2f) * ScanRipplePolicy.radiusFraction(p),
                center = center,
                alpha = ScanRipplePolicy.alpha(p),
                style = Stroke(width = ScanRipplePolicy.STROKE_DP.dp.toPx()),
            )
        }
    }
}

/**
 * The Receive QR border beam (MAPPING S11): Magic UI
 * Border Beam travels one light segment around a
 * container's border (a 6 s default loop, a gradient
 * beam); Aceternity Moving Border is the same perimeter
 * travel. The native translation runs one segment around
 * the QR card's shipped gradient frame — the brand
 * indigo-to-violet stops, linear travel, a 6 s loop.
 *
 * The beam lives on the card frame only. Its path is the
 * centreline of the shipped 2 dp border, on the card's
 * outer rim; the QR bitmap sits inside the card's padded
 * content, a full padding width inside that rim, and its
 * own quiet zone lives inside the bitmap — the beam never
 * overlaps the QR's bounds, never enters the quiet zone,
 * and the renderer, the payload and the medallion are
 * untouched by construction. Decodability is re-proven
 * from the batch's real-app captures in verification.
 * Under reduced motion the beam never travels and the
 * shipped static gradient border is the frame, exactly
 * as VR-4 shipped it.
 */
object BorderBeamPolicy {

    /** The loop's length — the Magic UI default, adopted as specced. */
    const val LOOP_MS = 6000

    /** The travelling segment's length, as a fraction of the frame's perimeter. */
    const val SEGMENT_FRACTION = 0.18f

    /** The segment's core stroke, in dp — the shipped border's own width. */
    const val STROKE_DP = 2f

    /** The segment's soft outer pass, in dp. */
    const val GLOW_STROKE_DP = 5f

    /** The soft pass's alpha. */
    const val GLOW_ALPHA = 0.22f

    /** The beam travels only when motion is on. */
    fun shouldBeam(animatorScale: Float): Boolean =
        !Motion.isReduced(animatorScale)

    /**
     * The segment's windows in perimeter-distance space
     * for entrance [progress] (0 to 1 around the loop):
     * one (start, end) pair, or two when the segment
     * wraps past the perimeter's end back to its start.
     * An empty or negative perimeter yields no windows.
     */
    fun segmentWindows(
        progress: Float,
        perimeter: Float,
    ): List<Pair<Float, Float>> {
        if (perimeter <= 0f) return emptyList()
        val segmentLength = SEGMENT_FRACTION * perimeter
        val start = progress.coerceIn(0f, 1f) * perimeter
        val end = start + segmentLength
        return if (end <= perimeter) {
            listOf(start to end)
        } else {
            listOf(start to perimeter, 0f to end - perimeter)
        }
    }
}

/**
 * DEEP POLISH / PR-D: the calm gate for the Receive beam.
 *
 * The shipped beam loops forever while its screen is
 * composed. That is motion with no job once the user has
 * read the address: the QR card's work is to be scanned,
 * and a perimeter light still travelling half a minute
 * later is noise competing with it. PR-D keeps the beam
 * as an entrance/attention treatment and rests it when
 * the screen is no longer being attended to:
 *
 *  - the beam runs while the lifecycle is RESUMED (the
 *    screen is in front of the user) and stops the moment
 *    it pauses — app switch, tab change, lock;
 *  - it runs for [IDLE_MS] after the last interaction
 *    with the screen (any pointer event the host reports
 *    through its interaction callback) and then
 *    rests until the next interaction;
 *  - reduced motion still rests it from the first frame,
 *    exactly as BorderBeamPolicy already decided.
 *
 * Resting is not a different frame: with the beam off, the
 * shipped static gradient border stands alone — the same
 * resting state reduced motion has always shown. The QR
 * bitmap, payload and renderer are untouched in both
 * states. Pure, so the gate is JVM-pinned; the composable
 * holder below only feeds it lifecycle and clock facts.
 */
object BeamCalmPolicy {

    /** Idle time after which the beam rests: 30 seconds. */
    const val IDLE_MS: Long = 30_000L

    /** How often the holder re-reads the clock, in ms. */
    const val TICK_MS: Long = 1_000L

    fun shouldBeam(
        focused: Boolean,
        idleMillis: Long,
        animatorScale: Float,
    ): Boolean =
        focused &&
            idleMillis.coerceAtLeast(0L) < IDLE_MS &&
            BorderBeamPolicy.shouldBeam(animatorScale)
}



/**
 * Applies the DS-5 border beam to a card whose shipped
 * frame is a 2 dp border in [cornerRadius] (the house
 * large shape, 20 dp, at both Receive call sites). Place
 * it OUTSIDE the shipped border in the modifier chain —
 * it draws its segment over the finished card, confined
 * to the border's centreline path (inset 1 dp, the
 * centre of the 2 dp stroke, with the corner radius
 * reduced by the same inset). Under reduced motion the
 * modifier is the identity and the static border stands
 * alone.
 */
@Composable
fun Modifier.qrBorderBeam(cornerRadius: Dp = SizeTokens.CardRadius): Modifier { // Wave37: card radius token (was 20.dp)
    val animatorScale = LocalAnimatorScale.current
    if (!BorderBeamPolicy.shouldBeam(animatorScale)) return this
    // Driven by rememberInfiniteTransition — the house
    // pattern for endless motion (Skeleton shimmer, the
    // mascot bob): an Animatable loop in a LaunchedEffect
    // kept the composition permanently busy and every
    // Receive-driving test timed out on waitForIdle (found
    // by VM verification — DU5ReceiveTest
    // ComposeNotIdleException). The value is read in the
    // DRAW phase only, so frames invalidate redraw, never
    // recomposition.
    val transition = rememberInfiniteTransition(label = "qr-beam")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = Motion.effectiveMs(
                    BorderBeamPolicy.LOOP_MS, animatorScale,
                ),
                easing = LinearEasing,
            ),
        ),
        label = "qr-beam-progress",
    )
    return this.then(
        Modifier.drawWithContent {
            drawContent()
            val beamProgress = progress
            val inset = SizeTokens.Hairline.toPx() // Wave37: hairline token (was 1.dp)
            val path = Path().apply {
                addRoundRect(
                    RoundRect(
                        left = inset,
                        top = inset,
                        right = size.width - inset,
                        bottom = size.height - inset,
                        cornerRadius = CornerRadius(
                            cornerRadius.toPx() - inset,
                            cornerRadius.toPx() - inset,
                        ),
                    ),
                )
            }
            val measure = PathMeasure()
            measure.setPath(path, false)
            val perimeter = measure.length
            val windows = BorderBeamPolicy.segmentWindows(beamProgress, perimeter)
            if (windows.isNotEmpty()) {
                val segment = Path()
                for ((start, end) in windows) {
                    measure.getSegment(start, end, segment, startWithMoveTo = true)
                }
                drawPath(
                    path = segment,
                    color = BrandColors.HeroEnd,
                    alpha = BorderBeamPolicy.GLOW_ALPHA,
                    style = Stroke(
                        width = BorderBeamPolicy.GLOW_STROKE_DP.dp.toPx(),
                        cap = StrokeCap.Round,
                    ),
                )
                drawPath(
                    path = segment,
                    brush = Brush.linearGradient(
                        colors = listOf(BrandColors.HeroMid, BrandColors.HeroEnd),
                        start = measure.getPosition(windows.first().first),
                        end = measure.getPosition(windows.first().second),
                    ),
                    style = Stroke(
                        width = BorderBeamPolicy.STROKE_DP.dp.toPx(),
                        cap = StrokeCap.Round,
                    ),
                )
            }
        },
    )
}
