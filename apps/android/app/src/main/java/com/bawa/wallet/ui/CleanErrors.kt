package com.bawa.wallet.ui

import com.bawa.wallet.LocalizedLine
import com.bawa.wallet.R
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * LAUNCH (15 Dec 2026): the one clean-error mapper for
 * non-send surfaces. Bawa: "do not display these errors
 * openly" — raw exception text (HTTP codes, hostnames, RPC
 * bodies, internal kind names) is diagnostics, never user
 * copy. Every line here is one short mainstream sentence
 * plus the next step, returned as a [LocalizedLine]
 * resource (SA-01 batch 13; [subject] arrives already
 * localised by the caller); the raw text stays in logs. Behind a
 * Details tap only the scrubbed [details] form may show
 * (RETEST10H SA-19: no raw exception/HTTP/hostname text is
 * user-visible, even one tap deep).
 *
 * Send/swap keep SendErrorPresentation (same discipline,
 * allowlist inversion landed with this file). Signing and
 * safety warnings are NOT routed through here and are
 * never softened.
 */
object CleanErrors {

    enum class Context { LOAD, FORM, IMPORT, ACTION }

    /** One clean line for [raw] in [context]; [subject] is
     *  the wallet-authored noun ("collectibles", "history"). */
    fun line(raw: String?, context: Context, subject: String): LocalizedLine {
        // F-04: cap before trim/lowercase/scan — a huge RPC
        // body must not be walked in full on the UI path.
        // Classification markers sit early in real failures;
        // anything past the cap classifies generic, which is
        // still a clean line.
        val text = raw?.take(MAX_INPUT_CHARS)?.trim().orEmpty()
        return classify(text.lowercase(), false, context, subject)
    }

    private fun classify(
        lower: String,
        typedUnreachable: Boolean,
        context: Context,
        subject: String,
    ): LocalizedLine = when {
            isRateLimited(lower) ->
                LocalizedLine.Resource(R.string.clean_error_rate_limited)
            // Batch 3 fault fix, deliberate 404 ordering:
            // an explicit 404 / not-found means the server
            // ANSWERED — it wins over the generic HTTP-4xx
            // unreachable bucket below, so the user is not
            // told to check a connection that just worked.
            // 400/403/5xx carry no such meaning and stay on
            // the connection line. (Before: "HTTP 404" read
            // as offline while bare "404" read as not-found.)
            // A typed network failure in the cause chain is
            // ground truth and beats any not-found wording
            // in a wrapper message.
            typedUnreachable -> unreachableLine(context, subject)
            isNotFound(lower) -> when (context) {
                Context.LOAD -> LocalizedLine.Resource(
                    R.string.clean_error_not_found_load, listOf(subject),
                )
                Context.FORM ->
                    LocalizedLine.Resource(R.string.clean_error_not_found_form)
                Context.IMPORT ->
                    LocalizedLine.Resource(R.string.clean_error_not_found_import)
                Context.ACTION ->
                    LocalizedLine.Resource(R.string.clean_error_not_found_action)
            }
            isUnreachable(lower) -> unreachableLine(context, subject)
            else -> when (context) {
                Context.LOAD -> LocalizedLine.Resource(
                    R.string.clean_error_generic_load, listOf(subject),
                )
                Context.FORM ->
                    LocalizedLine.Resource(R.string.clean_error_generic_form)
                Context.IMPORT ->
                    LocalizedLine.Resource(R.string.clean_error_generic_import)
                Context.ACTION ->
                    LocalizedLine.Resource(R.string.clean_error_generic_action)
            }
    }

    private fun unreachableLine(
        context: Context,
        subject: String,
    ): LocalizedLine = when (context) {
        Context.LOAD -> LocalizedLine.Resource(
            R.string.clean_error_unreachable_load, listOf(subject),
        )
        Context.FORM ->
            LocalizedLine.Resource(R.string.clean_error_unreachable_form)
        Context.IMPORT ->
            LocalizedLine.Resource(R.string.clean_error_unreachable_import)
        Context.ACTION ->
            LocalizedLine.Resource(R.string.clean_error_unreachable_action)
    }

