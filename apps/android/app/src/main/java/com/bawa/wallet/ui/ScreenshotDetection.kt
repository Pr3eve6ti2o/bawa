package com.bawa.wallet.ui

import android.app.Activity
import android.os.Build
import com.bawa.wallet.ui.screens.HouseDialog
import com.bawa.wallet.ui.screens.HousePrimaryButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/**
 * Screenshot detection (B17, Upstream's pattern): on Android 14+ the system
 * tells the app when the user takes a screenshot of this activity.
 * FLAG_SECURE (set on the window in MainActivity) already blocks the
 * capture itself on secret screens; this adds the educational warning
 * Upstream shows after a detected attempt — the user learns WHY the screen
 * went black and what a phrase photo would risk. Registered only
 * while a secret surface is composed.
 */
@Composable
fun ScreenshotWarningEffect(surfaceName: String) {
    val context = LocalContext.current
    var detected by remember { mutableStateOf(false) }

    DisposableEffect(surfaceName) {
        val activity = context as? Activity
        if (activity == null || Build.VERSION.SDK_INT < 34) {
            onDispose { }
        } else {
            val callback = Activity.ScreenCaptureCallback { detected = true }
            // An educational warning must never crash a secret screen:
            // if registration is denied (missing permission, OEM
            // policy), degrade to no detection instead of throwing.
            val registered = try {
                activity.registerScreenCaptureCallback(ContextCompat.getMainExecutor(activity), callback)
                true
            } catch (e: Exception) {
                // DL-224: any registration failure (not only
                // SecurityException — an OEM build may throw
                // e.g. IllegalStateException) degrades to no
                // detection; the warning must never crash.
                false
            }
            onDispose {
                if (registered) {
                    try {
                        activity.unregisterScreenCaptureCallback(callback)
                    } catch (e: Exception) {
                        // Already gone with the activity; nothing to do.
                    }
                }
            }
        }
    }

    if (detected) {
        val exit = rememberDialogExitState()
        HouseDialog(
            onDismissRequest = { exit.requestExit { detected = false } },
            // DS-2: the house dialog entrance — container
            // motion only; the warning's copy and behaviour
            // are B17's and stand exactly as shipped.
            modifier = Modifier.dialogMotion(exit),
            title = "Screenshot detected",
            text = {
                Text(
                    "You tried to screenshot the $surfaceName screen. Screenshots of secret " +
                        "material are blocked in this wallet: a photo of your recovery phrase " +
                        "in cloud backups or a shared album is enough for someone to take " +
                        "everything in this wallet. Write the words on paper instead.",
                    // Wave25: dialog safety body explicit
                    // bodyMedium full ink.
                    style = androidx.compose.material3.MaterialTheme
                        .typography.bodyMedium,
                    color = androidx.compose.material3.MaterialTheme
                        .colorScheme.onSurface,
                )
            },
            confirmButton = {
                HousePrimaryButton(label = "I understand", fillWidth = false, onClick = { exit.requestExit { detected = false } })
            },
        )
    }
}
