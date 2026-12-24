package com.bawa.wallet.qr

import com.bawa.wallet.nonevm.AptosAddress
import com.bawa.wallet.nonevm.CardanoAddress
import com.bawa.wallet.nonevm.CosmosAddress
import com.bawa.wallet.nonevm.CosmosChains
import com.bawa.wallet.nonevm.SuiAddress
import com.bawa.wallet.nonevm.TonAddress
import com.bawa.wallet.nonevm.TronAddress
import com.bawa.wallet.nonevm.UtxoAddress
import java.math.BigDecimal
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * RECHECK F2 (R13): keyless payment links for the non-EVM
 * chains — creation and parsing, original implementation.
 *
 * EVM payment requests already exist as EIP-681
 * ([PaymentUri], Receive's amount QR — core), and
 * BTC/SOL already parse BIP-21 / Solana Pay
 * in [ScanRouting]. R13 was the missing remainder: no way
 * to create or parse a payment link for the other chains.
 * Precedent decision (recorded in recheck/FIX-F2.md):
 * payment links are an extension of the core receive/send
 * surfaces — like the Receive amount request and scan
 * routing, both core — not an extra section, so they
 * are NOT gated. Creating one is a Copy action on Receive /
 * the chain detail; parsing rides the one scan classifier.
 *
 * Link shape: `<scheme>:<address>[?amount=<decimal>]` with
 * the chain's conventional scheme (bitcoin/litecoin/…,
 * cosmos/osmosis/…, tron/sui/aptos/cardano). Two standard
 * exceptions: TON uses the ecosystem's
 * `ton://transfer/<address>?amount=<nano>` (amount in
 * nano-TON, converted exactly), and Bitcoin Cash's address
 * already carries its `bitcoincash:` prefix, so the link
 * is the address plus the optional amount query.
 *
 * Parsing fails closed: the address must pass the chain's
 * own validator (checksum included), the amount must be a
 * positive decimal within the chain's precision, unknown
 * `req-` parameters are refused (the BIP-21 rule), and a
 * repeated amount is refused. A link never signs and never
 * broadcasts — it prefills the chain's send form with the
 * imported fields locked, exactly like a scanned BIP-21.
 */
object PaymentLinks {

    /** One chain's link facts. [decimals] caps amount precision. */
    data class LinkChain(
        val kind: String,
        val scheme: String,
        val decimals: Int,
    )

    val CHAINS: List<LinkChain> = listOf(
        LinkChain("BTC", "bitcoin", 8),
        // BH-012: SOL had no payment link while ETH/BTC did.
        LinkChain("SOL", "solana", 9),
        LinkChain("BCH", "bitcoincash", 8),
        LinkChain("LTC", "litecoin", 8),
        LinkChain("DOGE", "dogecoin", 8),
        LinkChain("DASH", "dash", 8),
        LinkChain("ZEC", "zcash", 8),
        LinkChain("ATOM", "cosmos", 6),
        LinkChain("OSMO", "osmosis", 6),
        LinkChain("TIA", "celestia", 6),
        LinkChain("INJ", "injective", 18),
        LinkChain("SEI", "sei", 6),
        LinkChain("RUNE", "thorchain", 8),
        LinkChain("CACAO", "mayachain", 10),
        LinkChain("NOBLE", "noble", 6),
        LinkChain("TON", "ton", 9),
        LinkChain("TRX", "tron", 6),
        LinkChain("SUI", "sui", 9),
        LinkChain("APT", "aptos", 8),
        LinkChain("ADA", "cardano", 6),
    )

    private val BY_SCHEME: Map<String, LinkChain> = CHAINS.associateBy { it.scheme }
    private val BY_KIND: Map<String, LinkChain> = CHAINS.associateBy { it.kind }

    fun chainForKind(kind: String): LinkChain? = BY_KIND[kind]