    /**
     * Batch 3 fault fix: walk the WHOLE cause chain, not
     * just the top message. Real legs wrap the failure
     * ("Collectibles couldn't load on Ethereum right now."
     * caused by UnknownHostException("api.routescan.io")) —
     * the authored wrapper carries no offline marker and
     * the host-only cause message carries none either, so
     * message-only classification read offline as generic.
     * Classification is by exception TYPE for the network
     * family (unknown host, connect, socket timeout, SSL)
     * wherever it sits in the chain, plus every message in
     * the chain for the text markers. Bounded and
     * cycle-safe; raw text still never reaches the line.
     */
    fun line(raw: Throwable?, context: Context, subject: String): LocalizedLine {
        if (raw == null) return line(null as String?, context, subject)
        val seen = java.util.Collections.newSetFromMap(
            java.util.IdentityHashMap<Throwable, Boolean>(),
        )
        val messages = StringBuilder()
        var typedUnreachable = false
        var current: Throwable? = raw
        var depth = 0
        while (current != null && depth < MAX_CAUSE_DEPTH &&
            seen.add(current)
        ) {
            if (current is UnknownHostException ||
                current is ConnectException ||
                current is SocketTimeoutException ||
                current is SSLException
            ) {
                typedUnreachable = true
            }
            current.message?.let {
                if (messages.isNotEmpty()) messages.append(' ')
                messages.append(it.take(MAX_INPUT_CHARS))
            }
            current = current.cause
            depth++
        }
        return classify(
            messages.toString().take(MAX_INPUT_CHARS).lowercase(),
            typedUnreachable, context, subject,
        )
    }

