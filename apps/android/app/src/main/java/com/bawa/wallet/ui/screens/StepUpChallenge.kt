package com.bawa.wallet.ui.screens
// Wave15: money/trust/identity/completeness full ink bodyMedium.

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.bawa.wallet.R
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.bawa.wallet.ui.theme.Spacing
import com.bawa.wallet.ui.StepUpPolicy
import com.bawa.wallet.ui.HouseField
import com.bawa.wallet.ui.WalletViewModel
import com.bawa.wallet.ui.dialogMotion
import com.bawa.wallet.ui.rememberDialogExitState
import javax.crypto.Cipher

/**
 * PR-8 (pipeline plan 7.11): the step-up challenge. Raised
 * by the signing funnel (WalletViewModel.requireStepUp)
 * when a signing is above the user's step-up threshold and
 * no fresh grant exists; rendered at AppRoot level, over
 * whichever review raised it, so no signing screen's own
 * composition changes. Two legs, both required before the
 * grant exists:
 *
 * - the wallet password, verified non-destructively
 *   (Vault.verifyPassword — the reveal flow's own check);
 * - biometric, only when this vault has a biometric device
 *   key enrolled, proven the shipped way: a BiometricPrompt
 *   authenticated CryptoObject cipher comes back from
 *   MainActivity's prompt (the cipher itself is discarded —
 *   the authenticated callback is the proof, never a bare
 *   boolean).
 *
 * Dismissing or cancelling abandons the challenge; the
 * signing stays refused. The password field is a plain
 * remember (never saved state — the UI2-11 credential
 * discipline) and is cleared on every verify attempt.
 */
@Composable
fun StepUpChallengeDialog(
    vm: WalletViewModel,
    onRequestBiometricCipher: (onCipher: (Cipher?) -> Unit) -> Unit,
) {
    val challenge by vm.stepUpChallenge.collectAsState()
    val state = challenge ?: return

    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val exit = rememberDialogExitState()
    // SA-01 batch12: hoisted — the biometric callback
    // is not composable.
    val fingerprintIncomplete =
        stringResource(R.string.stepup_fingerprint_incomplete)
    HouseDialog(
        onDismissRequest = { exit.requestExit { vm.cancelStepUp() } },
        // DS-2: the house dialog entrance — container motion
        // only; the challenge's legs, copy and refusal
        // behaviour are PR-8's and stand exactly as shipped.
        modifier = Modifier.dialogMotion(exit),
        title = StepUpPolicy.DIALOG_TITLE,
        text = {
            Column {
                Text(
                    StepUpPolicy.DIALOG_LINE,
// Wave25: explicit full ink.
                    color = MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.bodyMedium,
                    // Wave43: step-up safety line uncapped.
                    maxLines = Int.MAX_VALUE,
                )
                if (!state.biometricRequired) {
                    Spacer(Modifier.height(Spacing.sm))
                    Text(
                        StepUpPolicy.DIALOG_PASSWORD_ONLY_LINE,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        // Wave43: password-only safety uncapped.
                        maxLines = Int.MAX_VALUE,
                    )
                }
                Spacer(Modifier.height(Spacing.md))
                if (state.passwordDone) {
                    Text(
                        stringResource(R.string.stepup_password_confirmed),
                        // Wave6: confirmed state reads at body
                        // strength, not metadata size.
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        // Wave43: password confirmed uncapped.
                        maxLines = Int.MAX_VALUE,
                    )
                } else {
                    HouseField(
                        value = password,
                        onValueChange = { password = it },
                        label = stringResource(R.string.stepup_wallet_password),
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth().testTag("stepup-password"),
                    )
                    Spacer(Modifier.height(Spacing.sm))
                    HousePrimaryButton(
                        label = stringResource(R.string.stepup_verify_password),
                        testTag = "stepup-verify-password",
                        onClick = {
                            val attempt = password
                            password = ""
                            if (vm.stepUpPasswordVerified(attempt.toCharArray())) {
                                error = null
                            } else {
                                error = StepUpPolicy.DIALOG_WRONG_PASSWORD
                            }
                        },
                    )
                }
                if (state.biometricRequired) {
                    Spacer(Modifier.height(Spacing.md))
                    if (state.biometricDone) {
                        Text(
                            stringResource(R.string.stepup_fingerprint_confirmed),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            // Wave43: fingerprint confirmed uncapped.
                            maxLines = Int.MAX_VALUE,
                        )
                    } else {
                        HouseSecondaryButton(
                            label = stringResource(R.string.stepup_use_fingerprint),
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "stepup-biometric",
                            onClick = {
                                onRequestBiometricCipher { cipher ->
                                    if (cipher != null) {
                                        vm.stepUpBiometricVerified()
                                        error = null
                                    } else {
                                        error = fingerprintIncomplete
                                    }
                                }
                            },
                        )
                    }
                }
                error?.let {
                    Spacer(Modifier.height(Spacing.sm))
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        // Wave43: step-up error uncapped.
                        maxLines = Int.MAX_VALUE,
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            HouseTextButton(
                label = stringResource(R.string.stepup_cancel),
                testTag = "stepup-cancel",
                onClick = { exit.requestExit { vm.cancelStepUp() } },
            )
        },
    )
}
