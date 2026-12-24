package com.bawa.wallet.ui

/**
 * VU4: the user's explicit appearance choice — System / Light /
 * Dark / Night (true black) — persisted in prefs and honoured over the system setting
 * by the theme (AppRoot resolves it through [Appearance.resolveDark]
 * and passes the result into BawaWalletTheme).
 *
 * One prefs key, one stored string, pure mappings — the
 * BalancePrivacy pattern, so the persistence mapping itself is
 * JVM-pinned: an absent or unrecognised stored value is System,
 * never a guessed theme.
 */
enum class AppearanceMode { SYSTEM, LIGHT, DARK, NIGHT }

object Appearance {
    const val PREF_KEY = "appearance_mode"

    private const val STORED_SYSTEM = "system"
    private const val STORED_LIGHT = "light"
    private const val STORED_DARK = "dark"
    private const val STORED_NIGHT = "night"

    /** The stored string for [mode] (what prefs holds). */
    fun storedValue(mode: AppearanceMode): String = when (mode) {
        AppearanceMode.SYSTEM -> STORED_SYSTEM
        AppearanceMode.LIGHT -> STORED_LIGHT
        AppearanceMode.DARK -> STORED_DARK
        AppearanceMode.NIGHT -> STORED_NIGHT
    }

    /** The mode a stored string means; anything else is System. */
    fun fromStored(stored: String?): AppearanceMode = when (stored) {
        STORED_LIGHT -> AppearanceMode.LIGHT
        STORED_DARK -> AppearanceMode.DARK
        STORED_NIGHT -> AppearanceMode.NIGHT
        else -> AppearanceMode.SYSTEM
    }

    /** The effective dark flag: the user's choice wins; System defers. */
    fun resolveDark(mode: AppearanceMode, systemDark: Boolean): Boolean = when (mode) {
        AppearanceMode.SYSTEM -> systemDark
        AppearanceMode.LIGHT -> false
        AppearanceMode.DARK -> true
        AppearanceMode.NIGHT -> true
    }

    /** True-black Night (distinct from Dark). */
    fun resolveNight(mode: AppearanceMode): Boolean = mode == AppearanceMode.NIGHT

    /** The picker's display label for [mode]. */
    fun label(mode: AppearanceMode): String = when (mode) {
        AppearanceMode.SYSTEM -> "System"
        AppearanceMode.LIGHT -> "Light"
        AppearanceMode.DARK -> "Dark"
        AppearanceMode.NIGHT -> "Night"
    }
}
