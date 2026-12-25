package com.bawa.wallet

import com.bawa.wallet.market.LiveChartPolicy
import com.bawa.wallet.net.HouseHttp
import com.bawa.wallet.swap.LifiStatus
import com.bawa.wallet.ui.ApprovalsCheck
import com.bawa.wallet.ui.FeeBand
import com.bawa.wallet.ui.FeeBandPolicy
import com.bawa.wallet.ui.FiatMoney
import com.bawa.wallet.ui.HomeStripPolicy
import com.bawa.wallet.ui.SectionFreshness
import com.bawa.wallet.ui.UnlockLockoutPolicy
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.BufferedSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.math.BigInteger

/**
 * Continuation batch 8: B7-02 (unlock lockout monotonic +
 * commit), B7-03 (HouseHttp call/write timeouts + capped
 * body reads at every house call site), B7-04 (future fetch
 * stamps are stale on every remaining leg). Safety numbers
 * unchanged: 5 failures, 30-second pause.
 */
class ContinuationBatch8Test {

    private fun mainFile(path: String): File = listOf(
        File("app/src/main/java/com/bawa/wallet/$path"),
        File("src/main/java/com/bawa/wallet/$path"),
    ).first { it.isFile }

    private fun mainRoot(): File = listOf(
        File("app/src/main/java/com/bawa/wallet"),
        File("src/main/java/com/bawa/wallet"),
    ).first { it.isDirectory }

    // ---- B7-02: lockout policy ----

    @Test
    fun lockoutClockForwardSameBootDoesNotSkipPause() {
        // Set at wall 1_000_000 / elapsed 500_000; 10 s later
        // the holder moves the wall clock forward an hour.
        // Monotonic leg still owes 20 s.
        assertEquals(
            20_000L,
            UnlockLockoutPolicy.remainingMillis(
                wallUntilMillis = 1_030_000L,
                elapsedUntilMillis = 530_000L,
                wallNowMillis = 1_000_000L + 3_600_000L,
                elapsedNowMillis = 510_000L,
            ),
        )
        // And it expires on monotonic time, not before.
        assertEquals(
            0L,
            UnlockLockoutPolicy.remainingMillis(
                1_030_000L, 530_000L, 4_600_000L, 530_000L,
            ),
        )
    }

    @Test
    fun lockoutClockBackSameBootDoesNotStretchPause() {
        // Wall clock moved back an hour mid-pause: still the
        // monotonic 20 s, never a fresh 30 s on re-entry.
        assertEquals(
            20_000L,
            UnlockLockoutPolicy.remainingMillis(
                wallUntilMillis = 1_030_000L,
                elapsedUntilMillis = 530_000L,
                wallNowMillis = 1_000_000L - 3_600_000L,
                elapsedNowMillis = 510_000L,
            ),
        )
    }

    @Test
    fun lockoutRebootFallsBackToWallClock() {
        // Reboot 10 s into the pause: elapsed restarted near
        // zero (before the set moment), wall leg owes 20 s.
        assertEquals(
            20_000L,
            UnlockLockoutPolicy.remainingMillis(
                wallUntilMillis = 1_030_000L,
                elapsedUntilMillis = 530_000L,
                wallNowMillis = 1_010_000L,
                elapsedNowMillis = 5_000L,
            ),
        )
        // Reboot long after expiry: no 30 s resurrection.
        assertEquals(
            0L,
            UnlockLockoutPolicy.remainingMillis(
                wallUntilMillis = 1_030_000L,
                elapsedUntilMillis = 530_000L,
                wallNowMillis = 9_000_000L,
                elapsedNowMillis = 5_000L,
            ),
        )
        // Legacy record (no monotonic leg): wall clock, capped.
        assertEquals(
            20_000L,
            UnlockLockoutPolicy.remainingMillis(
                1_030_000L, 0L, 1_010_000L, 5_000L,
            ),
        )
        assertEquals(
            UnlockLockoutPolicy.DURATION_MILLIS,
            UnlockLockoutPolicy.remainingMillis(
                1_030_000L, 0L, 1L, 5_000L,
            ),
        )
    }