    /** Whether [address] is a valid recipient for [kind] (checksum included). */
    fun isValidAddress(kind: String, address: String): Boolean = when (kind) {
        "BTC" -> ScanRouting.isValidBitcoinAddress(address)
        "SOL" -> ScanRouting.isValidSolanaAddress(address)
        "BCH", "LTC", "DOGE", "DASH", "ZEC" -> UtxoAddress.isValid(kind, address)
        "TON" -> TonAddress.isValid(address)
        "TRX" -> TronAddress.isValid(address)
        "SUI" -> SuiAddress.isValid(address)
        "APT" -> AptosAddress.isValid(address)
        "ADA" -> CardanoAddress.isValid(address)
        else -> if (CosmosChains.isCosmosKind(kind)) {
            CosmosAddress.isValid(kind, address)
        } else {
            false
        }
    }

    /**
     * Builds the payment link for [kind]/[address], with an
     * optional decimal [amountText] in the chain's own unit.
     * Null when the kind has no link form, the address is
     * invalid for the chain, or the amount is not a positive
     * decimal within the chain's precision — a malformed
     * link is never produced.
     */
    fun build(
        kind: String,
        address: String,
        amountText: String? = null,
        // RECHECK F3 (CORE-057/119): BIP-21 label/message, for
        // the UTXO family whose URI standard defines them.
        // Encoded, length-capped, never produced malformed.
        label: String? = null,
        message: String? = null,
    ): String? {
        val chain = BY_KIND[kind] ?: return null
        val addr = address.trim()
        if (!isValidAddress(kind, addr)) return null
        val amount = amountText?.trim()?.takeIf { it.isNotEmpty() }
        if (amount != null && parseAmount(amount, chain.decimals) == null) return null
        val cleanLabel = label?.trim()?.takeIf { it.isNotEmpty() }
        val cleanMessage = message?.trim()?.takeIf { it.isNotEmpty() }
        if ((cleanLabel != null && cleanLabel.length > MAX_LABEL_CHARS) ||
            (cleanMessage != null && cleanMessage.length > MAX_LABEL_CHARS)
        ) {
            return null
        }
        // label/message are BIP-21 fields; other schemes have
        // no standard place for them, so they are refused
        // rather than silently dropped or invented.
        if ((cleanLabel != null || cleanMessage != null) && kind !in UTXO_KINDS) return null
        fun query(base: String): String {
            val params = mutableListOf<String>()
            if (amount != null) params += "amount=$amount"
            if (cleanLabel != null) params += "label=" + encode(cleanLabel)
            if (cleanMessage != null) params += "message=" + encode(cleanMessage)
            return if (params.isEmpty()) base else base + "?" + params.joinToString("&")
        }
        return when (kind) {
            // CashAddr already carries the scheme as its prefix.
            "BCH" -> {
                val prefixed = if (addr.lowercase().startsWith("bitcoincash:")) {
                    addr
                } else {
                    "bitcoincash:$addr"
                }
                query(prefixed)
            }
            // The TON ecosystem form: amount in nano-TON.
            "TON" -> {
                val base = "ton://transfer/$addr"
                if (amount == null) {
                    base
                } else {
                    val nano = BigDecimal(amount).movePointRight(9).toBigIntegerExact()
                    "$base?amount=$nano"
                }
            }
            else -> {
                query("${chain.scheme}:$addr")
            }
        }
    }

    /** BIP-21 label/message cap, build and parse alike. */
    const val MAX_LABEL_CHARS = 200

    /** The UTXO family whose URI standard is BIP-21-shaped. */
    val UTXO_KINDS: Set<String> = setOf("BTC", "BCH", "LTC", "DOGE", "DASH", "ZEC")

    sealed interface Parsed {
        data class Ok(
            val kind: String,
            val address: String,
            val amountText: String?,
            val label: String? = null,
            val message: String? = null,
        ) : Parsed
        data class Fail(val reason: String) : Parsed
    }

