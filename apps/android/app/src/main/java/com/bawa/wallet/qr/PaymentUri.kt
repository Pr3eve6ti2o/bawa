package com.bawa.wallet.qr

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Hex
import com.bawa.wallet.engine.XpubDerivation
import java.math.BigDecimal
import java.math.BigInteger
import java.net.URLDecoder

/**
 * Scan-to-pay parsing for EVM payment requests, plus receive-payload building.
 *
 * Design follows the structure of bawa's audited PaymentUri port (EIP-681 with
 * strict-decimal chain ids, fail-closed token resolution, exact decimal math),
 * scoped to this wallet's EVM chains, with one deliberate hardening the audit
 * found missing there (M12): every recipient and contract address is
 * format-validated, and mixed-case addresses must pass the EIP-55 checksum —
 * a scanned QR can never prefill a malformed or checksum-corrupted address.
 */
object AddressValidation {
    private val ADDRESS_REGEX = Regex("^0x[0-9a-fA-F]{40}$")

    /** The zero address — format-valid, never a recipient. */
    const val ZERO_ADDRESS: String =
        "0x0000000000000000000000000000000000000000"

    fun isZeroAddress(address: String): Boolean =
        address.equals(ZERO_ADDRESS, ignoreCase = true)

    fun isValidEvmAddress(address: String): Boolean {
        if (!ADDRESS_REGEX.matches(address)) return false
        val hex = address.substring(2)
        // All-lower or all-upper: no checksum embedded, accept as unchecksummed.
        if (hex == hex.lowercase() || hex == hex.uppercase()) return true
        // Mixed case: must match its EIP-55 checksum encoding exactly.
        return try {
            XpubDerivation.toChecksumAddress(HexBytes.fromHex(hex)) == address
        } catch (e: IllegalArgumentException) {
            // B10 detekt triage: Hex.hexToBytes and
            // toChecksumAddress both fail only as IAE
            // (require / digit contract) on this input.
            false
        }
    }
}

internal object HexBytes {
    // DEEP-FIX (DL-175): delegate to the one hex decoder —
    // this was a second copy of chains/Hex.hexToBytes.
    fun fromHex(hex: String): ByteArray = Hex.hexToBytes(hex)
}

data class PaymentRequest(
    val chainId: Long,
    /** Recipient (for token transfers: the `address` parameter, not the contract). */
    val recipient: String,
    /** Native amount in wei, or token amount in base units when [tokenContract] != null. */
    val amountBaseUnits: BigInteger? = null,
    val tokenContract: String? = null,
    val tokenDecimals: Int? = null,
    /**
     * G15 (GPT-03 §6): false when the payload named no chain
     * (a bare address) — the send draft must then ask for the
     * network explicitly, never inherit the active one.
     */
    val chainSpecified: Boolean = true,
    /**
     * G15: fields a scanned/pasted payload supplied are locked
     * in the send draft (read-only; discarding the import is
     * the way back to a manual send).
     */
    val recipientLocked: Boolean = false,
    val amountLocked: Boolean = false,
)

sealed interface ParseResult {
    data class Ok(val request: PaymentRequest) : ParseResult
    data class Fail(val reason: String) : ParseResult
}

/** Resolves a token contract on a chain to its decimals; null = unknown token. */
fun interface TokenLookup {
    fun decimalsFor(chainId: Long, contract: String): Int?
}

object PaymentUri {

