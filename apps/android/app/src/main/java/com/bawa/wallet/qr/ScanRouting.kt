package com.bawa.wallet.qr

import com.bawa.wallet.engine.Bech32
import java.net.URLDecoder
import java.security.MessageDigest

/**
 * G15 (GPT-03 §6): the scan routing table as one pure classifier.
 *
 * Every payload the camera or the paste field produces goes
 * through here — camera and paste share the parser, exactly as
 * §6 requires. Routing never signs and never broadcasts; fields
 * a payload supplied are locked in the destination draft
 * (discarding the import — "Start manual send" — is the way
 * back to editable fields), and a payload that names no network
 * never inherits the active one: the EVM bare-address case
 * carries `chainSpecified = false` from [PaymentUri] and the
 * send screen asks explicitly.
 *
 * Bitcoin address validation verifies the encoding checksum:
 * Bech32/Bech32m for `bc1`/`tb1` addresses and Base58Check for
 * legacy addresses. That precedence matters for a bare payload:
 * a 32-byte Solana key is tried as Bitcoin first only when it
 * also carries a valid Bitcoin checksum and payload shape, so
 * the structural overlap between the two encodings cannot by
 * itself misroute it. Solana validation remains structural —
 * Base58 decoding to exactly 32 bytes — and no on-chain
 * existence is implied for either family. The send forms and
 * their services remain the authority.
 */
sealed interface ScanRoute {
    /** EVM payment request (EIP-681 or bare address), via [PaymentUri.parse]. */
    data class Evm(val request: PaymentRequest) : ScanRoute

    /** BIP-21 (or a bare BTC address). Amount is exact sats. */
    data class Bitcoin(
        val address: String,
        val amountSats: Long?,
        val recipientLocked: Boolean = true,
        val amountLocked: Boolean = amountSats != null,
        // RECHECK F3 (CORE-057/119): BIP-21 label/message,
        // carried to the send form as read-only context —
        // displayed, never trusted as identity.
        val label: String? = null,
        val message: String? = null,
    ) : ScanRoute

    /**
     * Solana Pay transfer request (or a bare SOL address).
     * [amountText] stays decimal text — the destination form
     * owns the lamport conversion, in its own denomination.
     * [references] are preserved as non-signer read-only keys
     * (max 4); [memo] is public read-only text.
     */
    data class SolanaPay(
        val recipient: String,
        val amountText: String?,
        val splToken: String?,
        val references: List<String> = emptyList(),
        val memo: String? = null,
        val recipientLocked: Boolean = true,
        val amountLocked: Boolean = amountText != null,
    ) : ScanRoute

    /**
     * RECHECK F2 (R13 + scan routing): a non-EVM payment
     * link or bare address for one of the other chains
     * (UTXO five, Cosmos eight, TON, Tron, Sui, Aptos,
     * Cardano) — [kind] is the NonEvmUi kind whose send
     * form opens with the fields locked. [amountText] is
     * decimal text in the chain's own unit.
     */
    data class NonEvm(
        val kind: String,
        val address: String,
        val amountText: String?,
        val recipientLocked: Boolean = true,
        val amountLocked: Boolean = amountText != null,
        val label: String? = null,
        val message: String? = null,
    ) : ScanRoute

    /** http/https — the route exists so the UI can refuse it by name. */
    data class WebLink(val url: String) : ScanRoute

    /** Malformed or unsupported, with the human reason the UI shows. */
    data class Unsupported(val reason: String) : ScanRoute
}

object ScanRouting {

    /** §6 capture discipline: payloads are capped at 4,096 UTF-8 bytes. */
    const val MAX_PAYLOAD_BYTES = 4096

    private const val BASE58_ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"
    private const val BECH32_ALPHABET = "qpzry9x8gf2tvdw0s3jn54khce6mua7l"

