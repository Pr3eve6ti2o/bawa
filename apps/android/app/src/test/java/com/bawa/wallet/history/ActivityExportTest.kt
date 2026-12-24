package com.bawa.wallet.history

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.data.TxNoteEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * G19: the annotated wallet-level export (GPT-05 §2.6) — its
 * own header (S4's byte-pinned header is a different export and
 * stays untouched), one row per entry, notes/categories only on
 * explicit opt-in, and spreadsheet-formula escaping on
 * free-text fields.
 */
class ActivityExportTest {

    private val account = "0xf278cf59f82edcf871d630f28ecc8056f25c1cdb"
    private val usdcBase = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"
    private val hashUsdc = "0x" + "aa".repeat(32)
    private val hashEth = "0x" + "bb".repeat(32)
    private val hashPending = "0x" + "cc".repeat(32)

    private fun item(
        hash: String,
        ts: Long,
        direction: Direction,
        valueRaw: String,
        tokenContract: String? = null,
        tokenSymbol: String? = null,
        tokenDecimals: Int? = null,
        feeWei: String? = null,
        pending: Boolean = false,
        status: String = "ok",
    ) = historyItemFixture(
        hash = hash,
        timestampMillis = ts,
        direction = direction,
        valueRaw = valueRaw,
        feeWei = feeWei,
        status = status,
        isTokenTransfer = tokenContract != null,
        tokenContract = tokenContract,
        tokenSymbol = tokenSymbol,
        tokenDecimals = tokenDecimals,
        pending = pending,
    )

    private val usdcIn = FeedEntry(
        item(hashUsdc, 1_733_000_000_000, Direction.IN, "250000000", usdcBase, "USDC", 6),
        Chain.BASE, null,
    )
    private val ethOut = FeedEntry(
        item(hashEth, 1_733_000_100_000, Direction.OUT, "500000000000000000", feeWei = "21000000000000"),
        Chain.BASE, null,
    )
    private val pending = FeedEntry(
        item(hashPending, Long.MAX_VALUE, Direction.OUT, "1000000000000000000", pending = true, status = "pending"),
        Chain.BASE, null,
    )

    private val notes = mapOf(
        TxNotes.key(8453, hashUsdc) to
            TxNoteEntity(account, 8453, hashUsdc, "Rent money", "Income", 1),
        TxNotes.key(8453, hashEth) to
            TxNoteEntity(account, 8453, hashEth, "=SUM(A1:A9)", "Other", 1),
    )

    private fun lines(csv: String): List<String> =
        csv.trimEnd('\r', '\n').split("\r\n")

    @Test
    fun headerIsTheG19HeaderAndS4IsUntouched() {
        assertEquals(
            "chain,chain_id,tx_hash,timestamp_utc,status,action,asset,asset_contract," +
                "direction,amount_raw,amount,fee_raw,note,category",
            ActivityExport.HEADER,
        )
        // The S4 export keeps its own pinned header — the two
        // exports are separate paths by design.
        assertEquals(
            "date,chain,direction,counterparty,amount,symbol,fiat_value,status,tx_hash,explorer_url",
            CsvExport.HEADER,
        )
    }

    @Test
    fun oneRowPerEntryWithExactAmounts() {
        val csv = ActivityExport.build(listOf(usdcIn, ethOut), notes, includeNotes = false)
        val rows = lines(csv)
        assertEquals(3, rows.size)
        val usdc = rows[1].split(",")
        assertEquals("Base", usdc[0])
        assertEquals("8453", usdc[1])
        assertEquals(hashUsdc, usdc[2])
        assertEquals("Confirmed", usdc[4])
        assertEquals("Received", usdc[5])
        assertEquals("USDC", usdc[6])
        assertEquals(usdcBase, usdc[7])
        assertEquals("in", usdc[8])
        assertEquals("250000000", usdc[9])
        assertEquals("250", usdc[10])
        val eth = rows[2].split(",")
        assertEquals("Sent", eth[5])
        assertEquals("ETH", eth[6])
        assertEquals("", eth[7])
        assertEquals("out", eth[8])
        assertEquals("0.5", eth[10])
        assertEquals("21000000000000", eth[11])
    }