    /**
     * RETEST10H SA-19: the only form of a raw failure a
     * Details tap may show. URLs, hostnames, IP literals,
     * HTTP status wording, exception class names, JSON
     * bodies and long hex/base64 blobs (addresses, hashes,
     * keys) are stripped; what remains is the node's plain
     * reason ("out of gas", "seqno mismatch") or, when
     * nothing plain survives, a generic diagnostic line.
     * Wallet-authored plain copy passes through unchanged
     * (F-04: generic words like "RPC"/"JSON" in authored
     * copy are not scrubbed — provider NAMES still are,
     * wherever they appear). Input is capped before any
     * regex runs and output length-capped, so a body dump
     * can neither stall the UI path nor fill the sheet.
     */
    fun details(raw: String?): LocalizedLine {
        var text = raw?.take(MAX_INPUT_CHARS)?.trim().orEmpty()
        if (text.isEmpty()) return GENERIC_DETAILS
        text = IPV6_REGEX.replace(text, " ")
        text = URL_REGEX.replace(text, " ")
        text = HOST_REGEX.replace(text, " ")
        text = IP_REGEX.replace(text, " ")
        text = HTTP_REGEX.replace(text, " ")
        text = EXCEPTION_REGEX.replace(text, " ")
        text = JSON_REGEX.replace(text, " ")
        text = BLOB_REGEX.replace(text, " ")
        text = PROVIDER_REGEX.replace(text, " ")
        // Tidy punctuation orphaned by the stripping.
        text = text.replace(Regex("""[{}\[\]"]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .replace(Regex("""\(\s*\)"""), "")
            .replace(Regex("""\s+([,.;:])"""), "$1")
            .trim(' ', '-', ':', ';', ',', '(', ')')
        if (text.length < 4 || text.none { it.isLetter() }) {
            return GENERIC_DETAILS
        }
        // The scrubbed remainder is node/authored diagnostic
        // text, not a policy sentence: it rides as Authored.
        return LocalizedLine.Authored(
            if (text.length > MAX_DETAILS_CHARS) {
                text.take(MAX_DETAILS_CHARS).trimEnd() + "…"
            } else {
                text
            },
        )
    }

    val GENERIC_DETAILS: LocalizedLine =
        LocalizedLine.Resource(R.string.clean_error_generic_details)

    private const val MAX_DETAILS_CHARS = 240

    /** F-04: raw input cap, applied before trim/regex. */
    private const val MAX_INPUT_CHARS = 2000

    private val URL_REGEX = Regex("""(?i)\b[a-z][a-z0-9+.-]*://\S+""")
    // Bare hostnames: dotted labels ending in an alpha TLD
    // of 2+ chars, any TLD (the known-list version let
    // .gg/.fun/.sh hosts through). Requires a dot with no
    // following space, so plain sentences never match.
    private val HOST_REGEX =
        Regex("""(?i)\b(?:[a-z0-9-]+\.)+[a-z]{2,}(?::\d+)?(?:/\S*)?""")
    private val IP_REGEX = Regex("""\b\d{1,3}(?:\.\d{1,3}){3}(?::\d+)?\b""")
    // Batch 3 fault fix: IPv6 literals are diagnostics
    // too — bracketed-with-port, compressed (::), full
    // (>=4 groups, sparing HH:MM:SS times) and the
    // unbracketed OkHttp connect form (address + port
    // tail). Runs before HOST/IP/JSON so no fragment of
    // the literal survives another rule.
    private val IPV6_REGEX = Regex(
        """(?i)\[(?:[0-9a-f]{0,4}:){2,7}[0-9a-f]{0,4}\](?::\d{1,5})?""" +
            """|(?<![0-9a-z:])::ffff:\d{1,3}(?:\.\d{1,3}){3}(?![0-9a-z:])""" +
            """|(?<![0-9a-z:])(?:[0-9a-f]{1,4}(?::[0-9a-f]{1,4})*)?::(?:[0-9a-f]{1,4}(?::[0-9a-f]{1,4})*)?(?:%[0-9a-z_-]+)?(?![0-9a-z:])""" +
            """|(?<![0-9a-z:])(?:[0-9a-f]{1,4}:){3,7}[0-9a-f]{1,4}(?![0-9a-z:])""",
    )
    private const val MAX_CAUSE_DEPTH = 16
    private val HTTP_REGEX =
        Regex(
            """(?i)\bhttp(?:/\d(?:\.\d)?)?\s*\d{0,3}\b""" +
                """|\b(?:status(?:\s+code)?|error|code)\s*[:#]?\s*[45]\d\d\b""",
        )
    private val EXCEPTION_REGEX =
        Regex("""\b(?:[a-z][\w]*\.)*[A-Z]\w*(?:Exception|Error)\b:?""")
    private val JSON_REGEX = Regex("""\{[^{}]*\}|\[[^\[\]]*\]""")
    // Long hex (0x… or bare) and base64-ish blobs.
    private val BLOB_REGEX =
        Regex(
            """\b0x[0-9a-fA-F]{8,}\b|\b[0-9a-fA-F]{32,}\b""" +
                """|\b[A-Za-z0-9+/=_-]{40,}\b|\b\d{16,}\b""",
        )
    // Provider/indexer names are diagnostics, not user
    // copy, even behind Details. F-04: generic "rpc"/"json"
    // are NOT scrubbed — they appear in wallet-authored
    // copy ("That RPC didn't answer…", "That is not an RPC
    // overrides file.") which must pass through unchanged,
    // and alone they name no provider, host or status.
    private val PROVIDER_REGEX = Regex(
        """(?i)\b(?:blockscout|routescan|opensea|li\.fi|jupiter|kyber(?:swap)?""" +
            """|goplus|dexscreener|coingecko|coinbase|ankr|helius""" +
            """|alchemy|infura|drpc|publicnode|etherscan|binance|kraken)\b""",
    )

    private fun isRateLimited(lower: String): Boolean =
        "429" in lower || "rate limit" in lower || "too many requests" in lower

    private fun isUnreachable(lower: String): Boolean =
        listOf(
            "http 4", "http 5", "unable to resolve host",
            "failed to connect", "connection reset",
            "network is unreachable", "timeout", "timed out",
            "ssl", "all rpc endpoints failed", "blockscout",
            "unreachable", "eofexception", "socket",
        ).any { it in lower }

    private fun isNotFound(lower: String): Boolean =
        "404" in lower || "not found" in lower ||
            "no history reader" in lower || "not available" in lower
}
