package com.bawa.wallet.ui

import android.provider.Settings
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import kotlin.math.roundToInt

/**
 * V1 motion tokens — the single source of truth for animation
 * timing in the app. No screen invents its own durations or
 * easings; transitions are built here and consulted by AppRoot
 * (and, as later branches adopt them, by in-place animations).
 *
 * Values follow the wave-4 audit (WAVE4-UIUX.md §V1): DESIGN.md's
 * 150/250 screen tiers, the overlay tier tightened from the old
 * 400 ms draft to 350 ms, and exits at 200 ms — always faster
 * than the entrance they pair with, so the app never feels
 * unresponsive while leaving a screen. No bounce or elastic
 * curves, ever (rejected on the record in the audit).
 *
 * Reduced motion: the system animator-duration scale
 * (Settings.Global.ANIMATOR_DURATION_SCALE) is read once at
 * AppRoot via [rememberAnimatorDurationScale] and provided
 * through [LocalAnimatorScale]. Scale 0 means the user turned
 * animations off system-wide: every transition collapses to an
 * instant cut. Intermediate scales (0.5×, 2×) scale durations
 * proportionally — the user's setting is honoured, not rounded
 * away.
 */
object Motion {

    /** Press / state feedback. */
    const val FEEDBACK_MS = com.bawa.wallet.ui.theme.MotionTokens.FeedbackMs

    /** Screen content: tab switches, gate changes. */
    const val CONTENT_MS = com.bawa.wallet.ui.theme.MotionTokens.ContentMs

    /** Overlays: forward/back navigation above the tabs. */
    const val OVERLAY_MS = com.bawa.wallet.ui.theme.MotionTokens.OverlayMs

    /**
     * Sheets & pickers (G8, GPT-06 §6): a detour off the current
     * screen — bottom sheets, picker overlays — runs quicker
     * than a full page push (300 ms against the overlay tier's
     * 350), because the user is coming back to where they were.
     * App-built sheet transitions consume [sheetTransform];
     * Material's own ModalBottomSheet animation is library-timed
     * in this Compose version and does not read the token (the
     * G8 branch file records that boundary).
     */
    const val OVERLAY_SHEET_MS = com.bawa.wallet.ui.theme.MotionTokens.OverlaySheetMs

    /** Every exit. Invariant: strictly less than both entrances. */
    const val EXIT_MS = com.bawa.wallet.ui.theme.MotionTokens.ExitMs

    /**
     * MK-3 (deep teardown R4): the bottom-nav icon pop on tab
     * selection. The teardown measured reference's nav-icon
     * micro-animations at 0.67–1.0 s; 800 ms sits in that band.
     * It is a one-shot settle, not a transition between
     * screens, so it lives outside the entrance/exit tiers —
     * and like every token here it collapses to the static
     * final state at animator scale 0 via [effectiveMs].
     */
    const val NAV_ICON_MS = com.bawa.wallet.ui.theme.MotionTokens.NavIconMs

    /**
     * R4 (gap #8): the brand-moment tier — reference's 2.0 s
     * brand timing from the study. Consumed by the mascot
     * bob cycle (Widgets.AnimatedMascot, was a hard-coded
     * 1600 ms); entrances stay on the content tier so a
     * brand moment never delays a task. Collapses under
     * reduced motion like every token (the bob is not
     * applied at animator scale 0).
     */
    const val BRAND_MS = com.bawa.wallet.ui.theme.MotionTokens.BrandMs

    /**
     * Number tweens (V2): a displayed figure moving between two
     * real values — the portfolio total, the P&L figure, prices.
     * This is DESIGN.md's original 400 ms hero/number tier,
     * scoped to figures only: V1 deliberately kept it out of the
     * screen-transition scale (overlay entrances cap at 350 ms),
     * and it lives here so no surface invents its own count-up
     * timing. Consumed only by `rememberAnimatedValue`
     * (ui/AnimatedNumber.kt). Never used on review or signing
     * figures — those do not animate at all (V2's rule).
     *
     * DS-1 (X2): since DS-1 this value is the *nominal* settle
     * duration the figure spring ([numberSpring]) is calibrated
     * to, not a tween length — the fixed 400 ms tween is gone.
     * The token itself stands: [NumberTweenPolicyTest] pins it,
     * and the spring's stiffness is chosen so its settle time
     * at 1× lands on this tier.
     */
    const val NUMBER_MS = com.bawa.wallet.ui.theme.MotionTokens.NumberMs