    @Test
    fun notesAreEmptyUnlessIncluded() {
        val without = ActivityExport.build(listOf(usdcIn), notes, includeNotes = false)
        assertFalse(without.contains("Rent money"))
        val fields = lines(without)[1].split(",")
        assertEquals("", fields[12])
        assertEquals("", fields[13])

        val with = ActivityExport.build(listOf(usdcIn), notes, includeNotes = true)
        assertTrue(with.contains("Rent money"))
        val withFields = lines(with)[1].split(",")
        assertEquals("Rent money", withFields[12])
        assertEquals("Income", withFields[13])
    }

    @Test
    fun formulaLeadingFreeTextIsEscaped() {
        val csv = ActivityExport.build(listOf(ethOut), notes, includeNotes = true)
        // The note "=SUM(A1:A9)" must not reach a spreadsheet as
        // a formula: it gains a leading apostrophe.
        assertTrue(csv.contains("'=SUM(A1:A9)"))
        assertEquals("'=x", ActivityExport.formulaEscape("=x"))
        assertEquals("'+x", ActivityExport.formulaEscape("+x"))
        assertEquals("'-x", ActivityExport.formulaEscape("-x"))
        assertEquals("'@x", ActivityExport.formulaEscape("@x"))
        assertEquals("plain", ActivityExport.formulaEscape("plain"))
        assertEquals("", ActivityExport.formulaEscape(""))
    }

    @Test
    fun commaInNoteIsRfc4180Quoted() {
        val commaNotes = mapOf(
            TxNotes.key(8453, hashUsdc) to
                TxNoteEntity(account, 8453, hashUsdc, "paid, in full", "", 1),
        )
        val csv = ActivityExport.build(listOf(usdcIn), commaNotes, includeNotes = true)
        assertTrue(csv.contains("\"paid, in full\""))
    }

    @Test
    fun pendingRowUsesTheRecordedIntentInstant() {
        val since = mapOf(ActivitySafety.entryKey(8453, hashPending) to 1_733_000_200_000L)
        val csv = ActivityExport.build(listOf(pending), notes, includeNotes = false, pendingSince = since)
        val fields = lines(csv)[1].split(",")
        assertEquals("2024-11-30T20:56:40Z", fields[3])
        assertEquals("Pending", fields[4])
    }

    @Test
    fun pendingRowWithoutRecordedInstantExportsNoTimestamp() {
        val csv = ActivityExport.build(listOf(pending), notes, includeNotes = false)
        val fields = lines(csv)[1].split(",")
        assertEquals("", fields[3])
        assertEquals("Pending", fields[4])
    }

    @Test
    fun unknownTimestampExportsTheUnknownCell() {
        // AUD-050: confirmed but undated — the explicit unknown
        // cell, never the epoch instant a known 0 would render.
        val undated = FeedEntry(
            item(hashEth, 1_733_000_100_000, Direction.IN, "1").copy(timestampMillis = null),
            Chain.BASE, null,
        )
        val csv = ActivityExport.build(listOf(undated), notes, includeNotes = false)
        val fields = lines(csv)[1].split(",")
        assertEquals(ActivityExport.UNKNOWN_TIMESTAMP, fields[3])
        assertEquals("unknown", fields[3])
        assertFalse(csv.contains("1970-01-01"))
    }

    @Test
    fun failedStatusWordMatchesTheFeed() {
        val failed = FeedEntry(
            item(hashEth, 1_733_000_100_000, Direction.IN, "1", status = "error"),
            Chain.BASE, null,
        )
        val csv = ActivityExport.build(listOf(failed), notes, includeNotes = false)
        assertEquals("Failed", lines(csv)[1].split(",")[4])
    }
}
