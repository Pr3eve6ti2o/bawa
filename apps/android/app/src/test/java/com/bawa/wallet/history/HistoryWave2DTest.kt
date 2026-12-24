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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

/**
 * DEEP-LEVEL Job 5, Wave 2D — F-01 (AUD-048 skip-bad-element
 * hardening for the Blockscout parsers) and F-06 (CSV formula
 * injection: unescaped chain name + leading-whitespace bypass).
 * Every test here fails on the pre-fix code by construction:
 * F-01 fixtures make the pre-fix parsers THROW (no rows cached
 * at all); F-06 fixtures produce unescaped formula cells.
 */
@RunWith(RobolectricTestRunner::class)
class HistoryWave2DTest {
    private lateinit var db: AppDatabase
    private val account = "0x1111111111111111111111111111111111111111"

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries().build()
    }

    @After
    fun tearDown() = db.close()

    // --- F-01 -------------------------------------------------

    // One page carrying every malformed shape the audit names:
    // non-object elements, a field rendered as an object where
    // a primitive belongs, and a field rendered as a string
    // where an object belongs — around two well-formed rows.
    private val txFixtureMalformed = """
        {"items":[
          "a bare string element",
          42,
          {"hash":"0xaaa","timestamp":"2026-01-02T10:00:00.000000Z",
           "from":{"hash":"0x1111111111111111111111111111111111111111"},
           "to":{"hash":"0x2222222222222222222222222222222222222222"},
           "value":"1000000000000000000","fee":{"value":"21000000000000"},"status":"ok","method":"transfer"},
          {"hash":"0xbbb","timestamp":"2026-01-03T10:00:00.000000Z",
           "from":{"hash":"0x3333333333333333333333333333333333333333"},
           "to":{"hash":"0x1111111111111111111111111111111111111111"},
           "value":{"rendered":"as an object"},"fee":{"value":"21000000000000"},"status":"ok","method":null},
          {"hash":"0xccc","timestamp":"2026-01-04T10:00:00.000000Z",
           "from":"rendered as a string",
           "to":{"hash":"0x1111111111111111111111111111111111111111"},
           "value":"500000000000000000","fee":{"value":"21000000000000"},"status":"ok","method":null}
        ],"next_page_params":null}
    """.trimIndent()

    private val transferFixtureMalformed = """
        {"items":[
          ["an array element"],
          {"transaction_hash":"0xddd","timestamp":"2026-01-05T10:00:00.000000Z",
           "from":{"hash":"0x4444444444444444444444444444444444444444"},
           "to":{"hash":"0x1111111111111111111111111111111111111111"},
           "total":{"value":"25000000","decimals":"6"},
           "token":{"address_hash":"0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48","symbol":"USDC","decimals":"6"},
           "method":"transfer","log_index":5}
        ],"next_page_params":null}
    """.trimIndent()

    @Test
    fun malformedElementsAreSkippedAndCountedNotFatal() = runBlocking {
        val client = BlockscoutClient { url ->
            Json.parseToJsonElement(
                if (url.contains("token-transfers")) transferFixtureMalformed else txFixtureMalformed,
            ).jsonObject
        }
        val service = HistoryService(db, client)
        // Pre-fix: the first bare-string element's .jsonObject
        // throws out of refresh() and NO rows are cached.
        val items = service.history(Chain.ETHEREUM, account)
        assertEquals(
            setOf("0xaaa", "0xbbb", "0xccc", "0xddd"),
            items.map { it.hash }.toSet(),
        )
        // The wrong-kind fields read as absent, not fatal: the
        // object-rendered value falls back to "0" and the
        // string-rendered from-block to "".
        assertEquals("0", items.first { it.hash == "0xbbb" }.valueRaw)
        assertEquals("", items.first { it.hash == "0xccc" }.counterparty)
        assertEquals(Direction.IN, items.first { it.hash == "0xccc" }.direction)
        // Skip-and-count: 2 non-object tx elements + 1
        // non-object transfer element.
        assertEquals(3, service.lastParseSkipped)
    }

    @Test
    fun malformedNextPageParamsEndsTheCrawlInsteadOfThrowing() = runBlocking {
        // next_page_params carrying a non-primitive value: the
        // pre-fix mapValues { it.jsonPrimitive.content } throws
        // out of crawl(); post-fix the unreadable pagination
        // block simply ends the walk with the page's rows kept.
        val txPage = """
            {"items":[
              {"hash":"0xaaa","timestamp":"2026-01-02T10:00:00.000000Z",
               "from":{"hash":"0x1111111111111111111111111111111111111111"},
               "to":{"hash":"0x2222222222222222222222222222222222222222"},
               "value":"1000000000000000000","fee":{"value":"21000000000000"},"status":"ok","method":"transfer"}
            ],"next_page_params":{"block_number":{"nested":"object"},"items_count":1}}
        """.trimIndent()
        val client = BlockscoutClient { url ->
            Json.parseToJsonElement(
                if (url.contains("token-transfers")) """{"items":[],"next_page_params":null}""" else txPage,
            ).jsonObject
        }
        val service = HistoryService(db, client)
        val outcome = service.crawl(Chain.ETHEREUM, account)
        assertEquals(1, outcome.itemsFetched)
        assertTrue(outcome.completedToGenesis)
    }

    // --- F-06 -------------------------------------------------

    @Test
    fun formulaEscapeClosesTheLeadingWhitespaceBypass() {
        // Importers strip/ignore leading whitespace, so each of
        // these was a LIVE formula pre-fix (first-char check).
        assertEquals("' =x", ActivityExport.formulaEscape(" =x"))
        assertEquals("'\t+x", ActivityExport.formulaEscape("\t+x"))
        assertEquals("'  -x", ActivityExport.formulaEscape("  -x"))
        assertEquals("'\r@x", ActivityExport.formulaEscape("\r@x"))
        assertEquals("' \t =SUM(A1:A9)", ActivityExport.formulaEscape(" \t =SUM(A1:A9)"))
        // Non-formula fields are untouched, whitespace and all.
        assertEquals(" plain", ActivityExport.formulaEscape(" plain"))
        assertEquals("   ", ActivityExport.formulaEscape("   "))
        assertEquals("", ActivityExport.formulaEscape(""))
        // The original first-character cases still escape.
        assertEquals("'=x", ActivityExport.formulaEscape("=x"))
        assertEquals("'@x", ActivityExport.formulaEscape("@x"))
    }

    private fun nativeItem(hash: String) = HistoryItem(
        chainId = 999,
        hash = hash,
        timestampMillis = 1_733_000_000_000,
        direction = Direction.OUT,
        counterparty = "0x1234567890abcdef1234567890abcdef12345678",
        valueRaw = "1000000000000000000",
        feeWei = null,
        status = "ok",
        method = null,
        isTokenTransfer = false,
        tokenContract = null,
        tokenSymbol = null,
        tokenDecimals = null,
        pending = false,
    )

    private fun hostileChain(name: String) = Chain(
        chainId = 999,
        name = name,
        nativeSymbol = "ETH",
        rpcUrls = emptyList(),
        blockscoutBase = "",
        explorerBase = "",
    )

    @Test
    fun activityExportEscapesAHosTileChainName() {
        // F-06: a custom chain named as a formula reached the
        // wallet-level export RAW pre-fix (CsvExport escaped
        // it, ActivityExport did not).
        val chain = hostileChain("=cmd|'/C calc'!A0")
        val entry = FeedEntry(nativeItem("0x" + "aa".repeat(32)), chain, null)
        val csv = ActivityExport.build(listOf(entry), emptyMap(), includeNotes = false)
        val row = csv.trimEnd('\r', '\n').split("\r\n")[1]
        assertEquals("'=cmd|'/C calc'!A0", row.split(",")[0])
    }

    @Test
    fun csvExportEscapesAWhitespaceLedHostileChainName() {
        // F-06 through the S4 export: the shared helper's
        // whitespace bypass meant " =…" survived CsvExport's
        // AUD-049 escaping too.
        val chain = hostileChain(" =cmd|'/C calc'!A0")
        val csv = CsvExport.build(
            listOf(nativeItem("0x" + "bb".repeat(32))),
            HistoryCsvContext(
                chain = chain,
                assetContract = null,
                assetSymbol = "ETH",
                assetDecimals = 18,
                assetUsdPrice = null,
            ),
        )
        val row = csv.trimEnd('\r', '\n').split("\r\n")[1]
        assertEquals("' =cmd|'/C calc'!A0", row.split(",")[1])
        assertTrue(csv.startsWith(CsvExport.HEADER))
    }

    // --- DL-134 (DEEP-FIX): the crawl budget is a hard bound ---

    @Test
    fun crawlNeverExceedsMaxItemsAndSkipsTheSecondEndpointWhenExhausted() = runBlocking {
        // Endless 3-item pages on both endpoints. Pre-fix the
        // tx leg overshot the budget by a page and the
        // token-transfer leg started anyway (itemsFetched 9+
        // for a budget of 4); post-fix the walk stops at
        // exactly maxItems and never calls the second endpoint.
        var txCalls = 0
        var ttCalls = 0
        fun txPage(tag: Int): String {
            val items = (0 until 3).joinToString(",") { i ->
                """{"hash":"0xt$tag$i","timestamp":"2026-01-02T10:00:00.000000Z",
                   "from":{"hash":"0x1111111111111111111111111111111111111111"},
                   "to":{"hash":"0x2222222222222222222222222222222222222222"},
                   "value":"1000","fee":{"value":"21000"},"status":"ok","method":null}"""
            }
            return """{"items":[$items],"next_page_params":{"block_number":100,"items_count":3}}"""
        }
        val client = BlockscoutClient { url ->
            Json.parseToJsonElement(
                if (url.contains("token-transfers")) {
                    ttCalls++
                    """{"items":[],"next_page_params":{"block_number":100,"items_count":3}}"""
                } else {
                    txCalls++
                    txPage(txCalls)
                },
            ).jsonObject
        }
        val service = HistoryService(db, client)
        val outcome = service.crawl(Chain.ETHEREUM, account, maxItems = 4)
        assertEquals(4, outcome.itemsFetched)
        assertEquals(false, outcome.completedToGenesis)
        assertEquals(0, ttCalls)
    }
}