    /**
     * DS-1 (X1): the segmented indicator's travel — COSS's
     * Segmented Control spec (coss-CATALOGUE §A): the pill
     * *slides* to the active segment over 200 ms ease-in-out
     * instead of the active segment recolouring in place.
     * Consumed by the one shared component
     * (ui/SegmentedControl.kt) through [segmentPillSpec];
     * reduced motion collapses the travel to an instant rest
     * on the active segment (the COSS freeze, the house rule).
     */
    const val SEGMENT_MS = com.bawa.wallet.ui.theme.MotionTokens.SegmentMs

    /** Entrance easing — cubic-bezier(0.16, 1, 0.3, 1): strong natural deceleration. */
    val EnterEasing: Easing = com.bawa.wallet.ui.theme.MotionTokens.EnterEasing

    /**
     * Ease-in-out — cubic-bezier(0.42, 0, 0.58, 1), the CSS
     * ease-in-out curve COSS specifies for the segmented pill's
     * travel (DS-1/X1). Symmetric: the pill accelerates away
     * from the old segment and decelerates onto the new one —
     * the right shape for a state change *between peers*,
     * unlike the entrance curve's one-way deceleration.
     */
    val EaseInOut: Easing = com.bawa.wallet.ui.theme.MotionTokens.EaseInOut

    /** Exit easing — cubic-bezier(0.4, 0, 1, 1): accelerates away (FastOutLinearIn curve). */
    val ExitEasing: Easing = com.bawa.wallet.ui.theme.MotionTokens.ExitEasing

    /** Reduced motion is exactly "animations off": scale 0 (or a nonsensical negative). */
    fun isReduced(animatorScale: Float): Boolean = animatorScale <= 0f

    /**
     * The duration a [baseMs] token runs for at [animatorScale]:
     * 0 when reduced, the token itself at 1×, proportional
     * otherwise.
     */
    fun effectiveMs(baseMs: Int, animatorScale: Float): Int =
        if (isReduced(animatorScale)) 0
        else (baseMs * animatorScale).roundToInt().coerceAtLeast(0)

    private fun <T> spec(baseMs: Int, animatorScale: Float, easing: Easing): TweenSpec<T> =
        tween(durationMillis = effectiveMs(baseMs, animatorScale), easing = easing)

    /** The segmented pill's travel spec at [animatorScale] (DS-1/X1). */
    fun segmentPillSpec(animatorScale: Float): TweenSpec<Float> =
        spec(SEGMENT_MS, animatorScale, EaseInOut)

    /**
     * DS-6: the data-shape sweep spec — a gauge's or arc's
     * one entrance sweep to its resting fraction, on the
     * content tier with the entrance curve (Magic UI's
     * Animated Circular Progress Bar eases its arc in; the
     * house translation runs it inside the token system).
     * Consumed by the shared shape kit (ui/DataShapes.kt);
     * reduced motion collapses the sweep to an instant rest
     * at the true fraction, as everywhere. The sweep is an
     * entrance only — a later value change re-renders at the
     * new fraction, it does not re-sweep, and no signing
     * figure ever rides it (the V2 rule).
     */
    fun gaugeSweepSpec(animatorScale: Float): TweenSpec<Float> =
        spec(CONTENT_MS, animatorScale, EnterEasing)

    /**
     * DS-2 (X5): the dialog entrance spec — the Animated
     * Modal entrance (Aceternity, via the DS mapping)
     * translated into the token system: scale and fade in
     * at the overlay tier on the entrance curve. Consumed
     * by the dialog entrance modifier in
     * ui/SheetContainer.kt through DialogEntrancePolicy;
     * reduced motion collapses the entrance to the resting
     * state before this spec is ever built (the policy
     * starts at rest), so the spec only ever runs when
     * motion is on.
     */
    fun dialogEnterSpec(animatorScale: Float): TweenSpec<Float> =
        spec(OVERLAY_MS, animatorScale, EnterEasing)

    /**
     * DS-7: the search field's focus expansion — its
     * elevation rides this spec between the resting and
     * focused heights ([SearchExpansionPolicy]). The same
     * critically damped spring family as the figure tween
     * (dampingRatio exactly 1.0 — no overshoot, by the
     * same V2 reasoning), at the number stiffness; reduced
     * motion snaps it.
     */
    fun searchExpandSpec(animatorScale: Float): AnimationSpec<Float> {
        if (isReduced(animatorScale)) return snap()
        val stiffness = NUMBER_SPRING_STIFFNESS / (animatorScale * animatorScale)
        return spring(
            dampingRatio = 1.0f,
            stiffness = stiffness,
            visibilityThreshold = 0.001f,
        )
    }

