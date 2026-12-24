package com.bawa.wallet.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalContext

/**
 * C3 NEW-A: explorer links open inside the wallet
 * (view-only, no provider), per the in-app rule.
 * AppRoot provides the opener; fixture hosts without it
 * fall back to the platform viewer so previews still work.
 */
val LocalExplorerOpener = compositionLocalOf<((String) -> Unit)?> { null }

@Composable
fun rememberExplorerOpener(): (String) -> Unit {
    val opener = LocalExplorerOpener.current
    val context = LocalContext.current
    return { url ->
        if (opener != null && url.startsWith("https://")) {
            opener(url)
        } else {
            runCatching {
                context.startActivity(
                    android.content.Intent(
                        android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse(url),
                    ).addFlags(
                        android.content.Intent.FLAG_ACTIVITY_NEW_TASK,
                    ),
                )
            }
        }
    }
}
