package com.bawa.wallet.ui.screens

import com.bawa.wallet.ui.theme.Spacing
import com.bawa.wallet.ui.theme.SizeTokens

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bawa.wallet.R
import com.bawa.wallet.ui.LicencesPolicy
import com.bawa.wallet.ui.houseSheetPadding

/**
 * UPSTREAM-DATA Batch 1 — the Licences screen (there was
 * none before this batch). Reached from the About block
 * at the foot of Settings → Advanced. Title-only rows:
 * each row is the component's name and nothing else —
 * the licence text itself lives behind a one-tap detail
 * sheet and is never printed as a wall on the list.
 *
 * The texts are loaded from app/src/main/assets/licences/
 * when a sheet opens; a text that cannot be read renders
 * as an honest "could not be read" line, never a
 * plausible-looking substitute.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicencesScreen(
    onBack: () -> Unit,
) {
    var selected by remember { mutableStateOf<LicencesPolicy.Entry?>(null) }
    Column(
        modifier = Modifier.fillMaxSize()
            .padding(horizontal = Spacing.lg)
            .verticalScroll(rememberScrollState())
            .testTag("licences-screen"),
    ) {
        HouseTopBar(
            title = stringResource(R.string.licences_title),
            onBack = onBack,
        )
        Text(
            pluralStringResource(
                R.plurals.licences_subtitle,
                LicencesPolicy.ENTRIES.size,
                LicencesPolicy.ENTRIES.size,
            ),
            // Wave6: count is metadata, not a second heading.
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            // Wave37: count line uncapped explicit.
            maxLines = Int.MAX_VALUE,
        )
        Spacer(Modifier.height(Spacing.md))
        HouseGroupCard(
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                horizontal = Spacing.lg, vertical = Spacing.xs,
            ),
        ) {
            LicencesPolicy.ENTRIES.forEachIndexed { index, entry ->
                // B6 (§35): title-only row, licence as pill.
                // Wave10: at large font title and pill
                // stack — side by side each got half the
                // row and both broke mid-word (capture:
                // "JetBrain/s Mono", "Heroicon/s" 360/2.0).
                // Wave11: stack from font1.15 — at
                // 320/font1.3 the licence pill column was
                // already a narrow multi-line tower.
                val stacked = LocalDensity.current.fontScale > 1.15f
                Row(
                    // Wave37: chevron aligns with the
                    // first title line when stacked tall.
                    verticalAlignment = if (stacked) {
                        Alignment.Top
                    } else {
                        Alignment.CenterVertically
                    },
                    modifier = Modifier.fillMaxWidth()
                        .heightIn(min = SizeTokens.TouchTarget)
                        // Wave31: licence row ripple clipped
                        // to card radius + paired ink.
                        .clip(MaterialTheme.shapes.medium)
                        .clickable(
                            interactionSource = null,
                            indication = androidx.compose.material3.ripple(
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            role = androidx.compose.ui.semantics.Role.Button,
                        ) { selected = entry }
                        .semantics(mergeDescendants = true) {}
                        .testTag(LicencesPolicy.testTagFor(entry))
                        .padding(vertical = Spacing.sm),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            entry.title,
                            style = MaterialTheme.typography.titleMedium,
                            // Wave24: licence title explicit full ink.
                            color = MaterialTheme.colorScheme.onSurface,
                            // Wave18: licence title identity
                            // uncapped, row grows.
                            maxLines = Int.MAX_VALUE,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                        if (stacked) {
                            Spacer(Modifier.height(Spacing.xs))
                            HouseStatusPill(
                                text = entry.licenceName,
                                wrapLabel = true,
                            )
                        }
                    }
                    if (!stacked) {
                        Spacer(Modifier.width(Spacing.md))
                        // Wave6: long licence names (SIL Open
                        // Font License 1.1) wrap inside the
                        // pill instead of squeezing the title.
                        HouseStatusPill(
                            text = entry.licenceName,
                            wrapLabel = true,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    Spacer(Modifier.width(Spacing.xs))
                    androidx.compose.material3.Icon(
                        com.bawa.wallet.ui.icons.AppIcons.ChevronRightOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(SizeTokens.GlyphSmall),
                    )
                }
                if (index != LicencesPolicy.ENTRIES.lastIndex) {
                    androidx.compose.material3.HorizontalDivider(
                // Wave34: divider thickness house hairline.
                thickness = Spacing.hairline,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
            }
        }
        Spacer(Modifier.height(Spacing.xl))
    }
    selected?.let { entry ->
        com.bawa.wallet.ui.HouseSheet(onDismissRequest = { selected = null }) {
            LicenceDetailSheetContent(entry, onClose = { selected = null })
        }
    }
}

/**
 * One entry's detail sheet: licence name, copyright
 * line, the what-was-taken note, then the full licence
 * text as bundled — scrollable, read from assets.
 * Hosted separately from the screen so harness tests
 * can render it with a supplied text.
 */
@Composable
fun LicenceDetailSheetContent(
    entry: LicencesPolicy.Entry,
    text: String? = null,
    modifier: Modifier = Modifier,
    // BH-302: explicit close door, not drag/scrim only.
    onClose: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    var loaded by remember(entry) { mutableStateOf(text) }
    // The screen's own path loads from assets; a
    // harness-supplied text wins and skips the read.
    LaunchedEffect(entry) {
        if (loaded == null) {
            loaded = runCatching {
                context.assets.open("licences/${entry.assetFile}")
                    .bufferedReader().use { it.readText() }
            }.getOrNull()
        }
    }
    Column(
        // BH-302: cap the sheet content height so the
        // unbounded licence prose scrolls inside a bounded
        // viewport instead of measuring past the sheet.
        modifier = modifier.fillMaxWidth().fillMaxHeight(0.85f)
            .houseSheetPadding()
            .verticalScroll(rememberScrollState())
            .testTag("licences-detail"),
    ) {
        if (onClose != null) {
            HouseTextButton(
                label = stringResource(R.string.browser_close),
                testTag = "licences-detail-close",
                edgeAligned = true,
                onClick = onClose,
            )
        }
        HouseSheetTitle(
            entry.title,
            modifier = Modifier.testTag("licences-detail-title"),
        )
        Spacer(Modifier.height(Spacing.sm))
        HouseStatusPill(text = entry.licenceName, wrapLabel = true)
        entry.copyright?.let {
            Spacer(Modifier.height(Spacing.xs))
            // Wave37: copyright line uncapped explicit.
            Text(it, color = MaterialTheme.colorScheme.onSurface, /* Wave25 explicit full ink */ style = MaterialTheme.typography.bodyMedium, maxLines = Int.MAX_VALUE)
        }
        Spacer(Modifier.height(Spacing.sm))
        // Wave14: what-was-taken note full ink.
        Text(
            entry.note,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            // Wave37: note uncapped explicit.
            maxLines = Int.MAX_VALUE,
        )
        Spacer(Modifier.height(Spacing.lg))
        Text(
            loaded ?: stringResource(R.string.licences_text_unreadable),
            // Wave16: licence detail body strength full ink.
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            // Wave37: licence body uncapped explicit.
            maxLines = Int.MAX_VALUE,
            modifier = Modifier.testTag("licences-detail-text"),
        )
        Spacer(Modifier.height(Spacing.lg))
    }
}