    /**
     * Parses: a bare address, or an EIP-681 URI
     *   ethereum:<address>[@<chainId>][?value=<wei>]
     *   ethereum:<contract>@<chainId>/transfer?address=<recipient>&uint256=<base units>
     * Fails closed on unknown chains, unknown token contracts, bad amounts,
     * and invalid/checksum-corrupted addresses.
     */
    fun parse(raw: String, tokenLookup: TokenLookup = TokenLookup { _, _ -> null }): ParseResult {
        val text = raw.trim()
        if (text.isEmpty()) return ParseResult.Fail("Empty code.")

        if (!text.contains(":")) {
            // Bare address QR — the payload names no chain, so
            // the draft must not inherit one: chainSpecified is
            // false and the send screen asks explicitly (G15).
            // The recipient itself came from the payload, so it
            // is locked like any other imported field.
            return if (AddressValidation.isZeroAddress(text)) {
                // RETEST10H: a scanned zero address is a burn
                // instruction, never a recipient.
                ParseResult.Fail("The zero address can't receive funds.")
            } else if (AddressValidation.isValidEvmAddress(text)) {
                ParseResult.Ok(
                    PaymentRequest(
                        chainId = 1,
                        recipient = text,
                        chainSpecified = false,
                        recipientLocked = true,
                    ),
                )
            } else {
                ParseResult.Fail("Not a valid EVM address.")
            }
        }

        val scheme = text.substringBefore(":").lowercase()
        if (scheme != "ethereum") return ParseResult.Fail("Unsupported payment scheme: $scheme")

        val rest = text.substringAfter(":")
        val beforeQuery = rest.substringBefore("?")
        val query = if (rest.contains("?")) rest.substringAfter("?") else ""
        val params = parseQuery(query) ?: return ParseResult.Fail("Malformed query string.")

        // EIP-681: the function segment hangs off the address
        // when no @chain is present (ethereum:<contract>/transfer),
        // and off the chain when one is. Splitting only on "@"
        // left "/transfer" inside the target of a chain-less
        // transfer URI, which then failed address validation —
        // the AUD-068 test's chain-less transfer case caught it
        // (verification fix, AUDF-D).
        val addressPart = beforeQuery.substringBefore("@").removePrefix("pay-")
        val targetPart = addressPart.substringBefore("/")
        val afterAt = if (beforeQuery.contains("@")) beforeQuery.substringAfter("@") else ""
        val chainIdText = afterAt.substringBefore("/")
        // Strict decimal only: hex (@0x89) or scientific (@1e2) chain ids are rejected.
        if (chainIdText.isNotEmpty() && !chainIdText.all { it.isDigit() }) {
            return ParseResult.Fail("Invalid chain id.")
        }
        val chainId = if (chainIdText.isEmpty()) 1L else chainIdText.toLongOrNull()
            ?: return ParseResult.Fail("Invalid chain id.")
        if (Chain.ALL.none { it.chainId == chainId }) {
            return ParseResult.Fail("Unsupported chain id $chainId.")
        }
        val functionName = if (afterAt.contains("/")) afterAt.substringAfter("/")
            else if (addressPart.contains("/")) addressPart.substringAfter("/")
            else null

        if (!AddressValidation.isValidEvmAddress(targetPart) ||
            AddressValidation.isZeroAddress(targetPart)
        ) {
            return ParseResult.Fail("Invalid target address.")
        }

        if (functionName != null && functionName.isNotEmpty()) {
            if (functionName != "transfer") {
                return ParseResult.Fail("Unsupported function: $functionName")
            }
            val recipient = params["address"] ?: return ParseResult.Fail("Missing recipient.")
            val uint256 = params["uint256"] ?: return ParseResult.Fail("Missing amount.")
            if (!AddressValidation.isValidEvmAddress(recipient) ||
                AddressValidation.isZeroAddress(recipient)
            ) {
                return ParseResult.Fail("Invalid recipient address.")
            }
            val decimals = tokenLookup.decimalsFor(chainId, targetPart)
                ?: return ParseResult.Fail("Unknown token contract.")
            val amount = parseBaseUnits(uint256) ?: return ParseResult.Fail("Invalid amount.")
            return ParseResult.Ok(
                PaymentRequest(
                    chainId = chainId,
                    recipient = recipient,
                    amountBaseUnits = amount,
                    tokenContract = targetPart,
                    tokenDecimals = decimals,
                    // AUD-068: chainSpecified must say whether
                    // the payload NAMED a chain — a chain-less
                    // URI defaulted to mainnet above while
                    // still claiming the chain was specified,
                    // so the send draft never asked.
                    chainSpecified = chainIdText.isNotEmpty(),
                    recipientLocked = true,
                    amountLocked = true,
                ),
            )
        }

        val value = params["value"]
        val amount = if (value == null) null else parseBaseUnits(value)
            ?: return ParseResult.Fail("Invalid value.")
        return ParseResult.Ok(
            PaymentRequest(
                chainId = chainId,
                recipient = targetPart,
                amountBaseUnits = amount,
                // AUD-068: as the transfer branch — an absent
                // @chain is "not specified", not mainnet-by-claim.
                chainSpecified = chainIdText.isNotEmpty(),
                recipientLocked = true,
                amountLocked = amount != null,
            ),
        )
    }

    /**
     * EIP-681 also allows value in decimal/scientific
     * notation (e.g. 1e18); normalise exactly. RETEST10H:
     * bounded — a scanned "value=1e1000000" used to expand
     * into a million-digit BigInteger. Grammar is digits
     * with an optional fraction/exponent (no sign, no hex),
     * text/exponent are capped, and the result must fit
     * uint256, the only width the chain can carry.
     */
    private fun parseBaseUnits(text: String): BigInteger? {
        val clean = text.trim()
        if (clean.length > MAX_VALUE_CHARS || !VALUE_REGEX.matches(clean)) {
            return null
        }
        return try {
            val decimal = BigDecimal(clean)
            if (decimal.signum() < 0) {
                null
            } else {
                decimal.toBigIntegerExact().takeIf { it <= UINT256_MAX }
            }
        } catch (e: NumberFormatException) {
            null
        } catch (e: ArithmeticException) {
            // B10: BigDecimal(text) is NFE; toBigIntegerExact
            // is ArithmeticException. Plain null preserved.
            null
        }
    }

