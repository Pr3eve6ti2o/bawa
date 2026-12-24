package com.bawa.wallet.ui

import com.bawa.wallet.approvals.ApprovalEntry
import com.bawa.wallet.approvals.TokenApprovalScan
import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigInteger

/**
 * G12: the approvals footer's first-applicable precedence
 * (spec §6). Flagged / previous-risk are policy inputs the
 * precedence defines; production passes null for both (no
 * risk feed exists in the app) — the tests pin the order so
 * the day either input becomes sourceable, the precedence is
 * already the spec's.
 */
class ApprovalsFooterPolicyTest {

    private val diamond = "0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE"
    private val unknown = "0x9999999999999999999999999999999999999999"

    private fun entry(spender: String, label: String?, unlimited: Boolean) = ApprovalEntry(
        chainId = 8453,
        tokenContract = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
        tokenName = "USD Coin",
        tokenSymbol = "USDC",
        tokenDecimals = 6,
        spender = spender,
        spenderLabel = label,
        allowance = if (unlimited) BigInteger.ONE.shiftLeft(256) - BigInteger.ONE else BigInteger("5000000"),
        unlimited = unlimited,
    )

    private fun ok(observed: Int, vararg active: ApprovalEntry) =
        TokenApprovalScan.Ok(observed, active.toList())

    @Test
    fun flaggedBeatsUnlimited() {
        val footer = ApprovalsFooterPolicy.footer(
            checking = false,
            scan = ok(2, entry(diamond, "LI.FI Diamond", unlimited = true)),
            flaggedDisplay = "Bad Actor",
        )
        assertEquals(ApprovalsFooterPolicy.Footer.Flagged("Bad Actor"), footer)
    }

    @Test
    fun unlimitedNamesTheFirstSpender() {
        val footer = ApprovalsFooterPolicy.footer(
            checking = false,
            scan = ok(3, entry(diamond, "LI.FI Diamond", unlimited = true)),
        )
        assertEquals(
            ApprovalsFooterPolicy.Footer.Unlimited(1, "LI.FI Diamond"),
            footer,
        )
        assertEquals(
            "Unlimited approval: LI.FI Diamond",
            ApprovalsFooterPolicy.footerText(footer),
        )
    }

    @Test
    fun unlimitedFallsBackToTheShortenedAddress() {
        val footer = ApprovalsFooterPolicy.footer(
            checking = false,
            scan = ok(
                2,
                entry(unknown, null, unlimited = true),
                entry(diamond, "LI.FI Diamond", unlimited = true),
            ),
        )
        assertEquals(
            ApprovalsFooterPolicy.Footer.Unlimited(2, "0x99999999…99999999"),
            footer,
        )
        assertEquals("2 unlimited approvals", ApprovalsFooterPolicy.footerText(footer))
    }

    @Test
    fun previousRiskBeatsNoSpendersAndChecking() {
        val footer = ApprovalsFooterPolicy.footer(
            checking = true,
            scan = ok(0),
            previousRiskDisplay = "0x9999…9999",
        )
        assertEquals(ApprovalsFooterPolicy.Footer.PreviousRisk("0x9999…9999"), footer)
    }

    @Test
    fun noSpendersBeatsChecking() {
        val footer = ApprovalsFooterPolicy.footer(checking = true, scan = ok(0))
        assertEquals(ApprovalsFooterPolicy.Footer.NoSpendersTracked, footer)
        assertEquals("No spenders tracked", ApprovalsFooterPolicy.footerText(footer))
    }

    @Test
    fun checkingThenUnavailableThenChecked() {
        assertEquals(
            ApprovalsFooterPolicy.Footer.Checking,
            ApprovalsFooterPolicy.footer(checking = true, scan = null),
        )
        assertEquals(
            ApprovalsFooterPolicy.Footer.Unavailable,
            ApprovalsFooterPolicy.footer(checking = false, scan = TokenApprovalScan.Failed),
        )
        val checked = ApprovalsFooterPolicy.footer(
            checking = false,
            scan = ok(4, entry(diamond, "LI.FI Diamond", unlimited = false)),
        )
        assertEquals(ApprovalsFooterPolicy.Footer.Checked(1, 4), checked)
        assertEquals(
            "1 active approval · 4 spenders checked",
            ApprovalsFooterPolicy.footerText(checked),
        )
        val noneActive = ApprovalsFooterPolicy.footer(checking = false, scan = ok(4))
        assertEquals(
            "No active approvals · 4 spenders checked",
            ApprovalsFooterPolicy.footerText(noneActive),
        )
    }
}