    @Test
    fun lockoutCorruptStampsAreCappedOrIgnored() {
        // No lockout stored.
        assertEquals(
            0L,
            UnlockLockoutPolicy.remainingMillis(0L, 0L, 1_000L, 1_000L),
        )
        // Absurd monotonic deadline: unusable leg, wall decides.
        assertEquals(
            0L,
            UnlockLockoutPolicy.remainingMillis(
                0L, Long.MAX_VALUE, 1_000L, 1_000L,
            ),
        )
        // Negative monotonic deadline: wall decides.
        assertEquals(
            10_000L,
            UnlockLockoutPolicy.remainingMillis(
                11_000L, -5L, 1_000L, 1_000L,
            ),
        )
        assertEquals(5, UnlockLockoutPolicy.MAX_FAILURES)
        assertEquals(30_000L, UnlockLockoutPolicy.DURATION_MILLIS)
    }

    @Test
    fun lockoutAndWrapWritesCommitSynchronously() {
        val vm = mainFile("ui/WalletViewModel.kt").readText()
        // Both deadline legs are stored and read back.
        assertTrue(vm.contains("\"unlock_lockout_elapsed_until\""))
        assertTrue(vm.contains("UnlockLockoutPolicy.remainingMillis("))
        assertTrue(vm.contains("android.os.SystemClock.elapsedRealtime()"))
        // The four B7-02 writes (counter, deadline, wrap store,
        // wrap removal) plus clear commit; none of those blocks
        // still applies asynchronously.
        val lockoutBlock = vm.substring(
            vm.indexOf("fun recordFailedUnlock"),
            vm.indexOf("// ---------- wallet lifecycle"),
        )
        assertTrue(lockoutBlock.contains(".commit()"))
        assertFalse(lockoutBlock.contains(".apply()"))
        val wrapBlock = vm.substring(
            vm.indexOf("private fun wrapPasswordForOpen"),
            vm.indexOf("/** B16: password check"),
        )
        assertTrue(wrapBlock.contains(".commit()"))
        assertFalse(wrapBlock.contains(".apply()"))
        val switchBlock = vm.substring(
            vm.indexOf("fun setPasswordUnlockRequired"),
            vm.indexOf("private fun passwordWrapKey"),
        )
        assertTrue(switchBlock.contains(".commit()"))
        assertFalse(switchBlock.contains(".apply()"))
        // State flips only on a persisted write.
        assertTrue(switchBlock.contains("if (!persisted) return false"))
    }

    // ---- B7-03: HouseHttp timeouts + body caps ----

    @Test
    fun houseClientCarriesCallAndWriteTimeouts() {
        val client = HouseHttp.client(10, 30)
        assertEquals(10_000, client.connectTimeoutMillis)
        assertEquals(30_000, client.readTimeoutMillis)
        assertEquals(30_000, client.writeTimeoutMillis)
        // Total ceiling = connect + write + read.
        assertEquals(70_000, client.callTimeoutMillis)
        val short = HouseHttp.client(4, 4)
        assertEquals(4_000, short.writeTimeoutMillis)
        assertEquals(12_000, short.callTimeoutMillis)
    }

    @Test
    fun houseUserAgentAddedOnlyWhenAbsent() {
        // No call-site agent: house value is added.
        val bare = okhttp3.Request.Builder()
            .url("https://mainnet.base.org/")
            .build()
        assertEquals(
            HouseHttp.USER_AGENT,
            HouseHttp.withUserAgent(bare).header("User-Agent"),
        )
        // Call-site agent (e.g. MarketHttp) wins, untouched.
        val own = okhttp3.Request.Builder()
            .url("https://api.dexscreener.com/")
            .header("User-Agent", com.bawa.wallet.net.MarketHttp.USER_AGENT)
            .build()
        assertEquals(
            com.bawa.wallet.net.MarketHttp.USER_AGENT,
            HouseHttp.withUserAgent(own).header("User-Agent"),
        )
        // Client carries exactly the house interceptor.
        val client = HouseHttp.client(4, 4)
        assertEquals(1, client.interceptors.size)
    }

    @Test
    fun cappedBodyTextReadsUnderAndAtCap() {
        assertNull(HouseHttp.cappedBodyText(null, 10L))
        assertEquals(
            "hello",
            HouseHttp.cappedBodyText(
                "hello".toResponseBody("text/plain".toMediaType()), 5L,
            ),
        )
        assertEquals(
            "",
            HouseHttp.cappedBodyText(
                "".toResponseBody("application/json".toMediaType()), 5L,
            ),
        )
    }

