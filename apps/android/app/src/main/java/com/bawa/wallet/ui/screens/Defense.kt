package com.bawa.wallet.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.PriorityHigh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.bawa.wallet.send.DefenseSettings
import com.bawa.wallet.ui.DefensePolicy
import com.bawa.wallet.ui.WalletViewModel
import com.bawa.wallet.ui.icons.AppIcons
import com.bawa.wallet.ui.theme.asHeading
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * G5 — the Defense System report (gap audit D14). Until now the
 * Defense System was three toggles in Settings and one line on
 * the send review: the rigour was real and invisible. This
 * screen is the merchandise, honestly: every check, its state,
 * and its last result where one is recorded — and the words
 * "no stored result" where none is. The toggles themselves
 * stay in Settings; this is the report surface, reached from
 * Settings and linked from the send review's defense line.
 *
 * VU7 — the declutter pass: each row is now a title, a status
 * chip and a one-line summary. The full explanation — the
 * exact G5 wording, including the recorded screen result with
 * its flags — lives in the row's detail sheet, one tap away
 * (DefenseDetailSheetContent). Nothing was reworded or
 * dropped; the paragraphs moved behind the rows they describe.
 *
 * DU-7 — the plain-language pass (§5.8): the rows carry the
 * glossary's plain titles (the technical names live in the
 * detail sheets), group under "Before you sign" / "Records",
 * and render in the unified row grammar (icon disc · title ·
 * summary · chip · hairline) — the conversion deferred from
 * DU-0. The detail texts are byte-identical to G5's.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DefenseScreen(
    vm: WalletViewModel,
    onBack: () -> Unit,
    onApprovals: () -> Unit = {},
) {
    val prefs = vm.services().prefs
    val lastScreen = prefs.getLong(DefenseSettings.KEY_LAST_SCREEN_AT, 0L).takeIf { it > 0 }?.let { at ->
        DefensePolicy.LastScreen(
            level = prefs.getString(DefenseSettings.KEY_LAST_SCREEN_LEVEL, "") ?: "",
            flags = prefs.getString(DefenseSettings.KEY_LAST_SCREEN_FLAGS, "") ?: "",
            failure = prefs.getString(DefenseSettings.KEY_LAST_SCREEN_FAILURE, "") ?: "",
            timeText = SimpleDateFormat("HH:mm", Locale.US).format(Date(at)),
        )
    }
    val rows = DefensePolicy.rows(
        screeningOn = prefs.getBoolean(DefenseSettings.KEY_SCREENING, true),
        calldataOn = prefs.getBoolean(DefenseSettings.KEY_CALLDATA, true),
        relationshipOn = prefs.getBoolean(DefenseSettings.KEY_RELATIONSHIP, true),
        ceilingPct = prefs.getInt(
            DefenseSettings.KEY_IMPACT_CEILING,
            DefenseSettings.DEFAULT_IMPACT_CEILING,
        ),
        gateSend = prefs.getBoolean(DefenseSettings.KEY_GATE_SEND, false),
        gateSwap = prefs.getBoolean(DefenseSettings.KEY_GATE_SWAP, false),
        gateReveal = prefs.getBoolean(DefenseSettings.KEY_GATE_REVEAL, false),
        lastScreen = lastScreen,
        allowlistOn = prefs.getBoolean(DefenseSettings.KEY_ALLOWLIST, false),
    )
    var selectedRow by remember { mutableStateOf<DefensePolicy.Row?>(null) }
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp)
            .verticalScroll(rememberScrollState())
            .testTag("defense-screen"),
    ) {
        TextButton(onClick = onBack) { Text("← Back") }
        Text("Defense System", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        // BF2: the header is one line. The second sentence's
        // fact — an off check does not run — is carried by
        // every off row's own chip and by its detail sheet's
        // verbatim "Off — …" text, one tap away.
        Text(
            "What runs before you sign.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        DefenseReportContent(rows, onRowClick = { selectedRow = it })
        Spacer(Modifier.height(16.dp))
        OutlinedButton(
            onClick = onApprovals,
            modifier = Modifier.fillMaxWidth().height(52.dp).testTag("defense-approvals"),
        ) { Text("Open Token approvals") }
        Spacer(Modifier.height(8.dp))
        Text(
            "Switches for these checks live in Settings → Defense System.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    selectedRow?.let { row ->
        ModalBottomSheet(
            onDismissRequest = { selectedRow = null },
            // G6: sheets sit on surface3, like every other sheet.
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            DefenseDetailSheetContent(row)
        }
    }
}

/** VU7: a policy tone as the shared chip's tone. */
private fun DefensePolicy.Tone.toChipTone(): ChipTone = when (this) {
    DefensePolicy.Tone.ON -> ChipTone.OK
    DefensePolicy.Tone.OFF -> ChipTone.FAILED
    DefensePolicy.Tone.NEUTRAL -> ChipTone.NEUTRAL
}

/**
 * DU-7: one check's leading icon, keyed by its technical
 * name (the stable identifier — the plain titles are the
 * renameable layer). Every icon is from the set the app
 * already ships (§5.8: the list scans by shape).
 */
private fun DefensePolicy.Row.icon(): ImageVector = when (technicalName) {
    "Token & recipient screening" -> AppIcons.ShieldCheck // MK-3 icon set
    // MK-4: three more rows take the MK-3 set's glyphs, so one
    // concept wears one glyph app-wide (swap = the set's Swap,
    // history = the set's Clock, the allowlist = the set's
    // Users, the same glyph the Contacts rows wear). The two
    // rows with no counterpart in the set keep their Material
    // glyphs (no money or alert glyph exists in the set).
    "Calldata verification" -> AppIcons.SwapOutline
    "Recipient history" -> AppIcons.Clock
    "Price-impact ceiling" -> Icons.Filled.AttachMoney
    "First-use safety gates" -> Icons.Filled.PriorityHigh
    "Token approvals" -> AppIcons.CheckBadge // MK-3 icon set
    else -> AppIcons.Users // Address allowlist
}

/**
 * The report rows, extracted so the exact composition is
 * capture-testable. VU7: title + status chip + one-line
 * summary per row; tapping a row reports it to [onRowClick]
 * (the screen opens the detail sheet).
 *
 * DU-7: the rows render grouped (§5.8) in the unified row
 * grammar — icon disc · title · summary · chip · hairline.
 * Group order is the spec's (before-you-sign first); within
 * a group the policy's own order stands. The defense-row-N
 * tags follow the RENDER order (the allowlist row renders
 * with the before-you-sign checks it belongs with, so the
 * records rows take the last indices).
 *
 * BF2: the summary leaves the row — the grammar is now
 * icon disc · title · chip · hairline. The summary renders
 * in the row's detail sheet, above the verbatim detail
 * text. What each row reports is unchanged.
 */
@Composable
fun DefenseReportContent(
    rows: List<DefensePolicy.Row>,
    onRowClick: (DefensePolicy.Row) -> Unit = {},
) {
    val groups = listOf(
        "Before you sign" to DefensePolicy.Group.BEFORE_YOU_SIGN,
        "Records" to DefensePolicy.Group.RECORDS,
    )
    var renderIndex = 0
    Column {
        groups.forEachIndexed { groupIndex, (label, group) ->
            if (groupIndex > 0) {
                Spacer(Modifier.height(24.dp))
            }
            SectionLabel(label)
            rows.filter { it.group == group }.forEach { row ->
                val index = renderIndex++
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .clickable { onRowClick(row) }
                        .testTag("defense-row-$index"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier.size(40.dp).clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                row.icon(),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        // BF2: the row is icon + title + chip —
                        // no summary sentence on the surface.
                        // The summary joined the detail sheet
                        // (DefenseDetailSheetContent), where
                        // the verbatim detailText already lives.
                        // QA-022 closure (authorised unfreeze,
                        // 8 Dec 2026): the row's title is a
                        // heading (a name, never a figure) — the
                        // heading role drops the title scale's
                        // tnum so the First-time warnings row
                        // keeps the font's own hyphen instead of the
                        // tabular substitute (see Theme.asHeading).
                        Text(
                            row.title,
                            style = MaterialTheme.typography.titleMedium.asHeading(),
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        StatusChip(text = row.chipText, tone = row.tone.toChipTone())
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

/**
 * VU7: one check's full explanation — the G5 detail text,
 * verbatim — with its title and status chip. Extracted so the
 * exact wording is fixture-testable (the DataDetailsContent
 * precedent).
 *
 * DU-7: under the plain title, the sheet names the check by
 * its technical name (the glossary's right column) when the
 * two differ; the detail text itself is byte-identical.
 */
@Composable
fun DefenseDetailSheetContent(row: DefensePolicy.Row) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)
            .padding(bottom = 32.dp)
            .testTag("defense-detail-sheet"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // QA-022 extension (authorised unfreeze,
        // 8 Dec 2026): the sheet title is the same
        // heading as the row title — the heading role
        // drops the title scale's tnum so the sheet
        // keeps the font's own hyphen too (see
        // Theme.asHeading).
        Text(row.title, style = MaterialTheme.typography.titleLarge.asHeading())
        if (row.technicalName != row.title) {
            Text(
                row.technicalName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row {
            StatusChip(text = row.chipText, tone = row.tone.toChipTone())
        }
        // BF2: the row's one-line summary lives here now,
        // above the verbatim detail text — rendered only
        // where it says more than the chip already does
        // (an off allowlist row's summary IS its chip word).
        if (row.summaryText != row.chipText) {
            Text(
                row.summaryText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            row.detailText,
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(8.dp))
    }
}
