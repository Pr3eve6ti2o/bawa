package com.bawa.wallet.ui

import android.content.SharedPreferences
import java.math.BigDecimal

/**
 * PR-8 (pipeline plan 7.11 ADAPT): value-tiered step-up
 * authentication for signing. Above a user-set fiat
 * threshold, a signing needs a fresh proof — wallet
 * password, plus biometric when this vault has a biometric
 * device key enrolled — before the signing funnel lets it
 * proceed. Everything here is the pure decision; the
 * ViewModel's requireStepUp (beside S6-2's requireSignable)
 * is the enforcement, and the challenge itself is the
 * AppRoot-level StepUpChallengeDialog.
 *
 * Posture rules, all deliberate:
 * - DEFAULT ON (Q2, Bawa, 7 Dec 2026 — PR-8 shipped it
 *   default OFF as the plan's assumption; his answer flipped
 *   the one default, no redesign). The default governs only
 *   the no-stored-preference case: a user who explicitly
 *   toggled the setting keeps their stored value either way.
 *   With the setting off, or a signing at or below the
 *   threshold, nothing in any signing path changes at all.
 * - The comparison is in US dollars, because every price
 *   this app reads is USD-derived; the threshold is stored
 *   as a USD figure and Settings labels it as one.
 * - "Above" is strict: a signing priced exactly at the
 *   threshold does not step up.
 * - THE UNPRICEABLE RULE: when the step-up is enabled and
 *   a value-bearing signing's fiat value cannot be priced
 *   by the app, the step-up IS required. A user who opted
 *   into extra proof for large signings must not have that
 *   proof silently skipped just because a price feed had
 *   no answer; the cost of the rule is an occasional
 *   challenge on an unpriced signing, never a silent pass.
 * - Signings that move no priced value by nature (message
 *   signatures, NFT transfers, approval revokes, stake
 *   exits back to the user's own account) are
 *   [StepUpValue.NotApplicable]: no fiat value exists for
 *   them in this app, and the tier does not pretend one
 *   does. Their own gates (B17/B18) are
 *   untouched.
 * - A completed challenge grants ONE signing, inside a
 *   short freshness window; the funnel consumes the grant
 *   as it passes, so a grant can never be replayed for a
 *   second signing or sit valid indefinitely.
 * - The step-up only ever ADDS a proof. It is checked
 *   after requireSignable's refusals and removes, weakens
 *   or bypasses no existing gate.
 */
data class StepUpSettings(
    // Q2 (Bawa, 7 Dec 2026): default ON — see the
    // posture rules above. Only the unset case reads this.
    val enabled: Boolean = true,
    val thresholdUsd: BigDecimal = StepUpPolicy.DEFAULT_THRESHOLD_USD,
    // BUGFIX B2 (CORE-038): opt-in check on EVERY send,
    // whatever the amount. Default OFF — the shipped
    // behaviour is unchanged until the user turns it on.
    val everySend: Boolean = false,
    // BUGFIX B4b (WB-30): opt-in daily cap. Default OFF —
    // shipped behaviour unchanged. When on, priced signings
    // that would take today's total over [dailyCapUsd] need
    // the step-up check as an override, whatever the
    // threshold tier says.
    val dailyCapEnabled: Boolean = false,
    val dailyCapUsd: BigDecimal = StepUpPolicy.DEFAULT_DAILY_CAP_USD,
)

/** What the funnel knows about the signing's fiat value. */
sealed interface StepUpValue {
    /** The prepared intent's fiat value, priced by the app. */
    data class Priced(val usd: BigDecimal) : StepUpValue

    /** Value-bearing, but the app could not price it. */
    data object Unpriceable : StepUpValue

    /** No priced value moves by nature (see the rules above). */
    data object NotApplicable : StepUpValue
}

/**
 * One in-flight challenge, held by the ViewModel and
 * rendered by the AppRoot dialog. [biometricRequired] is
 * decided when the challenge is raised: it is true exactly
 * when this vault has a biometric device key enrolled —
 * the same condition that makes biometric unlock available
 * (WalletViewModel.hasDeviceUnlock). A vault without one
 * is challenged on the password alone, and the dialog
 * says so; requiring a biometric the wallet cannot offer
 * would brick above-threshold signing for that user.
 */