    fun classify(
        raw: String,
        tokenLookup: TokenLookup = TokenLookup { _, _ -> null },
    ): ScanRoute {
        val text = raw.trim()
        if (text.isEmpty()) return ScanRoute.Unsupported("Empty code.")
        if (text.toByteArray(Charsets.UTF_8).size > MAX_PAYLOAD_BYTES) {
            return ScanRoute.Unsupported("Code is too large (over $MAX_PAYLOAD_BYTES bytes).")
        }
        // DSGN-205: a private key is never a payment code.
        // Refuse by name (never echoing it) and point at the
        // gated sweep — a generic scan must not become the
        // path a key travels.
        val bareHex = text.removePrefix("0x").removePrefix("0X")
        if ((bareHex.length == 64 && bareHex.all { it in "0123456789abcdefABCDEF" }) ||
            (text.length in 51..52 && (text[0] == '5' || text[0] == 'K' || text[0] == 'L'))
        ) {
            return ScanRoute.Unsupported(
                "That looks like a private key. Never share it.",
            )
        }
        // Explicit guard: a pairing code must refuse by name,
        // never fall through to scheme/payment parsing (its
        // topic@version shape could misparse). Case-insensitive
        // so WC: gets the same honest message. No latch, no
        // success haptic — Scan shows this via its error banner.
        if (text.startsWith("wc:", ignoreCase = true)) {
            return ScanRoute.Unsupported(
                "WalletConnect codes aren't supported in this wallet.",
            )
        }

        val scheme = text.substringBefore(":", "").lowercase()
        return when (scheme) {
            "http", "https" -> ScanRoute.WebLink(text)
            "bitcoin" -> classifyBitcoin(text)
            "solana" -> classifySolana(text)
            "ethereum" -> classifyEvmOrBare(text, tokenLookup)
            else -> {
                // RECHECK F2: a payment link for one of the
                // other chains (litecoin:/cosmos:/ton://…).
                // A recognised scheme with a malformed link
                // refuses by name; no scheme of ours falls
                // through to the EVM/bare classifier.
                when (val link = PaymentLinks.parse(text)) {
                    is PaymentLinks.Parsed.Ok -> ScanRoute.NonEvm(
                        kind = link.kind,
                        address = link.address,
                        amountText = link.amountText,
                        label = link.label,
                        message = link.message,
                    )
                    is PaymentLinks.Parsed.Fail -> ScanRoute.Unsupported(link.reason)
                    null -> classifyEvmOrBare(text, tokenLookup)
                }
            }
        }
    }

    // ---------- EVM / bare addresses ----------