    /**
     * DS-7: a focus dim's fade — the Collectibles grid's
     * unfocused tiles take and release their dim over this
     * (DS-3's FEEDBACK_MS at EaseInOut, the press-feedback
     * pace the dim is). Reduced motion snaps it, like
     * every spec here.
     */
    fun focusDimSpec(animatorScale: Float): TweenSpec<Float> =
        spec(FEEDBACK_MS, animatorScale, EaseInOut)

    /**
     * DS-8 (S23): the theme toggler's icon morph — the
     * sun/moon glyph (ui/ThemeMorphPolicy.kt) travels
     * between its two settled states on the feedback tier,
     * on the ease-in-out curve: a state change between
     * peers inside one control, the DS-1 segmented pill's
     * and DS-3 field focus's shape. Only the icon morphs;
     * the colour scheme itself changes instantly, as it
     * always has. Reduced motion collapses the morph to a
     * snap at the new state, as everywhere in the token
     * system.
     */
    fun themeMorphSpec(animatorScale: Float): TweenSpec<Float> =
        spec(FEEDBACK_MS, animatorScale, EaseInOut)

    /**
     * DS-3 (X6): the form-field focus treatment — the
     * border and label colours of the house field
     * (ui/FieldComposition.kt) travel between their resting
     * and focused values on the feedback tier, on the
     * ease-in-out curve: a colour change between peer
     * states, the DS-1 segmented pill's shape, not an
     * entrance. Reduced motion collapses the travel to an
     * instant rest at the new value, as everywhere.
     */
    fun fieldFocusSpec(animatorScale: Float): TweenSpec<Color> =
        spec(FEEDBACK_MS, animatorScale, EaseInOut)

    /**
     * DS-4 (X4): the action-button state treatment — the
     * idle label and the working spinner (and an idle /
     * settled label pair, for the settle buttons) crossfade
     * on the feedback tier, on the ease-in-out curve: a
     * state change between peers inside one control, the
     * DS-1 segmented pill's and DS-3 field focus's shape,
     * not an entrance. Consumed by the house button-state
     * kit (ui/ButtonStates.kt) through
     * [ButtonStatePolicy]; reduced motion collapses the
     * crossfade to an instant swap (the morph snaps), as
     * everywhere in the token system.
     */
    fun buttonStateSpec(animatorScale: Float): TweenSpec<Float> =
        spec(FEEDBACK_MS, animatorScale, EaseInOut)

    /**
     * D4: press feedback — kit buttons and keypad keys
     * settle to [pressScale] on the feedback tier (M3
     * ripple stays the button indication; the keypad's
     * pressed tint rides the same spec). Reduced motion:
     * no scale at all, the tint/ripple state still reads.
     * Never applied under safety warnings (banners are
     * static) or on swipe/signing surfaces.
     */
    fun <T> pressSpec(animatorScale: Float): TweenSpec<T> =
        spec(FEEDBACK_MS, animatorScale, EaseInOut)

    fun pressScale(pressed: Boolean, animatorScale: Float, keypad: Boolean = false): Float =
        if (!pressed || isReduced(animatorScale)) 1f
        else if (keypad) com.bawa.wallet.ui.theme.MotionTokens.KeypadPressScale
        else com.bawa.wallet.ui.theme.MotionTokens.PressScale

    /**
     * DS-1 (X2): the figure spring's stiffness at 1× animator
     * scale. The figure tween is a *critically damped* spring
     * (OJO's motion-system spring physics, with the house
     * no-bounce rule applied): dampingRatio is exactly 1.0, so
     * the approach is monotonic — the interpolated figure moves
     * toward the target and never past it, which on a decimal-
     * exact interpolation means no frame ever displays a figure
     * beyond the real endpoint. Stiffness 460 (ω ≈ 21.4) settles
     * to within 1% in ≈300 ms — the [NUMBER_MS] tier the fixed
     * tween used to take.
     */
    const val NUMBER_SPRING_STIFFNESS = 460f

