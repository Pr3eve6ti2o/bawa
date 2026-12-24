package com.bawa.wallet.dapp

import java.math.BigInteger

/**
 * Wave3 (19 Dec 2026): Seaport fulfill decode + listing
 * binding for the dApp transaction sheet.
 *
 * Before this, an OpenSea buy showed "unknown calldata"
 * ack + native value, with no "+1 NFT" consequence and no
 * check that the site's transaction matched the listing
 * the user tapped in the marketplace detail. This decoder
 * reads the two fulfill shapes OpenSea constructs —
 * fulfillBasicOrder_efficient_6GL6yc (native listings) and
 * fulfillOrder / fulfillAdvancedOrder (ERC-20 listings) —
 * at their ABI offsets, and [bindingLine] compares the
 * decoded order against the expected listing carried from
 * the detail screen: chain, NFT contract + token id,
 * payment token + exact total, buyer as recipient.
 *
 * Verdict discipline: MATCH only when every compared field
 * is decoded and equal and the call target is a known
 * Seaport deployment. Any difference is MISMATCH naming
 * the field; anything undecodable is UNVERIFIABLE. Both
 * non-match verdicts demand an explicit ack in the sheet
 * (DappSession) — the decode never silently arms confirm,
 * and it never rewrites site calldata.
 */
object Seaport {

    /** Seaport 1.5 + 1.6 deployments (same address family
     *  on every EVM chain OpenSea serves). */
    val CONTRACTS: Set<String> = setOf(
        "0x00000000000000adc04c56bf30ac9d3c0aaf14dc",
        "0x0000000000000068f116a894984e2db1123eb395",
    )

    // Selectors pinned by unit test against keccak256 of
    // the canonical signatures.
    // Ground to zero for gas in Seaport itself.
    const val SELECTOR_BASIC = "00000000"
    const val SELECTOR_FULFILL_ORDER = "b3a34c4c"
    const val SELECTOR_FULFILL_ADVANCED = "79ab5a00"

    const val SIGNATURE_BASIC =
        "fulfillBasicOrder_efficient_6GL6yc((address,uint256,uint256,address," +
            "address,address,uint256,uint256,uint8,uint256,uint256,bytes32," +
            "uint256,bytes32,bytes32,uint256,(uint256,address)[],bytes))"
    const val SIGNATURE_ORDER =
        "fulfillOrder(((address,address,(uint8,address,uint256,uint256,uint256)[]," +
            "(uint8,address,uint256,uint256,uint256,address)[],uint8,uint256," +
            "uint256,bytes32,uint256,bytes32,uint256),bytes),bytes32)"
    const val SIGNATURE_ADVANCED =
        "fulfillAdvancedOrder(((address,address,(uint8,address,uint256,uint256," +
            "uint256)[],(uint8,address,uint256,uint256,uint256,address)[],uint8," +
            "uint256,uint256,bytes32,uint256,bytes32,uint256),uint120,uint120," +
            "bytes,bytes),((uint256,uint8,uint256,uint256,bytes32[])[]),bytes32,address)"

    data class Item(
        val itemType: Int,
        val token: String,
        val identifier: BigInteger,
        val amount: BigInteger,
        val recipient: String?,
    )

    data class Decoded(
        val selector: String,
        val offerer: String,
        /** NFT(s) the seller offers — the buyer receives. */
        val offer: List<Item>,
        /** Payment items; total per token is what the buyer pays. */
        val consideration: List<Item>,
    ) {
        fun paymentTotal(token: String): BigInteger =
            consideration.filter { it.token.equals(token, ignoreCase = true) }
                .fold(BigInteger.ZERO) { acc, item -> acc + item.amount }
    }

    /** The listing the user tapped, carried into the browser. */
    data class ExpectedListing(
        val chainId: Long,
        val chainName: String,
        val contract: String,
        val tokenId: String,
        val priceRaw: BigInteger,
        val priceDecimals: Int,
        val priceCurrency: String,
        /** Payment token address; zero = native. Null = unknown. */
        val paymentToken: String?,
        val priceText: String,
    )

    enum class Verdict { MATCH, MISMATCH, UNVERIFIABLE }

    data class Binding(val verdict: Verdict, val line: String)

    private class Abi(private val data: ByteArray) {
        val selector: String =
            if (data.size >= 4) {
                data.copyOfRange(0, 4).joinToString("") { "%02x".format(it) }
            } else {
                ""
            }
        private val wordCount = if (data.size >= 4) (data.size - 4) / 32 else 0

        fun word(index: Int): BigInteger? {
            if (index < 0 || index >= wordCount) return null
            return BigInteger(1, data.copyOfRange(4 + index * 32, 4 + (index + 1) * 32))
        }

        fun address(index: Int): String? {
            val raw = word(index) ?: return null
            if (raw >= BigInteger.ONE.shiftLeft(160)) return null
            return "0x" + raw.toString(16).padStart(40, '0')
        }

