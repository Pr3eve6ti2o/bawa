package com.bawa.wallet.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp

/**
 * DS-4 (X4) — the house action-button states.
 *
 * Two web sources, one native behaviour. COSS's Button
 * (coss-CATALOGUE §A) specifies the loading discipline:
 * on `loading`, the spinner replaces the content
 * *visually* while the content stays mounted, so the
 * button's width never jumps. Aceternity's Stateful
 * Button (aceternity-CATALOGUE §A) supplies the shape:
 * an in-place state sequence — idle → working → settled —
 * run inside the button the user already pressed, not
 * in a surface elsewhere. The shipped tree had the
 * states without the discipline: every async CTA swapped
 * its label for a busy word (Preparing… / Sending… /
 * Signing…), so a wrap-content button changed width for
 * the whole leg and a full-width button's label jumped
 * sideways to re-centre; and the copy actions flipped
 * between two labels of different widths. This file is
 * the discipline, once: [ButtonStatePolicy] for the
 * decisions, [WorkingButtonContent] and
 * [SettleButtonContent] for the two shapes.
 *
 * What the kit owns — and the only things it owns: the
 * presentation of states that already exist at each call
 * site. The caller's `working` / `settled` flags are the
 * same state holders the site already kept; the button's
 * enabled expression, its gates and acks, its onClick and
 * its copy are the caller's, byte-identical (the batch's
 * attestation is the proof — the busy words are the only
 * literals that leave, enumerated per file in the branch
 * record). The swipe-to-confirm tracks beside several
 * adopted CTAs are not this kit's concern and are
 * untouched, labels included: the swipe is the gated
 * final action, and DS-4 presents button states only.
 *
 * The morph's settle leg, honestly scoped: for the
 * money-movement CTAs the sequence ends when the flow
 * itself leaves the button (the result surface is the
 * settlement, and its designed moment — the CONFIRMED
 * backing and the chime — is SuccessBeat's, hash-pinned
 * and out of this batch's reach). A failure returns the
 * button to its idle label; the failure's words live
 * where they already live, in the surface's error line —
 * the button never grows a second error presentation.
 * The full idle → working → done sequence therefore
 * runs where the action settles in place: the copy
 * actions, whose shipped Copied flip is the settle,
 * now crossfaded and width-locked.
 *
 * Reduced motion: every crossfade runs on
 * [Motion.buttonStateSpec] — the feedback tier scaled by
 * the animator scale, 0 ms at scale 0 — so under reduced
 * motion the morph snaps: the spinner and the settled
 * label simply replace the idle label with no travel.
 *
 * Semantics note (recorded for the verification run):
 * an alpha-0 label stays in the semantics tree — the
 * idle label remains findable while the button works,
 * and both copy labels are findable in both settle
 * states. That is the keep-mounted rule read from the
 * test side; it matches how the shipped busy words were
 * never asserted on (audited: no instrumented test names
 * a busy label).
 */
object ButtonStatePolicy {

    /** The phase a button's content presents. */
    enum class Phase {
        /** At rest: the idle label, full alpha. */
        IDLE,

        /** The async leg is running: spinner over the held label. */
        WORKING,

        /** The action settled in place: the settled label, full alpha. */
        DONE,
    }

    /** The spinner's size — the hero spinner's 20 dp, at the 2 dp stroke the hero uses. */
    const val SPINNER_DP = 20

    /**
     * The phase decision: working outranks settled (a
     * button that is somehow both is working — its settle
     * belongs to a finished leg, not the running one);
     * settled outranks rest.
     */
    fun phase(working: Boolean, settled: Boolean): Phase = when {
        working -> Phase.WORKING
        settled -> Phase.DONE
        else -> Phase.IDLE
    }

    /** The spinner shows only while working. */
    fun spinnerVisible(phase: Phase): Boolean = phase == Phase.WORKING

