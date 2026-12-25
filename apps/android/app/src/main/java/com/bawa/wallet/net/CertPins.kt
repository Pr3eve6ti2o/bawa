package com.bawa.wallet.net

import okhttp3.CertificatePinner

/**
 * CORE-174: certificate pinning for stable hosts, with
 * backup pins and a rotation plan — implemented so it can
 * never brick the app.
 *
 * Honest state: [PINS] holds two hosts whose leaf +
 * intermediate pins were captured twice, on different
 * days/networks, with identical results (11 Dec 2026 via
 * CONNECT proxy; 25 Dec 2026 direct from the build VM —
 * evidence in CERT-PINNING.md). A pin is a SHA-256 of a
 * host's SubjectPublicKeyInfo; a wrong or stale pin is a
 * hard TLS failure for every user until an app update, so
 * pins must be captured from the live hosts and verified
 * that way — never written from memory. Every other host
 * is unpinned: named ones are in [EXCLUDED] with the
 * reason, and pinning is a no-op for them.
 *
 * Rules enforced here:
 *  - a pinned host needs >= 2 pins (live + backup on a
 *    different key), or it is not pinned at all;
 *  - pins must be well-formed `sha256/<base64 32 bytes>`;
 *  - every entry carries a review-by date; an entry past
 *    it is dropped (fail-open to normal TLS validation,
 *    never fail-closed into a brick) and must be re-captured
 *    before it can pin again.
 */
object CertPins {

    data class HostPins(
        val host: String,
        /** `sha256/…` SPKI pins: live first, then backup(s). */
        val pins: List<String>,
        /** Epoch millis after which these pins must be re-captured. */
        val reviewByMillis: Long,
    )

    /**
     * Verified pins only. Capture 1 (11 Dec 2026) and
     * capture 2 (25 Dec 2026, different day/network)
     * agreed exactly on leaf + intermediate for both
     * hosts — see CERT-PINNING.md. Review-by is
     * capture 2 + 90 days (25 Mar 2027 UTC); past it the
     * entries drop out fail-open until re-captured.
     * The intermediate pin is the backup: leaf rotation
     * under the same intermediate still verifies.
     */
    val PINS: List<HostPins> = listOf(
        HostPins(
            host = "mainnet.base.org",
            pins = listOf(
                "sha256/eFCs5Q7Jfln2toplYY0hRtvtCCZuSMHMYUQxUrjAOp0=",
                "sha256/kIdp6NNEd8wsugYyyIYFsi1ylMCED3hZbSR8ZFsa/A4=",
            ),
            reviewByMillis = 1_805_932_800_000L,
        ),
        HostPins(
            host = "arb1.arbitrum.io",
            pins = listOf(
                "sha256/drE8NTpYza4X8HpGmaWrl6Hr520fpHorI1demI557cQ=",
                "sha256/brzvtCELCIZUo4sD/qPX0ccRtPsd3DY6RfmxpOU9oB4=",
            ),
            reviewByMillis = 1_805_932_800_000L,
        ),
    )

    /**
     * Hosts deliberately not pinned, with the reason.
     * User-configured RPC/indexer hosts are excluded by
     * construction (unknown at build time); the named
     * exclusions are the app's own endpoints whose TLS
     * identity rotates or is CDN-fronted.
     */
    val EXCLUDED: Map<String, String> = mapOf(
        "li.quest" to "swap quotes; CDN-fronted, key rotation would brick swaps",
        "api.dexscreener.com" to "price reads; CDN-fronted, failure is already non-fatal",
        "api.geckoterminal.com" to "market reads; CDN-fronted",
        "raw.githubusercontent.com" to "token icons; GitHub CDN, avatar fallback exists",
        "mempool.space" to "BTC reads/broadcast; pinning risks bricking broadcast on rotation",
        "api.mainnet-beta.solana.com" to "SOL RPC; public endpoint, user-replaceable",
        "api.binance.com" to "price tickers + public chart candles; CDN-fronted",
        "api.exchange.coinbase.com" to "public chart candles; CDN-fronted, failure falls back to DEX sources",
        // Batch 14 CCXT failover venues: public chart candles
        // only, every failure falls through to the next venue
        // and then to DEX sources, so a pin rotation must
        // never brick charts.
        "api.kraken.com" to "public chart candles; CDN-fronted, failover exists",
        "www.okx.com" to "public chart candles + tickers; CDN-fronted, failover exists",
        "api.bybit.com" to "public chart candles; CDN-fronted, failover exists",
        "www.bitstamp.net" to "public chart candles; CDN-fronted, failover exists",
        "api.mexc.com" to "public chart candles; CDN-fronted, failover exists",
        "api.kucoin.com" to "public chart candles; CDN-fronted, failover exists",
        "api.bitget.com" to "public chart candles; CDN-fronted, failover exists",
        "api.gateio.ws" to "public chart candles; CDN-fronted, failover exists",
        "api.crypto.com" to "public chart candles; CDN-fronted, failover exists",
        "api-pub.bitfinex.com" to "public chart candles; CDN-fronted, failover exists",
        "open.er-api.com" to "FX rates; non-critical, cached fallback",
        "api.gopluslabs.io" to "token screening; failure already gates via SafetyGates",
        "aggregator-api.kyberswap.com" to "swap quotes; CDN-fronted, like LI.FI",
        // Mega cross-swap comparison sources: quote-only,
        // failure-isolated, CDN-fronted like LI.FI/Kyber.
        "api.relay.link" to "swap quotes; CDN-fronted, comparison-only",
        "backend.gas.zip" to "gas quotes; CDN-fronted, comparison-only",
        "api.ston.fi" to "TON swap simulation; CDN-fronted, comparison-only",
    )

    private val PIN_SHAPE = Regex("""sha256/[A-Za-z0-9+/]{43}=""")

    fun isWellFormedPin(pin: String): Boolean = PIN_SHAPE.matches(pin)

    /** Entries safe to enforce at [nowMillis]: >=2 well-formed pins, not past review. */
    fun activePins(nowMillis: Long, entries: List<HostPins> = PINS): List<HostPins> =
        entries.filter { entry ->
            entry.pins.size >= 2 &&
                entry.pins.distinct().size == entry.pins.size &&
                entry.pins.all(::isWellFormedPin) &&
                nowMillis <= entry.reviewByMillis &&
                entry.host !in EXCLUDED
        }

    /** The pinner for [HouseHttp], or null when nothing is safely pinnable. */
    fun pinner(nowMillis: Long = System.currentTimeMillis()): CertificatePinner? {
        val active = activePins(nowMillis)
        if (active.isEmpty()) return null
        val builder = CertificatePinner.Builder()
        for (entry in active) {
            for (pin in entry.pins) builder.add(entry.host, pin)
        }
        return builder.build()
    }
}
