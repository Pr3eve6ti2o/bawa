package com.bawa.wallet.ui.screens

import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.bawa.wallet.ui.HouseField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.bawa.wallet.R
import com.bawa.wallet.ui.WalletViewModel
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.Alignment
import com.bawa.wallet.ui.icons.AppIcons
import javax.crypto.Cipher
import kotlinx.coroutines.delay
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.Spacing

/**
 * Unlock (B16): failure copy is specific — a wrong password, a
 * cancelled fingerprint prompt and a lockout each say what happened
 * and what to do next. The password field is cleared on every submit,
 * the error banner takes space from the artwork before the controls,
 * and five wrong passwords in a row trigger a real 30-second pause.
 */
@Composable
fun UnlockScreen(
    vm: WalletViewModel,
    onRequestBiometricUnwrap: (onResult: (Cipher?, Int?) -> Unit) -> Unit,
) {
    var password by remember { mutableStateOf("") }
    // SA-01: error copy is set from callbacks (not
    // composition), so it resolves through the context.
    val context = LocalContext.current
    // B2 §5 Recovery: proper in-app recovery screen (was one
    // footer line). It names the phrase-import route; it
    // offers no bypass — the vault stays locked behind it.
    var showRecovery by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // B0-CRASH-HARDENING: a create/unlock failure that is not
    // a wrong password arrives here in plain words (e.g. the
    // wallet was saved but couldn't open, or the saved wallet
    // couldn't be read). It shows until the next attempt.
    val lifecycleError by vm.lifecycleError.collectAsState()
    val lifecycleBusy by vm.lifecycleBusy.collectAsState()
    // AUD-097: the counter and the pause are seeded from the
    // ViewModel's persisted record — they used to live only
    // in this remember state, so recreating the Activity
    // reset the 30-second pause B16's copy promises.
    var failures by remember { mutableStateOf(vm.unlockFailureCount()) }
    var pauseSeconds by remember {
        mutableStateOf(((vm.unlockLockoutRemainingMillis() + 999) / 1000).toInt())
    }

    LaunchedEffect(pauseSeconds) {
        if (pauseSeconds > 0) {
            delay(1000)
            pauseSeconds--
        }
    }

    val page = Modifier.fillMaxSize().imePadding().padding(Spacing.lg)
    if (showRecovery) {
        // ClickTour W1: system Back returns to Unlock, never
        // exits the app from the forgot-password screen.
        androidx.activity.compose.BackHandler { showRecovery = false }
        Column(page) {
            RecoveryContent(
                onBack = { showRecovery = false },
                onImport = { vm.beginRecoveryImport() },
            )
        }
        return
    }
    // RC2 password switch OFF: open without typing, password
    // still available behind "Use password instead".
    val passwordRequired by vm.passwordUnlockRequired.collectAsState()
    var usePasswordAnyway by remember { mutableStateOf(false) }
    if (!passwordRequired && !usePasswordAnyway) {
        // NFT-TOUR D7: password switch OFF opens directly on
        // cold start (consume-once in the VM; a later manual
        // or auto lock in this process still waits for the
        // tap below). Failure falls back to Open/password.
        LaunchedEffect(Unit) {
            if (vm.consumeAutoOpenNoPassword()) {
                vm.unlockWithWrappedPasswordAsync { ok ->
                    if (!ok) {
                        error = context.getString(R.string.unlock_couldnt_open_automatically)
                        usePasswordAnyway = true
                    }
                }
            }
        }
        DoorwayScroll(page) {
            DoorwayHero(
                title = stringResource(R.string.unlock_welcome_back),
                // Anatomy (VH-601/130): mark 224 -> 160; the
                // weighted spacer after the actions takes
                // 40% of the free height so the hero field
                // shrinks and the action moves up out of
                // the ~260dp void (keyboard covers less).
                mascotSize = SizeTokens.HeroMarkUnlock,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.height(Spacing.xl))
            (error ?: lifecycleError)?.let {
                HouseBanner(it, tone = HouseBannerTone.DANGER)
                Spacer(Modifier.height(Spacing.md))
            }
            HousePrimaryButton(
                label = if (lifecycleBusy) stringResource(R.string.unlock_opening) else stringResource(R.string.unlock_open_wallet),
                enabled = !lifecycleBusy,
                working = lifecycleBusy,
                testTag = "unlock-open-no-password",
                onClick = {
                    vm.unlockWithWrappedPasswordAsync { ok ->
                        if (!ok) {
                            error = context.getString(R.string.unlock_couldnt_open_automatically)
                            usePasswordAnyway = true
                        }
                    }
                },
            )
            Spacer(Modifier.height(Spacing.sm))
            HouseTextButton(
                label = stringResource(R.string.unlock_use_password_instead),
                modifier = Modifier.align(Alignment.CenterHorizontally),
                testTag = "unlock-use-password",
                onClick = { usePasswordAnyway = true },
            )
            Spacer(Modifier.weight(0.7f))
        }
        return
    }
    DoorwayScroll(page) {
        DoorwayHero(
            title = stringResource(R.string.unlock_welcome_back),
            mascotSize = SizeTokens.HeroMarkUnlock,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.height(Spacing.xl))
        (error ?: lifecycleError)?.let {
            HouseBanner(it, tone = HouseBannerTone.DANGER)
            Spacer(Modifier.height(Spacing.md))
        }
        HouseField(
            value = password,
            // Stale-error family (BH-602): typing the next
            // attempt clears the last failure line.
            onValueChange = { password = it; error = null },
            label = stringResource(R.string.unlock_password),
            visualTransformation = PasswordVisualTransformation(),
            passwordField = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(Spacing.md))
        HousePrimaryButton(
            label = when {
                pauseSeconds > 0 -> stringResource(R.string.unlock_paused_seconds, pauseSeconds)
                lifecycleBusy -> stringResource(R.string.unlock_opening)
                else -> stringResource(R.string.unlock_unlock)
            },
            enabled = pauseSeconds == 0 && !lifecycleBusy && password.isNotEmpty(),
            working = lifecycleBusy,
            onClick = {
                if (lifecycleBusy) return@HousePrimaryButton
                val attempt = password
                password = ""
                error = null
                vm.unlockWithPasswordAsync(attempt.toCharArray()) { ok ->
                    when {
                        ok -> {
                            vm.clearUnlockFailures()
                            failures = 0
                            error = null
                        }
                        vm.lifecycleError.value != null -> error = null
                        else -> {
                            if (vm.recordFailedUnlock()) {
                                failures = 0
                                pauseSeconds = 30
                                error = context.getString(R.string.unlock_too_many_wrong)
                            } else {
                                failures = vm.unlockFailureCount()
                                error = context.getString(R.string.unlock_wrong_password, failures)
                            }
                        }
                    }
                }
            },
        )
        if (vm.hasDeviceUnlock) {
            Spacer(Modifier.height(Spacing.md))
            HouseSecondaryButton(
                label = stringResource(R.string.unlock_with_fingerprint),
                enabled = !lifecycleBusy,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    if (lifecycleBusy) return@HouseSecondaryButton
                    onRequestBiometricUnwrap { cipher, errorCode ->
                        if (cipher != null) {
                            vm.unlockWithDeviceCipherAsync(cipher) { ok ->
                                error = when {
                                    ok -> null
                                    vm.lifecycleError.value != null -> null
                                    else ->
                                        context.getString(R.string.unlock_fingerprint_failed)
                                }
                            }
                        } else {
                            error = when {
                                errorCode == BiometricPrompt.ERROR_LOCKOUT ||
                                    errorCode == BiometricPrompt.ERROR_LOCKOUT_PERMANENT ->
                                    context.getString(R.string.unlock_fingerprint_locked_out)
                                errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                                    errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                                    errorCode == BiometricPrompt.ERROR_CANCELED ->
                                    context.getString(R.string.unlock_fingerprint_cancelled)
                                else -> context.getString(R.string.unlock_fingerprint_incomplete)
                            }
                        }
                    }
                },
            )
        }
        Spacer(Modifier.height(Spacing.sm))
        HouseTextButton(
            label = stringResource(R.string.unlock_forgot_password),
            modifier = Modifier.align(Alignment.CenterHorizontally),
            testTag = "unlock-forgot",
            onClick = { showRecovery = true },
        )
        // Anatomy (VH-130): void below the actions, not
        // inside the hero field (see no-password branch).
        Spacer(Modifier.weight(0.7f))
    }
}

