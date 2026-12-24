package com.bawa.wallet.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Price resilience (15 Dec 2026): typed HTTP failures,
 * Retry-After parsing, and the backoff schedule the price
 * fan-out cools down on.
 */
class MarketHttpTest {

    @Test
    fun retryAfterDeltaSeconds() {
        assertEquals(90_000L, MarketHttp.parseRetryAfterMillis("90", 1_000L))
        assertEquals(0L, MarketHttp.parseRetryAfterMillis("0", 1_000L))
        assertNull(MarketHttp.parseRetryAfterMillis(null, 1_000L))
        assertNull(MarketHttp.parseRetryAfterMillis("", 1_000L))
        assertNull(MarketHttp.parseRetryAfterMillis("-5", 1_000L))
        assertNull(MarketHttp.parseRetryAfterMillis("soon", 1_000L))
    }

    @Test
    fun retryAfterHttpDate() {
        // Wed, 01 Jan 2025 00:01:00 GMT is 60s after the epoch base below.
        val base = 1735689600000L // 2025-01-01T00:00:00Z
        assertEquals(
            60_000L,
            MarketHttp.parseRetryAfterMillis("Wed, 01 Jan 2025 00:01:00 GMT", base),
        )
        // A date in the past means retry now, never negative.
        assertEquals(
            0L,
            MarketHttp.parseRetryAfterMillis("Wed, 01 Jan 2025 00:01:00 GMT", base + 120_000L),
        )
    }

    @Test
    fun ensureSuccessThrowsTypedWithRetryAfterAndHostOnly() {
        MarketHttp.ensureSuccess(200, null, "https://api.dexscreener.com/x", 0L)
        try {
            MarketHttp.ensureSuccess(
                429, "30",
                "https://api.dexscreener.com/tokens/v1/ethereum/0xabc", 0L,
            )
            fail("expected HttpStatusException")
        } catch (e: HttpStatusException) {
            assertEquals(429, e.code)
            assertEquals(30_000L, e.retryAfterMillis)
            assertTrue(e.isRetryable)
            // Host only — the contract in the path never
            // reaches logs through the message.
            assertTrue(e.message!!.contains("api.dexscreener.com"))
            assertTrue(!e.message!!.contains("0xabc"))
        }
    }

    @Test
    fun backoffDoublesCapsAndHonoursRetryAfter() {
        assertEquals(5_000L, FetchBackoff.cooldownMillis(1, null))
        assertEquals(10_000L, FetchBackoff.cooldownMillis(2, null))
        assertEquals(20_000L, FetchBackoff.cooldownMillis(3, null))
        assertEquals(120_000L, FetchBackoff.cooldownMillis(10, null))
        // Server ask wins when longer…
        assertEquals(90_000L, FetchBackoff.cooldownMillis(1, 90_000L))
        // …but is capped so a broken header cannot mute prices.
        assertEquals(300_000L, FetchBackoff.cooldownMillis(1, 86_400_000L))
        // A shorter server ask never shortens the backoff.
        assertEquals(20_000L, FetchBackoff.cooldownMillis(3, 1_000L))
    }
}
