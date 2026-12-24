package com.bawa.wallet.ui.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.bawa.wallet.send.ScreenLevel

/**
 * G13 (GPT-03 §3): the risk ladder's presentation components —
 * the one vocabulary every warning surface uses, classified by
 * [com.bawa.wallet.send.RiskLadder].
 */

/**
 * The ladder's WARNING rung (and, in DANGER styling, a gated
 * warning): a callout naming the subject and the rule that
 * fired. Visually this is the shipped [WarningBanner] — the
 * ladder names the standard, it does not restyle it.
 */
@Composable
fun WarningCallout(text: String, level: ScreenLevel, modifier: Modifier = Modifier) {
    HouseBanner(
        text = text,
        modifier = modifier,
        tone = when (level) {
            ScreenLevel.DANGER -> HouseBannerTone.DANGER
            ScreenLevel.CAUTION -> HouseBannerTone.CAUTION
            else -> HouseBannerTone.NEUTRAL
        },
    )
}

/**
 * S6-2: the device-trust signing banner — the WARN / BLOCK
 * line DeviceTrustPolicy.signingBannerText produces, in the
 * ladder's WARNING styling (DANGER when signing is blocked).
 * Rendered by the review surfaces only when the policy
 * returns a non-null text; an OK verdict renders nothing and
 * the review composition is unchanged.
 */
@Composable
fun DeviceTrustBanner(text: String, blocked: Boolean, modifier: Modifier = Modifier) {
    WarningCallout(
        text = text,
        level = if (blocked) ScreenLevel.DANGER else ScreenLevel.CAUTION,
        modifier = modifier,
    )
}

/** The ladder's NOTE rung: a muted inline row beside the
 *  detail it qualifies. No friction, no banner weight. */
@Composable
fun NoteRow(text: String, modifier: Modifier = Modifier) {
    // Wave7: a safety note is a disclosure, not metadata —
    // body strength in full ink (the StepUp species), never
    // the muted small print signing screens must not hide in.
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
    )
}

