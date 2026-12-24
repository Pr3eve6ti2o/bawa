package com.bawa.wallet.fx

import com.bawa.wallet.ui.FiatCurrency
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import java.math.BigDecimal
import java.util.concurrent.TimeUnit

/**
 * S2: USD exchange rates from the Open Exchange Rate API's free
 * endpoint — keyless, no account, updated about once a day:
 *
 *   GET https://open.er-api.com/v6/latest/USD
 *   { "result": "success", "base_code": "USD",
 *     "rates": { "USD": 1, "EUR": 0.92, "GBP": 0.79, ... } }
 *
 * Same shape as NftService: the fetch is injectable so tests can
 * fixture it, and the parse is a pure companion function. Rates
 * are display-only — nothing in valuation or any safety gate
 * reads them. Caching and fallback live in the ViewModel +
 * FiatMoney.displayFor; this service only fetches and parses.
 */
class FxRateService(
    private val getJson: suspend (String) -> JsonObject = ::defaultGetJson,
) {
    /** Rates from USD into every supported currency (USD itself is 1). */
    suspend fun fetchRates(): Map<FiatCurrency, BigDecimal> =
        parseRates(getJson(RATES_URL))

    companion object {
        const val RATES_URL = "https://open.er-api.com/v6/latest/USD"

        private val json = Json { ignoreUnknownKeys = true }
        private val http = com.bawa.wallet.net.HouseHttp.client(15, 25)

        private suspend fun defaultGetJson(url: String): JsonObject =
            withContext(Dispatchers.IO) {
                val request = Request.Builder().url(url).get().build()
                http.newCall(request).execute().use { response ->
                    check(response.isSuccessful) { "FX rates HTTP ${response.code}" }
                    val body = com.bawa.wallet.net.HouseHttp.cappedBodyText(
                        response.body,
                        com.bawa.wallet.net.HouseHttp.SMALL_BODY_BYTES,
                    ).orEmpty()
                    json.parseToJsonElement(body).jsonObject
                }
            }

        /**
         * Pure parse of one response — fixture-tested. Anything
         * that is not a success payload with a positive numeric
         * rate yields no entry for that currency (never a zero or
         * negative rate: the caller's fallback shows USD instead).
         */
        fun parseRates(root: JsonObject): Map<FiatCurrency, BigDecimal> {
            if (root["result"]?.let { (it as? JsonPrimitive)?.contentOrNull } != "success") {
                return emptyMap()
            }
            // DEEP-FIX (DL-141): every rate is interpreted as
            // USD-based; a payload that declares a different base
            // must never be read as USD rates. An absent base_code
            // is accepted (legacy payloads predate the field).
            val baseCode = (root["base_code"] as? JsonPrimitive)?.contentOrNull
            if (baseCode != null && baseCode != "USD") return emptyMap()
            val rates = root["rates"] as? JsonObject ?: return emptyMap()
            return FiatCurrency.entries.mapNotNull { currency ->
                if (currency == FiatCurrency.USD) {
                    currency to BigDecimal.ONE
                } else {
                    val raw = (rates[currency.code] as? JsonPrimitive)?.contentOrNull
                        ?: return@mapNotNull null
                    val rate = com.bawa.wallet.net.RemoteDecimal.parse(raw)
                        ?.takeIf { it.signum() > 0 }
                        ?: return@mapNotNull null
                    currency to rate
                }
            }.toMap()
        }
    }
}