    /**
     * The figure-tween spring at [animatorScale] (DS-1/X2).
     * Springs have no duration to scale, so the scale is
     * applied to the stiffness instead: ω scales as 1/scale,
     * hence stiffness as 1/scale² — a 0.5× setting settles in
     * half the time, a 2× setting in twice, the proportional
     * honouring [effectiveMs] gives tweens. Reduced motion
     * never reaches here (NumberTweenPolicy snaps first); a
     * non-positive scale defensively falls back to 1×.
     */
    fun numberSpring(animatorScale: Float): SpringSpec<Float> {
        val scale = if (animatorScale > 0f) animatorScale else 1f
        return spring(
            dampingRatio = 1.0f,
            stiffness = NUMBER_SPRING_STIFFNESS / (scale * scale),
        )
    }

    /**
     * DS-1: an in-place content crossfade — two states of the
     * same surface exchanging (the swap panels' selector faces
     * on a flip). Both directions run the content tier on the
     * entrance curve, per the DS mapping: a crossfade is not a
     * screen exit, so the exit-faster invariant (which governs
     * navigation) does not apply to it. Reduced motion is an
     * instant cut, as everywhere.
     */
    fun crossfade(animatorScale: Float): ContentTransform {
        if (isReduced(animatorScale)) return instant
        return fadeIn(spec(CONTENT_MS, animatorScale, EnterEasing)) togetherWith
            fadeOut(spec(CONTENT_MS, animatorScale, EnterEasing))
    }

    private val instant: ContentTransform
        get() = ContentTransform(EnterTransition.None, ExitTransition.None)

    /**
     * Material fade-through: lateral / phase changes with no
     * directional relationship — bottom-nav tab switches and the
     * onboarding → unlock → app gate changes.
     */
    fun fadeThrough(animatorScale: Float): ContentTransform {
        if (isReduced(animatorScale)) return instant
        return fadeIn(spec(CONTENT_MS, animatorScale, EnterEasing)) togetherWith
            fadeOut(spec(EXIT_MS, animatorScale, ExitEasing))
    }

    /**
     * Material shared-axis (vertical): forward/back overlay
     * navigation. Content travels 1/12 of the height — enough to
     * read as one axis of travel, never a page flip. [forward] is
     * entering a deeper destination; exits run the same axis in
     * reverse at the faster exit duration.
     */
    fun sharedAxis(animatorScale: Float, forward: Boolean): ContentTransform {
        if (isReduced(animatorScale)) return instant
        val enter = fadeIn(spec(OVERLAY_MS, animatorScale, EnterEasing)) +
            slideInVertically(spec(OVERLAY_MS, animatorScale, EnterEasing)) { height ->
                if (forward) height / 12 else -height / 12
            }
        val exit = fadeOut(spec(EXIT_MS, animatorScale, ExitEasing)) +
            slideOutVertically(spec(EXIT_MS, animatorScale, ExitEasing)) { height ->
                if (forward) -height / 12 else height / 12
            }
        return enter togetherWith exit
    }
    /**
     * The sheet/picker variant of [sharedAxis]: same vertical
     * axis and easings, at the [OVERLAY_SHEET_MS] tier.
     */
    fun sheetTransform(animatorScale: Float, forward: Boolean): ContentTransform {
        if (isReduced(animatorScale)) return instant
        val enter = fadeIn(spec(OVERLAY_SHEET_MS, animatorScale, EnterEasing)) +
            slideInVertically(spec(OVERLAY_SHEET_MS, animatorScale, EnterEasing)) { height ->
                if (forward) height / 12 else -height / 12
            }
        val exit = fadeOut(spec(EXIT_MS, animatorScale, ExitEasing)) +
            slideOutVertically(spec(EXIT_MS, animatorScale, ExitEasing)) { height ->
                if (forward) -height / 12 else height / 12
            }
        return enter togetherWith exit
    }
}

/**
 * The system animator-duration scale for this composition tree,
 * provided once by AppRoot. Every transition consults it through
 * [Motion] — there is no second place that reads the setting.
 */
val LocalAnimatorScale = staticCompositionLocalOf { 1f }

/**
 * Reads the system animator-duration scale once per process
 * (remembered for the lifetime of the AppRoot composition).
 * AUD-089: an earlier version of this comment claimed a
 * gate change recomposes AppRoot and re-reads the setting —
 * it does not; a scale changed in system settings mid-session
 * takes effect on the next process start. Defaults to 1×
 * when the setting is absent or unreadable.
 */
@Composable
fun rememberAnimatorDurationScale(): Float {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
        }.getOrDefault(1f)
    }
}
