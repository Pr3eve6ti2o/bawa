package com.bawa.wallet.ui.scanner

import java.math.BigInteger
import java.net.URLDecoder

/**
 * Payment-request URI parsing (repo-survey follow-through, Lane 4 —
 * honest gaps, part 2, Android).
 *
 * A Kotlin port of the web wallet's parsePaymentUri
 * (apps/web/src/wallet/payment-links.ts), which is Bawa's own code —
 * nothing here is copied from a third party. The port covers the same
 * four URI families the web parser covers:
 * - BIP-21 (bitcoin: / litecoin: / dogecoin:) — amount in decimal
 *   coin units, plus label and message.
 * - EIP-681 (ethereum:) — native value in wei, or an ERC-20 transfer
 *   (ethereum:<contract>@<chainId>/transfer?address=&uint256=).
 * - Solana Pay (solana:) — native SOL, or an SPL token via spl-token.
 * - TON deep link (ton://transfer/<address>) — native TON in
 *   nanotons, or a Jetton via jetton=<master>.
 * TRON has no bare payment-request URI standard, exactly as on the
 * web: no tron: scheme is recognised, never invented.
 *
 * Two deliberate differences from the web parser, both recorded:
 * - BIP-21 (and Solana Pay) label/message are KEPT in the result.
 *   The web parser drops them; the survey (lane-b §5) says the
 *   Kotlin port should keep them, and Muun's BitcoinUri shape
 *   (address + amount + label + message) agrees.
 * - An unknown `req-*` BIP-21 parameter fails the parse. BIP-21
 *   requires clients to understand required parameters; bitcoinj's
 *   BitcoinURI behaves the same way. Unknown plain parameters are
 *   ignored, as on the web.
 *
 * Oracles consulted (read, never copied): muun/apollo BitcoinUri.kt
 * (MIT — a thin wrapper over a Go libwallet + bitcoinj, so the parse
 * itself lives in bitcoinj, not in that file) and the
 * horizontalsystems/bitcoin-kit-android README (verified 2026-11-29:
 * "BIP21 URI schemes with payment address, amount, label and other
 * parameters", parsed via `parsePaymentAddress`). No EIP-681 library
 * exists in Kotlin (survey §B, re-confirmed), so the EIP-681 half is
 * a straight port of the web parser, including its strict-decimal
 * chain-id rule (Number() would accept hex @0x89 and scientific
 * @1e2 as valid chain ids).
 *
 * Pure Kotlin, no Android imports, so it is unit-testable on the JVM
 * like QrCodeCodec. Chain and token resolution are injected as
 * lambdas: the scanner / ViewModel supply them from ChainRegistry
 * and TokenRepository, and tests supply small fakes. With the default
 * (resolving nothing) BIP-21 still parses — it needs no registry —
 * while EIP-681 chain ids and token contracts fail closed, because
 * an unresolvable chain or token must never be guessed.
 */

/** A known token, as resolved by the caller's token lookup. */
data class PaymentTokenInfo(
    /** Contract / mint / Jetton master address, as recorded. */
    val contract: String,
    val decimals: Int,
)

/** A parsed payment request, ready to prefill the Send screen. */
data class PaymentRequest(
    /** Bawa chain id: btc, eth, base, fantom, sol, ton, ... */
    val chain: String,
    /** Recipient address (the token contract for an ERC-20 payment lives in [tokenContract]). */
    val address: String,
    /** Decimal amount in user units (e.g. "0.5" BTC, "25" USDC). */
    val amount: String? = null,
    /** ERC-20 contract / SPL mint / Jetton master when this pays a token rather than the native coin. */
    val tokenContract: String? = null,
    /** Decimals of [tokenContract]; required for a token payment. */
    val tokenDecimals: Int? = null,
    /** BIP-21 / Solana Pay label, kept (the web parser drops it). */
    val label: String? = null,
    /** BIP-21 / Solana Pay message, kept (the web parser drops it). */
    val message: String? = null,
    /** Solana Pay memo, when present. */
    val memo: String? = null,
)

sealed interface ParsePaymentUriResult {
    data class Ok(val request: PaymentRequest) : ParsePaymentUriResult
    data class Fail(val reason: String) : ParsePaymentUriResult
}

/**
 * Exact decimal math (port of chain-amount-format.ts
 * decimalToBaseUnits): a decimal user amount to base units, no
 * floats. Returns null for a malformed amount or one finer than
 * [decimals] places.
 */