    /**
     * Parses a payment link. Null when [raw] carries no
     * scheme this object owns (the caller falls through to
     * its other classifiers); [Parsed.Fail] when the scheme
     * is ours but the link is malformed — that refusal is
     * named, never silently re-routed.
     */
    fun parse(raw: String): Parsed? {
        val text = raw.trim()
        val scheme = text.substringBefore(":", "").lowercase()
        val chain = BY_SCHEME[scheme] ?: return null
        // Bitcoin/Solana keep their dedicated ScanRouting
        // parsers (BIP-21 req- discipline, Solana Pay fields).
        if (chain.kind == "BTC" || chain.kind == "SOL") return null
        var rest = text.substringAfter(":")
        if (chain.kind == "TON" && rest.startsWith("//transfer/")) {
            rest = rest.removePrefix("//transfer/")
        } else if (chain.kind == "TON" && rest.startsWith("//")) {
            return Parsed.Fail("Unsupported TON link form.")
        }
        val addressPart = rest.substringBefore("?")
        val address = decode(addressPart) ?: return Parsed.Fail("Malformed payment link.")
        // BCH: the scheme IS the CashAddr prefix; the full
        // address reattaches it for validation/display.
        val fullAddress = if (chain.kind == "BCH") "bitcoincash:$address" else address
        if (!isValidAddress(chain.kind, fullAddress)) {
            return Parsed.Fail("Invalid ${chain.kind} address in payment link.")
        }
        val query = if (rest.contains("?")) rest.substringAfter("?") else ""
        val params = parseQuery(query) ?: return Parsed.Fail("Malformed query string.")
        for (key in params.keys) {
            if (key.startsWith("req-")) {
                return Parsed.Fail("Unsupported required parameter: $key")
            }
        }
        val amounts = params["amount"].orEmpty()
        if (amounts.size > 1) return Parsed.Fail("Repeated amount field.")
        val amountText = amounts.firstOrNull()?.let { rawAmount ->
            if (chain.kind == "TON" && text.lowercase().startsWith("ton://")) {
                // Ecosystem form: nano-TON integer → decimal text.
                // RETEST10H: digits only, length-capped (a
                // pasted megabyte of digits is not an amount;
                // "+123" is not the ecosystem shape either).
                val nanoText = rawAmount.trim()
                if (nanoText.length > 32 ||
                    nanoText.isEmpty() ||
                    nanoText.any { it !in '0'..'9' }
                ) {
                    return Parsed.Fail("Invalid TON amount.")
                }
                val nano = nanoText.toBigIntegerOrNull()
                    ?: return Parsed.Fail("Invalid TON amount.")
                if (nano.signum() <= 0) return Parsed.Fail("Invalid TON amount.")
                BigDecimal(nano).movePointLeft(9).stripTrailingZeros().toPlainString()
            } else {
                parseAmount(rawAmount, chain.decimals)
                    ?: return Parsed.Fail("Invalid ${chain.kind} amount.")
            }
        }
        // RECHECK F3: BIP-21 label/message — carried, capped,
        // repeat-refused like the amount. Only the UTXO family
        // defines them; elsewhere they are ignored as unknown
        // optional parameters (the BIP-21 rule for non-req-).
        fun singletonText(key: String): String? {
            val values = params[key].orEmpty()
            if (values.size > 1) return null
            return values.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        }
        val label: String?
        val message: String?
        if (chain.kind in UTXO_KINDS) {
            if ((params["label"]?.size ?: 0) > 1) return Parsed.Fail("Repeated label field.")
            if ((params["message"]?.size ?: 0) > 1) return Parsed.Fail("Repeated message field.")
            label = singletonText("label")
            message = singletonText("message")
            if ((label?.length ?: 0) > MAX_LABEL_CHARS ||
                (message?.length ?: 0) > MAX_LABEL_CHARS
            ) {
                return Parsed.Fail("Payment link label/message is too long.")
            }
        } else {
            label = null
            message = null
        }
        return Parsed.Ok(chain.kind, fullAddress, amountText, label, message)
    }

