package com.bawa.wallet.ui

/**
 * ADJ / QA-017 (Bawa's adjudication, 8 Dec 2026): the
 * About block's facts — what the surface at the foot of
 * Advanced shows, decided here as pure data so the values
 * are testable and the composable only sources them.
 *
 * The version facts are READ, never hardcoded: the
 * composable takes versionName / versionCode from the
 * installed package (PackageManager) and the build flavour
 * from the installed application's debuggable flag, and
 * hands all of it to [rows]. A value that cannot be read
 * renders as [UNKNOWN] — the surface says it does not
 * know rather than printing a plausible-looking constant
 * that the next version bump would silently falsify.
 * (app/build.gradle.kts carries the source of truth —
 * versionName 0.1.0 / versionCode 1 at the time of
 * writing — but nothing here repeats it.)
 */
object AboutPolicy {

    /** The app's display name, as shipped. */
    const val APP_NAME: String = "Bawa wallet"

    /** Shown for any fact the installed package cannot
     *  report. Never a guessed value. */
    const val UNKNOWN: String = "Unknown"

    /** The wallet engine, in PROVENANCE.md's own short
     *  form (app/libs/PROVENANCE.md): the 4.8.4 artefacts
     *  are built from source and SHA-256 pinned there. */
    const val ENGINE_LINE: String =
        "WalletCore 4.8.4 (built from source; SHA-256 pinned)"

    /** The raw facts, as sourced from the installed
     *  package. Nulls are honest: a lookup that failed. */
    data class Facts(
        val versionName: String?,
        val versionCode: Long?,
        val packageName: String,
        val debuggable: Boolean,
    )

    /** One label/value line of the About block. */
    data class Row(val label: String, val value: String)

    /** The version line: "0.1.0 (1)" when both halves are
     *  known, the name alone when the code is unreadable,
     *  and [UNKNOWN] when the name itself is. */
    fun versionText(facts: Facts): String {
        val name = facts.versionName?.takeIf { it.isNotBlank() } ?: return UNKNOWN
        val code = facts.versionCode ?: return name
        return "$name ($code)"
    }

    /** The block's rows, in display order. */
    fun rows(facts: Facts): List<Row> = listOf(
        Row("App", APP_NAME),
        Row("Version", versionText(facts)),
        Row("Package", facts.packageName.ifBlank { UNKNOWN }),
        Row("Build", if (facts.debuggable) "Debug" else "Release"),
        Row("Wallet engine", ENGINE_LINE),
    )

    /**
     * The About screen reached from More — icon + title +
     * subtitle rows in the reference shape Bawa pointed
     * at (16 Dec 2026, retest10h CORRECTION-PLAN §3),
     * carrying only what this wallet is about, in this
     * order: the app and its version, the package name, what
     * the wallet is, Security & Privacy Policy, License.
     * No Discord, no Telegram, no Translators, no Source
     * code (no verified public repo for this wallet), no
     * Networks row, no invented links or destinations: the
     * two rows that navigate ([Entry.navigates]) open
     * surfaces that already exist (Settings → Security &
     * privacy and the Licences screen); every other row is
     * a fact read from the installed package.
     *
     * The licence count is handed in from the real registry
     * (LicencesPolicy.ENTRIES) by the composable, never
     * repeated here as a constant a registry change would
     * silently falsify. A count that cannot be read (zero
     * or less) renders as [UNKNOWN], the same honesty rule
     * as the facts.
     */
    data class Entry(
        val id: String,
        val title: String,
        val subtitle: String,
        val navigates: Boolean = false,
    )

    /** The About screen's entries, in display order. */
    fun screenEntries(
        facts: Facts,
        licenceCount: Int,
    ): List<Entry> = listOf(
        Entry(
            id = "app",
            title = APP_NAME,
            subtitle = "Version ${versionText(facts)}",
        ),
        // BH-219: no package-name row — developer copy,
        // not what the wallet is about.
        Entry(
            id = "custody",
            title = "Self-custody multichain wallet",
            subtitle = "Keys stay on this device. No account, no backend.",
        ),
        Entry(
            id = "security",
            title = "Security & privacy",
            subtitle = "Lock, privacy and safety controls",
            navigates = true,
        ),
        Entry(
            id = "licences",
            title = "License",
            subtitle = when {
                licenceCount <= 0 -> UNKNOWN
                licenceCount == 1 -> "1 open-source licence"
                else -> "$licenceCount open-source licences"
            },
            navigates = true,
        ),
    )
}