    private fun classifyEvmOrBare(text: String, tokenLookup: TokenLookup): ScanRoute {
        // IMPORTEDB8 (R10/WB #26): a chain-qualified address
        // (ERC-7828, <target>@eip155:<chainId>) is parsed
        // before PaymentUri — it carries a ':' so the
        // BTC/SOL fallback below never sees it, and the
        // EIP-681 parser would refuse it as an unsupported
        // scheme. The qualifier names the chain explicitly
        // (chainSpecified = true) and the recipient stays
        // locked as every imported field does; a name target
        // resolves at Review like a typed name. An unknown
        // chain or a Solana name refuses by name here. The
        // ethereum: namespace is EIP-681's own (its @<chainId>
        // is not a 7828 qualifier) and is never intercepted.
        if (text.contains("@") && !text.startsWith("ethereum:", ignoreCase = true)) {
            when (val parsed = com.bawa.wallet.send.ChainQualifiedAddress.parse(text)) {
                is com.bawa.wallet.send.ChainQualifiedAddress.Parsed.Invalid ->
                    return ScanRoute.Unsupported(parsed.reason)
                is com.bawa.wallet.send.ChainQualifiedAddress.Parsed.Qualified -> {
                    if (com.bawa.wallet.chains.Chain.ALL.none { it.chainId == parsed.chainId }) {
                        return ScanRoute.Unsupported(
                            "Chain ${parsed.chainId} is not a network this wallet supports.",
                        )
                    }
                    if (com.bawa.wallet.send.SnsResolver.isSnsName(parsed.target) ||
                        com.bawa.wallet.send.SnsResolver.isSolName(parsed.target)
                    ) {
                        return ScanRoute.Unsupported(
                            "${parsed.target} is a Solana name — paste it into the Solana " +
                                "send form and tap Resolve name.",
                        )
                    }
                    if (!AddressValidation.isValidEvmAddress(parsed.target) &&
                        !com.bawa.wallet.send.NameServices.isName(parsed.target)
                    ) {
                        return ScanRoute.Unsupported(
                            "The address before '@' is not a valid EVM address or name.",
                        )
                    }
                    return ScanRoute.Evm(
                        PaymentRequest(
                            chainId = parsed.chainId,
                            recipient = parsed.target,
                            chainSpecified = true,
                            recipientLocked = true,
                        ),
                    )
                }
                is com.bawa.wallet.send.ChainQualifiedAddress.Parsed.Plain -> Unit
            }
        }
        // A bare name is not a scannable payment request — it
        // belongs in a send form, where resolution is explicit.
        if (com.bawa.wallet.send.SnsResolver.isSnsName(text) ||
            com.bawa.wallet.send.SnsResolver.isSolName(text)
        ) {
            return ScanRoute.Unsupported(
                "$text is a Solana name — paste it into the Solana send form and tap Resolve name.",
            )
        }
        when (val result = PaymentUri.parse(text, tokenLookup)) {
            is ParseResult.Ok -> return ScanRoute.Evm(result.request)
            is ParseResult.Fail -> {
                // A bare payload with no scheme may still be a BTC
                // or SOL address — try those structural shapes
                // before giving up. (An explicit non-EVM scheme has
                // already been routed above; an explicit ethereum:
                // failure keeps the parser's own reason.)
                if (!text.contains(":") || text.startsWith("0:")) {
                    if (isValidBitcoinAddress(text)) {
                        return ScanRoute.Bitcoin(address = text, amountSats = null)
                    }
                    // RECHECK F2: a bare UTXO / Cosmos / TON /
                    // Tron (etc.) address routes to its own
                    // chain's send form — checksum-validated
                    // and unambiguous forms only
                    // (PaymentLinks.classifyBare), tried
                    // before the structural Solana shape so
                    // a checksummed address is never taken
                    // for a Solana key.
                    PaymentLinks.classifyBare(text)?.let { kind ->
                        return ScanRoute.NonEvm(
                            kind = kind, address = text, amountText = null,
                        )
                    }
                    if (isValidSolanaAddress(text)) {
                        return ScanRoute.SolanaPay(
                            recipient = text, amountText = null, splToken = null,
                        )
                    }
                }
                return ScanRoute.Unsupported(result.reason)
            }
        }
    }

    // ---------- Bitcoin (BIP-21) ----------

    private fun classifyBitcoin(text: String): ScanRoute {
        // RECHECK F3: some encoders emit the (non-ABNF)
        // bitcoin:// form; accept and normalise it — the
        // address checksum still decides.
        val rest = text.substringAfter(":").removePrefix("//")
        val address = rest.substringBefore("?")
        if (!isValidBitcoinAddress(address)) {
            return ScanRoute.Unsupported("Invalid Bitcoin address.")
        }
        val params = parseQueryMulti(if (rest.contains("?")) rest.substringAfter("?") else "")
            ?: return ScanRoute.Unsupported("Malformed query string.")
        // BIP-21: unknown req-* parameters MUST be rejected —
        // they mark requirements this wallet does not understand.
        for (key in params.keys) {
            if (key.startsWith("req-")) {
                return ScanRoute.Unsupported("Unsupported required parameter: $key")
            }
        }
        val amounts = params["amount"].orEmpty()
        if (amounts.size > 1) return ScanRoute.Unsupported("Repeated amount field.")
        val amountSats = amounts.firstOrNull()?.let { amountText ->
            parseBitcoinAmountSats(amountText)
                ?: return ScanRoute.Unsupported("Invalid Bitcoin amount.")
        }
        // RECHECK F3 (CORE-057/119): BIP-21 label/message —
        // repeat-refused and capped like PaymentLinks'.
        if ((params["label"]?.size ?: 0) > 1) {
            return ScanRoute.Unsupported("Repeated label field.")
        }
        if ((params["message"]?.size ?: 0) > 1) {
            return ScanRoute.Unsupported("Repeated message field.")
        }
        val label = params["label"]?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        val message = params["message"]?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        if ((label?.length ?: 0) > PaymentLinks.MAX_LABEL_CHARS ||
            (message?.length ?: 0) > PaymentLinks.MAX_LABEL_CHARS
        ) {
            return ScanRoute.Unsupported("Payment link label/message is too long.")
        }
        return ScanRoute.Bitcoin(
            address = address, amountSats = amountSats, label = label, message = message,
        )
    }

