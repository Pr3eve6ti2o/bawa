package com.bawa.wallet.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * DEEP-LEVEL data/engine F1: the background refresh must hand the
 * account's tracked tokens to BalanceService — the pre-fix worker
 * called refresh(account) with the default empty token set, so the
 * 15-minute background pass only ever updated native balances.
 * These tests pin the worker's wiring (PortfolioRefreshRunner, the
 * seam doWork runs in both its shared-db and fallback-db branches)
 * with a fake token source and a fake refresh: whatever the source
 * yields is what the refresh receives, verbatim.
 */
class PortfolioRefreshWorkerTest {

    private val account = "0xabc0000000000000000000000000000000000001"

    @Test
    fun backgroundRefreshPassesTheTrackedTokensToTheRefresh() = runBlocking {
        val tracked = listOf(
            TokenRef(1, "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48", "USDC", 6),
            TokenRef(8453, "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913", "USDC", 6),
        )
        var seenAccount: String? = null
        var seenTokens: List<TokenRef>? = null
        val outcomes = PortfolioRefreshRunner.refresh(
            account = account,
            trackedRefs = { tracked },
            refresh = { acct, tokens ->
                seenAccount = acct
                seenTokens = tokens
                mapOf(1L to true, 8453L to true)
            },
        )
        assertEquals(account, seenAccount)
        assertEquals(tracked, seenTokens)
        assertEquals(mapOf(1L to true, 8453L to true), outcomes)
    }

    @Test
    fun backgroundRefreshPassesAnEmptyTrackedSetThroughUnchanged() = runBlocking {
        // An account that tracks no tokens: the empty set reaches
        // the refresh as-is — the runner neither invents tokens
        // nor substitutes a different default.
        var seenTokens: List<TokenRef>? = null
        PortfolioRefreshRunner.refresh(
            account = account,
            trackedRefs = { emptyList() },
            refresh = { _, tokens ->
                seenTokens = tokens
                emptyMap()
            },
        )
        assertEquals(emptyList<TokenRef>(), seenTokens)
    }
}
