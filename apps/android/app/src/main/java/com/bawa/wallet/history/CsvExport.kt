package com.bawa.wallet.history

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.ui.FiatCurrency
import com.bawa.wallet.ui.FiatMoney
import java.math.BigDecimal
import java.math.BigInteger
import java.time.Instant

/**
 * The display context the history rows were rendered with.
 *
 * A [HistoryItem] deliberately does not carry the page asset's
 * contract, price or the user's selected fiat display: those belong
 * to the token page. Carrying them here lets the CSV use exactly
 * the same decimals, symbol and pricing guard as [HistoryItem]'s
 * on-screen row, without making the pure builder depend on Android
 * or on a Compose screen.
 */
data class HistoryCsvContext(
    val chain: Chain,
    val assetContract: String?,
    val assetSymbol: String,
    val assetDecimals: Int,
    val assetUsdPrice: BigDecimal?,
    val fiatCurrency: FiatCurrency = FiatCurrency.USD,
    val fiatRate: BigDecimal = BigDecimal.ONE,
)

/**
 * S4: pure RFC 4180 CSV for the history the app has loaded.
 *
 * No Android imports and no I/O: the same input always produces the
 * same bytes, so the format is fully unit-testable. The share/file
 * layer lives in [CsvExportShare].
 */
object CsvExport {
    const val HEADER =
        "date,chain,direction,counterparty,amount,symbol,fiat_value,status,tx_hash,explorer_url"

    private const val LINE_ENDING = "\r\n"

    fun build(items: List<HistoryItem>, context: HistoryCsvContext): String {
        val rows = ArrayList<String>(items.size + 1)
        rows += HEADER
        items.mapTo(rows) { item -> row(item, context) }
        return rows.joinToString(separator = LINE_ENDING, postfix = LINE_ENDING)
    }

    private fun row(item: HistoryItem, context: HistoryCsvContext): String {
        val (decimals, symbol) = decimalsAndSymbol(item, context)
        val fields = listOf(
            // AUD-050: an undated item exports the explicit
            // unknown cell, never a fabricated epoch date. The
            // header above is byte-pinned and unchanged; any
            // known timestamp formats exactly as before.
            item.timestampMillis?.let { Instant.ofEpochMilli(it).toString() }
                ?: ActivityExport.UNKNOWN_TIMESTAMP,
            // AUD-049: the chain name and the token symbol are
            // the two attacker-influenceable fields here (a
            // custom network's name; any token's on-chain
            // symbol) — both go through the same spreadsheet-
            // formula guard ActivityExport already applies.
            ActivityExport.formulaEscape(context.chain.name),
            when (item.direction) {
                Direction.IN -> "in"
                Direction.OUT -> "out"
                Direction.SELF -> "self"
            },
            item.counterparty.orEmpty(),
            ActivityExport.decimalAmount(item.valueRaw, decimals),
            ActivityExport.formulaEscape(symbol),
            fiatValue(item, context, decimals),
            status(item),
            item.hash,
            explorerUrl(item, context),
        )
        return fields.joinToString(separator = ",") { field -> ActivityExport.escape(field) }
    }

    private fun decimalsAndSymbol(
        item: HistoryItem,
        context: HistoryCsvContext,
    ): Pair<Int, String> =
        if (item.isTokenTransfer) {
            (item.tokenDecimals?.takeIf { it in 0..36 } ?: context.assetDecimals) to
                (item.tokenSymbol ?: context.assetSymbol)
        } else {
            context.chain.nativeDecimals to context.chain.nativeSymbol
        }

    // DL-133: decimalAmount is ActivityExport's (shared, as
    // formulaEscape already was) — the byte-identical private
    // copy that stood here is gone.

    /**
     * The same pricing guard as the history row: history is
     * chain-level, while the page price belongs to the page asset.
     * A value is priced only when this item IS that asset; anything
     * else stays blank rather than being valued at the wrong price.
     * The amount itself is converted through S2's [FiatMoney], so
     * the selected currency and rate match the screen.
     */
    private fun fiatValue(
        item: HistoryItem,
        context: HistoryCsvContext,
        decimals: Int,
    ): String {
        val priced = if (item.isTokenTransfer) {
            context.assetContract != null &&
                item.tokenContract.equals(context.assetContract, ignoreCase = true)
        } else {
            context.assetContract == null
        }
        if (!priced) return ""
        val price = context.assetUsdPrice ?: return ""
        val rawAmount = runCatching { BigInteger(item.valueRaw) }
            .getOrDefault(BigInteger.ZERO)
        val whole = BigDecimal(rawAmount).movePointLeft(decimals)
        // CSV is machine-readable: never the subscript
        // zero-count display shape, always the plain figure.
        return FiatMoney.formatPrice(
            whole.multiply(price),
            context.fiatCurrency,
            context.fiatRate,
            subscript = false,
        )
    }

    /** The same status words the history row renders. */
    private fun status(item: HistoryItem): String =
        when {
            item.pending -> "Pending"
            item.status.equals("ok", ignoreCase = true) -> "Confirmed"
            else -> "Failed"
        }

    private fun explorerUrl(item: HistoryItem, context: HistoryCsvContext): String =
        context.chain.explorerBase
            .takeIf { it.isNotBlank() }
            ?.let { base -> "$base/tx/${item.hash}" }
            .orEmpty()

    // DL-133: the RFC-4180 escape is ActivityExport's (shared,
    // as formulaEscape already was) — the byte-identical private
    // copy that stood here is gone; call sites below delegate.
}
