package com.bawa.wallet.ui

import com.bawa.wallet.chains.Chain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import java.math.BigInteger

/**
 * DEEP-LEVEL F-05 (ui-core): AppRoot's Send-entry
 * preselection rules. Pre-fix, the bottom-tab click's
 * mega-reset cleared every overlay flag except `sendAsset`,
 * so a token page's preselected asset survived into a later
 * plain tab entry while every other plain-Send route
 * (Portfolio, search, contacts, scan) cleared it. These tests
 * pin the two entry shapes through the policy the tab click
 * and the token page now both route through — against the
 * pre-fix code they fail by construction (the policy did not
 * exist and the tab-entry behaviour it pins was absent).
 */
class TabEntryPolicyTest {

    private fun asset(symbol: String): AssetRow = AssetRow(
        chain = Chain.ETHEREUM,
        token = null,
        symbol = symbol,
        name = symbol,
        contract = null,
        rawBalance = BigInteger.ONE,
        decimals = 18,
        usdPrice = null,
        usdValue = null,
    )

    @Test
    fun plainTabEntryClearsATokenPagePreselection() {
        val preselected = asset("USDC")
        assertNull(TabEntryPolicy.sendAssetOnPlainTabEntry(preselected))
    }

    @Test
    fun plainTabEntryWithNoPreselectionStaysPlain() {
        assertNull(TabEntryPolicy.sendAssetOnPlainTabEntry(null))
    }

    @Test
    fun tokenPageEntryKeepsItsOwnAsset() {
        val pageAsset = asset("ETH")
        assertSame(pageAsset, TabEntryPolicy.sendAssetOnTokenPageEntry(pageAsset))
        assertEquals(
            pageAsset,
            TabEntryPolicy.sendAssetOnTokenPageEntry(pageAsset),
        )
    }

    @Test
    fun plainEntryAfterTokenPageEntryIsPlainAgain() {
        // The F-05 sequence itself: token page preselects,
        // then the user taps the Send tab directly — the
        // second entry is plain and must not inherit the
        // first entry's asset.
        val afterTokenPage = TabEntryPolicy.sendAssetOnTokenPageEntry(asset("DAI"))
        assertNull(TabEntryPolicy.sendAssetOnPlainTabEntry(afterTokenPage))
    }
}
