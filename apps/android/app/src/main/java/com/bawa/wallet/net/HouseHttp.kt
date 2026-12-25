package com.bawa.wallet.net

import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * DEEP-FIX (DL-133): the one place the keyless read services
 * build their HTTP client, so the construction boilerplate
 * exists once. Each service keeps its OWN timeout values —
 * they are parameters, not house constants — and each service
 * still owns its client instance (no shared connection pool
 * semantics change beyond what OkHttp already shares).
 *
 * CORE-174/WB-12: every house client carries the verified
 * certificate pins (CertPins — two default-RPC hosts
 * enforced since the matching second capture on
 * 25 Dec 2026, fail-open past review, never a brick) and
 * an explicit no-cookie jar: no endpoint gets a persistent
 * identifier to correlate requests with.
 *
 * User-Agent: every house request carries [USER_AGENT]
 * unless the call site set its own (MarketHttp and the
 * NFT/swap clients do, and theirs wins). Without this the
 * default OkHttp agent went out on RPC/history reads —
 * some public endpoints bot-filter it with 403s, and it
 * fingerprints the HTTP library version. The house value
 * is deliberately generic: no app version, no device id.
 *
 * B7-03: connect + read alone left two holes. OkHttp's read
 * timeout is per-read idle time, so a slow-trickle endpoint
 * (a user-added custom RPC, a compromised indexer) could
 * hold a call indefinitely a byte at a time; and there was
 * no write timeout at all. Every house client now also gets
 * a write timeout (the service's read budget — request
 * bodies here are small JSON, so that is generous) and a
 * total call ceiling of connect + write + read, so one call
 * can never outlive the sum of its own phase budgets. The
 * exchange chart tier keeps its tighter 4 s call timeout on
 * top of this (MarketService), unchanged.
 *
 * B7-03 body caps: [cappedBodyText] is the one capped body
 * read every house call site uses instead of the unbounded
 * `body.string()`, which buffered a hostile/broken response
 * whole into a String (OOM crash on a read path). Caps are
 * sized per service class below — legitimately large legs
 * (RPC getLogs, history/NFT/approvals pages, Solana account
 * lists) get [LARGE_BODY_BYTES]; ordinary JSON reads get
 * [STANDARD_BODY_BYTES]; tiny fixed-shape reads (FX table,
 * GoPlus screen, OpenSea key mint) get [SMALL_BODY_BYTES].
 * LearnFeed keeps its own tighter 2 MB feed cap.
 */
object HouseHttp {

    /** Generic house User-Agent (see class doc). */
    const val USER_AGENT: String = "BawaWallet/1.0 (Android)"

    /** Pure: [request] with [USER_AGENT] added only when the
     *  call site did not set its own User-Agent. */
    internal fun withUserAgent(request: Request): Request =
        if (request.header("User-Agent") != null) {
            request
        } else {
            request.newBuilder().header("User-Agent", USER_AGENT).build()
        }

    /** Tiny fixed-shape JSON (FX rates, GoPlus, key mint). */
    const val SMALL_BODY_BYTES: Long = 2L * 1024 * 1024

    /** Ordinary JSON reads (prices, market, swap quotes). */
    const val STANDARD_BODY_BYTES: Long = 8L * 1024 * 1024

    /** Legitimately large pages (logs, history, NFT, accounts). */
    const val LARGE_BODY_BYTES: Long = 16L * 1024 * 1024

    /** A response body past its cap. An [IOException] so every
     *  existing fetch-failure path (runCatching / catch
     *  Exception / endpoint failover) treats it exactly like a
     *  socket failure; the message carries no URL or body
     *  text (SA-05). */
    class BodyTooLargeException : IOException("response too large")

    /** Batch11 audit B11-01: nesting past [MAX_JSON_DEPTH].
     *  An [IOException] for the same reason as
     *  [BodyTooLargeException]: every fetch-failure path
     *  treats it as a failed read, never a crash. */
    class BodyTooDeepException : IOException("response too deeply nested")

