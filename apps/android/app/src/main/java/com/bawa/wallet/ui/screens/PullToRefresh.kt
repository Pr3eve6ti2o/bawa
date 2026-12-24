package com.bawa.wallet.ui.screens

import com.bawa.wallet.ui.icons.AppIcons

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.bawa.wallet.R
import com.bawa.wallet.history.ChainFeedSection
import com.bawa.wallet.history.ChainLoadStatus
import com.bawa.wallet.ui.LocalAnimatorScale
import com.bawa.wallet.ui.Motion
import com.bawa.wallet.ui.Haptics
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.Spacing
import com.bawa.wallet.ui.WalletViewModel
import com.bawa.wallet.ui.rememberHapticPerformer

/**
 * V4 — pull-to-refresh: the pure decisions behind the three
 * Material 3 PullToRefreshBox surfaces (Portfolio assets,
 * Collectibles segment, Activity feed), JVM-pinned in
 * PullToRefreshPolicyTest. The boxes themselves live in
 * [RefreshableList]; the refresh calls are the ones the
 * existing refresh paths already trigger (Portfolio
 * refreshAll, Collectibles refreshNfts, Activity loadActivity)
 * — the gesture is never the only path: the refresh button
 * stays on Portfolio, and the segment/feed reload on entry
 * as before.
 */
object PullToRefreshPolicy {

    /**
     * The Activity feed is refreshing while any of its chains
     * is still loading. An empty section list (before the first
     * loadActivity publishes) is NOT refreshing — there is
     * nothing in flight to show yet, and the V7 skeleton owns
     * that state.
     */
    fun activityIsRefreshing(sections: List<ChainFeedSection>): Boolean =
        sections.isNotEmpty() &&
            sections.any { it.status == ChainLoadStatus.LOADING }

    /** The Collectibles segment is refreshing while any of its
     *  chains' galleries is still loading. */
    fun nftIsRefreshing(states: Collection<WalletViewModel.NftUiState>): Boolean =
        states.any { it.loading }

    /**
     * The hero's spinner-while-refreshing and the PTR indicator
     * are partners, never duplicates: while a pull-triggered
     * refresh is running the PTR indicator owns the signal and
     * the hero spinner stands down; every other refresh (button,
     * entry, background) keeps the hero spinner.
     */
    fun heroSpinnerVisible(refreshing: Boolean, pullRefreshing: Boolean): Boolean =
        refreshing && !pullRefreshing
}

/**
 * V4: the one pull-to-refresh box every list surface uses.
 * Material 3's PullToRefreshBox, wired to the same refresh
 * the surface's button/entry path triggers. The caller owns
 * [isRefreshing] (the VM's own refreshing flag, or the policy
 * derivation above) and the [onRefresh] call; this wrapper
 * owns only the box and the reduced-motion indicator.
 *
 * Reduced motion (animator scale 0): the pull gesture still
 * refreshes, but the indicator never moves — no progress
 * animation while pulling, and while a refresh runs a static
 * refresh mark stands in the indicator's place instead of the
 * default spinning indicator. The V1 LocalAnimatorScale read
 * is the same single read every transition makes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RefreshableList(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    // Wave30: opt-in refreshing disc (normal motion);
    // default off keeps home/Activity unchanged.
    refreshingIndicator: Boolean = false,
    content: @Composable () -> Unit,
) {
    val animatorScale = LocalAnimatorScale.current
    val state = rememberPullToRefreshState()
    // G7: the pull crossing its trigger earns one click.
    val haptics = rememberHapticPerformer()
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = {
            haptics.perform(Haptics.Action.PTR_TRIGGER)
            onRefresh()
        },
        modifier = modifier.testTag(testTag),
        state = state,
        indicator = {
            if (Motion.isReduced(animatorScale)) {
                // Static mark only while a refresh is actually
                // running; nothing while pulling — the gesture
                // still fires on release past the threshold.
                if (isRefreshing) {
                    // Wave7: same disc species as the pulling
                    // indicator below (token size, top gap,
                    // hairline rim, sized glyph) — reduced
                    // motion changes motion, not anatomy.
                    Box(
                        modifier = Modifier.align(Alignment.TopCenter)
                            .padding(top = Spacing.sm)
                            .size(SizeTokens.IconDisc)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface)
                            .border(
                                SizeTokens.Hairline,
                                MaterialTheme.colorScheme.outlineVariant,
                                CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        // Wave30: disc ground content ink explicit.
                        androidx.compose.runtime.CompositionLocalProvider(
                            androidx.compose.material3.LocalContentColor provides
                                MaterialTheme.colorScheme.onSurface,
                        ) {
                        Icon(
                            AppIcons.RefreshOutline,
                            contentDescription = stringResource(R.string.pull_refreshing),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(SizeTokens.IconGlyph),
                        )
                        }
                    }
                }
            } else if (
                // Wave30: refreshing disc visible in normal
                // motion when opted in (was pull-only, so a
                // running refresh showed nothing).
                (refreshingIndicator && isRefreshing) ||
                    (!isRefreshing && state.distanceFraction > 0.05f)
            ) {
                // B1 loop 2: house spinner disc while pulling
                // only — page load is not a pull, no disc.
                Box(
                    modifier = Modifier.align(Alignment.TopCenter)
                        .padding(top = Spacing.sm)
                        .size(SizeTokens.IconDisc)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface)
                        .border(
                            com.bawa.wallet.ui.theme.SizeTokens.Hairline,
                            MaterialTheme.colorScheme.outlineVariant,
                            CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    // Wave30: disc ground content ink explicit.
                    androidx.compose.runtime.CompositionLocalProvider(
                        androidx.compose.material3.LocalContentColor provides
                            MaterialTheme.colorScheme.onSurface,
                    ) {
                    androidx.compose.material3.CircularProgressIndicator(
                        modifier = Modifier.size(com.bawa.wallet.ui.theme.SizeTokens.BadgeDisc),
                        strokeWidth = com.bawa.wallet.ui.theme.SizeTokens.RingStroke,
                        color = MaterialTheme.colorScheme.primary,
                        // Wave33: refresh track house ink.
                        trackColor = MaterialTheme.colorScheme
                            .surfaceVariant,
                    )
                    }
                }
            }
        },
    ) {
        content()
    }
}
