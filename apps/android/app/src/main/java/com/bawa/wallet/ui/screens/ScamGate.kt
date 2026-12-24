package com.bawa.wallet.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.bawa.wallet.R
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.Spacing

/**
 * First-use scam gate (B17). This is the pattern Edge actually ships
 * (verified in their code, deep research 1 Dec 2026): a non-branching,
 * cannot-dismiss sheet shown ONCE before the first send / swap /
 * phrase reveal — Edge's branching "did anyone help you" modal exists
 * in their repo but is dead code, never invoked. There is deliberately
 * no skip or back affordance here: the only way past is reading the
 * three points and ticking the agreement box.
 *
 * B19: the gate is self-contained — it paints its own themed surface
 * and sets its own content colours, so it is legible wherever it is
 * composed, not only inside a host that provides a Surface.
 */
@Composable
fun ScamGateContent(surface: String, onConfirm: () -> Unit) {
    var agreed by remember { mutableStateOf(false) }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        // Wave29: safety gate surface content ink explicit.
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.large,
        tonalElevation = Spacing.hairline * 2,
    ) {
        Column(modifier = Modifier.padding(Spacing.xl)) {
            Text(
                // SA-01 (B7-05): surface is the internal gate
                // key; each known gate has its own heading so
                // ES grammar is right, EN verbatim.
                when (surface) {
                    "send" -> stringResource(R.string.scam_gate_before_first_send)
                    "swap" -> stringResource(R.string.scam_gate_before_first_swap)
                    "reveal" -> stringResource(R.string.scam_gate_before_first_reveal)
                    else -> stringResource(R.string.scam_gate_before_first, surface)
                },
// Wave25: explicit full ink.
                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() }, // D5
            )
            Spacer(Modifier.height(Spacing.lg))
            GateBullet(stringResource(R.string.scam_gate_bullet_never_advice))
            Spacer(Modifier.height(Spacing.md))
            GateBullet(stringResource(R.string.scam_gate_bullet_irreversible))
            Spacer(Modifier.height(Spacing.md))
            GateBullet(stringResource(R.string.scam_gate_bullet_do_not_send))
            Spacer(Modifier.height(Spacing.xl))
            // D5 a11y: one toggleable ack node (HouseAckRow).
            HouseAckRow(
                text = stringResource(R.string.scam_gate_ack_terms),
                checked = agreed,
                onCheckedChange = { agreed = it },
                testTag = "scam-gate-checkbox",
                textStyle = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.height(Spacing.lg))
            // R1 (gap #5): readable disabled + blocker label;
            // gate copy and the tick requirement are unchanged.
            HousePrimaryButton(
                label = stringResource(R.string.scam_gate_confirm_finish),
                blockerLabel = stringResource(R.string.scam_gate_tick_to_continue),
                enabled = agreed,
                modifier = Modifier.heightIn(min = SizeTokens.GateButtonHeight), // B7-06 Wave36 token
                testTag = "scam-gate-confirm",
                onClick = onConfirm,
            )
        }
    }
}

@Composable
private fun GateBullet(text: String) {
    // Wave6: bullet offset scales with fontScale so it
    // stays on the first line's optical centre at
    // font 1.3-2.0 (fixed 8dp sank above the text).
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    // Wave41: gate bullet align first line, never centred.
    Row(verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .padding(top = Spacing.sm * fontScale.coerceIn(1f, 2f))
                .size(Spacing.sm - Spacing.xs / 2)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
        )
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            // Wave24: gate bullet explicit full ink.
            color = MaterialTheme.colorScheme.onSurface,
            // Wave36: bullet words wrap in the width
            // left of the dot, never squeeze it.
            modifier = Modifier.weight(1f)
                .padding(start = Spacing.md),
            // Wave41: gate bullet safety disclosure uncapped.
            maxLines = Int.MAX_VALUE,
        )
    }
}
