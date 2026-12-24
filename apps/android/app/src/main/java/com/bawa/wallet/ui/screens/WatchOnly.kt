package com.bawa.wallet.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.bawa.wallet.R
import com.bawa.wallet.ui.icons.AppIcons
import com.bawa.wallet.ui.theme.Spacing

/**
 * G31 / U18: the single explanatory state every signing
 * surface shows while a watch-only account is selected.
 * B2 §4 rebuild: consequence-first group card — heading,
 * then chunked facts (no keys / nothing can sign / switch
 * to sign), same contract, no paragraph wall. The refusal
 * behind it lives in the ViewModel's signing funnels
 * (WatchOnlyAccountException); this is the explanation.
 */
@Composable
fun WatchOnlyNoticeContent(accountName: String, modifier: Modifier = Modifier) {
    // MAKEOVER IV B2: watch identity colour (tertiary tint),
    // same copy verbatim. Wave8: the tint was a background
    // modifier behind HouseGroupCard's opaque surfaceVariant
    // fill, so it never showed; the card now carries the
    // tint as its own fill (group-card shape/padding kept).
    androidx.compose.material3.Surface(
        modifier = modifier.testTag("watch-only-notice").fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.tertiaryContainer
            .copy(alpha = com.bawa.wallet.ui.theme.AlphaTokens.Tint),
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
      Column(
        modifier = Modifier.padding(
            horizontal = Spacing.lg, vertical = Spacing.lg,
        ),
      ) {
        // Wave39: eye disc aligns first line at large font.
        Row(verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically) {
            DoorwayIcon(AppIcons.Eye)
            Spacer(Modifier.width(Spacing.md))
            Text(
                stringResource(R.string.watch_only_heading),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                // Wave39: watch heading identity uncapped.
                maxLines = Int.MAX_VALUE,
                // Wave8: consequence heading is a heading.
                modifier = Modifier.weight(1f)
                    .semantics { heading() },
            )
        }
        Spacer(Modifier.height(Spacing.md))
        Text(
            stringResource(R.string.watch_only_watching_no_keys, accountName),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            // Wave39: watch fact disclosure uncapped.
            maxLines = Int.MAX_VALUE,
        )
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.watch_only_nothing_can_be_sent),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            // Wave39: watch fact disclosure uncapped.
            maxLines = Int.MAX_VALUE,
        )
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.watch_only_switch_to_sign),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            // Wave39: watch fact disclosure uncapped.
            maxLines = Int.MAX_VALUE,
        )
      }
    }
}

/** The WATCH-ONLY pill on account rows and the home account
 *  chip: visible everywhere the account is named, one line
 *  always (UI2-1 softWrap discipline), token padding. */
@Composable
fun WatchBadge(modifier: Modifier = Modifier, strong: Boolean = false) {
    androidx.compose.material3.Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        // Wave29: watch badge surface content ink explicit.
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        modifier = modifier.testTag("watch-badge"),
    ) {
        Text(
            stringResource(R.string.watch_only_badge),
            // Wave18: strong opt-in (Accounts rows)
            // labelLarge; default/home chip unchanged.
            style = if (strong) {
                MaterialTheme.typography.labelLarge
            } else {
                MaterialTheme.typography.labelSmall
            },
            color = MaterialTheme.colorScheme.onTertiaryContainer,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xs),
        )
    }
}
