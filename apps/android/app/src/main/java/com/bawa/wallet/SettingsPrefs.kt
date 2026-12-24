package com.bawa.wallet

/**
 * DEEP-FIX (DL-077 / DL-126): the ONE name of the app's
 * shared settings store. Before, the literal "wallet-settings"
 * was spelled at five call sites (plus a private const in
 * LauncherIcons) — a rename or a typo at any one of them
 * would have silently split the store in two. Every opener
 * now reads this constant; the value is unchanged.
 */
object SettingsPrefs {
    const val NAME = "wallet-settings"
}