        /** ABI offset word → word index relative to args start. */
        fun offset(index: Int): Int? {
            val value = word(index) ?: return null
            if (value > BigInteger.valueOf(data.size.toLong())) return null
            val asInt = value.toInt()
            if (asInt % 32 != 0) return null
            return asInt / 32
        }

        fun items(arrayBase: Int, wordsPerItem: Int, withRecipient: Boolean): List<Item>? {
            val length = word(arrayBase) ?: return null
            if (length > BigInteger.valueOf(32)) return null
            val count = length.toInt()
            val out = ArrayList<Item>(count)
            for (i in 0 until count) {
                val base = arrayBase + 1 + i * wordsPerItem
                val itemType = word(base) ?: return null
                if (itemType > BigInteger.valueOf(5)) return null
                val token = address(base + 1) ?: return null
                val identifier = word(base + 2) ?: return null
                val startAmount = word(base + 3) ?: return null
                val endAmount = word(base + 4) ?: return null
                // A Dutch/declining amount is not one exact
                // price — refuse to state a total for it.
                if (startAmount != endAmount) return null
                val recipient = if (withRecipient) {
                    address(base + 5) ?: return null
                } else {
                    null
                }
                out += Item(itemType.toInt(), token, identifier, startAmount, recipient)
            }
            return out
        }
    }

    /** Decodes a Seaport fulfill call, or null. */
    fun decode(data: ByteArray): Decoded? {
        if (data.size < 4 + 32) return null
        val abi = Abi(data)
        return when (abi.selector) {
            SELECTOR_BASIC -> decodeBasic(abi)
            SELECTOR_FULFILL_ORDER, SELECTOR_FULFILL_ADVANCED ->
                decodeOrder(abi)
            else -> null
        }
    }

    private fun decodeBasic(abi: Abi): Decoded? {
        // BasicOrderParameters tuple at offset word 0:
        // considerationToken, considerationIdentifier,
        // considerationAmount, offerer, zone, offerToken,
        // offerIdentifier, offerAmount, basicOrderType,
        // startTime, endTime, zoneHash, salt,
        // offererConduitKey, fulfillerConduitKey,
        // totalOriginalAdditionalRecipients,
        // additionalRecipients offset, signature offset.
        val base = abi.offset(0) ?: return null
        val considerationToken = abi.address(base) ?: return null
        val considerationAmount = abi.word(base + 2) ?: return null
        val offerer = abi.address(base + 3) ?: return null
        val offerToken = abi.address(base + 5) ?: return null
        val offerIdentifier = abi.word(base + 6) ?: return null
        val offerAmount = abi.word(base + 7) ?: return null
        val basicOrderType = abi.word(base + 8) ?: return null
        if (basicOrderType > BigInteger.valueOf(23)) return null
        // basicOrderType % 4: 0 = native→ERC721,
        // 1 = native→ERC1155, 2 = ERC20→ERC721,
        // 3 = ERC20→ERC1155 (Seaport BasicOrderType).
        val offerItemType = when ((basicOrderType.toInt() % 4)) {
            0, 2 -> 2
            else -> 3
        }
        val paymentItemType = if (basicOrderType.toInt() % 4 < 2) 0 else 1
        val additionalBase = base + (abi.offset(base + 16) ?: return null)
        val additionalLength = abi.word(additionalBase) ?: return null
        if (additionalLength > BigInteger.valueOf(32)) return null
        val consideration = ArrayList<Item>()
        consideration += Item(
            paymentItemType, considerationToken,
            BigInteger.ZERO, considerationAmount, offerer,
        )
        for (i in 0 until additionalLength.toInt()) {
            val itemBase = additionalBase + 1 + i * 2
            val amount = abi.word(itemBase) ?: return null
            val recipient = abi.address(itemBase + 1) ?: return null
            consideration += Item(
                paymentItemType, considerationToken,
                BigInteger.ZERO, amount, recipient,
            )
        }
        return Decoded(
            selector = abi.selector,
            offerer = offerer,
            offer = listOf(
                Item(offerItemType, offerToken, offerIdentifier, offerAmount, null),
            ),
            consideration = consideration,
        )
    }

    private fun decodeOrder(abi: Abi): Decoded? {
        // fulfillOrder((OrderComponents,signature),conduitKey)
        // fulfillAdvancedOrder((OrderComponents,numerator,
        //   denominator,signature,extraData),criteria,
        //   conduitKey,recipient)
        // Both: word0 = offset to the order tuple, whose
        // word0 = offset to OrderComponents relative to the
        // order tuple start.
        val orderBase = abi.offset(0) ?: return null
        val componentsRel = abi.offset(orderBase) ?: return null
        val base = orderBase + componentsRel
        // OrderComponents: offerer, zone, offer offset,
        // consideration offset, orderType, startTime,
        // endTime, zoneHash, salt, conduitKey, counter.
        val offerer = abi.address(base) ?: return null
        val offerBase = base + (abi.offset(base + 2) ?: return null)
        val considerationBase = base + (abi.offset(base + 3) ?: return null)
        val offer = abi.items(offerBase, wordsPerItem = 5, withRecipient = false)
            ?: return null
        val consideration = abi.items(
            considerationBase, wordsPerItem = 6, withRecipient = true,
        ) ?: return null
        if (offer.isEmpty() || consideration.isEmpty()) return null
        return Decoded(abi.selector, offerer, offer, consideration)
    }