fun decimalToBaseUnits(amount: String, decimals: Int): String? {
    val trimmed = amount.trim()
    if (!Regex("^\\d+(\\.\\d+)?$").matches(trimmed)) return null
    val parts = trimmed.split(".")
    val whole = parts[0]
    val fraction = if (parts.size > 1) parts[1] else ""
    if (fraction.length > decimals) return null
    val combined = whole + fraction.padEnd(decimals, '0')
    val stripped = combined.replaceFirst(Regex("^0+(?=\\d)"), "")
    return if (stripped.isEmpty()) "0" else stripped
}

/**
 * Exact decimal math (port of payment-links.ts baseUnitsToDecimal):
 * base units back to a decimal string, no floats. Returns null for
 * a non-integer input.
 */
fun baseUnitsToDecimal(value: String, decimals: Int): String? {
    if (!Regex("^\\d+$").matches(value)) return null
    val padded = value.padStart(decimals + 1, '0')
    val whole = padded.substring(0, padded.length - decimals)
    val fraction = padded.substring(padded.length - decimals).trimEnd('0')
    return if (fraction.isEmpty()) whole else "$whole.$fraction"
}

private val BIP21_SCHEMES: Map<String, Pair<String, Int>> = mapOf(
    "bitcoin" to ("btc" to 8),
    "litecoin" to ("ltc" to 8),
    "dogecoin" to ("doge" to 8),
)

/**
 * Query string to first-value-wins map, URLSearchParams.get
 * semantics: "+" decodes to a space, percent-decoding applies, the
 * first occurrence of a repeated key wins. Returns null when a
 * percent-escape is malformed.
 */
private fun parseQueryParams(queryString: String?): Map<String, String>? {
    if (queryString.isNullOrEmpty()) return emptyMap()
    val out = LinkedHashMap<String, String>()
    for (pair in queryString.split("&")) {
        if (pair.isEmpty()) continue
        val eq = pair.indexOf('=')
        val rawKey = if (eq == -1) pair else pair.substring(0, eq)
        val rawValue = if (eq == -1) "" else pair.substring(eq + 1)
        val key = try {
            URLDecoder.decode(rawKey, "UTF-8")
        } catch (_: IllegalArgumentException) {
            return null
        }
        val value = try {
            URLDecoder.decode(rawValue, "UTF-8")
        } catch (_: IllegalArgumentException) {
            return null
        }
        if (!out.containsKey(key)) out[key] = value
    }
    return out
}

private val BASE58_ALPHABET =
    "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"
private val BASE58_INDEX: IntArray = IntArray(128) { -1 }.also { index ->
    BASE58_ALPHABET.forEachIndexed { i, c -> index[c.code] = i }
}

/**
 * Base58 decode (Bitcoin alphabet), port of the web's decodeBase58
 * in tokens.ts. Returns null for a character outside the alphabet.
 * Leading "1"s decode to leading zero bytes, exactly as base58
 * requires — a Solana mint must decode to exactly 32 bytes.
 */
fun decodeBase58ToBytes(input: String): ByteArray? {
    if (input.isEmpty()) return null
    var leadingOnes = 0
    while (leadingOnes < input.length && input[leadingOnes] == '1') leadingOnes++
    var value = BigInteger.ZERO
    for (c in input) {
        val digit = if (c.code < 128) BASE58_INDEX[c.code] else -1
        if (digit < 0) return null
        value = value.multiply(BigInteger.valueOf(58))
            .add(BigInteger.valueOf(digit.toLong()))
    }
    val raw = value.toByteArray()
    val stripped = if (raw.isNotEmpty() && raw[0] == 0.toByte()) {
        raw.copyOfRange(1, raw.size)
    } else {
        raw
    }
    val out = ByteArray(leadingOnes + stripped.size)
    stripped.copyInto(out, leadingOnes)
    return out
}

/** The web's validateSolMintAddress (tokens.ts): 32 decoded bytes. */
fun isValidSolMintAddress(address: String): Boolean =
    decodeBase58ToBytes(address)?.size == 32

/**
 * Parses a payment-request URI into a [PaymentRequest], or fails
 * with a human-readable reason. Never throws, never guesses: an
 * unresolvable EIP-681 chain id, an unknown token contract, or a
 * malformed amount is a failure, not a best effort.
 *
 * @param uri the scanned / pasted text, trimmed first.
 * @param evmChainForId Bawa chain id for an EVM chain id, or null
 *   when the id is not a supported chain (ChainRegistry lookup).
 * @param tokenFor a known token for (chain id, contract), or null
 *   when the contract is not a listed token (TokenRepository lookup).
 */