    /** Batch11 audit B11-01: bracket-nesting ceiling for a
     *  JSON body. The byte caps above still admit ~4M nested
     *  '[' in an 8 MB body, and the JSON tree parser recurses
     *  per level — a hostile/broken endpoint (a user-added
     *  custom RPC above all) could stack-overflow the process,
     *  an Error the catch-Exception failure paths never see.
     *  LearnFeed's XML parser already caps depth the same way.
     *  128 is far past any legitimate payload here (NFT
     *  metadata / simulation shapes nest ~10 deep). */
    const val MAX_JSON_DEPTH: Int = 128

    /**
     * Batch 9: [publicHostsOnly] adds the per-hop redirect
     * guard (PublicHostPolicy) for clients fetching
     * UNTRUSTED URLs (NFT metadata, artwork) — every redirect
     * hop must stay https on a public host. Default off:
     * RPC/indexer clients keep reaching user-chosen custom
     * endpoints (incl. loopback dev) exactly as before.
     */
    fun client(
        connectTimeoutSeconds: Long,
        readTimeoutSeconds: Long,
        publicHostsOnly: Boolean = false,
    ): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(connectTimeoutSeconds, TimeUnit.SECONDS)
            .readTimeout(readTimeoutSeconds, TimeUnit.SECONDS)
            // B7-03: write + total-call ceilings (see class doc).
            .writeTimeout(readTimeoutSeconds, TimeUnit.SECONDS)
            .callTimeout(
                connectTimeoutSeconds + 2 * readTimeoutSeconds,
                TimeUnit.SECONDS,
            )
            .cookieJar(CookieJar.NO_COOKIES)
            // Application interceptor: runs before OkHttp's
            // bridge adds its default agent, so the house
            // value is what goes out (call-site values win).
            .addInterceptor { chain ->
                chain.proceed(withUserAgent(chain.request()))
            }
        if (publicHostsOnly) {
            builder.addNetworkInterceptor(
                PublicHostPolicy.redirectGuardInterceptor(),
            )
        }
        CertPins.pinner()?.let { builder.certificatePinner(it) }
        return builder.build()
    }

    /**
     * Reads [body] as text, refusing anything past [maxBytes].
     * Null body reads as null (callers keep their existing
     * "empty response" handling). A declared Content-Length
     * past the cap is refused before a byte is read; a lying
     * or chunked body is cut off as soon as the running total
     * passes the cap, so memory never holds more than the cap
     * plus one chunk. Charset follows the Content-Type exactly
     * as `ResponseBody.string()` did (UTF-8 default).
     */
    fun cappedBodyText(body: ResponseBody?, maxBytes: Long): String? {
        if (body == null) return null
        if (body.contentLength() > maxBytes) throw BodyTooLargeException()
        val charset = body.contentType()?.charset(Charsets.UTF_8)
            ?: Charsets.UTF_8
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16_384)
        body.byteStream().use { input ->
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                if (out.size() > maxBytes) throw BodyTooLargeException()
            }
        }
        val text = String(out.toByteArray(), charset)
        // B11-01: refuse pathological nesting before any
        // recursive parser sees the text. Every house call
        // site reads JSON; the scan is string-aware so
        // brackets inside string values never count.
        if (jsonDepth(text) > MAX_JSON_DEPTH) throw BodyTooDeepException()
        return text
    }

    /** Pure: the deepest {} / [] nesting in [text], ignoring
     *  brackets inside JSON strings (backslash escapes
     *  honoured). Unbalanced closers floor at zero — shape
     *  validation stays the parser's job; this is only the
     *  recursion bound. */
    internal fun jsonDepth(text: String): Int {
        var depth = 0
        var deepest = 0
        var inString = false
        var escaped = false
        for (c in text) {
            if (inString) {
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> inString = false
                }
            } else {
                when (c) {
                    '"' -> inString = true
                    '{', '[' -> {
                        depth++
                        if (depth > deepest) deepest = depth
                    }
                    '}', ']' -> if (depth > 0) depth--
                }
            }
        }
        return deepest
    }
}
