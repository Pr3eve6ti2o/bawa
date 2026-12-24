package com.bawa.wallet.swap

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.qr.AddressValidation
import com.bawa.wallet.send.SendBlockedException
import java.math.BigInteger

/**
 * Wave3 (19 Dec 2026): LI.FI cross-chain execution, bound to
 * the USER's request — never to the quote's own fields.
 *
 * The same-chain executor validates a quote against itself
 * (validateForExecution) because the screen validated it
 * against the request at fetch time. Cross-chain that
 * tautology is not enough: the recipient, destination chain
 * and destination minimum are exactly the fields a wrong or
 * compromised quote could redirect. So the executor carries
 * [CrossUserRequest] — what the user picked and reviewed —
 * into approval AND swap intent construction, and every
 * check below compares the quote (and its calldata) against
 * THAT.
 *
 * Calldata binding is a real ABI decode of LI.FI Diamond's
 * first argument (BridgeData), not the same-chain presence
 * check: bridge tool, receiver, destination chain,
 * sending asset, bridge-input minimum, hasDestinationCall
 * and referrer/integrator are read at their ABI offsets.
 * Only tools whose facet selector was evidenced live
 * (19 Dec 2026, VM quote probes, test address, nothing
 * signed) AND whose calldata carries the destination
 * minimum as an exact uint256 word are admitted:
 * across / near / eco / stargateV2 / polymerStandard.
 * Layerswap / Mayan / Relay-depository / Symbiosis / Squid
 * encode the destination terms inside signed/opaque bytes
 * with no destination-minimum word — they stay
 * comparison-only until their payloads are decoded.
 * The cross quote fetch asks LI.FI for admitted bridges
 * only (allowBridges), so an unadmitted tool never reaches
 * review as an executable offer; if one somehow does, this
 * validation refuses it by name.
 */
data class CrossUserRequest(
    val fromChainId: Long,
    val toChainId: Long,
    val fromToken: String,
    val toToken: String,
    val fromAmount: BigInteger,
    /** The owner — cross-chain recipient is always the
     *  wallet's own address (toAddress = owner). There is
     *  no third-party recipient surface. */
    val recipient: String,
) {
    val isCrossChain: Boolean get() = fromChainId != toChainId
}

object DiamondCalldata {

    /** Tool key (quote.tool / BridgeData.bridge) → facet
     *  selector, live-evidenced 19 Dec 2026 (Base→Arbitrum
     *  USDC + ETH/USDC matrix, VM probes). */
    val ADMITTED_TOOLS: Map<String, String> = mapOf(
        "across" to "1794958f",
        "near" to "02631b09",
        "eco" to "8352664c",
        "stargateV2" to "a6010a66",
        "polymerStandard" to "17917a4e",
    )

    /** allowBridges value for the cross quote fetch. */
    val ALLOW_BRIDGES: String = ADMITTED_TOOLS.keys.joinToString(",")

    data class Decoded(
        val selector: String,
        val bridge: String,
        val integrator: String,
        val referrer: String,
        val sendingAssetId: String,
        val receiver: String,
        /** Bridge-input minimum (after any source swap/fee),
         *  NOT the destination minimum. */
        val minAmount: BigInteger,
        val destinationChainId: Long,
        val hasSourceSwaps: Boolean,
        val hasDestinationCall: Boolean,
        /** Every word-aligned uint256 in the calldata, for
         *  the destination-minimum word binding. */
        val words: List<BigInteger>,
    )

    private fun fail(): Nothing =
        throw SendBlockedException(
            "This cross-chain swap can't be verified — blocked for your safety.",
        )