    /**
     * The idle label's alpha per phase: full at rest,
     * zero while working (held mounted, invisible — the
     * COSS width rule) and zero while settled (the
     * settled label holds the same box).
     */
    fun idleAlpha(phase: Phase): Float = if (phase == Phase.IDLE) 1f else 0f

    /** The settled label's alpha: full only in the settle. */
    fun settleAlpha(phase: Phase): Float = if (phase == Phase.DONE) 1f else 0f

    // DEEP-FIX (DL-232): the tautological contentMounted()
    // ("true, in every phase") was removed. The
    // width-preservation invariant it claimed to state is
    // enforced STRUCTURALLY by WorkingButtonContent below:
    // both labels are always composed and only their alphas
    // move (idleAlpha/settleAlpha above), and the spinner
    // overlays — nothing is ever unmounted to make room.
    // The pin test asserts those alpha pairs per phase.
    /** The crossfade's duration at [animatorScale] — the feedback tier, 0 under reduced motion. */
    fun fadeMs(animatorScale: Float): Int = Motion.effectiveMs(Motion.FEEDBACK_MS, animatorScale)
}

/**
 * The working shape: [content] is the button's idle
 * label, held mounted under a centred spinner while
 * [working]. Drop it inside a Button / OutlinedButton in
 * place of the label the button renders at rest; the
 * button itself — its enabled expression, onClick,
 * modifier, testTag — is untouched.
 */
@Composable
fun WorkingButtonContent(working: Boolean, content: @Composable () -> Unit) {
    val scale = LocalAnimatorScale.current
    val phase = ButtonStatePolicy.phase(working, settled = false)
    val idleAlpha by animateFloatAsState(
        targetValue = ButtonStatePolicy.idleAlpha(phase),
        animationSpec = Motion.buttonStateSpec(scale),
    )
    val spinnerAlpha by animateFloatAsState(
        targetValue = if (ButtonStatePolicy.spinnerVisible(phase)) 1f else 0f,
        animationSpec = Motion.buttonStateSpec(scale),
    )
    Box(contentAlignment = Alignment.Center) {
        Box(Modifier.alpha(idleAlpha)) { content() }
        if (working || spinnerAlpha > 0f) {
            CircularProgressIndicator(
                modifier = Modifier
                    .alpha(spinnerAlpha)
                    .size(ButtonStatePolicy.SPINNER_DP.dp),
                color = LocalContentColor.current,
                // Wave33: working spinner track paired
                // ink + ring-stroke token (was library
                // track + raw 2dp).
                trackColor = LocalContentColor.current
                    .copy(alpha = com.bawa.wallet.ui.theme.AlphaTokens.TintStrong),
                strokeWidth = com.bawa.wallet.ui.theme
                    .SizeTokens.RingStroke,
            )
        }
    }
}

/**
 * The settle shape: [idle] and [done] are the button's
 * two labels, both mounted in the same box in every
 * state, crossfading on [settled]. The box — and so a
 * wrap-content button — is always the wider label's
 * width: the flip to the settled label and the flip
 * back both move nothing.
 */
@Composable
fun SettleButtonContent(
    settled: Boolean,
    idle: @Composable () -> Unit,
    done: @Composable () -> Unit,
) {
    val scale = LocalAnimatorScale.current
    val phase = ButtonStatePolicy.phase(working = false, settled = settled)
    val idleAlpha by animateFloatAsState(
        targetValue = ButtonStatePolicy.idleAlpha(phase),
        animationSpec = Motion.buttonStateSpec(scale),
    )
    val settleAlpha by animateFloatAsState(
        targetValue = ButtonStatePolicy.settleAlpha(phase),
        animationSpec = Motion.buttonStateSpec(scale),
    )
    Box(contentAlignment = Alignment.Center) {
        Box(Modifier.alpha(idleAlpha)) { idle() }
        Box(Modifier.alpha(settleAlpha)) { done() }
    }
}
