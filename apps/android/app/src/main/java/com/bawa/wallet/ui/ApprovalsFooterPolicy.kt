package com.bawa.wallet.ui

import com.bawa.wallet.approvals.TokenApprovalScan

/**
 * G12 (spec §6): the token page's approvals footer — first
 * applicable state wins, in this order: a flagged spender →
 * an unlimited approval → a previous risk event → no spenders
 * tracked → checking → unavailable → checked spenders.
 *
 * Flagged-spender and previous-risk inputs exist in the policy
 * because the precedence is the spec's, but production passes
 * null for both: the app holds no risk feed and records no
 * per-token risk history, and inventing either would fabricate
 * a safety signal. What ships live is unlimited → no spenders
 * → checking → unavailable → checked, all from the token's own
 * scan (ApprovalsService.scanToken).
 */
object ApprovalsFooterPolicy {

    sealed interface Footer {
        data class Flagged(val spenderDisplay: String) : Footer
        data class Unlimited(val count: Int, val firstDisplay: String) : Footer
        data class PreviousRisk(val spenderDisplay: String) : Footer
        data object NoSpendersTracked : Footer
        data object Checking : Footer
        data object Unavailable : Footer
        data class Checked(val activeCount: Int, val observedCount: Int) : Footer
    }

    /** How a spender is named in the footer: its known label, else its shortened address. */
    fun spenderDisplay(label: String?, address: String): String =
        label ?: TokenIdentityPolicy.shortContract(address)

    fun footer(
        checking: Boolean,
        scan: TokenApprovalScan?,
        flaggedDisplay: String? = null,
        previousRiskDisplay: String? = null,
    ): Footer {
        if (flaggedDisplay != null) return Footer.Flagged(flaggedDisplay)
        val ok = scan as? TokenApprovalScan.Ok
        if (ok != null) {
            val unlimited = ok.active.filter { it.unlimited }
            if (unlimited.isNotEmpty()) {
                return Footer.Unlimited(
                    count = unlimited.size,
                    firstDisplay = spenderDisplay(
                        unlimited.first().spenderLabel, unlimited.first().spender,
                    ),
                )
            }
        }
        if (previousRiskDisplay != null) return Footer.PreviousRisk(previousRiskDisplay)
        if (ok != null && ok.observedSpenders == 0) return Footer.NoSpendersTracked
        if (checking) return Footer.Checking
        if (scan is TokenApprovalScan.Failed) return Footer.Unavailable
        if (ok != null) return Footer.Checked(ok.active.size, ok.observedSpenders)
        // DEEP-FIX (DL-229): settled-but-never-started (not
        // checking, no scan result) fell through to Checking —
        // the footer claimed a check was running when none
        // was. It is a settled state: Unavailable.
        return Footer.Unavailable
    }

    fun footerText(footer: Footer): String = when (footer) {
        is Footer.Flagged -> "Flagged spender can move this token: ${footer.spenderDisplay}"
        is Footer.Unlimited ->
            if (footer.count == 1) {
                "Unlimited approval: ${footer.firstDisplay}"
            } else {
                "${footer.count} unlimited approvals"
            }
        is Footer.PreviousRisk -> "Previous risk: ${footer.spenderDisplay}"
        Footer.NoSpendersTracked -> "No spenders tracked"
        Footer.Checking -> "Approvals: checking…"
        Footer.Unavailable -> "Approvals unavailable"
        is Footer.Checked ->
            if (footer.activeCount == 0) {
                "No active approvals · ${footer.observedCount} spenders checked"
            } else if (footer.activeCount == 1) {
                "1 active approval · ${footer.observedCount} spenders checked"
            } else {
                "${footer.activeCount} active approvals · ${footer.observedCount} spenders checked"
            }
    }
}
