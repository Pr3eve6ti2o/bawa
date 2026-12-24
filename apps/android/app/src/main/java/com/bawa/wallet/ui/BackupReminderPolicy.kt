package com.bawa.wallet.ui

import android.content.SharedPreferences
import com.bawa.wallet.safeGetInt
import com.bawa.wallet.safeGetLong
import com.bawa.wallet.vault.WalletBackupState
import java.math.BigDecimal

/**
 * Q1 (Bawa, 7 Dec 2026): the postponed-backup reminder's
 * escalation — the pure decision behind the home banner.
 * The vault's own record (WalletSecrets.backupState) is the
 * truth that a backup is outstanding; this policy decides
 * only how insistently the app says so. The bookkeeping it
 * escalates on (when the backup was postponed, how many
 * times the reminder has been dismissed) is device-local
 * prefs in the StepUpPolicy pattern — losing it can only
 * soften the escalation back to gentle, never hide the
 * reminder, because the DEFERRED record itself lives in
 * the vault payload.
 *
 * The ladder:
 * - NONE: no outstanding backup (verified, imported, or
 *   no record) — no banner, ever.
 * - GENTLE: a fresh postponement. The banner carries a
 *   "Later" dismissal — per appearance (one home-screen
 *   composition session); it returns at the next one.
 * - FIRM: the user has dismissed the gentle banner
 *   [DISMISS_LIMIT] times, or the postponement is
 *   [FIRM_AFTER_MS] old. The banner stays — no dismissal.
 * - URGENT: the postponement is [URGENT_AFTER_MS] old, or
 *   the wallet now holds [URGENT_VALUE_USD] or more. The
 *   copy names the funds at stake. Still a banner, never
 *   a block: signing and receiving are never gated by a
 *   reminder (the research's "escalates before significant
 *   funds" is carried by the value rung, not by a funnel
 *   change), and the unlock surface — a settled security
 *   surface — is not a reminder surface.
 *
 * Completing the backup (the Settings completion flow's
 * quiz pass) rewrites the vault record to VERIFIED, and
 * every rung collapses to NONE by the first rule.
 */
object BackupReminderPolicy {

    enum class Level { NONE, GENTLE, FIRM, URGENT }

    const val KEY_DEFERRED_AT_MS: String = "backup_deferred_at_ms"
    const val KEY_DISMISSALS: String = "backup_reminder_dismissals"
    const val KEY_SNOOZED_UNTIL_MS: String = "backup_reminder_snoozed_until_ms"

    /** "Later" snooze (Bawa phone verdict, 15 Dec 2026:
     *  the pop-up returned again and again). Later now hides
     *  the reminder for a full day at every rung — never a
     *  per-appearance dismissal, never a nag loop. */
    const val SNOOZE_MS: Long = 24L * 60 * 60 * 1000

    /** Gentle dismissals tolerated before the banner stays. */
    const val DISMISS_LIMIT: Int = 3

    /** 72 hours: a postponement this old is no longer fresh. */
    const val FIRM_AFTER_MS: Long = 72L * 60 * 60 * 1000

    /** 7 days: a postponement this old is urgent on age alone. */
    const val URGENT_AFTER_MS: Long = 7L * 24 * 60 * 60 * 1000

    /** The "significant funds" rung, in USD (every price the
     *  app reads is USD-derived, as at the step-up). */
    val URGENT_VALUE_USD: BigDecimal = BigDecimal("500")

    const val LINE: String =
        "Your recovery phrase isn't backed up yet. If this phone is lost " +
            "or breaks, this wallet can't be recovered."

    const val URGENT_LINE: String =
        "Your recovery phrase still isn't backed up — and this wallet now " +
            "holds funds. If this phone is lost or breaks, they can't be recovered."

    const val ACTION_LABEL: String = "Back up now"
    const val DISMISS_LABEL: String = "Later"

    fun level(
        backupState: WalletBackupState?,
        deferredAtMs: Long,
        dismissals: Int,
        nowMs: Long,
        totalUsd: BigDecimal?,
        snoozedUntilMs: Long = 0L,
    ): Level {
        if (backupState != WalletBackupState.DEFERRED) return Level.NONE
        // Snoozed by "Later": silent until the snooze ends,
        // at every rung. Completed backup already returned
        // NONE above and never re-prompts.
        if (nowMs < snoozedUntilMs) return Level.NONE
        // An unknown deferral instant (bookkeeping lost) ages
        // as zero — the banner still shows, at the gentle rung.
        val ageMs = if (deferredAtMs > 0) (nowMs - deferredAtMs).coerceAtLeast(0) else 0L
        if (ageMs >= URGENT_AFTER_MS) return Level.URGENT
        if (totalUsd != null && totalUsd >= URGENT_VALUE_USD) return Level.URGENT
        if (dismissals >= DISMISS_LIMIT || ageMs >= FIRM_AFTER_MS) return Level.FIRM
        return Level.GENTLE
    }

