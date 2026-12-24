package com.bawa.wallet.accounting

import android.content.Context
import android.content.SharedPreferences
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.data.AppDatabase
import com.bawa.wallet.data.BalanceEntity
import com.bawa.wallet.data.HistoryEntity
import com.bawa.wallet.history.BlockscoutClient
import com.bawa.wallet.history.HistoryService
import com.bawa.wallet.market.MarketService
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.math.BigInteger
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * G30: the AccountingService pipeline end to end at JVM level —
 * the Q6 crawl over a fake Blockscout (two pages), conversion,
 * ESTIMATED pricing from a fake GeckoTerminal daily series, the
 * FIFO rebuild, and the journal/backfill interaction rules
 * (dedupe, fee fill, failed-broadcast correction).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AccountingServiceTest {

    private val acct = "0x1111111111111111111111111111111111111111"
    private val other = "0x2222222222222222222222222222222222222222"
    private val weth = "0x4200000000000000000000000000000000000006"
    private val wethKey = "8453:$weth"
    private val nativeKey = "8453:native"

    private lateinit var db: AppDatabase
    private lateinit var prefs: SharedPreferences
    private lateinit var service: AccountingService

    // The buy lands at noon UTC on 2026-01-10; its day's close is 2000.
    private val buyDay: LocalDate = LocalDate.of(2026, 1, 10)
    private val buyDayStartSec: Long = buyDay.atStartOfDay(ZoneOffset.UTC).toEpochSecond()
    private val buyTsMillis: Long = (buyDayStartSec + 12 * 3600) * 1000

    private fun json(text: String): JsonObject =
        Json.parseToJsonElement(text).let { it as JsonObject }

    private fun jsonElement(text: String): JsonElement = Json.parseToJsonElement(text)

    private fun blockscoutFake(): BlockscoutClient = BlockscoutClient { url ->
        when {
            url.contains("token-transfers") -> json(
                """{"items":[
                    {"transaction_hash":"0xbuy","timestamp":"2026-01-10T12:00:00.000Z",
                     "from":{"hash":"$other"},"to":{"hash":"$acct"},
                     "token":{"address_hash":"$weth","symbol":"WETH","decimals":18},
                     "total":{"value":"2000000000000000000","decimals":18},
                     "method":"transfer"}
                ],"next_page_params":null}"""
            )
            url.contains("block_number=5") -> json("""{"items":[],"next_page_params":null}""")
            url.contains("/transactions") -> json(
                """{"items":[],"next_page_params":{"block_number":5,"index":0,"items_count":50}}"""
            )
            else -> json("""{"items":[],"next_page_params":null}""")
        }
    }

    // QA2FIX verification repair (recorded in
    // branches/QA2FIX-fixes.md): QA2-003 added a second
    // MarketService constructor parameter, so the trailing
    // lambda no longer binds to getElement — named here.
    private fun marketFake(): MarketService = MarketService(getElement = { url ->
        when {
            url.contains("ohlcv/day") -> jsonElement(
                """{"data":{"attributes":{"ohlcv_list":[
                    [$buyDayStartSec,1900,2100,1800,2000,12345]
                ]}}}"""
            )
            url.contains("token-pairs") -> jsonElement(
                """[{"chainId":"base","dexId":"uniswap","pairAddress":"0xpair",
                    "priceUsd":"2500","priceNative":"2500",
                    "baseToken":{"address":"$weth","symbol":"WETH"},
                    "quoteToken":{"address":"0x833589fcd6edb6e08f4c7c32d4f71b54bda02913","symbol":"USDC"},
                    "liquidity":{"usd":1000000},"volume":{"h24":5000},
                    "priceChange":{"h24":"1.0"},"txns":{"h24":{"buys":3,"sells":2}}}]"""
            )
            else -> jsonElement("{}")
        }
    })

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addMigrations(*com.bawa.wallet.data.ALL_MIGRATIONS)
            .build()
        prefs = context.getSharedPreferences("acct-test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        service = AccountingService(
            db, HistoryService(db, blockscoutFake()), marketFake(), prefs,
        )
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun backfillPricesFromDailyCloseAndRebuildsFullEstimated() = runBlocking {
        db.balanceDao().upsertAll(
            listOf(BalanceEntity(8453, acct, weth, "WETH", 18, "2000000000000000000", 1)),
        )
        val report = service.loadPool(
            account = acct, chain = Chain.BASE, assetKey = wethKey,
            balanceRaw = BigInteger("2000000000000000000"), decimals = 18,
            ownAddresses = setOf(acct), currentPriceUsd = BigDecimal("2500"),
        )
        assertEquals(CoverageState.FULL_ESTIMATED, report.unrealisedCoverage)
        assertEquals(BigInteger("2000000000000000000"), report.knownQtyRaw)
        assertTrue(report.unrealisedGainUsd!!.compareTo(BigDecimal("1000")) == 0)
        // The stored event carries the ESTIMATED tier and the day's close.
        val events = db.accountingDao().eventsForAccountChain(acct, 8453)
        assertEquals(1, events.size)
        assertEquals("ESTIMATED", events[0].priceTier)
        assertEquals("2000", events[0].unitPriceUsd)
        // The derived lot persisted.
        val lots = db.accountingDao().lotsForPool(acct, wethKey)
        assertEquals(1, lots.size)
        assertEquals("2000000000000000000", lots[0].amountRaw)
        // The crawl ran once: its marker is written.
        assertTrue(prefs.getString("acct_crawl_v1_${acct}_8453", null) != null)
        assertEquals(buyTsMillis, events[0].timestampMillis)
    }

    @Test
    fun journalSendIsNotDuplicatedByBackfillAndLearnsItsFee() = runBlocking {
        service.recordJournal(
            JournalEvents.send(
                account = acct, family = Family.EVM, chainId = 8453, txHash = "0xsend",
                timestampMillis = buyTsMillis, assetKey = nativeKey,
                amountRaw = BigInteger("500000000000000000"),
                unitPriceUsd = BigDecimal("2500"), recipientIsOwnAccount = false,
            )
        )
        // The same transaction lands in the history corpus, with its fee.
        db.historyDao().upsertAll(
            listOf(
                HistoryEntity(
                    chainId = 8453, account = acct, entryKey = "0xsend", hash = "0xsend",
                    timestampMillis = buyTsMillis, fromAddr = acct, toAddr = other,
                    valueRaw = "500000000000000000", feeWei = "21000000000000",
                    status = "ok", method = null, kind = "TX",
                    tokenContract = null, tokenSymbol = null, tokenDecimals = null,
                ),
            ),
        )
        service.loadPool(
            account = acct, chain = Chain.BASE, assetKey = nativeKey,
            balanceRaw = BigInteger.ZERO, decimals = 18,
            ownAddresses = setOf(acct), currentPriceUsd = BigDecimal("2500"),
        )
        val events = db.accountingDao().eventsForTx(acct, 8453, "0xsend")
        assertEquals(1, events.size)
        val stored = events[0]
        assertEquals("DISPOSE", stored.kind)
        assertEquals("EXACT", stored.priceTier) // never downgraded by backfill
        assertEquals("2500", stored.unitPriceUsd)
        assertEquals("21000000000000", stored.feeAmountRaw) // filled from history
    }

    @Test
    fun failedBroadcastJournalLegsAreCorrectedByTheChain() = runBlocking {
        service.recordJournal(
            JournalEvents.send(
                account = acct, family = Family.EVM, chainId = 8453, txHash = "0xrevert",
                timestampMillis = buyTsMillis, assetKey = nativeKey,
                amountRaw = BigInteger("500000000000000000"),
                unitPriceUsd = BigDecimal("2500"), recipientIsOwnAccount = false,
            )
        )
        db.historyDao().upsertAll(
            listOf(
                HistoryEntity(
                    chainId = 8453, account = acct, entryKey = "0xrevert", hash = "0xrevert",
                    timestampMillis = buyTsMillis, fromAddr = acct, toAddr = other,
                    valueRaw = "500000000000000000", feeWei = "21000000000000",
                    status = "error", method = null, kind = "TX",
                    tokenContract = null, tokenSymbol = null, tokenDecimals = null,
                ),
            ),
        )
        service.loadPool(
            account = acct, chain = Chain.BASE, assetKey = nativeKey,
            balanceRaw = BigInteger.ZERO, decimals = 18,
            ownAddresses = setOf(acct), currentPriceUsd = BigDecimal("2500"),
        )
        val events = db.accountingDao().eventsForTx(acct, 8453, "0xrevert")
        // The reverted send's value leg is gone; only its fee remains.
        assertEquals(1, events.size)
        assertEquals("FEE_ONLY", events[0].kind)
    }

    @Test
    fun pendingBroadcastJournalLegsAreNotCorrectedAway() = runBlocking {
        // JOB5-WAVE1A (F-01): the missing pending-status fixture
        // (tests-unit §4). While the send is still PENDING in
        // the corpus, the failed-broadcast correction must not
        // fire: the pre-fix `status != "ok"` predicate deleted
        // the journal's EXACT-priced DISPOSE leg, and the leg
        // later came back only as ESTIMATED/UNKNOWN backfill —
        // the exact cost basis was permanently lost.
        service.recordJournal(
            JournalEvents.send(
                account = acct, family = Family.EVM, chainId = 8453, txHash = "0xpend",
                timestampMillis = buyTsMillis, assetKey = nativeKey,
                amountRaw = BigInteger("500000000000000000"),
                unitPriceUsd = BigDecimal("2500"), recipientIsOwnAccount = false,
            )
        )
        db.historyDao().upsertAll(
            listOf(
                HistoryEntity(
                    chainId = 8453, account = acct, entryKey = "0xpend", hash = "0xpend",
                    timestampMillis = buyTsMillis, fromAddr = acct, toAddr = other,
                    valueRaw = "500000000000000000", feeWei = "21000000000000",
                    status = "pending", method = null, kind = "TX",
                    tokenContract = null, tokenSymbol = null, tokenDecimals = null,
                ),
            ),
        )
        service.loadPool(
            account = acct, chain = Chain.BASE, assetKey = nativeKey,
            balanceRaw = BigInteger.ZERO, decimals = 18,
            ownAddresses = setOf(acct), currentPriceUsd = BigDecimal("2500"),
        )
        val events = db.accountingDao().eventsForTx(acct, 8453, "0xpend")
        assertEquals(1, events.size)
        val stored = events[0]
        assertEquals("DISPOSE", stored.kind)
        assertEquals("EXACT", stored.priceTier) // the journal leg survived, un-demoted
        assertEquals("2500", stored.unitPriceUsd)
    }

    @Test
    fun failedDailyCloseFetchIsNotCachedAndTheRetryPrices() = runBlocking {
        // JOB5-WAVE3C (F-05): the first OHLCV reply is an empty
        // payload — MarketService turns a failed/empty fetch into
        // an empty closes map, which IS the failure signal at the
        // service layer. Pre-fix, dailyCloses cached that empty
        // map for the process lifetime, so the second loadPool
        // below still read the cached failure and the event
        // stayed UNKNOWN forever; post-fix the failure is not
        // cached and the retry prices it.
        // A flag, not a call count: one loadPool pass may fetch
        // more than once (pricing pass + UNKNOWN-upgrade pass),
        // and every fetch while the flag is down must fail.
        val fetchDown = java.util.concurrent.atomic.AtomicBoolean(true)
        val ohlcvCalls = java.util.concurrent.atomic.AtomicInteger(0)
        val flakyMarket = MarketService(getElement = { url ->
            when {
                url.contains("ohlcv/day") -> {
                    ohlcvCalls.incrementAndGet()
                    if (fetchDown.get()) {
                        jsonElement("{}")
                    } else {
                        jsonElement(
                            """{"data":{"attributes":{"ohlcv_list":[
                                [$buyDayStartSec,1900,2100,1800,2000,12345]
                            ]}}}"""
                        )
                    }
                }
                url.contains("token-pairs") -> jsonElement(
                    """[{"chainId":"base","dexId":"uniswap","pairAddress":"0xpair",
                        "priceUsd":"2500","priceNative":"2500",
                        "baseToken":{"address":"$weth","symbol":"WETH"},
                        "quoteToken":{"address":"0x833589fcd6edb6e08f4c7c32d4f71b54bda02913","symbol":"USDC"},
                        "liquidity":{"usd":1000000},"volume":{"h24":5000},
                        "priceChange":{"h24":"1.0"},"txns":{"h24":{"buys":3,"sells":2}}}]"""
                )
                else -> jsonElement("{}")
            }
        })
        val flakyService = AccountingService(
            db, HistoryService(db, blockscoutFake()), flakyMarket, prefs,
        )
        db.balanceDao().upsertAll(
            listOf(BalanceEntity(8453, acct, weth, "WETH", 18, "2000000000000000000", 1)),
        )

        // First pass: the fetch fails, the event stays UNKNOWN.
        flakyService.loadPool(
            account = acct, chain = Chain.BASE, assetKey = wethKey,
            balanceRaw = BigInteger("2000000000000000000"), decimals = 18,
            ownAddresses = setOf(acct), currentPriceUsd = BigDecimal("2500"),
        )
        var events = db.accountingDao().eventsForAccountChain(acct, 8453)
        assertEquals(1, events.size)
        assertEquals("UNKNOWN", events[0].priceTier)

        // Second pass: the fetch now succeeds and the prices appear.
        fetchDown.set(false)
        val report = flakyService.loadPool(
            account = acct, chain = Chain.BASE, assetKey = wethKey,
            balanceRaw = BigInteger("2000000000000000000"), decimals = 18,
            ownAddresses = setOf(acct), currentPriceUsd = BigDecimal("2500"),
        )
        events = db.accountingDao().eventsForAccountChain(acct, 8453)
        assertEquals("ESTIMATED", events[0].priceTier)
        assertEquals("2000", events[0].unitPriceUsd)
        assertEquals(CoverageState.FULL_ESTIMATED, report.unrealisedCoverage)

        // Third pass: the SUCCESS is cached — no further fetch.
        val callsAfterSuccess = ohlcvCalls.get()
        flakyService.loadPool(
            account = acct, chain = Chain.BASE, assetKey = wethKey,
            balanceRaw = BigInteger("2000000000000000000"), decimals = 18,
            ownAddresses = setOf(acct), currentPriceUsd = BigDecimal("2500"),
        )
        assertEquals(callsAfterSuccess, ohlcvCalls.get())
    }

    @Test
    fun dailyClosesConcurrentAccessIsSafe() = runBlocking {
        // JOB5-WAVE3C (F-05): the cache lives on an app singleton
        // hit from concurrent coroutines; the pre-fix plain
        // HashMap raced under exactly this hammering (lost
        // entries / structural corruption). Post-fix the
        // ConcurrentHashMap (AUD-036 precedent) serves every
        // caller the same complete result.
        // 64 distinct keys force the map through several
        // growth/rehash cycles while other callers hammer the
        // one key that resolves to real closes.
        val distinct = (1..64).map { contract ->
            async(kotlinx.coroutines.Dispatchers.Default) {
                service.dailyCloses(Chain.BASE, "0xcontract$contract")
            }
        }
        val sameKey = (1..32).map {
            async(kotlinx.coroutines.Dispatchers.Default) {
                service.dailyCloses(Chain.BASE, weth)
            }
        }
        distinct.forEach { it.await() } // completes: no torn map, no hang
        // Every concurrent caller of the same key got the same
        // complete closes — no lost or partial entries.
        val sameKeyResults = sameKey.map { it.await() }
        assertTrue(sameKeyResults.all { it[buyDayStartSec]?.compareTo(BigDecimal("2000")) == 0 })
        assertTrue(sameKeyResults.all { it == sameKeyResults.first() })
        // And the cache still resolves the known asset afterwards.
        val closes = service.dailyCloses(Chain.BASE, weth)
        assertEquals(0, BigDecimal("2000").compareTo(closes[buyDayStartSec]))
    }

    @Test
    fun chainWithoutAHistorySourceReportsNoSource() = runBlocking {
        val report = service.loadPool(
            account = acct, chain = Chain.AVALANCHE, assetKey = "43114:native",
            balanceRaw = BigInteger("1000"), decimals = 18,
            ownAddresses = setOf(acct), currentPriceUsd = BigDecimal("30"),
        )
        assertEquals(CoverageState.NO_SOURCE, report.unrealisedCoverage)
        assertEquals(0, db.accountingDao().eventCount(acct))
    }

    // DEEP-FIX (DL-084): the no-report fallback counts the
    // balance ONCE — as unexplained. Pre-fix the same quantity
    // was also reported as UNKNOWN-basis lot quantity, though
    // the fallback path holds no lots at all.
    @Test
    fun fallbackReportCountsTheBalanceOnceAsUnexplained() = runBlocking {
        val report = service.loadPool(
            account = acct, chain = Chain.BASE,
            assetKey = "8453:0x000000000000000000000000000000000000dead",
            balanceRaw = BigInteger("5000"), decimals = 18,
            ownAddresses = setOf(acct), currentPriceUsd = null,
        )
        assertEquals(BigInteger("5000"), report.unexplainedRaw)
        assertEquals(BigInteger.ZERO, report.unknownQtyRaw)
        assertEquals(BigInteger.ZERO, report.knownQtyRaw)
    }

    // DEEP-FIX (DL-083): a rebuild that reaches its fixpoint
    // says so on the report.
    @Test
    fun convergedRebuildStampsPropagationConverged() = runBlocking {
        val report = service.loadPool(
            account = acct, chain = Chain.BASE, assetKey = wethKey,
            balanceRaw = BigInteger("2000000000000000000"), decimals = 18,
            ownAddresses = setOf(acct), currentPriceUsd = BigDecimal("2500"),
        )
        assertTrue(report.propagationConverged)
    }

    // DEEP-FIX (DL-082): a crawl that reaches neither genesis
    // nor any dated row must not read back as "history read
    // back to 1970" (0L). The reach is unknown, and the report
    // says so (null here because the held corpus is empty).
    // Pre-fix this asserted 0L.
    @Test
    fun crawlWithUnknownReachDoesNotFabricateAnEpochReadBack() = runBlocking {
        val endlessEmpty = BlockscoutClient { _ ->
            json("""{"items":[],"next_page_params":{"block_number":5,"index":0,"items_count":50}}""")
        }
        val svc = AccountingService(db, HistoryService(db, endlessEmpty), marketFake(), prefs)
        val report = svc.loadPool(
            account = acct, chain = Chain.BASE, assetKey = nativeKey,
            balanceRaw = BigInteger("1000"), decimals = 18,
            ownAddresses = setOf(acct), currentPriceUsd = null,
        )
        assertNull(report.historyReadBackToMillis)
        // The marker stored is the honest UNKNOWN, never "0".
        val marker = prefs.getString("acct_crawl_v1_${acct}_8453", null)
        assertEquals("unknown", marker)
    }
}