    private const val MAX_VALUE_CHARS: Int = 128
    private val VALUE_REGEX =
        Regex("""^[0-9]+(?:\.[0-9]*)?(?:[eE][+-]?[0-9]{1,3})?$""")
    private val UINT256_MAX: BigInteger =
        BigInteger.ONE.shiftLeft(256).subtract(BigInteger.ONE)

    private fun parseQuery(query: String): Map<String, String>? {
        if (query.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (pair in query.split("&")) {
            if (pair.isEmpty()) continue
            val key = pair.substringBefore("=")
            val value = if (pair.contains("=")) pair.substringAfter("=") else ""
            // B10: URLDecoder fails as IAE (bad % escape) or
            // UnsupportedEncodingException; both refuse.
            val decodedKey = try {
                URLDecoder.decode(key, "UTF-8")
            } catch (e: IllegalArgumentException) {
                return null
            } catch (e: java.io.UnsupportedEncodingException) {
                return null
            }
            val decodedValue = try {
                URLDecoder.decode(value, "UTF-8")
            } catch (e: IllegalArgumentException) {
                return null
            } catch (e: java.io.UnsupportedEncodingException) {
                return null
            }
            // RETEST10H: a repeated key is ambiguous — the
            // first value used to win silently while another
            // wallet reading the same QR could take the last.
            // PaymentLinks/ScanRouting already refuse repeats.
            if (out.containsKey(decodedKey)) return null
            out[decodedKey] = decodedValue
        }
        return out
    }

    /** Builds the receive QR payload for [address] on [chain], optionally with a native amount. */
    fun buildReceivePayload(address: String, chain: Chain, amountWei: BigInteger? = null): String {
        require(
            AddressValidation.isValidEvmAddress(address) &&
                !AddressValidation.isZeroAddress(address),
        ) { "invalid address" }
        val base = "ethereum:$address@${chain.chainId}"
        return if (amountWei != null) "$base?value=$amountWei" else base
    }

    /**
     * S3: exact decimal → base units. Null for blank, non-numeric,
     * negative, or more fractional digits than the asset supports
     * (dust beyond the asset's precision is rejected, never
     * rounded). Trailing zeros do not count against the limit:
     * "1.5000000" is exactly representable in 6 decimals.
     */
    fun parseAmountToBaseUnits(text: String, decimals: Int): BigInteger? {
        if (decimals !in 0..36) return null
        // RETEST10H: plain decimal only (no "1e3" receive
        // amount, no unbounded exponent expansion).
        val parsed = PlainDecimal.parse(text) ?: return null
        return try {
            val decimal = parsed.stripTrailingZeros()
            if (decimal.scale() > decimals) return null
            decimal.movePointRight(decimals).toBigIntegerExact()
        } catch (e: ArithmeticException) {
            // B10: exact-conversion overflow only; plain null.
            null
        }
    }

    /** S3: EIP-681 token transfer request for receiving [tokenContract]. */
    fun buildTokenReceivePayload(
        address: String,
        chain: Chain,
        tokenContract: String,
        amountBaseUnits: BigInteger,
    ): String {
        require(
            AddressValidation.isValidEvmAddress(address) &&
                !AddressValidation.isZeroAddress(address),
        ) { "invalid address" }
        require(
            AddressValidation.isValidEvmAddress(tokenContract) &&
                !AddressValidation.isZeroAddress(tokenContract),
        ) { "invalid token contract" }
        return "ethereum:$tokenContract@${chain.chainId}/transfer?address=$address&uint256=$amountBaseUnits"
    }

    /**
     * S3: the Receive screen's payload selector. A blank or
     * unparseable amount falls back to the bare address payload
     * (today's behaviour) — a bad amount is never encoded.
     */
    fun buildRequestPayload(
        address: String,
        chain: Chain,
        tokenContract: String?,
        amountText: String,
        decimals: Int,
    ): String {
        val amount = parseAmountToBaseUnits(amountText, decimals)
        if (amount == null) return buildReceivePayload(address, chain)
        if (tokenContract == null) return buildReceivePayload(address, chain, amount)
        return buildTokenReceivePayload(address, chain, tokenContract, amount)
    }
}