    /**
     * Strict BridgeData decode. Any structural surprise —
     * bad offsets, truncated words, non-zero address padding,
     * bool words other than 0/1, oversized strings — fails
     * closed. Offsets are read, never assumed: the facet
     * structs differ per tool (relaydepository's first offset
     * is 128, the admitted tools' 96), so the decoder follows
     * the ABI instead of pinning positions.
     */
    fun decode(txData: String): Decoded {
        val hex = txData.lowercase().removePrefix("0x")
        if (hex.length < 8 || hex.length % 2 != 0 ||
            hex.any { it !in '0'..'9' && it !in 'a'..'f' }
        ) {
            fail()
        }
        val bytes = ByteArray(hex.length / 2) {
            hex.substring(it * 2, it * 2 + 2).toInt(16).toByte()
        }
        if (bytes.size < 4 + 32) fail()
        val selector = hex.substring(0, 8)
        val wordCount = (bytes.size - 4) / 32
        fun word(index: Int): BigInteger {
            if (index < 0 || index >= wordCount) fail()
            return BigInteger(1, bytes.copyOfRange(4 + index * 32, 4 + (index + 1) * 32))
        }
        fun address(index: Int): String {
            val raw = word(index)
            // High 12 bytes must be zero — a padded address
            // word is not an address.
            if (raw >= BigInteger.ONE.shiftLeft(160)) fail()
            return "0x" + raw.toString(16).padStart(40, '0')
        }
        fun bool(index: Int): Boolean = when (word(index)) {
            BigInteger.ZERO -> false
            BigInteger.ONE -> true
            else -> fail()
        }
        fun offsetWord(index: Int): Int {
            val value = word(index)
            if (value > BigInteger.valueOf(bytes.size.toLong())) fail()
            val asInt = value.toInt()
            if (asInt % 32 != 0) fail()
            return asInt / 32
        }
        // First argument: BridgeData tuple offset, relative
        // to the start of the arguments (after the selector).
        val base = offsetWord(0)
        // BridgeData head: transactionId, bridge offset,
        // integrator offset, referrer, sendingAssetId,
        // receiver, minAmount, destinationChainId,
        // hasSourceSwaps, hasDestinationCall.
        if (base + 10 > wordCount) fail()
        fun stringAt(headIndex: Int): String {
            val rel = offsetWord(base + headIndex)
            val start = base + rel
            val length = word(start)
            if (length > BigInteger.valueOf(64)) fail()
            val len = length.toInt()
            val byteStart = 4 + (start + 1) * 32
            if (byteStart + len > bytes.size) fail()
            val text = String(
                bytes.copyOfRange(byteStart, byteStart + len),
                Charsets.UTF_8,
            )
            if (text.any { it.isISOControl() }) fail()
            return text
        }
        val destination = word(base + 7)
        if (destination > BigInteger.valueOf(Long.MAX_VALUE)) fail()
        return Decoded(
            selector = selector,
            bridge = stringAt(1),
            integrator = stringAt(2),
            referrer = address(base + 3),
            sendingAssetId = address(base + 4),
            receiver = address(base + 5),
            minAmount = word(base + 6),
            destinationChainId = destination.toLong(),
            hasSourceSwaps = bool(base + 8),
            hasDestinationCall = bool(base + 9),
            words = (0 until wordCount).map { word(it) },
        )
    }
}

/**
 * The cross-chain execution gate. Runs at quote-fetch
 * (screen), again before the approval intent is built, and
 * again before the swap intent — the same immutable request
 * each time, so a quote that was never request-checked can
 * never reach signing through any caller.
 */
object CrossExecution {

