package com.bawa.wallet.ui

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * DS-1 (X3) — the shared list entrance.
 *
 * Magic UI's Animated List cascades items at a 1000 ms
 * stagger and its Blur Fade enters content through a
 * blur+fade (magicui-CATALOGUE §A/§B) — a landing-page
 * cadence. The native translation for a finance list (the
 * DS mapping's X3): the same blur+fade shape at house speed —
 * a fade/rise on Motion's content tier, staggered by at most
 * [ListEntrancePolicy.STAGGER_STEP_MS] per item with the
 * total delay capped, on an item's *first composition only*.
 *
 * "First composition only" is enforced by the caller's
 * [ListEntranceState]: a per-list registry of the item keys
 * that have already entered. A refresh that re-orders or
 * re-publishes the same items finds their keys in the
 * registry and renders them at rest — entrances never replay
 * on data updates. An item whose key is genuinely new (a
 * transaction that just landed, a holding that just appeared)
 * enters once, whenever it first composes.
 *
 * Reduced motion (animator scale 0): no entrance at all —
 * items render at their final state immediately, the house
 * rule every Motion consumer follows. The blur leg rides
 * only where the platform supports render-effect blur
 * (API 31+); below that the entrance is fade+rise alone —
 * the shape survives, the leg the platform can't do is
 * simply absent.
 */
object ListEntrancePolicy {

    /** Per-item stagger step — the mapping's ≤40 ms cap, taken at the cap. */
    const val STAGGER_STEP_MS = 40

    /**
     * The stagger stops growing here: item 2 and beyond all
     * wait the same 80 ms (80 + 200 fade ≤ 300 total), so a long list's tail never trails
     * in seconds behind its head.
     */
    const val MAX_STAGGER_INDEX = 2

    /** The entrance's own duration — Motion's content tier. */
    const val FADE_MS = Motion.CONTENT_MS

    /** How far an entering item rises from, in dp. */
    const val RISE_DP = 8

    /** The blur an entering item starts from, in dp (API 31+ only). */
    const val BLUR_DP = 6

    /** The delay before [index]'s entrance starts. */
    fun delayMs(index: Int): Int =
        index.coerceIn(0, MAX_STAGGER_INDEX) * STAGGER_STEP_MS

    /**
     * Whether an item animates: only on its first composition
     * (its key not yet in the registry) and only when motion
     * is on. Everything else renders at rest.
     */
    fun shouldAnimate(alreadySeen: Boolean, animatorScale: Float): Boolean =
        !alreadySeen && !Motion.isReduced(animatorScale)
}

/**
 * The per-list entrance registry: the keys of the items that
 * have already entered this list. Remembered by the list's
 * host for the host's lifetime — when the host leaves
 * composition the registry goes with it, and a fresh mount
 * is a fresh first composition (the honest scope of "first").
 */
class ListEntranceState {
    // DEEP-FIX (DL-227): the registry is snapshot state, not
    // a plain MutableSet mutated during composition — reads
    // and writes now go through Compose's snapshot system,
    // so the decide-once bookkeeping is safe under any
    // composition model. Semantics unchanged: a key is
    // decided exactly once, at its first composition.
    private var seenSnapshot by androidx.compose.runtime.mutableStateOf<Set<Any>>(emptySet())

    internal val seen: Set<Any> get() = seenSnapshot

    internal fun markSeen(key: Any) {
        if (key !in seenSnapshot) seenSnapshot = seenSnapshot + key
    }
}

@Composable
fun rememberListEntranceState(): ListEntranceState = remember { ListEntranceState() }

/**
 * Applies the X3 entrance for the item identified by [key]
 * at list position [index]. The item's content is otherwise
 * untouched — this modifier only carries alpha, rise and
 * (API 31+) blur while the entrance runs, and is a no-op at
 * rest.
 */
@Composable
fun Modifier.listEntrance(
    state: ListEntranceState,
    key: Any,
    index: Int,
): Modifier {
    val animatorScale = LocalAnimatorScale.current
    // Decided once, at this item's first composition in this
    // registry: the key joins the registry either way, so a
    // later recomposition (or a refresh re-order) can never
    // re-decide it into an animation.
    val animate = remember(state, key) {
        val alreadySeen = key in state.seen
        state.markSeen(key)
        ListEntrancePolicy.shouldAnimate(alreadySeen, animatorScale)
    }
    val progress = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(animate) {
        if (animate) {
            delay(Motion.effectiveMs(ListEntrancePolicy.delayMs(index), animatorScale).toLong())
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = Motion.effectiveMs(ListEntrancePolicy.FADE_MS, animatorScale),
                    easing = Motion.EnterEasing,
                ),
            )
        }
    }
    val entered = progress.value
    var modifier = this.then(
        Modifier.graphicsLayer {
            alpha = entered
            translationY = (1f - entered) * ListEntrancePolicy.RISE_DP.dp.toPx()
        },
    )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        modifier = modifier.then(
            Modifier.blur(((1f - entered) * ListEntrancePolicy.BLUR_DP).dp),
        )
    }
    return modifier
}
