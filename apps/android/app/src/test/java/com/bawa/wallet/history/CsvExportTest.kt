package com.bawa.wallet.history

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.ui.FiatCurrency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * S4: the CSV format itself — RFC 4180 escaping, the history
 * row's decimals/symbol/pricing rules, and the exact header.
 * Hostile values are deliberate: a counterparty string is data,
 * and data with commas, quotes or a newline must not be able to
 * break the row structure.
 */
class CsvExportTest {

    private val usdcContract = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"

    private val usdcContext = HistoryCsvContext(
        chain = Chain.BASE,
        assetContract = usdcContract,
        assetSymbol = "USDC",
        assetDecimals = 6,
        assetUsdPrice = BigDecimal("1.00"),
    )

    private fun item(
        chainId: Long = 8453,
        direction: Direction = Direction.IN,
        counterparty: String? = "0x2222222222222222222222222222222222222222",
        valueRaw: String = "250000000",
        status: String = "ok",
        pending: Boolean = false,
        timestampMillis: Long = 1_700_000_000_000L,
        hash: String = "0xaaa",
        isTokenTransfer: Boolean = true,
        tokenContract: String? = usdcContract,
        tokenSymbol: String? = "USDC",
        tokenDecimals: Int? = 6,
    ) = historyItemFixture(
        chainId = chainId,
        hash = hash,
        timestampMillis = timestampMillis,
        direction = direction,
        counterparty = counterparty,
        valueRaw = valueRaw,
        status = status,
        isTokenTransfer = isTokenTransfer,
        tokenContract = tokenContract,
        tokenSymbol = tokenSymbol,
        tokenDecimals = tokenDecimals,
        pending = pending,
    )

    @Test
    fun headerIsExactAndEmptyListIsHeaderOnly() {
        assertEquals(
            "date,chain,direction,counterparty,amount,symbol,fiat_value,status,tx_hash,explorer_url",
            CsvExport.HEADER,
        )
        assertEquals(CsvExport.HEADER + "\r\n", CsvExport.build(emptyList(), usdcContext))
    }

    @Test
    fun buildsRowsWithTheHistoryRowsDecimalsSymbolsAndPricingGuard() {
        val hostileCounterparty = "Broker, \"Main\"\nDesk"
        val rows = listOf(
            item(counterparty = hostileCounterparty),
            item(
                direction = Direction.SELF,
                counterparty = "0x1111111111111111111111111111111111111111",
                valueRaw = "12000000000000000",
                status = "error",
                timestampMillis = 0L,
                hash = "0xbbb",
                isTokenTransfer = false,
                tokenContract = null,
                tokenSymbol = null,
                tokenDecimals = null,
            ),
            item(
                direction = Direction.OUT,
                counterparty = "0x3333333333333333333333333333333333333333",
                valueRaw = "40500000",
                pending = true,
                timestampMillis = 1_700_000_060_000L,
                hash = "0xccc",
                tokenSymbol = null,
                tokenDecimals = null,
            ),
        )

        val expected =
            CsvExport.HEADER + "\r\n" +
                "2023-11-14T22:13:20Z,Base,in,\"Broker, \"\"Main\"\"\nDesk\",250,USDC,$250.00,Confirmed,0xaaa,https://basescan.org/tx/0xaaa\r\n" +
                "1970-01-01T00:00:00Z,Base,self,0x1111111111111111111111111111111111111111,0.012,ETH,,Failed,0xbbb,https://basescan.org/tx/0xbbb\r\n" +
                "2023-11-14T22:14:20Z,Base,out,0x3333333333333333333333333333333333333333,40.5,USDC,$40.50,Pending,0xccc,https://basescan.org/tx/0xccc\r\n"

        assertEquals(expected, CsvExport.build(rows, usdcContext))
    }