    /** Decimal BTC → exact sats. Null for non-numeric, negative,
     *  zero, more precision than 8 places, or Long overflow. */
    internal fun parseBitcoinAmountSats(text: String): Long? = try {
        // RETEST10H: BIP-21 amounts are plain decimals;
        // scientific notation ("amount=1e-8") refuses.
        val parsed = PlainDecimal.parse(text) ?: return null
        val decimal = parsed.stripTrailingZeros()
        if (decimal.signum() <= 0 || decimal.scale() > 8) {
            null
        } else {
            decimal.movePointRight(8).longValueExact()
        }
    } catch (e: ArithmeticException) {
        // B10: longValueExact overflow only; plain null.
        null
    }

    /**
     * BTC address check with checksum verification: Bech32 or
     * Bech32m (`bc1`/`tb1`, single case) or Base58Check legacy
     * addresses (mainnet `1`/`3`, testnet `m`/`n`/`2`, 26–35
     * chars, 25 decoded bytes with the expected version byte).
     */
    internal fun isValidBitcoinAddress(address: String): Boolean {
        val a = address.trim()
        if (a.isEmpty()) return false
        val lower = a.lowercase()
        if (lower.startsWith("bc1") || lower.startsWith("tb1")) {
            if (a != lower && a != a.uppercase()) return false // mixed case is invalid bech32
            val data = lower.substring(3)
            return data.length in 11..71 && data.all { it in BECH32_ALPHABET } &&
                Bech32.isValidBech32(lower)
        }
        if (a.length !in 26..35) return false
        if (a.first() !in "13mn2") return false
        if (!a.all { it in BASE58_ALPHABET }) return false
        val decoded = base58Decode(a) ?: return false
        if (decoded.size != 25) return false
        val expectedVersion = when (a.first()) {
            '1' -> 0x00
            '3' -> 0x05
            'm', 'n' -> 0x6f
            '2' -> 0xc4
            else -> return false
        }
        if ((decoded[0].toInt() and 0xff) != expectedVersion) return false
        val payload = decoded.copyOfRange(0, 21)
        val checksum = decoded.copyOfRange(21, 25)
        val digest = MessageDigest.getInstance("SHA-256")
        val doubleHash = digest.digest(digest.digest(payload))
        return checksum.contentEquals(doubleHash.copyOfRange(0, 4))
    }

    // ---------- Solana Pay ----------

