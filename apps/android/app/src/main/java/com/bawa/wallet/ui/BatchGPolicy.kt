package com.bawa.wallet.ui

/**
 * FIX-ALL Batch G (bughunt6h sweep): pure decisions behind the
 * BH-010…BH-507 fixes, JVM-pinned in FixAllBatchGTest. Screens
 * render these; no safety gate is decided here.
 */
object BatchGPolicy {

    // BH-012: copy confirmation stays readable and every tap
    // re-arms it (the old Boolean latch expired 2s after the
    // FIRST of a rapid series of taps).
    const val COPY_FEEDBACK_MS: Long = 2_500L

    // BH-018: "Solana · Solana" — a family/network label never
    // repeats itself.
    fun allocationLabel(familyName: String?, ownName: String): String {
        val family = familyName?.trim().orEmpty()
        val own = ownName.trim()
        return when {
            family.isEmpty() -> own
            own.isEmpty() -> family
            family.equals(own, ignoreCase = true) -> own
            else -> "$family · $own"
        }
    }

    /** "Solana · Solana" -> "Solana"; distinct parts keep order. */
    fun dedupeLabel(label: String): String =
        label.split(" · ").map { it.trim() }.filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }.joinToString(" · ")

    // BH-020: the import CTA names the next step; the accepted
    // word counts are helper text, never the button label.
    fun importCtaBlocker(wordCount: Int, validLengths: Set<Int>): String? = when {
        wordCount in validLengths -> null
        wordCount == 0 -> "Enter phrase"
        else -> "Check word count"
    }

    const val IMPORT_WORD_COUNTS_HINT = "12, 15, 18, 21 or 24 words"

    /** Discarding a typed phrase needs a confirmation; blank does not. */
    fun importBackNeedsConfirm(imported: String): Boolean =
        imported.isNotBlank()

    // BH-021: a validation error clears as soon as the input it
    // judged changes — it never outlives its own fix.
    fun errorAfterEdit(currentError: String?, edited: Boolean): String? =
        if (edited) null else currentError

    // BH-022: strength FEEDBACK only. The policy stays 8+
    // characters (see PasswordSetup); this never gates, it only
    // describes. Score 0..4 for the meter.
    enum class PasswordStrength(val label: String, val score: Int) {
        TOO_SHORT("Too short", 0),
        WEAK("Weak", 1),
        FAIR("Fair", 2),
        GOOD("Good", 3),
        STRONG("Strong", 4),
    }

    fun passwordStrength(password: String): PasswordStrength {
        if (password.length < 8) return PasswordStrength.TOO_SHORT
        var points = 0
        if (password.length >= 12) points++
        if (password.length >= 16) points++
        val classes = listOf(
            password.any { it.isLowerCase() },
            password.any { it.isUpperCase() },
            password.any { it.isDigit() },
            password.any { !it.isLetterOrDigit() },
        ).count { it }
        if (classes >= 3) points++
        if (classes == 4) points++
        // A single repeated character is weak at any length.
        if (password.toSet().size <= 2) points = 0
        return when (points) {
            0 -> PasswordStrength.WEAK
            1 -> PasswordStrength.FAIR
            2, 3 -> PasswordStrength.GOOD
            else -> PasswordStrength.STRONG
        }
    }

    /** Create-wallet CTA is live only when it can succeed. */
    fun passwordCtaEnabled(password: String, confirm: String, busy: Boolean): Boolean =
        !busy && password.length >= 8 && password == confirm

    fun passwordCtaBlocker(password: String, confirm: String): String? = when {
        password.length < 8 -> "8+ characters"
        confirm.isEmpty() -> "Confirm password"
        password != confirm -> "Passwords don't match"
        else -> null
    }

    // Spec 23 Dec: no ≥ on price numbers (caption + Data
    // details carry incompleteness one tap away).
    fun homeTotalPrefix(unpricedCount: Int, refreshing: Boolean): String = ""

    // BH-011: MAX at zero balance explains itself instead of a
    // dead tap.
    fun maxFeedback(balanceIsZero: Boolean, symbol: String): String? =
        if (balanceIsZero) "No $symbol to send yet" else null

    // BH-011: fee tiers name their relative speed in plain
    // words (no invented minute figures — block time varies).
    fun feeTierSpeed(tierName: String): String = when (tierName) {
        "SLOW" -> "Slower"
        "FAST" -> "Faster"
        else -> "Usual speed"
    }

    // BH-507: a stat row never renders a blank value.
    fun statValue(formatted: String?): String =
        formatted?.trim()?.takeIf { it.isNotEmpty() } ?: "—"

    // BH-113: news older than the feed TTL is labelled stale,
    // never presented as fresh.
    const val NEWS_STALE_MS: Long = 15L * 60L * 1000L

    fun newsIsStale(updatedAtMillis: Long?, nowMillis: Long): Boolean =
        updatedAtMillis == null || nowMillis - updatedAtMillis > NEWS_STALE_MS

    // BH-402: at the worst combo (small width, huge font,
    // keyboard up) list chrome collapses so rows stay visible.
    fun collapseListChrome(
        screenWidthDp: Int,
        fontScale: Float,
        keyboardUp: Boolean,
    ): Boolean = keyboardUp && (screenWidthDp <= 360 || fontScale >= 1.5f)

    // BH-010: Receive Back — an auto-defaulted QR (user never
    // picked) backs out to Home; a picked asset backs to the
    // picker the user came from.
    enum class ReceiveBack { HOME, PICKER }

    fun receiveBack(userChose: Boolean): ReceiveBack =
        if (userChose) ReceiveBack.PICKER else ReceiveBack.HOME
}
