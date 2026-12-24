package com.bawa.wallet.ui.screens

import com.bawa.wallet.ui.theme.Spacing
import com.bawa.wallet.ui.theme.asMono

import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.res.stringResource
import com.bawa.wallet.R
import com.bawa.wallet.send.Poisoning
import com.bawa.wallet.send.ScreenLevel
import com.bawa.wallet.ui.AddressFormat

/**
 * G14 (GPT-03 §5): the both-ends lookalike takeover and the
 * one-end inline banner. The comparison is chunk-aligned
 * (AddressFormat's 4-character chunks, five per line): chunks
 * that differ are bold + underlined + error colour; the
 * matching end chunks are primary. The full strings are always
 * present — the comparison never truncates.
 *
 * The takeover's acknowledgement lives in this composable's
 * own state and in the SendStage it was reached from: any
 * later edit returns the flow to the form, the stage is gone,
 * and the acknowledgement with it — it cannot be carried to a
 * different draft.
 */
@Composable
fun AddressComparison(
    expected: String,
    entered: String,
    modifier: Modifier = Modifier,
) {
    val expectedChunks = AddressFormat.chunks(expected)
    val enteredChunks = AddressFormat.chunks(entered)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        HouseSectionLabel(stringResource(R.string.poisoning_expected))
        ComparisonText(expectedChunks, enteredChunks, testTag = "poisoning-expected")
        HouseSectionLabel(stringResource(R.string.poisoning_entered))
        ComparisonText(enteredChunks, expectedChunks, testTag = "poisoning-entered")
    }
}

@Composable
private fun ComparisonText(
    chunks: List<String>,
    other: List<String>,
    testTag: String,
) {
    val primary = MaterialTheme.colorScheme.primary
    val error = MaterialTheme.colorScheme.error
    val lastIndex = chunks.lastIndex
    val annotated = buildAnnotatedString {
        chunks.forEachIndexed { index, chunk ->
            val differs = other.getOrNull(index) != chunk
            val isEnd = index == 0 || index == lastIndex
            when {
                differs -> withStyle(
                    SpanStyle(
                        color = error,
                        fontWeight = FontWeight.Bold,
                        textDecoration = TextDecoration.Underline,
                    ),
                ) { append(chunk) }
                isEnd -> withStyle(SpanStyle(color = primary, fontWeight = FontWeight.Bold)) {
                    append(chunk)
                }
                else -> append(chunk)
            }
            if (index != lastIndex) {
                append(if ((index + 1) % AddressFormat.CHUNKS_PER_LINE == 0) "\n" else " ")
            }
        }
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Text(
            annotated,
            style = MaterialTheme.typography.bodyMedium.asMono(),
            // Wave24: address base chunks explicit full
            // ink; span verdict colours still override.
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag(testTag),
            // Wave44: poisoning address identity uncapped.
            maxLines = Int.MAX_VALUE,
        )
    }
}

/**
 * The both-ends takeover: no review, no sign path until the
 * user either edits the address or acknowledges this exact
 * entered address and continues with it. The reference is
 * never auto-substituted.
 */
@Composable
fun PoisoningTakeoverContent(
    match: Poisoning.Match,
    busy: Boolean = false,
    onEdit: () -> Unit,
    onContinue: () -> Unit,
) {
    var ack by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Text(
            stringResource(R.string.poisoning_similar_not_same),
            style = MaterialTheme.typography.headlineSmall,
            // Wave24: takeover headline explicit full ink.
            color = MaterialTheme.colorScheme.onSurface,
            // Wave7: the takeover title is a heading.
            modifier = Modifier.semantics { heading() },
            // Wave44: poisoning headline safety uncapped.
            maxLines = Int.MAX_VALUE,
        )
        Text(
            stringResource(R.string.poisoning_body),
            style = MaterialTheme.typography.bodyMedium,
            // Wave24: takeover body explicit full ink.
            color = MaterialTheme.colorScheme.onSurface,
            // Wave44: poisoning body safety uncapped.
            maxLines = Int.MAX_VALUE,
        )
        AddressComparison(expected = match.reference, entered = match.entered)
        HousePrimaryButton(
            label = stringResource(R.string.poisoning_edit_address),
            testTag = "poisoning-edit",
            onClick = onEdit,
        )
        HouseAckRow(
            text = stringResource(R.string.poisoning_ack),
            checked = ack,
            onCheckedChange = { ack = it },
            testTag = "poisoning-ack",
        )
        HouseSecondaryButton(
            label = if (busy) stringResource(R.string.poisoning_preparing) else stringResource(R.string.poisoning_continue_entered),
            blockerLabel = stringResource(R.string.poisoning_tick_to_continue),
            enabled = ack && !busy,
            modifier = Modifier.fillMaxWidth(),
            testTag = "poisoning-continue",
            onClick = onContinue,
        )
    }
}

/**
 * The one-end case, on the form: a non-blocking callout plus a
 * Compare expander showing the same chunk-aligned comparison
 * inline. Never auto-substitutes the reference.
 */
@Composable
fun PoisoningOneEndBanner(
    match: Poisoning.Match,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    // SA-01: hoisted — semantics lambda is not composable.
    val expandedLabel = stringResource(R.string.poisoning_expanded)
    val collapsedLabel = stringResource(R.string.poisoning_collapsed)
    Column(
        modifier = modifier.fillMaxWidth().testTag("poisoning-one-end"),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        WarningCallout(stringResource(R.string.poisoning_part_familiar), ScreenLevel.CAUTION)
        Text(
            stringResource(R.string.poisoning_full_different),
            style = MaterialTheme.typography.bodyMedium,
            // Wave23: safety line explicit full ink.
            color = MaterialTheme.colorScheme.onSurface,
            // Wave44: poisoning full-different safety uncapped.
            maxLines = Int.MAX_VALUE,
        )
        Text(
            if (expanded) stringResource(R.string.poisoning_hide_comparison) else stringResource(R.string.poisoning_compare_addresses),
            // Wave23: compare expander bodyMedium.
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
            // DEEP-FIX (DL-252): the expander announces as a
            // button, not plain text.
            // D5 a11y: 48dp floor + expanded state spoken.
            modifier = Modifier
                // Wave7: centre the label in its 48dp target
                // (it sat at the top with dead space below).
                .heightIn(min = com.bawa.wallet.ui.theme.SizeTokens.TouchTarget)
                .padding(vertical = Spacing.sm)
                // Wave31: compare expander ripple clipped
                // to control radius + paired primary ink.
                .clip(MaterialTheme.shapes.small)
                .clickable(
                    interactionSource = null,
                    indication = androidx.compose.material3.ripple(
                        color = MaterialTheme.colorScheme.primary,
                    ),
                    role = androidx.compose.ui.semantics.Role.Button,
                ) { expanded = !expanded }
                .semantics(mergeDescendants = true) {
                    stateDescription = if (expanded) expandedLabel else collapsedLabel
                }
                .testTag("poisoning-compare-toggle"),
            // Wave44: poisoning compare safety uncapped.
            maxLines = Int.MAX_VALUE,
        )
        if (expanded) {
            AddressComparison(expected = match.reference, entered = match.entered)
        }
        Spacer(Modifier.height(Spacing.xs))
    }
}