data class StepUpChallengeState(
    val action: String,
    val biometricRequired: Boolean,
    // RETEST10H SA-08: the value this challenge was raised for;
    // the grant it mints is bound to action + this value.
    val value: StepUpValue = StepUpValue.Unpriceable,
    val passwordDone: Boolean = false,
    val biometricDone: Boolean = false,
)

object StepUpPolicy {

    const val KEY_ENABLED: String = "step_up_enabled"
    const val KEY_EVERY_SEND: String = "step_up_every_send"
    const val KEY_THRESHOLD_USD: String = "step_up_threshold_usd"
    const val KEY_DAILY_CAP_ENABLED: String = "step_up_daily_cap_enabled"
    const val KEY_DAILY_CAP_USD: String = "step_up_daily_cap_usd"
    const val KEY_DAILY_SPENT_DATE: String = "step_up_daily_spent_date"
    const val KEY_DAILY_SPENT_USD: String = "step_up_daily_spent_usd"

    val DEFAULT_THRESHOLD_USD: BigDecimal = BigDecimal("1000")

    val DEFAULT_DAILY_CAP_USD: BigDecimal = BigDecimal("2000")

    /** The daily caps Settings offers, ascending, in USD. */
    val DAILY_CAP_OPTIONS_USD: List<BigDecimal> = listOf(
        BigDecimal("250"),
        BigDecimal("500"),
        BigDecimal("1000"),
        BigDecimal("2000"),
        BigDecimal("5000"),
    )

    const val DAILY_CAP_TITLE: String = "Daily sending cap"

    /**
     * RETEST10H SA-21: counting is attempt-based by design —
     * spend is recorded when the signing funnel passes
     * (requireStepUp), before broadcast, so a failed broadcast
     * and its retry each count. That is the stricter/safer
     * direction for a cap (it can only demand the extra check
     * sooner, never let value slip past uncounted, and there
     * is no single broadcast-success hook across every chain
     * path to move it to). The subtitle now says so plainly
     * instead of leaving retry double-counting implicit.
     */
    const val DAILY_CAP_SUBTITLE: String =
        "Over the cap, the extra check is required first. " +
            "Each confirmed attempt counts toward today, " +
            "even if it doesn't go through — a retry counts again."
    const val DAILY_CAP_LABEL: String = "Cap per day (US dollars)"

    /** The thresholds Settings offers, ascending, in USD. */
    val THRESHOLD_OPTIONS_USD: List<BigDecimal> = listOf(
        BigDecimal("100"),
        BigDecimal("500"),
        BigDecimal("1000"),
        BigDecimal("5000"),
        BigDecimal("10000"),
    )

    /**
     * How long a completed challenge stays usable for its
     * one signing. The grant is consumed by the first
     * funnel pass that needed it; the window only covers
     * the gap between completing the check and re-confirming
     * on the review the user was already looking at.
     */
    const val FRESH_WINDOW_MS: Long = 60_000L

    const val REQUIRED_MESSAGE: String =
        "This signing needs the step-up check first. " +
            "Complete the check, then confirm again."

    const val SETTINGS_INTRO: String =
        "An extra proof before large signings, checked at the moment you sign. " +
            "It only ever adds a check — every existing safety gate still runs."

    const val SETTINGS_TOGGLE_TITLE: String = "Extra password for large payments"
    const val SETTINGS_TOGGLE_SUBTITLE: String =
        "Asks for your password (and fingerprint, if set up) first."

    const val SETTINGS_THRESHOLD_LABEL: String = "Above (US dollars)"

    const val EVERY_SEND_TITLE: String = "Check it's you for every send"
    const val EVERY_SEND_SUBTITLE: String =
        "Every send, whatever the amount."

    const val DIALOG_TITLE: String = "Step-up check"
    const val DIALOG_LINE: String =
        "Prove it's you to continue."
    const val DIALOG_PASSWORD_ONLY_LINE: String =
        "This wallet has no fingerprint unlock set up, so the check is your " +
            "wallet password alone."
    const val DIALOG_WRONG_PASSWORD: String =
        "That password is wrong — nothing was signed."