    fun validate(chain: Chain, quote: SwapQuote, request: CrossUserRequest) {
        fun blocked(reason: String): Nothing =
            throw SendBlockedException(reason)

        if (!request.isCrossChain) {
            blocked("Cross-chain execution needs two different networks.")
        }
        if (chain.chainId != request.fromChainId ||
            quote.fromChainId != request.fromChainId
        ) {
            blocked("Quote origin network does not match your request — blocked.")
        }
        // Destination must be a built-in chain the wallet can
        // display/track — never a custom network, never the
        // origin.
        if (Chain.BUILT_INS.none { it.chainId == request.toChainId }) {
            blocked("Cross-chain swaps to custom networks aren't available.")
        }
        if (quote.toChainId != request.toChainId) {
            blocked("Quote destination network does not match your request — blocked.")
        }
        if (quote.source == SwapQuote.SOURCE_RELAY ||
            quote.source == SwapQuote.SOURCE_GASZIP
        ) {
            validateProvider(chain, quote, request)
            return
        }
        if (quote.source != SwapQuote.SOURCE_LIFI) {
            blocked("This cross-chain route can't be executed.")
        }
        val admittedSelector = DiamondCalldata.ADMITTED_TOOLS[quote.tool]
            ?: blocked(
                "The ${quote.tool} bridge route can't be verified yet — " +
                    "get a new quote and try again.",
            )
        // Recipient binding, three ways: the request's owner,
        // the quote's parsed toAddress, and the calldata
        // receiver must all be the same address.
        if (!AddressValidation.isValidEvmAddress(request.recipient)) {
            blocked("Cross-chain recipient is not a valid address — blocked.")
        }
        val quoteRecipient = quote.recipient
            ?: blocked("This quote does not name its recipient — blocked.")
        if (!quoteRecipient.equals(request.recipient, ignoreCase = true)) {
            blocked("This quote pays a different address — blocked.")
        }
        if (quote.fromAddress != null &&
            !quote.fromAddress.equals(request.recipient, ignoreCase = true)
        ) {
            blocked("This quote spends from a different address — blocked.")
        }
        // Token/amount match against the request (the
        // AUD-028 discipline, cross-chain).
        fun tokenMatches(quoteToken: String, requested: String): Boolean =
            quoteToken.equals(requested, ignoreCase = true) ||
                (SwapService.isNative(quoteToken) && SwapService.isNative(requested))
        if (!tokenMatches(quote.fromToken, request.fromToken)) {
            blocked("Quote pay token does not match your request — blocked.")
        }
        if (!tokenMatches(quote.toToken, request.toToken)) {
            blocked("Quote receive token does not match your request — blocked.")
        }
        if (quote.fromAmount != request.fromAmount) {
            blocked("Quote amount does not match your request — blocked.")
        }
        if (quote.toAmount.signum() <= 0 || quote.toAmountMin.signum() <= 0 ||
            quote.toAmountMin > quote.toAmount
        ) {
            blocked("Quote receive amount is not sane — blocked.")
        }
        // Contract policy + impact + native-value exactness:
        // the shared validateQuote, but with the REQUEST's
        // destination chain — not the execution chain.
        SwapService().validateQuote(
            quote,
            request.fromToken,
            request.fromAmount,
            request.toToken,
            request.toChainId,
        )
        // Calldata decode binding.
        val decoded = DiamondCalldata.decode(quote.txData)
        if (decoded.selector != admittedSelector) {
            blocked("This bridge call does not match its route — blocked.")
        }
        if (decoded.bridge != quote.tool) {
            blocked("This bridge call names a different bridge — blocked.")
        }
        if (!decoded.receiver.equals(request.recipient, ignoreCase = true)) {
            blocked("This bridge call pays a different address — blocked.")
        }
        if (decoded.destinationChainId != request.toChainId) {
            blocked("This bridge call goes to a different network — blocked.")
        }
        if (decoded.hasDestinationCall) {
            blocked("This route asks for a destination call — blocked.")
        }
        if (decoded.referrer != "0x0000000000000000000000000000000000000000" ||
            decoded.integrator.isNotEmpty()
        ) {
            blocked("This route carries a referrer this wallet did not set — blocked.")
        }
        if (decoded.minAmount.signum() <= 0) {
            blocked("This bridge call has no minimum — blocked.")
        }
        // When the bridge input is the pay token itself, its
        // minimum cannot exceed what the user pays (fees only
        // deduct). A different sending asset means a source
        // swap converted first; that shape must say so.
        if (tokenMatches(decoded.sendingAssetId, request.fromToken)) {
            if (decoded.minAmount > request.fromAmount) {
                blocked("This bridge call takes more than you pay — blocked.")
            }
        } else if (!decoded.hasSourceSwaps) {
            blocked("This bridge call spends a different token — blocked.")
        }
        // Destination minimum word binding: the reviewed
        // toAmountMin must appear as an exact uint256 word
        // in the signed calldata (admitted tools encode it
        // in their facet struct; evidenced 19 Dec 2026).
        if (quote.toAmountMin !in decoded.words) {
            blocked(
                "This bridge call does not carry the reviewed minimum — blocked.",
            )
        }
        // Approve-smuggling + owner presence, as same-chain.
        SwapService().verifyCalldata(quote, request.recipient)
    }