    /**
     * RECHECK F2 (scan routing): the kind a bare address
     * belongs to, or null when it is not unambiguously one
     * of ours. Every candidate must pass its chain's
     * checksum validator, and forms that collide across
     * chains are never guessed: BCH legacy `1…`/`3…` stays
     * Bitcoin's (the existing precedence), and a bare
     * `0x`+64-hex is Sui/Aptos/a hash — ambiguous, refused
     * here (their payment links name the chain explicitly).
     */
    fun classifyBare(address: String): String? {
        val text = address.trim()
        if (text.isEmpty()) return null
        // Cosmos: the hrp names the chain; checksum decides.
        for (chain in CosmosChains.ALL) {
            if (text.lowercase().startsWith(chain.bech32Hrp + "1") &&
                CosmosAddress.isValid(chain.kind, text)
            ) {
                return chain.kind
            }
        }
        // TON friendly (EQ/UQ, 48 chars) or raw 0:hex.
        // Friendly form must carry the workchain-0 EQ/UQ
        // prefix — length+CRC alone could collide with a
        // 48-char Solana key (1-in-65536 CRC), the prefix
        // cannot.
        if (TonAddress.isValid(text) &&
            (text.startsWith("0:") ||
                (text.length == 48 && (text.startsWith("EQ") || text.startsWith("UQ"))))
        ) {
            return "TON"
        }
        if (TronAddress.isValid(text)) return "TRX"
        if (CardanoAddress.isValid(text)) return "ADA"
        // UTXO: CashAddr first (its q/p form is BCH-only),
        // then LTC bech32/legacy, then the legacy chains —
        // version byte + checksum make these unambiguous.
        if (UtxoAddress.isValid("BCH", text) &&
            (text.lowercase().startsWith("bitcoincash:") ||
                text.startsWith("q") || text.startsWith("p"))
        ) {
            return "BCH"
        }
        if (UtxoAddress.isValid("LTC", text)) return "LTC"
        if (UtxoAddress.isValid("DOGE", text)) return "DOGE"
        if (UtxoAddress.isValid("DASH", text)) return "DASH"
        if (UtxoAddress.isValid("ZEC", text)) return "ZEC"
        return null
    }

    /** Positive decimal within [decimals] precision → normalised text, or null. */
    internal fun parseAmount(text: String, decimals: Int): String? {
        if (decimals !in 0..36) return null
        // RETEST10H: plain decimal only — "amount=1e1000000"
        // used to normalise into a million-character string
        // via toPlainString.
        val parsed = PlainDecimal.parse(text) ?: return null
        val decimal = parsed.stripTrailingZeros()
        return if (decimal.signum() <= 0 || decimal.scale() > decimals) {
            null
        } else {
            decimal.toPlainString()
        }
    }

    private fun decode(value: String): String? = try {
        URLDecoder.decode(value, "UTF-8")
    } catch (e: IllegalArgumentException) {
        null
    } catch (e: java.io.UnsupportedEncodingException) {
        // B10: bad % escape / charset; plain null preserved.
        null
    }

    /** Query → key to ALL its values (repeat detection is the caller's). */
    private fun parseQuery(query: String): Map<String, List<String>>? {
        if (query.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, MutableList<String>>()
        for (pair in query.split("&")) {
            if (pair.isEmpty()) continue
            val key = decode(pair.substringBefore("=")) ?: return null
            val value = decode(if (pair.contains("=")) pair.substringAfter("=") else "") ?: return null
            out.getOrPut(key) { mutableListOf() }.add(value)
        }
        return out
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    /** URL-encodes a link for embedding in share text (display only). */
    fun encodeForShare(link: String): String = URLEncoder.encode(link, "UTF-8")
}
