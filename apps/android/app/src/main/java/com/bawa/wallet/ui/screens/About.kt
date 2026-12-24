package com.bawa.wallet.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.bawa.wallet.R
import com.bawa.wallet.ui.AboutPolicy
import com.bawa.wallet.ui.LicencesPolicy
import com.bawa.wallet.ui.icons.AppIcons
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.Spacing

/**
 * About, reached from More — the reference anatomy Bawa
 * pointed at (16 Dec 2026, retest10h CORRECTION-PLAN §3):
 * plain page ground, a small "About" heading aligned with
 * the text column, and rows of plain left icon (no disc, no
 * card), bold title, muted subtitle below, generous spacing,
 * no dividers and no chevrons. The title/subtitle shape is
 * scoped to this screen; title-only still governs ordinary
 * menus elsewhere.
 *
 * Rows are real only (AboutPolicy.screenEntries carries the
 * words, the order and the honesty rule): app/version and
 * package name read from the installed package, what the
 * wallet is, and the two rows that navigate to surfaces that
 * already exist (Security & Privacy Policy, License). No
 * Discord, no Telegram, no Translators, no Source code, no
 * invented links. Theme tokens only, so Light/Dark/Night all
 * resolve through MaterialTheme.
 */
@Composable
fun AboutScreen(
    onBack: () -> Unit,
    onSecurity: () -> Unit,
    onLicences: () -> Unit,
) {
    val context = LocalContext.current
    val facts = remember {
        val info = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0)
        }.getOrNull()
        AboutPolicy.Facts(
            versionName = info?.versionName,
            versionCode = info?.let {
                androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(it)
            },
            packageName = context.packageName,
            debuggable = (context.applicationInfo.flags and
                android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0,
        )
    }
    val entries = AboutPolicy.screenEntries(
        facts = facts,
        licenceCount = LicencesPolicy.ENTRIES.size,
    )
    Column(
        modifier = Modifier.fillMaxSize()
            .padding(horizontal = SizeTokens.PageMargin)
            .verticalScroll(rememberScrollState())
            .testTag("about-screen"),
    ) {
        // Small heading in the text column, back in the icon
        // column — the reference heading sits above the row
        // titles, not over the icons.
        Row(
            // Wave37: back glyph aligns with the first
            // heading line when it wraps at large font.
            verticalAlignment = if (
                LocalDensity.current.fontScale > 1.15f
            ) Alignment.Top else Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
                .heightIn(min = SizeTokens.TouchTarget),
        ) {
            Box(
                modifier = Modifier.width(IconColumnWidth)
                    .heightIn(min = SizeTokens.TouchTarget)
                    // Wave31: back ripple clipped to
                    // control radius + paired ink.
                    .clip(MaterialTheme.shapes.small)
                    .clickable(
                        interactionSource = null,
                        indication = androidx.compose.material3.ripple(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        role = Role.Button,
                    ) { onBack() }
                    .semantics(mergeDescendants = true) {},
                contentAlignment = Alignment.CenterStart,
            ) {
                Icon(
                    AppIcons.ChevronLeftOutline,
                    contentDescription = stringResource(R.string.about_back),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(SizeTokens.IconGlyph),
                )
            }
            // VA-28: heading outranks the (VA-08-shrunk)
            // rows — titleLarge onSurface, not muted small.
            Text(
                stringResource(R.string.settings_about),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                // Wave8: heading takes the remaining width
                // and wraps inside the row at font 2.0.
                maxLines = Int.MAX_VALUE,
                modifier = Modifier.weight(1f)
                    .semantics { heading() },
            )
        }
        Spacer(Modifier.height(Spacing.sm))
        // Wave10: at large font the icon column narrows
        // so the text column keeps the package name and
        // version whole (capture: "com.bawa.wall/et",
        // "(58)" orphan at 320dp/font2.0).
        val iconColumn = if (LocalDensity.current.fontScale > 1.3f) {
            SizeTokens.IconGlyph + Spacing.sm
        } else {
            IconColumnWidth
        }
        entries.forEach { entry ->
            AboutRow(
                entry = entry,
                iconColumn = iconColumn,
                onClick = when (entry.id) {
                    "security" -> onSecurity
                    "licences" -> onLicences
                    else -> null
                },
            )
        }
        // End-of-scroll clearance above the bottom nav,
        // the same tail the other overlay screens carry.
        Spacer(Modifier.height(Spacing.xl))
    }
}

/** Icon column: the plain glyph plus the offset that puts
 *  every title/subtitle on one text column, as in the
 *  reference. */
private val IconColumnWidth = SizeTokens.TouchTarget + Spacing.sm

/**
 * One reference row: plain icon, bold title, muted subtitle.
 * Title and subtitle wrap and the row grows, so large fonts
 * never clip. Navigating rows are one merged button of at
 * least the touch-target floor; fact rows are not clickable
 * and carry no chevron.
 */
@Composable
private fun AboutRow(
    entry: AboutPolicy.Entry,
    iconColumn: androidx.compose.ui.unit.Dp,
    onClick: (() -> Unit)?,
) {
    var row = Modifier.fillMaxWidth()
        .heightIn(min = SizeTokens.TouchTarget)
        .testTag("about-${entry.id}")
    if (onClick != null) {
        // Wave31: About row ripple clipped to card
        // radius + paired onSurface ink.
        row = row.clip(MaterialTheme.shapes.medium)
            .clickable(
                interactionSource = null,
                indication = androidx.compose.material3.ripple(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                role = Role.Button,
            ) { onClick() }
            .semantics(mergeDescendants = true) {}
    }
    Row(
        // Wave8: icon aligns with the title line, not the
        // centre of a wrapped subtitle at large fonts.
        verticalAlignment = Alignment.Top,
        // Anatomy package (VH-407): About species 74 —
        // vpad md (was lg, 82dp rows); reference anatomy
        // (icon+title+subtitle) kept, padding normalised.
        modifier = row.padding(vertical = Spacing.md),
    ) {
        Box(modifier = Modifier.width(iconColumn)) {
            Icon(
                iconFor(entry.id),
                contentDescription = null,
                // Wave14: row icon ink, not grey.
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(SizeTokens.IconGlyph),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                entry.title,
                // VA-08: title one step down (17sp Bold).
                style = MaterialTheme.typography.titleMedium
                    .copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                // Wave37: row title identity uncapped.
                maxLines = Int.MAX_VALUE,
            )
            Spacer(Modifier.height(Spacing.xs))
            // Wave14: subtitle is the About content
            // itself (reference icon+title+subtitle),
            // body strength full ink.
            Text(
                entry.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                // Wave37: subtitle content uncapped.
                maxLines = Int.MAX_VALUE,
            )
        }
    }
}

/** One plain icon per entry, from the one icon set. */
private fun iconFor(id: String): ImageVector = when (id) {
    // Box-and-arrow, the reference's package glyph shape.
    "package" -> AppIcons.ShareOutline
    "custody" -> AppIcons.Key
    "security" -> AppIcons.ShieldCheck
    // Rosette/badge, the reference's License glyph shape.
    "licences" -> AppIcons.CheckBadge
    else -> AppIcons.WalletOutline
}
