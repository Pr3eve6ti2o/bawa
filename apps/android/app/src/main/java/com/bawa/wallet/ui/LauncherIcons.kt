package com.bawa.wallet.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * G31c (U20, wave-3): user-selectable launcher icons via
 * activity-aliases. Three variants, all built from the shipped
 * wallet-mark foreground (ICON-QR: drawn wallet, not the old
 * owl) — the foreground never changes; only the adaptive-icon
 * background behind it does:
 *
 * - DEFAULT — the shipped icon: the wallet mark on the mint
 *   ground. This stays the default.
 * - VIOLET — the wallet mark on the violet ramp.
 * - MIDNIGHT — the wallet mark on the app's dark page.
 *
 * Switching discipline (the part that can brick a launcher
 * entry if done carelessly): the newly chosen alias is ENABLED
 * FIRST and the others disabled after, so at no point in the
 * sequence is every launcher entry disabled. [enablePlan]
 * computes that ordered plan and is JVM-pinned; [apply] is the
 * thin Android shell that executes it.
 */
enum class LauncherIcon { DEFAULT, VIOLET, MIDNIGHT }

object LauncherIcons {

    const val PREF_KEY = "launcher_icon"

    private const val STORED_DEFAULT = "default"
    private const val STORED_VIOLET = "violet"
    private const val STORED_MIDNIGHT = "midnight"

    /** The alias class (simple name) carrying [icon]'s launcher entry. */
    fun aliasName(icon: LauncherIcon): String = when (icon) {
        LauncherIcon.DEFAULT -> "MainActivityDefault"
        LauncherIcon.VIOLET -> "MainActivityViolet"
        LauncherIcon.MIDNIGHT -> "MainActivityMidnight"
    }

    /** The stored string for [icon] (what prefs holds). */
    fun storedValue(icon: LauncherIcon): String = when (icon) {
        LauncherIcon.DEFAULT -> STORED_DEFAULT
        LauncherIcon.VIOLET -> STORED_VIOLET
        LauncherIcon.MIDNIGHT -> STORED_MIDNIGHT
    }

    /** The icon a stored string means; anything else is the default. */
    fun fromStored(stored: String?): LauncherIcon = when (stored) {
        STORED_VIOLET -> LauncherIcon.VIOLET
        STORED_MIDNIGHT -> LauncherIcon.MIDNIGHT
        else -> LauncherIcon.DEFAULT
    }

    /** The Settings picker's display label for [icon]. */
    fun label(icon: LauncherIcon): String = when (icon) {
        LauncherIcon.DEFAULT -> "Default"
        LauncherIcon.VIOLET -> "Violet"
        LauncherIcon.MIDNIGHT -> "Midnight"
    }

    /**
     * The ordered component-state changes that select
     * [selected]: the selected alias's ENABLE comes first, then
     * every other alias's DISABLE. Applied in order from any
     * exactly-one-enabled starting state, no prefix of this plan
     * leaves zero launcher entries enabled, and the final state
     * has exactly [selected] enabled.
     */
    fun enablePlan(selected: LauncherIcon): List<Pair<LauncherIcon, Boolean>> =
        listOf(selected to true) +
            LauncherIcon.entries.filter { it != selected }.map { it to false }

    /**
     * Executes [enablePlan] against the package manager and
     * records the choice in prefs. DONT_KILL_APP: the running
     * process is not restarted for an icon change.
     */
    fun apply(context: Context, icon: LauncherIcon) {
        val pm = context.packageManager
        for ((variant, enabled) in enablePlan(icon)) {
            pm.setComponentEnabledSetting(
                ComponentName(context.packageName, "${context.packageName}.${aliasName(variant)}"),
                if (enabled) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                } else {
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                },
                PackageManager.DONT_KILL_APP,
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(PREF_KEY, storedValue(icon)).apply()
    }

    /** Reads the recorded choice (the Settings picker's initial state). */
    fun current(context: Context): LauncherIcon =
        fromStored(
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(PREF_KEY, null),
        )

    // The app's shared settings store — the same file
    // WalletApplication's AppServices.prefs opens ("wallet-
    // settings"), so the picker's writes are the app's writes.
    private const val PREFS_NAME = com.bawa.wallet.SettingsPrefs.NAME
}