    /**
     * F-03: a stored threshold/cap is only ever one of the
     * offered options — Settings writes nothing else. A
     * corrupt pref ("1e1000000" parsed by raw BigDecimal)
     * used to load as an effectively infinite threshold,
     * silently disabling the step-up, and a later save()
     * expanded it via toPlainString. Anything not exactly
     * an offered option (plain-decimal grammar included)
     * reads as the default: fail toward MORE checking.
     */
    private fun storedOption(
        raw: String?,
        options: List<BigDecimal>,
        default: BigDecimal,
    ): BigDecimal {
        val parsed = raw?.let {
            com.bawa.wallet.qr.PlainDecimal.parse(it)
        } ?: return default
        return options.firstOrNull { it.compareTo(parsed) == 0 }
            ?: default
    }

    /** The option [value] names, or [default] — save-side
     *  twin of [storedOption], so toPlainString only ever
     *  writes a short offered figure. */
    private fun offeredOption(
        value: BigDecimal,
        options: List<BigDecimal>,
        default: BigDecimal,
    ): BigDecimal =
        options.firstOrNull { it.compareTo(value) == 0 } ?: default

    fun load(prefs: SharedPreferences): StepUpSettings = StepUpSettings(
        // Q2: the fallback is the default itself — a stored
        // value (an explicit toggle, either way) always wins
        // over it; only an absent key reads ON.
        enabled = prefs.getBoolean(KEY_ENABLED, true),
        thresholdUsd = storedOption(
            prefs.getString(KEY_THRESHOLD_USD, null),
            THRESHOLD_OPTIONS_USD, DEFAULT_THRESHOLD_USD,
        ),
        everySend = runCatching { prefs.getBoolean(KEY_EVERY_SEND, false) }
            .getOrDefault(false),
        dailyCapEnabled = runCatching {
            prefs.getBoolean(KEY_DAILY_CAP_ENABLED, false)
        }.getOrDefault(false),
        dailyCapUsd = storedOption(
            prefs.getString(KEY_DAILY_CAP_USD, null),
            DAILY_CAP_OPTIONS_USD, DEFAULT_DAILY_CAP_USD,
        ),
    )

    fun save(prefs: SharedPreferences, settings: StepUpSettings) {
        prefs.edit()
            .putBoolean(KEY_ENABLED, settings.enabled)
            .putString(
                KEY_THRESHOLD_USD,
                offeredOption(
                    settings.thresholdUsd,
                    THRESHOLD_OPTIONS_USD, DEFAULT_THRESHOLD_USD,
                ).toPlainString(),
            )
            .putBoolean(KEY_EVERY_SEND, settings.everySend)
            .putBoolean(KEY_DAILY_CAP_ENABLED, settings.dailyCapEnabled)
            .putString(
                KEY_DAILY_CAP_USD,
                offeredOption(
                    settings.dailyCapUsd,
                    DAILY_CAP_OPTIONS_USD, DEFAULT_DAILY_CAP_USD,
                ).toPlainString(),
            )
            .apply()
    }

    /**
     * The tier decision — see the posture rules above.
     * BUGFIX B2 (CORE-038): with [StepUpSettings.everySend]
     * on, every value-bearing signing checks, at any amount
     * and whether or not the threshold tier is enabled.
     * NotApplicable signings (messages, revokes) still do
     * not — this setting is about sends.
     */
    fun required(settings: StepUpSettings, value: StepUpValue): Boolean {
        if (settings.everySend && value !is StepUpValue.NotApplicable) {
            return true
        }
        if (!settings.enabled) return false
        return when (value) {
            is StepUpValue.Priced -> value.usd > settings.thresholdUsd
            StepUpValue.Unpriceable -> true
            StepUpValue.NotApplicable -> false
        }
    }

    /**
     * BUGFIX B4b (WB-30): does this signing need the step-up
     * check as a daily-cap override? Only when the cap is on.
     * A priced signing that takes today over the cap does; an
     * unpriceable value-bearing signing does too (the cap
     * cannot be verified for it — the unpriceable rule);
     * NotApplicable never does.
     */
    fun dailyCapOverrideRequired(
        settings: StepUpSettings,
        value: StepUpValue,
        spentTodayUsd: BigDecimal,
    ): Boolean {
        if (!settings.dailyCapEnabled) return false
        return when (value) {
            is StepUpValue.Priced ->
                spentTodayUsd + value.usd > settings.dailyCapUsd
            StepUpValue.Unpriceable -> true
            StepUpValue.NotApplicable -> false
        }
    }