    private fun classifySolana(text: String): ScanRoute {
        val rest = text.substringAfter(":")
        val recipientPart = rest.substringBefore("?")
        val recipient = decode(recipientPart)
            ?: return ScanRoute.Unsupported("Malformed Solana Pay link.")
        // A recipient that is itself a link is a Solana Pay
        // TRANSACTION REQUEST: following it would fetch a
        // transaction from a third party. Never followed.
        if (recipient.contains("://") || recipient.startsWith("http", ignoreCase = true)) {
            return ScanRoute.Unsupported(
                "Solana Pay transaction-request links are not supported — " +
                    "this wallet never fetches a transaction from a link.",
            )
        }
        if (!isValidSolanaAddress(recipient)) {
            return ScanRoute.Unsupported("Invalid Solana address.")
        }
        val params = parseQueryMulti(if (rest.contains("?")) rest.substringAfter("?") else "")
            ?: return ScanRoute.Unsupported("Malformed query string.")
        // Singleton fields may not repeat (§6 capture discipline).
        for (key in listOf("amount", "spl-token", "memo", "label", "message")) {
            if ((params[key]?.size ?: 0) > 1) {
                return ScanRoute.Unsupported("Repeated $key field.")
            }
        }
        // COMPLETE-TEST DC-24: SPL-token Solana Pay used to
        // drop the mint downstream and open a native-SOL
        // send — refuse by name until SPL routing exists.
        if (params["spl-token"]?.firstOrNull() != null) {
            return ScanRoute.Unsupported(
                "This code asks for a Solana token payment, " +
                    "which this wallet cannot send from a scan yet.",
            )
        }
        val splToken = params["spl-token"]?.firstOrNull()?.also { mint ->
            if (!isValidSolanaAddress(mint)) {
                return ScanRoute.Unsupported("Invalid SPL token mint.")
            }
        }
        val amountText = params["amount"]?.firstOrNull()?.also { amount ->
            // RETEST10H: plain positive decimal.
            // Scientific/zero/over-precise amounts used to
            // prefill a locked form that could never validate
            // (or, for "1e1000000", expand hugely downstream).
            // BIP-21/PaymentLinks already refuse zero; Solana
            // Pay now matches.
            // F-02: precision is denomination-exact where the
            // denomination is known. Native SOL is 9dp
            // (lamports) and its amount DOES prefill the
            // locked form, so >9dp refuses here. An SPL
            // amount is in token units, the mint's decimals
            // are not known at routing (no chain read in the
            // classifier), and the amount is NOT prefilled
            // downstream (AppRoot drops it rather than
            // re-denominate into SOL) — so no locked form can
            // be trapped by it; the 18dp bound only keeps the
            // carried text expansion-safe.
            val maxScale = if (splToken == null) 9 else 18
            val parsed = PlainDecimal.parse(amount)
                ?.stripTrailingZeros()
            if (parsed == null || parsed.signum() <= 0 ||
                parsed.scale() > maxScale
            ) {
                return ScanRoute.Unsupported("Invalid Solana amount.")
            }
        }
        val references = params["reference"].orEmpty()
        if (references.size > 4) {
            return ScanRoute.Unsupported("Too many references (max 4).")
        }
        for (reference in references) {
            if (!isValidSolanaAddress(reference)) {
                return ScanRoute.Unsupported("Invalid reference key.")
            }
        }
        return ScanRoute.SolanaPay(
            recipient = recipient,
            amountText = amountText?.trim(),
            splToken = splToken,
            references = references,
            memo = params["memo"]?.firstOrNull(),
        )
    }

    /** Structural SOL address check: Base58 decoding to exactly 32 bytes. */
    internal fun isValidSolanaAddress(address: String): Boolean {
        val decoded = base58Decode(address.trim()) ?: return false
        return decoded.size == 32
    }

    internal fun base58Decode(text: String): ByteArray? {
        if (text.isEmpty()) return null
        var zeros = 0
        while (zeros < text.length && text[zeros] == '1') zeros++
        // Convert via a little-endian byte accumulator.
        val bytes = mutableListOf<Byte>()
        for (c in text) {
            val digit = BASE58_ALPHABET.indexOf(c)
            if (digit < 0) return null
            var carry = digit
            for (i in bytes.indices) {
                carry += 58 * (bytes[i].toInt() and 0xFF)
                bytes[i] = (carry and 0xFF).toByte()
                carry = carry shr 8
            }
            while (carry > 0) {
                bytes.add((carry and 0xFF).toByte())
                carry = carry shr 8
            }
        }
        val out = ByteArray(zeros + bytes.size)
        for (i in bytes.indices) {
            out[zeros + bytes.size - 1 - i] = bytes[i]
        }
        return out
    }

    // ---------- shared query parsing ----------

    private fun decode(value: String): String? = try {
        URLDecoder.decode(value, "UTF-8")
    } catch (e: IllegalArgumentException) {
        null
    } catch (e: java.io.UnsupportedEncodingException) {
        // B10: bad % escape / charset; plain null preserved.
        null
    }

    /** Query → key to ALL its values (repeat detection is the caller's). */
    private fun parseQueryMulti(query: String): Map<String, List<String>>? {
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
}
