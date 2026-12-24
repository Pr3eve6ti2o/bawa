package com.bawa.wallet.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.bawa.wallet.R
import com.bawa.wallet.ui.theme.Spacing
import com.bawa.wallet.ui.theme.asFigures
import com.bawa.wallet.send.ScreenLevel
import java.math.BigInteger

/**
 * G13 (GPT-03 §3, audit S10): the simulation's three states,
 * presented as three states — never masquerading as each
 * other. This wallet's simulation is the local subset
 * (SendService.prepare runs eth_call + a gas estimate against
 * current chain state); the copy says exactly that and never
 * claims a backend balance-change verdict.
 *
 * Reachability today: SendScreen only ever passes [Available] —
 * a predicted failure is stopped inside prepare, before the
 * review exists, and surfaces as the prepare error instead.
 * [Unavailable] and [PredictedFailure] are component states,
 * pinned by tests, for the surfaces that can produce them.
 */
sealed interface SimulationState {
    /**
     * IMPORTEDB6 (A3): the expected balance-change lines for the
     * exact call, computed on-device by SimulationChanges
     * from the intent's own fields. Defaulted empty so every
     * existing construction renders exactly as before; the
     * Other reviews keep passing no lines here; the Send
     * review passes the
     * decoder's lines. Empty = the call could not be
     * decoded exactly, and the card keeps today's behaviour.
     */
    data class Available(
        val gasEstimate: BigInteger,
        val changes: List<String> = emptyList(),
    ) : SimulationState
    data object Unavailable : SimulationState
    data class PredictedFailure(val reason: String) : SimulationState
}

@Composable
fun SimulationCard(state: SimulationState, modifier: Modifier = Modifier) {
    // B5: one group-card species; copy verbatim.
    HouseGroupCard(modifier = modifier.testTag("simulation-card")) {
            HouseSectionLabel(stringResource(R.string.simulation_title))
            androidx.compose.foundation.layout.Spacer(
                Modifier.height(Spacing.sm),
            )
            when (state) {
                is SimulationState.Available -> {
                    Text(
                        stringResource(R.string.simulation_checked_locally),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    // AUD-014: the figure carried here is the
                    // intent's gas LIMIT (estimate + headroom),
                    // not the bare estimate — the row is labelled
                    // as what it is.
                    // Wave6: grouped figure (21,000 not
                    // 21000) like every other money figure.
                    HouseInfoRow(
                        stringResource(R.string.simulation_gas_limit),
                        java.text.NumberFormat.getIntegerInstance()
                            .format(state.gasEstimate),
                    
            /* Wave26: fitted whole */ reflow = true,
)
                    // IMPORTEDB6 (A3): the expected balance changes
                    // for the exact call, below the gas-limit
                    // row. Card copy otherwise byte-identical;
                    // no lines when the call could not be
                    // decoded exactly.
                    if (state.changes.isNotEmpty()) {
                        // Wave13: breathing room — the label
                        // touched the gas-limit row above it.
                        androidx.compose.foundation.layout.Spacer(
                            Modifier.height(Spacing.sm),
                        )
                        Column(
                            modifier = Modifier.testTag("simulation-changes"),
                            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            HouseSectionLabel(stringResource(R.string.simulation_expected_changes))
                            // Wave14: step down at large
                            // font — effective size stays
                            // above normal bodyMedium, and
                            // a long symbol fits whole.
                            val changeStyle = if (
                                androidx.compose.ui.platform
                                    .LocalDensity.current
                                    .fontScale > 1.15f
                            ) {
                                MaterialTheme.typography
                                    .bodySmall.asFigures()
                            } else {
                                MaterialTheme.typography
                                    .bodyMedium.asFigures()
                            }
                            state.changes.forEach { change ->
                                // Wave13: balance-change lines
                                // carry figures — tabular ink
                                // like every money line.
                                // Wave14: figure and symbol are
                                // separate units — a long
                                // symbol stacked whole under
                                // the figure instead of
                                // breaking mid-symbol at
                                // 320dp/font2.0 (wave13
                                // leftover). Semantics keep
                                // the full line.
                                val cut = change.lastIndexOf(' ')
                                if (cut > 0) {
                                    HouseValuePair(
                                        modifier = Modifier.semantics {
                                            contentDescription = change
                                        },
                                        leading = {
                                            Text(
                                                change.substring(0, cut),
                                                style = changeStyle,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                        },
                                        trailing = {
                                            // Wave14: symbol
                                            // measured-fit whole.
                                            HouseFittedToken(
                                                text = change
                                                    .substring(cut + 1),
                                                style = changeStyle,
                                                color = MaterialTheme
                                                    .colorScheme
                                                    .onSurface,
                                            )
                                        },
                                    )
                                } else {
                                    Text(
                                        change,
                                        style = changeStyle,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                    NoteRow(stringResource(R.string.simulation_not_guarantee))
                }
                SimulationState.Unavailable -> {
                    Text(
                        stringResource(R.string.simulation_couldnt_estimate),
                        style = MaterialTheme.typography.bodyMedium,
                        // Wave24: couldn't-estimate explicit full ink.
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    NoteRow(stringResource(R.string.simulation_none_ran))
                }
                is SimulationState.PredictedFailure -> {
                    HouseBanner(
                        text = stringResource(R.string.simulation_likely_fail, state.reason),
                        tone = HouseBannerTone.CAUTION,
                    )
                }
            }
        }
}