    @Test
    fun unknownTimestampExportsTheExplicitUnknownCell() {
        // AUD-050: an undated item's date cell states the fact
        // ("unknown") — it is NOT the epoch rendering a KNOWN 0
        // still gets (pinned in the row test above), and the
        // byte-pinned header does not move.
        val csv = CsvExport.build(
            listOf(item().copy(timestampMillis = null)),
            usdcContext,
        )
        val lines = csv.trimEnd().split("\r\n")
        assertEquals(CsvExport.HEADER, lines[0])
        assertTrue(lines[1].startsWith("unknown,Base,in,"))
        assertFalse(csv.contains("1970-01-01"))
    }

    @Test
    fun unrelatedTokenOnThePageGetsItsOwnUnitsAndNoPageAssetFiat() {
        val csv = CsvExport.build(
            listOf(
                item(
                    valueRaw = "12345",
                    tokenContract = "0x50c5725949A6F0c72E6C4a641F24049A917DB0Cb",
                    tokenSymbol = "DAI",
                    tokenDecimals = 2,
                ),
            ),
            usdcContext,
        )

        assertTrue(csv.contains(",123.45,DAI,,Confirmed,"))
    }

    @Test
    fun fiatUsesTheSelectedCurrencyAndRateThroughFiatMoney() {
        val ethContext = HistoryCsvContext(
            chain = Chain.ETHEREUM,
            assetContract = null,
            assetSymbol = "ETH",
            assetDecimals = 18,
            assetUsdPrice = BigDecimal("2"),
            fiatCurrency = FiatCurrency.INR,
            fiatRate = BigDecimal("83.25"),
        )
        val csv = CsvExport.build(
            listOf(
                item(
                    chainId = 1,
                    isTokenTransfer = false,
                    tokenContract = null,
                    tokenSymbol = null,
                    tokenDecimals = null,
                    valueRaw = "1000000000000000000",
                ),
            ),
            ethContext,
        )

        assertTrue(csv.contains(",1,ETH,₹166.50,Confirmed,"))
    }

    @Test
    fun groupedFiatIsEscapedAsOneField() {
        val ethContext = HistoryCsvContext(
            chain = Chain.ETHEREUM,
            assetContract = null,
            assetSymbol = "ETH",
            assetDecimals = 18,
            assetUsdPrice = BigDecimal("1711.24"),
        )
        val csv = CsvExport.build(
            listOf(
                item(
                    chainId = 1,
                    isTokenTransfer = false,
                    tokenContract = null,
                    tokenSymbol = null,
                    tokenDecimals = null,
                    valueRaw = "1000000000000000000",
                ),
            ),
            ethContext,
        )

        assertTrue(csv.contains(",1,ETH,\"$1,711.24\",Confirmed,"))
    }

    @Test
    fun blankExplorerBaseProducesABlankExplorerField() {
        val noExplorer = Chain(
            chainId = 999_999,
            name = "No Explorer",
            nativeSymbol = "NEX",
            rpcUrls = listOf("https://example.invalid"),
            blockscoutBase = "",
            explorerBase = "",
        )
        val context = HistoryCsvContext(
            chain = noExplorer,
            assetContract = null,
            assetSymbol = "NEX",
            assetDecimals = 18,
            assetUsdPrice = null,
        )
        val csv = CsvExport.build(
            listOf(
                item(
                    isTokenTransfer = false,
                    tokenContract = null,
                    tokenSymbol = null,
                    tokenDecimals = null,
                ),
            ),
            context,
        )

        assertTrue(csv.trimEnd().endsWith(",0xaaa,"))
    }

    @Test
    fun formulaLeadingSymbolIsEscaped() {
        // AUD-049: a token symbol is attacker-controlled
        // on-chain text; one starting with a formula trigger
        // gets the same guard ActivityExport applies.
        val csv = CsvExport.build(
            listOf(item(tokenSymbol = "=EVIL")),
            usdcContext,
        )
        assertTrue(csv.contains("'=EVIL"))
        assertFalse(csv.contains(",=EVIL"))
    }
}