    /**
     * Executable-autoroutes: Relay/gas.zip executor gate.
     * Re-binds the sealed plan to the USER request at
     * approval and again at swap intent — parse-time
     * binding alone never authorises signing.
     */
    private fun validateProvider(
        chain: Chain,
        quote: SwapQuote,
        request: CrossUserRequest,
    ) {
        fun blocked(reason: String): Nothing =
            throw SendBlockedException(reason)
        if (!AddressValidation.isValidEvmAddress(request.recipient)) {
            blocked("Cross-chain recipient is not a valid address — blocked.")
        }
        if (quote.recipient == null ||
            !quote.recipient.equals(request.recipient, ignoreCase = true)
        ) blocked("This quote pays a different address — blocked.")
        if (quote.fromAddress != null &&
            !quote.fromAddress.equals(request.recipient, ignoreCase = true)
        ) blocked("This quote spends from a different address — blocked.")
        fun tokenMatches(quoteToken: String, requested: String): Boolean =
            quoteToken.equals(requested, ignoreCase = true) ||
                (SwapService.isNative(quoteToken) &&
                    SwapService.isNative(requested))
        if (!tokenMatches(quote.fromToken, request.fromToken) ||
            !tokenMatches(quote.toToken, request.toToken) ||
            quote.fromAmount != request.fromAmount
        ) blocked("Quote does not match your request — blocked.")
        if (quote.toAmount.signum() <= 0 ||
            quote.toAmountMin.signum() <= 0 ||
            quote.toAmountMin > quote.toAmount
        ) blocked("Quote receive amount is not sane — blocked.")
        // Contract policy + impact + native-value exactness.
        SwapService().validateQuote(
            quote, request.fromToken, request.fromAmount,
            request.toToken, request.toChainId,
        )
        when (quote.source) {
            SwapQuote.SOURCE_RELAY -> {
                val depository = SpenderPolicy.RELAY_DEPOSITORY_BY_CHAIN[
                    request.fromChainId
                ] ?: blocked("Relay deposit target is not known — blocked.")
                if (!quote.txTo.equals(depository, ignoreCase = true)) {
                    blocked("Relay deposit target is not known — blocked.")
                }
                val nativeIn = SwapService.isNative(request.fromToken)
                if (nativeIn && quote.approvalAddress != null) {
                    blocked("Relay native route asks for an approval — blocked.")
                }
                if (!nativeIn &&
                    !quote.approvalAddress.equals(depository, ignoreCase = true)
                ) blocked("Relay approve spender is not known — blocked.")
                if (quote.providerRef.isNullOrBlank() ||
                    quote.orderId.isNullOrBlank()
                ) blocked("Relay quote can't be tracked — blocked.")
                val relayRequest = RelayClient.QuoteRequest(
                    user = request.recipient,
                    originChainId = request.fromChainId,
                    destinationChainId = request.toChainId,
                    originCurrency = request.fromToken,
                    destinationCurrency = request.toToken,
                    amount = request.fromAmount,
                    recipient = request.recipient,
                    fromNetwork = "", toNetwork = "",
                    fromSymbol = "", toSymbol = "",
                )
                if (!RelayClient.depositCalldataBinds(
                        quote.txData, nativeIn, relayRequest, quote.orderId,
                    )
                ) blocked("Relay deposit call can't be verified — blocked.")
                if (!RelayClient.orderTermsBind(
                        quote.providerTerms, relayRequest,
                        quote.toAmount, quote.toAmountMin, depository,
                    )
                ) blocked("Relay order terms can't be verified — blocked.")
            }
            SwapQuote.SOURCE_GASZIP -> {
                if (!quote.estimateOnly) {
                    blocked("gas.zip quote is not marked estimate — blocked.")
                }
                if (!SwapService.isNative(request.fromToken) ||
                    !SwapService.isNative(request.toToken)
                ) blocked("gas.zip is native gas only — blocked.")
                val target = SpenderPolicy.GASZIP_DEPOSIT_BY_CHAIN[
                    request.fromChainId
                ] ?: blocked("gas.zip deposit target is not known — blocked.")
                if (!quote.txTo.equals(target, ignoreCase = true)) {
                    blocked("gas.zip deposit target is not known — blocked.")
                }
                if (quote.approvalAddress != null) {
                    blocked("gas.zip asks for an approval — blocked.")
                }
                val shortId = GasZipClient.SHORT_IDS[request.toChainId]
                    ?: blocked("gas.zip destination isn't verified — blocked.")
                if (quote.providerRef != shortId.toString()) {
                    blocked("gas.zip destination can't be verified — blocked.")
                }
                if (!GasZipClient.depositCalldataBinds(
                        quote.txData, shortId, request.recipient,
                    )
                ) blocked("gas.zip deposit call can't be verified — blocked.")
                val expires = quote.expiresAtMillis
                    ?: blocked("gas.zip quote has no expiry — blocked.")
                if (expires <= System.currentTimeMillis()) {
                    blocked("gas.zip quote has expired — get a new quote.")
                }
                val usd = quote.fromAmountUsd
                    ?: blocked("gas.zip amount can't be priced — blocked.")
                if (usd < GasZipClient.MIN_USD || usd > GasZipClient.MAX_USD) {
                    blocked("gas.zip refuel is $0.25–$50 per deposit.")
                }
            }
            else -> blocked("This cross-chain route can't be executed.")
        }
        SwapService().verifyCalldata(quote, request.recipient)
    }