    @Test
    fun cappedBodyTextRefusesOverCapDeclaredAndChunked() {
        // Declared length past the cap: refused up front.
        try {
            HouseHttp.cappedBodyText(
                "hello world".toResponseBody("text/plain".toMediaType()),
                5L,
            )
            fail("over-cap body must be refused")
        } catch (expected: HouseHttp.BodyTooLargeException) {
            // Generic message: no URL, no body text (SA-05).
            assertEquals("response too large", expected.message)
        }
        // Lying/chunked body: contentLength understates, the
        // running total still cuts it off.
        val lying = object : ResponseBody() {
            override fun contentType() = "text/plain".toMediaType()
            override fun contentLength(): Long = 1L
            override fun source(): BufferedSource =
                Buffer().writeUtf8("x".repeat(10_000))
        }
        try {
            HouseHttp.cappedBodyText(lying, 100L)
            fail("chunked over-cap body must be refused")
        } catch (expected: HouseHttp.BodyTooLargeException) {
            assertEquals("response too large", expected.message)
        }
        // It is an IOException: existing fetch-failure paths
        // (failover / runCatching) already handle it.
        assertTrue(
            java.io.IOException::class.java
                .isAssignableFrom(HouseHttp.BodyTooLargeException::class.java),
        )
    }

    @Test
    fun noUnboundedBodyReadRemainsInMain() {
        var cappedSites = 0
        mainRoot().walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val text = file.readText()
                assertFalse(
                    "${file.name} still reads a body unbounded",
                    text.contains("body?.string()") ||
                        text.contains("body!!.string()"),
                )
                cappedSites += text.split("cappedBodyText(").size - 1
            }
        // Batch4 consolidated every NFT leg read into one
        // socket-cancellable httpJson capped site, so the
        // site count fell while coverage grew; the guard
        // above (no unbounded read anywhere) is the pin.
        assertTrue("capped sites: $cappedSites", cappedSites >= 19)
        // Caps are ordered and sized for their service classes.
        assertTrue(HouseHttp.SMALL_BODY_BYTES < HouseHttp.STANDARD_BODY_BYTES)
        assertTrue(HouseHttp.STANDARD_BODY_BYTES < HouseHttp.LARGE_BODY_BYTES)
        assertEquals(16L * 1024 * 1024, HouseHttp.LARGE_BODY_BYTES)
    }

    // ---- B7-04: future stamps are stale ----

    @Test
    fun futureApprovalsCheckIsStaleNotClear() {
        val now = 1_000_000L
        val future = ApprovalsCheck.Result(
            unlimitedCount = 0,
            liveCount = 0,
            chainsChecked = 1,
            checkedAtMillis = now + 3_600_000L,
            complete = true,
        )
        assertTrue(HomeStripPolicy.approvalsRecheckDue(future, now))
        assertTrue(
            HomeStripPolicy.approvalsText(future, now)
                .startsWith("Last seen:"),
        )
        val model = HomeStripPolicy.model(
            pendingCount = 0,
            feeBand = FeeBand.UNAVAILABLE,
            feeChainName = "ETH",
            approvals = future,
            nowMillis = now,
        )
        assertFalse(model.approvalsClearInCheckedPairs)
        // A genuinely fresh clear check still clears.
        val fresh = future.copy(checkedAtMillis = now - 1_000L)
        assertFalse(HomeStripPolicy.approvalsRecheckDue(fresh, now))
        assertEquals(
            "None in checked pairs",
            HomeStripPolicy.approvalsText(fresh, now),
        )
    }

    @Test
    fun futureStampsAreStaleAcrossPolicies() {
        val now = 1_000_000L
        val future = now + 3_600_000L
        assertTrue(FiatMoney.isStale(future, now))
        assertFalse(FiatMoney.isStale(now - 1_000L, now))
        assertTrue(LiveChartPolicy.isStale(future, now))
        assertFalse(LiveChartPolicy.isStale(now - 1_000L, now))
        assertFalse(LiveChartPolicy.isStale(null, now))
        assertTrue(
            SectionFreshness.freshness(
                SectionFreshness.Section.PRICE, future, false, now,
            ) is SectionFreshness.Freshness.Stale,
        )
        assertEquals(
            SectionFreshness.Freshness.Fresh,
            SectionFreshness.freshness(
                SectionFreshness.Section.PRICE, now - 1_000L, false, now,
            ),
        )
        val totals = listOf(BigInteger("100"), BigInteger("100"))
        assertEquals(
            FeeBand.UNAVAILABLE,
            FeeBandPolicy.band(totals, future, now),
        )
        assertEquals(
            FeeBand.TYPICAL,
            FeeBandPolicy.band(totals, now - 1_000L, now),
        )
    }

    @Test
    fun futureTrackedSwapIsPrunedNotPolled() {
        val now = 1_000_000L
        val future = LifiStatus.Tracked(1L, "0xabc", "tool", now + 3_600_000L)
        val fresh = LifiStatus.Tracked(1L, "0xdef", "tool", now - 1_000L)
        val kept = LifiStatus.prune(listOf(future), fresh, now)
        assertEquals(listOf(fresh), kept)
        assertFalse(
            LifiStatus.Polling.shouldPoll(null, 0, future.notedAtMillis, now),
        )
        assertTrue(
            LifiStatus.Polling.shouldPoll(null, 0, fresh.notedAtMillis, now),
        )
    }

    @Test
    fun marketAndViewModelCachesUseFutureStampRule() {
        val market = mainFile("market/MarketService.kt").readText()
        // Exchange + OHLCV (memory+persistent) + volume-
        // delta + CoinGecko (memory+persistent) legs +
        // batch3 CoinGecko details cache.
        assertEquals(
            7,
            market.split("ChangeCache.isFresh(").size - 1,
        )
        assertFalse(market.contains("now - at < OHLCV_CACHE_MILLIS"))
        val vm = mainFile("ui/WalletViewModel.kt").readText()
        // Token/SPL security, approvals, PnL, NFT, trending,
        // batch3 token details.
        assertEquals(7, vm.split("ChangeCache.isFresh(").size - 1)
        val nft = mainFile("nft/NftService.kt").readText()
        assertTrue(nft.contains("ChangeCache.isFresh("))
        assertFalse(nft.contains("nowMs() - mintedAt < KEY_REMINT_MS"))
    }

    // ---- BATCH8 CRASH: More tab deterministic crash ----
    // 0.10.13 died on tapping More: FlowRow queried
    // minIntrinsicWidth of weighted HouseQuickAction
    // cells whose root is BoxWithConstraints (a
    // SubcomposeLayout; intrinsics unsupported ->
    // IllegalStateException). Fix: plain Row weighted
    // cells. This pin keeps the hazard shape out: no
    // file may combine a FlowRow with HouseQuickAction,
    // and More keeps its Row layout + quick-action tags.
    // Behavioural leg: MoreNavRegressionTest
    // (instrumented, real nav tap) + Maestro/manual nav
    // proof on the VM at delivery.

    @Test
    fun moreQuickActionsUsePlainRowNeverFlowRow() {
        val more = mainFile("ui/screens/More.kt").readText()
        assertFalse(more.contains("FlowRow("))
        assertFalse(more.contains("layout.FlowRow"))
        assertTrue(more.contains("Row("))
        assertTrue(more.contains("Modifier.weight(1f)"))
        assertTrue(more.contains("\"more-quick-actions\""))
        assertTrue(more.contains("\"more-receive\""))
        assertTrue(more.contains("\"more-scan\""))
        assertTrue(more.contains("\"more-activity\""))
        // The hazard is the combination, anywhere in main:
        // a FlowRow parent asking a BoxWithConstraints-
        // rooted HouseQuickAction for intrinsics. Pin the
        // shape: no HouseQuickAction call may sit inside
        // a FlowRow block (3,000-char window after the
        // FlowRow( opener; the 0.10.13 More block had it
        // ~300 chars in, every legitimate FlowRow in main
        // is >14k chars from the nearest quick action).
        val offenders = mutableListOf<String>()
        mainRoot().walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val text = file.readText()
                var from = 0
                while (true) {
                    val at = text.indexOf("FlowRow(", from)
                    if (at < 0) break
                    val window = text.substring(
                        at,
                        minOf(text.length, at + 3_000),
                    )
                    if (window.contains("HouseQuickAction(")) {
                        offenders += file.name
                    }
                    from = at + 1
                }
            }
        assertEquals(emptyList<String>(), offenders)
    }
}