/**
 * B2 §5 Recovery: the forgot-password screen. Decision
 * recorded in the B2 fragment: a proper screen naming the
 * recovery-phrase import route, NOT an in-app import door —
 * importing over a locked vault from here would be a new
 * destructive path; reinstall + Import recovery phrase is
 * the shipped route and stays the route. No gate weakened:
 * nothing here unlocks, resets or deletes anything.
 */
@Composable
internal fun RecoveryContent(onBack: () -> Unit, onImport: () -> Unit = {}) {
    var confirmReplace by remember { mutableStateOf(false) }
    // ClickTour W1: GateFrame leaves the top edge unpadded
    // (full-bleed hero); this screen's back bar must clear
    // the status bar itself or its target sits under it and
    // taps are eaten (reproduced live on 0.10.37).
    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        HouseTopBar(title = stringResource(R.string.unlock_forgot_password), onBack = onBack, wrapTitle = true)
        DoorwayScroll(Modifier.weight(1f)) {
            Spacer(Modifier.height(Spacing.lg))
            Text(
                stringResource(R.string.unlock_password_cant_be_reset),
// Wave25: explicit full ink.
                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.testTag("forgot-title"),
            )
            Spacer(Modifier.height(Spacing.sm))
            Text(
                stringResource(R.string.unlock_only_you_hold_keys),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(Spacing.lg))
            HouseGroupCard(
                contentPadding = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.xs),
            ) {
                RecoveryPoint(
                    AppIcons.Key,
                    stringResource(R.string.unlock_phrase_only_way_back),
                )
                RecoveryPoint(
                    AppIcons.RefreshOutline,
                    stringResource(R.string.unlock_import_and_set_new),
                )
                RecoveryPoint(
                    AppIcons.AlertOutline,
                    stringResource(R.string.unlock_without_phrase_funds_lost),
                    last = true,
                )
            }
            Spacer(Modifier.height(Spacing.lg))
        }
        HousePrimaryButton(
            label = stringResource(R.string.unlock_import_with_phrase),
            testTag = "forgot-import",
            onClick = { confirmReplace = true },
        )
        // RETEST10H VA-10: top-bar back is the one back path.
    }
    if (confirmReplace) {
        HouseDialog(
            onDismissRequest = { confirmReplace = false },
            title = stringResource(R.string.unlock_replace_this_wallet),
            text = {
                Text(
                    stringResource(R.string.unlock_replace_warning),
                    // Wave25: dialog safety body explicit
                    // bodyMedium full ink.
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    // Wave41: replace warning safety uncapped.
                    maxLines = Int.MAX_VALUE,
                )
            },
            confirmButton = {
                HousePrimaryButton(
                    label = stringResource(R.string.unlock_i_have_my_phrase),
                    fillWidth = false,
                    testTag = "forgot-import-confirm",
                    onClick = {
                        confirmReplace = false
                        onImport()
                    },
                )
            },
            dismissButton = {
                HouseTextButton(
                    label = stringResource(R.string.common_cancel),
                    testTag = "forgot-import-cancel",
                    onClick = { confirmReplace = false },
                )
            },
        )
    }
}

@Composable
private fun RecoveryPoint(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    last: Boolean = false,
) {
    // Wave41: recovery disc/text align first line at large font.
    Row(
        verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) androidx.compose.ui.Alignment.Top else androidx.compose.ui.Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.md),
    ) {
        DoorwayIcon(icon)
        Spacer(Modifier.width(Spacing.md))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
            // Wave41: recovery safety disclosure uncapped.
            maxLines = Int.MAX_VALUE,
        )
    }
    if (!last) {
        // Wave6: divider starts at the text column, never
        // under the leading disc (house row species).
        androidx.compose.material3.HorizontalDivider(
                // Wave34: divider thickness house hairline.
                thickness = Spacing.hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier.padding(
                start = com.bawa.wallet.ui.theme.SizeTokens.IconDisc + Spacing.md,
            ),
        )
    }
}