    /** Destination review facts, derived only from the
     *  validated quote + request (never remote copy). */
    data class DestinationReview(
        val fromChainId: Long,
        val toChainId: Long,
        val tool: String,
        val recipient: String,
        val toAmountMin: BigInteger,
        val executionDurationSec: Int?,
    )

    fun review(quote: SwapQuote, request: CrossUserRequest): DestinationReview =
        DestinationReview(
            fromChainId = request.fromChainId,
            toChainId = request.toChainId,
            tool = quote.toolDisplayName.ifEmpty { quote.tool },
            recipient = request.recipient,
            toAmountMin = quote.toAmountMin,
            executionDurationSec = quote.executionDurationSec,
        )
}

/**
 * Two-leg result state: origin receipt ≠ received. The
 * origin leg is the origin-chain receipt; the destination
 * leg is LI.FI status. Only LI.FI DONE may render complete;
 * NOT_FOUND/UNKNOWN are never failure or success.
 */
object CrossResultPolicy {

    enum class OriginLeg { PENDING, CONFIRMED, FAILED }

    enum class Phase {
        ORIGIN_PENDING,
        IN_TRANSIT,
        DESTINATION_CONFIRMED,
        FAILED,
        ORIGIN_FAILED,
    }

    fun phase(origin: OriginLeg, status: LifiStatus.Status?): Phase = when {
        status?.state == LifiStatus.State.DONE -> Phase.DESTINATION_CONFIRMED
        status?.state == LifiStatus.State.FAILED -> Phase.FAILED
        origin == OriginLeg.FAILED -> Phase.ORIGIN_FAILED
        origin == OriginLeg.CONFIRMED -> Phase.IN_TRANSIT
        else -> Phase.ORIGIN_PENDING
    }

    /** Headline for the result screen — never "complete"
     *  on the origin receipt alone. */
    fun headline(
        origin: OriginLeg,
        status: LifiStatus.Status?,
        destinationName: String,
    ): String = when (phase(origin, status)) {
        Phase.ORIGIN_PENDING -> "Sending…"
        Phase.IN_TRANSIT -> "In transit to $destinationName"
        Phase.DESTINATION_CONFIRMED -> "Received on $destinationName"
        Phase.FAILED -> "Bridge failed"
        Phase.ORIGIN_FAILED -> "Payment failed"
    }

    fun supporting(
        origin: OriginLeg,
        status: LifiStatus.Status?,
        originName: String,
        destinationName: String,
    ): String = when (phase(origin, status)) {
        Phase.ORIGIN_PENDING ->
            "Submitted to $originName. Waiting for confirmation."
        Phase.IN_TRANSIT ->
            "Confirmed on $originName. Waiting for delivery on " +
                "$destinationName — do not send again."
        Phase.DESTINATION_CONFIRMED ->
            "Delivered on $destinationName."
        Phase.FAILED ->
            "The bridge did not deliver. Any refund returns to " +
                "your $originName address."
        Phase.ORIGIN_FAILED -> "The payment didn't go through."
    }

    /** Activity/status one-liner for a tracked cross swap. */
    fun statusLabel(
        status: LifiStatus.Status?,
        destinationName: String,
        provider: String = SwapQuote.SOURCE_LIFI,
    ): String {
        val name = when (provider) {
            SwapQuote.SOURCE_RELAY -> "Relay"
            SwapQuote.SOURCE_GASZIP -> "gas.zip"
            else -> "LI.FI"
        }
        return when (status?.state) {
            LifiStatus.State.DONE -> "Received on $destinationName ($name)" +
                (status.substatus?.takeIf { it.isNotBlank() && it != "COMPLETED" }
                    ?.let { " · $it" } ?: "")
            LifiStatus.State.FAILED ->
                if (status.substatus == "REFUNDED") {
                    "Refunded ($name) — not delivered"
                } else {
                    "Bridge failed ($name)" +
                        (status.message?.takeIf { it.isNotBlank() }
                            ?.let { " · $it" } ?: "")
                }
            LifiStatus.State.PENDING -> "In transit to $destinationName ($name)" +
                (status.substatus?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
            LifiStatus.State.NOT_FOUND ->
                "In transit to $destinationName — $name has no record yet"
            LifiStatus.State.UNKNOWN, null ->
                "In transit to $destinationName — status unavailable"
        }
    }
}
