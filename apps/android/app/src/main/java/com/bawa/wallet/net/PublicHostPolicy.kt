package com.bawa.wallet.net

import okhttp3.Interceptor
import java.io.IOException

/**
 * Batch 9 security sweep: the ONE public-host rule for
 * untrusted URLs (in-app browser navigation, NFT metadata
 * fetch, NFT/token artwork). The three call sites each had
 * a hand-rolled check and each missed a different
 * canonicalisation a resolver/Chromium applies:
 *
 * - short IPv4 forms: 127.1 == 127.0.0.1
 * - hex/octal labels: 0x7f.0.0.1 / 0177.0.0.1 == 127.0.0.1
 * - trailing dot: 127.0.0.1. / localhost. == the bare host
 * - userinfo: https://evil.com:443@127.0.0.1/ connects to
 *   127.0.0.1, whatever a string slice reads as the host
 *
 * Rules: parse as a URI (never string-slice), https only,
 * no userInfo, real host, no localhost/private names, no
 * IPv6 literals, labels are plain DNS labels, and a host
 * whose labels are all numeric forms is an IP literal in
 * disguise — only a canonical dotted quad (decimal, no
 * leading zeros) may pass, and only when [allowIpLiteral]
 * and the address is not private/reserved. The browser
 * passes allowIpLiteral=false (a DApp link has no business
 * pointing at a raw address); NFT metadata/artwork allow
 * canonical public quads (some art hosts are bare IPs).
 *
 * DNS rebinding (a public name resolving to a LAN address)
 * is not decidable at the URL layer; https still requires a
 * certificate for the public name on every hop.
 */
object PublicHostPolicy {

    private val PRIVATE_SUFFIXES = listOf(
        ".localhost", ".local", ".internal", ".lan", ".home",
    )

    /** True when [url] is https, carries no userInfo, and
     *  its host is public under [isPublicHost]. */
    fun isPublicHttpsUrl(url: String, allowIpLiteral: Boolean): Boolean {
        val uri = runCatching { java.net.URI(url.trim()) }.getOrNull()
            ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        if (uri.userInfo != null) return false
        return isPublicHost(uri.host, allowIpLiteral)
    }

    fun isPublicHost(host: String?, allowIpLiteral: Boolean): Boolean {
        if (host.isNullOrBlank()) return false
        // IPv6 literals (URI.host keeps no brackets) and any
        // colon form refuse outright.
        if (host.contains(':')) return false
        val h = host.lowercase().removeSuffix(".")
        if (h.isEmpty() || h == "localhost") return false
        if (PRIVATE_SUFFIXES.any { h.endsWith(it) }) return false
        if (!h.contains('.')) return false
        val labels = h.split('.')
        // Plain DNS labels only: no empty label (a..b), no
        // underscore/unicode/percent tricks, no hyphen edge.
        if (labels.any { label ->
                label.isEmpty() || label.length > 63 ||
                    label.first() == '-' || label.last() == '-' ||
                    label.any { it !in 'a'..'z' && it !in '0'..'9' && it != '-' }
            }
        ) {
            return false
        }
        // All-numeric-form labels = an IP literal in some
        // encoding (decimal, 0x hex; leading-zero decimal is
        // octal to inet_aton). Only the canonical quad may
        // pass, never a short/hex/octal spelling.
        if (labels.all { isNumericLabel(it) }) {
            if (!allowIpLiteral) return false
            if (labels.size != 4) return false
            val octets = labels.map { label ->
                if (label.length > 1 && label.first() == '0') {
                    return false // octal spelling, not canonical
                }
                label.toIntOrNull()?.takeIf { it in 0..255 }
                    ?: return false
            }
            return !isPrivateOrReserved(octets)
        }
        // A name whose final label is a numeric form is an
        // inet_aton tail (evil.127.1 style / name.0x7f):
        // resolvers may still read it as an address.
        if (isNumericLabel(labels.last())) return false
        return true
    }

    /** Decimal digits, or a 0x-prefixed hex label. */
    private fun isNumericLabel(label: String): Boolean =
        label.isNotEmpty() && (
            label.all { it.isDigit() } ||
                (label.length > 2 && label.startsWith("0x") &&
                    label.drop(2).all { it in '0'..'9' || it in 'a'..'f' })
            )

    /** IANA special-purpose IPv4 ranges that must never be
     *  fetched as "public" artwork/metadata. */
    private fun isPrivateOrReserved(octets: List<Int>): Boolean {
        val (a, b, c) = Triple(octets[0], octets[1], octets[2])
        return when {
            a == 0 || a == 10 || a == 127 -> true
            a == 100 && b in 64..127 -> true // CGNAT shared
            a == 169 && b == 254 -> true // link-local
            a == 172 && b in 16..31 -> true
            a == 192 && b == 0 && c == 0 -> true // 192.0.0.0/24
            a == 192 && b == 0 && c == 2 -> true // TEST-NET-1
            a == 192 && b == 88 && c == 99 -> true // 6to4 relay (deprecated)
            a == 192 && b == 168 -> true
            a == 198 && b in 18..19 -> true // benchmarking
            a == 198 && b == 51 && c == 100 -> true // TEST-NET-2
            a == 203 && b == 0 && c == 113 -> true // TEST-NET-3
            a >= 224 -> true // multicast + reserved + broadcast
            else -> false
        }
    }

    /**
     * Batch 9: per-hop redirect guard. An initial-host check
     * alone is bypassed by a public host answering
     * 302 -> https://192.168.1.1/… — OkHttp follows redirects
     * inside the call, so only a NETWORK interceptor sees
     * every hop. Each hop must stay https on a public host
     * (canonical public IP quads allowed, as artwork/metadata
     * hosts may be bare IPs) with no userInfo.
     */
    fun redirectGuardInterceptor(): Interceptor = Interceptor { chain ->
        val url = chain.request().url
        val ok = url.scheme == "https" &&
            url.username.isEmpty() && url.password.isEmpty() &&
            isPublicHost(url.host, allowIpLiteral = true)
        if (!ok) {
            throw IOException("blocked non-public redirect hop")
        }
        chain.proceed(chain.request())
    }
}