    /**
     * F-03: the spent total saturates here — far above the
     * largest offered cap, so saturation still trips the
     * cap override, but toPlainString can never expand a
     * corrupt "1e1000000" pref (or an absurd feed price)
     * into a million-digit string.
     */
    private val SPENT_SATURATION_USD: BigDecimal =
        BigDecimal("1000000000000")

    /** Today's recorded total; a stale date reads as zero.
     *  A corrupt/absurd stored total saturates (above)
     *  rather than reading as zero — zero would silently
     *  reset the cap's counting. */
    fun spentToday(prefs: SharedPreferences, today: String): BigDecimal {
        if (prefs.getString(KEY_DAILY_SPENT_DATE, null) != today) {
            return BigDecimal.ZERO
        }
        val raw = prefs.getString(KEY_DAILY_SPENT_USD, null)
            ?: return BigDecimal.ZERO
        val parsed = com.bawa.wallet.qr.PlainDecimal.parse(raw)
            ?: return SPENT_SATURATION_USD
        return if (parsed > SPENT_SATURATION_USD) {
            SPENT_SATURATION_USD
        } else {
            parsed
        }
    }

    /** Adds a priced signing that passed the funnel to today.
     *  SA-21: attempt-counting — recorded pre-broadcast, so a
     *  failed attempt and its retry both count (see
     *  [DAILY_CAP_SUBTITLE], which states this to the user). */
    fun recordSpend(prefs: SharedPreferences, today: String, usd: BigDecimal) {
        if (usd.signum() <= 0) return
        val total = spentToday(prefs, today) + usd
        val capped = if (total > SPENT_SATURATION_USD) {
            SPENT_SATURATION_USD
        } else {
            total
        }
        // Scale bound too: an absurd tiny feed price
        // (1e-1000000) would expand toPlainString from the
        // other direction. CEILING so rounding never
        // undercounts against the cap.
        val bounded = if (capped.scale() > 18) {
            capped.setScale(18, java.math.RoundingMode.CEILING)
        } else {
            capped
        }
        prefs.edit()
            .putString(KEY_DAILY_SPENT_DATE, today)
            .putString(KEY_DAILY_SPENT_USD, bounded.toPlainString())
            .apply()
    }

    /**
     * RETEST10H SA-08: a completed challenge mints a grant bound
     * to the action and value it was raised for. A grant for a
     * small send must never authorise a different action or a
     * materially larger signing inside the freshness window.
     * Priced grants allow 2% price drift on re-confirm; an
     * unpriceable grant only covers the same action unpriceable.
     */
    data class Grant(
        val action: String,
        val value: StepUpValue,
        val grantedAtMs: Long,
    )

    fun grantCovers(grant: Grant?, action: String, value: StepUpValue, nowMs: Long): Boolean {
        if (grant == null || grant.action != action) return false
        if (!grantFresh(grant.grantedAtMs, nowMs)) return false
        return when (val granted = grant.value) {
            is StepUpValue.Priced -> when (value) {
                is StepUpValue.Priced ->
                    value.usd <= granted.usd.multiply(BigDecimal("1.02"))
                else -> false
            }
            StepUpValue.Unpriceable -> value is StepUpValue.Unpriceable
            StepUpValue.NotApplicable -> false
        }
    }

    /** A grant is fresh only inside the window, never from the future. */
    fun grantFresh(grantedAtMs: Long?, nowMs: Long): Boolean {
        val grantedAt = grantedAtMs ?: return false
        val age = nowMs - grantedAt
        return age in 0..FRESH_WINDOW_MS
    }

    /** Both legs done (biometric leg only when required). */
    fun challengeComplete(state: StepUpChallengeState): Boolean =
        state.passwordDone && (state.biometricDone || !state.biometricRequired)
}

/**
 * PR-8: thrown by the ViewModel's signing funnel when a
 * signing needs the step-up check and no fresh grant
 * exists. The funnel raises the challenge state before
 * throwing, so the AppRoot dialog is already on screen
 * when the review surfaces this message; completing the
 * check and confirming again is the only way through.
 * Nothing was signed when this is thrown.
 */
class StepUpRequiredException : IllegalStateException(StepUpPolicy.REQUIRED_MESSAGE)