    /** Every rung may be snoozed with "Later" (15 Dec 2026);
     *  the ladder still decides copy/tone when it returns. */
    fun dismissible(level: Level): Boolean = level != Level.NONE

    fun snoozeUntil(nowMs: Long): Long = nowMs + SNOOZE_MS

    fun line(level: Level): String = when (level) {
        Level.URGENT -> URGENT_LINE
        else -> LINE
    }

    // ---------- bookkeeping (prefs, device-local) ----------

    /** Stamps a fresh postponement and resets the ladder. */
    fun recordDeferral(prefs: SharedPreferences, nowMs: Long) {
        prefs.edit()
            .putLong(KEY_DEFERRED_AT_MS, nowMs)
            .putInt(KEY_DISMISSALS, 0)
            .apply()
    }

    fun recordDismissal(prefs: SharedPreferences, nowMs: Long = System.currentTimeMillis()) {
        prefs.edit()
            .putInt(KEY_DISMISSALS, dismissalCount(prefs) + 1)
            .putLong(KEY_SNOOZED_UNTIL_MS, snoozeUntil(nowMs))
            .apply()
    }

    fun snoozedUntilMs(prefs: SharedPreferences): Long =
        prefs.safeGetLong(KEY_SNOOZED_UNTIL_MS, 0L)

    fun deferredAtMs(prefs: SharedPreferences): Long =
        prefs.safeGetLong(KEY_DEFERRED_AT_MS, 0L)

    fun dismissalCount(prefs: SharedPreferences): Int =
        prefs.safeGetInt(KEY_DISMISSALS, 0)

    // ---------- BUGFIX B4b (RSRCH-052): re-verify drill ----------
    // Opt-in (default OFF): every DRILL_INTERVAL_MS after the
    // last recorded quiz pass, Settings offers the same
    // password -> words -> quiz flow as a drill; passing
    // re-stamps WalletSecrets.backupVerifiedAtMs. The drill
    // never blocks signing and never replaces the DEFERRED
    // reminder above — an unverified backup is that ladder's
    // job, not the drill's.

    const val KEY_DRILL_ENABLED: String = "backup_drill_enabled"
    const val KEY_DRILL_LAST_PROMPT_MS: String = "backup_drill_last_prompt_ms"

    /** 90 days between drills. */
    const val DRILL_INTERVAL_MS: Long = 90L * 24 * 60 * 60 * 1000

    const val DRILL_TITLE: String = "Backup check reminder"
    const val DRILL_SUBTITLE: String =
        "Every 90 days, check you can still find your recovery phrase."
    const val DRILL_DUE_LINE: String =
        "Time for a backup check — confirm you can still find your recovery phrase."
    const val DRILL_ACTION_LABEL: String = "Check backup"

    fun drillEnabled(prefs: SharedPreferences): Boolean =
        runCatching { prefs.getBoolean(KEY_DRILL_ENABLED, false) }
            .getOrDefault(false)

    fun setDrillEnabled(prefs: SharedPreferences, enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DRILL_ENABLED, enabled).apply()
    }

    /**
     * Due only when opted in, the backup is VERIFIED with a
     * recorded quiz pass, and that pass is at least one
     * interval old. No timestamp (pre-B4b vault) is never due —
     * the drill cannot invent a last-check date; completing
     * one drill from Settings stamps the record.
     */
    fun drillDue(
        enabled: Boolean,
        backupState: WalletBackupState?,
        verifiedAtMs: Long,
        nowMs: Long,
    ): Boolean {
        if (!enabled) return false
        if (backupState != WalletBackupState.VERIFIED) return false
        if (verifiedAtMs <= 0L) return false
        return nowMs - verifiedAtMs >= DRILL_INTERVAL_MS
    }
}

/**
 * BUGFIX B4b (DSGN-295): the onboarding seen-latch, bound.
 * The latch records WHEN the words were first revealed; the
 * continue gate needs the reveal to have stood for at least
 * [MIN_SEEN_MS] (a tap-through in under two seconds has not
 * copied twelve words) and the quiz pass is timestamped into
 * the vault payload (WalletSecrets.backupVerifiedAtMs). A
 * backup that is not VERIFIED re-prompts through
 * [BackupReminderPolicy]'s ladder — [repromptRequired] is
 * that binding stated as one decision.
 */
object OnboardingLatchPolicy {

    const val MIN_SEEN_MS: Long = 2_000L

    /** Continue is allowed once seen and the minimum stood. */
    fun canContinue(seenAtMs: Long?, nowMs: Long): Boolean {
        val seenAt = seenAtMs ?: return false
        return nowMs - seenAt >= MIN_SEEN_MS
    }

    /** An unverified backup always re-prompts (the ladder). */
    fun repromptRequired(backupState: WalletBackupState?): Boolean =
        backupState == WalletBackupState.DEFERRED
}