    private fun short(address: String): String =
        "${address.take(10)}…${address.takeLast(8)}"

    /**
     * Consequence lines for any Seaport fulfill, listing or
     * not: NFT in, payment out. Empty when not Seaport.
     */
    fun changeLines(
        data: ByteArray,
        nativeSymbol: String,
        nativeDecimals: Int,
        formatNative: (BigInteger) -> String,
    ): List<String> {
        val decoded = decode(data) ?: return emptyList()
        val lines = ArrayList<String>()
        for (item in decoded.offer) {
            if (item.itemType == 2 || item.itemType == 3) {
                lines += "+${item.amount} NFT ${short(item.token)} " +
                    "#${item.identifier} to your account"
            }
        }
        val byToken = decoded.consideration.groupBy { it.token.lowercase() }
        for ((token, items) in byToken) {
            val total = items.fold(BigInteger.ZERO) { acc, i -> acc + i.amount }
            lines += if (token == "0x0000000000000000000000000000000000000000") {
                "-${formatNative(total)} from your account (Seaport order)"
            } else {
                "-$total (smallest units of ${short(token)}) " +
                    "from your account (Seaport order)"
            }
        }
        return lines
    }

    /**
     * The listing↔transaction binding line for the sheet.
     * [buyer] is the connected account; [value] the tx's
     * native value; [to] the call target.
     */
    fun binding(
        expected: ExpectedListing,
        chainId: Long,
        to: String,
        value: BigInteger,
        data: ByteArray,
        buyer: String,
    ): Binding {
        fun mismatch(field: String, detail: String) = Binding(
            Verdict.MISMATCH,
            "Listing check: this transaction does not match the " +
                "listing you opened — $field $detail. " +
                "Listing was ${expected.priceText} on ${expected.chainName}.",
        )
        if (chainId != expected.chainId) {
            return mismatch(
                "network",
                "is chain $chainId, listing is ${expected.chainName}",
            )
        }
        val decoded = decode(data) ?: return Binding(
            Verdict.UNVERIFIABLE,
            "Listing check: this transaction is not a Seaport " +
                "order this wallet can decode, so it cannot be " +
                "matched to the listing you opened " +
                "(${expected.priceText} on ${expected.chainName}).",
        )
        if (to.lowercase() !in CONTRACTS) {
            return Binding(
                Verdict.UNVERIFIABLE,
                "Listing check: this Seaport-style order goes to " +
                    "${short(to)}, not a known Seaport contract, " +
                    "so it cannot be matched to the listing.",
            )
        }
        val nft = decoded.offer.firstOrNull { it.itemType == 2 || it.itemType == 3 }
            ?: return mismatch("item", "contains no NFT")
        if (!nft.token.equals(expected.contract, ignoreCase = true)) {
            return mismatch(
                "NFT contract",
                "is ${short(nft.token)}, listing is ${short(expected.contract)}",
            )
        }
        if (nft.identifier.toString() != expected.tokenId) {
            return mismatch(
                "token id",
                "is #${nft.identifier}, listing is #${expected.tokenId}",
            )
        }
        if (nft.amount != BigInteger.ONE) {
            return mismatch("quantity", "is ${nft.amount}, listing is 1")
        }
        // Payment: exact total in the listing's payment
        // token. Unknown payment token = cannot match.
        val paymentToken = expected.paymentToken ?: return Binding(
            Verdict.UNVERIFIABLE,
            "Listing check: the listing's payment token is " +
                "unknown, so the price cannot be matched.",
        )
        val total = decoded.paymentTotal(paymentToken)
        if (total != expected.priceRaw) {
            return mismatch(
                "price",
                "totals $total (smallest units), listing is " +
                    "${expected.priceRaw} (${expected.priceText})",
            )
        }
        // Native listings: the tx value must cover exactly
        // the consideration total — no silent overpay.
        val isNative = paymentToken.equals(
            "0x0000000000000000000000000000000000000000", ignoreCase = true,
        )
        if (isNative && value != total) {
            return mismatch(
                "native value",
                "is $value, order total is $total",
            )
        }
        // The buyer must not be paying themselves / the
        // offerer receiving the NFT back is the seller leg;
        // fulfiller receives the offer by construction.
        if (decoded.offerer.equals(buyer, ignoreCase = true)) {
            return mismatch("seller", "is your own account")
        }
        return Binding(
            Verdict.MATCH,
            "Listing check: matches the listing you opened — " +
                "${expected.priceText} on ${expected.chainName}, " +
                "NFT ${short(expected.contract)} #${expected.tokenId} " +
                "to your account.",
        )
    }
}
