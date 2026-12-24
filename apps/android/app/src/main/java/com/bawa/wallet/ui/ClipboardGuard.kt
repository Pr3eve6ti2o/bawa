package com.bawa.wallet.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle

/**
 * Timed clipboard auto-clear for copied sensitive data
 * (RPC overrides, signatures, and — DEEPTEST fix A2, Bawa
 * explicit override of the former no-clipboard rule — the
 * recovery phrase, only by tapping the revealed words in
 * BackupContent). Phrase copies must use [copySensitive]
 * (IS_SENSITIVE preview masking + 30 s auto-clear), never
 * [copyPublic].
 *
 * Mechanism: the clip is marked sensitive where the platform
 * supports it (API 33+ `EXTRA_IS_SENSITIVE`, which hides it
 * from the clipboard preview UI), and a clear is scheduled
 * [ClipboardClearPolicy.CLEAR_AFTER_MS] later. The clear only
 * fires while the clipboard still holds exactly what we put
 * there — a newer copy by the user or another app is never
 * clobbered.
 *
 * Honest limits, stated plainly:
 * - Android 10+ already blocks background clipboard reads, but
 *   the foreground app the user pastes into can read the clip
 *   until the clear fires; 30 s is a window, not a vault.
 * - The scheduled clear lives in this process: if the app is
 *   killed before it fires, the clip survives until something
 *   else replaces it. (A foreground service to outlive that
 *   would be a heavier promise than this control can keep.)
 * - `clearPrimaryClip` needs API 28+; below that the clip is
 *   overwritten with an empty one, which some OEM clipboard
 *   histories may retain.
 * Public identifiers (receive addresses, payment links,
 * contract addresses, transaction hashes) go through
 * [ClipboardGuard.copyPublic] instead: they are on-chain
 * public data meant to be pasted elsewhere. Routing them
 * through the sensitive path marked the clip
 * EXTRA_IS_SENSITIVE — Android then masks the clipboard
 * preview as bullets — and auto-cleared it after 30 s, so
 * the address looked masked and a later paste got nothing
 * (Bawa phone verdict, 15 Dec 2026).
 */
object ClipboardClearPolicy {
    const val CLEAR_AFTER_MS = 30_000L

    /** Clear only our own clip, still standing exactly as copied. */
    fun shouldClear(currentClipText: String?, copiedText: String): Boolean =
        currentClipText != null && currentClipText == copiedText
}

object ClipboardGuard {

    /**
     * Copies a public identifier (receive address, payment
     * link, contract address) as a plain clip: no sensitive
     * flag (the system preview shows the real text) and no
     * auto-clear (paste works whenever the user pastes).
     */
    fun copyPublic(context: Context, label: String, text: String) {
        try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                as? ClipboardManager ?: return
            clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        } catch (e: Throwable) {
            android.util.Log.w(
                "ClipboardGuard", "copy failed: ${e.javaClass.simpleName}",
            )
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var pendingClear: Runnable? = null

    /** Copies [text] as sensitive and schedules its auto-clear. */
    fun copySensitive(context: Context, label: String, text: String) {
        // B0-CRASH-HARDENING: an OEM clipboard-service fault
        // must never crash the copy tap (or, below, fire as a
        // mystery crash 30 s later). Failures are logged.
        try {
            copySensitiveGuarded(context, label, text)
        } catch (e: Throwable) {
            android.util.Log.w(
                "ClipboardGuard", "copy failed: ${e.javaClass.simpleName}",
            )
        }
    }

    private fun copySensitiveGuarded(context: Context, label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
            as? ClipboardManager ?: return
        val clip = ClipData.newPlainText(label, text)
        if (Build.VERSION.SDK_INT >= 33) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean("android.content.extra.IS_SENSITIVE", true)
            }
        }
        clipboard.setPrimaryClip(clip)
        pendingClear?.let { handler.removeCallbacks(it) }
        val clear = Runnable {
            // B0-CRASH-HARDENING: guarded — see copySensitive.
            try {
                val current = clipboard.primaryClip
                    ?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)?.coerceToText(context)?.toString()
                if (ClipboardClearPolicy.shouldClear(current, text)) {
                    if (Build.VERSION.SDK_INT >= 28) {
                        clipboard.clearPrimaryClip()
                    } else {
                        clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
                    }
                }
            } catch (e: Throwable) {
                android.util.Log.w(
                    "ClipboardGuard", "auto-clear failed: ${e.javaClass.simpleName}",
                )
            }
        }
        pendingClear = clear
        handler.postDelayed(clear, ClipboardClearPolicy.CLEAR_AFTER_MS)
    }
}
