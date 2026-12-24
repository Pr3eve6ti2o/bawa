package com.bawa.wallet.ui.screens

import com.bawa.wallet.ui.theme.Spacing

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.bawa.wallet.R
import com.bawa.wallet.send.AllowlistPolicy

/**
 * W2C2 — the allowlist gate block (design §6, wording
 * verbatim), shared by the surfaces the mode gates: the send
 * review, batch-send legs and NFT transfers. It is an
 * acknowledgement gate in the B17 pattern — the confirm
 * control stays disarmed until the user either ticks the
 * acknowledgement (per-send, never per-address) or adds the
 * address to contacts, the only durable trust act. Nothing
 * here replaces, suppresses or re-orders any other gate: the
 * block joins the review's arm-condition conjunction and
 * leaves every other block exactly as it was.
 */
@Composable
fun AllowlistGateBlock(
    verdict: AllowlistPolicy.Verdict,
    chainName: String,
    enteredName: String?,
    ack: Boolean,
    onAck: (Boolean) -> Unit,
    onAddToContacts: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().testTag("allowlist-gate")) {
        Text(
            stringResource(R.string.allowlist_first_payment),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            // Wave44: allowlist first-payment safety uncapped.
            maxLines = Int.MAX_VALUE,
        )
        Spacer(Modifier.height(Spacing.xs))
        Text(
            when (verdict) {
                // §5.3: a failed read asserts nothing specific.
                AllowlistPolicy.Verdict.UNCHECKED ->
                    stringResource(R.string.allowlist_unchecked)
                else ->
                    stringResource(R.string.allowlist_first_on_chain, chainName)
            },
            style = MaterialTheme.typography.bodyMedium,
            // Wave24: gate verdict explicit full ink.
            color = MaterialTheme.colorScheme.onSurface,
            // Wave44: allowlist verdict safety uncapped.
            maxLines = Int.MAX_VALUE,
        )
        if (enteredName != null) {
            Spacer(Modifier.height(Spacing.sm))
            Text(
                stringResource(R.string.allowlist_entered_name, enteredName),
                style = MaterialTheme.typography.bodyMedium,
                // Wave24: entered-name safety explicit full ink.
                color = MaterialTheme.colorScheme.onSurface,
                // Wave44: allowlist entered-name safety uncapped.
                maxLines = Int.MAX_VALUE,
            )
        }
        Spacer(Modifier.height(Spacing.sm))
        // D5 a11y: HouseAckRow (supersedes DL-248 merge:
        // toggleable role + state + label, one node).
        HouseAckRow(
            text = stringResource(R.string.allowlist_ack),
            checked = ack,
            onCheckedChange = onAck,
            testTag = "allowlist-ack",
        )
        HouseSecondaryButton(
            label = stringResource(R.string.allowlist_add_to_contacts),
            modifier = Modifier.fillMaxWidth(),
            testTag = "allowlist-add-contact",
            onClick = onAddToContacts,
        )
    }
}
