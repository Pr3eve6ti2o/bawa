package com.bawa.wallet.ui.screens

import com.bawa.wallet.ui.theme.Spacing
import com.bawa.wallet.ui.theme.SizeTokens

import com.bawa.wallet.ui.HouseField

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.bawa.wallet.R
import androidx.compose.ui.unit.dp
import com.bawa.wallet.chains.ChainDirectory

/**
 * G31 / W4-14 — the chain directory picker inside the B25
 * custom-network form: search the bundled directory, tap a
 * result, and the form's fields are prefilled. Nothing is
 * saved from here — the form's own Add button still runs
 * B25's validation and the live RPC chain-ID check, so a
 * directory entry is a typing shortcut, never a trust
 * decision (see ChainDirectory's provenance note).
 */
/**
 * VA-37: the directory's own overflow count — directory
 * results only, never conflated with the built-in network
 * count. Null when everything found is already shown.
 * SA-01 batch12: the count only; the words live in
 * EN/ES resources (chaindir_more) at the call site.
 */
internal fun directoryMoreCount(totalResults: Int, shown: Int): Int? =
    if (totalResults > shown) totalResults - shown else null

@Composable
fun ChainDirectoryPicker(
    onPick: (ChainDirectory.Entry) -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by remember { mutableStateOf("") }
    // BH-206: no catalogue dump before typing — an empty
    // query showed 8 rows + "+28 more — keep typing".
    val results = remember(query) {
        if (query.isBlank()) emptyList() else ChainDirectory.search(query)
    }
    Column(modifier = modifier.fillMaxWidth().testTag("net-directory")) {
        // VA-37: directory search is its own section, labelled
        // with the directory's true size — separate from the
        // built-in networks list above it in Settings.
        HouseSectionLabel(
            stringResource(
                R.string.chaindir_network_directory,
                ChainDirectory.ENTRIES.size,
            ),
        )
        Spacer(Modifier.height(Spacing.sm))
        HouseSearchField(
            value = query,
            onValueChange = { query = it },
            placeholder = stringResource(R.string.chaindir_search_networks),
            testTag = "net-directory-search",
        )
        Spacer(Modifier.height(Spacing.sm))
        // Wave13: empty/completeness/provenance lines are
        // trust facts, not metadata — full ink bodyMedium,
        // never grey small print (wave12 disclosure rule).
        if (query.isNotBlank() && results.isEmpty()) {
            Text(
                stringResource(R.string.chaindir_no_match),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        // B6 (§34): directory results in one filled group
        // with chain colour discs; search filters visibly.
        if (results.isNotEmpty()) {
        HouseGroupCard(
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                horizontal = Spacing.lg, vertical = Spacing.xs,
            ),
        ) {
        results.take(8).forEachIndexed { index, entry ->
            // Title-only row; tap prefills the form where
            // chain ID + RPC are inspectable before Add.
            HouseRow(
                title = entry.name,
                titleMaxLines = Int.MAX_VALUE, // Wave20: chain identity uncapped
                value = entry.nativeSymbol,
                showDivider = index != minOf(results.size, 8) - 1,
                minHeight = SizeTokens.TouchTarget,
                verticalPadding = Spacing.xs,
                testTag = "net-directory-${entry.chainId}",
                onClick = { onPick(entry) },
                leading = {
                    // D11: name initials on the disc (see
                    // Settings networks) — Abstract/Blast/
                    // Boba no longer all read "ET".
                    TokenIcon(
                        symbol = entry.name,
                        chainId = entry.chainId,
                        contract = null,
                        iconSize = SizeTokens.IconDisc,
                    )
                },
            )
        }
        }
        }
        directoryMoreCount(results.size, minOf(results.size, 8))?.let { more ->
            Text(
                stringResource(R.string.chaindir_more, more),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = Spacing.sm)
                    .testTag("net-directory-more"),
            )
        }
        Spacer(Modifier.height(Spacing.sm))
        HouseDetailsExpander(
            title = stringResource(R.string.chaindir_where_from),
        ) {
            Text(
                stringResource(R.string.chaindir_provenance),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
