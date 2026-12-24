package com.bawa.wallet.prices

import com.bawa.wallet.chains.Chain
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * S8: portfolio 24h changes — the parse rule (base-side pairs
 * only, deepest liquidity wins), the piggyback on fetchPrices'
 * payload (zero extra requests), the 5-minute cache discipline
 * (WB-12 grouped fetch per window), and failure
 * leaving no figure (and no poisoned cache).
 *
 * Fixture is the real shape of DexScreener's batched
 * `latest/dex/tokens/{addresses}` response (priceChange values
 * are JSON numbers, and a pair may carry an empty priceChange).
 */
class PortfolioChangeTest {
    private val weth = "0xc02aaa39b223fe8d0a0e5c4f27ead9083c756cc2"
    private val usdc = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48"
    private val usdt = "0xdac17f958d2ee523a2206206994597c13d831ec7"

    private fun fixtureRoot(): JsonObject {
        val text = javaClass.classLoader!!.getResource("dex-tokens-batch-changes.json")!!.readText()
        return Json.parseToJsonElement(text).jsonObject
    }

    @Test
    fun parseChangesTrustsOnlyBaseSidePairs() {
        val changes = PriceService.parseChanges(
            fixtureRoot(),
            setOf(1L to weth, 1L to usdc, 1L to usdt),
        )
        // WETH is base in two Ethereum pairs: the deeper one (5M,
        // h24 = 2.34) wins over the shallow one (1M, h24 = 1.11).
        assertEquals(0, BigDecimal("2.34").compareTo(changes[1L to weth]))
        // USDC's deepest base-side pair carries an empty
        // priceChange — no figure, not a fabricated 0.
        assertFalse(changes.containsKey(1L to usdc))
        // USDT appears only as a QUOTE token (the DAI pair's -7.77
        // describes DAI, its base). It must not leak onto USDT.
        assertFalse(changes.containsKey(1L to usdt))
        // The Base-chain WETH pair (h24 = 55.55) must not leak
        // into the Ethereum key.
        assertEquals(1, changes.size)
    }

    @Test
    fun changeCacheFreshnessBoundary() {
        val ttl = ChangeCache.TTL_MS
        assertFalse(ChangeCache.isFresh(0L, 1_000L, ttl))
        assertTrue(ChangeCache.isFresh(1_000L, 1_000L + ttl - 1, ttl))
        assertFalse(ChangeCache.isFresh(1_000L, 1_000L + ttl, ttl))
    }

    @Test
    fun fetchPricesStashServesFetchChangesWithNoExtraRequest() = runBlocking {
        val calls = AtomicInteger(0)
        val service = PriceService(getElement = {
            calls.incrementAndGet()
            fixtureRoot()
        })
        val contracts = setOf(1L to weth, 1L to usdc)
        service.fetchPrices(listOf(Chain.ETHEREUM), contracts)
        // WB-12: one contract per request — WETH + USDC is
        // two single-contract calls, never one batch list.
        assertEquals(2, calls.get())
        val changes = service.fetchChanges(listOf(Chain.ETHEREUM), contracts)
        // Served from the stash — no extra calls.
        assertEquals(2, calls.get())
        assertEquals(0, BigDecimal("2.34").compareTo(changes[1L to weth]))
        // The native view of the same wrapped-native change.
        assertEquals(0, BigDecimal("2.34").compareTo(changes[1L to PriceService.NATIVE_KEY]))
        assertFalse(changes.containsKey(1L to usdc))
    }

    @Test
    fun coldFetchChangesIsOneGroupedFetchPerWindow() = runBlocking {
        val calls = AtomicInteger(0)
        val now = AtomicLong(1_000_000L)
        val service = PriceService(
            getElement = {
                calls.incrementAndGet()
                fixtureRoot()
            },
            nowMillis = { now.get() },
        )
        val contracts = setOf(1L to weth)
        service.fetchChanges(listOf(Chain.ETHEREUM), contracts)
        assertEquals(1, calls.get())
        // Same window: cache hit, no second call.
        service.fetchChanges(listOf(Chain.ETHEREUM), contracts)
        assertEquals(1, calls.get())
        // Past the 5-minute window: exactly one more fetch.
        now.addAndGet(ChangeCache.TTL_MS + 1)
        service.fetchChanges(listOf(Chain.ETHEREUM), contracts)
        assertEquals(2, calls.get())
    }

    @Test
    fun failedFetchLeavesNoFigureAndDoesNotPoisonTheCache() = runBlocking {
        val calls = AtomicInteger(0)
        val now = AtomicLong(1_000_000L)
        var failing = true
        val service = PriceService(
            getElement = {
                calls.incrementAndGet()
                if (failing) throw IllegalStateException("DexScreener HTTP 429")
                fixtureRoot()
            },
            nowMillis = { now.get() },
        )
        val contracts = setOf(1L to weth)
        val first = runCatching {
            service.fetchChanges(listOf(Chain.ETHEREUM), contracts)
        }
        assertTrue(first.isFailure)
        // Price resilience (15 Dec 2026) audit note: this
        // pin previously asserted an immediate network
        // retry — the exact re-fire-against-a-rate-limiter
        // defect. Now the failure starts a backoff
        // cooldown: an immediate call short-circuits with a
        // typed 429 and zero network touches…
        failing = false
        val duringCooldown = runCatching {
            service.fetchChanges(listOf(Chain.ETHEREUM), contracts)
        }
        assertTrue(duringCooldown.isFailure)
        assertEquals(1, calls.get())
        // …and the failure stored nothing: past the
        // cooldown the next call retries the network
        // (call count rises) and now succeeds.
        now.addAndGet(60_000L)
        val second = service.fetchChanges(listOf(Chain.ETHEREUM), contracts)
        assertEquals(2, calls.get())
        assertEquals(0, BigDecimal("2.34").compareTo(second[1L to weth]))
    }
}
