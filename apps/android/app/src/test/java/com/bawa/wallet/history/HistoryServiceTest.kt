package com.bawa.wallet.history

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.data.AppDatabase
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

/**
 * History parsing + Room cache + pending merge, with the Blockscout HTTP
 * layer stubbed by fixture JSON (the live test covers the real API).
 */
@RunWith(RobolectricTestRunner::class)
class HistoryServiceTest {
    private lateinit var db: AppDatabase
    private val account = "0x1111111111111111111111111111111111111111"

    private val txFixture = """
        {"items":[
          {"hash":"0xaaa","timestamp":"2026-01-02T10:00:00.000000Z",
           "from":{"hash":"0x1111111111111111111111111111111111111111"},
           "to":{"hash":"0x2222222222222222222222222222222222222222"},
           "value":"1000000000000000000","fee":{"value":"21000000000000"},"status":"ok","method":"transfer"},
          {"hash":"0xbbb","timestamp":"2026-01-03T10:00:00.000000Z",
           "from":{"hash":"0x3333333333333333333333333333333333333333"},
           "to":{"hash":"0x1111111111111111111111111111111111111111"},
           "value":"500000000000000000","fee":{"value":"21000000000000"},"status":"ok","method":null}
        ],"next_page_params":null}
    """.trimIndent()

    private val transferFixture = """
        {"items":[
          {"transaction_hash":"0xccc","timestamp":"2026-01-04T10:00:00.000000Z",
           "from":{"hash":"0x4444444444444444444444444444444444444444"},
           "to":{"hash":"0x1111111111111111111111111111111111111111"},
           "total":{"value":"25000000","decimals":"6"},
           "token":{"address_hash":"0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48","symbol":"USDC","decimals":"6"},
           "method":"transfer","log_index":5}
        ],"next_page_params":null}
    """.trimIndent()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries().build()
    }

    @After
    fun tearDown() = db.close()

    private fun service(): HistoryService {
        val client = BlockscoutClient { url ->
            Json.parseToJsonElement(if (url.contains("token-transfers")) transferFixture else txFixture).jsonObject
        }
        return HistoryService(db, client)
    }

    @Test
    fun refreshCachesAndMergesSortedWithDirections() = runBlocking {
        val items = service().history(Chain.ETHEREUM, account)
        assertEquals(3, items.size)
        // Newest first: token transfer (Jan 4), incoming tx (Jan 3), outgoing tx (Jan 2).
        assertEquals("0xccc", items[0].hash)
        assertTrue(items[0].isTokenTransfer)
        assertEquals("USDC", items[0].tokenSymbol)
        assertEquals(Direction.IN, items[0].direction)
        assertEquals("0xbbb", items[1].hash)
        assertEquals(Direction.IN, items[1].direction)
        assertEquals("0xaaa", items[2].hash)
        assertEquals(Direction.OUT, items[2].direction)
        assertEquals("21000000000000", items[2].feeWei)
    }

    @Test
    fun transferEntryKeyIsStableAcrossPagePositions() {
        // AUD-024: the key is built from the transfer's own
        // fields only — the same transfer produces the same key
        // no matter where it sits in a fetched page, and a
        // different log index (a genuinely different transfer
        // in the same transaction) produces a different key.
        val a = HistoryService.transferEntryKey(
            hash = "0xCCC", contract = "0xABC", from = "0x111", to = "0x222",
            value = "500", logIndex = 5,
        )
        val b = HistoryService.transferEntryKey(
            hash = "0xccc", contract = "0xabc", from = "0x111", to = "0x222",
            value = "500", logIndex = 5,
        )
        assertEquals(a, b)
        val otherLog = HistoryService.transferEntryKey(
            hash = "0xccc", contract = "0xabc", from = "0x111", to = "0x222",
            value = "500", logIndex = 6,
        )
        assertTrue(a != otherLog)
        // Six ':' separators — the legacy positional keys had
        // three, which is how the cleanup tells them apart.
        assertEquals(6, a.count { it == ':' })
    }

    @Test
    fun parseTimestampIsNullForMissingOrUnparseable() {
        // AUD-050: unknown, never epoch 0.
        assertNull(HistoryService.parseTimestamp(null))
        assertNull(HistoryService.parseTimestamp(""))
        assertNull(HistoryService.parseTimestamp("not a timestamp"))
        assertEquals(
            Instant.parse("2026-01-02T10:00:00.000000Z").toEpochMilli(),
            HistoryService.parseTimestamp("2026-01-02T10:00:00.000000Z"),
        )
    }

    private val txFixtureUndated = """
        {"items":[
          {"hash":"0xaaa","timestamp":"2026-01-02T10:00:00.000000Z",
           "from":{"hash":"0x1111111111111111111111111111111111111111"},
           "to":{"hash":"0x2222222222222222222222222222222222222222"},
           "value":"1000000000000000000","fee":{"value":"21000000000000"},"status":"ok","method":"transfer"},
          {"hash":"0xeee",
           "from":{"hash":"0x3333333333333333333333333333333333333333"},
           "to":{"hash":"0x1111111111111111111111111111111111111111"},
           "value":"500000000000000000","fee":{"value":"21000000000000"},"status":"ok","method":null},
          {"hash":"0xfff","timestamp":"not-a-date",
           "from":{"hash":"0x3333333333333333333333333333333333333333"},
           "to":{"hash":"0x1111111111111111111111111111111111111111"},
           "value":"500000000000000000","fee":{"value":"21000000000000"},"status":"ok","method":null}
        ],"next_page_params":null}
    """.trimIndent()

    @Test
    fun missingOrGarbageTimestampParsesToNullAndSortsLast() = runBlocking {
        val client = BlockscoutClient { url ->
            Json.parseToJsonElement(
                if (url.contains("token-transfers")) """{"items":[]}""" else txFixtureUndated,
            ).jsonObject
        }
        val service = HistoryService(db, client)
        val items = service.history(Chain.ETHEREUM, account)
        assertEquals(3, items.size)
        // The dated item leads; both undated items (missing and
        // unparseable timestamp) follow with a null timestamp —
        // present in the list, dated never (AUD-050).
        assertEquals("0xaaa", items[0].hash)
        assertTrue(items[0].timestampMillis != null)
        assertEquals(setOf("0xeee", "0xfff"), items.drop(1).map { it.hash }.toSet())
        assertTrue(items.drop(1).all { it.timestampMillis == null })
        // And the null survives the Room round-trip (v9 column).
        val cached = service.cached(Chain.ETHEREUM, account)
        assertNull(cached.first { it.hash == "0xeee" }.timestampMillis)
        assertNull(cached.first { it.hash == "0xfff" }.timestampMillis)
    }

    @Test
    fun pendingHashMergesAtTopUntilConfirmed() = runBlocking {
        val service = service()
        service.refresh(Chain.ETHEREUM, account)
        val withPending = service.cached(Chain.ETHEREUM, account, pendingHashes = setOf("0xddd"))
        assertEquals(4, withPending.size)
        assertEquals("0xddd", withPending[0].hash)
        assertTrue(withPending[0].pending)
        // A pending hash that is already confirmed must not duplicate.
        val noDuplicate = service.cached(Chain.ETHEREUM, account, pendingHashes = setOf("0xaaa"))
        assertEquals(3, noDuplicate.size)
    }
}