fun parsePaymentUri(
    uri: String,
    evmChainForId: (Int) -> String? = { null },
    tokenFor: (chainId: String, contract: String) -> PaymentTokenInfo? = { _, _ -> null },
): ParsePaymentUriResult {
    val fail = { reason: String -> ParsePaymentUriResult.Fail(reason) }
    val trimmed = uri.trim()

    // TON deep link: ton://transfer/<address>?amount=<nanotons>
    // — or, for a Jetton, ?jetton=<master>&amount=<jetton base units>.
    if (trimmed.startsWith("ton://transfer/", ignoreCase = true)) {
        val rest = trimmed.substring("ton://transfer/".length)
        val parts = rest.split("?", limit = 2)
        val address = parts[0]
        if (address.isEmpty()) return fail("Missing TON address.")
        val params = parseQueryParams(if (parts.size > 1) parts[1] else null)
            ?: return fail("Invalid TON payment link.")
        val amountRaw = params["amount"]
        val jetton = params["jetton"]
        if (jetton != null) {
            val token = tokenFor("ton", jetton)
                ?: return fail("Unknown Jetton master in the payment link.")
            if (amountRaw == null) {
                return ParsePaymentUriResult.Ok(
                    PaymentRequest(
                        chain = "ton",
                        address = address,
                        tokenContract = token.contract,
                        tokenDecimals = token.decimals,
                    ),
                )
            }
            val amount = baseUnitsToDecimal(amountRaw, token.decimals)
                ?: return fail("Invalid Jetton amount.")
            return ParsePaymentUriResult.Ok(
                PaymentRequest(
                    chain = "ton",
                    address = address,
                    amount = amount,
                    tokenContract = token.contract,
                    tokenDecimals = token.decimals,
                ),
            )
        }
        if (amountRaw == null) {
            return ParsePaymentUriResult.Ok(PaymentRequest(chain = "ton", address = address))
        }
        val amount = baseUnitsToDecimal(amountRaw, 9)
            ?: return fail("Invalid TON amount.")
        return ParsePaymentUriResult.Ok(
            PaymentRequest(chain = "ton", address = address, amount = amount),
        )
    }

    val schemeMatch = Regex(
        "^([a-z0-9+.-]+):(.*)$",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    ).find(trimmed) ?: return fail("Not a payment URI.")
    val scheme = schemeMatch.groupValues[1].lowercase()
    // A leading "//" after the scheme (bitcoin://<address>) is not
    // part of the address (F21).
    val rest = schemeMatch.groupValues[2].removePrefix("//")

    // BIP-21: <scheme>:<address>[?amount=&label=&message=]
    val bip21 = BIP21_SCHEMES[scheme]
    if (bip21 != null) {
        val (chain, decimals) = bip21
        val parts = rest.split("?", limit = 2)
        val address = parts[0]
        if (address.isEmpty()) return fail("Missing address.")
        val params = parseQueryParams(if (parts.size > 1) parts[1] else null)
            ?: return fail("Invalid payment link.")
        // Required parameters must be understood (BIP-21); an
        // unknown req-* is a failure, never silently ignored.
        for (key in params.keys) {
            if (key.startsWith("req-")) {
                val base = key.substring("req-".length)
                if (base != "amount" && base != "label" && base != "message") {
                    return fail("Unknown required BIP-21 parameter $key.")
                }
            }
        }
        val amount = params["amount"] ?: params["req-amount"]
        if (amount != null && decimalToBaseUnits(amount, decimals) == null) {
            return fail("Invalid amount.")
        }
        return ParsePaymentUriResult.Ok(
            PaymentRequest(
                chain = chain,
                address = address,
                amount = amount,
                label = params["label"] ?: params["req-label"],
                message = params["message"] ?: params["req-message"],
            ),
        )
    }

    // Solana Pay: solana:<recipient>[?amount=&label=&message=&memo=]
    // — or, for an SPL token, ?amount=&spl-token=<mint>. The amount
    // is in decimal token units and the recipient is the native SOL
    // account.
    if (scheme == "solana") {
        val parts = rest.split("?", limit = 2)
        val address = parts[0]
        if (address.isEmpty()) return fail("Missing Solana address.")
        val params = parseQueryParams(if (parts.size > 1) parts[1] else null)
            ?: return fail("Invalid Solana Pay link.")
        val label = params["label"]
        val message = params["message"]
        val memo = params["memo"]
        val splToken = params["spl-token"]
        if (splToken != null) {
            val token = tokenFor("sol", splToken)
            if (token != null) {
                val amount = params["amount"]
                if (amount != null && decimalToBaseUnits(amount, token.decimals) == null) {
                    return fail("Invalid SPL token amount.")
                }
                return ParsePaymentUriResult.Ok(
                    PaymentRequest(
                        chain = "sol",
                        address = address,
                        amount = amount,
                        tokenContract = token.contract,
                        tokenDecimals = token.decimals,
                        label = label,
                        message = message,
                        memo = memo,
                    ),
                )
            }
            // Solana Pay amounts are already decimal, so the mint
            // lookup is only validation: accept any well-formed mint
            // (web Lane B L18). The amount cannot be range-checked
            // without the token's decimals — the send flow resolves
            // them on-chain before building the transfer, and the
            // prefill names the token as not-yet-added.
            if (!isValidSolMintAddress(splToken)) {
                return fail("Unknown SPL token mint in the payment link.")
            }
            // The amount still has to be a well-formed decimal: an
            // unknown mint has no decimals to convert with, but a
            // malformed amount must fail here, not prefill Send (F21).
            // SPL mints cap at 9 decimals, so the 9-decimal conversion
            // is an exact format check — its result is discarded.
            val unknownAmount = params["amount"]
            if (unknownAmount != null && decimalToBaseUnits(unknownAmount, 9) == null) {
                return fail("Invalid SPL token amount.")
            }
            return ParsePaymentUriResult.Ok(
                PaymentRequest(
                    chain = "sol",
                    address = address,
                    amount = unknownAmount,
                    tokenContract = splToken,
                    label = label,
                    message = message,
                    memo = memo,
                ),
            )
        }
        val amount = params["amount"]
        if (amount != null && decimalToBaseUnits(amount, 9) == null) {
            return fail("Invalid Solana Pay amount.")
        }
        return ParsePaymentUriResult.Ok(
            PaymentRequest(
                chain = "sol",
                address = address,
                amount = amount,
                label = label,
                message = message,
                memo = memo,
            ),
        )
    }

    // EIP-681: ethereum:[pay-]<target>@<chainId>[/<function>]?<params>
    if (scheme == "ethereum") {
        val parts = rest.split("?", limit = 2)
        val beforeQuery = parts[0]
        val params = parseQueryParams(if (parts.size > 1) parts[1] else null)
            ?: return fail("Invalid EIP-681 link.")
        val atIndex = beforeQuery.indexOf('@')
        val targetPart = if (atIndex == -1) beforeQuery else beforeQuery.substring(0, atIndex)
        val afterAt = if (atIndex == -1) "" else beforeQuery.substring(atIndex + 1)
        val afterParts = afterAt.split("/")
        // Strict decimal: Number() would accept hex (@0x89 -> 137,
        // Polygon) and scientific notation (@1e2 -> 100, Gnosis) as
        // valid chain ids (web Lane B L17).
        val chainIdText = afterParts[0]
        if (chainIdText.isNotEmpty() && !Regex("^\\d+$").matches(chainIdText)) {
            return fail("Invalid EIP-681 chain id.")
        }
        val chainIdLong = if (chainIdText.isEmpty()) {
            1L
        } else {
            chainIdText.toLongOrNull() ?: return fail("Invalid EIP-681 chain id.")
        }
        if (chainIdLong <= 0 || chainIdLong > Int.MAX_VALUE) {
            return fail("Invalid EIP-681 chain id.")
        }
        val chainId = chainIdLong.toInt()
        val chain = evmChainForId(chainId)
            ?: return fail("Unsupported EIP-681 chain id $chainId.")
        val target = targetPart.removePrefix("pay-")
        if (target.isEmpty()) return fail("Missing EIP-681 target.")
        val functionName = if (afterParts.size > 1) afterParts[1] else null
        if (functionName != null && functionName.isNotEmpty()) {
            // Only the transfer function is accepted (erc681.org
            // audit pattern, as on the web).
            if (functionName != "transfer") {
                return fail("Unsupported EIP-681 function $functionName.")
            }
            val recipient = params["address"]
            val uint256 = params["uint256"]
            if (recipient == null || uint256 == null) {
                return fail("An ERC-20 transfer needs address and uint256.")
            }
            val token = tokenFor(chain, target)
                ?: return fail("Unknown token contract in the payment link.")
            val amount = baseUnitsToDecimal(uint256, token.decimals)
                ?: return fail("Invalid ERC-20 amount.")
            return ParsePaymentUriResult.Ok(
                PaymentRequest(
                    chain = chain,
                    address = recipient,
                    amount = amount,
                    tokenContract = token.contract,
                    tokenDecimals = token.decimals,
                ),
            )
        }
        val value = params["value"]
        if (value == null) {
            return ParsePaymentUriResult.Ok(PaymentRequest(chain = chain, address = target))
        }
        val amount = baseUnitsToDecimal(value, 18)
            ?: return fail("Invalid EIP-681 value.")
        return ParsePaymentUriResult.Ok(
            PaymentRequest(chain = chain, address = target, amount = amount),
        )
    }

    return fail("Unsupported payment URI scheme $scheme.")
}
