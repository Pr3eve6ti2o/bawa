package com.bawa.wallet.send

import java.io.IOException
import java.io.InterruptedIOException
import java.math.BigDecimal
import java.math.RoundingMode
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * B17 safety-gate policy layer (pure logic, unit-tested). The policies
 * are the ones verified at source level in the wave-2 deep research
 * (research-top-wallets/deep-b17b18/), principally Uniswap's Blockaid
 * failure taxonomy and Edge's fee-share rule.
 */

/** How a security check failed — decides whether the user may proceed. */
enum class FailureKind {
    /** The failure is about the request, not the network: timeout, any
     *  HTTP error status, an unusable/empty result, a check that never
     *  ran. The gate treats the check as FAILED and requires an explicit
     *  acknowledgement before proceeding (Uniswap/Blockaid policy). */
    PERMANENT,

    /** A status-less connection failure (DNS, connect refused, reset):
     *  the service simply could not be reached. Informational only —
     *  the user is told the check did not run and may continue. */
    TRANSIENT,
}

object FailureTaxonomy {
    /** Any HTTP error status is permanent (413/429/5xx/other 4xx alike). */
    fun classifyHttp(statusCode: Int): FailureKind = FailureKind.PERMANENT

    /** A response that arrived but could not be used (empty body, token
     *  not indexed, malformed payload) is a permanent failure: the check
     *  ran and produced nothing the gate may trust. */
    fun classifyUnusableResult(): FailureKind = FailureKind.PERMANENT

    fun classifyError(e: Throwable): FailureKind = when (e) {
        // Timeouts are permanent: a dapp or a hostile network path can
        // aim them at a victim, so they must not read as "probably fine".
        is SocketTimeoutException -> FailureKind.PERMANENT
        is InterruptedIOException -> FailureKind.PERMANENT
        // Genuine connection failures carry no HTTP status: transient.
        is UnknownHostException -> FailureKind.TRANSIENT
        is ConnectException -> FailureKind.TRANSIENT
        // Unknown errors default to permanent (fail-closed).
        is IOException -> FailureKind.PERMANENT
        else -> FailureKind.PERMANENT
    }
}

/**
 * Fee-share warning (Edge's exact rule, verified in their code):
 * warn when the network fee is worth more than $0.01 AND is at least
 * 5% of the amount being moved. Warn-only — it never blocks.
 */
object FeeShare {
    private val MIN_FEE_USD = BigDecimal("0.01")
    private val SHARE = BigDecimal("0.05")

    fun warns(feeUsd: BigDecimal?, amountUsd: BigDecimal?): Boolean {
        if (feeUsd == null || amountUsd == null) return false
        if (feeUsd <= MIN_FEE_USD) return false
        if (amountUsd.signum() <= 0) return false
        val share = feeUsd.divide(amountUsd, 6, RoundingMode.HALF_UP)
        return share >= SHARE
    }

    /** Fee as a percentage of the amount, for display ("7.3%"). */
    fun percentText(feeUsd: BigDecimal, amountUsd: BigDecimal): String {
        if (amountUsd.signum() <= 0) return "—"
        val pct = feeUsd.divide(amountUsd, 4, RoundingMode.HALF_UP).multiply(BigDecimal(100))
        return pct.setScale(1, RoundingMode.HALF_UP).toPlainString() + "%"
    }
}

/**
 * Defense System (B17, Unstoppable's packaging): the wallet's checks
 * are named, individually toggleable, and default ON. A check that is
 * off is never silently run — the review screens say it is off.
 * Keys live in the "wallet-settings" SharedPreferences.
 */
object DefenseSettings {
    const val KEY_SCREENING = "defense_screening"   // GoPlus token/recipient screening
    const val KEY_CALLDATA = "defense_calldata"     // pre-sign calldata verification (swaps)
    const val KEY_RELATIONSHIP = "defense_relationship" // recipient history/relationship banner
    // W2C2: the trusted-address allowlist mode — opt-in, default
    // OFF (the B17 toggles above default on; this mode is a
    // user-chosen strictness, so it starts off and the send
    // pipeline is byte-for-byte today's until it is enabled).
    const val KEY_ALLOWLIST = "defense_allowlist"

    const val KEY_GATE_SEND = "scam_gate_send"     // first-use scam gate, per surface
    const val KEY_GATE_SWAP = "scam_gate_swap"
    const val KEY_GATE_REVEAL = "scam_gate_reveal"

    // B18: user-set price-impact ceiling (Tonkeeper's stops shape).
    const val KEY_IMPACT_CEILING = "impact_ceiling_pct"
    const val DEFAULT_IMPACT_CEILING = 30
    val IMPACT_CEILING_STOPS = listOf(10, 20, 30, 50)

    // G5: the last screen that actually ran — the Defense
    // report's "last result". Written only when a screen runs
    // (Send prepare: the token screen on token sends, the
    // recipient screen on native sends — G5 addendum);
    // absent keys mean no screen has run yet, and the report
    // says exactly that.
    const val KEY_LAST_SCREEN_AT = "defense_last_screen_at"
    const val KEY_LAST_SCREEN_LEVEL = "defense_last_screen_level"
    const val KEY_LAST_SCREEN_FLAGS = "defense_last_screen_flags"
    const val KEY_LAST_SCREEN_FAILURE = "defense_last_screen_failure"
}

/**
 * G5 + addendum: the single mapping from a screen that ran to
 * the values stored under [DefenseSettings]' last-screen keys.
 * Both Send paths (token screen, native recipient screen) write
 * through [entryFor], so the recording semantics cannot drift
 * between them: level by name, flags joined ", ", the failure
 * kind by name — or "" when the screen produced a verdict.
 * A failed screen records its failure; nothing here can turn
 * a failure into a pass.
 */
object DefenseRecording {

    data class Entry(
        val atMillis: Long,
        val level: String,
        val flags: String,
        val failure: String,
    )

    fun entryFor(result: ScreenResult, atMillis: Long): Entry = Entry(
        atMillis = atMillis,
        level = result.level.name,
        flags = result.flags.joinToString(", "),
        failure = result.failure?.name ?: "",
    )
}
