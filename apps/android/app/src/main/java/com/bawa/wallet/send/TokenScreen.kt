package com.bawa.wallet.send

import com.bawa.wallet.qr.AddressValidation
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigDecimal
import java.math.RoundingMode

enum class ScreenLevel { SAFE, CAUTION, DANGER, UNAVAILABLE }

data class ScreenResult(
    val level: ScreenLevel,
    val flags: List<String>,
    /**
     * B17 failure taxonomy: when [level] is UNAVAILABLE, why the check
     * failed. PERMANENT failures gate the action behind an explicit
     * acknowledgement; TRANSIENT failures are informational. Null when
     * the check produced a verdict.
     */
    val failure: FailureKind? = null,
)

/**
 * Token security screen via the GoPlus token_security API (keyless).
 * Used before token sends and in the swap path (B09). Any network or parse
 * failure degrades to UNAVAILABLE — the UI shows "not screened", never a
 * false SAFE.
 */
object TokenScreen {
    suspend fun screen(chainId: Long, contract: String): ScreenResult {
        // DEEP-FIX (DL-180): the contract goes into the request
        // URL — validate it locally first instead of
        // interpolating whatever arrived.
        if (!AddressValidation.isValidEvmAddress(contract)) {
            return ScreenResult(
                ScreenLevel.UNAVAILABLE, listOf("invalid token address"),
                FailureTaxonomy.classifyUnusableResult(),
            )
        }
        val url = "https://api.gopluslabs.io/api/v1/token_security/$chainId" +
            "?contract_addresses=${contract.lowercase()}"
        return when (
            val fetch = GoPlusScreen.fetchEntry(url, contract.lowercase(), "token not indexed by screen")
        ) {
            is GoPlusScreen.Fetch.Entry -> evaluate(fetch.entry)
            is GoPlusScreen.Fetch.Unavailable -> fetch.result
        }
    }

    internal fun evaluate(entry: kotlinx.serialization.json.JsonObject): ScreenResult {
        fun flag(name: String): String? = entry[name]?.jsonPrimitive?.content
        val flags = mutableListOf<String>()
        var level = ScreenLevel.SAFE
        if (flag("is_honeypot") == "1") { flags.add("honeypot"); level = ScreenLevel.DANGER }
        if (flag("cannot_sell_all") == "1") { flags.add("cannot sell all"); level = ScreenLevel.DANGER }
        if (flag("is_open_source") == "0") { flags.add("contract not open source"); level = maxScreenLevel(level, ScreenLevel.CAUTION) }
        if (flag("is_proxy") == "1") { flags.add("proxy contract (upgradeable)"); level = maxScreenLevel(level, ScreenLevel.CAUTION) }
        if (flag("is_mintable") == "1") { flags.add("mintable supply"); level = maxScreenLevel(level, ScreenLevel.CAUTION) }
        // DEEP-FIX (DL-173): exact-decimal tax math — the
        // thresholds used to compare binary-floating-point
        // parses, and the flag text truncated (a 10.9% tax
        // displayed "10%"). Parse as BigDecimal, compare
        // exactly, and round the displayed percent half-up.
        val sellTax = flag("sell_tax")?.let { com.bawa.wallet.net.RemoteDecimal.parse(it) } ?: BigDecimal.ZERO
        val buyTax = flag("buy_tax")?.let { com.bawa.wallet.net.RemoteDecimal.parse(it) } ?: BigDecimal.ZERO
        fun percent(tax: BigDecimal): Int =
            (tax * BigDecimal(100)).setScale(0, RoundingMode.HALF_UP).toInt()
        if (sellTax >= BigDecimal("0.10") || buyTax >= BigDecimal("0.10")) {
            flags.add("high tax (buy ${percent(buyTax)}% / sell ${percent(sellTax)}%)")
            level = maxScreenLevel(level, ScreenLevel.CAUTION)
        }
        if (sellTax >= BigDecimal("0.50")) level = ScreenLevel.DANGER
        // AUD-030: symmetric escalation — a confiscatory BUY tax
        // is the operative risk on the swap path (this screen
        // runs there too), so it reaches DANGER exactly as a
        // confiscatory sell tax does.
        if (buyTax >= BigDecimal("0.50")) level = ScreenLevel.DANGER
        return ScreenResult(level, flags)
    }
}
